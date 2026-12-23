import Foundation

struct PurchaseRingConfig {
    let accounts: [IboxAccount]
    let groupId: Int64
    let collectionName: String
    let price: Double
    let targetBuys: Int
    let stepGapMs: Int64
    /// 匹配求购单时从低价末页往上翻（默认仍高价首页往下）
    let scanFromLowPrice: Bool
}

struct RingProgress {
    let buyCounts: [String: Int]
    let holdCounts: [String: Int]
}

/// 多号求购互刷：顶求购(固定价×1)+自动付 → 持仓卖求购；买家成功才计数。
final class PurchaseRingEngine: @unchecked Sendable {
    private let cfg: PurchaseRingConfig
    private let onLog: (String) -> Void
    private let onProgress: (RingProgress) -> Void
    private let onAccountIssue: (String, String) -> Void
    private var stopFlag = false
    private var sellerCursor = 0
    private var consecutiveFails = 0
    private var pendingCancel: (String, Int64)?
    private var pendingCancelUuid: (String, String)?

    init(
        cfg: PurchaseRingConfig,
        onLog: @escaping (String) -> Void,
        onProgress: @escaping (RingProgress) -> Void = { _ in },
        onAccountIssue: @escaping (String, String) -> Void = { _, _ in }
    ) {
        self.cfg = cfg
        self.onLog = onLog
        self.onProgress = onProgress
        self.onAccountIssue = onAccountIssue
    }

    func requestStop() { stopFlag = true }

