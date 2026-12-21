import Foundation
import WebKit
import Combine
import ObjectiveC

/// 对齐 APK OfficialH5Activity 保活：WebView 不随「回科技」销毁，再次进入不重复注入。
@MainActor
final class OfficialH5Session: NSObject, ObservableObject {
    static let shared = OfficialH5Session()

    @Published var status = "未启动"
    /// 完整诊断（可复制）：hash / pend / 最近 API 多行
    @Published var diagFullText = ""
    @Published var progress: Double = 0
    @Published var pageTitle = ""
    @Published var pageURL = ""
    @Published var isReady = false
    @Published var lastError: String?

    private(set) var webView: WKWebView?
    private var bridge: H5ApiBridge?
    private var bootedToken: String = ""
    private var verifyStarted = false
    private var progressObs: NSKeyValueObservation?
    private var titleObs: NSKeyValueObservation?
    private var urlObs: NSKeyValueObservation?

    private override init() { super.init() }

    var hasCache: Bool { webView != nil && isReady }

    func ensureStarted(token: String, refreshToken: String = "", deviceId: String = "", uid: Int64 = 0) {
        let t = JwtUtil.normalize(token)
        guard !t.isEmpty else {
            lastError = "缺少 iBox Token"
            status = "未登录"
            return
        }
        // 已有同票会话：只恢复，不重载
        if let wv = webView, bootedToken == t, isReady {
            status = "已恢复缓存页"
            progress = 1
            return
        }
        if webView != nil, bootedToken != t {
            tearDown()
        }
        bootedToken = t
        lastError = nil
        verifyStarted = false
        isReady = false
        status = "准备官方页…"
        progress = 0.05

        let expSec = JwtUtil.exp(t) ?? 0
        let expMs = expSec > 0 ? expSec * 1000 : 0
        let pack = SharedPrefsPack.build(
            accessToken: t,
            refreshToken: refreshToken,
            deviceId: deviceId.isEmpty ? IboxClient.makeDeviceId(t) : deviceId,
            uid: uid > 0 ? uid : (JwtUtil.uid(t) ?? 0),
            expMs: expMs
        )
        warmCookies(pack)

        let cfg = WKWebViewConfiguration()
        cfg.websiteDataStore = .default()
        cfg.allowsInlineMediaPlayback = true
        if #available(iOS 14.0, *) {
            cfg.defaultWebpagePreferences.allowsContentJavaScript = true
        }
        let uc = cfg.userContentController
        // document-start：禁 SW + 票 + API 桥（对齐 APK 预注入，避免空票启动）
        let startJS = [
            Self.swKillSource,
            H5ApiBridge.bootScriptSource,
            pack.toSyncInjectJs(),
            SharedPrefsPack.forceKycWatchSource,
        ].joined(separator: ";\n")
        uc.addUserScript(WKUserScript(source: startJS, injectionTime: .atDocumentStart, forMainFrameOnly: false))

        let wv = WKWebView(frame: .zero, configuration: cfg)
        wv.isOpaque = false
        wv.backgroundColor = .black
        wv.scrollView.backgroundColor = .black
        wv.allowsBackForwardNavigationGestures = true
        wv.navigationDelegate = self
        wv.uiDelegate = self
        let b = H5ApiBridge(webView: wv)
        b.accessToken = t
        b.deviceId = deviceId.isEmpty ? IboxClient.makeDeviceId(t) : deviceId
        // configuration 会拷贝：handler 必须挂到 webView 实际使用的 controller
        b.attach(to: wv.configuration.userContentController)
        bridge = b
        webView = wv
        bindObservers(wv)

        // 保存 pack 供 onFinish 补注（struct 需装箱）
        objc_setAssociatedObject(wv, &Associated.packKey, PackBox(pack), .OBJC_ASSOCIATION_RETAIN_NONATOMIC)

