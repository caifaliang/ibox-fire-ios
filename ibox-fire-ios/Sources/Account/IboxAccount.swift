import Foundation

/// 主站 iBox 本地账号池条目（仅本机；与 Ops 隔离）。
struct IboxAccount: Identifiable, Equatable, Codable {
    var id: String
    var token: String
    var uid: Int64
    var phone: String
    var note: String
    var deviceId: String
    var payPassword: String
    var consignPassword: String
    /// nil 未测 / true 活 / false 死
    var alive: Bool?
    var updatedAt: TimeInterval
    var active: Bool

    init(
        id: String = UUID().uuidString,
        token: String,
        uid: Int64 = 0,
        phone: String = "",
        note: String = "",
        deviceId: String = "",
        payPassword: String = "",
        consignPassword: String = "",
        alive: Bool? = nil,
        updatedAt: TimeInterval = Date().timeIntervalSince1970,
        active: Bool = false
    ) {
        self.id = id
        self.token = token
        self.uid = uid
        self.phone = phone
        self.note = note
        self.deviceId = deviceId
        self.payPassword = payPassword
        self.consignPassword = consignPassword
        self.alive = alive
        self.updatedAt = updatedAt
        self.active = active
    }
}
