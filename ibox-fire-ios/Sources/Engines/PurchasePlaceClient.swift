import Foundation

/**
 * 本机顶求购：创建 advance-orders → 收银台 → Hfpay 自动付 → 官方 cancel。
 *
 * 官方取消（HAR）：`POST /order-service/advance-orders/{数字id}/cancel`
 * 建单返回的 orderId 常为 **UUID 字符串**，数字 id 在详情
 * `GET /order-service/purchase-consignment-orders/{uuid}` 的 `id` 字段。
 */
enum PurchasePlaceClient {
    /// 未完成、会锁余额的状态：0 待付、2 已付待转入。8=退款中不重复取消。
    static let openLockStatuses: [Int64] = [0, 2]

    /// 官方取消路径（HAR：POST …/order-service/advance-orders/{数字id}/cancel）。
    static func officialCancelPath(orderId: Int64) -> String {
        "/order-service/advance-orders/\(orderId)/cancel"
    }

    struct Placed: Equatable {
        var orderId: Int64
        var orderUuid: String
        var orderRelationId: Int64
        var paid: Bool
        var message: String
    }

    static func client(_ token: String) -> IboxClient {
        IboxClient(token: token, deviceIdMode: .stableMD5)
    }

    static func placeAndPay(
        token: String,
        groupId: Int64,
        price: Double,
        payPassword: String,
        buyCount: Int = 1,
        autoPay: Bool = true,
        onLog: @escaping (String) -> Void = { _ in }
    ) async throws -> Placed {
        guard groupId > 0 else { throw err("GID 无效") }
        guard price > 0 else { throw err("价格无效") }
        let qty = max(1, buyCount)
        if autoPay {
            guard !payPassword.trimmingCharacters(in: .whitespaces).isEmpty else { throw err("缺少支付密码") }
        }

        let ibox = client(token)
        // 硬约束：下单前本 GID 不得再有锁余额求购（C00115 主因）
        try await ensureCleanBeforePlace(token: token, groupId: groupId, onLog: onLog)

        _ = await ibox.get(
            "/public-market-service/digital-collection-groups/\(groupId)/purchase-consignment-info?configType=1"
        )
        onLog("求购配置已拉取")

        let body: [String: Any] = [
            "groupId": NSNumber(value: groupId),
            "buyCount": NSNumber(value: qty),
            "price": NSNumber(value: price),
            "paymentPlatformCode": NSNumber(value: 30),
        ]
        let createR = await ibox.postJson("/order-create-service/advance-orders", body: body)
        let code = JSONX.code(createR)
        if code != 0 {
            _ = await cancelOpenForGroup(token: token, groupId: groupId)
            let msg = JSONX.message(createR)
            throw err(String((msg.isEmpty ? "求购下单失败 c=\(code)" : msg).prefix(120)))
        }
        var data = JSONX.dataDict(createR)
        let taskId = JSONX.stringVal(data["taskId"]).trimmingCharacters(in: .whitespaces)
        let isAsync = (data["async"] as? Bool == true) || !taskId.isEmpty
        if isAsync, !taskId.isEmpty {
            let intervalRaw = (data["pollIntervalMs"] as? NSNumber)?.int64Value
                ?? JSONX.int64Val(data["pollIntervalMs"])
                ?? 400
            let interval = max(200, min(2000, intervalRaw))
            onLog("异步建单 task=\(String(taskId.prefix(12)))… interval=\(interval)ms status=\(JSONX.stringVal(data["status"]))")
            if let polled = await pollAsyncResult(ibox: ibox, taskId: taskId, intervalMs: interval, onLog: onLog) {
                data = polled
            }
        }
        var parsed = parseCreate(data)
        if parsed.orderId <= 0 && parsed.orderUuid.isEmpty {
            throw err("下单成功但未返回订单号")
        }
        // 建单后立刻解析数字 id（官方 cancel / 卖求购都要）
        parsed = await resolveNumericId(token: token, placed: parsed, onLog: onLog)
        onLog(
            "求购单已创建 id=\(parsed.orderId) uuid=\(String(parsed.orderUuid.prefix(20))) rel=\(parsed.orderRelationId) x\(qty)"
        )

        if !autoPay || payPassword.trimmingCharacters(in: .whitespaces).isEmpty {
            onLog("已跳过自动支付，请手动付款")
            var unpaid = parsed
            unpaid.paid = false
            unpaid.message = "顶求购已创建（未支付）"
            return unpaid
        }

        let payKey = parsed.orderUuid.isEmpty ? "\(parsed.orderId)" : parsed.orderUuid
        // 建单后稍等再拉收银台，连付时过早 balancepay 易 A40220
        try? await Task.sleep(nanoseconds: 900_000_000)
        let payer = HfpayPayer(iboxToken: token)
        let outcome = await payer.pay(
            ibox: ibox,
            orderId: payKey,
            payPassword: payPassword,
            preferPurchase: true
        )
        if !outcome.ok {
            let cancelled = await cancelBestEffort(token: token, placed: parsed)
            onLog(cancelled ? "支付失败已取消求购单 id=\(parsed.orderId)" : "支付失败取消求购未确认")
            let again = await cancelOpenForGroup(token: token, groupId: groupId)
            if again > 0 {
                onLog("支付失败后补清理未完成求购 \(again) 单")
            }
            throw err("自动支付失败: \(outcome.detail)")
        }
        // 支付成功后再补一次数字 id（详情里 status 常变为 2）
        var paid = parsed
        paid.paid = true
        paid = await resolveNumericId(token: token, placed: paid, onLog: onLog)
        onLog("自动支付成功 \(outcome.detail)")
        paid.message = "顶求购成功并已支付"
        return paid
    }

