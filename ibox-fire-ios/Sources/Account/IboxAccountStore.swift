import Foundation

/// 本地 iBox 账号池（UserDefaults JSON）。
final class IboxAccountStore {
    static let prefsKey = "ibox_fire_accounts_json"
    private let defaults: UserDefaults
    private let key: String

    init(defaults: UserDefaults = .standard, key: String = IboxAccountStore.prefsKey) {
        self.defaults = defaults
        self.key = key
    }

    func load() -> [IboxAccount] {
        guard let data = defaults.data(forKey: key),
              let list = try? JSONDecoder().decode([IboxAccount].self, from: data)
        else { return [] }
        return list.filter { !$0.token.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    }

    func save(_ list: [IboxAccount]) {
        guard let data = try? JSONEncoder().encode(list) else { return }
        defaults.set(data, forKey: key)
    }

    @discardableResult
    func upsert(_ acc: IboxAccount) -> [IboxAccount] {
        var cur = load()
        let idx = cur.firstIndex {
            $0.id == acc.id || $0.token == acc.token || (acc.uid > 0 && $0.uid == acc.uid)
        }
        let merged: IboxAccount
        if let idx {
            let old = cur[idx]
            merged = IboxAccount(
                id: old.id,
                token: acc.token,
                uid: acc.uid > 0 ? acc.uid : old.uid,
                phone: acc.phone.isEmpty ? old.phone : acc.phone,
                note: acc.note.isEmpty ? old.note : acc.note,
                deviceId: acc.deviceId.isEmpty ? old.deviceId : acc.deviceId,
                payPassword: acc.payPassword.isEmpty ? old.payPassword : acc.payPassword,
                consignPassword: acc.consignPassword.isEmpty ? old.consignPassword : acc.consignPassword,
                alive: acc.alive ?? old.alive,
                updatedAt: Date().timeIntervalSince1970,
                active: acc.active || old.active
            )
            cur[idx] = merged
        } else {
            merged = IboxAccount(
                id: acc.id.isEmpty ? UUID().uuidString : acc.id,
                token: acc.token,
                uid: acc.uid,
                phone: acc.phone,
                note: acc.note,
                deviceId: acc.deviceId,
                payPassword: acc.payPassword,
                consignPassword: acc.consignPassword,
                alive: acc.alive,
                updatedAt: Date().timeIntervalSince1970,
                active: acc.active
            )
            cur.insert(merged, at: 0)
        }
        let out: [IboxAccount]
        if merged.active {
            out = cur.map { $0.id == merged.id ? $0.with(active: true) : $0.with(active: false) }
        } else {
            out = cur
        }
        save(out)
        return out
    }

    @discardableResult
    func setActive(_ id: String) -> [IboxAccount] {
        let out = load().map { $0.with(active: $0.id == id) }
        save(out)
        return out
    }

    @discardableResult
    func update(_ id: String, transform: (IboxAccount) -> IboxAccount) -> [IboxAccount] {
        let out = load().map { a -> IboxAccount in
            guard a.id == id else { return a }
            var n = transform(a)
            n.updatedAt = Date().timeIntervalSince1970
            return n
        }
        save(out)
        return out
    }

    @discardableResult
    func remove(_ id: String) -> [IboxAccount] {
        let out = load().filter { $0.id != id }
        save(out)
        return out
    }

    func active() -> IboxAccount? { load().first(where: \.active) }

    static func defaultNote(phone: String, uid: Int64) -> String {
        let p = phone.filter { !$0.isWhitespace }
        if p.count >= 4 { return "尾号\(String(p.suffix(4)))" }
        if uid > 0 { return "uid \(uid)" }
        return "未命名"
    }
}

private extension IboxAccount {
    func with(active: Bool) -> IboxAccount {
        var c = self
        c.active = active
        return c
    }
}
