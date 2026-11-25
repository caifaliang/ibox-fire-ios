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
struct Geetest4Sheet: View {
    var onResult: (Geetest4Outcome) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Geetest4WebView { outcome in
                onResult(outcome)
                dismiss()
            }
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
    }
}

private struct Geetest4WebView: UIViewRepresentable {
    var onResult: (Geetest4Outcome) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onResult: onResult) }

    func makeUIView(context: Context) -> WKWebView {
        let conf = WKWebViewConfiguration()
        conf.userContentController.add(context.coordinator, name: "iboxGt4")
        let wv = WKWebView(frame: .zero, configuration: conf)
        wv.navigationDelegate = context.coordinator
        if let url = Bundle.main.url(forResource: "gt4_bind", withExtension: "html") {
            wv.loadFileURL(url, allowingReadAccessTo: url.deletingLastPathComponent())
        } else {
            // Fallback inline if resource missing from bundle
            wv.loadHTMLString(Self.fallbackHTML, baseURL: URL(string: "https://static.geetest.com/"))
        }
        return wv
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKScriptMessageHandler, WKNavigationDelegate {
        let onResult: (Geetest4Outcome) -> Void
        private var done = false
        init(onResult: @escaping (Geetest4Outcome) -> Void) { self.onResult = onResult }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard !done, message.name == "iboxGt4" else { return }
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
                    done = true
                    onResult(.error("极验结果不完整"))
                    return
                }
                done = true
                onResult(.ok(Geetest4Ticket(
                    captchaId: cid,
                    lotNumber: lot,
                    captchaOutput: out,
                    passToken: pass,
                    genTime: gen
                )))
            case "cancel":
                done = true
                onResult(.cancelled)
            case "error":
                done = true
                let msg = (payload["message"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
                onResult(.error((msg?.isEmpty == false ? msg! : "极验失败")))
            default:
                break
            }
        }
    }

    private static let fallbackHTML = """
    <!doctype html><html><body><p>缺少 gt4_bind.html 资源</p></body></html>
    """
}
