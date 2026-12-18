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
        let filtered = list.filter { !$0.token.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        let fixed = Self.repairDuplicatePhones(filtered)
        if fixed != filtered { save(fixed) }
        return fixed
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
            let phone: String
            if acc.loginVia.lowercased() == "token" {
                phone = acc.phone
            } else if !acc.phone.isEmpty {
                phone = acc.phone
            } else {
                phone = old.phone
            }
            merged = IboxAccount(
                id: old.id,
                token: acc.token,
                uid: acc.uid > 0 ? acc.uid : old.uid,
                phone: phone,
                note: acc.note.isEmpty ? old.note : acc.note,
                deviceId: acc.deviceId.isEmpty ? old.deviceId : acc.deviceId,
                refreshToken: acc.refreshToken.isEmpty ? old.refreshToken : acc.refreshToken,
                payPassword: acc.payPassword.isEmpty ? old.payPassword : acc.payPassword,
                consignPassword: acc.consignPassword.isEmpty ? old.consignPassword : acc.consignPassword,
                loginVia: acc.loginVia.isEmpty ? old.loginVia : acc.loginVia,
                alive: acc.alive ?? old.alive,
                issueHint: acc.issueHint.isEmpty ? old.issueHint : acc.issueHint,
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
                refreshToken: acc.refreshToken,
                payPassword: acc.payPassword,
                consignPassword: acc.consignPassword,
                loginVia: acc.loginVia,
                alive: acc.alive,
                issueHint: acc.issueHint,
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
        if uid > 0 { return "Token登录 · UID \(uid)" }
        return "Token登录"
    }

    /// 修复：Token 号误继承上一号手机号后，多号同 phone、不同 uid。
    static func repairDuplicatePhones(_ list: [IboxAccount]) -> [IboxAccount] {
        let groups = Dictionary(grouping: list.filter { !$0.phone.isEmpty }, by: \.phone)
            .filter { Set($0.value.map(\.uid)).count > 1 }
        guard !groups.isEmpty else { return list }
        var clearIds = Set<String>()
        for group in groups.values {
            let keeper = group.min(by: { $0.updatedAt < $1.updatedAt })?.id
            for a in group where a.id != keeper {
                clearIds.insert(a.id)
            }
        }
        guard !clearIds.isEmpty else { return list }
        return list.map { a in
            guard clearIds.contains(a.id) else { return a }
            var n = a
            n.phone = ""
            if n.loginVia.isEmpty { n.loginVia = "token" }
            if n.note.localizedCaseInsensitiveContains("Token") {
                // keep
            } else if n.note.isEmpty || n.note.hasPrefix("尾号") {
                n.note = defaultNote(phone: "", uid: n.uid)
            }
            return n
        }
    }
}

private extension IboxAccount {
    func with(active: Bool) -> IboxAccount {
        var c = self
        c.active = active
        return c
    }
}