    @discardableResult
    func run() async -> Int {
        let accs = Array(cfg.accounts.prefix(PurchaseRingSelect.maxAccounts))
        guard accs.count >= 2 else {
            onLog("[全局] 账号不足，结束")
            return 0
        }
        var byKey: [String: IboxAccount] = [:]
        var keys: [String] = []
        for a in accs {
            let k = a.slotKey()
            if byKey[k] != nil {
                onLog("[全局] 跳过重复账号键 \(a.displayLabel())")
                continue
            }
            byKey[k] = a
            keys.append(k)
        }
        guard keys.count >= 2 else {
            onLog("[全局] 有效账号不足（可能手机号撞车），请检查号池后重试")
            return 0
        }
        var buyCounts = Dictionary(uniqueKeysWithValues: keys.map { ($0, 0) })
        var holdIds = Dictionary(uniqueKeysWithValues: keys.map { ($0, [Int64]()) })

        onLog(
            "[全局] 求购互刷启动 GID=\(cfg.groupId) \(cfg.collectionName) ¥\(cfg.price)×1 目标每号买\(cfg.targetBuys) · \(keys.count)号 · " +
            (cfg.scanFromLowPrice ? "匹配低价往上 · " : "") +
            keys.map { byKey[$0]?.displayLabel() ?? $0 }.joined(separator: ",")
        )
        await probeAll(byKey: byKey, holdIds: &holdIds)
        emitProgress(keys: keys, buyCounts: buyCounts, holdIds: holdIds, byKey: byKey)

        var totalBuys = 0
        while !stopFlag {
            let slots = slotsOf(keys: keys, buyCounts: buyCounts, holdIds: holdIds)
            if PurchaseRingSelect.allBuyersDone(slots: slots, targetBuys: cfg.targetBuys) {
                onLog("[全局] 全部账号已买满 \(cfg.targetBuys) 次，结束")
                break
            }
            if !PurchaseRingSelect.hasEligibleBuyer(slots: slots, targetBuys: cfg.targetBuys) {
                onLog("[全局] 无可配对买家，结束")
                break
            }
            var pick = PurchaseRingSelect.pickPair(slots: slots, targetBuys: cfg.targetBuys, sellerCursor: sellerCursor)
            if pick == nil {
                onLog("[全局] 暂无配对，重新探测持仓…")
                await probeAll(byKey: byKey, holdIds: &holdIds)
                emitProgress(keys: keys, buyCounts: buyCounts, holdIds: holdIds, byKey: byKey)
                pick = PurchaseRingSelect.pickPair(
                    slots: slotsOf(keys: keys, buyCounts: buyCounts, holdIds: holdIds),
                    targetBuys: cfg.targetBuys,
                    sellerCursor: sellerCursor
                )
            }
            guard let pick else {
                onLog("[全局] 无法继续（无货或买家已满），停止")
                break
            }
            guard let seller = byKey[pick.sellerPhone], let buyer = byKey[pick.buyerPhone] else {
                consecutiveFails += 1
                onLog("[全局] 账号丢失")
                if consecutiveFails >= PurchaseRingSelect.maxConsecutiveFails { break }
                continue
            }
            onLog(
                "[全局] 配对 卖=\(tag(seller)) 买=\(tag(buyer)) 进度 \(progressLine(keys: keys, buyCounts: buyCounts, byKey: byKey))"
            )

            var failMsg: String?
            let ok: Bool
            do {
                ok = try await step(seller: seller, buyer: buyer, holdIds: &holdIds)
            } catch {
                failMsg = error.localizedDescription
                onLog("[全局] 本步失败: \(String((failMsg ?? "").prefix(160)))")
                ok = false
            }
            // 失败后若仍挂着未成交求购，先取消再开下一单，避免孤儿单
            if !ok {
                await flushPendingCancel(byKey: byKey, reason: "本步失败")
            }

            if ok {
                consecutiveFails = 0
                buyCounts[pick.buyerPhone, default: 0] += 1
                totalBuys += 1
                onLog("[\(tag(buyer))] 买入计数 \(buyCounts[pick.buyerPhone] ?? 0)/\(cfg.targetBuys)")
                emitProgress(keys: keys, buyCounts: buyCounts, holdIds: holdIds, byKey: byKey)
            } else if PurchaseRingSelect.isAccountBlocker(failMsg) {
                let issueKey = PurchaseRingSelect.issuePhone(
                    message: failMsg,
                    sellerPhone: pick.sellerPhone,
                    buyerPhone: pick.buyerPhone
                )
                let hint = String((failMsg ?? "").prefix(160))
                onAccountIssue(issueKey, hint)
                let label = byKey[issueKey]?.displayLabel() ?? issueKey
                onLog("[全局] 账号异常已停止 · \(label) · \(hint) · 请到「上号」改支付/寄售密码后重试")
                break
            } else if PurchaseRingSelect.isRateLimited(failMsg) {
                // 页内已有短退避；这里只短歇，不拉长到 15s（对齐 APK 环刷节奏）
                consecutiveFails = 0
                let cool = max(cfg.stepGapMs * 2, 1500)
                onLog("[全局] 本步过密，短歇 \(cool)ms 后继续")
                await sleepMs(cool)
            } else if PurchaseRingSelect.isPayCoolDown(failMsg) {
                // A40220 等：汇付连付拒单，余额够也会出现；拉长冷却再顶
                consecutiveFails = 0
                let cool = max(cfg.stepGapMs * 8, 8000)
                onLog("[全局] 汇付支付冷却码，歇 \(cool)ms 后继续（非余额不足）")
                await sleepMs(cool)
            } else {
                consecutiveFails += 1
                if consecutiveFails >= PurchaseRingSelect.maxConsecutiveFails {
                    onLog("[全局] 连续失败 \(consecutiveFails) 次，停止")
                    break
                }
                await sleepMs(max(cfg.stepGapMs * 3, 2500))
            }

            if let si = keys.firstIndex(of: pick.sellerPhone) {
                sellerCursor = si + 1
            }
            if stopFlag { break }
            // 成交后给汇付结算一点空隙，降低连付 A40220
            if ok { await sleepMs(max(cfg.stepGapMs, 2500)) }
        }

        await flushPendingCancel(byKey: byKey, reason: "停止时")

        onLog("[全局] 结束 · 本轮成交 \(totalBuys) · \(progressLine(keys: keys, buyCounts: buyCounts, byKey: byKey))")
        return totalBuys
    }

