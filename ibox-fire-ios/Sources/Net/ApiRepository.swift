import Foundation

struct SiteUser: Equatable {
    var token: String
    var username: String
    var isVip: Bool
    var isAdmin: Bool
    var isYearVip: Bool
    var isMonthVip: Bool = false
    var vipExpiresAt: String = ""
}

struct QuotaInfo: Equatable {
    var used: Int = 0
    var limit: Int = 0
    var remaining: Int = 0
    var unlimited: Bool = false
    var openNow: Bool = true
    var openHours: String = ""
}

struct CollHit: Identifiable, Equatable {
    var id: Int64
    var name: String
    var coverUrl: String = ""
    var consignmentStatus: Int = 0
    var floorPrice: Double = 0
    var volume: Double = 0
    var source: String = ""
}

struct TradeRecordRow: Identifiable, Equatable {
    var id: String { tradeId.isEmpty ? "\(date)-\(time)-\(tokenId)-\(price)" : tradeId }
    var tradeId: String = ""
    var time: String = ""
    var date: String = ""
    var tokenId: String = ""
    var price: String = ""
    var qty: Int = 1
}

struct TradeRecordsPage: Equatable {
    var records: [TradeRecordRow] = []
    var qty24h: String = ""
    var amount24h: String = ""
    var lastPrice: String = ""
    var updatedAt: String = ""
    var hasMore: Bool = false
}

struct PlatformTradeRow: Identifiable, Equatable {
    var id: String { tradeId.isEmpty ? "\(tradeTime)-\(tokenId)-\(price)" : tradeId }
    var tradeId: String = ""
    var tokenId: String = ""
    var albumId: String = ""
    var albumName: String = ""
    var imageUrl: String = ""
    var price: String = ""
    var tradeTime: String = ""
}

struct PlatformTradesPage: Equatable {
    var items: [PlatformTradeRow] = []
    var page: Int = 1
    var hasMore: Bool = false
    var dingheOffline: Bool = false
    var message: String = ""
}

struct AlbumTradesPage: Equatable {
    var records: [TradeRecordRow] = []
    var albumId: String = ""
    var name: String = ""
    var cover: String = ""
    var page: Int = 1
    var hasMore: Bool = false
    var dingheOffline: Bool = false
    var message: String = ""
}

/// 时段榜 Top30（经站点 /snipe/trade-rank）
struct TradeRankRow: Identifiable, Equatable {
    var id: String { albumId.isEmpty ? "\(rank)-\(albumName)" : albumId }
    var rank: Int = 0
    var albumId: String = ""
    var albumName: String = ""
    var imageUrl: String = ""
    var amount: Double = 0
    var count: Int = 0
}

struct TradeRankPage: Equatable {
    var grain: String = ""
    var key: String = ""
    var label: String = ""
    var inProgress: Bool = false
    var totalTrades: Int = 0
    var hoursMissing: [String] = []
    var topAmount: [TradeRankRow] = []
    var topCount: [TradeRankRow] = []
    var message: String = ""
}

struct SynthActivity: Identifiable {
    var id: Int64
    var name: String
    var startTime: String = ""
    var maxSyntheticNum: Int64 = 0
}

struct SynthChannel: Identifiable {
    var id: Int64
    var name: String
}

struct SynthMaterial {
    var gid: Int64
    var name: String
    var albumId: Int64
}

struct ActivityDetail {
    var id: Int64
    var name: String
    var channels: [SynthChannel]
    var materials: [SynthMaterial]
}

struct PresaleItem: Identifiable {
    var id: Int64 { saleId }
    var saleId: Int64
    var name: String
    var price: Double
    var startTime: String = ""
}

struct IboxSegment: Identifiable, Equatable {
    var id: Int64
    var name: String
}

struct IboxMarketItem: Identifiable, Equatable {
    var id: Int64
    var name: String
    var coverPicUrl: String = ""
    var floorPrice: Double = 0
    var issueNum: Int64 = 0
    var circulationNum: Int64 = 0
    var tradeVolume: Int64 = 0
}

struct IboxMarketPage: Equatable {
    var items: [IboxMarketItem] = []
    var hasMore: Bool = false
    var total: Int = 0
}

struct IboxConsignRow: Identifiable, Equatable {
    var id: String
    var price: Double = 0
    var tokenId: String = ""
    var sellerName: String = ""
}

