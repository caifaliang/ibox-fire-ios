import Foundation

/// 本机极验票据 + 发短信 / 验证码登录 / access 续期。
/// 优先本机直连 sail-api；oh5 短超时回退。
enum LocalSailAuth {
    static let captchaId = "0d4b08eac1cbdcad36bbf607c5bf3e1b"
    private static let directHost = "https://sail-api.ibox.art"
    private static var preferredHost = "https://m.iboxai.top/oh5-api/sail-api.ibox.art"
    /// 对齐官方 App HAR（短信登录 / 续期）
    private static let appVersion = "3.0.19"
    private static let appVersionNumber = "30019"
    private static let lock = NSLock()

    struct LoginResult {
        let token: String
        let uid: Int64
        let refreshToken: String
        let expiredAtMs: Int64
        let refreshExpiredAtMs: Int64
    }

    struct RefreshResult {
        let token: String
        let refreshToken: String
        let expiredAtMs: Int64
        let refreshExpiredAtMs: Int64
    }

    static func configureFromSiteBase(_ siteBase: String) {
        let raw = siteBase.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        var root = raw
        if root.hasSuffix("/api") {
            root = String(root.dropLast(4))
        } else if let r = raw.components(separatedBy: "/api").first, !r.isEmpty {
            root = r
        }
        if root.isEmpty { root = "https://m.iboxai.top" }
        lock.lock()
        preferredHost = root + "/oh5-api/sail-api.ibox.art"
        lock.unlock()
    }

    /// 直连优先，再 oh5
    private static func hosts() -> [String] {
        lock.lock()
        let pref = preferredHost
        lock.unlock()
        var out: [String] = [directHost]
        if !pref.isEmpty, pref != directHost { out.append(pref) }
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

    static func loginVerify(phone: String, code: String, deviceId: String) async throws -> LoginResult {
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
        let refresh = ((d["refreshToken"] as? String) ?? (d["refresh_token"] as? String) ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let expiredAt = JSONX.int64Val(d["expiredAt"]) ?? JSONX.int64Val(d["expired_at"]) ?? 0
        let refreshExpired = JSONX.int64Val(d["refreshExpiredAt"]) ?? JSONX.int64Val(d["refresh_expired_at"]) ?? 0
        return LoginResult(
            token: tok,
            uid: uid,
            refreshToken: refresh,
            expiredAtMs: expiredAt,
            refreshExpiredAtMs: refreshExpired
        )
    }

    /// 用 refresh 换新 access。成功后须换存新 refresh（一次性）。
    /// 业务码 200112 / 「登录已失效」视为续期票作废。
    static func refreshAccess(refreshToken: String, deviceId: String) async throws -> RefreshResult {
        let rt = refreshToken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !rt.isEmpty else { throw err("缺少 refresh_token") }
        var did = deviceId.trimmingCharacters(in: .whitespacesAndNewlines)
        if did.isEmpty {
            did = "dev_" + UUID().uuidString.replacingOccurrences(of: "-", with: "")
        }
        let bodyObj: [String: Any] = ["refreshToken": rt]
        let body = try JSONSerialization.data(withJSONObject: bodyObj)
        let bodyStr = String(data: body, encoding: .utf8) ?? "{}"
        let data = try await postRefresh(body: bodyStr, deviceId: did)
        let biz = JSONX.int64Val(data["code"]) ?? -1
        let msg = ((data["message"] as? String) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if biz != 0 {
            let dead = biz == 200112 || biz == 401
                || msg.contains("登录已失效")
                || msg.contains("别处登录")
                || msg.contains("其他地方登录")
            if dead {
                throw err("AUTH_EXPIRED:\(msg.isEmpty ? "续期票失效" : msg)")
            }
            throw err(msg.isEmpty ? "续期失败(\(biz))" : msg)
        }
        guard let d = data["data"] as? [String: Any] else { throw err("续期成功但无 data") }
        let tokRaw = (d["token"] as? String) ?? (d["accessToken"] as? String) ?? ""
        let tok = JwtUtil.normalize(tokRaw)
        guard !tok.isEmpty else { throw err("续期成功但未返回 Token") }
        let newRt = ((d["refreshToken"] as? String) ?? (d["refresh_token"] as? String) ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let expiredAt = JSONX.int64Val(d["expiredAt"]) ?? JSONX.int64Val(d["expired_at"]) ?? 0
        let refreshExpired = JSONX.int64Val(d["refreshExpiredAt"]) ?? JSONX.int64Val(d["refresh_expired_at"]) ?? 0
        return RefreshResult(
            token: tok,
            refreshToken: newRt.isEmpty ? rt : newRt,
            expiredAtMs: expiredAt,
            refreshExpiredAtMs: refreshExpired
        )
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
                return try await post(host: host, path: path, body: body, deviceId: deviceId, forRefresh: false)
            } catch {
                last = error
            }
        }
        throw last ?? err("发码失败")
    }

    private static func postRefresh(body: String, deviceId: String) async throws -> [String: Any] {
        let path = "/personal-center-service/refresh-token"
        var last: Error?
        for host in hosts() {
            do {
                return try await post(host: host, path: path, body: body, deviceId: deviceId, forRefresh: true)
            } catch {
                last = error
            }
        }
        throw last ?? err("续期失败")
    }

    private static func post(
        host: String,
        path: String,
        body: String,
        deviceId: String,
        forRefresh: Bool
    ) async throws -> [String: Any] {
        let p = path.hasPrefix("/") ? path : "/\(path)"
        guard let url = URL(string: host + p) else { throw err("坏 URL") }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        let viaOh5 = host.contains("/oh5-api/")
        if forRefresh {
            req.timeoutInterval = 15
        } else if viaOh5 {
            req.timeoutInterval = 12
        } else {
            req.timeoutInterval = 20
        }
        req.httpBody = body.data(using: .utf8)
        req.setValue(
            forRefresh ? "application/json" : "application/json;charset=UTF-8",
            forHTTPHeaderField: "Content-Type"
        )
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("Dart/3.11 (dart:io)", forHTTPHeaderField: "User-Agent")
        req.setValue("1", forHTTPHeaderField: "platform-type")
        req.setValue(deviceId, forHTTPHeaderField: "device-id")
        req.setValue(deviceId, forHTTPHeaderField: "DEVICE-ID")
        req.setValue(UUID().uuidString + "_ios", forHTTPHeaderField: "msg-id")
        req.setValue(appVersion, forHTTPHeaderField: "app-version")
        req.setValue(appVersionNumber, forHTTPHeaderField: "app-version-number")
        req.setValue("https://h5.ibox.art", forHTTPHeaderField: "Origin")
        req.setValue("https://h5.ibox.art/", forHTTPHeaderField: "Referer")
        if forRefresh {
            req.setValue("website", forHTTPHeaderField: "channel")
        }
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
