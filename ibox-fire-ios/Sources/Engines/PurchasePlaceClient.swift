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
        // 建单后稍等再拉收银台（偶发立刻 gain 无 link）
        try? await Task.sleep(nanoseconds: 400_000_000)
        _ = await HfpayPayer.cashiersLink(ibox: ibox, orderId: payKey)
        let payer = HfpayPayer(iboxToken: token)
        let outcome = await payer.pay(ibox: ibox, orderId: payKey, payPassword: payPassword)
        if !outcome.ok {
            _ = await cancelBestEffort(token: token, placed: parsed)
            onLog("支付失败已尝试取消求购单")
            throw err("自动支付失败: \(outcome.detail)")
        }
        onLog("自动支付成功 \(outcome.detail)")
        parsed.paid = true
        parsed.message = "顶求购成功并已支付"
        return parsed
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
