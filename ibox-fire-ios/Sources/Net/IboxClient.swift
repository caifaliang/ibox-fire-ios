import Foundation

enum DeviceIdMode {
    case random
    case stableMD5
    case hash
}

/// 对齐 Android `IboxClient`。
final class IboxClient: @unchecked Sendable {
    private let host = "https://sail-api.ibox.art"
    private let rawToken: String
    private let auth: String
    let deviceId: String
    let modeLabel: String
    /// 本机持仓活扫：对齐 warehouse 探针（无 channel + app 3.0.13）
    private let liveHoldHeaders: Bool
    private let http: ProxyURLSession

    init(
        token: String,
        proxyLine: String? = nil,
        connectMs: Double = 6_000,
        readMs: Double = 8_000,
        deviceIdMode: DeviceIdMode = .random,
        liveHoldHeaders: Bool = false
    ) {
        let raw = JwtUtil.normalize(token)
        self.rawToken = raw
        self.auth = JwtUtil.bearer(raw)
        self.liveHoldHeaders = liveHoldHeaders
        switch deviceIdMode {
        case .random:
            deviceId = UUID().uuidString.lowercased()
            modeLabel = "随机UUID"
        case .stableMD5:
            deviceId = Self.makeDeviceId(raw)
            modeLabel = "稳定MD5"
        case .hash:
            deviceId = Self.hashDeviceId(raw)
            modeLabel = "Hash派生"
        }
        // URLSession 无独立 connect 超时；用 readMs 对齐 Android readTimeout
        _ = connectMs
        http = ProxyURLSession(proxyLine: proxyLine, timeout: readMs / 1000.0)
    }

    /// 对齐 App / 网站 `talos_` + md5(jwt)
    static func installationId(_ token: String) -> String {
        let t = JwtUtil.normalize(token).isEmpty ? "ibox" : JwtUtil.normalize(token)
        return "talos_\(md5Hex(t))"
    }

    /// 对齐 backend `_make_device_id` / Android `makeDeviceId`
    static func makeDeviceId(_ token: String) -> String {
        let t = JwtUtil.normalize(token).isEmpty ? "ibox" : JwtUtil.normalize(token)
        let m = md5Hex(t)
        let a = String(m.prefix(12))
        let b = String(m.dropFirst(12).prefix(4))
        let c = String(m.dropFirst(16).prefix(4))
        let d = String(m.dropFirst(20).prefix(4))
        let e = String(m.dropFirst(24).prefix(8))
        return "\(a)-\(b)-5\(c)-8\(d)-\(e)"
    }

    static func hashDeviceId(_ token: String) -> String {
        let raw = JwtUtil.normalize(token)
        // Best-effort; Kotlin Int.hashCode ≠ Swift. Prefer STABLE_MD5 in production.
        var hasher = Hasher()
        hasher.combine(raw)
        let h1 = UInt32(bitPattern: Int32(truncatingIfNeeded: hasher.finalize()))
        let h2 = md5Hex(String(raw.prefix(16)))
        let h3 = md5Hex(String(raw.suffix(16)))
        let parts = [
            String(h1, radix: 16).leftPad(to: 8, with: "0"),
            String(raw.count, radix: 16).leftPad(to: 8, with: "0"),
            String(h2.prefix(8)),
            String(h3.prefix(8))
        ].joined()
        let p = parts.padding(toLength: 32, withPad: "0", startingAt: 0)
        return "\(p.prefix(8))-\(p.dropFirst(8).prefix(4))-\(p.dropFirst(12).prefix(4))-\(p.dropFirst(16).prefix(4))-\(p.dropFirst(20).prefix(12))"
    }

    private static func isSynthGo(_ path: String) -> Bool {
        path.hasPrefix("/ibox-synthesis-service-go")
    }

    private func headerMap(for path: String) -> [String: String] {
        var h: [String: String] = [
            "Authorization": auth,
            "platform-type": "1",
            "device-id": deviceId,
            "msg-id": UUID().uuidString.lowercased() + "_android",
            "User-Agent": "Dart/3.11 (dart:io)",
            "accept": "application/json"
        ]
        // 活扫 other 路径：勿带 channel，版本对齐 3.0.13（与后端探针一致）
        if liveHoldHeaders {
            h["app-version-number"] = "30013"
            h["app-version"] = "3.0.13"
            h["Content-Type"] = "application/json;charset=UTF-8"
            return h
        }
        h["channel"] = "website"
        if Self.isSynthGo(path) {
            h["app-version-number"] = "30013"
            h["app-version"] = "3.0.13"
            h["Content-Type"] = "application/json"
            h["x-installation-id"] = Self.installationId(rawToken)
        } else {
            h["app-version-number"] = "30002"
            h["app-version"] = "3.0.2"
            h["Content-Type"] = "application/json;charset=UTF-8"
        }
        return h
    }

    func get(_ path: String) async -> [String: Any] {
        do {
            return try await getThrowing(path)
        } catch {
            return ["code": -1, "message": error.localizedDescription]
        }
    }

    /// 传输失败抛错（对齐 Android OkHttp）；业务 JSON 仍以字典返回。
    func getThrowing(_ path: String) async throws -> [String: Any] {
        let p = path.hasPrefix("/") ? path : "/\(path)"
        guard let url = URL(string: host + p) else {
            return ["code": -1, "message": "bad url"]
        }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        headerMap(for: p).forEach { req.setValue($0.value, forHTTPHeaderField: $0.key) }
        return try await execThrowing(req)
    }