    /// 买家侧已付求购（status=2）按 uuid 取数字 id/relation。
    static func findPaidByUuid(token: String, groupId: Int64, uuid: String) async -> Placed? {
        let wantRaw = uuid.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !wantRaw.isEmpty else { return nil }
        let want = wantRaw.replacingOccurrences(of: "-", with: "").lowercased()
        let ibox = client(token)
        for page in 1...5 {
            let path =
                "/order-service/purchase-consignment-orders?pageNo=\(page)&pageSize=20&orderStatus=2&orderType=1"
            let resp = await ibox.get(path)
            if JSONX.code(resp) != 0 { break }
            let list = JSONX.dataList(resp)
            if list.isEmpty { break }
            for row in list {
                let placed = parseCreate(row)
                let u = placed.orderUuid.replacingOccurrences(of: "-", with: "").lowercased()
                let idHit = placed.orderId > 0 && "\(placed.orderId)" == wantRaw
                if (u == want || idHit), placed.orderId > 0 {
                    let gid = rowGroupId(row)
                    // 列表有 GID 才过滤；官方列表常无 GID，uuid 命中即用
                    if groupId > 0, gid > 0, gid != groupId { continue }
                    return placed
                }
            }
            if list.count < 20 { break }
        }
        // 列表未命中：uuid 直查详情
        if let detail = await fetchDetailByUuid(token: token, uuid: wantRaw), detail.orderId > 0 {
            return detail
        }
        return nil
    }

    /// 取消本账号该 GID 下未完成求购：0=待付款、2=已付待转入（锁余额）。
    static func cancelOpenForGroup(token: String, groupId: Int64) async -> Int {
        guard groupId > 0 else { return 0 }
        var cancelled = 0
        for status in openLockStatuses {
            cancelled += await cancelOrders(
                token: token,
                groupId: groupId,
                orderStatus: status,
                orderType: 1
            )
        }
        return cancelled
    }

    /// 统计本 GID 仍处于锁余额状态的求购笔数。
    static func countOpenForGroup(token: String, groupId: Int64) async -> Int {
        guard groupId > 0 else { return 0 }
        var n = 0
        for status in openLockStatuses {
            n += await listOpenOrders(
                token: token,
                groupId: groupId,
                orderStatus: status,
                orderType: 1
            ).count
        }
        return n
    }

    /// 下单前必须干净：清两轮；仍有挂单则报错，避免再叠单触发 C00115。
    static func ensureCleanBeforePlace(
        token: String,
        groupId: Int64,
        onLog: @escaping (String) -> Void = { _ in }
    ) async throws {
        var cleared = await cancelOpenForGroup(token: token, groupId: groupId)
        onLog(cleared > 0 ? "已清理本藏品未完成求购 \(cleared) 单" : "无待清理求购单")
        if cleared > 0 {
            try? await Task.sleep(nanoseconds: 700_000_000)
        }
        var left = await countOpenForGroup(token: token, groupId: groupId)
        if left > 0 {
            onLog("仍有 \(left) 笔未完成求购，再清一轮…")
            cleared = await cancelOpenForGroup(token: token, groupId: groupId)
            onLog("第二轮清理 \(cleared) 单")
            try? await Task.sleep(nanoseconds: 700_000_000)
            left = await countOpenForGroup(token: token, groupId: groupId)
        }
        if left > 0 {
            throw err("本藏品仍有 \(left) 笔未完成求购（锁余额），已中止下单，请手动确认求购页后重试")
        }
    }