/// 列表缩略图：对齐网页 / Android `iboxThumb`
func iboxThumb(_ url: String?, size: Int = 88) -> String {
    let u = (url ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    guard !u.isEmpty else { return "" }
    if u.contains("x-oss-process=") { return u }
    let lower = u.lowercased()
    guard lower.contains("ibox.art") || lower.contains("aliyuncs.com") || lower.contains("iboxcdn") else { return u }
    let w = max(16, min(512, size))
    let process = "x-oss-process=image/resize,m_fill,w_\(w),h_\(w),limit_0"
    return u.contains("?") ? "\(u)&\(process)" : "\(u)?\(process)"
}

struct PaperSummary: Equatable {
    var cash: Double = 0
    var marketValue: Double = 0
    var equity: Double = 0
    var pnl: Double = 0
    var pnlRate: Double = 0
    var initialBalance: Double = 100_000
}

struct PaperPosition: Identifiable, Equatable {
    var id: Int64 { gid }
    var gid: Int64
    var name: String
    var cover: String = ""
    var qty: Int = 0
    var avgCost: Double = 0
    var floorPrice: Double = 0
    var marketValue: Double = 0
    var pnl: Double = 0
    var stale: Bool = false
}

struct PaperBoardRow: Identifiable, Equatable {
    var id: Int64 { userId }
    var userId: Int64
    var displayName: String
    var pnlRate: Double
    var equity: Double
    var rank: Int
}

struct PaperTradeRow: Identifiable, Equatable {
    var id: Int64
    var name: String
    var side: String
    var qty: Int
    var price: Double
    var amount: Double
    var createdAt: String
}

struct PaperWalletSnapshot: Equatable {
    var opened: Bool
    var displayName: String = ""
    var summary: PaperSummary? = nil
    var positions: [PaperPosition] = []
    var sellFeeRate: Double = 0.045
}

struct AnnounceFeedItem: Identifiable {
    var id: String { noticeId }
    var noticeId: String
    var seq: Int64
    var title: String
    var content: String
    var gids: [String: Int64]
}

struct CaptchaToken {
    var lotNumber: String
    var captchaOutput: String
    var passToken: String
    var genTime: String
}

final class ApiRepository {
    var siteBase: String = "https://m.iboxai.top/api"

    private func base() -> String { siteBase.trimmingCharacters(in: CharacterSet(charactersIn: "/")) }

    /// 对齐 Android `URLEncoder.encode`：JWT 里的 `/+=` 必须编码，`.urlQueryAllowed` 会漏掉导致 token 截断。
    private func qEnc(_ s: String) -> String {
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        return s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
    }

    private func siteSession(timeout: TimeInterval = 12) -> URLSession {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = timeout
        return URLSession(configuration: c)
    }

    private func jsonObject(_ data: Data) -> [String: Any] {
        (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
    }

    private func parseQuota(_ o: [String: Any]) -> QuotaInfo {
        QuotaInfo(
            used: o["used"] as? Int ?? (o["used"] as? NSNumber)?.intValue ?? 0,
            limit: o["limit"] as? Int ?? (o["limit"] as? NSNumber)?.intValue ?? 0,
            remaining: o["remaining"] as? Int ?? (o["remaining"] as? NSNumber)?.intValue ?? 0,
            unlimited: o["unlimited"] as? Bool ?? false,
            openNow: o["open_now"] as? Bool ?? true,
            openHours: o["open_hours"] as? String ?? ""
        )
    }

    func siteLogin(username: String, password: String) async throws -> SiteUser {
        let body = try JSONSerialization.data(withJSONObject: [
            "username": username.trimmingCharacters(in: .whitespaces),
            "password": password
        ])
        var req = URLRequest(url: URL(string: "\(base())/auth/login")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = body
        let (data, resp) = try await siteSession().data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let o = jsonObject(data)
        if code == 401 { throw NSError(domain: "site", code: 401, userInfo: [NSLocalizedDescriptionKey: "用户名或密码错误"]) }
        guard let token = o["token"] as? String, !token.isEmpty else {
            throw NSError(domain: "site", code: code, userInfo: [NSLocalizedDescriptionKey: (o["detail"] as? String) ?? "登录失败"])
        }
        return SiteUser(
            token: token,
            username: (o["username"] as? String) ?? username,
            isVip: o["is_vip"] as? Bool ?? false,
            isAdmin: o["is_admin"] as? Bool ?? false,
            isYearVip: o["is_year_vip"] as? Bool ?? false,
            isMonthVip: o["is_month_vip"] as? Bool ?? false,
            vipExpiresAt: "\(o["vip_expires_at"] ?? "")".replacingOccurrences(of: "null", with: "")
        )
    }

    func siteMe(platformToken: String) async throws -> SiteUser {
        var req = URLRequest(url: URL(string: "\(base())/auth/me")!)
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        let (data, resp) = try await siteSession().data(for: req)
        if (resp as? HTTPURLResponse)?.statusCode == 401 {
            throw NSError(domain: "site", code: 401, userInfo: [NSLocalizedDescriptionKey: JwtUtil.authExpiredTip])
        }
        let o = jsonObject(data)
        return SiteUser(
            token: platformToken,
            username: o["username"] as? String ?? "",
            isVip: o["is_vip"] as? Bool ?? false,
            isAdmin: o["is_admin"] as? Bool ?? false,
            isYearVip: o["is_year_vip"] as? Bool ?? false,
            isMonthVip: o["is_month_vip"] as? Bool ?? false,
            vipExpiresAt: "\(o["vip_expires_at"] ?? "")".replacingOccurrences(of: "null", with: "")
        )
    }

    /// iBox 上号后同步持仓快照到站点（需已登录网站会员）。
    func reportIboxPresence(
        platformToken: String,
        iboxToken: String,
        health: String = "",
        portfolio: [String: Any]? = nil
    ) async throws {
        let pt = platformToken.trimmingCharacters(in: .whitespacesAndNewlines)
        let tok = JwtUtil.normalize(iboxToken)
        guard !pt.isEmpty else {
            throw NSError(domain: "site", code: 1, userInfo: [NSLocalizedDescriptionKey: "no site token"])
        }
        guard !tok.isEmpty else {
            throw NSError(domain: "site", code: 1, userInfo: [NSLocalizedDescriptionKey: "no ibox token"])
        }
        var body: [String: Any] = ["token": tok, "health": health]
        if let portfolio { body["portfolio"] = portfolio }
        var req = URLRequest(url: URL(string: "\(base())/snipe/presence")!)
        req.httpMethod = "POST"
        req.setValue(JwtUtil.bearer(pt), forHTTPHeaderField: "Authorization")
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        req.timeoutInterval = 12
        let (data, resp) = try await siteSession().data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if code == 401 || code == 403 {
            throw NSError(domain: "site", code: code, userInfo: [NSLocalizedDescriptionKey: "网站登录失效"])
        }
        if code >= 400 {
            let msg = String(data: data, encoding: .utf8)?.prefix(80) ?? ""
            throw NSError(domain: "site", code: code, userInfo: [NSLocalizedDescriptionKey: "sync fail \(code): \(msg)"])
        }
        let o = jsonObject(data)
        if (o["status"] as? String) == "error" {
            let msg = (o["message"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
            throw NSError(domain: "site", code: 2, userInfo: [NSLocalizedDescriptionKey: (msg?.isEmpty == false ? msg! : "sync fail")])
        }
    }

    func fetchUserProxy(platformToken: String) async throws -> String {
        // 对齐 Android：优先 /auth/user/proxy，兼容旧 /auth/proxy
        for path in ["/auth/user/proxy", "/auth/proxy"] {
            var req = URLRequest(url: URL(string: "\(base())\(path)")!)
            req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
            guard let (data, resp) = try? await siteSession().data(for: req),
                  ((resp as? HTTPURLResponse)?.statusCode ?? 0) < 400 else { continue }
            let o = jsonObject(data)
            let url = (o["xiequ_url"] as? String) ?? (o["extract_url"] as? String) ?? (o["proxy"] as? String) ?? ""
            if !url.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return url }
        }
        return ""
    }

    func consumeLocal(platformToken: String, kind: String) async throws -> QuotaInfo {
        let body = try JSONSerialization.data(withJSONObject: [
            "platform_token": platformToken,
            "kind": kind
        ])
        var req = URLRequest(url: URL(string: "\(base())/snipe/local/consume")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = body
        req.timeoutInterval = 30
        let (data, resp) = try await siteSession(timeout: 30).data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let o = jsonObject(data)
        if code == 401 || code == 403 {
            throw NSError(domain: "quota", code: code, userInfo: [NSLocalizedDescriptionKey: (o["detail"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "无权限或登录过期"])
        }
        if o["status"] as? String != "ok" {
            throw NSError(domain: "quota", code: 1, userInfo: [NSLocalizedDescriptionKey: o["message"] as? String ?? "扣次失败"])
        }
        if let q = o["quota"] as? [String: Any] { return parseQuota(q) }
        return parseQuota(o)
    }

    /// NewBee 汇付自动支付（走网站 newbee_pay）
    func newbeeAutopay(
        nbToken: String,
        payPassword: String,
        orderId: String = "",
        buyMessage: String = "",
        buyData: [String: Any]? = nil,
        proxy: String = ""
    ) async throws -> (paid: Bool, message: String, orderId: String) {
        var body: [String: Any] = [
            "token": nbToken,
            "pay_password": payPassword,
            "proxy": proxy,
            "order_id": orderId,
            "buy_message": buyMessage
        ]
        if let buyData { body["buy_data"] = buyData }
        var req = URLRequest(url: URL(string: "\(base())/newbee/tech/autopay")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        req.timeoutInterval = 45
        let (data, _) = try await siteSession(timeout: 45).data(for: req)
        let o = jsonObject(data)
        let paid = o["paid"] as? Bool ?? false
        let msg = (o["message"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? (paid ? "支付成功" : "支付失败")
        return (paid, msg, o["order_id"] as? String ?? "")
    }

    /// NB 首发列表走网站（curl_cffi，避开 EdgeOne 拦直连）
    func fetchNbPresaleList(nbToken: String, proxy: String = "", page: Int = 1) async throws -> [NbPresaleItem] {
        let enc = { (s: String) in s.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? s }
        let url = URL(string: "\(base())/newbee/tech/presale/list?token=\(enc(nbToken))&proxy=\(enc(proxy))&page=\(page)&per_page=30")!
        let (data, _) = try await siteSession().data(from: url)
        let text = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if text.hasPrefix("<") {
            throw NSError(domain: "nb", code: 1, userInfo: [NSLocalizedDescriptionKey: "网站返回异常页，请检查网络/站点"])
        }
        let o = jsonObject(data)
        guard o["status"] as? String == "ok" else {
            throw NSError(domain: "nb", code: 1, userInfo: [NSLocalizedDescriptionKey: (o["message"] as? String) ?? "获取首发列表失败"])
        }
        let arr = o["items"] as? [[String: Any]] ?? []
        return arr.compactMap { it in
            let pid = JSONX.int64Val(it["pid"]) ?? 0
            guard pid > 0 else { return nil }
            let lim = Int(JSONX.int64Val(it["limit"]) ?? 0)
            return NbPresaleItem(
                pid: pid,
                name: (it["name"] as? String)?.isEmpty == false ? (it["name"] as! String) : "PID \(pid)",
                price: JSONX.doubleVal(it["price"]) ?? 0,
                startTime: (it["start_time"] as? String) ?? "",
                limit: lim > 0 ? lim : nil
            )
        }
    }

    func fetchNbPresaleDetail(nbToken: String, pid: Int64, proxy: String = "") async throws -> NbPresaleItem {
        let enc = { (s: String) in s.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? s }
        let url = URL(string: "\(base())/newbee/tech/presale/detail?token=\(enc(nbToken))&proxy=\(enc(proxy))&id=\(pid)")!
        let (data, _) = try await siteSession().data(from: url)
        let text = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if text.hasPrefix("<") {
            throw NSError(domain: "nb", code: 1, userInfo: [NSLocalizedDescriptionKey: "网站返回异常页"])
        }
        let o = jsonObject(data)
        guard o["status"] as? String == "ok", let it = o["item"] as? [String: Any] else {
            throw NSError(domain: "nb", code: 1, userInfo: [NSLocalizedDescriptionKey: (o["message"] as? String) ?? "获取详情失败"])
        }
        let p = JSONX.int64Val(it["pid"]) ?? pid
        let lim = Int(JSONX.int64Val(it["limit"]) ?? 0)
        return NbPresaleItem(
            pid: p,
            name: (it["name"] as? String)?.isEmpty == false ? (it["name"] as! String) : "PID \(p)",
            price: JSONX.doubleVal(it["price"]) ?? 0,
            startTime: (it["start_time"] as? String) ?? "",
            limit: lim > 0 ? lim : nil
        )
    }

    /// NB 市场搜索走网站转发（带会员 Authorization 可用私人代理）
    func searchNbMarket(nbToken: String, keywords: String, platformToken: String = "", proxy: String = "") async throws -> [NbMarketHit] {
        let enc = { (s: String) in s.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? s }
        let kw = keywords.trimmingCharacters(in: .whitespacesAndNewlines)
        var map: [Int64: NbMarketHit] = [:]
        for productType in [19, 25] {
            let urlStr = "\(base())/newbee/market/search?token=\(enc(nbToken))&proxy=\(enc(proxy))&page=1&per_page=20" +
                "&keywords=\(enc(kw))&product_type=\(productType)&time_type=1&sort=DESC&hot=0" +
                "&market_type=0&hasmarket=-1&order=fluctuation&collection_id="
            var req = URLRequest(url: URL(string: urlStr)!)
            if !platformToken.isEmpty {
                req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
            }
            let (data, _) = try await siteSession().data(for: req)
            let o = jsonObject(data)
            if o["status"] as? String != "ok" {
                if map.isEmpty {
                    throw NSError(domain: "nb", code: 1, userInfo: [NSLocalizedDescriptionKey: (o["message"] as? String) ?? "搜索失败"])
                }
                continue
            }
            for it in o["items"] as? [[String: Any]] ?? [] {
                let id = JSONX.int64Val(it["id"]) ?? 0
                guard id > 0, map[id] == nil else { continue }
                let floor = "\(it["floor"] ?? "")".replacingOccurrences(of: "null", with: "")
                map[id] = NbMarketHit(
                    id: id,
                    name: (it["name"] as? String)?.isEmpty == false ? (it["name"] as! String) : "PID \(id)",
                    floor: floor
                )
            }
            if !kw.isEmpty && map.values.contains(where: { $0.name.localizedCaseInsensitiveContains(kw) }) { break }
        }
        return Array(map.values)
    }

    func fetchSynthQuota(platformToken: String) async throws -> QuotaInfo {
        let enc = platformToken.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? platformToken
        let (data, resp) = try await siteSession().data(from: URL(string: "\(base())/snipe/synth-quota?client=app&platform_token=\(enc)")!)
        let o = jsonObject(data)
        if (resp as? HTTPURLResponse)?.statusCode == 403 {
            throw NSError(domain: "quota", code: 403, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "需要 VIP"])
        }
        if o["status"] as? String == "error" {
            throw NSError(domain: "quota", code: 1, userInfo: [NSLocalizedDescriptionKey: o["message"] as? String ?? "额度查询失败"])
        }
        return parseQuota(o)
    }

    func fetchPresaleQuota(platformToken: String) async throws -> QuotaInfo {
        let enc = platformToken.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? platformToken
        let (data, resp) = try await siteSession().data(from: URL(string: "\(base())/snipe/presale-quota?platform_token=\(enc)")!)
        let o = jsonObject(data)
        if (resp as? HTTPURLResponse)?.statusCode == 403 {
            throw NSError(domain: "quota", code: 403, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "需要 VIP"])
        }
        return parseQuota(o)
    }

    func fetchAnnounceQuota(platformToken: String) async throws -> QuotaInfo {
        let enc = platformToken.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? platformToken
        let (data, resp) = try await siteSession().data(from: URL(string: "\(base())/snipe/announce-lock/quota?platform_token=\(enc)")!)
        let o = jsonObject(data)
        if (resp as? HTTPURLResponse)?.statusCode == 403 {
            throw NSError(domain: "quota", code: 403, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "需要月卡或年卡"])
        }
        return parseQuota(o)
    }

    /// 盯盒逐笔成交（经站点，勿直连 dinghe）— 对齐 APK ApiRepository.fetchTradeRecords
    func fetchTradeRecords(
        gid: Int64,
        name: String = "",
        page: Int = 1,
        limit: Int = 20,
        platformToken: String = ""
    ) async throws -> TradeRecordsPage {
        guard gid > 0 else { throw NSError(domain: "trade", code: 1, userInfo: [NSLocalizedDescriptionKey: "gid required"]) }
        var qs = "hours=24&sample=0&limit=\(min(20, max(1, limit)))&page=\(max(1, page))"
        let nm = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if !nm.isEmpty, !nm.hasPrefix("藏品 #"), nm.range(of: #"^(?i)GID\s*\d+$"#, options: .regularExpression) == nil {
            qs += "&name=\(nm.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? nm)"
        }
        var req = URLRequest(url: URL(string: "\(base())/snipe/trade-records/\(gid)?\(qs)")!)
        req.httpMethod = "GET"
        let pt = JwtUtil.normalize(platformToken)
        if !pt.isEmpty {
            req.setValue(JwtUtil.bearer(pt), forHTTPHeaderField: "Authorization")
        }
        let (data, resp) = try await siteSession(timeout: 25).data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let o = jsonObject(data)
        if code >= 400 {
            throw NSError(domain: "trade", code: code, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? o["message"] as? String ?? "HTTP \(code)"])
        }
        if (o["status"] as? String) != "ok" {
            throw NSError(domain: "trade", code: -1, userInfo: [NSLocalizedDescriptionKey: o["message"] as? String ?? "加载失败"])
        }
        let sum = o["summary"] as? [String: Any] ?? [:]
        func sumNum(_ keys: String...) -> String {
            for k in keys {
                if let v = sum[k], !(v is NSNull) {
                    let s = "\(v)"
                    if !s.isEmpty, s != "null" { return s }
                }
            }
            return ""
        }
        let arr = (o["records"] as? [Any]) ?? []
        var rows: [TradeRecordRow] = []
        for raw in arr {
            guard let a = raw as? [String: Any] else { continue }
            let tid = (a["trade_id"] as? String) ?? (a["id"] as? String) ?? ""
            let token: String = {
                if let s = a["token_id"] as? String, s != "null" { return s }
                if let n = a["token_id"] as? NSNumber { return n.stringValue }
                return ""
            }()
            let price: String = {
                if let s = a["price"] as? String, s != "null" { return s }
                if let n = a["price"] as? NSNumber { return n.stringValue }
                return ""
            }()
            rows.append(TradeRecordRow(
                tradeId: tid,
                time: a["time"] as? String ?? "",
                date: a["date"] as? String ?? "",
                tokenId: token,
                price: price,
                qty: max(1, (a["qty"] as? Int) ?? (a["qty"] as? NSNumber)?.intValue ?? 1)
            ))
        }
        return TradeRecordsPage(
            records: rows,
            qty24h: sumNum("qty_24h", "today_qty"),
            amount24h: sumNum("amount_24h", "today_amount"),
            lastPrice: sumNum("last_price"),
            updatedAt: o["updated_at"] as? String ?? "",
            hasMore: o["has_more"] as? Bool ?? (o["has_more"] as? NSNumber)?.boolValue ?? false
        )
    }

    /// 盯盒大盘成交（站点代理，无需 iBox Token）
    func fetchPlatformTrades(page: Int = 1, pageSize: Int = 20) async throws -> PlatformTradesPage {
        let p = max(1, page)
        let ps = min(20, max(1, pageSize))
        let url = URL(string: "\(base())/snipe/dinghe/platform-trades?page=\(p)&pageSize=\(ps)")!
        let (data, resp) = try await siteSession(timeout: 25).data(from: url)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let o = jsonObject(data)
        if code >= 400 {
            throw NSError(domain: "platform", code: code, userInfo: [NSLocalizedDescriptionKey: o["message"] as? String ?? "HTTP \(code)"])
        }
        if (o["status"] as? String) != "ok" {
            return PlatformTradesPage(
                page: p,
                dingheOffline: o["dinghe_offline"] as? Bool ?? false,
                message: o["message"] as? String ?? "加载失败"
            )
        }
        let arr = (o["items"] as? [[String: Any]]) ?? []
        let rows: [PlatformTradeRow] = arr.map { a in
            let token: String = {
                if let s = a["token_id"] as? String, s != "null" { return s }
                if let n = a["token_id"] as? NSNumber { return n.stringValue }
                return ""
            }()
            let price: String = {
                if let s = a["price"] as? String, s != "null" { return s }
                if let n = a["price"] as? NSNumber { return n.stringValue }
                return ""
            }()
            return PlatformTradeRow(
                tradeId: a["trade_id"] as? String ?? "",
                tokenId: token,
                albumId: a["album_id"] as? String ?? "",
                albumName: a["album_name"] as? String ?? "",
                imageUrl: a["image_url"] as? String ?? "",
                price: price,
                tradeTime: a["trade_time"] as? String ?? ""
            )
        }
        return PlatformTradesPage(
            items: rows,
            page: (o["page"] as? Int) ?? (o["page"] as? NSNumber)?.intValue ?? p,
            hasMore: o["has_more"] as? Bool ?? (o["has_more"] as? NSNumber)?.boolValue ?? false
        )
    }

    /// 时段榜 Top30（只读落盘 / 当前小时活桶，无需 iBox Token）
    func fetchTradeRank(grain: String, key: String) async throws -> TradeRankPage {
        let g = grain.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let k = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard ["hour", "day", "week"].contains(g), !k.isEmpty else {
            throw NSError(domain: "rank", code: 1, userInfo: [NSLocalizedDescriptionKey: "grain/key required"])
        }
        let qs = "grain=\(g.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? g)&key=\(k.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? k)"
        let url = URL(string: "\(base())/snipe/trade-rank?\(qs)")!
        let (data, resp) = try await siteSession(timeout: 20).data(from: url)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let o = jsonObject(data)
        if code >= 400 {
            throw NSError(domain: "rank", code: code, userInfo: [NSLocalizedDescriptionKey: o["message"] as? String ?? "HTTP \(code)"])
        }
        if (o["status"] as? String) != "ok" {
            return TradeRankPage(message: o["message"] as? String ?? "加载失败")
        }
        func parseRows(_ arr: Any?) -> [TradeRankRow] {
            guard let list = arr as? [[String: Any]] else { return [] }
            return list.enumerated().map { i, a in
                let amount: Double = {
                    if let n = a["amount"] as? Double { return n }
                    if let n = a["amount"] as? NSNumber { return n.doubleValue }
                    if let s = a["amount"] as? String { return Double(s) ?? 0 }
                    return 0
                }()
                let count: Int = {
                    if let n = a["count"] as? Int { return n }
                    if let n = a["count"] as? NSNumber { return n.intValue }
                    return 0
                }()
                let rank: Int = {
                    if let n = a["rank"] as? Int { return n }
                    if let n = a["rank"] as? NSNumber { return n.intValue }
                    return i + 1
                }()
                return TradeRankRow(
                    rank: rank,
                    albumId: a["album_id"] as? String ?? "",
                    albumName: a["album_name"] as? String ?? "",
                    imageUrl: a["image_url"] as? String ?? "",
                    amount: amount,
                    count: count
                )
            }
        }
        let missing: [String] = {
            guard let arr = o["hours_missing"] as? [Any] else { return [] }
            return arr.compactMap { $0 as? String }.filter { !$0.isEmpty }
        }()
        return TradeRankPage(
            grain: o["grain"] as? String ?? g,
            key: o["key"] as? String ?? k,
            label: o["label"] as? String ?? "",
            inProgress: o["in_progress"] as? Bool ?? (o["in_progress"] as? NSNumber)?.boolValue ?? false,
            totalTrades: (o["total_trades"] as? Int) ?? (o["total_trades"] as? NSNumber)?.intValue ?? 0,
            hoursMissing: missing,
            topAmount: parseRows(o["top_amount"]),
            topCount: parseRows(o["top_count"])
        )
    }

    /// 盯盒单专辑历史成交
    func fetchAlbumTrades(
        albumId: String,
        page: Int = 1,
        pageSize: Int = 20,
        name: String = "",
        cover: String = ""
    ) async throws -> AlbumTradesPage {
        let aid = albumId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !aid.isEmpty else {
            throw NSError(domain: "album", code: 1, userInfo: [NSLocalizedDescriptionKey: "albumId required"])
        }
        let p = max(1, page)
        let ps = min(20, max(1, pageSize))
        var qs = "albumId=\(aid.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? aid)&page=\(p)&pageSize=\(ps)"
        let nm = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if !nm.isEmpty {
            qs += "&name=\(nm.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? nm)"
        }
        let cv = cover.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cv.isEmpty {
            qs += "&cover=\(cv.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? cv)"
        }
        let url = URL(string: "\(base())/snipe/dinghe/album-trades?\(qs)")!
        let (data, resp) = try await siteSession(timeout: 25).data(from: url)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let o = jsonObject(data)
        if code >= 400 {
            throw NSError(domain: "album", code: code, userInfo: [NSLocalizedDescriptionKey: o["message"] as? String ?? "HTTP \(code)"])
        }
        if (o["status"] as? String) != "ok" {
            return AlbumTradesPage(
                albumId: aid,
                page: p,
                dingheOffline: o["dinghe_offline"] as? Bool ?? false,
                message: o["message"] as? String ?? "加载失败"
            )
        }
        let sum = o["summary"] as? [String: Any] ?? [:]
        let arr = (o["records"] as? [[String: Any]]) ?? []
        var rows: [TradeRecordRow] = []
        for a in arr {
            let token: String = {
                if let s = a["token_id"] as? String, s != "null" { return s }
                if let n = a["token_id"] as? NSNumber { return n.stringValue }
                return ""
            }()
            let price: String = {
                if let s = a["price"] as? String, s != "null" { return s }
                if let n = a["price"] as? NSNumber { return n.stringValue }
                return ""
            }()
            rows.append(TradeRecordRow(
                tradeId: (a["trade_id"] as? String) ?? (a["id"] as? String) ?? "",
                time: a["time"] as? String ?? "",
                date: a["date"] as? String ?? "",
                tokenId: token,
                price: price,
                qty: max(1, (a["qty"] as? Int) ?? (a["qty"] as? NSNumber)?.intValue ?? 1)
            ))
        }
        return AlbumTradesPage(
            records: rows,
            albumId: (o["album_id"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? aid,
            name: (sum["name"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? name,
            cover: (sum["cover"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? cover,
            page: (o["page"] as? Int) ?? (o["page"] as? NSNumber)?.intValue ?? p,
            hasMore: o["has_more"] as? Bool ?? (o["has_more"] as? NSNumber)?.boolValue ?? false
        )
    }

    func fetchFastIndex() async throws -> [CollHit] {
        let url = URL(string: "\(base())/collections/fast-index")!
        let (data, _) = try await siteSession(timeout: 30).data(from: url)
        let o = jsonObject(data)
        let items = o["items"] as? [Any] ?? []
        return items.compactMap { el in
            guard let row = el as? [Any], row.count >= 2 else { return nil }
            let id = JSONX.int64Val(row[0]) ?? 0
            let name = (row[1] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            guard id > 0, !name.isEmpty else { return nil }
            let cover = row.count > 2 ? (row[2] as? String) ?? "" : ""
            let cs = row.count > 3 ? Int(JSONX.int64Val(row[3]) ?? 0) : 0
            return CollHit(id: id, name: name, coverUrl: cover, consignmentStatus: cs, source: "local")
        }
    }

    func recentCollections(offset: Int = 0, limit: Int = 20, refresh: Bool = false) async throws -> [CollHit] {
        let url = URL(string: "\(base())/collections/recent?offset=\(offset)&limit=\(limit)&refresh=\(refresh ? 1 : 0)")!
        let (data, _) = try await siteSession(timeout: refresh ? 25 : 12).data(from: url)
        return parseCollHits(data: data, textHint: String(data: data, encoding: .utf8))
    }

    func searchCollections(_ q: String, live: Bool = false) async throws -> [CollHit] {
        let qq = q.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !qq.isEmpty else { return [] }
        let enc = qq.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? qq
        let url = URL(string: "\(base())/collections/search?q=\(enc)&live=\(live ? 1 : 0)")!
        let (data, resp) = try await siteSession(timeout: live ? 25 : 12).data(from: url)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if code >= 400 {
            let o = jsonObject(data)
            throw NSError(domain: "search", code: code, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "搜索失败 HTTP\(code)"])
        }
        return parseCollHits(data: data, textHint: String(data: data, encoding: .utf8)).filter { $0.id > 0 }
    }

    private func parseCollHits(data: Data, textHint: String?) -> [CollHit] {
        let text = (textHint ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let arr: [[String: Any]]
        if text.hasPrefix("[") {
            arr = (try? JSONSerialization.jsonObject(with: data) as? [[String: Any]]) ?? []
        } else {
            let o = jsonObject(data)
            arr = (o["items"] as? [[String: Any]])
                ?? (o["results"] as? [[String: Any]])
                ?? (o["data"] as? [[String: Any]])
                ?? ((o["data"] as? [String: Any])?["list"] as? [[String: Any]])
                ?? []
        }
        return arr.compactMap { row in
            let id = JSONX.int64Val(row["id"])
                ?? JSONX.int64Val(row["groupId"])
                ?? JSONX.int64Val(row["digitalCollectionGroupId"])
                ?? 0
            let name = (row["name"] as? String) ?? (row["title"] as? String) ?? ""
            guard id > 0 else { return nil }
            let cover = (row["cover_url"] as? String) ?? (row["coverUrl"] as? String) ?? ""
            let cs = Int(JSONX.int64Val(row["consignment_status"]) ?? JSONX.int64Val(row["consignmentStatus"]) ?? 0)
            let floor = (row["floor_price"] as? Double)
                ?? (row["floorPrice"] as? Double)
                ?? Double(JSONX.int64Val(row["floor_price"]) ?? 0)
            let vol = (row["volume"] as? Double) ?? Double(JSONX.int64Val(row["volume"]) ?? 0)
            return CollHit(
                id: id,
                name: name.isEmpty ? "GID \(id)" : name,
                coverUrl: cover,
                consignmentStatus: cs,
                floorPrice: floor,
                volume: vol,
                source: (row["source"] as? String) ?? ""
            )
        }
    }

    func announceSubscribe(platformToken: String, iboxToken: String, clientId: String = "") async throws -> (clientId: String, seq: Int64, alive: Bool) {
        var body: [String: Any] = [
            "platform_token": platformToken,
            "token": JwtUtil.normalize(iboxToken)
        ]
        if !clientId.isEmpty { body["client_id"] = clientId }
        var req = URLRequest(url: URL(string: "\(base())/snipe/announce-lock/subscribe")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (data, resp) = try await siteSession().data(for: req)
        let o = jsonObject(data)
        if (resp as? HTTPURLResponse)?.statusCode == 403 {
            throw NSError(domain: "announce", code: 403, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? o["message"] as? String ?? "需要月卡或年卡"])
        }
        guard o["status"] as? String == "ok" else {
            throw NSError(domain: "announce", code: 1, userInfo: [NSLocalizedDescriptionKey: o["message"] as? String ?? "订阅失败"])
        }
        return (
            o["client_id"] as? String ?? clientId,
            (o["seq"] as? NSNumber)?.int64Value ?? 0,
            o["discoverer_alive"] as? Bool ?? false
        )
    }

    func announceFeed(platformToken: String, clientId: String, sinceSeq: Int64) async throws -> (seq: Int64, items: [AnnounceFeedItem]) {
        var comps = URLComponents(string: "\(base())/snipe/announce-lock/feed")!
        comps.queryItems = [
            URLQueryItem(name: "platform_token", value: platformToken),
            URLQueryItem(name: "since_seq", value: "\(sinceSeq)"),
            URLQueryItem(name: "client_id", value: clientId)
        ]
        var req = URLRequest(url: comps.url!)
        let (data, resp) = try await siteSession().data(for: req)
        let o = jsonObject(data)
        if (resp as? HTTPURLResponse)?.statusCode == 403 {
            throw NSError(domain: "announce", code: 403, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "需要月卡或年卡"])
        }
        guard o["status"] as? String == "ok" else {
            throw NSError(domain: "announce", code: 1, userInfo: [NSLocalizedDescriptionKey: o["message"] as? String ?? "feed 失败"])
        }
        let seq = (o["seq"] as? NSNumber)?.int64Value ?? sinceSeq
        let arr = o["items"] as? [[String: Any]] ?? []
        let items: [AnnounceFeedItem] = arr.map { row in
            var gids: [String: Int64] = [:]
            if let g = row["gids"] as? [String: Any] {
                for (k, v) in g {
                    if let n = v as? NSNumber { gids[k] = n.int64Value }
                }
            }
            return AnnounceFeedItem(
                noticeId: row["notice_id"] as? String ?? "",
                seq: (row["seq"] as? NSNumber)?.int64Value ?? 0,
                title: row["title"] as? String ?? "",
                content: row["content"] as? String ?? "",
                gids: gids
            )
        }
        return (seq, items)
    }

    func announceUnsubscribe(platformToken: String, clientId: String) async {
        guard !clientId.isEmpty else { return }
        let encPt = platformToken.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? platformToken
        let encCid = clientId.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? clientId
        var req = URLRequest(url: URL(string: "\(base())/snipe/announce-lock/unsubscribe?platform_token=\(encPt)&client_id=\(encCid)")!)
        req.httpMethod = "POST"
        _ = try? await siteSession().data(for: req)
    }

    /// 服务端极验（三期本地求解前的降级路径）
    func presaleVerify(iboxToken: String, preferredProxy: String = "") async throws -> CaptchaToken {
        var body: [String: Any] = ["token": JwtUtil.normalize(iboxToken)]
        if !preferredProxy.isEmpty { body["proxy"] = preferredProxy }
        var req = URLRequest(url: URL(string: "\(base())/snipe/presale-verify")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        req.timeoutInterval = 95
        let (data, _) = try await siteSession(timeout: 95).data(for: req)
        let o = jsonObject(data)
        guard o["status"] as? String == "ok" || o["lot_number"] != nil else {
            throw NSError(domain: "geetest", code: 1, userInfo: [NSLocalizedDescriptionKey: (o["message"] as? String) ?? "验证失败"])
        }
        return CaptchaToken(
            lotNumber: o["lot_number"] as? String ?? "",
            captchaOutput: o["captcha_output"] as? String ?? "",
            passToken: o["pass_token"] as? String ?? "",
            genTime: o["gen_time"] as? String ?? ""
        )
    }

    func newbeeLogin(platformToken: String, mobile: String, password: String) async throws -> (token: String, userId: Int64, nickname: String) {
        let body = try JSONSerialization.data(withJSONObject: [
            "mobile": mobile.trimmingCharacters(in: .whitespaces),
            "password": password
        ])
        var req = URLRequest(url: URL(string: "\(base())/newbee/login")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        req.httpBody = body
        req.timeoutInterval = 60
        let (data, resp) = try await siteSession(timeout: 60).data(for: req)
        if (resp as? HTTPURLResponse)?.statusCode == 401 {
            throw NSError(domain: "nb", code: 401, userInfo: [NSLocalizedDescriptionKey: JwtUtil.authExpiredTip])
        }
        let o = jsonObject(data)
        guard o["status"] as? String == "ok", let token = o["token"] as? String, !token.isEmpty else {
            throw NSError(domain: "nb", code: 1, userInfo: [NSLocalizedDescriptionKey: (o["message"] as? String) ?? "NB登录失败"])
        }
        return (
            token,
            (o["user_id"] as? NSNumber)?.int64Value ?? 0,
            o["nickname"] as? String ?? ""
        )
    }

    private let loginDeviceKey = "ibox.login.deviceId"

    /// 短信与验证码登录共用。换掉这个号，已发出的验证码会失效。
    func currentLoginDeviceId() -> String { loginDeviceId() }

    private func loginDeviceId() -> String {
        if let saved = UserDefaults.standard.string(forKey: loginDeviceKey), saved.count >= 8 {
            return saved
        }
        let id = "dev_" + UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
        UserDefaults.standard.set(id, forKey: loginDeviceKey)
        return id
    }

    private func rememberLoginDevice(_ id: String) {
        let t = id.trimmingCharacters(in: .whitespacesAndNewlines)
        guard t.count >= 8 else { return }
        UserDefaults.standard.set(t, forKey: loginDeviceKey)
    }

    func sendSmsAuto(phone: String, proxy: String = "", chain: String = "auto") async throws {
        let did = loginDeviceId()
        let body = try JSONSerialization.data(withJSONObject: [
            "phone": phone,
            "proxy": proxy,
            "device_id": did,
            "chain": chain.isEmpty ? "auto" : chain,
        ])
        var req = URLRequest(url: URL(string: "\(base())/snipe/send-sms-auto")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = body
        req.timeoutInterval = 8
        let (data, resp) = try await siteSession(timeout: 8).data(for: req)
        let o = jsonObject(data)
        let httpCode = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if httpCode >= 400 {
            throw NSError(domain: "sms", code: httpCode, userInfo: [NSLocalizedDescriptionKey: (o["message"] as? String) ?? "HTTP \(httpCode)"])
        }
        if o["status"] as? String != "ok" && o["ok"] as? Bool != true {
            throw NSError(domain: "sms", code: 1, userInfo: [NSLocalizedDescriptionKey: (o["message"] as? String) ?? "短信发送失败"])
        }
        if let back = o["device_id"] as? String {
            rememberLoginDevice(back)
        }
    }

    /// 验证码登录走网站 /snipe/login，带上发短信时的 device_id。极验模型留在服务器。
    func loginSms(phone: String, code: String) async throws -> (token: String, uid: Int64) {
        let did = loginDeviceId()
        let body = try JSONSerialization.data(withJSONObject: [
            "phone": phone.trimmingCharacters(in: .whitespacesAndNewlines),
            "code": code.trimmingCharacters(in: .whitespacesAndNewlines),
            "device_id": did,
            "direct": "1"
        ])
        var req = URLRequest(url: URL(string: "\(base())/snipe/login")!)
        req.httpMethod = "POST"
        req.httpBody = body
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.timeoutInterval = 60
        let (data, resp) = try await siteSession(timeout: 60).data(for: req)
        let httpCode = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw NSError(domain: "login", code: 1, userInfo: [NSLocalizedDescriptionKey: "响应无效"])
        }
        if httpCode >= 400 || (obj["status"] as? String) != "ok" {
            throw NSError(domain: "login", code: httpCode, userInfo: [NSLocalizedDescriptionKey: (obj["message"] as? String) ?? "登录失败"])
        }
        if let back = obj["device_id"] as? String {
            rememberLoginDevice(back)
        }
        guard let tokenRaw = obj["token"] as? String, !tokenRaw.isEmpty else {
            throw NSError(domain: "login", code: 2, userInfo: [NSLocalizedDescriptionKey: "无 token"])
        }
        let token = JwtUtil.normalize(tokenRaw)
        let uid = (obj["user_id"] as? NSNumber)?.int64Value ?? JwtUtil.uid(token) ?? 0
        return (token, uid)
    }

    /**
     * 验活必须打真实接口：仅看 JWT exp 会把「未到点但已服务端作废」的票判成有效。
     * 对齐 Android ApiRepository.verifyToken / 运营版。
     */
    func verifyIboxToken(_ token: String) async throws -> (token: String, uid: Int64) {
        let t = JwtUtil.normalize(token)
        guard !t.isEmpty, t.hasPrefix("eyJ") else {
            throw NSError(domain: "login", code: 1, userInfo: [NSLocalizedDescriptionKey: "Token 无效（未识别到 JWT）"])
        }
        guard let uid = JwtUtil.uid(t) else {
            throw NSError(domain: "login", code: 2, userInfo: [NSLocalizedDescriptionKey: "JWT 无 userId"])
        }
        if JwtUtil.isExpired(t) {
            throw NSError(domain: "login", code: 3, userInfo: [NSLocalizedDescriptionKey: JwtUtil.authExpiredTip])
        }
        let data = try await iboxGet(
            "/ibox-synthesis-service-go/synthetic/activity/list?pageNo=1&pageSize=1",
            token: t
        )
        let code = JSONX.code(data)
        let msg = JSONX.message(data)
        if code == 0 { return (t, uid) }
        if JwtUtil.isAuthFail(code: code, message: msg) || looksLikeDeadToken(code: code, message: msg) {
            throw NSError(
                domain: "login",
                code: 4,
                userInfo: [NSLocalizedDescriptionKey: msg.isEmpty ? "Token 已失效" : msg]
            )
        }
        // 非鉴权业务错（限流等）：仍算票可用
        if code > 0 { return (t, uid) }
        throw NSError(
            domain: "login",
            code: 5,
            userInfo: [NSLocalizedDescriptionKey: msg.isEmpty ? "验活失败 code=\(code)" : msg]
        )
    }

    private func looksLikeDeadToken(code: Int64, message: String) -> Bool {
        if code == 401 || code == 403 { return true }
        let m = message
        if m.contains("密码错误") { return true }
        if m.localizedCaseInsensitiveContains("token无效") { return true }
        if m.contains("Token无效") || m.contains("Token 无效") { return true }
        if m.localizedCaseInsensitiveContains("token") && m.contains("无效") { return true }
        return false
    }

    // MARK: - iBox 直连 API

    private let iboxHost = "https://sail-api.ibox.art"

    func iboxGet(_ path: String, token: String) async throws -> [String: Any] {
        let p = path.hasPrefix("/") ? path : "/\(path)"
        guard let url = URL(string: iboxHost + p) else { throw NSError(domain: "ibox", code: 1) }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        let auth = JwtUtil.bearer(token)
        let dev = IboxClient.makeDeviceId(token)
        for (k, v) in [
            "Authorization": auth, "platform-type": "1", "channel": "website",
            "device-id": dev, "User-Agent": "Dart/3.11 (dart:io)",
            "accept": "application/json", "Content-Type": "application/json;charset=UTF-8"
        ] { req.setValue(v, forHTTPHeaderField: k) }
        let (data, resp) = try await siteSession(timeout: 20).data(for: req)
        let status = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if status == 401 || status == 403 || status == 429 {
            return ["code": status, "message": "HTTP \(status)"]
        }
        let text = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !text.isEmpty else { return ["code": -1, "message": "empty"] }
        guard var obj = try JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String: Any] else {
            return ["code": status, "message": String(text.prefix(60))]
        }
        if obj["encryptKey"] != nil {
            let plain = try IboxCrypto.decryptResponse(text)
            obj = (try JSONSerialization.jsonObject(with: Data(plain.utf8)) as? [String: Any]) ?? obj
        }
        return obj
    }

    func fetchActivities(q: String, token: String) async throws -> [SynthActivity] {
        let qq = q.trimmingCharacters(in: .whitespacesAndNewlines)
        if qq.allSatisfy(\.isNumber), !qq.isEmpty {
            let d = try await fetchActivityDetail(id: Int64(qq) ?? 0, token: token)
            return [SynthActivity(id: d.id, name: d.name)]
        }
        var path = "/ibox-synthesis-service-go/synthetic/activity/list?pageNo=1&pageSize=20"
        if !qq.isEmpty {
            path += "&name=\(qq.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? qq)"
        }
        let data = try await iboxGet(path, token: token)
        if JSONX.code(data) != 0 { throw NSError(domain: "synth", code: Int(JSONX.code(data)), userInfo: [NSLocalizedDescriptionKey: JSONX.message(data)]) }
        let list = JSONX.dataDict(data)["list"] as? [[String: Any]] ?? []
        return list.compactMap { a in
            guard let id = JSONX.int64Val(a["id"]), id > 0 else { return nil }
            return SynthActivity(
                    id: id,
                name: a["name"] as? String ?? "活动 \(id)",
                startTime: "\(a["startTime"] ?? "")".replacingOccurrences(of: "null", with: ""),
                maxSyntheticNum: JSONX.int64Val(a["userMaxSyntheticNum"]) ?? JSONX.int64Val(a["maxSyntheticNum"]) ?? 0
            )
        }
    }

    func fetchActivityDetail(id: Int64, token: String) async throws -> ActivityDetail {
        let data = try await iboxGet("/ibox-synthesis-service-go/synthetic/activity/detail?id=\(id)", token: token)
        if JSONX.code(data) != 0 { throw NSError(domain: "synth", code: Int(JSONX.code(data)), userInfo: [NSLocalizedDescriptionKey: JSONX.message(data)]) }
        let a = JSONX.dataDict(data)
        let chArr = a["channels"] as? [[String: Any]] ?? []
        let channels = chArr.compactMap { ch -> SynthChannel? in
            guard let cid = JSONX.int64Val(ch["syntheticActivityId"]), cid > 0 else { return nil }
            return SynthChannel(id: cid, name: ch["name"] as? String ?? "通道 \(cid)")
        }
        let materials = try await channels.first.asyncMap { try await fetchChannelMaterials(centerId: $0.id, token: token) } ?? []
        return ActivityDetail(
            id: JSONX.int64Val(a["id"]) ?? id,
            name: a["name"] as? String ?? "活动 \(id)",
            channels: channels,
            materials: materials
        )
    }

    func fetchChannelMaterials(centerId: Int64, token: String) async throws -> [SynthMaterial] {
        let data = try await iboxGet("/ibox-synthesis-service-go/synthetic/center/\(centerId)", token: token)
        if JSONX.code(data) != 0 { throw NSError(domain: "synth", code: Int(JSONX.code(data)), userInfo: [NSLocalizedDescriptionKey: JSONX.message(data)]) }
        let c = JSONX.dataDict(data)
        let burn = c["burnAlbums"] as? [[String: Any]] ?? []
        var out: [SynthMaterial] = []
        for bg in burn {
            let gid = JSONX.int64Val(bg["groupId"]) ?? 0
            let albums = bg["albums"] as? [[String: Any]] ?? []
            for alb in albums {
                if let aid = JSONX.int64Val(alb["id"]), aid > 0 {
                    out.append(SynthMaterial(gid: gid, name: alb["name"] as? String ?? "材料", albumId: aid))
                }
            }
        }
        return out
    }

    func fetchPresaleList(iboxToken: String, proxyLine: String = "") async throws -> [PresaleItem] {
        let proxy = proxyLine.trimmingCharacters(in: .whitespacesAndNewlines)
        if !proxy.isEmpty {
            let body = try JSONSerialization.data(withJSONObject: ["token": JwtUtil.normalize(iboxToken), "proxy": proxy, "page": 1])
            var req = URLRequest(url: URL(string: "\(base())/snipe/presale-list")!)
            req.httpMethod = "POST"
            req.httpBody = body
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            let (data, _) = try await siteSession(timeout: 20).data(for: req)
            let o = jsonObject(data)
            if o["status"] as? String != "ok" {
                throw NSError(domain: "presale", code: 1, userInfo: [NSLocalizedDescriptionKey: o["message"] as? String ?? "列表失败"])
            }
            return parsePresaleItems(o["items"] as? [[String: Any]] ?? [])
        }
        let data = try await iboxGet("/public-service/sale-infos?pageNo=1&pageSize=20&sortField=0&sortType=1", token: iboxToken)
        if JSONX.code(data) != 0 { throw NSError(domain: "presale", code: Int(JSONX.code(data)), userInfo: [NSLocalizedDescriptionKey: JSONX.message(data)]) }
        return parsePresaleItems(JSONX.dataDict(data)["list"] as? [[String: Any]] ?? [])
    }

    private func parsePresaleItems(_ arr: [[String: Any]]) -> [PresaleItem] {
        arr.compactMap { a in
            let gid = a["digitalCollectionGroup"] as? [String: Any]
            let saleId = JSONX.int64Val(a["id"]) ?? JSONX.int64Val(a["saleId"]) ?? JSONX.int64Val(a["groupId"]) ?? 0
            guard saleId > 0 else { return nil }
            let name = (gid?["name"] as? String) ?? (a["name"] as? String) ?? "Sale \(saleId)"
            let price = JSONX.doubleVal(a["price"]) ?? JSONX.doubleVal(a["salePrice"]) ?? 0
            let start = "\(a["onSaleTime"] ?? a["startTime"] ?? a["saleTime"] ?? "")".replacingOccurrences(of: "null", with: "")
            return PresaleItem(saleId: saleId, name: name, price: price, startTime: start)
        }
    }

    func fetchPushEnabled(platformToken: String) async throws -> Bool {
        var req = URLRequest(url: URL(string: "\(base())/user/proxy")!)
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        let (data, resp) = try await siteSession().data(for: req)
        let o = jsonObject(data)
        if ((resp as? HTTPURLResponse)?.statusCode ?? 0) >= 400 {
            throw NSError(domain: "push", code: 1, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "读取推送开关失败"])
        }
        return o["push_enabled"] as? Bool ?? false
    }

    func setPushEnabled(platformToken: String, enabled: Bool) async throws {
        var req = URLRequest(url: URL(string: "\(base())/user/push-toggle?enabled=\(enabled)")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        req.httpBody = Data()
        _ = try await siteSession().data(for: req)
    }

    func bindWxpusher(platformToken: String, uid: String) async throws {
        let u = uid.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? uid
        var req = URLRequest(url: URL(string: "\(base())/push/bind?uid=\(u)")!)
        req.httpMethod = "POST"
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        req.httpBody = Data()
        let (data, resp) = try await siteSession().data(for: req)
        if ((resp as? HTTPURLResponse)?.statusCode ?? 0) >= 400 {
            let o = jsonObject(data)
            throw NSError(domain: "push", code: 1, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "绑定失败"])
        }
    }

    func followList(platformToken: String) async throws -> [FollowItem] {
        var req = URLRequest(url: URL(string: "\(base())/follow/list")!)
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        let (data, _) = try await siteSession().data(for: req)
        return parseFollowArray(data)
    }

    func followToggle(platformToken: String, groupId: Int64, groupName: String) async throws -> String {
        let name = groupName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? groupName
        var req = URLRequest(url: URL(string: "\(base())/follow/toggle?group_id=\(groupId)&group_name=\(name)")!)
        req.httpMethod = "POST"
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        req.httpBody = Data()
        let (data, resp) = try await siteSession().data(for: req)
        let o = jsonObject(data)
        if ((resp as? HTTPURLResponse)?.statusCode ?? 0) >= 400 {
            throw NSError(domain: "push", code: 1, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "关注失败"])
        }
        return o["status"] as? String ?? "ok"
    }

    func blockList(platformToken: String) async throws -> [FollowItem] {
        var req = URLRequest(url: URL(string: "\(base())/push/blocked")!)
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        let (data, _) = try await siteSession().data(for: req)
        return parseFollowArray(data)
    }

    func blockToggle(platformToken: String, groupId: Int64) async throws -> String {
        var req = URLRequest(url: URL(string: "\(base())/push/block?group_id=\(groupId)")!)
        req.httpMethod = "POST"
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        req.httpBody = Data()
        let (data, resp) = try await siteSession().data(for: req)
        let o = jsonObject(data)
        if ((resp as? HTTPURLResponse)?.statusCode ?? 0) >= 400 {
            throw NSError(domain: "push", code: 1, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "屏蔽失败"])
        }
        return o["status"] as? String ?? "ok"
    }

    func alertList(platformToken: String) async throws -> [PriceAlertItem] {
        var req = URLRequest(url: URL(string: "\(base())/alert/list")!)
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        let (data, _) = try await siteSession().data(for: req)
        let any = (try? JSONSerialization.jsonObject(with: data)) ?? []
        let arr = any as? [[String: Any]] ?? []
        return arr.compactMap { a in
            let gid = JSONX.int64Val(a["group_id"]) ?? 0
            guard gid > 0 else { return nil }
            let up = JSONX.doubleVal(a["alert_up"]).flatMap { $0 > 0 ? $0 : nil }
            let down = JSONX.doubleVal(a["alert_down"]).flatMap { $0 > 0 ? $0 : nil }
            return PriceAlertItem(
                groupId: gid,
                groupName: JSONX.stringVal(a["group_name"]).isEmpty ? "GID \(gid)" : JSONX.stringVal(a["group_name"]),
                alertUp: up,
                alertDown: down,
                enabled: (JSONX.int64Val(a["enabled"]) ?? 1) == 1
            )
        }
    }

    func alertSet(platformToken: String, groupId: Int64, groupName: String, alertUp: Double, alertDown: Double) async throws {
        let name = groupName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? groupName
        var req = URLRequest(url: URL(string: "\(base())/alert/set?group_id=\(groupId)&group_name=\(name)&alert_up=\(alertUp)&alert_down=\(alertDown)")!)
        req.httpMethod = "POST"
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        req.httpBody = Data()
        let (data, resp) = try await siteSession().data(for: req)
        if ((resp as? HTTPURLResponse)?.statusCode ?? 0) >= 400 {
            let o = jsonObject(data)
            throw NSError(domain: "push", code: 1, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "设置预警失败"])
        }
    }

    func alertDelete(platformToken: String, groupId: Int64) async throws {
        var req = URLRequest(url: URL(string: "\(base())/alert/delete?group_id=\(groupId)")!)
        req.httpMethod = "POST"
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        req.httpBody = Data()
        let (data, resp) = try await siteSession().data(for: req)
        if ((resp as? HTTPURLResponse)?.statusCode ?? 0) >= 400 {
            let o = jsonObject(data)
            throw NSError(domain: "push", code: 1, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "删除预警失败"])
        }
    }

    func pushAlert(platformToken: String, content: String, wxpusherUid: String = "") async throws {
        let body: [String: Any] = [
            "platform_token": platformToken,
            "wxpusher_uid": wxpusherUid,
            "content": content,
            "summary": String(content.prefix(40)),
            "action": "alert"
        ]
        var req = URLRequest(url: URL(string: "\(base())/snipe/push-link")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (raw, resp) = try await siteSession().data(for: req)
        let o = jsonObject(raw)
        if ((resp as? HTTPURLResponse)?.statusCode ?? 0) >= 400 {
            throw NSError(domain: "push", code: 1, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? o["message"] as? String ?? "HTTP"])
        }
        if o["status"] as? String != "ok" {
            throw NSError(domain: "push", code: 2, userInfo: [NSLocalizedDescriptionKey: o["message"] as? String ?? o["detail"] as? String ?? "微信推送失败"])
        }
    }

    // MARK: - 爬仓：活动市场（本机直连 sail-api，不经站点代拉）+ 模拟仓

    func fetchIboxSegments(iboxToken: String, timeRange: Int = 0) async throws -> [IboxSegment] {
        let tok = JwtUtil.normalize(iboxToken)
        guard !tok.isEmpty else {
            throw NSError(domain: "market", code: 1, userInfo: [NSLocalizedDescriptionKey: "请先登录 iBox"])
        }
        let path = "/public-service/markets/segments?timeRange=\(timeRange)&pageNo=1&pageSize=50"
        let data = try await iboxGet(path, token: tok)
        let code = JSONX.code(data)
        if code == 401 {
            throw NSError(domain: "market", code: Int(code), userInfo: [NSLocalizedDescriptionKey: JwtUtil.authExpiredTip])
        }
        let list = JSONX.dataList(data)
        if list.isEmpty && code != 0 {
            throw NSError(
                domain: "market",
                code: Int(code),
                userInfo: [NSLocalizedDescriptionKey: JSONX.message(data).isEmpty ? "segments fail" : JSONX.message(data)]
            )
        }
        return list.compactMap { s in
            let name = JSONX.stringVal(s["name"])
            guard !name.isEmpty else { return nil }
            return IboxSegment(id: JSONX.int64Val(s["id"]) ?? 0, name: name)
        }
    }

    func fetchIboxMarket(
        token: String,
        timeRange: Int = 0,
        pageNo: Int = 1,
        pageSize: Int = 20,
        segmentId: Int = -1,
        sortField: Int = 2,
        sortType: Int = 0,
        name: String = "",
        /// 0=不展开 1=全量 2=轻量(App)
        expandCollections: Int = 2
    ) async throws -> IboxMarketPage {
        let tok = JwtUtil.normalize(token)
        guard !tok.isEmpty else {
            throw NSError(domain: "market", code: 1, userInfo: [NSLocalizedDescriptionKey: "请先登录 iBox"])
        }
        let v2sf = (sortField == 2) ? "volume" : "floorPrice"
        let v2sort = (sortType == 0) ? "desc" : "asc"
        var path = "/public-service/v2/markets?pageNo=\(pageNo)&pageSize=\(pageSize)"
            + "&sortField=\(v2sf)&sort=\(v2sort)&timeRange=\(timeRange)"
        if segmentId != -1 {
            path += "&segmentId=\(segmentId)"
        }
        let kw = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if !kw.isEmpty {
            path += "&name=\(qEnc(kw))"
        }
        let data = try await iboxGet(path, token: tok)
        let code = JSONX.code(data)
        if code == 401 {
            throw NSError(domain: "market", code: Int(code), userInfo: [NSLocalizedDescriptionKey: JwtUtil.authExpiredTip])
        }
        let raw = JSONX.dataList(data)
        if code != 0 && raw.isEmpty {
            throw NSError(domain: "market", code: Int(code), userInfo: [NSLocalizedDescriptionKey: JSONX.message(data).isEmpty ? "market fail" : JSONX.message(data)])
        }
        let flat = try await expandMarketRows(raw, token: tok, timeRange: timeRange, mode: expandCollections)
        var items = flat.compactMap { Self.mapMarketItem($0) }
        // 对齐站点代拉：按成交量/地板排序
        if sortField == 2 {
            items.sort {
                if $0.tradeVolume != $1.tradeVolume { return sortType == 0 ? $0.tradeVolume > $1.tradeVolume : $0.tradeVolume < $1.tradeVolume }
                return $0.id < $1.id
            }
        } else {
            items.sort {
                if $0.floorPrice != $1.floorPrice { return sortType == 0 ? $0.floorPrice > $1.floorPrice : $0.floorPrice < $1.floorPrice }
                return $0.id < $1.id
            }
        }
        let d = JSONX.dataDict(data)
        var hasMore = d["hasMore"] as? Bool ?? false
        if !hasMore && raw.count >= pageSize { hasMore = true }
        let total = Int(JSONX.int64Val(d["total"]) ?? Int64(items.count))
        return IboxMarketPage(items: items, hasMore: hasMore, total: total)
    }

    /// 合集展开：0=丢掉合集壳 1=全量 2=轻量(最多8合集×UNFOCUSED×2页)
    private func expandMarketRows(
        _ raw: [[String: Any]],
        token: String,
        timeRange: Int,
        mode: Int
    ) async throws -> [[String: Any]] {
        if mode == 0 {
            return raw.filter { JSONX.stringVal($0["itemType"]) != "collection" }
        }
        let light = mode == 2
        let maxCollections = light ? 8 : 999
        let maxPages = light ? 2 : 12
        let filters = light ? ["UNFOCUSED"] : ["UNFOCUSED", "FOCUSED"]
        var out: [[String: Any]] = []
        var seen = Set<Int64>()
        for it in raw {
            if JSONX.stringVal(it["itemType"]) != "collection" {
                out.append(it)
                continue
            }
            let cid = JSONX.int64Val(it["itemId"]) ?? JSONX.int64Val(it["id"]) ?? 0
            guard cid > 0, !seen.contains(cid), seen.count < maxCollections else { continue }
            seen.insert(cid)
            var kids: [[String: Any]] = []
            for ff in filters {
                for pg in 1...maxPages {
                    let ap = "/public-service/v2/markets/collections/\(cid)/albums?timeRange=\(timeRange)&focusFilter=\(ff)&pageNo=\(pg)&pageSize=20"
                    let ad = try await iboxGet(ap, token: token)
                    let lst = JSONX.dataList(ad)
                    kids.append(contentsOf: lst)
                    let more = JSONX.dataDict(ad)["hasMore"] as? Bool ?? false
                    if lst.isEmpty || lst.count < 20 || !more { break }
                }
            }
            if !kids.isEmpty {
                out.append(contentsOf: kids)
            }
        }
        return out
    }

    private static func mapMarketItem(_ it: [String: Any]) -> IboxMarketItem? {
        let id = JSONX.int64Val(it["itemId"]) ?? JSONX.int64Val(it["id"]) ?? 0
        guard id > 0 else { return nil }
        let cover = JSONX.stringVal(it["coverUrl"]).isEmpty
            ? JSONX.stringVal(it["coverPicUrl"])
            : JSONX.stringVal(it["coverUrl"])
        return IboxMarketItem(
            id: id,
            name: JSONX.stringVal(it["name"]),
            coverPicUrl: cover,
            floorPrice: JSONX.doubleVal(it["floorPrice"]) ?? 0,
            issueNum: JSONX.int64Val(it["issueAmount"]) ?? JSONX.int64Val(it["issueNum"]) ?? 0,
            circulationNum: JSONX.int64Val(it["circulation"]) ?? JSONX.int64Val(it["circulationNum"]) ?? 0,
            tradeVolume: JSONX.int64Val(it["volume"]) ?? JSONX.int64Val(it["tradeVolume"]) ?? 0
        )
    }

    func fetchIboxConsign(token: String, groupId: Int64) async throws -> [IboxConsignRow] {
        guard groupId > 0 else {
            throw NSError(domain: "consign", code: 1, userInfo: [NSLocalizedDescriptionKey: "groupId required"])
        }
        let url = URL(string: "\(base())/snipe/ibox-consign?token=\(qEnc(token))&group_id=\(groupId)")!
        let (data, _) = try await siteSession(timeout: 25).data(from: url)
        let o = jsonObject(data)
        let ok = o["status"] as? String == "ok" || (o["code"] as? Int) == 0
        if !ok {
            throw NSError(domain: "consign", code: 2, userInfo: [NSLocalizedDescriptionKey: o["message"] as? String ?? "寄售加载失败"])
        }
        let arr: [[String: Any]] = {
            if let a = o["list"] as? [[String: Any]] { return a }
            if let a = o["items"] as? [[String: Any]] { return a }
            if let d = o["data"] as? [String: Any], let a = d["list"] as? [[String: Any]] { return a }
            if let raw = o["list"] as? [Any] { return raw.compactMap { $0 as? [String: Any] } }
            return []
        }()
        return arr.map { it in
            let price = JSONX.doubleVal(it["price"]) ?? 0
            let id = JSONX.stringVal(it["id"]).isEmpty
                ? "\(price)-\(JSONX.stringVal(it["tokenId"]))"
                : JSONX.stringVal(it["id"])
            let tokenId = JSONX.stringVal(it["tokenId"]).isEmpty
                ? JSONX.stringVal(it["token_id"])
                : JSONX.stringVal(it["tokenId"])
            let seller = JSONX.stringVal(it["sellerName"]).isEmpty
                ? JSONX.stringVal((it["seller"] as? [String: Any])?["name"])
                : JSONX.stringVal(it["sellerName"])
            return IboxConsignRow(id: id, price: price, tokenId: tokenId, sellerName: seller)
        }
    }

    func paperWallet(platformToken: String, floorsHint: String = "") async throws -> PaperWalletSnapshot {
        var urlStr = "\(base())/paper/wallet"
        if !floorsHint.isEmpty {
            let enc = floorsHint.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? floorsHint
            urlStr += "?floors_hint=\(enc)"
        }
        var req = URLRequest(url: URL(string: urlStr)!)
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        let (data, resp) = try await siteSession(timeout: 20).data(for: req)
        let o = jsonObject(data)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if code >= 400 {
            throw NSError(domain: "paper", code: code, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "wallet fail"])
        }
        guard o["status"] as? String == "ok" else {
            throw NSError(domain: "paper", code: 1, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "wallet fail"])
        }
        guard o["opened"] as? Bool == true else {
            return PaperWalletSnapshot(opened: false)
        }
        var summary: PaperSummary?
        if let sm = o["summary"] as? [String: Any] {
            summary = PaperSummary(
                cash: JSONX.doubleVal(sm["cash"]) ?? 0,
                marketValue: JSONX.doubleVal(sm["market_value"]) ?? 0,
                equity: JSONX.doubleVal(sm["equity"]) ?? 0,
                pnl: JSONX.doubleVal(sm["pnl"]) ?? 0,
                pnlRate: JSONX.doubleVal(sm["pnl_rate"]) ?? 0,
                initialBalance: JSONX.doubleVal(sm["initial_balance"]) ?? 100_000
            )
        }
        let arr = o["positions"] as? [[String: Any]] ?? (o["positions"] as? [Any])?.compactMap { $0 as? [String: Any] } ?? []
        let positions: [PaperPosition] = arr.compactMap { p in
            let gid = JSONX.int64Val(p["gid"]) ?? 0
            guard gid > 0 else { return nil }
            return PaperPosition(
                gid: gid,
                name: JSONX.stringVal(p["name"]),
                cover: JSONX.stringVal(p["cover"]),
                qty: Int(JSONX.int64Val(p["qty"]) ?? 0),
                avgCost: JSONX.doubleVal(p["avg_cost"]) ?? 0,
                floorPrice: JSONX.doubleVal(p["floor_price"]) ?? 0,
                marketValue: JSONX.doubleVal(p["market_value"]) ?? 0,
                pnl: JSONX.doubleVal(p["pnl"]) ?? 0,
                stale: p["stale"] as? Bool ?? false
            )
        }
        return PaperWalletSnapshot(
            opened: true,
            displayName: JSONX.stringVal(o["display_name"]),
            summary: summary,
            positions: positions,
            sellFeeRate: JSONX.doubleVal(o["sell_fee_rate"]) ?? 0.045
        )
    }

    func paperOpen(platformToken: String, displayName: String) async throws {
        let body = try JSONSerialization.data(withJSONObject: ["display_name": displayName])
        var req = URLRequest(url: URL(string: "\(base())/paper/open")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        req.httpBody = body
        let (data, resp) = try await siteSession().data(for: req)
        let o = jsonObject(data)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if code >= 400 || o["status"] as? String != "ok" {
            throw NSError(domain: "paper", code: code, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "开仓失败"])
        }
    }

    func paperBuy(platformToken: String, gid: Int64, qty: Int, name: String, cover: String, floorPrice: Double) async throws -> [String: Any] {
        try await paperTrade(platformToken: platformToken, side: "buy", gid: gid, qty: qty, name: name, cover: cover, floorPrice: floorPrice)
    }

    func paperSell(platformToken: String, gid: Int64, qty: Int, name: String, cover: String, floorPrice: Double) async throws -> [String: Any] {
        try await paperTrade(platformToken: platformToken, side: "sell", gid: gid, qty: qty, name: name, cover: cover, floorPrice: floorPrice)
    }

    private func paperTrade(platformToken: String, side: String, gid: Int64, qty: Int, name: String, cover: String, floorPrice: Double) async throws -> [String: Any] {
        let body = try JSONSerialization.data(withJSONObject: [
            "gid": gid, "qty": qty, "name": name, "cover": cover, "floor_price": floorPrice
        ])
        var req = URLRequest(url: URL(string: "\(base())/paper/\(side)")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        req.httpBody = body
        let (data, resp) = try await siteSession(timeout: 20).data(for: req)
        let o = jsonObject(data)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if code >= 400 || o["status"] as? String != "ok" {
            throw NSError(domain: "paper", code: code, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "下单失败"])
        }
        return o
    }

    func paperLeaderboard(platformToken: String, floorsHint: String = "", limit: Int = 50) async throws -> [PaperBoardRow] {
        var urlStr = "\(base())/paper/leaderboard?limit=\(limit)"
        if !floorsHint.isEmpty {
            let enc = floorsHint.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? floorsHint
            urlStr += "&floors_hint=\(enc)"
        }
        var req = URLRequest(url: URL(string: urlStr)!)
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        let (data, resp) = try await siteSession(timeout: 20).data(for: req)
        let o = jsonObject(data)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if code >= 400 {
            throw NSError(domain: "paper", code: code, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "榜单失败"])
        }
        let arr = o["items"] as? [[String: Any]] ?? (o["items"] as? [Any])?.compactMap { $0 as? [String: Any] } ?? []
        return arr.compactMap { r in
            let uid = JSONX.int64Val(r["user_id"]) ?? 0
            guard uid > 0 else { return nil }
            return PaperBoardRow(
                userId: uid,
                displayName: JSONX.stringVal(r["display_name"]),
                pnlRate: JSONX.doubleVal(r["pnl_rate"]) ?? 0,
                equity: JSONX.doubleVal(r["equity"]) ?? 0,
                rank: Int(JSONX.int64Val(r["rank"]) ?? 0)
            )
        }
    }

    func paperTrades(platformToken: String, page: Int = 1, pageSize: Int = 40) async throws -> [PaperTradeRow] {
        var req = URLRequest(url: URL(string: "\(base())/paper/trades?page=\(page)&page_size=\(pageSize)")!)
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        let (data, resp) = try await siteSession().data(for: req)
        let o = jsonObject(data)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if code >= 400 {
            throw NSError(domain: "paper", code: code, userInfo: [NSLocalizedDescriptionKey: o["detail"] as? String ?? "流水失败"])
        }
        let arr = o["items"] as? [[String: Any]] ?? (o["items"] as? [Any])?.compactMap { $0 as? [String: Any] } ?? []
        return arr.compactMap { t in
            let id = JSONX.int64Val(t["id"]) ?? 0
            guard id > 0 else { return nil }
            return PaperTradeRow(
                id: id,
                name: JSONX.stringVal(t["name"]),
                side: JSONX.stringVal(t["side"]),
                qty: Int(JSONX.int64Val(t["qty"]) ?? 0),
                price: JSONX.doubleVal(t["price"]) ?? 0,
                amount: JSONX.doubleVal(t["amount"]) ?? 0,
                createdAt: JSONX.stringVal(t["created_at"])
            )
        }
    }

    private func parseFollowArray(_ data: Data) -> [FollowItem] {
        let any = (try? JSONSerialization.jsonObject(with: data)) ?? []
        let arr = any as? [[String: Any]] ?? []
        return arr.compactMap { a in
            let gid = JSONX.int64Val(a["group_id"]) ?? 0
            guard gid > 0 else { return nil }
            return FollowItem(groupId: gid, groupName: JSONX.stringVal(a["group_name"]))
        }
    }

    // MARK: - 本机持仓活扫（白名单账号）

    func fetchWarehouseSsoPool(platformToken: String, limit: Int = 2000) async throws -> [String] {
        let lim = max(50, min(10000, limit))
        var req = URLRequest(url: URL(string: "\(base())/warehouse/sso-pool?limit=\(lim)&unlocked_only=true")!)
        req.httpMethod = "GET"
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        let (data, resp) = try await siteSession(timeout: 30).data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let o = jsonObject(data)
        if code == 403 {
            throw NSError(domain: "warehouse", code: 403, userInfo: [NSLocalizedDescriptionKey: (o["detail"] as? String) ?? "无本机活扫权限"])
        }
        if code == 401 {
            throw NSError(domain: "warehouse", code: 401, userInfo: [NSLocalizedDescriptionKey: "请先登录网站账号"])
        }
        guard (o["ok"] as? Bool) == true else {
            throw NSError(domain: "warehouse", code: code, userInfo: [NSLocalizedDescriptionKey: (o["detail"] as? String) ?? (o["message"] as? String) ?? "拉取地址库失败"])
        }
        let raw = o["ssos"] as? [Any] ?? []
        return raw.compactMap { $0 as? String }.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
    }

    /// 日活票车道（白名单）：多票轮询扫 SSO，规避单票 ~20 次上限
    func fetchLocalLiveLaneTokens(platformToken: String, limit: Int = 24) async throws -> [String] {
        let lim = max(1, min(60, limit))
        var req = URLRequest(url: URL(string: "\(base())/warehouse/local-live/lane-tokens?limit=\(lim)&min_left_s=120")!)
        req.httpMethod = "GET"
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        let (data, resp) = try await siteSession(timeout: 30).data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let o = jsonObject(data)
        if code == 403 {
            throw NSError(domain: "warehouse", code: 403, userInfo: [NSLocalizedDescriptionKey: (o["detail"] as? String) ?? "无本机活扫权限"])
        }
        if code == 401 {
            throw NSError(domain: "warehouse", code: 401, userInfo: [NSLocalizedDescriptionKey: "请先登录网站账号"])
        }
        guard (o["ok"] as? Bool) == true else {
            throw NSError(domain: "warehouse", code: code, userInfo: [NSLocalizedDescriptionKey: (o["detail"] as? String) ?? (o["message"] as? String) ?? "拉取车道票失败"])
        }
        let lanes = o["lanes"] as? [[String: Any]] ?? []
        return lanes.compactMap { row in
            let t = (row["token"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            return t.isEmpty ? nil : t
        }
    }

    func finalizeLocalLiveHold(
        platformToken: String,
        gid: Int64,
        name: String,
        summary: LocalLiveHoldSummary
    ) async throws {
        let body: [String: Any] = [
            "gid": gid,
            "name": name,
            "holds": summary.holds,
            "ok": summary.okCount,
            "locked": summary.locked,
            "rate": summary.rate,
            "errors": summary.errors,
            "done": summary.done,
            "total": summary.total,
            "locked_ssos": summary.lockedSsos,
            "stopped": summary.stopped || summary.rateHit,
        ]
        var req = URLRequest(url: URL(string: "\(base())/warehouse/local-live/finalize")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(JwtUtil.bearer(platformToken), forHTTPHeaderField: "Authorization")
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (data, resp) = try await siteSession(timeout: 30).data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let o = jsonObject(data)
        if code >= 400 || (o["ok"] as? Bool) == false {
            throw NSError(
                domain: "warehouse",
                code: code,
                userInfo: [NSLocalizedDescriptionKey: (o["detail"] as? String) ?? (o["message"] as? String) ?? "结果保存失败"]
            )
        }
    }
}

private extension Array {
    func asyncMap<T>(_ transform: (Element) async throws -> T) async rethrows -> [T] {
        var out: [T] = []
        for e in self { out.append(try await transform(e)) }
        return out
    }
}

private extension Optional {
    func asyncMap<T>(_ transform: (Wrapped) async throws -> T) async rethrows -> T? {
        guard let v = self else { return nil }
        return try await transform(v)
    }
}

enum JSONX {
    static func code(_ o: [String: Any]) -> Int64 {
        if let n = o["code"] as? NSNumber { return n.int64Value }
        if let i = o["code"] as? Int { return Int64(i) }
        if let s = o["code"] as? String, let i = Int64(s) { return i }
        return -1
    }
    static func message(_ o: [String: Any]) -> String { o["message"] as? String ?? o["msg"] as? String ?? "" }
    static func dataDict(_ o: [String: Any]) -> [String: Any] { o["data"] as? [String: Any] ?? [:] }
    static func dataList(_ o: [String: Any]) -> [[String: Any]] {
        let raw = dataDict(o)["list"]
        if let a = raw as? [[String: Any]] { return a }
        // JSONSerialization 常给出 [Any]，强转 [[String:Any]] 会静默空列表 → 卖求购/持仓假失败
        if let a = raw as? [Any] {
            return a.compactMap { $0 as? [String: Any] }
        }
        return []
    }
    static func doubleVal(_ v: Any?) -> Double? {
        if let n = v as? NSNumber { return n.doubleValue }
        if let s = v as? String { return Double(s) }
        return nil
    }
    /// 解析业务 ID：优先十进制字符串，避免 JSON Double→Int64 精度丢失。
    static func int64Val(_ v: Any?) -> Int64? {
        if v == nil || v is NSNull { return nil }
        if let i = v as? Int64 { return i }
        if let i = v as? Int { return Int64(i) }
        if let i = v as? UInt64, i <= UInt64(Int64.max) { return Int64(i) }
        if let s = v as? String {
            let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
            if t.isEmpty { return nil }
            if let i = Int64(t) { return i }
            if let d = Double(t), d == d.rounded(), d > 0, d <= Double(Int64.max) {
                return Int64(d)
            }
            return nil
        }
        if let n = v as? NSNumber {
            // 先走 stringValue（整型 NSNumber 保真）；Double 再兜底
            let s = n.stringValue
            if let i = Int64(s) { return i }
            let d = n.doubleValue
            if d == d.rounded(), d > 0, d <= Double(Int64.max) { return Int64(d) }
            return n.int64Value
        }
        return nil
    }

    /// 求购成交 relationId：官方字段别名；>0 才有效（勿用 groupId 冒充）。
    static func purchaseRelationId(_ row: [String: Any]) -> Int64 {
        for key in ["orderRelationId", "relationId", "relationID", "relation_id"] {
            if let v = int64Val(row[key]), v > 0 { return v }
        }
        return 0
    }
    static func stringVal(_ v: Any?) -> String {
        if let s = v as? String { return s }
        if let n = v as? NSNumber { return n.stringValue }
        if let n = int64Val(v) { return "\(n)" }
        return ""
    }
}
