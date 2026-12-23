import Foundation

struct PrecisionOrder: Identifiable, Equatable {
    var id: Int64
    var orderRelationId: Int64
    var price: Double
    var orderUuid: String
    var createdAt: String
    var orderStatus: Int = 0
}

struct PrecisionHolding: Identifiable, Equatable {
    var id: Int64
    var name: String
    var tokenId: String
    var ownedAt: String = ""
}

/// 本地精准射：直连 iBox，对齐网站 purchase-orders / holdings-detail / precision-sell。
enum PrecisionBrowse {
    static func client(_ token: String, randomDevice: Bool = false) -> IboxClient {
        IboxClient(token: token, deviceIdMode: randomDevice ? .random : .stableMD5)
    }

    private static func isRateLimited(_ code: Int64, _ msg: String) -> Bool {
        code == 429 || code == 10002
            || msg.contains("429") || msg.contains("频繁") || msg.contains("限流") || msg.contains("HTTP 429")
    }

    private static func normUuid(_ s: String) -> String {
        s.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "-", with: "")
            .lowercased()
    }

    static func purchaseOrders(token: String, groupId: Int64, page: Int) async throws -> (orders: [PrecisionOrder], total: Int, page: Int) {
        let uid = JwtUtil.uid(token) ?? 0
        let p = max(1, page)
        let path = "/public-market-service/digital-collection-groups/\(groupId)/purchase-orders?pageNo=\(p)&pageSize=20&sortField=1&sortType=2&uid=\(uid)"
        let data = await client(token).get(path)
        let code = JSONX.code(data)
        if code != 0 {
            let msg = String(JSONX.message(data).prefix(200))
            let tip = msg.isEmpty ? "API error code=\(code)" : msg
            if isRateLimited(code, tip) {
                throw NSError(domain: "precision", code: 429, userInfo: [
                    NSLocalizedDescriptionKey: "RATE_LIMIT:\(tip)",
                ])
            }
            throw NSError(domain: "precision", code: Int(code), userInfo: [NSLocalizedDescriptionKey: tip])
        }
        let payload = JSONX.dataDict(data)
        var items: [PrecisionOrder] = []
        for it in JSONX.dataList(data) {
            if let o = parseOrder(it) { items.append(o) }
        }
        let total = (payload["total"] as? Int)
            ?? (payload["total"] as? NSNumber)?.intValue
            ?? items.count
        return (items, total, p)
    }

    /// 按 orderUuid 翻页匹配（对齐 Android）：页间隔 450ms；遇过密退避重试。
    /// - Parameter fromLowPrice: true 时在价格倒序列表上从末页（低价）往首页翻，便于匹配低价求购单。
    static func findByUuid(
        token: String,
        groupId: Int64,
        uuid: String,
        page1Cache: [PrecisionOrder] = [],
        fromLowPrice: Bool = false,
        onProgress: ((String) -> Void)? = nil
    ) async throws -> (PrecisionOrder?, Int) {
        let wantRaw = uuid.trimmingCharacters(in: .whitespacesAndNewlines)
        if wantRaw.isEmpty { return (nil, 1) }
        let want = normUuid(wantRaw)
        var scanned = 0
        var totalHint = 0
        let pageGapMs: UInt64 = 450

        func match(_ orders: [PrecisionOrder]) -> PrecisionOrder? {
            orders.first(where: {
                normUuid($0.orderUuid) == want
                    || "\($0.id)" == wantRaw
                    || normUuid("\($0.id)") == want
            })
        }

        func fetchPage(_ page: Int) async throws -> [PrecisionOrder] {
            var orders: [PrecisionOrder] = []
            var ok = false
            for attempt in 0..<4 {
                do {
                    let got = try await purchaseOrders(token: token, groupId: groupId, page: page)
                    orders = got.orders
                    if got.total > 0 { totalHint = got.total }
                    ok = true
                    break
                } catch {
                    let msg = error.localizedDescription
                    if msg.hasPrefix("RATE_LIMIT:") || isRateLimited(0, msg) {
                        let waitMs = 1500 * (attempt + 1)
                        onProgress?("列表过密，\(waitMs / 1000)s 后重试第\(page)页…")
                        try? await Task.sleep(nanoseconds: UInt64(waitMs) * 1_000_000)
                        continue
                    }
                    throw error
                }
            }
            if !ok {
                throw NSError(domain: "precision", code: 429, userInfo: [
                    NSLocalizedDescriptionKey: "列表过密多次仍失败（已扫\(scanned)条）",
                ])
            }
            return orders
        }

        // 低价优先：价格倒序列表从末页往上翻（末页价更低）
        if fromLowPrice {
            onProgress?("搜索中... 取总页（低价往上）…")
            let probe = try await fetchPage(1)
            let lastPage = max(1, (max(totalHint, probe.count) + 19) / 20)
            var page = lastPage
            while page >= 1 {
                if page < lastPage {
                    try? await Task.sleep(nanoseconds: pageGapMs * 1_000_000)
                }
                onProgress?(totalHint > 0
                    ? "搜索中... 第\(page)/\(lastPage)页·低价往上（已扫\(scanned)/\(totalHint)）"
                    : "搜索中... 第\(page)页·低价往上（已扫\(scanned)）")
                let orders: [PrecisionOrder]
                if page == 1 {
                    // 首页已在取总页时拉过；末页=1 或回扫到首页时复用，少一次请求
                    orders = probe
                } else {
                    orders = try await fetchPage(page)
                }
                if orders.isEmpty {
                    page -= 1
                    continue
                }
                scanned += orders.count
                if let hit = match(orders) { return (hit, page) }
                if totalHint > 0, scanned >= totalHint { break }
                page -= 1
            }
            return (nil, lastPage)
        }

        var page = 1
        while true {
            if page > 1 {
                try? await Task.sleep(nanoseconds: pageGapMs * 1_000_000)
            }
            if page == 1, !page1Cache.isEmpty {
                onProgress?(totalHint > 0
                    ? "搜索中... 第1页（已扫\(scanned)/\(totalHint)）"
                    : "搜索中... 第1页（已扫\(scanned)）")
                if let hit = match(page1Cache) { return (hit, 1) }
                scanned += page1Cache.count
                if page1Cache.count < 20 { return (nil, 1) }
                page = 2
                continue
            }
            onProgress?(totalHint > 0
                ? "搜索中... 第\(page)页（已扫\(scanned)/\(totalHint)）"
                : "搜索中... 第\(page)页（已扫\(scanned)）")
            let orders = try await fetchPage(page)
            if orders.isEmpty { break }
            scanned += orders.count
            if let hit = match(orders) { return (hit, page) }
            if totalHint > 0, scanned >= totalHint { break }
            if orders.count < 20 { break }
            page += 1
        }
        return (nil, 1)
    }

    static func holdings(token: String, groupId: Int64) async throws -> [PrecisionHolding] {
        guard let uid = JwtUtil.uid(token) else {
            throw NSError(domain: "precision", code: 1, userInfo: [NSLocalizedDescriptionKey: "JWT 无 userId"])
        }
        var out: [PrecisionHolding] = []
        var page = 1
        while page <= 50 {
            let path = "/personal-center-service/users/digital-collection-groups/\(groupId)?pageSize=100&pageNo=\(page)&uid=\(uid)"
            let data = await client(token).get(path)
            let code = JSONX.code(data)
            if code != 0 && page == 1 {
                let msg = String(JSONX.message(data).prefix(200))
                throw NSError(domain: "precision", code: Int(code), userInfo: [NSLocalizedDescriptionKey: msg.isEmpty ? "持仓失败" : msg])
            }
            let payload = JSONX.dataDict(data)
            let list = JSONX.dataList(data)
            if list.isEmpty { break }
            for it in list {
                let id = JSONX.int64Val(it["id"]) ?? 0
                guard id > 0 else { continue }
                out.append(PrecisionHolding(
                    id: id,
                    name: JSONX.stringVal(it["name"]),
                    tokenId: JSONX.stringVal(it["tokenId"]),
                    ownedAt: JSONX.stringVal(it["ownedAt"])
                ))
            }
            let hasMore = payload["hasMore"] as? Bool ?? false
            if !hasMore { break }
            page += 1
        }
        return out
    }

    static func sell(
        token: String,
        orderId: Int64,
        orderRelationId: Int64,
        digitalCollectionId: Int64,
        consignPassword: String
    ) async -> (ok: Bool, message: String) {
        guard let uid = JwtUtil.uid(token) else { return (false, "JWT 无 userId") }
        if orderId <= 0 || orderRelationId <= 0 { return (false, "请选择求购单") }
        if digitalCollectionId <= 0 { return (false, "请选择要卖出的藏品") }
        if consignPassword.trimmingCharacters(in: .whitespaces).isEmpty { return (false, "请输入寄售密码") }
        let path = "/order-create-service/advance-orders/\(orderId)/relation/\(orderRelationId)/deal?uid=\(uid)"
        let body: [String: Any] = [
            "paymentPlatformCode": NSNumber(value: 30),
            "digitalCollectionId": NSNumber(value: digitalCollectionId),
            "consignPassword": consignPassword,
        ]
        let data = await client(token, randomDevice: true).postJson(path, body: body)
        let code = JSONX.code(data)
        let msg = JSONX.message(data)
        if code == 0 { return (true, "精准卖出成功") }
        if [3_600_000, 3_600_002].contains(Int(code)) { return (false, "该求购已失效") }
        if code == 2100001 { return (false, "物品冷却中，请稍后再试") }
        if msg.contains("密码") { return (false, String(msg.prefix(100)).isEmpty ? "寄售密码错误" : String(msg.prefix(100))) }
        let fallback = msg.isEmpty ? "失败 c=\(code)" : msg
        return (false, String(fallback.prefix(100)))
    }

    private static func parseOrder(_ it: [String: Any]) -> PrecisionOrder? {
        let id = JSONX.int64Val(it["id"]) ?? 0
        guard id > 0 else { return nil }
        var rel = JSONX.purchaseRelationId(it)
        if rel <= 0 {
            rel = JSONX.int64Val(it["groupId"]).flatMap { $0 > 0 ? $0 : nil } ?? 0
        }
        var uuid = JSONX.stringVal(it["orderUuid"])
        if uuid.isEmpty { uuid = JSONX.stringVal(it["orderUUId"]) }
        if uuid.isEmpty { uuid = JSONX.stringVal(it["uuid"]) }
        return PrecisionOrder(
            id: id,
            orderRelationId: rel,
            price: JSONX.doubleVal(it["price"]) ?? 0,
            orderUuid: uuid,
            createdAt: JSONX.stringVal(it["createdAt"]),
            orderStatus: Int(JSONX.int64Val(it["orderStatus"]) ?? 0)
        )
    }
}