    private static func cancelOrders(
        token: String,
        groupId: Int64,
        orderStatus: Int64,
        orderType: Int64
    ) async -> Int {
        var cancelled = 0
        let rows = await listOpenOrders(
            token: token,
            groupId: groupId,
            orderStatus: orderStatus,
            orderType: orderType
        )
        for row in rows {
            let placed = parseCreate(row)
            if placed.orderId <= 0 && placed.orderUuid.isEmpty { continue }
            if await cancelBestEffort(token: token, placed: placed) {
                cancelled += 1
            }
            try? await Task.sleep(nanoseconds: 200_000_000)
        }
        return cancelled
    }

    private static func listOpenOrders(
        token: String,
        groupId: Int64,
        orderStatus: Int64,
        orderType: Int64
    ) async -> [[String: Any]] {
        let ibox = client(token)
        var out: [[String: Any]] = []
        for page in 1...8 {
            let path =
                "/order-service/purchase-consignment-orders?pageNo=\(page)&pageSize=20&orderStatus=\(orderStatus)&orderType=\(orderType)"
            var resp: [String: Any] = [:]
            var listOk = false
            for attempt in 0..<3 {
                resp = await ibox.get(path)
                let code = JSONX.code(resp)
                if code == 0 {
                    listOk = true
                    break
                }
                let msg = JSONX.message(resp)
                if code == 429 || msg.contains("429") || msg.contains("频繁") {
                    try? await Task.sleep(nanoseconds: UInt64(800 * (attempt + 1)) * 1_000_000)
                    continue
                }
                break
            }
            if !listOk { break }
            let list = JSONX.dataList(resp)
            if list.isEmpty { break }
            for row in list {
                let gid = rowGroupId(row)
                // 列表项常无 groupId：无则保留
                if gid > 0, gid != groupId { continue }
                out.append(row)
            }
            if list.count < 20 { break }
        }
        return out
    }

    /// 官方路径：`/order-service/advance-orders/{数字id}/cancel`
    static func cancel(token: String, orderId: Int64) async -> Bool {
        guard orderId > 0 else { return false }
        let r = await client(token).postJson(officialCancelPath(orderId: orderId), body: [:])
        return JSONX.code(r) == 0
    }

    /// 优先数字 id 官方 cancel；仅有 uuid 时先拉详情取 id。
    /// 不再打错误的 purchase-consign-orders/.../cancel。
    static func cancelBestEffort(token: String, placed: Placed) async -> Bool {
        var p = placed
        if p.orderId <= 0 && !p.orderUuid.isEmpty {
            p = await resolveNumericId(token: token, placed: p)
        }
        if p.orderId > 0, await cancel(token: token, orderId: p.orderId) { return true }
        let key = p.orderUuid.trimmingCharacters(in: .whitespaces)
        if !key.isEmpty, key.allSatisfy(\.isNumber), let id = Int64(key), id > 0 {
            if await cancel(token: token, orderId: id) { return true }
        }
        return false
    }

    /// uuid → 详情数字 id（对齐官方取消前查单）。
    static func resolveNumericId(
        token: String,
        placed: Placed,
        onLog: @escaping (String) -> Void = { _ in }
    ) async -> Placed {
        if placed.orderId > 0 { return placed }
        let uuid = placed.orderUuid.trimmingCharacters(in: .whitespaces)
        guard !uuid.isEmpty else { return placed }
        guard let detail = await fetchDetailByUuid(token: token, uuid: uuid) else { return placed }
        if detail.orderId > 0 {
            onLog("已解析求购数字 id=\(detail.orderId)（uuid=\(String(uuid.prefix(16)))）")
        }
        var out = placed
        if detail.orderId > 0 { out.orderId = detail.orderId }
        if !detail.orderUuid.isEmpty { out.orderUuid = detail.orderUuid }
        if detail.orderRelationId > 0 { out.orderRelationId = detail.orderRelationId }
        return out
    }

    static func fetchDetailByUuid(token: String, uuid: String) async -> Placed? {
        let u = uuid.trimmingCharacters(in: .whitespaces)
        guard !u.isEmpty else { return nil }
        let resp = await client(token).get("/order-service/purchase-consignment-orders/\(u)")
        guard JSONX.code(resp) == 0 else { return nil }
        let data = JSONX.dataDict(resp)
        return parseCreate(data)
    }

