import Foundation
import WebKit

/// 对齐 Android H5ApiBridge：sail-api XHR/fetch → 原生 URLSession → 回灌。
final class H5ApiBridge: NSObject, WKScriptMessageHandler {
    private weak var webView: WKWebView?
    private let session: URLSession
    private let queue = DispatchQueue(label: "ibox.fire.h5.bridge", qos: .userInitiated)
    /// 桥接时若页面没带 Authorization，用注入票补上（首页骨架常见根因）
    var accessToken: String = ""
    var deviceId: String = ""

    init(webView: WKWebView, session: URLSession = .shared) {
        self.webView = webView
        self.session = session
        super.init()
    }

    func attach(to controller: WKUserContentController) {
        controller.removeScriptMessageHandler(forName: "IboxFireNet")
        controller.add(self, name: "IboxFireNet")
    }

    func detach(from controller: WKUserContentController) {
        controller.removeScriptMessageHandler(forName: "IboxFireNet")
    }

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.name == "IboxFireNet",
              let body = message.body as? [String: Any],
              let id = body["id"] as? String,
              let url = body["url"] as? String else { return }
        let method = (body["method"] as? String)?.uppercased() ?? "GET"
        let headersJson = body["headers"] as? String ?? "{}"
        let reqBody = body["body"] as? String ?? ""
        queue.async { [weak self] in
            self?.perform(id: id, method: method, url: url, headersJson: headersJson, body: reqBody)
        }
    }

    private func perform(id: String, method: String, url: String, headersJson: String, body: String) {
        var done: [String: Any] = ["id": id]
        defer {
            if let data = try? JSONSerialization.data(withJSONObject: done),
               let lit = String(data: data, encoding: .utf8) {
                // 主框 evaluate 到不了跨域 iframe；广播 postMessage，藏品页（personal-center）才能收完。
                let js = """
                (function(payload){
                  function deliver(w){
                    try{ if(w.__iboxFireNetDone) w.__iboxFireNetDone(payload); }catch(e){}
                    var fs; try{ fs=w.frames; }catch(e1){ return; }
                    for(var i=0;i<fs.length;i++){
                      try{ fs[i].postMessage({__iboxFireNetRes:1,payload:payload},'*'); }catch(e2){}
                      try{ deliver(fs[i]); }catch(e3){}
                    }
                  }
                  deliver(window);
                })(\(Self.jsQuote(lit)))
                """
                DispatchQueue.main.async { [weak self] in
                    self?.webView?.evaluateJavaScript(js, completionHandler: nil)
                }
            }
        }
        guard let u = URL(string: url) else {
            done["status"] = 0
            done["body"] = ""
            done["headers"] = [String: String]()
            done["err"] = "bad url"
            return
        }
        var req = URLRequest(url: u, timeoutInterval: 45)
        req.httpMethod = method
        if let hdrData = headersJson.data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: hdrData) as? [String: Any] {
            for (k, v) in obj {
                let lk = k.lowercased()
                if lk == "host" || lk == "content-length" || lk == "accept-encoding" { continue }
                if let s = v as? String, !s.isEmpty { req.setValue(s, forHTTPHeaderField: k) }
            }
        }
        // 对齐 Android H5ApiBridge：只补 Origin/Referer，勿擅自加 Authorization / app-version
        // （旧版曾注入 3.0.2，藏品页会卡在加载中）
        if req.value(forHTTPHeaderField: "Origin") == nil {
            req.setValue(SharedPrefsPack.h5Origin, forHTTPHeaderField: "Origin")
        }
        if req.value(forHTTPHeaderField: "Referer") == nil {
            req.setValue(SharedPrefsPack.h5Boot, forHTTPHeaderField: "Referer")
        }
        let hasBody = method != "GET" && method != "HEAD"
        if hasBody {
            let b64 = req.value(forHTTPHeaderField: "X-Ibox-Body-B64") == "1"
            req.setValue(nil, forHTTPHeaderField: "X-Ibox-Body-B64")
            if b64, let raw = Data(base64Encoded: body) {
                req.httpBody = raw
            } else {
                req.httpBody = body.data(using: .utf8)
            }
            if req.value(forHTTPHeaderField: "Content-Type") == nil {
                req.setValue("application/json;charset=UTF-8", forHTTPHeaderField: "Content-Type")
            }
        }
        do {
            let (data, resp) = try session.syncData(for: req)
            let http = resp as? HTTPURLResponse
            var rh: [String: String] = [:]
            http?.allHeaderFields.forEach { k, v in
                rh["\(k)"] = "\(v)"
            }
            done["status"] = http?.statusCode ?? 0
            done["body"] = data.base64EncodedString()
            done["headers"] = rh
            done["err"] = ""
        } catch {
            done["status"] = 0
            done["body"] = ""
            done["headers"] = [String: String]()
            done["err"] = error.localizedDescription
        }
    }

    private static func jsQuote(_ s: String) -> String {
        let data = try? JSONSerialization.data(withJSONObject: s, options: [.fragmentsAllowed])
        return String(data: data ?? Data("\"\"".utf8), encoding: .utf8) ?? "\"\""
    }

    /// HTML &lt;head&gt; 包裹（旧 loadHTMLString 路径）
    static func bootScript() -> String {
        "<script>\n\(bootScriptSource)\n</script>"
    }

    /// WKUserScript / evaluate 用（无 script 标签）
    static var bootScriptSource: String {
        """
        (function(){
          if (window.__iboxFireNetPatched) return;
          window.__iboxFireNetPatched = true;
          // 对齐 APK：仅主框走原生桥；#/webview 内跨域 iframe（藏品）直连 CORS，避免回灌丢包卡死
          var inChildFrame = false;
          try { inChildFrame = window.self !== window.top; } catch (e0) { inChildFrame = true; }
          window.IboxFireNet = {
            request: function(id, method, url, headersJson, body){
              try {
                window.webkit.messageHandlers.IboxFireNet.postMessage({
                  id: String(id||''),
                  method: String(method||'GET'),
                  url: String(url||''),
                  headers: String(headersJson||'{}'),
                  body: body == null ? '' : String(body)
                });
              } catch (e) {}
            }
          };
          var RE = /^https:\\/\\/(sail-api\\.ibox\\.art)(\\/|$)/i;
          var pending = {};
          window.__iboxFireNetDone = function(raw){
            try{
              var o = (typeof raw === 'string') ? JSON.parse(raw) : raw;
              var p = pending[o.id];
              if (!p) return;
              delete pending[o.id];
              if (o.err && !o.status) { p.reject(String(o.err)); return; }
              var bin = '';
              try { bin = atob(o.body || ''); } catch (e) { bin = ''; }
              p.resolve({ status: o.status|0, body: bin, headers: o.headers || {} });
            }catch(e){}
          };
          // 跨域 iframe：原生只能 evaluate 主框，靠 postMessage 回灌本框 pending（主框请求兜底）
          if (!window.__iboxFireNetResHooked) {
            window.__iboxFireNetResHooked = true;
            window.addEventListener('message', function(ev){
              try{
                var d = ev && ev.data;
                if (!d || d.__iboxFireNetRes !== 1) return;
                if (typeof window.__iboxFireNetDone === 'function') window.__iboxFireNetDone(d.payload);
              }catch(e){}
            });
            window.addEventListener('message', function(ev){
              try{
                var d = ev && ev.data;
                if (!d || d.__iboxDiagPing !== 1) return;
                var text = (typeof window.__iboxDiagText === 'function') ? window.__iboxDiagText() : '';
                if (window.parent && window.parent !== window) {
                  window.parent.postMessage({__iboxDiagReport:1, text: text, href: String(location.href||'')}, '*');
                }
              }catch(e){}
            });
          }
          window.__iboxApiLog = window.__iboxApiLog || [];
          window.__iboxPendMap = window.__iboxPendMap || {};
          function shortUrl(url){
            var s = String(url||'')
              .replace(/^https:\\/\\/sail-api\\.ibox\\.art/i,'')
              .replace(/^https:\\/\\/personal-center\\.ibox\\.art/i,'[pc]')
              .replace(/^https:\\/\\/[^/]+/i, function(m){ return '['+m.replace(/^https:\\/\\//i,'')+']'; });
            if (s.length > 90) s = s.slice(0, 90) + '…';
            return s;
          }
          function interesting(url){
            return /digital-collection|orders|order|subscription|personal-center|refresh-token|logout|auth/i.test(String(url||''));
          }
          function pushLog(line){
            try{
              window.__iboxApiLog.push(line);
              if (window.__iboxApiLog.length > 10) window.__iboxApiLog.shift();
              window.__iboxLastApi = line;
            }catch(e){}
          }
          function noteStart(kind, method, url, id){
            try{
              var line = kind + '›' + (method||'GET') + ' ' + shortUrl(url);
              window.__iboxPendMap[id||line] = { t: Date.now(), line: line };
              if (interesting(url)) pushLog(line + ' …');
            }catch(e){}
          }
          function noteEnd(kind, method, url, status, err, id){
            try{
              if (id && window.__iboxPendMap[id]) delete window.__iboxPendMap[id];
              var line = kind + ' ' + (method||'GET') + ' ' + shortUrl(url) + ' -> ' + (status|0) + (err ? (' '+String(err).slice(0,40)) : '');
              pushLog(line);
            }catch(e){}
          }
          function pendSummary(){
            try{
              var keys = Object.keys(window.__iboxPendMap||{});
              if (!keys.length) return 'pend=0';
              var now = Date.now(), hung = [];
              for (var i=0;i<keys.length;i++){
                var it = window.__iboxPendMap[keys[i]];
                if (!it) continue;
                var age = Math.round((now - it.t)/1000);
                if (age >= 2) hung.push((it.line||keys[i]) + '@'+age+'s');
              }
              return 'pend='+keys.length + (hung.length ? (' hung:'+hung.slice(-2).join(';')) : '');
            }catch(e){ return 'pend=?'; }
          }
          window.__iboxDiagText = function(){
            try{
              var logs = (window.__iboxApiLog||[]).slice(-6).join('\\n');
              return 'frame='+(inChildFrame?'child':'main') +
                '\\nhash='+(location.hash||'') +
                '\\n' + pendSummary() +
                '\\nbridge='+(window.IboxFireNet?'ok':'miss') +
                '\\nproxy='+(inChildFrame?'off':'on') +
                '\\n---\\n' + logs;
            }catch(e){ return 'diag-err'; }
          };
          function bridge(method, url, headers, body){
            return new Promise(function(resolve, reject){
              if (!window.IboxFireNet || !window.IboxFireNet.request) {
                reject('IboxFireNet missing');
                return;
              }
              var id = 'n' + Date.now().toString(36) + Math.random().toString(36).slice(2, 8);
              noteStart('B', method, url, id);
              pending[id] = {
                resolve: function(r){ noteEnd('B', method, url, r && r.status, '', id); resolve(r); },
                reject: function(e){ noteEnd('B', method, url, 0, String(e||''), id); reject(e); }
              };
              var bodyStr = '';
              if (body != null && body !== undefined) {
                if (typeof body === 'string') bodyStr = body;
                else if (body && body.buffer && body.byteLength != null) {
                  var u8 = body instanceof Uint8Array ? body : new Uint8Array(body);
                  var s = '';
                  for (var i = 0; i < u8.length; i++) s += String.fromCharCode(u8[i]);
                  bodyStr = btoa(s);
                  headers = Object.assign({}, headers, { 'X-Ibox-Body-B64': '1' });
                } else {
                  try { bodyStr = String(body); } catch (e2) { bodyStr = ''; }
                }
              }
              try {
                window.IboxFireNet.request(id, method || 'GET', url, JSON.stringify(headers || {}), bodyStr);
              } catch (e3) {
                delete pending[id];
                if (window.__iboxPendMap[id]) delete window.__iboxPendMap[id];
                reject(String(e3 && e3.message ? e3.message : e3));
              }
            });
          }
          function applyXhrResult(xhr, r){
            var body = r.body || '';
            try {
              Object.defineProperty(xhr, 'readyState', { configurable: true, get: function(){ return 4; } });
              Object.defineProperty(xhr, 'status', { configurable: true, get: function(){ return r.status|0; } });
              Object.defineProperty(xhr, 'statusText', { configurable: true, get: function(){ return (r.status|0) ? 'OK' : 'error'; } });
              Object.defineProperty(xhr, 'responseURL', { configurable: true, get: function(){ return xhr.__iboxUrl || ''; } });
              Object.defineProperty(xhr, 'responseText', { configurable: true, get: function(){ return body; } });
              var respVal = body;
              var rt = xhr.responseType || '';
              if (rt === 'arraybuffer' || rt === 'moz-chunked-arraybuffer') {
                var buf = new ArrayBuffer(body.length);
                var view = new Uint8Array(buf);
                for (var i = 0; i < body.length; i++) view[i] = body.charCodeAt(i) & 0xff;
                respVal = buf;
              } else if (rt === 'json') {
                try { respVal = body ? JSON.parse(body) : null; } catch (e0) { respVal = null; }
              } else if (rt === 'blob') {
                var ab = new ArrayBuffer(body.length);
                var v2 = new Uint8Array(ab);
                for (var j = 0; j < body.length; j++) v2[j] = body.charCodeAt(j) & 0xff;
                respVal = new Blob([ab]);
              }
              Object.defineProperty(xhr, 'response', { configurable: true, get: function(){ return respVal; } });
              xhr.getAllResponseHeaders = function(){
                var h = r.headers || {}, out = [];
                for (var k in h) if (Object.prototype.hasOwnProperty.call(h, k)) out.push(k + ': ' + h[k]);
                return out.join('\\r\\n');
              };
              xhr.getResponseHeader = function(name){
                var h = r.headers || {}, l = String(name||'').toLowerCase();
                for (var k in h) if (String(k).toLowerCase() === l) return h[k];
                return null;
              };
            } catch (e) {}
            try { if (typeof xhr.onreadystatechange === 'function') xhr.onreadystatechange(); } catch (e1) {}
            try { if (typeof xhr.onload === 'function') xhr.onload(); } catch (e2) {}
            // Flutter Dio/http 常走 addEventListener，仅设 onload 不够 → 首页骨架永不结束
            try { xhr.dispatchEvent && xhr.dispatchEvent(new Event('readystatechange')); } catch (e3) {}
            try { xhr.dispatchEvent && xhr.dispatchEvent(new Event('load')); } catch (e4) {}
            try { xhr.dispatchEvent && xhr.dispatchEvent(new Event('loadend')); } catch (e5) {}
          }
          var xo = XMLHttpRequest.prototype.open;
          var xs = XMLHttpRequest.prototype.send;
          var xh = XMLHttpRequest.prototype.setRequestHeader;
          XMLHttpRequest.prototype.open = function(method, url){
            this.__iboxUrl = String(url || '');
            this.__iboxMethod = String(method || 'GET');
            this.__iboxHeaders = {};
            this.__iboxProxy = !inChildFrame && RE.test(this.__iboxUrl);
            if (this.__iboxProxy) {
              return xo.call(this, method, 'https://h5.ibox.art/__ibox_net_stub__', arguments[2] !== false);
            }
            return xo.apply(this, arguments);
          };
          XMLHttpRequest.prototype.setRequestHeader = function(k, v){
            if (this.__iboxProxy) { this.__iboxHeaders[k] = v; return; }
            return xh.apply(this, arguments);
          };
          XMLHttpRequest.prototype.send = function(body){
            var self = this;
            if (!this.__iboxProxy) {
              // 直连请求也记日志（藏品若走非 sail-api 主机可看见）
              if (interesting(this.__iboxUrl)) {
                var did = 'd'+Date.now().toString(36)+Math.random().toString(36).slice(2,6);
                noteStart('D', this.__iboxMethod, this.__iboxUrl, did);
                var _on = this.onreadystatechange;
                this.onreadystatechange = function(){
                  try{
                    if (self.readyState === 4) noteEnd('D', self.__iboxMethod, self.__iboxUrl, self.status, '', did);
                  }catch(e){}
                  if (typeof _on === 'function') try{ _on.apply(this, arguments); }catch(e2){}
                };
              }
              return xs.apply(this, arguments);
            }
            bridge(this.__iboxMethod, this.__iboxUrl, this.__iboxHeaders, body).then(function(r){
              applyXhrResult(self, r);
            }).catch(function(err){
              try {
                Object.defineProperty(self, 'readyState', { configurable: true, get: function(){ return 4; } });
                Object.defineProperty(self, 'status', { configurable: true, get: function(){ return 0; } });
              } catch (e) {}
              try { if (typeof self.onerror === 'function') self.onerror(); } catch (e1) {}
              try { if (typeof self.onreadystatechange === 'function') self.onreadystatechange(); } catch (e2) {}
              try { self.dispatchEvent && self.dispatchEvent(new Event('error')); } catch (e3) {}
            });
          };
          if (window.fetch) {
            var ofetch = window.fetch.bind(window);
            window.fetch = function(input, init){
              init = init || {};
              var url = typeof input === 'string' ? input : (input && input.url) || '';
              var useProxy = !inChildFrame && RE.test(url);
              if (!useProxy) {
                if (interesting(url)) {
                  var did2 = 'f'+Date.now().toString(36)+Math.random().toString(36).slice(2,6);
                  var method0 = ((init.method)||'GET').toUpperCase();
                  noteStart('D', method0, url, did2);
                  return ofetch(input, init).then(function(resp){
                    noteEnd('D', method0, url, resp && resp.status, '', did2);
                    return resp;
                  }).catch(function(e){
                    noteEnd('D', method0, url, 0, String(e&&e.message||e), did2);
                    throw e;
                  });
                }
                return ofetch(input, init);
              }
              var method = (init.method || 'GET').toUpperCase();
              var headers = {};
              try {
                var h = init.headers;
                if (h && h.forEach) h.forEach(function(v, k){ headers[k] = v; });
                else if (h && typeof h === 'object') {
                  for (var k in h) if (Object.prototype.hasOwnProperty.call(h, k)) headers[k] = h[k];
                }
              } catch (e) {}
              return bridge(method, url, headers, init.body).then(function(r){
                var u8 = new Uint8Array(r.body.length);
                for (var i = 0; i < r.body.length; i++) u8[i] = r.body.charCodeAt(i) & 0xff;
                return new Response(u8, { status: r.status || 200, statusText: 'OK', headers: r.headers || {} });
              });
            };
          }
        })();
        """
    }
}

private extension URLSession {
    func syncData(for request: URLRequest) throws -> (Data, URLResponse) {
        var outData: Data?
        var outResp: URLResponse?
        var outErr: Error?
        let sem = DispatchSemaphore(value: 0)
        let task = dataTask(with: request) { data, resp, err in
            outData = data
            outResp = resp
            outErr = err
            sem.signal()
        }
        task.resume()
        _ = sem.wait(timeout: .now() + 50)
        if let outErr { throw outErr }
        guard let outData, let outResp else {
            throw NSError(domain: "h5", code: -1, userInfo: [NSLocalizedDescriptionKey: "empty response"])
        }
        return (outData, outResp)
    }
}