    func postJson(_ path: String, body: [String: Any]) async -> [String: Any] {
        do {
            return try await postJsonThrowing(path, body: body)
        } catch {
            return ["code": -1, "message": error.localizedDescription]
        }
    }

    /// 对齐 Android：body 仍走 `encryptBody`；synth-go 仅头差异（3.0.13 + x-installation-id）。
    func postJsonThrowing(_ path: String, body: [String: Any]) async throws -> [String: Any] {
        // Int64 直接进 JSONSerialization 常非法/变 Double；统一 NSNumber，大 ID 用手写十进制。
        let plain = Self.jsonPlain(body)
        let enc = try IboxCrypto.encryptBody(plain)
        return try await postRawThrowing(path, encryptedBody: enc)
    }

    /// 生成与 Android `JSONObject.toString()` 一致的 JSON：Int64 为整数字面量。
    private static func jsonPlain(_ body: [String: Any]) -> String {
        var norm: [String: Any] = [:]
        for (k, v) in body {
            norm[k] = normalizeJSONValue(v)
        }
        if JSONSerialization.isValidJSONObject(norm),
           let data = try? JSONSerialization.data(withJSONObject: norm),
           let s = String(data: data, encoding: .utf8) {
            return s
        }
        // 兜底：逐字段拼（保证 digitalCollectionId 等为大整型字面量）
        var parts: [String] = []
        for (k, v) in body.sorted(by: { $0.key < $1.key }) {
            parts.append("\"\(k)\":\(jsonLiteral(v))")
        }
        return "{" + parts.joined(separator: ",") + "}"
    }

    private static func normalizeJSONValue(_ v: Any) -> Any {
        if let i = v as? Int64 { return NSNumber(value: i) }
        if let i = v as? Int { return NSNumber(value: i) }
        if let i = v as? UInt64 { return NSNumber(value: i) }
        if let a = v as? [Any] { return a.map { normalizeJSONValue($0) } }
        if let d = v as? [String: Any] {
            var out: [String: Any] = [:]
            for (k, x) in d { out[k] = normalizeJSONValue(x) }
            return out
        }
        return v
    }

    private static func jsonLiteral(_ v: Any) -> String {
        if v is NSNull { return "null" }
        if let b = v as? Bool { return b ? "true" : "false" }
        if let i = v as? Int64 { return String(i) }
        if let i = v as? Int { return String(i) }
        if let i = v as? UInt64 { return String(i) }
        if let n = v as? NSNumber {
            // 布尔 NSNumber 与整数区分
            if CFGetTypeID(n) == CFBooleanGetTypeID() {
                return n.boolValue ? "true" : "false"
            }
            let s = n.stringValue
            if Int64(s) != nil || Double(s) != nil { return s }
            return String(n.doubleValue)
        }
        if let s = v as? String {
            let esc = s
                .replacingOccurrences(of: "\\", with: "\\\\")
                .replacingOccurrences(of: "\"", with: "\\\"")
                .replacingOccurrences(of: "\n", with: "\\n")
                .replacingOccurrences(of: "\r", with: "\\r")
            return "\"\(esc)\""
        }
        if let a = v as? [Any] {
            return "[" + a.map { jsonLiteral($0) }.joined(separator: ",") + "]"
        }
        if let d = v as? [String: Any] {
            let parts = d.keys.sorted().map { "\"\($0)\":\(jsonLiteral(d[$0]!))" }
            return "{" + parts.joined(separator: ",") + "}"
        }
        return "null"
    }

    func postRaw(_ path: String, encryptedBody: String) async -> [String: Any] {
        do {
            return try await postRawThrowing(path, encryptedBody: encryptedBody)
        } catch {
            return ["code": -1, "message": error.localizedDescription]
        }
    }

    func postRawThrowing(_ path: String, encryptedBody: String) async throws -> [String: Any] {
        let p = path.hasPrefix("/") ? path : "/\(path)"
        guard let url = URL(string: host + p) else {
            return ["code": -1, "message": "bad url"]
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.httpBody = Data(encryptedBody.utf8)
        headerMap(for: p).forEach { req.setValue($0.value, forHTTPHeaderField: $0.key) }
        return try await execThrowing(req)
    }

    private func execThrowing(_ req: URLRequest) async throws -> [String: Any] {
        let (data, resp) = try await http.data(for: req)
        let status = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if status == 401 || status == 403 || status == 429 {
            return ["code": status, "message": "HTTP \(status)"]
        }
        let text = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if text.isEmpty { return ["code": -1, "message": "empty"] }
        if text.hasPrefix("<") { return ["code": status, "message": "HTML \(status)"] }
        guard var obj = try JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String: Any] else {
            return ["code": -1, "message": String(text.prefix(60))]
        }
        if obj["encryptKey"] != nil {
            let plain = try IboxCrypto.decryptResponse(text)
            obj = (try JSONSerialization.jsonObject(with: Data(plain.utf8)) as? [String: Any]) ?? obj
        }
        return obj
    }
}

extension String {
    func leftPad(to len: Int, with ch: Character) -> String {
        if count >= len { return self }
        return String(repeating: String(ch), count: len - count) + self
    }
}