    private static func rowGroupId(_ row: [String: Any]) -> Int64 {
        if let g = JSONX.int64Val(row["groupId"]), g > 0 { return g }
        if let g = JSONX.int64Val(row["digitalCollectionGroupId"]), g > 0 { return g }
        let preview = row["productPreview"] as? [String: Any]
        if let g = JSONX.int64Val(preview?["groupId"]), g > 0 { return g }
        if let g = JSONX.int64Val(preview?["id"]), g > 0 { return g }
        return 0
    }

    /**
     * 对齐网站/官方 H5：
     * - 支付用 uuid；建单 `orderId` 常为 **字符串 UUID**（不能当 Long）
     * - 列表/详情里纯数字 `id` 才是可 cancel 的数字单号
     */
    static func parseCreate(_ data: [String: Any]) -> Placed {
        func from(_ o: [String: Any]) -> Placed {
            let rawOrderId = JSONX.stringVal(o["orderId"]).trimmingCharacters(in: .whitespaces)
            let rawId = JSONX.stringVal(o["id"]).trimmingCharacters(in: .whitespaces)
            // 数字 id：优先字段 id，其次纯数字 orderId
            let numericId: Int64
            if !rawId.isEmpty, rawId.allSatisfy(\.isNumber) {
                numericId = Int64(rawId) ?? 0
            } else if !rawOrderId.isEmpty, rawOrderId.allSatisfy(\.isNumber) {
                numericId = Int64(rawOrderId) ?? 0
            } else {
                numericId = JSONX.int64Val(o["id"]).flatMap { $0 > 0 ? $0 : nil } ?? 0
            }
            var uuid = JSONX.stringVal(o["orderUuid"])
                .ifEmpty { JSONX.stringVal(o["orderUUId"]) }
                .ifEmpty { JSONX.stringVal(o["uuid"]) }
                .trimmingCharacters(in: .whitespaces)
            if uuid.isEmpty, !rawOrderId.isEmpty, !rawOrderId.allSatisfy(\.isNumber) {
                uuid = rawOrderId
            }
            let rel = JSONX.int64Val(o["orderRelationId"]).flatMap { $0 > 0 ? $0 : nil }
                ?? JSONX.int64Val(o["groupId"]).flatMap { $0 > 0 ? $0 : nil }
                ?? 0
            return Placed(orderId: numericId, orderUuid: uuid, orderRelationId: rel, paid: false, message: "")
        }
        var p = from(data)
        if p.orderId > 0 || !p.orderUuid.isEmpty { return p }
        for k in ["order", "advanceOrder", "result", "data"] {
            guard let nested = data[k] as? [String: Any] else { continue }
            p = from(nested)
            if p.orderId > 0 || !p.orderUuid.isEmpty { return p }
        }
        return p
    }

    private static func pollAsyncResult(
        ibox: IboxClient,
        taskId: String,
        intervalMs: Int64,
        onLog: @escaping (String) -> Void
    ) async -> [String: Any]? {
        let paths = [
            "/order-create-service/advance-orders/task/\(taskId)",
            "/order-create-service/task/\(taskId)",
            "/order-create-service/orders/task/\(taskId)",
        ]
        for i in 0..<25 {
            try? await Task.sleep(nanoseconds: UInt64(intervalMs) * 1_000_000)
            if Task.isCancelled { return nil }
            for path in paths {
                let resp = await ibox.get(path)
                if JSONX.code(resp) != 0 { continue }
                let d = JSONX.dataDict(resp)
                let parsed = parseCreate(d)
                if !parsed.orderUuid.isEmpty || parsed.orderId > 0 {
                    onLog("异步建单完成 #\(i + 1) uuid=\(String(parsed.orderUuid.prefix(16)))")
                    return d
                }
                let st = JSONX.stringVal(d["status"])
                if !st.isEmpty, st.localizedCaseInsensitiveContains("fail") {
                    let fail = JSONX.stringVal(d["failCode"])
                    onLog("异步建单失败: \(fail.isEmpty ? st : fail)")
                    return nil
                }
            }
        }
        onLog("异步轮询超时，尝试用首包 orderId")
        return nil
    }

    private static func err(_ m: String) -> NSError {
        NSError(domain: "PurchasePlace", code: 1, userInfo: [NSLocalizedDescriptionKey: m])
    }
}

private extension String {
    func ifEmpty(_ alt: () -> String) -> String {
        isEmpty ? alt() : self
    }
}
