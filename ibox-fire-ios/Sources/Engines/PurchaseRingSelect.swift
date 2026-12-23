import Foundation

/// 求购互刷选人（纯逻辑，单测友好）。槽位键用账号 id（slotKey）。
enum PurchaseRingSelect {
    static let maxAccounts = 20
    static let maxConsecutiveFails = 5

    struct Slot: Equatable {
        let phone: String // 实际为 slotKey
        let holdCount: Int
        let buyCount: Int
    }

    struct PairPick: Equatable {
        let sellerPhone: String
        let buyerPhone: String
    }

    static func pickPair(
        slots: [Slot],
        targetBuys: Int,
        sellerCursor: Int = 0,
        skipBuyers: Set<String> = []
    ) -> PairPick? {
        guard slots.count >= 2, targetBuys >= 1 else { return nil }
        let n = slots.count
        let start = ((sellerCursor % n) + n) % n
        for i in 0..<n {
            let si = (start + i) % n
            let seller = slots[si]
            if seller.holdCount <= 0 { continue }
            for j in 1..<n {
                let bi = (si + j) % n
                let buyer = slots[bi]
                if buyer.buyCount >= targetBuys { continue }
                if buyer.phone == seller.phone { continue }
                if skipBuyers.contains(buyer.phone) { continue }
                return PairPick(sellerPhone: seller.phone, buyerPhone: buyer.phone)
            }
        }
        return nil
    }

    static func allBuyersDone(slots: [Slot], targetBuys: Int) -> Bool {
        !slots.isEmpty && slots.allSatisfy { $0.buyCount >= targetBuys }
    }

    static func hasEligibleBuyer(
        slots: [Slot],
        targetBuys: Int,
        skipBuyers: Set<String> = []
    ) -> Bool {
        slots.contains { $0.buyCount < targetBuys && !skipBuyers.contains($0.phone) }
    }

    static func isAccountBlocker(_ message: String?) -> Bool {
        guard let m = message, !m.isEmpty else { return false }
        return m.contains("交易密码过期")
            || m.contains("C00003")
            || m.contains("支付密码")
            || m.contains("交易密码")
            || m.contains("寄售密码")
            || m.contains("密码错误")
            || m.contains("密码不正确")
            || m.contains("密码过期")
            || m.contains("密码失效")
    }

    /// HTTP 429 / 业务过密文案：拉长步间间隔，勿当账号异常停机。
    static func isRateLimited(_ message: String?) -> Bool {
        guard let m = message, !m.isEmpty else { return false }
        return m.contains("429")
            || m.contains("过于频繁")
            || m.contains("请稍后再试")
            || m.contains("请求过密")
            || m.contains("列表过密")
    }

    /// 汇付钱包连付拒单（余额够也会出）：冷却重试，不当永久账号异常。
    static func isPayCoolDown(_ message: String?) -> Bool {
        guard let m = message, !m.isEmpty else { return false }
        return m.contains("A40220")
            || m.contains("C00097")
            || m.contains("C00096")
            || m.contains("并发")
            || m.contains("系统繁忙")
            || (m.contains("支付失败") && m.contains("A40"))
    }

    static func issuePhone(message: String?, sellerPhone: String, buyerPhone: String) -> String {
        let m = message ?? ""
        return m.contains("寄售") ? sellerPhone : buyerPhone
    }

    static func validateAccountCount(_ n: Int) -> String? {
        if n < 2 { return "至少需要 2 个已登录账号" }
        if n > maxAccounts { return "本功能最多 \(maxAccounts) 个号" }
        return nil
    }

    static func validateReady(
        accounts: [IboxAccount],
        gid: Int64,
        price: Double,
        targetBuys: Int
    ) -> String? {
        if let e = validateAccountCount(accounts.count) { return e }
        if gid <= 0 { return "请先搜索选择藏品" }
        if !(price > 0) { return "请填写求购价格" }
        if targetBuys < 1 { return "请填写每号买入次数" }
        for a in accounts {
            let label = a.displayLabel()
            if a.payPassword.isEmpty { return "\(label) 未设置支付密码" }
            if a.consignPassword.isEmpty { return "\(label) 未设置寄售密码" }
            if a.token.isEmpty { return "\(label) 缺少 Token" }
        }
        return nil
    }
}
