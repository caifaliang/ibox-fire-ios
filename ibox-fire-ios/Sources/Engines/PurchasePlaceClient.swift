import Foundation

/// 本机顶求购：创建 advance-orders → 收银台 → Hfpay 自动付 → 可选取消。
enum PurchasePlaceClient {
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
        onLog: @escaping (String) -> Void = { _ in }
    ) async throws -> Placed {
        guard groupId > 0 else { throw err("GID 无效") }
        guard price > 0 else { throw err("价格无效") }
        guard !payPassword.trimmingCharacters(in: .whitespaces).isEmpty else { throw err("缺少支付密码") }

        let ibox = client(token)
        // 先清本 GID 未完成求购（待付0 + 已付待转入2），避免多单锁余额触发 C00115
        let cleared = await cancelOpenForGroup(token: token, groupId: groupId)
        onLog(cleared > 0 ? "已清理本藏品未完成求购 \(cleared) 单" : "无待清理求购单")
        if cleared > 0 {
            try? await Task.sleep(nanoseconds: 600_000_000)
        }
        _ = await ibox.get(
            "/public-market-service/digital-collection-groups/\(groupId)/purchase-consignment-info?configType=1"
        )
        onLog("求购配置已拉取")

        let body: [String: Any] = [
            "groupId": NSNumber(value: groupId),
            "buyCount": NSNumber(value: 1),
            "price": NSNumber(value: price),
            "paymentPlatformCode": NSNumber(value: 30),
        ]
        let createR = await ibox.postJson("/order-create-service/advance-orders", body: body)
        let code = JSONX.code(createR)
        if code != 0 {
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
        onLog("求购单已创建 id=\(parsed.orderId) uuid=\(String(parsed.orderUuid.prefix(20))) rel=\(parsed.orderRelationId)")

        let payKey = parsed.orderUuid.isEmpty ? "\(parsed.orderId)" : parsed.orderUuid
        // 建单后稍等再付（偶发立刻 gain 无 link）；收银台只在 pay 内拉，求购优先 type=1
        try? await Task.sleep(nanoseconds: 400_000_000)
        let payer = HfpayPayer(iboxToken: token)
        let outcome = await payer.pay(
            ibox: ibox,
            orderId: payKey,
            payPassword: payPassword,
            preferPurchase: true
        )
        if !outcome.ok {
            _ = await cancelBestEffort(token: token, placed: parsed)
            // C00115 常因仍有未付/待转入单占余额：再扫一遍清理
            let tip = outcome.detail
            if tip.contains("C00115") || tip.contains("余额") || tip.contains("不足") {
                let again = await cancelOpenForGroup(token: token, groupId: groupId)
                if again > 0 {
                    onLog("支付失败后补清理未完成求购 \(again) 单")
                }
            }
            onLog("支付失败已尝试取消求购单")
            throw err("自动支付失败: \(outcome.detail)")
        }
        onLog("自动支付成功 \(outcome.detail)")
        parsed.paid = true
        parsed.message = "顶求购成功并已支付"
        return parsed
    }

    /// 买家侧已付求购（status=2）按 uuid 取数字 id/relation，避免扫全市场列表。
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
                if (u == want || idHit), placed.orderId > 0, placed.orderRelationId > 0 {
                    let gid = JSONX.int64Val(row["groupId"])
                        ?? JSONX.int64Val((row["productPreview"] as? [String: Any])?["groupId"])
                        ?? 0
                    if groupId > 0, gid > 0, gid != groupId { continue }
                    return placed
                }
            }
            if list.count < 20 { break }
        }
        return nil
    }

    /// 取消本账号该 GID 下未完成求购：0=待付款、2=已付待转入（锁余额）。
    static func cancelOpenForGroup(token: String, groupId: Int64) async -> Int {
        guard groupId > 0 else { return 0 }
        var cancelled = 0
        // orderType=1 为求购；待付与已付待转入都会占余额
        for status in [Int64(0), Int64(2)] {
            cancelled += await cancelOrders(
                token: token,
                groupId: groupId,
                orderStatus: status,
                orderType: 1
            )
        }
        return cancelled
    }

    private static func cancelOrders(
        token: String,
        groupId: Int64,
        orderStatus: Int64,
        orderType: Int64
    ) async -> Int {
        let ibox = client(token)
        var cancelled = 0
        for page in 1...5 {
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
                // 列表过密时短歇重试，勿直接放弃清理（否则易触发 C00115）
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
                let gid = JSONX.int64Val(row["groupId"])
                    ?? JSONX.int64Val(row["digitalCollectionGroupId"])
                    ?? JSONX.int64Val(JSONX.dataDict(row)["groupId"])
                    ?? 0
                // 部分回包 groupId 在 productPreview 里
                let previewGid = JSONX.int64Val((row["productPreview"] as? [String: Any])?["groupId"])
                    ?? JSONX.int64Val((row["productPreview"] as? [String: Any])?["id"])
                    ?? 0
                let rowGid = gid > 0 ? gid : previewGid
                if rowGid > 0, rowGid != groupId { continue }
                // groupId 缺失时仍按 uuid/id 取消本页（仅当列表已按 type 过滤）
                let placed = parseCreate(row)
                if placed.orderUuid.isEmpty, placed.orderId <= 0 { continue }
                if await cancelBestEffort(token: token, placed: placed) {
                    cancelled += 1
                }
            }
            if list.count < 20 { break }
        }
        return cancelled
    }

    static func cancel(token: String, orderId: Int64) async -> Bool {
        guard orderId > 0 else { return false }
        let r = await client(token).postJson(
            "/order-create-service/advance-orders/\(orderId)/cancel",
            body: [:]
        )
        return JSONX.code(r) == 0
    }

    static func cancelBestEffort(token: String, placed: Placed) async -> Bool {
        if placed.orderId > 0, await cancel(token: token, orderId: placed.orderId) { return true }
        let key = placed.orderUuid.trimmingCharacters(in: .whitespaces)
        guard !key.isEmpty else { return false }
        if key.allSatisfy(\.isNumber), let id = Int64(key), id > 0 {
            if await cancel(token: token, orderId: id) { return true }
        }
        let r = await client(token).postJson(
            "/order-service/purchase-consign-orders/\(key)/cancel",
            body: [:]
        )
        return JSONX.code(r) == 0
    }

    static func parseCreate(_ data: [String: Any]) -> Placed {
        func from(_ o: [String: Any]) -> Placed {
            let rawId = JSONX.stringVal(o["orderId"]).trimmingCharacters(in: .whitespaces)
                .ifEmpty { JSONX.stringVal(o["id"]).trimmingCharacters(in: .whitespaces) }
            let numericId: Int64
            if !rawId.isEmpty, rawId.allSatisfy(\.isNumber) {
                numericId = Int64(rawId) ?? 0
            } else {
                numericId = JSONX.int64Val(o["id"]).flatMap { $0 > 0 ? $0 : nil }
                    ?? JSONX.int64Val(o["orderId"]).flatMap { $0 > 0 ? $0 : nil }
                    ?? 0
            }
            var uuid = JSONX.stringVal(o["orderUuid"])
                .ifEmpty { JSONX.stringVal(o["orderUUId"]) }
                .ifEmpty { JSONX.stringVal(o["uuid"]) }
                .trimmingCharacters(in: .whitespaces)
            if uuid.isEmpty, !rawId.isEmpty, !rawId.allSatisfy(\.isNumber) {
                uuid = rawId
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
