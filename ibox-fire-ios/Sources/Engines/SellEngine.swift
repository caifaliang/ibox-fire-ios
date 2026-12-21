import Foundation

struct SellConfig {
    var token: String
    var groupId: Int64
    var collectionName: String = ""
    var targetPrice: Double
    var quantity: Int
    var consignPassword: String
    var proxy: String = ""
    var durationS: Double = 3600
    /// >0 时等到该北京时刻再开火；0 表示立即卖
    var fireAtEpochSec: Int64 = 0
}

final class SellEngine: @unchecked Sendable {
    private let cfg: SellConfig
    private let onLog: (String) -> Void
    private var stop = false

    init(cfg: SellConfig, onLog: @escaping (String) -> Void) {
        self.cfg = cfg
        self.onLog = onLog
    }

    func requestStop() { stop = true }

    func run() async throws -> Int {
        guard let uid = JwtUtil.uid(cfg.token) else { throw NSError(domain: "sell", code: 1, userInfo: [NSLocalizedDescriptionKey: "JWT 无 userId"]) }
        if cfg.consignPassword.isEmpty { throw NSError(domain: "sell", code: 2, userInfo: [NSLocalizedDescriptionKey: "请填写寄售密码"]) }
        let client = IboxClient(token: cfg.token, proxyLine: nil, connectMs: 10000, readMs: 15000, deviceIdMode: .stableMD5)
        let qty = max(1, cfg.quantity)
        if cfg.fireAtEpochSec > 0 {
            let late = Date().timeIntervalSince1970 - Double(cfg.fireAtEpochSec)
            if late > 10 {
                throw NSError(domain: "sell", code: 4, userInfo: [NSLocalizedDescriptionKey: "开火时间已过 \(Int(late))s，已放弃"])
            }
            onLog("定时 \(bjTimeHms(cfg.fireAtEpochSec)) 开卖")
            while !stop {
                let remain = Double(cfg.fireAtEpochSec) - Date().timeIntervalSince1970
                if remain <= 0 { break }
                let ns = UInt64(min(0.08, remain) * 1_000_000_000)
                try? await Task.sleep(nanoseconds: max(1_000_000, ns))
            }
            if stop { return 0 }
            onLog("到点开火，立即卖求购")
        }
        onLog("⚡本地直连模式（私人节奏）")
        onLog("卖求购启动 \(cfg.collectionName.isEmpty ? "-" : cfg.collectionName) gid=\(cfg.groupId) ≥¥\(cfg.targetPrice) x\(qty)")

        var holdings = await fetchHoldings(client, uid: uid)
        if holdings.isEmpty { throw NSError(domain: "sell", code: 3, userInfo: [NSLocalizedDescriptionKey: "无可用藏品"]) }
        onLog("持仓 \(holdings.count) 件")

        var sold = 0
        var soldOrderIds = Set<Int64>()
        let deadline = Date().timeIntervalSince1970 + cfg.durationS
        var lastBest = -1.0
        var lastPoLog = 0.0

        while !stop && sold < qty && !holdings.isEmpty && Date().timeIntervalSince1970 < deadline {
            let poPath = "/public-market-service/digital-collection-groups/\(cfg.groupId)/purchase-orders?pageNo=1&pageSize=20&uid=\(uid)"
            let poData = await client.get(poPath)
            let poCode = JSONX.code(poData)
            let poMsg = JSONX.message(poData)
            switch poCode {
            case 401:
                onLog("Token失效(401) · \(JwtUtil.authExpiredTip)"); return sold
            case 403:
                onLog("求购接口 403 风控/限流，稍后重试")
                try await Task.sleep(nanoseconds: 2_000_000_000); continue
            case 429:
                onLog("求购限流 429")
                try await Task.sleep(nanoseconds: 2_000_000_000); continue
            case -1, -2:
                try await Task.sleep(nanoseconds: 1_000_000_000); continue
            case 0:
                break
            default:
                onLog("求购列表 c=\(poCode) \(poMsg.prefix(60))")
                try await Task.sleep(nanoseconds: 1_000_000_000); continue
            }

            let poItems = JSONX.dataList(poData)
            if poItems.isEmpty {
                let now = Date().timeIntervalSince1970
                if now - lastPoLog > 10 {
                    onLog("求购:无订单/等待中")
                    lastPoLog = now
                }
                try await Task.sleep(nanoseconds: 200_000_000); continue
            }

            let candidates = poItems.compactMap { row -> [String: Any]? in
                let id = JSONX.int64Val(row["id"]) ?? 0
                let price = JSONX.doubleVal(row["price"]) ?? 0
                guard id > 0, price >= cfg.targetPrice, !soldOrderIds.contains(id) else { return nil }
                return row
            }.sorted { (JSONX.doubleVal($0["price"]) ?? 0) > (JSONX.doubleVal($1["price"]) ?? 0) }

            if candidates.isEmpty {
                let best = poItems.compactMap { JSONX.doubleVal($0["price"]) }.max() ?? 0
                // 对齐 APK：价已达标但候选被跳过集合吃光时清空，允许重试
                if best >= cfg.targetPrice {
                    soldOrderIds.removeAll()
                } else if best != lastBest {
                    onLog("求购最高¥\(best) 未达目标¥\(cfg.targetPrice)")
                    lastBest = best
                }
                try await Task.sleep(nanoseconds: 500_000_000); continue
            }

            var consecSkip = 0
            for po in candidates {
                if stop || sold >= qty || holdings.isEmpty { break }
                let poId = JSONX.int64Val(po["id"])
                    ?? JSONX.int64Val(po["advanceOrderId"])
                    ?? 0
                let price = JSONX.doubleVal(po["price"]) ?? 0
                // 官方要求 orderRelationId；groupId 冒充会触发 c=10001 参数类型错误: relationId
                var poRel = JSONX.purchaseRelationId(po)
                if poRel <= 0 {
                    poRel = JSONX.int64Val(po["groupId"]).flatMap { $0 > 0 ? $0 : nil } ?? 0
                }
                if poId <= 0 || poRel <= 0 {
                    soldOrderIds.insert(poId)
                    onLog("跳过无效求购单 id=\(poId) rel=\(poRel)")
                    continue
                }
                let myDid = holdings[0]
                let body: [String: Any] = [
                    "paymentPlatformCode": NSNumber(value: 30),
                    "digitalCollectionId": NSNumber(value: myDid),
                    "consignPassword": cfg.consignPassword
                ]
                let deal = await client.postJson(
                    "/order-create-service/advance-orders/\(poId)/relation/\(poRel)/deal?uid=\(uid)",
                    body: body
                )
                let dc = JSONX.code(deal)
                let msg = JSONX.message(deal)
                if dc == 0 {
                    soldOrderIds.insert(poId)
                    holdings.removeFirst()
                    sold += 1
                    onLog("卖出成功! ¥\(price) (\(sold)/\(qty))")
                    try await Task.sleep(nanoseconds: 300_000_000)
                } else if dc == 401 {
                    onLog("Token 失效"); return sold
                } else if msg.contains("密码") {
                    onLog("寄售密码错误"); return sold
                } else if [3_600_000, 3_600_002].contains(Int(dc)) {
                    soldOrderIds.insert(poId)
                    consecSkip += 1
                    onLog("跳过 c=\(dc)")
                    if consecSkip >= 2 { break }
                } else if dc == 2100001 {
                    onLog("操作频繁,重新拉取"); break
                } else if dc == 429 || dc == 403 {
                    onLog("卖出 \(dc) 限流，等2s"); try await Task.sleep(nanoseconds: 2_000_000_000); break
                } else if msg.contains("relationId") || msg.contains("参数类型") {
                    // 明确打出 id/rel，便于确认是否仍在用错 relation
                    soldOrderIds.insert(poId)
                    onLog("卖出失败 c=\(dc) \(msg.prefix(40)) id=\(poId) rel=\(poRel)")
                    try await Task.sleep(nanoseconds: 800_000_000); break
                } else {
                    onLog("卖出失败 c=\(dc) \(msg.prefix(40))")
                    try await Task.sleep(nanoseconds: 1_000_000_000); break
                }
            }
        }
        onLog("卖求购结束 成交 \(sold)/\(qty)")
        return sold
    }

    private func fetchHoldings(_ client: IboxClient, uid: Int64) async -> [Int64] {
        let variants = [
            "?pageSize=100&pageNo=%d&lockStatus=0&uid=\(uid)",
            "?pageSize=100&pageNo=%d&lockStatus=0"
        ]
        for qs in variants {
            var out: [Int64] = []
            var hp = 1
            var failed = false
            while hp <= 50 {
                let path = "/personal-center-service/users/digital-collection-groups/\(cfg.groupId)" + String(format: qs, hp)
                let data = await client.get(path)
                let code = JSONX.code(data)
                if code != 0 {
                    onLog("持仓失败 c=\(code) \(JSONX.message(data).prefix(80))")
                    failed = true; break
                }
                let list = JSONX.dataList(data)
                if list.isEmpty { break }
                for it in list {
                    if let id = JSONX.int64Val(it["id"]), id > 0 { out.append(id) }
                }
                if !(JSONX.dataDict(data)["hasMore"] as? Bool ?? false) { break }
                hp += 1
            }
            if !failed && !out.isEmpty { return out }
            if !failed { onLog("持仓接口返回空列表（lockStatus=0）") }
        }
        return []
    }
}
