import Foundation

/// 主站 iBox 本地账号池条目（仅本机；与 Ops 隔离）。
struct IboxAccount: Identifiable, Equatable, Codable {
    var id: String
    var token: String
    var uid: Int64
    var phone: String
    var note: String
    var deviceId: String
    /// 登录返回的续期票；换票后须覆盖保存（一次性）
    var refreshToken: String
    var payPassword: String
    var consignPassword: String
    /// sms / token；Token 登录无手机号时展示「Token登录」
    var loginVia: String
    /// nil 未测 / true 活 / false 死
    var alive: Bool?
    /// 支付/寄售/交易原生错误，非空则号池高亮
    var issueHint: String
    var updatedAt: TimeInterval
    var active: Bool

    init(
        id: String = UUID().uuidString,
        token: String,
        uid: Int64 = 0,
        phone: String = "",
        note: String = "",
        deviceId: String = "",
        refreshToken: String = "",
        payPassword: String = "",
        consignPassword: String = "",
        loginVia: String = "",
        alive: Bool? = nil,
        issueHint: String = "",
        updatedAt: TimeInterval = Date().timeIntervalSince1970,
        active: Bool = false
    ) {
        self.id = id
        self.token = token
        self.uid = uid
        self.phone = phone
        self.note = note
        self.deviceId = deviceId
        self.refreshToken = refreshToken
        self.payPassword = payPassword
        self.consignPassword = consignPassword
        self.loginVia = loginVia
        self.alive = alive
        self.issueHint = issueHint
        self.updatedAt = updatedAt
        self.active = active
    }

    func isTokenLogin() -> Bool {
        loginVia.lowercased() == "token" || (phone.isEmpty && uid > 0)
    }

    /// 号池/日志展示名：Token 号不套用别人手机号
    func displayLabel() -> String {
        if isTokenLogin() && phone.isEmpty {
            let n = note.isEmpty ? "Token登录 · UID \(uid)" : note
            if n.localizedCaseInsensitiveContains("Token") || n.lowercased().hasPrefix("uid") {
                return n
            }
            return "Token登录 · \(n)"
        }
        if !phone.isEmpty { return phone }
        if uid > 0 { return "UID \(uid)" }
        return note.isEmpty ? "未命名" : note
    }

    /// 互刷/进度唯一键：必须用 id，避免同手机号撞车丢号
    func slotKey() -> String {
        if !id.isEmpty { return id }
        if !phone.isEmpty { return phone }
        if uid > 0 { return "uid\(uid)" }
        return String(token.prefix(16))
    }

    enum CodingKeys: String, CodingKey {
        case id, token, uid, phone, note, deviceId, refreshToken, refresh_token
        case payPassword, consignPassword
        case loginVia, alive, issueHint, updatedAt, active
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeIfPresent(String.self, forKey: .id) ?? UUID().uuidString
        token = try c.decode(String.self, forKey: .token)
        uid = try c.decodeIfPresent(Int64.self, forKey: .uid) ?? 0
        phone = try c.decodeIfPresent(String.self, forKey: .phone) ?? ""
        note = try c.decodeIfPresent(String.self, forKey: .note) ?? ""
        deviceId = try c.decodeIfPresent(String.self, forKey: .deviceId) ?? ""
        let rt = try c.decodeIfPresent(String.self, forKey: .refreshToken)
            ?? c.decodeIfPresent(String.self, forKey: .refresh_token)
            ?? ""
        refreshToken = rt
        payPassword = try c.decodeIfPresent(String.self, forKey: .payPassword) ?? ""
        consignPassword = try c.decodeIfPresent(String.self, forKey: .consignPassword) ?? ""
        loginVia = try c.decodeIfPresent(String.self, forKey: .loginVia) ?? ""
        alive = try c.decodeIfPresent(Bool.self, forKey: .alive)
        issueHint = try c.decodeIfPresent(String.self, forKey: .issueHint) ?? ""
        updatedAt = try c.decodeIfPresent(TimeInterval.self, forKey: .updatedAt) ?? Date().timeIntervalSince1970
        active = try c.decodeIfPresent(Bool.self, forKey: .active) ?? false
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id)
        try c.encode(token, forKey: .token)
        try c.encode(uid, forKey: .uid)
        try c.encode(phone, forKey: .phone)
        try c.encode(note, forKey: .note)
        try c.encode(deviceId, forKey: .deviceId)
        try c.encode(refreshToken, forKey: .refreshToken)
        try c.encode(payPassword, forKey: .payPassword)
        try c.encode(consignPassword, forKey: .consignPassword)
        try c.encode(loginVia, forKey: .loginVia)
        try c.encodeIfPresent(alive, forKey: .alive)
        try c.encode(issueHint, forKey: .issueHint)
        try c.encode(updatedAt, forKey: .updatedAt)
        try c.encode(active, forKey: .active)
    }
}