    private func step(
        seller: IboxAccount,
        buyer: IboxAccount,
        holdIds: inout [String: [Int64]]
    ) async throws -> Bool {
        let sellerKey = seller.slotKey()
        let buyerKey = buyer.slotKey()
        let slog = tag(seller)
        let blog = tag(buyer)

        onLog("[\(blog)] 顶求购 GID=\(cfg.groupId) ¥\(cfg.price)×1 …")
        let placed: PurchasePlaceClient.Placed
        do {
            placed = try await PurchasePlaceClient.placeAndPay(
                token: buyer.token,
                groupId: cfg.groupId,
                price: cfg.price,
                payPassword: buyer.payPassword
            ) { [weak self] msg in self?.onLog("[\(blog)] \(msg)") }
        } catch {
            pendingCancel = nil
            pendingCancelUuid = nil
            throw error
        }
        if placed.orderId > 0 { pendingCancel = (buyerKey, placed.orderId) }
        if !placed.orderUuid.isEmpty { pendingCancelUuid = (buyerKey, placed.orderUuid) }

        do {
            var orderId = placed.orderId
            var relId = placed.orderRelationId
            if relId <= 0 || orderId <= 0 {
                let uuid = placed.orderUuid.isEmpty ? "\(orderId)" : placed.orderUuid
                // 先查买家已付列表（1～几页），再退回卖家扫全市场
                await sleepMs(400)
                if let mine = await PurchasePlaceClient.findPaidByUuid(
                    token: buyer.token,
                    groupId: cfg.groupId,
                    uuid: uuid
                ) {
                    orderId = mine.orderId
                    relId = mine.orderRelationId
                    onLog("[\(blog)] 买家侧已匹配 id=\(orderId) rel=\(relId)")
                }
            }
            if relId <= 0 || orderId <= 0 {
                onLog("[\(slog)] 解析求购 relation，按 uuid 匹配…")
                await sleepMs(600)
                let uuid = placed.orderUuid.isEmpty ? "\(orderId)" : placed.orderUuid
                let found = try await PrecisionBrowse.findByUuid(
                    token: seller.token,
                    groupId: cfg.groupId,
                    uuid: uuid,
                    fromLowPrice: cfg.scanFromLowPrice
                ) { [weak self] p in self?.onLog("[\(slog)] \(p)") }
                guard let order = found.0 else {
                    throw NSError(domain: "ring", code: 1, userInfo: [
                        NSLocalizedDescriptionKey: "未找到已支付求购单 uuid=\(String(placed.orderUuid.prefix(20)))",
                    ])
                }
                orderId = order.id
                relId = order.orderRelationId
                onLog("[\(slog)] 已匹配求购 id=\(orderId) rel=\(relId)")
            }

            var holdings = holdIds[sellerKey] ?? []
            if holdings.isEmpty {
                holdings = try await PrecisionBrowse.holdings(token: seller.token, groupId: cfg.groupId).map(\.id)
                holdIds[sellerKey] = holdings
            }
            if holdings.isEmpty {
                throw NSError(domain: "ring", code: 2, userInfo: [NSLocalizedDescriptionKey: "卖家无可用持仓"])
            }
            let dcId = holdings[0]
            onLog("[\(slog)] 卖求购 deal dcId=\(dcId) → \(blog) …")
            let (ok, msg) = await PrecisionBrowse.sell(
                token: seller.token,
                orderId: orderId,
                orderRelationId: relId,
                digitalCollectionId: dcId,
                consignPassword: seller.consignPassword
            )
            if !ok {
                onLog("[\(slog)] 卖求购失败: \(msg)")
                throw NSError(domain: "ring", code: 3, userInfo: [NSLocalizedDescriptionKey: msg])
            }
            onLog("[\(slog)] 卖求购 OK →\(blog) 持仓-1")
            holdIds[sellerKey] = Array(holdings.dropFirst())
            holdIds[buyerKey, default: []].append(dcId)
            pendingCancel = nil
            pendingCancelUuid = nil
            return true
        } catch {
            // 匹配/持仓/卖出任一失败：取消本步已支付求购，避免下一单覆盖后留下孤儿单
            _ = await PurchasePlaceClient.cancelBestEffort(token: buyer.token, placed: placed)
            onLog("[\(blog)] 本步未成交，已尝试取消求购单")
            pendingCancel = nil
            pendingCancelUuid = nil
            throw error
        }
    }

