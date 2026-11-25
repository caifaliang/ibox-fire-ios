import SwiftUI
import WebKit

struct Geetest4Ticket: Equatable {
    var captchaId: String
    var lotNumber: String
    var captchaOutput: String
    var passToken: String
    var genTime: String
}

enum Geetest4Outcome: Equatable {
    case ok(Geetest4Ticket)
    case cancelled
    case error(String)
}

/// 本机 Geetest4 bind 弹层（对齐网站 geetest4Ui / Android Geetest4Activity）。
/// 注意：必须用 https baseURL 加载 HTML；file:// 下 gt4 常能 init 但 showCaptcha 不出层。
struct Geetest4Sheet: View {
    var onResult: (Geetest4Outcome) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Geetest4WebView { outcome in
                onResult(outcome)
                dismiss()
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Color(UIColor.systemGray6))
            .navigationTitle("安全验证")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") {
                        onResult(.cancelled)
                        dismiss()
                    }
                }
            }
        }
        // 给极验浮层足够视口；过小 sheet 时 showCaptcha 容易空白
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
    }
}

private struct Geetest4WebView: UIViewRepresentable {
    var onResult: (Geetest4Outcome) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onResult: onResult) }

    func makeUIView(context: Context) -> WKWebView {
        let conf = WKWebViewConfiguration()
        conf.preferences.javaScriptCanOpenWindowsAutomatically = true
        conf.defaultWebpagePreferences.allowsContentJavaScript = true
        conf.allowsInlineMediaPlayback = true
        conf.userContentController.add(context.coordinator, name: "iboxGt4")

        let wv = WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 640), configuration: conf)
        wv.navigationDelegate = context.coordinator
        wv.uiDelegate = context.coordinator
        wv.isOpaque = false
        wv.backgroundColor = UIColor.systemGray6
        wv.scrollView.backgroundColor = UIColor.systemGray6
        wv.scrollView.contentInsetAdjustmentBehavior = .never

        // https base：避免 file:// 下极验 bind 浮层不弹出
        let html = Self.loadBundledHTML()
        let base = URL(string: "https://static.geetest.com/")!
        wv.loadHTMLString(html, baseURL: base)
        return wv
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        uiView.configuration.userContentController.removeScriptMessageHandler(forName: "iboxGt4")
    }

    private static func loadBundledHTML() -> String {
        if let url = Bundle.main.url(forResource: "gt4_bind", withExtension: "html"),
           let s = try? String(contentsOf: url, encoding: .utf8),
           !s.isEmpty {
            return s
        }
        return fallbackHTML
    }

    final class Coordinator: NSObject, WKScriptMessageHandler, WKNavigationDelegate, WKUIDelegate {
        let onResult: (Geetest4Outcome) -> Void
        private var done = false
        init(onResult: @escaping (Geetest4Outcome) -> Void) { self.onResult = onResult }

        private func finish(_ outcome: Geetest4Outcome) {
            guard !done else { return }
            done = true
            DispatchQueue.main.async { self.onResult(outcome) }
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard message.name == "iboxGt4" else { return }
            guard let body = message.body as? [String: Any] else { return }
            let type = body["type"] as? String ?? ""
            let payload = body["payload"] as? [String: Any] ?? [:]
            switch type {
            case "success":
                let lot = payload["lot_number"] as? String ?? ""
                let out = payload["captcha_output"] as? String ?? ""
                let pass = payload["pass_token"] as? String ?? ""
                let gen = payload["gen_time"] as? String ?? ""
                let cid = payload["captcha_id"] as? String ?? "0d4b08eac1cbdcad36bbf607c5bf3e1b"
                guard !lot.isEmpty, !out.isEmpty, !pass.isEmpty, !gen.isEmpty else {
                    finish(.error("极验结果不完整"))
                    return
                }
                finish(.ok(Geetest4Ticket(
                    captchaId: cid,
                    lotNumber: lot,
                    captchaOutput: out,
                    passToken: pass,
                    genTime: gen
                )))
            case "cancel":
                finish(.cancelled)
            case "error":
                let msg = (payload["message"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
                finish(.error((msg?.isEmpty == false ? msg! : "极验失败")))
            case "status":
                // 仅调试用，忽略
                break
            default:
                break
            }
        }

        func webView(
            _ webView: WKWebView,
            createWebViewWith configuration: WKWebViewConfiguration,
            for navigationAction: WKNavigationAction,
            windowFeatures: WKWindowFeatures
        ) -> WKWebView? {
            // 极验偶发 target=_blank；吞到当前 webview
            if navigationAction.targetFrame == nil, let url = navigationAction.request.url {
                webView.load(URLRequest(url: url))
            }
            return nil
        }
    }

    private static let fallbackHTML = """
    <!doctype html><html><body style="font-family:system-ui;padding:20px">
    <p>缺少 gt4_bind.html 资源</p></body></html>
    """
}
