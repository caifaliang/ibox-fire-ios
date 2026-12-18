import Foundation
import CryptoKit

enum JwtUtil {
    /// 鉴权失效统一文案（四端一致）
    static let authExpiredTip = "token已失效，请重新登陆"

    private static let jwtRegex = try! NSRegularExpression(
        pattern: #"eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+"#
    )

    /// 从脏粘贴中截取第一条 JWT（Authorization / JSON / 杂讯前后均可）
    static func extract(_ raw: String) -> String {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if text.isEmpty { return "" }
        if text.hasPrefix("{"), text.contains("eyJ") {
            if let data = text.data(using: .utf8),
               let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
                let d = (obj["data"] as? [String: Any]) ?? obj
                for k in ["accessToken", "access_token", "token"] {
                    if let s = d[k] as? String, !s.isEmpty {
                        let t = extract(s)
                        if !t.isEmpty { return t }
                    }
                }
            }
        }
        if let r = text.range(of: #"Authorization:\s*Bearer\s+(\S+)"#, options: [.regularExpression, .caseInsensitive]) {
            let rest = String(text[r])
            if let m = firstJwt(in: rest) { return m }
        }
        if let m = text.range(of: #"(?:^|[;\s])token=(eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+)"#, options: .regularExpression) {
            let s = String(text[m])
            if let j = firstJwt(in: s) { return j }
        }
        var stripped = text
        if stripped.lowercased().hasPrefix("bearer ") {
            stripped = String(stripped.dropFirst(7))
        }
        return firstJwt(in: stripped) ?? ""
    }

    private static func firstJwt(in s: String) -> String? {
        let range = NSRange(s.startIndex..<s.endIndex, in: s)
        guard let m = jwtRegex.firstMatch(in: s, range: range),
              let r = Range(m.range, in: s) else { return nil }
        return String(s[r])
    }

    static func normalize(_ token: String) -> String {
        let extracted = extract(token)
        if !extracted.isEmpty { return extracted }
        var t = token.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.lowercased().hasPrefix("bearer ") {
            t = String(t.dropFirst(7)).trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return t.filter { !$0.isWhitespace }
    }

    /// 从脏粘贴中取 refreshToken（登录 JSON / Cookie refreshToken=）。
    static func extractRefresh(_ raw: String) -> String {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if text.isEmpty { return "" }
        if text.hasPrefix("{"), text.contains("refreshToken") || text.contains("refresh_token") {
            if let data = text.data(using: .utf8),
               let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
                let d = (obj["data"] as? [String: Any]) ?? obj
                for k in ["refreshToken", "refresh_token"] {
                    if let s = d[k] as? String {
                        let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !t.isEmpty { return t }
                    }
                }
            }
        }
        if let m = text.range(
            of: #"(?:^|[;\s])refreshToken=([A-Za-z0-9._\-]+)"#,
            options: [.regularExpression, .caseInsensitive]
        ) {
            let s = String(text[m])
            if let eq = s.range(of: "=") {
                let v = String(s[eq.upperBound...]).trimmingCharacters(in: .whitespacesAndNewlines)
                if !v.isEmpty { return v }
            }
        }
        return ""
    }

    /// access 剩余毫秒；无 exp 视为 0
    static func leftMs(_ token: String) -> Int64 {
        guard let expSec = exp(token) else { return 0 }
        return expSec * 1000 - Int64(Date().timeIntervalSince1970 * 1000)
    }

    static func bearer(_ token: String) -> String {
        "Bearer \(normalize(token))"
    }

    private static func payload(_ token: String) -> [String: Any]? {
        let t = normalize(token)
        let parts = t.split(separator: ".")
        guard parts.count >= 2 else { return nil }
        var p = String(parts[1])
        while p.count % 4 != 0 { p += "=" }
        guard let data = Data(base64Encoded: p, options: [.ignoreUnknownCharacters])
                ?? Data(base64URLEncoded: p) else { return nil }
        return (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
    }

    static func uid(_ token: String) -> Int64? {
        guard let obj = payload(token) else { return nil }
        if let n = obj["userId"] as? NSNumber { return n.int64Value }
        if let s = obj["userId"] as? String { return Int64(s) }
        return nil
    }

    static func exp(_ token: String) -> Int64? {
        guard let obj = payload(token), let n = obj["exp"] as? NSNumber else { return nil }
        return n.int64Value
    }

    /// 按候选 claim 名取字符串（对齐 Android JwtUtil.claimString）
    static func claimString(_ token: String, _ keys: String...) -> String {
        guard let obj = payload(token) else { return "" }
        for k in keys {
            if let s = obj[k] as? String, !s.isEmpty { return s }
            if let n = obj[k] as? NSNumber { return n.stringValue }
        }
        return ""
    }

    static func isExpired(_ token: String, skewSec: Int64 = 30) -> Bool {
        guard let e = exp(token) else { return false }
        return Int64(Date().timeIntervalSince1970) >= e - skewSec
    }

    static func isAuthFail(code: Int64, message: String = "") -> Bool {
        if code == 401 { return true }
        let m = message.trimmingCharacters(in: .whitespacesAndNewlines)
        if m.isEmpty { return false }
        if m.localizedCaseInsensitiveContains("HTTP 403") { return false }
        let lower = m.lowercased()
        if lower.contains("unauthorized") { return true }
        if lower.contains("token") && (m.contains("过期") || m.contains("失效") || lower.contains("invalid") || lower.contains("expired")) {
            return true
        }
        return m.contains("登录过期") || m.contains("重新登录") || m.contains("重新登陆") || m.contains("未登录")
            || m.contains("鉴权") || m.contains("认证失败") || m.contains(authExpiredTip)
    }
}

extension Data {
    init?(base64URLEncoded str: String) {
        var s = str.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while s.count % 4 != 0 { s += "=" }
        self.init(base64Encoded: s)
    }
}

func todayFireAtEpochSec(h: Int, m: Int, s: Int) -> Int64 {
    var cal = Calendar.current
    cal.timeZone = TimeZone(identifier: "Asia/Shanghai") ?? .current
    var c = cal.dateComponents([.year, .month, .day], from: Date())
    c.hour = h; c.minute = m; c.second = s
    guard let d = cal.date(from: c) else { return Int64(Date().timeIntervalSince1970) }
    return Int64(d.timeIntervalSince1970)
}

func bjTimeHms(_ epochSec: Int64) -> String {
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_US_POSIX")
    f.timeZone = TimeZone(identifier: "Asia/Shanghai")
    f.dateFormat = "HH:mm:ss"
    return f.string(from: Date(timeIntervalSince1970: TimeInterval(epochSec)))
}

func bjTimeString() -> String {
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_US_POSIX")
    f.timeZone = TimeZone(identifier: "Asia/Shanghai")
    f.dateFormat = "HH:mm:ss"
    return f.string(from: Date())
}

func md5Hex(_ s: String) -> String {
    let digest = Insecure.MD5.hash(data: Data(s.utf8))
    return digest.map { String(format: "%02x", $0) }.joined()
}