    private func flushPendingCancel(byKey: [String: IboxAccount], reason: String) async {
        if let (key, oid) = pendingCancel, let tok = byKey[key]?.token, oid > 0 {
            _ = await PurchasePlaceClient.cancel(token: tok, orderId: oid)
            onLog("[\(byKey[key]?.displayLabel() ?? key)] \(reason)取消未成交求购 id=\(oid)")
        }
        pendingCancel = nil
        if let (key, uuid) = pendingCancelUuid, let tok = byKey[key]?.token, !uuid.isEmpty {
            _ = await PurchasePlaceClient.cancelBestEffort(
                token: tok,
                placed: .init(orderId: 0, orderUuid: uuid, orderRelationId: 0, paid: false, message: "")
            )
            onLog("[\(byKey[key]?.displayLabel() ?? key)] \(reason)取消未成交求购 uuid=\(String(uuid.prefix(16)))")
        }
        pendingCancelUuid = nil
    }

    private func probeAll(byKey: [String: IboxAccount], holdIds: inout [String: [Int64]]) async {
        for (key, acc) in byKey {
            if stopFlag { return }
            let label = acc.displayLabel()
            onLog("[\(label)] 探测持仓 GID=\(cfg.groupId) …")
            do {
                let list = try await PrecisionBrowse.holdings(token: acc.token, groupId: cfg.groupId).map(\.id)
                holdIds[key] = list
                onLog("[\(label)] 持仓 \(list.count) 件")
            } catch {
                holdIds[key] = []
                onLog("[\(label)] 持仓失败: \(String(error.localizedDescription.prefix(80)))")
            }
        }
    }

    private func slotsOf(
        keys: [String],
        buyCounts: [String: Int],
        holdIds: [String: [Int64]]
    ) -> [PurchaseRingSelect.Slot] {
        keys.map {
            PurchaseRingSelect.Slot(
                phone: $0,
                holdCount: holdIds[$0]?.count ?? 0,
                buyCount: buyCounts[$0] ?? 0
            )
        }
    }

    private func emitProgress(
        keys: [String],
        buyCounts: [String: Int],
        holdIds: [String: [Int64]],
        byKey: [String: IboxAccount]? = nil
    ) {
        onProgress(RingProgress(
            buyCounts: buyCounts,
            holdCounts: holdIds.mapValues(\.count)
        ))
        onLog("[全局] 进度 \(progressLine(keys: keys, buyCounts: buyCounts, byKey: byKey))")
    }

    private func progressLine(
        keys: [String],
        buyCounts: [String: Int],
        byKey: [String: IboxAccount]? = nil
    ) -> String {
        keys.map { k in
            let label = byKey?[k]?.displayLabel() ?? k
            return "\(label) \(buyCounts[k] ?? 0)/\(cfg.targetBuys)"
        }.joined(separator: " · ")
    }

    private func tag(_ a: IboxAccount) -> String {
        let label = a.displayLabel()
        if !a.note.isEmpty, !label.contains(a.note) { return "\(label) · \(a.note)" }
        return label
    }

    private func sleepMs(_ ms: Int64) async {
        guard ms > 0, !stopFlag else { return }
        try? await Task.sleep(nanoseconds: UInt64(ms) * 1_000_000)
    }
}