        // 对齐 APK：真实 load 官方 URL（document-start 用户脚本已注入桥+票+禁SW）
        // loadHTMLString 在 WK 上易导致藏品页 API 态异常；APK 走 loadUrl(H5_LAUNCHER)
        status = "进入官方…"
        var req = URLRequest(url: URL(string: SharedPrefsPack.h5Launcher)!)
        req.cachePolicy = .reloadIgnoringLocalCacheData
        wv.load(req)
    }

    /// 对齐 Android OfficialH5Activity.fetchPatchedBootHtml
    private static func fetchPatchedBootHtml(pack: SharedPrefsPack) async throws -> String {
        var req = URLRequest(url: URL(string: SharedPrefsPack.h5Boot)!)
        req.timeoutInterval = 20
        req.cachePolicy = .reloadIgnoringLocalCacheData
        req.setValue(
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1",
            forHTTPHeaderField: "User-Agent"
        )
        req.setValue("text/html", forHTTPHeaderField: "Accept")
        let (data, resp) = try await URLSession.shared.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(code),
              var raw = String(data: data, encoding: .utf8),
              !raw.isEmpty else {
            throw NSError(domain: "oh5", code: code, userInfo: [NSLocalizedDescriptionKey: "boot html http \(code)"])
        }
        let inject = H5ApiBridge.bootScript() + pack.toBootHeadScript()
        if let r = raw.range(of: "</head>", options: .caseInsensitive) {
            raw.replaceSubrange(r, with: inject + "</head>")
        } else {
            raw = inject + raw
        }
        raw = raw.replacingOccurrences(
            of: #"serviceWorkerSettings\s*:\s*\{[^}]*\}"#,
            with: "serviceWorkerSettings: undefined",
            options: .regularExpression
        )
        raw = raw.replacingOccurrences(
            of: #"serviceWorkerVersion\s*:\s*[\"'][^\"']*[\"']\s*/\*[^*]*\*/"#,
            with: "",
            options: .regularExpression
        )
        return raw
    }

    func tearDown() {
        progressObs = nil
        titleObs = nil
        urlObs = nil
        if let wv = webView {
            bridge?.detach(from: wv.configuration.userContentController)
            wv.navigationDelegate = nil
            wv.uiDelegate = nil
            wv.stopLoading()
            wv.loadHTMLString("", baseURL: nil)
        }
        bridge = nil
        webView = nil
        bootedToken = ""
        isReady = false
        verifyStarted = false
        status = "未启动"
        diagFullText = ""
        progress = 0
        // 换号时清 Cookie / 本地存储，避免进到上一号缓存页
        let types = WKWebsiteDataStore.allWebsiteDataTypes()
        let since = Date(timeIntervalSince1970: 0)
        WKWebsiteDataStore.default().removeData(ofTypes: types, modifiedSince: since) { }
    }

    /// 藏品详情等 Flutter 路由优先页内后退；无法后退时回调 false。
    func goBackInPage(completion: @escaping (Bool) -> Void) {
        guard let wv = webView else {
            completion(false)
            return
        }
        if wv.canGoBack {
            wv.goBack()
            completion(true)
            return
        }
        // Flutter Web 常用 hash 路由，WK 历史可能为空，改走 history.back / 注入 pop
        let js = """
        (function(){
          try {
            var h = location.hash || '';
            var path = (h.indexOf('#')===0 ? h.slice(1) : h) || '/';
            // 已在 launcher / 首页：视为无法再退
            if (!path || path==='/' || path==='/launcher' || path.indexOf('/launcher')===0) return 'root';
            if (window.history && history.length > 1) {
              history.back();
              return 'history';
            }
            // 兜底：回到 launcher
            location.hash = '#/launcher';
            return 'launcher';
          } catch(e) { return 'err'; }
        })()
        """
        wv.evaluateJavaScript(js) { result, _ in
            let s = (result as? String) ?? ""
            DispatchQueue.main.async {
                completion(s == "history" || s == "launcher")
            }
        }
    }

    private func bindObservers(_ wv: WKWebView) {
        progressObs = wv.observe(\.estimatedProgress, options: [.new]) { [weak self] w, _ in
            Task { @MainActor in self?.progress = w.estimatedProgress }
        }
        titleObs = wv.observe(\.title, options: [.new]) { [weak self] w, _ in
            Task { @MainActor in
                let t = (w.title ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                if !t.isEmpty, t.lowercased() != "ibox", t != "about:blank" {
                    self?.pageTitle = t
                }
            }
        }
        urlObs = wv.observe(\.url, options: [.new]) { [weak self] w, _ in
            Task { @MainActor in
                if let u = w.url?.absoluteString, u.hasPrefix(SharedPrefsPack.h5Origin) {
                    self?.pageURL = u
                }
            }
        }
    }

    private func warmCookies(_ pack: SharedPrefsPack) {
        let store = WKWebsiteDataStore.default().httpCookieStore
        let hosts = ["h5.ibox.art", "sail-api.ibox.art", "personal-center.ibox.art"]
        for host in hosts {
            if let c = HTTPCookie(properties: [
                .domain: ".ibox.art",
                .path: "/",
                .name: "token",
                .value: pack.cookieToken,
                .secure: "TRUE",
            ]) {
                store.setCookie(c)
            }
            if !pack.cookieExpiredAt.isEmpty,
               let c2 = HTTPCookie(properties: [
                   .domain: ".ibox.art",
                   .path: "/",
                   .name: "expiredAt",
                   .value: pack.cookieExpiredAt,
                   .secure: "TRUE",
               ]) {
                store.setCookie(c2)
            }
            _ = host
        }
    }

    private func runVerify(on wv: WKWebView) {
        guard !verifyStarted else { return }
        verifyStarted = true
        status = "确认注入…"
        let pack = (objc_getAssociatedObject(wv, &Associated.packKey) as? PackBox)?.pack
        let reinject = (pack?.toSyncInjectJs() ?? "null") + ";\n" + Self.swKillSource + ";\n" + SharedPrefsPack.forceKycWatchSource
        wv.evaluateJavaScript(reinject) { [weak self] result, _ in
            Task { @MainActor in
                guard let self else { return }
                let r = Self.normalizeJs(result)
                if !r.hasPrefix("ok"), pack == nil {
                    self.status = "注入失败: \(r)"
                    self.verifyStarted = false
                    return
                }
                self.status = "校验票…"
                wv.evaluateJavaScript(Self.verifyJS) { _, _ in
                    Task { @MainActor in self.pollDecrypt(wv, attempt: 0) }
                }
            }
        }
    }

    private func pollDecrypt(_ wv: WKWebView, attempt: Int) {
        if attempt > 40 {
            status = "校验超时"
            lastError = "校验超时"
            return
        }
        wv.evaluateJavaScript("window.__iboxDec||'pending'") { [weak self] result, _ in
            Task { @MainActor in
                guard let self else { return }
                let r = Self.normalizeJs(result)
                if r == "pending" || r.isEmpty {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) {
                        self.pollDecrypt(wv, attempt: attempt + 1)
                    }
                } else {
                    self.progress = 1
                    self.isReady = true
                    self.status = "校验 \(r)"
                    wv.evaluateJavaScript(Self.netProbeJS) { _, _ in
                        Task { @MainActor in self.pollNet(wv, verify: r, attempt: 0) }
                    }
                }
            }
        }
    }

    private func pollNet(_ wv: WKWebView, verify: String, attempt: Int) {
        // 持续刷新：多行 API 日志 + 挂起请求，便于「藏品」卡住时截图
        if attempt > 180 { return }
        wv.evaluateJavaScript(
            "(function(){ return { net: window.__iboxNet||'pending', full: window.__iboxDiagFull||window.__iboxNet||'' }; })()"
        ) { [weak self] result, _ in
            Task { @MainActor in
                guard let self else { return }
                var net = "pending"
                var full = ""
                if let dict = result as? [String: Any] {
                    net = Self.normalizeJs(dict["net"])
                    full = Self.normalizeJs(dict["full"])
                } else {
                    net = Self.normalizeJs(result)
                }
                if net == "pending" || net.isEmpty {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) {
                        self.pollNet(wv, verify: verify, attempt: attempt + 1)
                    }
                } else {
                    // 首行保留校验摘要，后面跟多行 net/API
                    let head = verify.count > 36 ? String(verify.prefix(36)) + "…" : verify
                    self.status = "校验 \(head)\n\(net)"
                    self.diagFullText = full.isEmpty ? ("校验 \(verify)\n\(net)") : ("校验 \(verify)\n\(full)")
                    if attempt < 180 {
                        DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) {
                            self.pollNet(wv, verify: verify, attempt: attempt + 1)
                        }
                    }
                }
            }
        }
    }

    private static func normalizeJs(_ result: Any?) -> String {
        guard let result else { return "" }
        if let s = result as? String {
            var t = s.trimmingCharacters(in: .whitespacesAndNewlines)
            if t.hasPrefix("\""), t.hasSuffix("\""), t.count >= 2 {
                t = String(t.dropFirst().dropLast())
            }
            return t
        }
        return "\(result)"
    }

    private static let swKillSource = """
    (function(){
      try{
        if(navigator.serviceWorker){
          navigator.serviceWorker.register=function(){
            return Promise.reject(new Error('ibox-fire: sw disabled'));
          };
          if(navigator.serviceWorker.getRegistrations){
            navigator.serviceWorker.getRegistrations().then(function(rs){
              rs.forEach(function(r){ try{ r.unregister(); }catch(e){} });
            });
          }
        }
        if(window.caches&&caches.keys){
          caches.keys().then(function(ks){
            ks.forEach(function(k){ try{ caches.delete(k); }catch(e){} });
          });
        }
      }catch(e){}
      return 'sw-kill';
    })()
    """

    private static let verifyJS = """
    (function(){
      window.__iboxDec='pending';
      try{
        function jget(k){
          var raw=localStorage.getItem(k);
          if(raw==null) return null;
          try{ return JSON.parse(raw); }catch(e){ return raw; }
        }
        var tok=jget('flutter.access_token');
        var ui=jget('flutter.user_info');
        if(!tok || typeof tok!=='string' || tok.indexOf('eyJ')!==0){
          window.__iboxDec='miss-tok'; return 'started';
        }
        var obj = ui;
        if (typeof ui === 'string') {
          try { obj = JSON.parse(ui); } catch (e2) { window.__iboxDec='bad-ui'; return 'started'; }
        }
        if (!obj || typeof obj !== 'object') {
          window.__iboxDec='miss-ui'; return 'started';
        }
        var uid = obj && (obj.userId!=null ? obj.userId : obj.user_id);
        window.__iboxDec = 'ok:uid='+uid+':'+location.hash;
      }catch(e){ window.__iboxDec='err:'+(e&&e.message?e.message:e); }
      return 'started';
    })()
    """

    /// 诊断条：hash + pend/hung + 最近 API（藏品在 iframe 时看 /order-service/orders）。
    private static let netProbeJS = """
    (function(){
      window.__iboxNet='pending';
      window.__iboxIframeDiag = window.__iboxIframeDiag || '';
      if (!window.__iboxDiagReportHooked) {
        window.__iboxDiagReportHooked = true;
        window.addEventListener('message', function(ev){
          try{
            var d = ev && ev.data;
            if (!d || d.__iboxDiagReport !== 1) return;
            window.__iboxIframeDiag = String(d.text||'');
          }catch(e){}
        });
      }
      function paint(h5){
        var br = window.IboxFireNet ? 'bridge=ok' : 'bridge=miss';
        window.__iboxNetBase = 'net:h5='+h5+','+br;
        refresh();
      }
      function pingFrames(){
        try{
          var fs = window.frames;
          for (var i=0;i<fs.length;i++){
            try{ fs[i].postMessage({__iboxDiagPing:1},'*'); }catch(e){}
          }
        }catch(e2){}
      }
      function refresh(){
        try{
          pingFrames();
          var base = window.__iboxNetBase || '';
          var hash = location.hash || '';
          var pend = (typeof window.__iboxDiagText === 'function')
            ? (function(){
                var t = window.__iboxDiagText();
                var m = /pend=\\d+[^\\n]*/.exec(t||'');
                return m ? m[0] : 'pend=?';
              })()
            : 'pend=?';
          var logs = (window.__iboxApiLog||[]).slice(-4);
          window.__iboxNet = base + ' · ' + hash + ' · ' + pend + (logs.length ? ('\\n'+logs.join('\\n')) : '');
          var main = (typeof window.__iboxDiagText === 'function')
            ? window.__iboxDiagText()
            : window.__iboxNet;
          var iframe = window.__iboxIframeDiag || '';
          window.__iboxDiagFull = iframe
            ? (main + '\\n---iframe---\\n' + iframe)
            : main;
        }catch(e){
          window.__iboxNet = (window.__iboxNetBase||'') + ' · diag-fail';
        }
      }
      try{
        fetch('https://h5.ibox.art/version.json',{method:'GET',credentials:'omit',cache:'no-store'})
          .then(function(r){
            paint(r.status);
            if (!window.__iboxLastPoll) {
              window.__iboxLastPoll = setInterval(refresh, 1000);
            }
          }).catch(function(e){
            paint('fail:'+((e&&e.message)||e));
          });
      }catch(e){
        window.__iboxNet='net:err:'+((e&&e.message)||e);
      }
      return 'started';
    })()
    """
}

private enum Associated {
    static var packKey: UInt8 = 0
}

private final class PackBox: NSObject {
    let pack: SharedPrefsPack
    init(_ pack: SharedPrefsPack) { self.pack = pack }
}

extension OfficialH5Session: WKNavigationDelegate, WKUIDelegate {
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        if let u = webView.url?.absoluteString, u.hasPrefix(SharedPrefsPack.h5Origin) {
            pageURL = u
        }
        // loadHTMLString 常停在 / 无 hash；对齐 APK launcher 入口
        webView.evaluateJavaScript(
            "(function(){ var h=location.hash||''; if(!h || h==='#' || h==='#/'){ location.replace('#/launcher'); return 'to-launcher'; } return h; })()"
        ) { [weak self] _, _ in
            Task { @MainActor in self?.runVerify(on: webView) }
        }
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        status = "页面错误: \(error.localizedDescription)"
        lastError = error.localizedDescription
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        status = "加载失败: \(error.localizedDescription)"
        lastError = error.localizedDescription
    }
}
