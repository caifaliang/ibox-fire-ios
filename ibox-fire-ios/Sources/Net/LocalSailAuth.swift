import Foundation

/// 本机极验票据 + 发短信 / 验证码登录。
/// 默认走站点 `/oh5-api/sail-api…`（与网站一致），直连作回退。
enum LocalSailAuth {
    static let captchaId = "0d4b08eac1cbdcad36bbf607c5bf3e1b"
    private static let directHost = "https://sail-api.ibox.art"
    private static var preferredHost = "https://ai.iboxai.top/oh5-api/sail-api.ibox.art"
    private static let lock = NSLock()

    static func configureFromSiteBase(_ siteBase: String) {
        let raw = siteBase.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        var root = raw
        if root.hasSuffix("/api") {
            root = String(root.dropLast(4))
        } else if let r = raw.components(separatedBy: "/api").first, !r.isEmpty {
            root = r
        }
        if root.isEmpty { root = "https://ai.iboxai.top" }
        lock.lock()
        preferredHost = root + "/oh5-api/sail-api.ibox.art"
        lock.unlock()
    }

    private static func hosts() -> [String] {
        lock.lock()
        let pref = preferredHost
        lock.unlock()
        var out: [String] = []
        if !pref.isEmpty { out.append(pref) }
        if pref != directHost { out.append(directHost) }
        return out
    }

    static func sendSms(phone: String, deviceId: String, ticket: Geetest4Ticket) async throws {
        let ph = phone.filter { !$0.isWhitespace }
        guard ph.count >= 11 else { throw err("请输入手机号") }
        let did = deviceId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard did.count >= 8 else { throw err("缺 DEVICE-ID") }
        let qs = [
            "captcha_id=\(enc(ticket.captchaId.isEmpty ? captchaId : ticket.captchaId))",
            "gen_time=\(enc(ticket.genTime))",
            "captcha_output=\(enc(ticket.captchaOutput))",
            "pass_token=\(enc(ticket.passToken))",
            "lot_number=\(enc(ticket.lotNumber))",
        ].joined(separator: "&")
        let plain = try JSONSerialization.data(withJSONObject: ["phone": ph, "smsType": 1])
        let encBody = try IboxCrypto.encryptBody(String(data: plain, encoding: .utf8) ?? "")
        let data = try await postWithFallback(path: "/sms-service/sms-messages?\(qs)", body: encBody, deviceId: did)
        let code = JSONX.int64Val(data["code"]) ?? -1
        guard code == 0 else {
            throw err((data["message"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? "短信发送失败")
        }
    }

    static func loginVerify(phone: String, code: String, deviceId: String) async throws -> (token: String, uid: Int64) {
        let ph = phone.filter { !$0.isWhitespace }
        let cd = code.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !ph.isEmpty, !cd.isEmpty else { throw err("请填写手机号和验证码") }
        let did = deviceId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard did.count >= 8 else { throw err("缺 DEVICE-ID") }
        let bodyObj: [String: Any] = ["phoneNumber": ph, "code": cd]
        let body = try JSONSerialization.data(withJSONObject: bodyObj)
        let bodyStr = String(data: body, encoding: .utf8) ?? "{}"
        let data = try await postWithFallback(path: "/box-server/api/v1/login/verify", body: bodyStr, deviceId: did)
        let biz = JSONX.int64Val(data["code"]) ?? -1
        if biz != 0 {
            let msg = (data["message"] as? String) ?? "登录失败"
            if msg.range(of: "DEVICE-ID", options: .caseInsensitive) != nil
                || msg.range(of: "device-id", options: .caseInsensitive) != nil {
                throw err("登录缺 DEVICE-ID，请重新获取验证码")
            }
            throw err(msg)
        }
        guard let d = data["data"] as? [String: Any] else { throw err("登录成功但无 data") }
        let ui = d["userInfo"] as? [String: Any]
        let tokRaw = (d["token"] as? String) ?? (d["accessToken"] as? String) ?? ""
        let tok = JwtUtil.normalize(tokRaw)
        guard !tok.isEmpty else { throw err("登录成功但未返回 Token") }
        let uid = JSONX.int64Val(ui?["userId"])
            ?? JSONX.int64Val(d["userId"])
            ?? JSONX.int64Val(d["bid"])
            ?? JwtUtil.uid(tok)
            ?? 0
        return (tok, uid)
    }

    /// 对齐 URLSearchParams：对查询值做严格百分号编码（勿用 urlQueryAllowed，会放过 +&=）。
    private static func enc(_ s: String) -> String {
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        return s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
    }

    private static func err(_ m: String) -> NSError {
        NSError(domain: "LocalSailAuth", code: 1, userInfo: [NSLocalizedDescriptionKey: String(m.prefix(80))])
    }

    private static func postWithFallback(path: String, body: String, deviceId: String) async throws -> [String: Any] {
        var last: Error?
        for host in hosts() {
            do {
                return try await post(host: host, path: path, body: body, deviceId: deviceId)
            } catch {
                last = error
            }
        }
        throw last ?? err("发码失败")
    }

    private static func post(host: String, path: String, body: String, deviceId: String) async throws -> [String: Any] {
        let p = path.hasPrefix("/") ? path : "/\(path)"
        guard let url = URL(string: host + p) else { throw err("坏 URL") }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 60
        req.httpBody = body.data(using: .utf8)
        req.setValue("application/json;charset=UTF-8", forHTTPHeaderField: "Content-Type")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("Dart/3.11 (dart:io)", forHTTPHeaderField: "User-Agent")
        req.setValue("1", forHTTPHeaderField: "platform-type")
        req.setValue(deviceId, forHTTPHeaderField: "device-id")
        req.setValue(deviceId, forHTTPHeaderField: "DEVICE-ID")
        req.setValue(UUID().uuidString + "_android", forHTTPHeaderField: "msg-id")
        req.setValue("3.0.13", forHTTPHeaderField: "app-version")
        req.setValue("30013", forHTTPHeaderField: "app-version-number")
        req.setValue("https://h5.ibox.art", forHTTPHeaderField: "Origin")
        req.setValue("https://h5.ibox.art/", forHTTPHeaderField: "Referer")
        let (raw, resp) = try await URLSession.shared.data(for: req)
        let text = String(data: raw, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if text.isEmpty {
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            throw err("空响应 HTTP\(code)")
        }
        var obj: [String: Any]
        if let o = try JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String: Any] {
            obj = o
        } else {
            throw err("响应非 JSON")
        }
        if obj["encryptKey"] != nil {
            let plain = try IboxCrypto.decryptResponse(text)
            guard let o = try JSONSerialization.jsonObject(with: Data(plain.utf8)) as? [String: Any] else {
                throw err("解密失败")
            }
            obj = o
        }
        return obj
    }
}
