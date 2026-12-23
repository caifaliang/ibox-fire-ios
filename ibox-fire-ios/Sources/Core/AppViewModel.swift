import Foundation
import Combine
import SwiftUI

enum AppPlatform: String {
    case ibox, newbee, topstar, ibpro
}

enum FeatureCat: String, CaseIterable, Identifiable {
    case tech, query_info, push_cat
    var id: String { rawValue }
    var label: String {
        switch self {
        case .tech: return "科技"
        case .query_info: return "查询信息"
        case .push_cat: return "推送"
        }
    }
}

enum TechMode: String, CaseIterable, Identifiable {
    case seg_snipe, ring, recommend_lock, announce, synth, presale, buy, sell, precision, batch, sweep, place
    case query_purchase, query_consignment, holdings, query
    case price_alert, market_push, announce_push, discover_push
    case nb_presale, nb_synth, nb_snipe
    case ts_market, ts_snipe
    case ib_presale, ib_snipe, ib_sell, ib_query
    case profile
    var id: String { rawValue }
    var label: String {
        switch self {
        case .seg_snipe: return "全盘捡漏"
        case .ring: return "求购互刷"
        case .recommend_lock: return "推荐锁定"
        case .announce: return "公告锁定"
        case .synth: return "抢合"
        case .presale: return "抢购"
        case .buy: return "捡漏"
        case .sell: return "卖求购"
        case .precision: return "精准射"
        case .batch: return "上下架"
        case .sweep: return "点对点"
        case .place: return "顶求购"
        case .query_purchase: return "查求购"
        case .query_consignment: return "查挂单"
        case .holdings: return "个人持仓"
        case .query: return "查询"
        case .price_alert: return "单图价格预警"
        case .market_push: return "全图异动推送"
        case .announce_push: return "公告推送"
        case .discover_push: return "发现趋势推送"
        case .nb_presale: return "抢购"
        case .nb_synth: return "抢合"
        case .nb_snipe: return "捡漏"
        case .ts_market: return "市场"
        case .ts_snipe: return "捡漏"
        case .ib_presale: return "抢购"
        case .ib_snipe: return "捡漏"
        case .ib_sell: return "卖求购"
        case .ib_query: return "查挂单"
        case .profile: return "我的"
        }
    }
    var category: FeatureCat {
        switch self {
        case .query_purchase, .query_consignment, .holdings, .query: return .query_info
        case .price_alert, .market_push, .announce_push, .discover_push: return .push_cat
        default: return .tech
        }
    }
    /// 日志桶：查求购/查挂单共用 query；价格预警/全图推送共用 push_watch
    var logKey: String {
        switch self {
        case .query_purchase, .query_consignment: return TechMode.query.rawValue
        case .market_push, .price_alert: return "push_watch"
        default: return rawValue
        }
    }
    var taskKind: TaskKind {
        switch self {
        case .query, .query_purchase, .query_consignment: return .query
        case .buy: return .buy
        case .sell: return .sell
        case .batch: return .batch
        case .announce: return .announce
        case .synth: return .synth
        case .presale: return .presale
        case .nb_presale: return .nbPresale
        case .nb_synth: return .nbSynth
        case .nb_snipe: return .nbSnipe
        case .ts_snipe: return .tsSnipe
        case .ib_presale: return .ibPresale
        case .ib_snipe: return .ibSnipe
        case .ib_sell: return .ibSell
        case .ib_query: return .ibQuery
        case .sweep: return .sweep
        case .place: return .place
        case .seg_snipe: return .segSnipe
        case .ring: return .ring
        case .recommend_lock: return .recommendLock
        case .market_push, .price_alert: return .marketPush
        case .announce_push: return .announcePush
        case .discover_push: return .discoverPush
        default: return .query
        }
    }
}

struct LogLine: Identifiable, Equatable {
    let id = UUID()
    let time: String
    let msg: String
    let type: String
}

@MainActor
final class AppViewModel: ObservableObject {
    static let queryDepths = [500, 1000, 2000, 3000, 4000, 5000, 6000, 10000]
    static let workerOptions = [1, 3, 5, 6, 8, 10, 12, 20]

    @Published var siteLoggedIn = false
    @Published var siteUser: SiteUser?
    @Published var siteUserName = ""
    @Published var sitePassword = ""
    @Published var siteError = ""

    @Published var iboxLoggedIn = false
    @Published var iboxToken = ""
    /// 续期票；短信登录写入，换票后覆盖；软失败勿清
    @Published var iboxRefreshToken = ""
    @Published var iboxTokenInput = ""
    @Published var iboxPhone = ""
    @Published var iboxCode = ""
    @Published var iboxLoginError = ""
    @Published var smsSent = false
    @Published var smsLoading = false
    @Published var loginLoading = false
    /// local=本机极验；auto=服务端自动过验证后发码；默认自动
    @Published var smsCaptchaMode: String = UserDefaults.standard.string(forKey: "ibox.sms.captcha_mode") == "local" ? "local" : "auto"

    @Published var nbLoggedIn = false
    @Published var nbToken = ""
    @Published var nbTokenInput = ""
    @Published var nbMobile = ""
    @Published var nbPassword = ""
    @Published var nbError = ""

    @Published var tsLoggedIn = false
    @Published var tsToken = ""
    @Published var tsTokenInput = ""
    @Published var tsAccount = ""
    @Published var tsPassword = ""
    @Published var tsNickname = ""
    @Published var tsError = ""
    @Published var tsLoginLoading = false

    @Published var ibLoggedIn = false
    @Published var ibToken = ""
    @Published var ibTokenInput = ""
    @Published var ibDeviceId = ""
    @Published var ibAccount = ""
    @Published var ibPassword = ""
    @Published var ibNickname = ""
    @Published var ibError = ""
    @Published var ibLoginLoading = false
    @Published var ibRoute = "direct" // direct | proxy
    @Published var ibPresaleItems: [IbSaleItem] = []
    @Published var ibPresaleSelected: IbSaleItem?
    @Published var ibPresaleQty = "1"
    @Published var ibPresaleAutoPay = true
    @Published var ibPresalePayPwd = ""
    @Published var ibSnipeSearch = ""
    @Published var ibSnipeHits: [IbMarketItem] = []
    @Published var ibSnipeGid: Int64 = 0
    @Published var ibSnipeName = ""
    @Published var ibSnipeGoodsType = 2
    @Published var ibSnipePrice = ""
    @Published var ibSnipeQty = "1"
    @Published var ibSnipeMode = "batch"
    @Published var ibSnipeIntervalMs: Double = 250
    @Published var ibSnipeAutoPay = true
    @Published var ibSnipePayPwd = ""
    @Published var ibSellMinPrice = ""
    @Published var ibSellQty = "1"
    @Published var ibSellPayPwd = ""
    @Published var ibSellTimed = false
    @Published var ibSellFireH = 0
    @Published var ibSellFireM = 0
    @Published var ibSellFireS = 0
    @Published var ibQueryDepth = 100

    @Published var appPlatform: AppPlatform = .ibox
    @Published var featureCat: FeatureCat = .tech
    @Published var techMode: TechMode = .seg_snipe

    @Published var collSearch = ""
    @Published var collHits: [CollHit] = []
    @Published var collRecentLoading = false
    @Published var collRecentHasMore = false
    @Published var collSearchMode = "query" // query | recent
    @Published var showGeetestSheet = false
    private var fastIndex: [CollHit] = []
    private var fastIndexReady = false
    private var recentOffset = 0
    private let recentPage = 20

    // 全盘捡漏
    @Published var segSnipeSegments: [SegmentInfo] = []
    @Published var segSnipeSegmentsLoading = false
    @Published var segSnipeSegmentId = -1
    @Published var segSnipeSegmentName = ""
    @Published var segSnipeIntervalSec = "3"
    @Published var segSnipeDropPct = "10"
    @Published var segSnipeQty = "1"
    @Published var segSnipeMaxSuccess = "1"
    @Published var segSnipeMaxPrice = ""
    @Published var segSnipeAutoPay = false
    @Published var segSnipePayPwd = ""

    // 推荐锁定
    @Published var recommendLockQty = "1"
    @Published var recommendLockMaxPrice = ""

    // 推送
    @Published var pushMarketEnabled = false
    @Published var pushPriceEnabled = false
    @Published var pushAnnounceEnabled = false
    @Published var pushDiscoverEnabled = false
    @Published var pushWxUid = ""
    @Published var pushFollows: [FollowItem] = []
    @Published var pushBlocks: [FollowItem] = []
    @Published var pushAlerts: [PriceAlertItem] = []
    @Published var pushFollowSearch = ""
    @Published var pushWatchLoading = false
    @Published var pushAlertDraftGid: Int64 = 0
    @Published var pushAlertDraftName = ""
    @Published var pushAlertDraftUp = ""
    @Published var pushAlertDraftDown = ""

    // 持仓
    @Published var holdingsItems: [HoldingGroup] = []
    @Published var holdingsPage = 1
    @Published var holdingsHasMore = false
    @Published var holdingsLoading = false
    @Published var holdingsKeyword = ""
    @Published var holdingsError = ""

    @Published var buyGid: Int64 = 0
    @Published var buyCname = ""
    @Published var buyPrice = ""
    @Published var buyQty = "1"
    @Published var buyMode = "cross"
    @Published var buyBatchInterval = "6"
    @Published var buyAutoPay = false
    @Published var buyPayPwd = ""

    @Published var sellGid: Int64 = 0
    @Published var sellCname = ""
    @Published var sellPrice = ""
    @Published var sellQty = "1"
    @Published var sellTimed = false
    @Published var sellFireH = 0
    @Published var sellFireM = 0
    @Published var sellFireS = 0

    // 顶求购
    @Published var placeGid: Int64 = 0
    @Published var placeCname = ""
    @Published var placePrice = ""
    @Published var placeQty = "1"
    @Published var placeAutoPay = true
    @Published var placePayPwd = ""
    @Published var placeRunning = false

    @Published var ringGid: Int64 = 0
    @Published var ringCname = ""
    @Published var ringPrice = ""
    @Published var ringTargetBuys = "2"
    /// 匹配求购单时从低价末页往上翻（仅指定站点账号可见）
    @Published var ringScanFromLow: Bool = UserDefaults.standard.bool(forKey: "ibox.ring.scan_from_low") {
        didSet { UserDefaults.standard.set(ringScanFromLow, forKey: "ibox.ring.scan_from_low") }
    }
    @Published var ringHoldCounts: [String: Int] = [:]
    @Published var ringBuyCounts: [String: Int] = [:]
    @Published var ringProbing = false
    @Published var ringLogFilter = ""

    @Published var precisionGid: Int64 = 0
    @Published var precisionCname = ""
    @Published var precisionOrders: [PrecisionOrder] = []
    @Published var precisionOrdersTotal = 0
    @Published var precisionOrdersPage = 1
    @Published var precisionOrdersLoading = false
    @Published var precisionSelectedOrder: PrecisionOrder?
    @Published var precisionHoldings: [PrecisionHolding] = []
    @Published var precisionHoldingsLoading = false
    @Published var precisionSelectedHoldingId: Int64 = 0
    @Published var precisionUuid = ""
    @Published var precisionUuidLoading = false
    @Published var precisionRunning = false
    @Published var precisionResult = ""

    @Published var batchGid: Int64 = 0
    @Published var batchCname = ""
    @Published var batchPrice = ""
    @Published var batchQty = "0"
    @Published var batchAction = "list"
    @Published var batchSafe = true

    @Published var sweepMarkerSearch = ""
    @Published var sweepMarkerHits: [CollHit] = []
    @Published var sweepMarkerGid: Int64 = 0
    @Published var sweepMarkerCname = ""
    @Published var sweepMarkerOrders: [SweepMarkerOrder] = []
    @Published var sweepMarkerSortValues = ""
    @Published var sweepMarkerHasMore = false
    @Published var sweepMarkerLoading = false
    @Published var sweepSeller: SweepSeller?
    @Published var sweepSellerConfirm: SweepSeller?
    @Published var sweepWhGroups: [SweepWhGroup] = []
    @Published var sweepWhItems: [SweepWhItem] = []
    @Published var sweepWhPage = 1
    @Published var sweepWhHasMore = false
    @Published var sweepWhLoading = false
    @Published var sweepSelected: [SweepSelectedItem] = []
    @Published var sweepGid: Int64 = 0
    @Published var sweepCname = ""
    @Published var sweepMaxPrice = ""
    @Published var sweepQty = "1"
    @Published var sweepAutoPay = false
    @Published var sweepPayPwd = ""
    @Published var sweepAutoSelecting = false
    @Published var sweepAutoSelectMsg = ""
    @Published var sweepHint = ""
    @Published var sweepHelp = false
    private var sweepAutoSelectGen = 0
    private var sweepAutoSelectTask: Task<Void, Never>?
    private var sweepMarkerSearchTask: Task<Void, Never>?

    @Published var queryGid: Int64 = 0
    @Published var queryCname = ""
    @Published var queryKind = "consignment"
    @Published var queryDepth = 1000
    @Published var queryScanned = 0
    @Published var queryApiTotal = 0
    @Published var queryProgressMsg = ""
    @Published var queryPages = 0
    @Published var queryActive = 0
    @Published var queryLocked = 0

    // 成交记录（官方 H5 第四芯片）
    @Published var tradeGid: Int64 = 0
    @Published var tradeCname = ""
    @Published var tradeRecords: [TradeRecordRow] = []
    @Published var tradeQty24h = ""
    @Published var tradeAmount24h = ""
    @Published var tradeLastPrice = ""
    @Published var tradeUpdatedAt = ""
    @Published var tradeHasMore = false
    @Published var tradeLoading = false
    @Published var tradeLoadingMore = false
    @Published var tradeErr = ""
    @Published var tradePage = 1
    private var tradeLoadTask: Task<Void, Never>?

    @Published var consignPwd = ""
    @Published var fireH = 0
    @Published var fireM = 0
    @Published var fireS = 0
    @Published var workers = 10

    @Published var activitySearch = ""
    @Published var activities: [SynthActivity] = []
    @Published var selectedActivity: SynthActivity?
    @Published var channels: [SynthChannel] = []
    @Published var channelId: Int64 = 0
    @Published var materials: [SynthMaterial] = []
    @Published var checkedAlbums: Set<Int64> = []
    @Published var synthQty = "1"
    /// direct=纯本机 | proxy=本机+易代理（对齐 Android synthRoute）
    @Published var synthRoute = "direct"
    @Published var synthAllowBatch = true
    /// 0=满额一批 1=每次1 10=每次10
    @Published var synthBatchChunk = 0
    @Published var busyMsg = ""

    @Published var synthQuota = QuotaInfo(limit: 2, remaining: 2)
    @Published var presaleQuota = QuotaInfo(limit: 1, remaining: 1)
    @Published var announceQuota = QuotaInfo(limit: 3, remaining: 3)

    @Published var presaleItems: [PresaleItem] = []
    @Published var presaleSelected: PresaleItem?
    @Published var presaleAutoPay = false
    @Published var presaleQty = "1"

    @Published var announceOrderMode = "batch"
    @Published var announceMaxPrice = ""
    @Published var announceMaxCount = "1"

    @Published var nbPresaleItems: [NbPresaleItem] = []
    @Published var nbPresaleSelected: NbPresaleItem?
    @Published var nbPresaleAutoPay = true
    @Published var nbPresalePayPwd = ""
    @Published var nbPresaleQty = "1"

    @Published var nbSynthItems: [NbMergeItem] = []
    @Published var nbSynthSelected: NbMergeItem?
    @Published var nbSynthMaterials: [NbMergeMaterial] = []
    @Published var nbSynthBfType = 0
    @Published var nbSynthSearch = ""
    @Published var nbSynthQty = "1"

    @Published var nbSnipeSearch = ""
    @Published var nbSnipeHits: [NbMarketHit] = []
    @Published var nbSnipePid: Int64 = 0
    @Published var nbSnipeName = ""
    @Published var nbSnipePrice = ""
    @Published var nbSnipeQty = "1"
    @Published var nbSnipeMode = "cross"
    @Published var nbSnipeAutoPay = true
    @Published var nbSnipePayPwd = ""

    @Published var tsMarketSearch = ""
    @Published var tsMarketHits: [TsMarketHit] = []
    @Published var tsSnipeSearch = ""
    @Published var tsSnipeHits: [TsMarketHit] = []
    @Published var tsSnipeGid: Int64 = 0
    @Published var tsSnipeName = ""
    @Published var tsSnipeGoodsType = 2
    @Published var tsSnipeBatchPay = false
    @Published var tsSnipeBatchNum = 1
    @Published var tsSnipePrice = ""
    @Published var tsSnipeQty = "1"
    @Published var tsSnipeMode = "auto"
    @Published var tsSnipeAutoPay = true
    @Published var tsSnipePayPwd = ""

    @Published var proxyExtractUrl = ""
    @Published var modeLogs: [String: [LogLine]] = [:]
    /// 全局历史操作日志（落盘，最新在前）
    @Published var opsLogs: [OpsLogEntry] = []
    @Published var logExpanded = false
    @Published var vipPreviewBanner = true

    /// iBox 本地账号池
    @Published var iboxAccounts: [IboxAccount] = []
    @Published var iboxAccountsBusy = false
    @Published var iboxAccountMsg = ""
    /// 科技鉴权失效后递增，ShellHost 切到「上号」
    @Published var pendingAccountsNavTick: Int = 0
    @Published var iboxH5BindSession = false

    private let prefs = UserDefaults.standard
    private let accountStore = IboxAccountStore()
    /// 爬仓等 UI 直调；站点 base 随 prefs 可变时请只改这一份
    let api = ApiRepository()
    let runner = TaskRunner.shared

    private let kSite = "ibox.site.token"
    private let kIbox = "ibox.jwt"
    private let kIboxRefresh = "ibox.refresh"
    private let kNb = "ibox.nb.token"
    private let kTs = "ibox.ts.token"
    private let kTsAccount = "ibox.ts.account"
    private let kIb = "ibox.ibpro.token"
    private let kIbDevice = "ibox.ibpro.device"
    private let kIbRoute = "ibox.ibpro.route"
    private let kPhone = "ibox.phone"
    private let kProxy = "ibox.proxy_api"
    private let kWorkers = "ibox.workers"
    private let kSynthRoute = "ibox.synth_route"
    private let kSynthAllowBatch = "ibox.synth_allow_batch"
    private let kSynthBatchChunk = "ibox.synth_batch_chunk"
    private var nbSnipeSearchTask: Task<Void, Never>?
    private var tsSearchTask: Task<Void, Never>?
    private var ibSnipeSearchTask: Task<Void, Never>?
    private var lastQuotaRefreshAt: TimeInterval = 0
    private var activePrep: String?

    init() {
        iboxPhone = prefs.string(forKey: kPhone) ?? ""
        workers = prefs.object(forKey: kWorkers) as? Int ?? 10
        LocalSailAuth.configureFromSiteBase(api.siteBase)
        ensureFastIndex()
        let route = prefs.string(forKey: kSynthRoute)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        synthRoute = (route == "proxy") ? "proxy" : "direct"
        if prefs.object(forKey: kSynthAllowBatch) != nil {
            synthAllowBatch = prefs.bool(forKey: kSynthAllowBatch)
        }
        if prefs.object(forKey: kSynthBatchChunk) != nil {
            synthBatchChunk = prefs.integer(forKey: kSynthBatchChunk)
        } else if !synthAllowBatch {
            synthBatchChunk = 1
        }
        let savedProxy = prefs.string(forKey: kProxy)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        proxyExtractUrl = ProxyPool.effectiveExtractUrl(savedProxy)
        // 空或旧订单 → 写入新默认，避免一直打已耗尽的易代理单
        if savedProxy.isEmpty || savedProxy != proxyExtractUrl {
            prefs.set(proxyExtractUrl, forKey: kProxy)
        }
        if let t = prefs.string(forKey: kSite), !t.isEmpty {
            Task { await restoreSite(t) }
        }
        let savedRefresh = prefs.string(forKey: kIboxRefresh)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if let t = prefs.string(forKey: kIbox), !t.isEmpty {
            // access 已过且无续期票才跳过；有续期票留给 ensureFresh
            if !JwtUtil.isExpired(t) || !savedRefresh.isEmpty {
                iboxToken = t
                iboxRefreshToken = savedRefresh
                iboxLoggedIn = true
                Task { await onIboxReady() }
            } else {
                prefs.removeObject(forKey: kIbox)
                prefs.removeObject(forKey: kIboxRefresh)
            }
        }
        hydrateIboxAccounts()
        ensureOpsLogsLoaded()
        if let t = prefs.string(forKey: kNb), !t.isEmpty {
            nbToken = t
            nbLoggedIn = true
            Task { await refreshNbPresaleList(silent: true) }
        }
        tsAccount = prefs.string(forKey: kTsAccount) ?? ""
        if let t = prefs.string(forKey: kTs), !t.isEmpty {
            tsToken = t
            tsLoggedIn = true
        }
        ibDeviceId = prefs.string(forKey: kIbDevice) ?? ""
        if ibDeviceId.isEmpty {
            ibDeviceId = IbproClient.stableDeviceId(seed: "ibpro-ios")
            prefs.set(ibDeviceId, forKey: kIbDevice)
        }
        let ibR = prefs.string(forKey: kIbRoute)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        ibRoute = (ibR == "proxy") ? "proxy" : "direct"
        if let t = prefs.string(forKey: kIb), !t.isEmpty {
            ibToken = t
            ibLoggedIn = true
            Task { await refreshIbPresaleList(silent: true) }
        }
        let s = AlertWatchStore.shared
        pushMarketEnabled = s.marketWatchEnabled
        pushPriceEnabled = s.priceAlertWatchEnabled
        pushAnnounceEnabled = s.announcePushEnabled
        pushDiscoverEnabled = s.discoverPushEnabled
        pushWxUid = s.wxpusherUid
        pushFollows = s.loadFollows()
        pushBlocks = s.loadBlocks()
        pushAlerts = s.loadAlerts()
    }

    var isCurrentModeLive: Bool {
        runner.isRunning(techMode.taskKind)
    }

    func stopTask(_ kind: TaskKind) {
        switch kind {
        case .announcePush:
            pushAnnounceEnabled = false
            AlertWatchStore.shared.announcePushEnabled = false
        case .discoverPush:
            pushDiscoverEnabled = false
            AlertWatchStore.shared.discoverPushEnabled = false
        case .marketPush:
            pushMarketEnabled = false
            pushPriceEnabled = false
            AlertWatchStore.shared.marketWatchEnabled = false
            AlertWatchStore.shared.priceAlertWatchEnabled = false
        default:
            break
        }
        runner.stop(kind)
    }

    func stopAllTasks() {
        pushMarketEnabled = false
        pushPriceEnabled = false
        pushAnnounceEnabled = false
        pushDiscoverEnabled = false
        syncAlertStore()
        runner.stopAll()
    }

    var isVip: Bool { siteUser?.isVip == true || siteUser?.isAdmin == true }
    var isYearVip: Bool { siteUser?.isYearVip == true || siteUser?.isAdmin == true }
    var isMonthVip: Bool { siteUser?.isMonthVip == true }
    var canAnnounce: Bool { siteUser?.isAdmin == true || isYearVip || isMonthVip || siteUser?.isVip == true }

    static let techTabs: [TechMode] = [
        .seg_snipe, .ring, .announce, .buy, .batch, .sell, .synth, .presale, .sweep, .precision, .recommend_lock
    ]
    static let queryTabs: [TechMode] = [.query_purchase, .query_consignment, .holdings]
    static let pushTabs: [TechMode] = [.price_alert, .market_push, .announce_push, .discover_push]

    var iboxTabs: [TechMode] {
        switch featureCat {
        case .tech: return Self.techTabs
        case .query_info: return Self.queryTabs
        case .push_cat: return Self.pushTabs
        }
    }
    var nbTabs: [TechMode] { [.nb_presale, .nb_synth, .nb_snipe] }
    var tsTabs: [TechMode] { [.ts_market, .ts_snipe] }
    var ibTabs: [TechMode] { [.ib_presale, .ib_snipe, .ib_sell, .ib_query] }

    var currentLogs: [LogLine] {
        modeLogs[techMode.logKey] ?? []
    }

    func appendLog(_ msg: String, type: String = "info", mode: TechMode? = nil) {
        let m = mode ?? techMode
        let key = m.logKey
        let time = bjTimeString()
        let line = "[\(time)] \(msg)"
        var list = modeLogs[key] ?? []
        list.insert(LogLine(time: time, msg: msg, type: type), at: 0)
        let cap = key == "ring" ? 2000 : 500
        if list.count > cap { list = Array(list.prefix(cap)) }
        modeLogs[key] = list
        OpsLogStore.append(mode: key, line: line)
        let entry = OpsLogEntry(mode: key, line: line, at: Int64(Date().timeIntervalSince1970 * 1000))
        opsLogs = ([entry] + opsLogs).prefix(OpsLogStore.maxLines).map { $0 }
        if key == techMode.logKey && runner.isRunning(techMode.taskKind) {
            logExpanded = true
        }
        // 成功/失败日志带触觉；引擎成功句也识别（多数仍打 type=info）
        Haptics.fromLog(msg: msg, type: type)
        // 通知栏成功弹窗（对齐 Android SuccessNotifier）
        SuccessNotifier.onLog(kind: m.rawValue, msg: msg)
        // 科技功能票死文案 → 退号并切上号
        if looksLikeIboxTokenDead(msg), iboxLoggedIn || !iboxToken.isEmpty {
            onIboxAuthExpired(msg.contains(JwtUtil.authExpiredTip) ? JwtUtil.authExpiredTip : String(msg.prefix(80)))
        }
    }

    private var authKickInFlight = false
    private var lastAuthKickAt: TimeInterval = 0

    /// 凡 401 / token 无效：停任务、剔除当前号、清会话、跳上号。403 勿调。
    func onIboxAuthExpired(_ reason: String = JwtUtil.authExpiredTip) {
        if !iboxLoggedIn && iboxToken.isEmpty { return }
        if loginLoading { return }
        let now = Date().timeIntervalSince1970
        if authKickInFlight || now - lastAuthKickAt < 2.5 { return }
        authKickInFlight = true
        lastAuthKickAt = now
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            defer { self.authKickInFlight = false }
            self.stopAllTasks()
            let tip = reason.isEmpty ? JwtUtil.authExpiredTip : String(reason.prefix(120))
            let tok = JwtUtil.normalize(self.iboxToken)
            let curId = self.accountStore.active()?.id
                ?? self.accountStore.load().first(where: { $0.token == tok })?.id
            if let curId {
                self.accountStore.remove(curId)
            }
            self.clearIboxSessionAndUi()
            self.iboxLoginError = tip
            self.iboxAccountMsg = "\(tip) · 已退出，请重新上号"
            self.pendingAccountsNavTick &+= 1
        }
    }

    private func looksLikeIboxTokenDead(_ msg: String) -> Bool {
        let m = msg.trimmingCharacters(in: .whitespacesAndNewlines)
        if m.isEmpty { return false }
        if m.localizedCaseInsensitiveContains("HTTP 403") { return false }
        if m.range(of: #"\bc[=:]?\s*403\b"#, options: .regularExpression) != nil { return false }
        // 约定：所有 401 = token 失效
        if m.localizedCaseInsensitiveContains("HTTP 401") || m.contains("业务401") ||
            m.range(of: #"\bc[=:]?\s*401\b"#, options: .regularExpression) != nil {
            return true
        }
        if m.contains(JwtUtil.authExpiredTip) { return true }
        if m.contains("Token失效") || m.contains("Token 失效") ||
            m.contains("token已失效") || m.contains("Token 可能失效") ||
            m.contains("Token已过期") || m.contains("Token 已过期") {
            return true
        }
        return JwtUtil.isAuthFail(code: 0, message: m) &&
            (m.localizedCaseInsensitiveContains("token") ||
                m.contains("登录过期") || m.contains("重新登陆") || m.contains("重新登录") ||
                m.contains("登录失效") || m.contains("登陆失效"))
    }

    func ensureOpsLogsLoaded() {
        opsLogs = OpsLogStore.load()
    }

    /// filter: `__all__` / `__live__` / mode key
    func clearOpsLogs(_ filter: String = "__all__") {
        switch filter {
        case "__all__", "":
            OpsLogStore.clear()
            opsLogs = []
            modeLogs = [:]
        case "__live__":
            // 对齐 APK：运行中各桶清盘 + 内存
            let live = Set(runner.runningKinds.map { ShellLogKeys.normalize($0) })
            for key in live {
                OpsLogStore.clearMode(key)
                modeLogs[key] = []
            }
            opsLogs = OpsLogStore.load()
        default:
            let m = ShellLogKeys.normalize(filter)
            OpsLogStore.clearMode(m)
            modeLogs[m] = []
            opsLogs = OpsLogStore.load()
        }
    }

    func opsLogsText(_ entries: [OpsLogEntry]? = nil) -> String {
        let list = entries ?? opsLogs
        return list.map { e in
            let name = FeatureCatalog.labelOf(e.mode)
            let label = name.isEmpty ? e.mode : name
            return "[\(label)] \(e.line)"
        }.joined(separator: "\n")
    }

    func openTechMode(_ modeKey: String) {
        let key = ShellLogKeys.normalize(modeKey)
        let raw = key == "push_watch" ? "market_push" : key
        if let mode = TechMode(rawValue: raw) {
            techMode = mode
            onTechModeChanged(mode)
            return
        }
        // TaskKind raw may differ (seg_snipe etc. already match TechMode)
        if let mode = TechMode.allCases.first(where: { $0.logKey == key || $0.rawValue == modeKey }) {
            techMode = mode
            onTechModeChanged(mode)
        }
    }

    var successNotifyEnabled: Bool {
        get { SuccessNotifier.enabled }
        set {
            SuccessNotifier.enabled = newValue
            objectWillChange.send()
        }
    }

    func clearLogs(_ mode: TechMode? = nil) {
        clearOpsLogs((mode ?? techMode).logKey)
    }

    func logsText(_ mode: TechMode? = nil) -> String {
        (modeLogs[(mode ?? techMode).logKey] ?? []).map { "[\($0.time)] \($0.msg)" }.joined(separator: "\n")
    }

    func selectFeatureCat(_ cat: FeatureCat) {
        featureCat = cat
        let tabs = iboxTabs
        if !tabs.contains(techMode), let first = tabs.first {
            techMode = first
            onTechModeChanged(first)
        }
    }

    private func syncAlertStore() {
        let s = AlertWatchStore.shared
        s.iboxToken = iboxToken
        s.platformToken = siteUser?.token ?? ""
        s.siteBase = api.siteBase
        s.marketWatchEnabled = pushMarketEnabled
        s.priceAlertWatchEnabled = pushPriceEnabled
        s.announcePushEnabled = pushAnnounceEnabled
        s.discoverPushEnabled = pushDiscoverEnabled
        s.wxpusherUid = pushWxUid
    }

    private func wxPush(_ content: String, mode: TechMode) {
        guard let pt = siteUser?.token, !pt.isEmpty else { return }
        let uid = pushWxUid
        Task {
            do {
                try await api.pushAlert(platformToken: pt, content: content, wxpusherUid: uid)
            } catch {
                await MainActor.run {
                    appendLog("微信推送失败: \(String(error.localizedDescription.prefix(40)))", type: "error", mode: mode)
                }
            }
        }
    }

    private func restoreSite(_ token: String) async {
        do {
            let u = try await api.siteMe(platformToken: token)
            siteUser = u
            siteLoggedIn = true
            vipPreviewBanner = !u.isVip && !u.isAdmin
            await syncUserProxyFromSite()
            await refreshAllQuotas(force: true)
        } catch {
            prefs.removeObject(forKey: kSite)
        }
    }

    private func onIboxReady() async {
        _ = await ensureFreshIboxAccess(slackMs: 2 * 60 * 60 * 1000)
        syncAlertStore()
        await refreshActivities("")
        await refreshPresaleList(silent: true)
        await refreshAllQuotas(force: true)
        await syncIboxHoldingsSnapshot()
    }

    /// H5 注入用：当前号续期票
    func currentRefreshToken() -> String {
        let s = iboxRefreshToken.trimmingCharacters(in: .whitespacesAndNewlines)
        if !s.isEmpty { return s }
        return accountStore.active()?.refreshToken.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    }

    func currentLoginDeviceId() -> String { api.currentLoginDeviceId() }

    /**
     access 临近过期时用 refresh 换新票；成功后旋转并持久化新 refresh。
     access 仍有余量时：续期失败不踢人、不清 refresh（软失败）。
     */
    @discardableResult
    func ensureFreshIboxAccess(slackMs: Int64 = 30 * 60 * 1000, force: Bool = false) async -> Bool {
        var access = JwtUtil.normalize(iboxToken)
        guard !access.isEmpty else { return false }
        let left = JwtUtil.leftMs(access)
        if !force && left > slackMs { return true }
        var refresh = iboxRefreshToken.trimmingCharacters(in: .whitespacesAndNewlines)
        if refresh.isEmpty {
            refresh = accountStore.active()?.refreshToken.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        }
        if refresh.isEmpty { return left > 0 }
        let did = api.currentLoginDeviceId()
        do {
            let nr = try await LocalSailAuth.refreshAccess(refreshToken: refresh, deviceId: did)
            let clean = JwtUtil.normalize(nr.token)
            let newRt = nr.refreshToken.trimmingCharacters(in: .whitespacesAndNewlines)
            await MainActor.run {
                self.iboxToken = clean
                self.iboxRefreshToken = newRt.isEmpty ? refresh : newRt
                self.iboxLoggedIn = true
                self.prefs.set(clean, forKey: self.kIbox)
                self.prefs.set(self.iboxRefreshToken, forKey: self.kIboxRefresh)
                if let id = self.accountStore.active()?.id {
                    self.accountStore.update(id) {
                        var a = $0
                        a.token = clean
                        a.refreshToken = self.iboxRefreshToken
                        return a
                    }
                } else {
                    self.upsertIboxAccountFromSession()
                }
                self.iboxAccounts = self.accountStore.load()
                self.appendLog("iBox access 已续期", type: "buy")
            }
            return true
        } catch {
            let err = error.localizedDescription
            let authDead = err.hasPrefix("AUTH_EXPIRED:")
            if left > 0 {
                await MainActor.run {
                    self.appendLog(
                        "iBox 续期暂未成功（access 仍有效）：\(String(err.replacingOccurrences(of: "AUTH_EXPIRED:", with: "").prefix(60)))",
                        type: "buy"
                    )
                }
                return true
            }
            if authDead {
                await MainActor.run {
                    self.appendLog("iBox 续期票已失效，请重新登录", type: "error")
                    self.onIboxAuthExpired(JwtUtil.authExpiredTip)
                }
                return false
            }
            await MainActor.run {
                self.appendLog("iBox 续期失败：\(String(err.prefix(60)))", type: "error")
            }
            return false
        }
    }

    /// iBox 上号/切号后：本机拉持仓并同步到站点快照（需已登录网站会员）。
    private func syncIboxHoldingsSnapshot() async {
        guard let ptRaw = siteUser?.token else { return }
        let pt = ptRaw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !pt.isEmpty else { return }
        let tok = JwtUtil.normalize(iboxToken)
        guard !tok.isEmpty else { return }
        var items: [[String: Any]] = []
        var kindsHint = 0
        var holdSum = 0
        var page = 1
        while items.count < 80 && page <= 4 {
            do {
                let r = try await HoldingsBrowse.page(token: tok, pageNo: page)
                if page == 1 { kindsHint = r.total }
                for g in r.items {
                    items.append(["name": String(g.name.prefix(80)), "holdNum": g.holdNum])
                    holdSum += max(0, g.holdNum)
                    if items.count >= 80 { break }
                }
                if !r.hasMore { break }
                page += 1
            } catch {
                break
            }
        }
        var portfolio: [String: Any]? = nil
        if !items.isEmpty || kindsHint > 0 {
            portfolio = [
                "status": "ok",
                "totalHoldings": holdSum,
                "totalKinds": kindsHint > 0 ? kindsHint : items.count,
                "items": items,
            ]
        }
        _ = try? await api.reportIboxPresence(platformToken: pt, iboxToken: tok, health: "ok", portfolio: portfolio)
    }

    func saveProxyExtractUrl() {
        let t = proxyExtractUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        proxyExtractUrl = ProxyPool.effectiveExtractUrl(t)
        prefs.set(proxyExtractUrl, forKey: kProxy)
    }

    func setWorkers(_ w: Int) {
        workers = w
        prefs.set(w, forKey: kWorkers)
    }

    func setSynthRoute(_ route: String) {
        synthRoute = (route == "proxy") ? "proxy" : "direct"
        prefs.set(synthRoute, forKey: kSynthRoute)
    }

    func setSynthAllowBatch(_ on: Bool) {
        synthAllowBatch = on
        prefs.set(on, forKey: kSynthAllowBatch)
        if !on {
            synthBatchChunk = 1
            prefs.set(1, forKey: kSynthBatchChunk)
        } else if synthBatchChunk == 1 {
            synthBatchChunk = 0
            prefs.set(0, forKey: kSynthBatchChunk)
        }
    }

    func setSynthBatchChunk(_ n: Int) {
        synthBatchChunk = n
        synthAllowBatch = n != 1
        prefs.set(n, forKey: kSynthBatchChunk)
        prefs.set(synthAllowBatch, forKey: kSynthAllowBatch)
    }

    private func syncUserProxyFromSite() async {
        guard let pt = siteUser?.token else { return }
        if let url = try? await api.fetchUserProxy(platformToken: pt), !url.isEmpty {
            proxyExtractUrl = url
            prefs.set(url, forKey: kProxy)
        }
    }

    func siteLogin() async {
        siteError = ""
        loginLoading = true
        defer { loginLoading = false }
        do {
            let u = try await api.siteLogin(username: siteUserName, password: sitePassword)
            siteUser = u
            siteLoggedIn = true
            vipPreviewBanner = !u.isVip && !u.isAdmin
            prefs.set(u.token, forKey: kSite)
            Haptics.success()
            await syncUserProxyFromSite()
            await refreshAllQuotas(force: true)
        } catch {
            siteError = error.localizedDescription
            Haptics.error()
        }
    }

    func siteLogout() {
        siteLoggedIn = false
        siteUser = nil
        prefs.removeObject(forKey: kSite)
        stopAllTasks()
    }

    func refreshAllQuotas(force: Bool = false) async {
        guard let pt = siteUser?.token else { return }
        let now = Date().timeIntervalSince1970
        if !force, now - lastQuotaRefreshAt < 12 { return }
        lastQuotaRefreshAt = now
        if let q = try? await api.fetchSynthQuota(platformToken: pt) { synthQuota = q }
        if let q = try? await api.fetchPresaleQuota(platformToken: pt) { presaleQuota = q }
        if isYearVip || isMonthVip || isVip {
            if let q = try? await api.fetchAnnounceQuota(platformToken: pt) { announceQuota = q }
        }
    }

    /// 对齐 Android setTechMode：切 Tab 后延迟刷新，12s 节流。
    func onTechModeChanged(_ mode: TechMode) {
        featureCat = mode.category
        switch mode {
        case .query_purchase: queryKind = "purchase"
        case .query_consignment: queryKind = "consignment"
        default: break
        }
        Task {
            try? await Task.sleep(nanoseconds: 120_000_000)
            guard techMode == mode else { return }
            switch mode {
            case .announce, .synth, .recommend_lock:
                await refreshAllQuotas(force: true)
            case .presale:
                await refreshAllQuotas(force: true)
                if iboxLoggedIn { await refreshPresaleList(silent: true) }
            case .nb_presale:
                if nbLoggedIn { await refreshNbPresaleList(silent: true) }
            case .nb_synth:
                if nbLoggedIn { await refreshNbSynthList(silent: true) }
            case .seg_snipe:
                if iboxLoggedIn && segSnipeSegments.isEmpty { await loadSegSnipeSegments(silent: true) }
            case .market_push, .price_alert, .announce_push, .discover_push:
                if siteLoggedIn { await refreshPushWatchConfig(silent: true) }
            case .holdings:
                if iboxLoggedIn && holdingsItems.isEmpty { await loadHoldings(reset: true) }
            default:
                break
            }
        }
    }

    private func prepBusy(_ kind: String, _ msg: String) -> Bool {
        if activePrep != nil { return false }
        activePrep = kind
        busyMsg = msg
        return true
    }

    private func clearPrep() {
        activePrep = nil
        busyMsg = ""
    }

    private func guardNotRunning(_ kind: TaskKind, prepKey: String) -> Bool {
        if runner.isRunning(kind) || activePrep == prepKey {
            if activePrep == prepKey { appendLog("准备中，请稍候…", type: "error") }
            return false
        }
        return true
    }

    func loginToken() {
        guard requireVip() else { return }
        let raw = iboxTokenInput.isEmpty ? iboxToken : iboxTokenInput
        loginLoading = true
        iboxLoginError = ""
        Task {
            do {
                // 加号前把当前号 UI 密码写回池，再清空会话密码，避免新号继承
                persistActiveIboxPasswordsFromUi()
                buyPayPwd = ""
                consignPwd = ""
                let pastedRefresh = JwtUtil.extractRefresh(raw)
                let (token, uid) = try await api.verifyIboxToken(raw)
                iboxToken = token
                if !pastedRefresh.isEmpty { iboxRefreshToken = pastedRefresh }
                iboxLoggedIn = true
                // 禁止沿用上一号手机号：Token 登录本身没有短信手机号
                iboxPhone = ""
                iboxLoginError = ""
                loginLoading = false
                prefs.set(token, forKey: kIbox)
                if !pastedRefresh.isEmpty {
                    prefs.set(pastedRefresh, forKey: kIboxRefresh)
                }
                prefs.removeObject(forKey: kPhone)
                upsertIboxAccountFromSession(uid: uid, loginVia: "token")
                let rtHint = pastedRefresh.isEmpty ? "" : " · 已存续期票"
                iboxAccountMsg = "Token 登录成功 · UID \(uid)\(rtHint)"
                appendLog("iBox Token 登录 UID=\(uid)\(rtHint)", type: "buy")
                await onIboxReady()
            } catch {
                iboxLoginError = error.localizedDescription
                loginLoading = false
            }
        }
    }

    func setSmsCaptchaMode(_ mode: String) {
        let m = mode == "auto" ? "auto" : "local"
        smsCaptchaMode = m
        UserDefaults.standard.set(m, forKey: "ibox.sms.captcha_mode")
    }

    func requestSendSms() {
        guard requireVip() else { return }
        let phone = iboxPhone.filter { !$0.isWhitespace }
        guard phone.count >= 11 else { iboxLoginError = "请输入手机号"; return }
        smsLoading = true
        smsSent = false
        prefs.set(phone, forKey: kPhone)
        if smsCaptchaMode == "auto" {
            iboxLoginError = ""
            Task {
                do {
                    try await api.sendSmsAuto(phone: phone, proxy: "", chain: "auto")
                    await MainActor.run {
                        smsSent = true
                        smsLoading = false
                        appendLog("自动验证码已发送", type: "buy")
                    }
                } catch {
                    await MainActor.run {
                        iboxLoginError = error.localizedDescription
                        smsLoading = false
                    }
                }
            }
            return
        }
        iboxLoginError = "请完成本地验证…"
        showGeetestSheet = true
    }

    func sendSmsAfterGeetest(_ outcome: Geetest4Outcome) {
        showGeetestSheet = false
        switch outcome {
        case .cancelled:
            smsLoading = false
            iboxLoginError = "已取消验证"
        case .error(let msg):
            smsLoading = false
            iboxLoginError = msg
        case .ok(let ticket):
            let phone = iboxPhone.filter { !$0.isWhitespace }
            smsLoading = true
            iboxLoginError = ""
            Task {
                do {
                    let did = api.currentLoginDeviceId()
                    try await LocalSailAuth.sendSms(phone: phone, deviceId: did, ticket: ticket)
                    await MainActor.run {
                        smsSent = true
                        smsLoading = false
                        appendLog("验证码已发送", type: "buy")
                    }
                } catch {
                    await MainActor.run {
                        iboxLoginError = error.localizedDescription
                        smsLoading = false
                    }
                }
            }
        }
    }

    /// 兼容旧调用名
    func sendSms() { requestSendSms() }

    func loginSms() {
        guard requireVip() else { return }
        let phone = iboxPhone.filter { !$0.isWhitespace }
        loginLoading = true
        iboxLoginError = ""
        Task {
            do {
                // 加号前写回当前号密码并清空会话，避免新号继承上一号支付/寄售密码
                persistActiveIboxPasswordsFromUi()
                buyPayPwd = ""
                consignPwd = ""
                let did = api.currentLoginDeviceId()
                let lr = try await LocalSailAuth.loginVerify(phone: phone, code: iboxCode, deviceId: did)
                iboxToken = lr.token
                iboxRefreshToken = lr.refreshToken.trimmingCharacters(in: .whitespacesAndNewlines)
                iboxPhone = phone
                iboxLoggedIn = true
                loginLoading = false
                prefs.set(lr.token, forKey: kIbox)
                prefs.set(iboxRefreshToken, forKey: kIboxRefresh)
                prefs.set(phone, forKey: kPhone)
                upsertIboxAccountFromSession(uid: lr.uid, loginVia: "sms")
                let rtHint = iboxRefreshToken.isEmpty ? "" : " · 已存续期票"
                iboxAccountMsg = "登录成功，已加入号池 · \(phone)\(rtHint)"
                appendLog("iBox 登录成功 \(phone) UID=\(lr.uid)\(rtHint)", type: "buy")
                await onIboxReady()
            } catch {
                iboxLoginError = error.localizedDescription
                loginLoading = false
            }
        }
    }

    func clearIbox() {
        let curId = accountStore.active()?.id
            ?? accountStore.load().first(where: { $0.token == JwtUtil.normalize(iboxToken) })?.id
        if let curId {
            deleteIboxAccount(curId)
            return
        }
        clearIboxSessionAndUi()
    }

    private func clearIboxSessionAndUi() {
        iboxLoggedIn = false
        iboxToken = ""
        iboxRefreshToken = ""
        selectedActivity = nil
        presaleSelected = nil
        precisionSelectedOrder = nil
        precisionSelectedHoldingId = 0
        activities = []
        presaleItems = []
        buyPayPwd = ""
        consignPwd = ""
        prefs.removeObject(forKey: kIbox)
        prefs.removeObject(forKey: kIboxRefresh)
        iboxAccounts = accountStore.load()
        iboxAccountMsg = ""
    }

    func refreshIboxAccounts() {
        iboxAccounts = accountStore.load()
    }

    private func hydrateIboxAccounts() {
        var list = accountStore.load()
        let tok = JwtUtil.normalize(iboxToken)
        if list.isEmpty, !tok.isEmpty {
            list = accountStore.upsert(
                IboxAccount(
                    token: tok,
                    uid: JwtUtil.uid(tok) ?? 0,
                    phone: iboxPhone,
                    note: IboxAccountStore.defaultNote(phone: iboxPhone, uid: JwtUtil.uid(tok) ?? 0),
                    deviceId: api.currentLoginDeviceId(),
                    refreshToken: iboxRefreshToken,
                    payPassword: buyPayPwd,
                    consignPassword: consignPwd,
                    active: true
                )
            )
        }
        if let active = accountStore.active() ?? list.first, !active.token.isEmpty {
            if !active.active { accountStore.setActive(active.id) }
            iboxAccounts = accountStore.load()
            iboxToken = active.token
            if !active.refreshToken.isEmpty {
                iboxRefreshToken = active.refreshToken
            }
            iboxLoggedIn = true
            if !active.phone.isEmpty { iboxPhone = active.phone }
            if !active.payPassword.isEmpty { buyPayPwd = active.payPassword }
            if !active.consignPassword.isEmpty { consignPwd = active.consignPassword }
            prefs.set(active.token, forKey: kIbox)
            prefs.set(iboxRefreshToken, forKey: kIboxRefresh)
        } else {
            iboxAccounts = list
        }
    }

    /// 把当前会话里的支付/寄售密码写回活跃号（切号/加号前调用）。
    private func persistActiveIboxPasswordsFromUi() {
        guard let curId = accountStore.active()?.id else { return }
        accountStore.update(curId) {
            var a = $0
            if !buyPayPwd.isEmpty { a.payPassword = buyPayPwd }
            if !consignPwd.isEmpty { a.consignPassword = consignPwd }
            return a
        }
    }

    func upsertIboxAccountFromSession(uid: Int64? = nil, loginVia: String = "") {
        let tok = JwtUtil.normalize(iboxToken)
        guard !tok.isEmpty else { return }
        let u = uid ?? JwtUtil.uid(tok) ?? 0
        let via = loginVia.isEmpty ? (iboxPhone.isEmpty ? "token" : "sms") : loginVia
        let phone = via == "token" ? "" : iboxPhone
        // 登录加号不传会话密码：新号保持空；同 uid 重登由 store 空白合并保留旧密码
        accountStore.upsert(
            IboxAccount(
                token: tok,
                uid: u,
                phone: phone,
                note: IboxAccountStore.defaultNote(phone: phone, uid: u),
                deviceId: api.currentLoginDeviceId(),
                refreshToken: iboxRefreshToken.trimmingCharacters(in: .whitespacesAndNewlines),
                payPassword: "",
                consignPassword: "",
                loginVia: via,
                alive: true,
                active: true
            )
        )
        iboxAccounts = accountStore.load()
        if let a = accountStore.active() {
            buyPayPwd = a.payPassword
            consignPwd = a.consignPassword
        } else {
            buyPayPwd = ""
            consignPwd = ""
        }
    }

    func iboxFireBusy() -> Bool {
        !runner.runningKinds.isEmpty || activePrep != nil
    }

    func switchIboxAccount(_ id: String) {
        if iboxFireBusy() {
            iboxAccountMsg = "请先停止本地任务再切号"
            return
        }
        if let curId = accountStore.active()?.id {
            accountStore.update(curId) {
                var a = $0
                a.payPassword = buyPayPwd
                a.consignPassword = consignPwd
                return a
            }
        }
        guard let acc = accountStore.load().first(where: { $0.id == id }) else { return }
        accountStore.setActive(id)
        iboxToken = acc.token
        iboxRefreshToken = acc.refreshToken
        iboxLoggedIn = !acc.token.isEmpty
        iboxPhone = acc.isTokenLogin() ? "" : acc.phone
        buyPayPwd = acc.payPassword
        consignPwd = acc.consignPassword
        selectedActivity = nil
        presaleSelected = nil
        precisionSelectedOrder = nil
        precisionSelectedHoldingId = 0
        prefs.set(acc.token, forKey: kIbox)
        prefs.set(acc.refreshToken, forKey: kIboxRefresh)
        if acc.isTokenLogin() || acc.phone.isEmpty {
            prefs.removeObject(forKey: kPhone)
        } else {
            prefs.set(acc.phone, forKey: kPhone)
        }
        iboxAccounts = accountStore.load()
        iboxAccountMsg = "已切换：\(acc.note.isEmpty ? acc.displayLabel() : acc.note)"
        Task {
            _ = await ensureFreshIboxAccess(slackMs: 2 * 60 * 60 * 1000)
            await syncIboxHoldingsSnapshot()
        }
    }

    func deleteIboxAccount(_ id: String) {
        if iboxFireBusy() {
            iboxAccountMsg = "请先停止本地任务再退出账号"
            return
        }
        let wasActive = accountStore.active()?.id == id
            || accountStore.load().first(where: { $0.id == id })?.token == JwtUtil.normalize(iboxToken)
        accountStore.remove(id)
        let rest = accountStore.load()
        if wasActive {
            if let next = rest.first {
                switchIboxAccount(next.id)
                iboxAccountMsg = "已退出并切到：\(next.note.isEmpty ? next.displayLabel() : next.note)"
            } else {
                clearIboxSessionAndUi()
            }
        } else {
            iboxAccounts = rest
            iboxAccountMsg = "已退出该账号"
        }
    }

    func patchIboxAccount(
        id: String,
        note: String? = nil,
        payPassword: String? = nil,
        consignPassword: String? = nil,
        clearIssue: Bool = false
    ) {
        accountStore.update(id) {
            var a = $0
            let payChanged = payPassword != nil && payPassword != a.payPassword
            let consignChanged = consignPassword != nil && consignPassword != a.consignPassword
            if let note { a.note = note.trimmingCharacters(in: .whitespacesAndNewlines) }
            if let payPassword { a.payPassword = payPassword }
            if let consignPassword { a.consignPassword = consignPassword }
            if clearIssue || payChanged || consignChanged { a.issueHint = "" }
            return a
        }
        if accountStore.active()?.id == id {
            if let payPassword { buyPayPwd = payPassword }
            if let consignPassword { consignPwd = consignPassword }
        }
        iboxAccounts = accountStore.load()
        iboxAccountMsg = "已保存账号设置"
    }

    func markIboxAccountIssue(key: String, message: String) {
        let hint = String(message.prefix(160))
        let list = accountStore.load()
        guard let target = list.first(where: {
            $0.id == key
                || $0.slotKey() == key
                || $0.phone == key
                || $0.displayLabel() == key
                || ($0.phone.isEmpty ? "uid\($0.uid)" : $0.phone) == key
        }) else { return }
        accountStore.update(target.id) {
            var a = $0
            a.issueHint = hint
            return a
        }
        iboxAccounts = accountStore.load()
        iboxAccountMsg = "账号异常 · \(target.displayLabel()) · \(hint) · 请到「上号」改支付/寄售密码"
        busyMsg = "已因账号异常停止，请先修号"
    }

    func clearIboxAccountIssue(_ id: String) {
        accountStore.update(id) {
            var a = $0
            a.issueHint = ""
            return a
        }
        iboxAccounts = accountStore.load()
        iboxAccountMsg = "已清除异常标记"
    }

    func setIboxH5BindSession(_ on: Bool) {
        iboxH5BindSession = on
    }

    func verifyIboxAccount(_ id: String) {
        guard let acc = accountStore.load().first(where: { $0.id == id }) else { return }
        iboxAccountsBusy = true
        iboxAccountMsg = "验活中…"
        Task {
            do {
                _ = try await api.verifyIboxToken(acc.token)
                accountStore.update(id) {
                    var a = $0
                    a.alive = true
                    return a
                }
                await MainActor.run {
                    iboxAccounts = accountStore.load()
                    iboxAccountMsg = "验活通过：\(acc.note.isEmpty ? "uid \(acc.uid)" : acc.note)"
                    iboxAccountsBusy = false
                }
            } catch {
                accountStore.update(id) {
                    var a = $0
                    a.alive = false
                    return a
                }
                await MainActor.run {
                    iboxAccounts = accountStore.load()
                    iboxAccountMsg = "验活失败：\(error.localizedDescription.prefix(48))"
                    iboxAccountsBusy = false
                }
            }
        }
    }

    func verifyAllIboxAccounts() {
        let list = accountStore.load()
        guard !list.isEmpty else {
            iboxAccountMsg = "账号池为空"
            return
        }
        iboxAccountsBusy = true
        iboxAccountMsg = "一键验活 \(list.count) 号…"
        Task {
            var live = 0
            for (i, acc) in list.enumerated() {
                do {
                    _ = try await api.verifyIboxToken(acc.token)
                    live += 1
                    accountStore.update(acc.id) {
                        var a = $0
                        a.alive = true
                        return a
                    }
                } catch {
                    accountStore.update(acc.id) {
                        var a = $0
                        a.alive = false
                        return a
                    }
                }
                await MainActor.run {
                    iboxAccounts = accountStore.load()
                    iboxAccountMsg = "验活中 \(i + 1)/\(list.count)…"
                }
                if i < list.count - 1 {
                    try? await Task.sleep(nanoseconds: 500_000_000)
                }
            }
            await MainActor.run {
                iboxAccounts = accountStore.load()
                iboxAccountsBusy = false
                iboxAccountMsg = "验活完成 · 有效 \(live) / \(list.count)"
            }
        }
    }

    func saveNbToken() {
        let t = nbTokenInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard t.count >= 8 else { nbError = "请粘贴有效 NewBee Token"; return }
        nbToken = t
        nbTokenInput = ""
        nbLoggedIn = true
        nbError = ""
        prefs.set(t, forKey: kNb)
        appendLog("NewBee Token 已保存", mode: .nb_presale)
        Task { await refreshNbPresaleList(silent: true) }
    }

    func clearNb() {
        nbLoggedIn = false
        nbToken = ""
        nbPresaleSelected = nil
        nbPresaleItems = []
        nbSynthSelected = nil
        nbSynthItems = []
        nbSynthMaterials = []
        nbSnipePid = 0
        prefs.removeObject(forKey: kNb)
    }

    func nbOcrLogin() async {
        guard let pt = siteUser?.token else { nbError = "请先登录网站"; return }
        let mobile = nbMobile.trimmingCharacters(in: .whitespacesAndNewlines)
        if mobile.range(of: #"^1\d{10}$"#, options: .regularExpression) == nil {
            nbError = "请输入11位手机号"; return
        }
        if nbPassword.count < 4 { nbError = "密码至少4位"; return }
        do {
            let r = try await api.newbeeLogin(platformToken: pt, mobile: nbMobile, password: nbPassword)
            nbToken = r.token
            nbLoggedIn = true
            prefs.set(r.token, forKey: kNb)
            nbError = ""
            appendLog("NB登录成功 \(r.nickname)", type: "buy")
            await refreshNbPresaleList(silent: true)
        } catch {
            nbError = error.localizedDescription
        }
    }

    func saveTsToken() {
        let t = tsTokenInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard t.count >= 8 else { tsError = "请粘贴有效矩星 Token"; return }
        tsToken = t
        tsTokenInput = ""
        tsLoggedIn = true
        tsError = ""
        prefs.set(t, forKey: kTs)
        appendLog("矩星 Token 已保存", mode: .ts_market)
    }

    func clearTs() {
        tsLoggedIn = false
        tsToken = ""
        tsNickname = ""
        tsSnipeGid = 0
        tsSnipeName = ""
        tsMarketHits = []
        tsSnipeHits = []
        prefs.removeObject(forKey: kTs)
    }

    func ensureIbDeviceId() -> String {
        if !ibDeviceId.isEmpty { return ibDeviceId }
        let id = IbproClient.stableDeviceId(seed: ibToken.isEmpty ? "ibpro-ios" : ibToken)
        ibDeviceId = id
        prefs.set(id, forKey: kIbDevice)
        return id
    }

    func saveIbToken() {
        let t = ibTokenInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard t.count >= 8 else { ibError = "请粘贴有效 ibPro Token"; return }
        ibToken = t
        ibTokenInput = ""
        ibLoggedIn = true
        ibError = ""
        prefs.set(t, forKey: kIb)
        _ = ensureIbDeviceId()
        appendLog("ibPro Token 已保存", mode: .ib_presale)
        Task { await refreshIbPresaleList(silent: true) }
    }

    func clearIb() {
        ibLoggedIn = false
        ibToken = ""
        ibNickname = ""
        ibPresaleSelected = nil
        ibPresaleItems = []
        ibSnipeGid = 0
        ibSnipeName = ""
        ibSnipeHits = []
        prefs.removeObject(forKey: kIb)
    }

    func ibPasswordLogin() {
        let account = ibAccount.trimmingCharacters(in: .whitespacesAndNewlines)
        if account.isEmpty { ibError = "请输入账号/手机号"; return }
        if ibPassword.count < 4 { ibError = "密码至少4位"; return }
        ibLoginLoading = true
        ibError = ""
        let deviceId = ensureIbDeviceId()
        Task {
            let r = await IbproClient(token: "", deviceId: deviceId).loginAccount(account: account, password: ibPassword)
            let token = IbproClient.extractTokenFromLogin(r)
            if token.isEmpty {
                ibError = r.msg.isEmpty ? "登录失败 code=\(r.code)" : r.msg
                ibLoginLoading = false
                return
            }
            let info = (r.data["userinfo"] as? [String: Any]) ?? r.data
            ibToken = token
            ibNickname = JSONX.stringVal(info["nickname"]).isEmpty
                ? JSONX.stringVal(info["username"])
                : JSONX.stringVal(info["nickname"])
            if ibNickname.isEmpty { ibNickname = account }
            ibLoggedIn = true
            ibLoginLoading = false
            ibPassword = ""
            prefs.set(token, forKey: kIb)
            prefs.set(deviceId, forKey: kIbDevice)
            appendLog("ibPro 登录成功 \(ibNickname)", type: "buy", mode: .ib_presale)
            await refreshIbPresaleList(silent: true)
        }
    }

    func setIbRoute(_ route: String) {
        ibRoute = route == "proxy" ? "proxy" : "direct"
        prefs.set(ibRoute, forKey: kIbRoute)
    }

    func refreshIbPresaleList(silent: Bool = false) async {
        guard ibLoggedIn, !ibToken.isEmpty else {
            if !silent { appendLog("请先登录 ibPro", type: "error", mode: .ib_presale) }
            return
        }
        do {
            let list = try await IbproClient(token: ibToken, deviceId: ensureIbDeviceId()).saleList()
            ibPresaleItems = list
            if !silent { appendLog("发售列表 \(list.count) 条", mode: .ib_presale) }
        } catch {
            if !silent { appendLog("发售列表失败: \(error.localizedDescription)", type: "error", mode: .ib_presale) }
        }
    }

    func selectIbPresale(_ item: IbSaleItem) {
        ibPresaleSelected = item
        if let (h, m, s) = parseStartToHms(item.startTime) {
            fireH = h; fireM = m; fireS = s
            appendLog(String(format: "已自动填入开火时间 %02d:%02d:%02d", h, m, s), mode: .ib_presale)
        }
    }

    func clearIbPresaleSelection() {
        guard !runner.isRunning(.ibPresale), activePrep != "ib_presale" else { return }
        ibPresaleSelected = nil
    }

    func searchIbSnipe(_ qRaw: String) {
        ibSnipeSearch = qRaw
        guard ibLoggedIn, !ibToken.isEmpty else { return }
        let q = qRaw.trimmingCharacters(in: .whitespacesAndNewlines)
        ibSnipeSearchTask?.cancel()
        if q.isEmpty { ibSnipeHits = []; return }
        if let gid = Int64(q), gid > 0 {
            ibSnipeHits = [IbMarketItem(id: gid, name: "ID \(gid)")]
            return
        }
        ibSnipeSearchTask = Task {
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled, ibSnipeSearch.trimmingCharacters(in: .whitespacesAndNewlines) == q else { return }
            do {
                let client = IbproClient(token: ibToken, deviceId: ensureIbDeviceId())
                let hot = try await client.marketList(tab: "hot", page: 1, listRows: 40)
                let latest = try await client.marketList(tab: "latest", page: 1, listRows: 40)
                var seen = Set<Int64>()
                let hits = (hot + latest).filter {
                    guard seen.insert($0.id).inserted else { return false }
                    return $0.name.localizedCaseInsensitiveContains(q) || "\($0.id)".contains(q)
                }
                ibSnipeHits = Array(hits.prefix(40))
                if hits.isEmpty { appendLog("未找到「\(q)」", mode: .ib_snipe) }
            } catch {
                appendLog("搜藏品失败: \(error.localizedDescription)", type: "error", mode: .ib_snipe)
                ibSnipeHits = []
            }
        }
    }

    func pickIbSnipe(_ hit: IbMarketItem) {
        ibSnipeGid = hit.id
        ibSnipeName = hit.name
        ibSnipeGoodsType = hit.goodsType
        ibSnipeHits = []
        ibSnipeSearch = ""
        let floorDigits = hit.floor.filter { $0.isNumber || $0 == "." }
        if !floorDigits.isEmpty { ibSnipePrice = floorDigits }
    }

    func clearIbSnipeSelection() {
        guard !runner.isRunning(.ibSnipe) else { return }
        ibSnipeGid = 0
        ibSnipeName = ""
        ibSnipeHits = []
    }

    func tsPasswordLogin() {
        let account = tsAccount.trimmingCharacters(in: .whitespacesAndNewlines)
        if account.isEmpty { tsError = "请输入账号/手机号"; return }
        if tsPassword.count < 4 { tsError = "密码至少4位"; return }
        tsLoginLoading = true
        tsError = ""
        Task {
            do {
                let r = try await TopstarClient.login(account: account, password: tsPassword)
                tsToken = r.token
                tsNickname = r.nickname
                tsLoggedIn = true
                tsLoginLoading = false
                prefs.set(r.token, forKey: kTs)
                prefs.set(account, forKey: kTsAccount)
                appendLog("矩星登录成功 \(r.nickname.isEmpty ? r.mobile : r.nickname)", type: "buy", mode: .ts_market)
            } catch {
                tsError = error.localizedDescription
                tsLoginLoading = false
            }
        }
    }

    func requireVip() -> Bool {
        if isVip { return true }
        appendLog("该功能需要网站 VIP，请先开通", type: "error")
        return false
    }

    func requireAnnounceVip() -> Bool {
        if canAnnounce { return true }
        appendLog("公告锁定仅月卡/年卡可用", type: "error")
        return false
    }

    func ensureFastIndex(force: Bool = false) {
        if !force, fastIndexReady, !fastIndex.isEmpty { return }
        Task {
            do {
                let list = try await api.fetchFastIndex()
                await MainActor.run {
                    fastIndex = list
                    fastIndexReady = !list.isEmpty
                }
            } catch {}
        }
    }

    private func localFilterByName(_ q: String, limit: Int = 30) -> [CollHit] {
        let needle = q.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !needle.isEmpty else { return [] }
        let lower = needle.lowercased()
        var prefix: [CollHit] = []
        var mid: [CollHit] = []
        for it in fastIndex {
            let nm = it.name
            if nm.hasPrefix(needle) || nm.lowercased().hasPrefix(lower) { prefix.append(it) }
            else if nm.contains(needle) || nm.lowercased().contains(lower) { mid.append(it) }
        }
        let rank: (CollHit, CollHit) -> Bool = { a, b in
            if a.consignmentStatus != b.consignmentStatus { return a.consignmentStatus > b.consignmentStatus }
            return a.id > b.id
        }
        return Array((prefix.sorted(by: rank) + mid.sorted(by: rank)).prefix(limit))
    }

    func searchColl(_ q: String) {
        collSearch = q
        collSearchMode = "query"
        collRecentHasMore = false
        let qq = q.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !qq.isEmpty else { collHits = []; return }
        if fastIndexReady, !fastIndex.isEmpty {
            collHits = localFilterByName(qq)
            if collHits.count < 3 {
                Task {
                    do {
                        let list = try await api.searchCollections(qq, live: true)
                        await MainActor.run {
                            guard collSearch.trimmingCharacters(in: .whitespacesAndNewlines) == qq else { return }
                            collHits = Array(list.prefix(30))
                        }
                    } catch {}
                }
            }
            return
        }
        ensureFastIndex()
        Task {
            do {
                collHits = Array((try await api.searchCollections(qq, live: false)).prefix(20))
                if collHits.isEmpty { appendLog("搜索无结果: \(qq)") }
            } catch {
                collHits = []
                appendLog("搜索失败 \(error.localizedDescription)", type: "error")
            }
        }
    }

    func fetchRecentCollections(reset: Bool = true) {
        if reset {
            collRecentLoading = true
            collSearchMode = "recent"
            collSearch = ""
            collHits = []
            recentOffset = 0
        } else {
            guard collRecentHasMore, !collRecentLoading else { return }
            collRecentLoading = true
        }
        Task {
            if !fastIndexReady || fastIndex.isEmpty {
                if let list = try? await api.fetchFastIndex() {
                    await MainActor.run {
                        fastIndex = list
                        fastIndexReady = !list.isEmpty
                    }
                }
            }
            var rows: [CollHit] = []
            if fastIndexReady {
                let listed = fastIndex.filter { $0.consignmentStatus == 1 }
                let off = reset ? 0 : recentOffset
                rows = Array(listed.dropFirst(off).prefix(recentPage))
            }
            if rows.isEmpty, reset {
                rows = (try? await api.recentCollections(offset: 0, limit: recentPage, refresh: false)) ?? []
            }
            await MainActor.run {
                if reset { collHits = rows } else { collHits.append(contentsOf: rows) }
                recentOffset = (reset ? 0 : recentOffset) + rows.count
                collRecentHasMore = rows.count >= recentPage
                collRecentLoading = false
                collSearchMode = "recent"
            }
            if reset { ensureFastIndex() }
        }
    }

    func pickColl(_ hit: CollHit, target: String) {
        collHits = []
        collSearch = hit.name
        switch target {
        case "buy": buyGid = hit.id; buyCname = hit.name
        case "sell": sellGid = hit.id; sellCname = hit.name
        case "place": placeGid = hit.id; placeCname = hit.name
        case "ring":
            ringGid = hit.id
            ringCname = hit.name
            ringHoldCounts = [:]
            ringBuyCounts = [:]
        case "precision":
            precisionGid = hit.id
            precisionCname = hit.name
            precisionSelectedOrder = nil
            precisionHoldings = []
            precisionSelectedHoldingId = 0
            precisionResult = ""
            precisionOrders = []
            precisionOrdersTotal = 0
            precisionOrdersPage = 1
            loadPrecisionOrders(page: 1)
        case "batch": batchGid = hit.id; batchCname = hit.name
        case "query":
            queryGid = hit.id; queryCname = hit.name
            queryTiers = []; queryScanned = 0; queryApiTotal = 0; queryPages = 0
            queryActive = 0; queryLocked = 0; queryProgressMsg = ""
        case "sweepMarker":
            sweepMarkerGid = hit.id
            sweepMarkerCname = hit.name
            sweepMarkerHits = []
            sweepMarkerSearch = hit.name
            clearSweepSeller()
            loadMarkerOrders(reset: true)
        default: buyGid = hit.id; buyCname = hit.name
        }
    }

    func clearPrecision() {
        precisionGid = 0
        precisionCname = ""
        precisionOrders = []
        precisionOrdersTotal = 0
        precisionOrdersPage = 1
        precisionSelectedOrder = nil
        precisionHoldings = []
        precisionSelectedHoldingId = 0
        precisionUuid = ""
        precisionResult = ""
        collSearch = ""
        collHits = []
    }

    func loadPrecisionOrders(page: Int = 1) {
        guard iboxLoggedIn, precisionGid > 0 else { return }
        precisionOrdersLoading = true
        let token = iboxToken
        let gid = precisionGid
        Task {
            do {
                let r = try await PrecisionBrowse.purchaseOrders(token: token, groupId: gid, page: page)
                await MainActor.run {
                    self.precisionOrders = r.orders
                    self.precisionOrdersTotal = r.total
                    self.precisionOrdersPage = r.page
                    self.precisionOrdersLoading = false
                }
            } catch {
                await MainActor.run {
                    self.precisionOrdersLoading = false
                    self.precisionResult = error.localizedDescription
                    self.appendLog(error.localizedDescription, type: "error", mode: .precision)
                }
            }
        }
    }

    func selectPrecisionOrder(_ order: PrecisionOrder) {
        precisionSelectedOrder = order
        precisionSelectedHoldingId = 0
        precisionResult = ""
    }

    func loadPrecisionHoldings() {
        guard iboxLoggedIn, precisionGid > 0 else { return }
        precisionHoldingsLoading = true
        precisionResult = ""
        let token = iboxToken
        let gid = precisionGid
        Task {
            do {
                let items = try await PrecisionBrowse.holdings(token: token, groupId: gid)
                await MainActor.run {
                    self.precisionHoldings = items
                    self.precisionHoldingsLoading = false
                    self.precisionSelectedHoldingId = items.first?.id ?? 0
                    self.precisionResult = items.isEmpty ? "无持仓" : ""
                }
            } catch {
                await MainActor.run {
                    self.precisionHoldingsLoading = false
                    self.precisionResult = error.localizedDescription
                }
            }
        }
    }

    func searchPrecisionUuid() {
        let uuid = precisionUuid.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !uuid.isEmpty, iboxLoggedIn, precisionGid > 0 else { return }
        precisionUuidLoading = true
        precisionResult = "搜索中..."
        let token = iboxToken
        let gid = precisionGid
        let cache = precisionOrders
        let curPage = precisionOrdersPage
        Task {
            do {
                let (found, page) = try await PrecisionBrowse.findByUuid(token: token, groupId: gid, uuid: uuid, page1Cache: cache)
                await MainActor.run {
                    self.precisionUuidLoading = false
                    if let found {
                        self.precisionSelectedOrder = found
                        self.precisionSelectedHoldingId = 0
                        self.precisionResult = "已匹配: ¥\(found.price)"
                        self.precisionOrdersPage = page
                        if page != curPage || !self.precisionOrders.contains(where: { $0.id == found.id }) {
                            self.loadPrecisionOrders(page: page)
                        }
                    } else {
                        self.precisionResult = "未找到"
                    }
                }
            } catch {
                await MainActor.run {
                    self.precisionUuidLoading = false
                    self.precisionResult = error.localizedDescription
                }
            }
        }
    }

    func doPrecisionSell() {
        guard requireVip(), iboxLoggedIn else {
            precisionResult = "请先登录"; return
        }
        guard let order = precisionSelectedOrder else {
            precisionResult = "请选求购单"; return
        }
        guard order.orderRelationId > 0 else {
            precisionResult = "求购单缺 relationId"; return
        }
        let holdId = precisionSelectedHoldingId
        guard holdId > 0 else {
            precisionResult = "请选藏品"; return
        }
        guard !consignPwd.trimmingCharacters(in: .whitespaces).isEmpty else {
            precisionResult = "请输入寄售密码"; return
        }
        guard !precisionRunning else { return }
        precisionRunning = true
        precisionResult = "执行中..."
        let token = iboxToken
        let pwd = consignPwd
        let price = order.price
        Task {
            let r = await PrecisionBrowse.sell(
                token: token,
                orderId: order.id,
                orderRelationId: order.orderRelationId,
                digitalCollectionId: holdId,
                consignPassword: pwd
            )
            await MainActor.run {
                self.precisionRunning = false
                if r.ok {
                    self.precisionResult = "成功!"
                    self.precisionHoldings = self.precisionHoldings.filter { $0.id != holdId }
                    self.precisionSelectedHoldingId = self.precisionHoldings.first?.id ?? 0
                    self.appendLog("精准卖出成功 ¥\(price)", type: "buy", mode: .precision)
                } else {
                    self.precisionResult = r.message
                    self.appendLog(r.message, type: "error", mode: .precision)
                }
            }
        }
    }

    func refreshActivities(_ q: String) async {
        guard iboxLoggedIn else { return }
        activitySearch = q
        do {
            activities = try await api.fetchActivities(q: q, token: iboxToken)
            appendLog("活动列表 \(activities.count) 条", mode: .synth)
        } catch {
            appendLog("活动列表失败: \(error.localizedDescription)", type: "error", mode: .synth)
        }
    }

    func selectActivity(_ a: SynthActivity) {
        selectedActivity = a
        if let (h, m, s) = parseStartToHms(a.startTime) {
            fireH = h; fireM = m; fireS = s
            appendLog(String(format: "已自动填入开火时间 %02d:%02d:%02d", h, m, s), mode: .synth)
        }
        busyMsg = "加载详情…"
        Task {
            do {
                let d = try await api.fetchActivityDetail(id: a.id, token: iboxToken)
                channels = d.channels
                channelId = d.channels.first?.id ?? 0
                materials = d.materials
                checkedAlbums = Set(d.materials.map(\.albumId).filter { $0 > 0 })
                appendLog("活动详情已加载", mode: .synth)
            } catch {
                appendLog("详情失败: \(error.localizedDescription)", type: "error", mode: .synth)
            }
            busyMsg = ""
        }
    }

    func selectChannel(_ cid: Int64) {
        channelId = cid
        Task {
            do {
                materials = try await api.fetchChannelMaterials(centerId: cid, token: iboxToken)
                checkedAlbums = Set(materials.map(\.albumId).filter { $0 > 0 })
                appendLog("通道材料已刷新", mode: .synth)
            } catch {
                appendLog("材料失败: \(error.localizedDescription)", type: "error", mode: .synth)
            }
        }
    }

    func clearSynthSelection() {
        guard !runner.isRunning(.synth), activePrep != "synth" else { return }
        selectedActivity = nil
        channels = []
        materials = []
        checkedAlbums = []
        channelId = 0
    }

    func refreshPresaleList(silent: Bool = false) async {
        guard iboxLoggedIn else {
            if !silent { appendLog("抢购需先登录 iBox", type: "error", mode: .presale) }
            return
        }
        do {
            presaleItems = try await api.fetchPresaleList(iboxToken: iboxToken)
            if !silent { appendLog("发售列表 \(presaleItems.count) 条", mode: .presale) }
        } catch {
            if !silent { appendLog("发售列表失败: \(error.localizedDescription)", type: "error", mode: .presale) }
        }
    }

    func selectPresale(_ item: PresaleItem) {
        presaleSelected = item
        if let (h, m, s) = parseStartToHms(item.startTime) {
            fireH = h; fireM = m; fireS = s
            appendLog(String(format: "已自动填入开火时间 %02d:%02d:%02d", h, m, s), mode: .presale)
        }
    }

    func clearPresaleSelection() {
        guard !runner.isRunning(.presale), activePrep != "presale" else { return }
        presaleSelected = nil
    }

    func refreshNbPresaleList(silent: Bool = false) async {
        guard nbLoggedIn, !nbToken.isEmpty else { return }
        do {
            nbPresaleItems = try await api.fetchNbPresaleList(nbToken: nbToken)
            if !silent { appendLog("NB发售 \(nbPresaleItems.count) 条", mode: .nb_presale) }
        } catch {
            if !silent { appendLog("NB发售列表失败: \(error.localizedDescription)", type: "error", mode: .nb_presale) }
        }
    }

    func selectNbPresale(_ item: NbPresaleItem) {
        nbPresaleSelected = item
        if let (h, m, s) = parseStartToHms(item.startTime) {
            fireH = h; fireM = m; fireS = s
            appendLog(String(format: "已自动填入开火时间 %02d:%02d:%02d", h, m, s), mode: .nb_presale)
        }
        Task {
            guard !nbToken.isEmpty else { return }
            guard let detail = try? await api.fetchNbPresaleDetail(nbToken: nbToken, pid: item.pid) else { return }
            guard nbPresaleSelected?.pid == item.pid else { return }
            nbPresaleSelected = detail
            if let lim = detail.limit, lim > 0 { nbPresaleQty = "\(lim)" }
            if let (h, m, s) = parseStartToHms(detail.startTime) {
                fireH = h; fireM = m; fireS = s
            }
        }
    }

    func clearNbPresaleSelection() {
        guard !runner.isRunning(.nbPresale), activePrep != "nb_presale" else { return }
        nbPresaleSelected = nil
    }

    func searchNbSnipe(_ q: String) {
        nbSnipeSearch = q
        guard nbLoggedIn, !nbToken.isEmpty else { nbSnipeHits = []; return }
        let qq = q.trimmingCharacters(in: .whitespacesAndNewlines)
        if qq.isEmpty { nbSnipeHits = []; nbSnipeSearchTask?.cancel(); return }
        if let pid = Int64(qq), pid > 0, qq.allSatisfy(\.isNumber) {
            nbSnipeSearchTask?.cancel()
            nbSnipeHits = [NbMarketHit(id: pid, name: "PID \(pid)")]
            return
        }
        nbSnipeSearchTask?.cancel()
        nbSnipeSearchTask = Task {
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled else { return }
            guard nbSnipeSearch.trimmingCharacters(in: .whitespacesAndNewlines) == qq else { return }
            let pt = siteUser?.token ?? ""
            do {
                let hits = try await api.searchNbMarket(nbToken: nbToken, keywords: qq, platformToken: pt)
                guard !Task.isCancelled, nbSnipeSearch.trimmingCharacters(in: .whitespacesAndNewlines) == qq else { return }
                nbSnipeHits = Array(hits.prefix(20))
                if hits.isEmpty { appendLog("未找到「\(qq)」", mode: .nb_snipe) }
            } catch {
                guard !Task.isCancelled else { return }
                appendLog("搜藏品失败: \(error.localizedDescription)", mode: .nb_snipe)
                nbSnipeHits = []
            }
        }
    }

    func pickNbSnipe(_ hit: NbMarketHit) {
        nbSnipePid = hit.id
        nbSnipeName = hit.name
        nbSnipeHits = []
        nbSnipeSearch = ""
        let floorDigits = hit.floor.filter { $0.isNumber || $0 == "." }
        if !floorDigits.isEmpty { nbSnipePrice = floorDigits }
    }

    func clearNbSnipeSelection() {
        nbSnipePid = 0
        nbSnipeName = ""
    }

    func searchTsMarket(_ q: String, forSnipe: Bool = false) {
        if forSnipe { tsSnipeSearch = q } else { tsMarketSearch = q }
        guard tsLoggedIn, !tsToken.isEmpty else {
            if forSnipe { tsSnipeHits = [] } else { tsMarketHits = [] }
            return
        }
        let qq = q.trimmingCharacters(in: .whitespacesAndNewlines)
        if qq.isEmpty {
            if forSnipe { tsSnipeHits = [] } else { tsMarketHits = [] }
            tsSearchTask?.cancel()
            return
        }
        if let gid = Int64(qq), gid > 0, qq.allSatisfy(\.isNumber) {
            tsSearchTask?.cancel()
            let hit = TsMarketHit(id: gid, name: "GID \(gid)")
            if forSnipe { tsSnipeHits = [hit] } else { tsMarketHits = [hit] }
            return
        }
        tsSearchTask?.cancel()
        tsSearchTask = Task {
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled else { return }
            let cur = forSnipe ? tsSnipeSearch : tsMarketSearch
            guard cur.trimmingCharacters(in: .whitespacesAndNewlines) == qq else { return }
            let client = TopstarClient(token: tsToken)
            let hits = await client.marketSearch(keyword: qq)
            guard !Task.isCancelled else { return }
            let cur2 = forSnipe ? tsSnipeSearch : tsMarketSearch
            guard cur2.trimmingCharacters(in: .whitespacesAndNewlines) == qq else { return }
            if forSnipe {
                tsSnipeHits = Array(hits.prefix(20))
                if hits.isEmpty { appendLog("未找到「\(qq)」", mode: .ts_snipe) }
            } else {
                tsMarketHits = Array(hits.prefix(30))
                if hits.isEmpty { appendLog("未找到「\(qq)」", mode: .ts_market) }
            }
        }
    }

    func pickTsSnipe(_ hit: TsMarketHit) {
        tsSnipeGid = hit.id
        tsSnipeName = hit.name
        tsSnipeGoodsType = hit.goodsType
        tsSnipeBatchPay = hit.batchPay
        tsSnipeBatchNum = max(1, hit.batchPayNum)
        tsSnipeHits = []
        tsSnipeSearch = ""
        let floorDigits = hit.floor.filter { $0.isNumber || $0 == "." }
        if !floorDigits.isEmpty { tsSnipePrice = floorDigits }
        Task { await enrichTsSnipeDetail(gid: hit.id) }
    }

    func clearTsSnipeSelection() {
        guard !runner.isRunning(.tsSnipe) else { return }
        tsSnipeGid = 0
        tsSnipeName = ""
        tsSnipeBatchPay = false
    }

    private func enrichTsSnipeDetail(gid: Int64) async {
        guard tsLoggedIn, !tsToken.isEmpty, gid > 0 else { return }
        let client = TopstarClient(token: tsToken)
        if let det = try? await client.productDetail(id: gid) {
            guard tsSnipeGid == gid else { return }
            if let bp = det["batch_pay"] as? Bool { tsSnipeBatchPay = bp }
            else if let n = JSONX.int64Val(det["batch_pay"]) { tsSnipeBatchPay = n == 1 }
            if let n = JSONX.int64Val(det["batch_pay_num"]), n > 0 { tsSnipeBatchNum = Int(n) }
            if let gt = JSONX.int64Val(det["goods_type"]) { tsSnipeGoodsType = Int(gt) }
            let name = JSONX.stringVal(det["name"])
            if !name.isEmpty { tsSnipeName = name }
            if let f = JSONX.doubleVal(det["min_price"]), f > 0, tsSnipePrice.isEmpty {
                tsSnipePrice = String(format: "%.2f", f)
            }
            appendLog(
                "已选 \(tsSnipeName) · batch=\(tsSnipeBatchPay ? "开x\(tsSnipeBatchNum)" : "关")",
                mode: .ts_snipe
            )
        }
        let floor = await client.queryFloor(goodsId: gid, goodsType: tsSnipeGoodsType)
        if let f = floor.floor, tsSnipeGid == gid {
            if tsSnipePrice.isEmpty { tsSnipePrice = String(format: "%.2f", f) }
            appendLog("当前地板 ¥\(String(format: "%.2f", f))", mode: techMode == .ts_market ? .ts_market : .ts_snipe)
        }
    }

    func refreshTsMarketFloor(_ hit: TsMarketHit) {
        guard tsLoggedIn, !tsToken.isEmpty else { return }
        Task {
            let client = TopstarClient(token: tsToken)
            let floor = await client.queryFloor(goodsId: hit.id, goodsType: hit.goodsType)
            if let f = floor.floor {
                appendLog("\(hit.name) 地板 ¥\(String(format: "%.2f", f))", mode: .ts_market)
            } else {
                appendLog("\(hit.name) \(floor.message)", mode: .ts_market)
            }
        }
    }

    private func parseStartToHms(_ raw: String) -> (Int, Int, Int)? {
        let s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty || s == "null" || s == "0" { return nil }
        if s.contains(":") {
            guard let re = try? NSRegularExpression(pattern: #"(\d{1,2}):(\d{2}):(\d{2})"#),
                  let m = re.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)),
                  m.numberOfRanges >= 4,
                  let hR = Range(m.range(at: 1), in: s),
                  let mR = Range(m.range(at: 2), in: s),
                  let sR = Range(m.range(at: 3), in: s) else { return nil }
            return (Int(s[hR]) ?? 0, Int(s[mR]) ?? 0, Int(s[sR]) ?? 0)
        }
        let digits = s.filter(\.isNumber)
        guard let n = Int64(digits), n > 0 else { return nil }
        let ms = n > 10_000_000_000 ? n : n * 1000
        var cal = Calendar.current
        cal.timeZone = TimeZone(identifier: "Asia/Shanghai") ?? .current
        let d = Date(timeIntervalSince1970: Double(ms) / 1000)
        return (cal.component(.hour, from: d), cal.component(.minute, from: d), cal.component(.second, from: d))
    }

    private func resolveProxyUrl() -> String { ProxyPool.effectiveExtractUrl(proxyExtractUrl) }

    private func fireTimeNotTooLate() -> Bool {
        let fireAt = todayFireAtEpochSec(h: fireH, m: fireM, s: fireS)
        let late = Int64(Date().timeIntervalSince1970) - fireAt
        // 仅极晚（>1h）才拒；抽代理拖过开火点由引擎立即开火
        if late > 3600 {
            appendLog("开火时间已过 \(late)s（>1小时），请改时间后再启动", type: "error")
            return false
        }
        if late > 1 {
            appendLog("已过开火点 \(late)s · 将立即连打（北京时间）", type: "info")
        }
        return true
    }

    private func quotaOk(_ q: QuotaInfo, label: String) -> Bool {
        if q.unlimited || q.remaining > 0 { return true }
        appendLog("今日\(label)次数已用完（每天限\(q.limit)次）", type: "error")
        return false
    }

    // MARK: - Starts

    @Published var queryTiers: [QueryTier] = []

    func startQuery() {
        guard requireVip(), iboxLoggedIn, queryGid > 0 else {
            appendLog("请搜索并选择藏品", type: "error", mode: .query); return
        }
        guard guardNotRunning(.query, prepKey: "query") else { return }
        queryTiers = []
        queryScanned = 0
        queryApiTotal = 0
        queryPages = 0
        queryActive = 0
        queryLocked = 0
        queryProgressMsg = "查询中…"
        let depth = queryDepth
        let engine = QueryEngine(cfg: QueryConfig(token: iboxToken, groupId: queryGid, collectionName: queryCname, kind: queryKind, depth: depth), onLog: { [weak self] m in
            Task { @MainActor in self?.appendLog(m, mode: .query) }
        })
        // 节流：价位表全量刷新太频会卡死 UI；进度数字可更勤
        actor TierUIThrottle {
            var lastTiersAt: ContinuousClock.Instant = .now.advanced(by: .seconds(-1))
            func shouldPushTiers(force: Bool) -> Bool {
                if force { lastTiersAt = .now; return true }
                let now = ContinuousClock.now
                if now - lastTiersAt >= .milliseconds(450) {
                    lastTiersAt = now
                    return true
                }
                return false
            }
        }
        let throttle = TierUIThrottle()
        runner.start(kind: .query, stop: { engine.requestStop() }) { [weak self] in
            do {
                let r = try await engine.run(onProgress: { partial in
                    Task { @MainActor in
                        guard let self else { return }
                        self.queryScanned = partial.scanned
                        self.queryApiTotal = partial.apiTotal
                        self.queryPages = partial.pages
                        self.queryActive = partial.active
                        self.queryLocked = partial.locked
                        let denom = partial.apiTotal > 0 ? partial.apiTotal : depth
                        self.queryProgressMsg = "已拉取 \(partial.scanned)/\(denom) 单 · 第 \(max(partial.pages, 1)) 页"
                        let push = await throttle.shouldPushTiers(force: false)
                        if push { self.queryTiers = partial.tiers }
                    }
                })
                await MainActor.run {
                    guard let self else { return }
                    self.queryTiers = r.tiers
                    self.queryScanned = r.scanned
                    self.queryApiTotal = r.apiTotal
                    self.queryPages = r.pages
                    self.queryActive = r.active
                    self.queryLocked = r.locked
                    self.queryProgressMsg = "完成 \(r.scanned) 单 · \(r.tiers.count) 价位"
                    self.appendLog("查询完成 扫描\(r.scanned) 档位\(r.tiers.count)", type: "buy", mode: .query)
                }
            } catch is CancellationError {
                await MainActor.run {
                    self?.queryProgressMsg = "已停止"
                }
            } catch {
                await MainActor.run {
                    self?.queryProgressMsg = error.localizedDescription
                    self?.appendLog(error.localizedDescription, type: "error", mode: .query)
                }
            }
        }
    }

    /// 爬仓详情内嵌查挂单/查求购：不切科技页。
    func startQueryInPlace(kind: String, groupId: Int64, groupName: String, depth: Int = 500) {
        guard requireVip() else { return }
        guard iboxLoggedIn else {
            appendLog("请先登录 iBox", type: "error", mode: .query); return
        }
        guard groupId > 0 else {
            appendLog("无效藏品", type: "error", mode: .query); return
        }
        queryGid = groupId
        queryCname = groupName
        queryKind = kind == "purchase" ? "purchase" : "consignment"
        queryDepth = Self.queryDepths.contains(depth) ? depth : 500
        startQuery()
    }

    func prepareTradeRecords(groupId: Int64, groupName: String) {
        // 同 GID 已在加载/已有数据时不重复拉，避免 cancel→「已取消」闪错
        if tradeGid == groupId, (tradeLoading || !tradeRecords.isEmpty) {
            if !groupName.isEmpty { tradeCname = groupName }
            return
        }
        tradeGid = groupId
        tradeCname = groupName
        loadTradeRecords(reset: true)
    }

    func loadTradeRecords(reset: Bool = false) {
        if tradeGid <= 0 {
            tradeErr = "请先打开某个藏品"
            return
        }
        tradeLoadTask?.cancel()
        if reset {
            tradePage = 1
            tradeRecords = []
            tradeHasMore = false
            tradeErr = ""
            tradeLoading = true
            tradeLoadingMore = false
        } else {
            guard tradeHasMore, !tradeLoadingMore, !tradeLoading else { return }
            tradeLoadingMore = true
        }
        let gid = tradeGid
        let name = tradeCname
        let page = tradePage
        let token = siteUser?.token ?? ""
        tradeLoadTask = Task { [weak self] in
            do {
                let pageData = try await self?.api.fetchTradeRecords(
                    gid: gid,
                    name: name,
                    page: page,
                    limit: 20,
                    platformToken: token
                )
                try Task.checkCancellation()
                await MainActor.run {
                    guard let self, let pageData else { return }
                    if reset {
                        self.tradeRecords = pageData.records
                    } else {
                        self.tradeRecords.append(contentsOf: pageData.records)
                    }
                    self.tradeQty24h = pageData.qty24h
                    self.tradeAmount24h = pageData.amount24h
                    self.tradeLastPrice = pageData.lastPrice
                    self.tradeUpdatedAt = pageData.updatedAt
                    self.tradeHasMore = pageData.hasMore
                    if pageData.hasMore { self.tradePage = page + 1 }
                    self.tradeLoading = false
                    self.tradeLoadingMore = false
                    self.tradeErr = ""
                }
            } catch is CancellationError {
                // 被新的一次加载顶替：不写错误文案
            } catch {
                if Task.isCancelled { return }
                let ns = error as NSError
                if ns.domain == NSURLErrorDomain && ns.code == NSURLErrorCancelled { return }
                let msg = error.localizedDescription
                if msg.contains("已取消") || msg.lowercased().contains("cancel") { return }
                await MainActor.run {
                    guard let self else { return }
                    self.tradeLoading = false
                    self.tradeLoadingMore = false
                    if self.tradeRecords.isEmpty {
                        self.tradeErr = msg
                    }
                }
            }
        }
    }

    func startBuy() {
        guard requireVip(), iboxLoggedIn, buyGid > 0 else { appendLog("请搜索并选择藏品", type: "error", mode: .buy); return }
        guard guardNotRunning(.buy, prepKey: "buy") else { return }
        let price = Double(buyPrice) ?? 0
        let qty = Int(buyQty) ?? 0
        guard price > 0 else { appendLog("请填写目标价", type: "error", mode: .buy); return }
        guard qty >= 1 else { appendLog("请填写数量", type: "error", mode: .buy); return }
        if buyAutoPay && buyPayPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("开启自动支付需填写支付密码", type: "error", mode: .buy); return
        }
        appendLog("⚡本地模式 · 音频保活（可锁屏/切后台）", mode: .buy)
        let interval = (Double(buyBatchInterval) ?? 6).clamped(to: 1...60)
        let engine = BuyEngine(cfg: BuyConfig(token: iboxToken, groupId: buyGid, collectionName: buyCname, targetPrice: price, quantity: qty, buyMode: buyMode, batchIntervalS: interval, autoPay: buyAutoPay, payPassword: buyPayPwd), onLog: { [weak self] m in
            Task { @MainActor in self?.appendLog(m, type: m.contains("成功") ? "buy" : "info", mode: .buy) }
        })
        runner.start(kind: .buy, stop: { engine.requestStop() }, keepAlive: true) { _ = await engine.run() }
    }

    func clearRingSelection() {
        ringGid = 0
        ringCname = ""
        ringHoldCounts = [:]
        ringBuyCounts = [:]
    }

    func probeRingHoldings() {
        let accounts = accountStore.load().filter { !$0.token.isEmpty }
        if let e = PurchaseRingSelect.validateAccountCount(accounts.count) {
            appendLog("[全局] \(e)", mode: .ring)
            return
        }
        guard ringGid > 0 else { appendLog("[全局] 请先搜索选择藏品", mode: .ring); return }
        guard !ringProbing, !runner.isRunning(.ring) else { return }
        ringProbing = true
        iboxAccounts = accounts
        let gid = ringGid
        Task {
            var holds: [String: Int] = [:]
            for a in accounts {
                let key = a.slotKey()
                let label = a.displayLabel()
                appendLog("[\(label)] 探测持仓 GID=\(gid) …", mode: .ring)
                do {
                    let n = try await PrecisionBrowse.holdings(token: a.token, groupId: gid).count
                    holds[key] = n
                    appendLog("[\(label)] 持仓 \(n) 件", mode: .ring)
                } catch {
                    holds[key] = 0
                    appendLog("[\(label)] 持仓失败: \(String(error.localizedDescription.prefix(80)))", mode: .ring)
                }
            }
            await MainActor.run {
                self.ringHoldCounts = holds
                self.ringProbing = false
                if holds.values.allSatisfy({ $0 <= 0 }) {
                    self.appendLog("[全局] 全员无该藏品持仓", mode: .ring)
                } else {
                    let byId = Dictionary(uniqueKeysWithValues: accounts.map { ($0.slotKey(), $0) })
                    let line = holds.map { k, v in "\(byId[k]?.displayLabel() ?? k):\(v)" }.joined(separator: " · ")
                    self.appendLog("[全局] 探测完成 \(line)", mode: .ring)
                }
            }
        }
    }

    func startRing() {
        guard requireVip() else { return }
        let accounts = accountStore.load().filter { !$0.token.isEmpty }
        let price = Double(ringPrice) ?? 0
        let n = Int(ringTargetBuys) ?? 0
        if let err = PurchaseRingSelect.validateReady(accounts: accounts, gid: ringGid, price: price, targetBuys: n) {
            appendLog("[全局] \(err)", mode: .ring)
            return
        }
        guard guardNotRunning(.ring, prepKey: "ring") else { return }
        techMode = .ring
        iboxAccounts = accounts
        ringBuyCounts = [:]
        let gid = ringGid
        let cname = ringCname
        let scanLow = LocalLiveHoldGate.canUse(siteUsername: siteUser?.username) && ringScanFromLow
        let cfgAccounts = Array(accounts.prefix(PurchaseRingSelect.maxAccounts))
        Task {
            var holds = ringHoldCounts
            if holds.isEmpty {
                appendLog("[全局] 启动前探测持仓…", mode: .ring)
                var map: [String: Int] = [:]
                for a in cfgAccounts {
                    let key = a.slotKey()
                    let label = a.displayLabel()
                    let cnt = (try? await PrecisionBrowse.holdings(token: a.token, groupId: gid).count) ?? 0
                    map[key] = cnt
                    appendLog("[\(label)] 持仓 \(cnt) 件", mode: .ring)
                }
                holds = map
                await MainActor.run { self.ringHoldCounts = map }
            }
            if holds.values.allSatisfy({ $0 <= 0 }) {
                appendLog("[全局] 全员无持仓，无法启动", mode: .ring)
                return
            }
            let engine = PurchaseRingEngine(
                cfg: PurchaseRingConfig(
                    accounts: cfgAccounts,
                    groupId: gid,
                    collectionName: cname,
                    price: price,
                    targetBuys: n,
                    stepGapMs: 2000,
                    scanFromLowPrice: scanLow
                ),
                onLog: { [weak self] m in
                    Task { @MainActor in self?.appendLog(m, mode: .ring) }
                },
                onProgress: { [weak self] p in
                    Task { @MainActor in
                        self?.ringBuyCounts = p.buyCounts
                        self?.ringHoldCounts = p.holdCounts
                    }
                },
                onAccountIssue: { [weak self] key, msg in
                    Task { @MainActor in self?.markIboxAccountIssue(key: key, message: msg) }
                }
            )
            await MainActor.run {
                self.runner.start(kind: .ring, stop: { engine.requestStop() }, keepAlive: true) {
                    _ = await engine.run()
                }
            }
        }
    }

    func startSell() {
        guard requireVip(), iboxLoggedIn, sellGid > 0 else { appendLog("请搜索并选择藏品", type: "error", mode: .sell); return }
        guard guardNotRunning(.sell, prepKey: "sell") else { return }
        let price = Double(sellPrice) ?? 0
        let qty = Int(sellQty) ?? 0
        guard price > 0 else { appendLog("请填写最低接受价", type: "error", mode: .sell); return }
        guard qty >= 1 else { appendLog("请填写数量", type: "error", mode: .sell); return }
        if consignPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("请填写寄售密码", type: "error", mode: .sell); return
        }
        var fireAt: Int64 = 0
        if sellTimed {
            fireAt = todayFireAtEpochSec(h: sellFireH, m: sellFireM, s: sellFireS)
            let now = Int64(Date().timeIntervalSince1970)
            // 对齐 APK：已过点则滚到次日
            if fireAt < now - 5 { fireAt += 86_400 }
        }
        let engine = SellEngine(cfg: SellConfig(token: iboxToken, groupId: sellGid, collectionName: sellCname, targetPrice: price, quantity: qty, consignPassword: consignPwd, fireAtEpochSec: fireAt), onLog: { [weak self] m in
            Task { @MainActor in self?.appendLog(m, mode: .sell) }
        })
        runner.start(kind: .sell, stop: { engine.requestStop() }, keepAlive: true) {
            do {
                _ = try await engine.run()
            } catch is CancellationError {
                // 停止/超时取消，不刷 Swift.CancellationError 原文
            } catch {
                await MainActor.run { [weak self] in
                    self?.appendLog(error.localizedDescription, type: "error", mode: .sell)
                }
            }
        }
    }

    func clearPlace() {
        placeGid = 0
        placeCname = ""
        collSearch = ""
        collHits = []
    }

    func startPlace() {
        guard requireVip(), iboxLoggedIn else {
            appendLog("请先登录 iBox", type: "error", mode: .place); return
        }
        guard placeGid > 0 else {
            appendLog("请搜索选择藏品", type: "error", mode: .place); return
        }
        let price = Double(placePrice) ?? 0
        let qty = Int(placeQty) ?? 0
        guard price > 0 else { appendLog("请输入求购价", type: "error", mode: .place); return }
        guard qty >= 1 else { appendLog("请输入数量", type: "error", mode: .place); return }
        if placeAutoPay && placePayPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("自动支付需填写支付密码", type: "error", mode: .place); return
        }
        guard guardNotRunning(.place, prepKey: "place") else { return }
        placeRunning = true
        appendLog(
            "顶求购启动[本机] \(placeCname.isEmpty ? "\(placeGid)" : placeCname) ¥\(price) x\(qty)",
            mode: .place
        )
        let token = iboxToken
        let gid = placeGid
        let auto = placeAutoPay
        let pwd = placePayPwd
        runner.start(kind: .place, stop: { }, keepAlive: false) { [weak self] in
            defer {
                Task { @MainActor in self?.placeRunning = false }
            }
            do {
                let placed = try await PurchasePlaceClient.placeAndPay(
                    token: token,
                    groupId: gid,
                    price: price,
                    payPassword: pwd,
                    buyCount: qty,
                    autoPay: auto
                ) { msg in
                    Task { @MainActor in self?.appendLog(msg, mode: .place) }
                }
                await MainActor.run {
                    self?.appendLog(placed.message.isEmpty ? "顶求购完成" : placed.message, type: "buy", mode: .place)
                    if placed.orderId > 0 {
                        self?.appendLog("订单 id=\(placed.orderId)", mode: .place)
                    }
                    if !placed.orderUuid.isEmpty {
                        self?.appendLog("uuid=\(String(placed.orderUuid.prefix(24)))", mode: .place)
                    }
                }
            } catch is CancellationError {
            } catch {
                await MainActor.run {
                    self?.appendLog(error.localizedDescription, type: "error", mode: .place)
                }
            }
        }
    }

    func searchMarkerColl(_ q: String) {
        sweepMarkerSearch = q
        sweepMarkerSearchTask?.cancel()
        let qq = q.trimmingCharacters(in: .whitespaces)
        guard !qq.isEmpty else { sweepMarkerHits = []; return }
        sweepMarkerSearchTask = Task {
            try? await Task.sleep(nanoseconds: 200_000_000)
            if Task.isCancelled { return }
            do {
                let list = Array((try await api.searchCollections(qq)).prefix(20))
                await MainActor.run {
                    self.sweepMarkerHits = list
                }
            } catch {
                await MainActor.run { self.sweepMarkerHits = [] }
            }
        }
    }

    func loadMarkerOrders(reset: Bool) {
        guard iboxLoggedIn, sweepMarkerGid > 0 else { return }
        if !reset && sweepMarkerLoading { return }
        if !reset && !sweepMarkerHasMore { return }
        if reset {
            sweepMarkerSortValues = ""
            sweepMarkerOrders = []
            sweepMarkerHasMore = false
            sweepHint = ""
        }
        sweepMarkerLoading = true
        sweepHint = ""
        let token = iboxToken
        let gid = sweepMarkerGid
        let sv = sweepMarkerSortValues
        Task {
            do {
                let r = try await SweepBrowse.markerOrders(token: token, gid: gid, sortValues: sv)
                await MainActor.run {
                    let seen = Set(self.sweepMarkerOrders.map(\.id))
                    let fresh = r.items.filter { !seen.contains($0.id) }
                    self.sweepMarkerOrders = reset ? r.items : self.sweepMarkerOrders + fresh
                    self.sweepMarkerSortValues = r.nextSv
                    self.sweepMarkerHasMore = r.hasMore && !r.nextSv.isEmpty && (reset || !fresh.isEmpty)
                    self.sweepMarkerLoading = false
                }
            } catch {
                await MainActor.run {
                    self.sweepMarkerLoading = false
                    self.sweepHint = error.localizedDescription
                    self.appendLog(error.localizedDescription, type: "error", mode: .sweep)
                }
            }
        }
    }

    func pickMarkerOrder(_ order: SweepMarkerOrder) {
        guard iboxLoggedIn else { appendLog("请先登录 iBox", type: "error", mode: .sweep); return }
        guard order.digitalCollectionId > 0 else { return }
        sweepHint = ""
        let token = iboxToken
        let gid = sweepMarkerGid
        Task {
            do {
                var seller = try await SweepBrowse.resolveSeller(token: token, digitalCollectionId: order.digitalCollectionId)
                seller.markerOrderId = order.orderId
                seller.markerGid = gid
                if seller.name.isEmpty { seller.name = order.sellerName.isEmpty ? "未知卖家" : order.sellerName }
                await MainActor.run { self.sweepSellerConfirm = seller }
            } catch {
                await MainActor.run {
                    self.sweepHint = error.localizedDescription
                    self.appendLog(error.localizedDescription, type: "error", mode: .sweep)
                }
            }
        }
    }

    func confirmSweepSeller() {
        guard let pending = sweepSellerConfirm else { return }
        sweepSeller = pending
        sweepSellerConfirm = nil
        resetSweepWarehouse()
        loadWarehouseGroups()
    }

    func cancelSweepSellerConfirm() { sweepSellerConfirm = nil }

    func clearSweepSeller() {
        sweepAutoSelectGen += 1
        sweepAutoSelectTask?.cancel()
        sweepSeller = nil
        sweepSellerConfirm = nil
        resetSweepWarehouse()
    }

    func reselectSweepSeller() {
        clearSweepSeller()
        if sweepMarkerGid > 0 { loadMarkerOrders(reset: true) }
    }

    private func resetSweepWarehouse() {
        sweepAutoSelectGen += 1
        sweepAutoSelectTask?.cancel()
        sweepWhGroups = []
        sweepWhItems = []
        sweepWhPage = 1
        sweepWhHasMore = false
        sweepWhLoading = false
        sweepSelected = []
        sweepGid = 0
        sweepCname = ""
        sweepAutoSelecting = false
        sweepAutoSelectMsg = ""
    }

    func loadWarehouseGroups() {
        guard iboxLoggedIn, let sso = sweepSeller?.sso, !sso.isEmpty else { return }
        sweepWhLoading = true
        sweepHint = ""
        let token = iboxToken
        Task {
            do {
                let groups = try await SweepBrowse.warehouseGroups(token: token, sellerSso: sso)
                await MainActor.run {
                    self.sweepWhGroups = groups
                    self.sweepWhLoading = false
                    if groups.isEmpty { self.sweepHint = "卖家仓库为空或不可见" }
                }
            } catch {
                await MainActor.run {
                    self.sweepWhLoading = false
                    self.sweepHint = error.localizedDescription
                    self.appendLog(error.localizedDescription, type: "error", mode: .sweep)
                }
            }
        }
    }

    func selectWhGroup(_ g: SweepWhGroup) {
        guard g.groupId > 0 else { return }
        sweepGid = g.groupId
        sweepCname = g.name
        sweepSelected = []
        scheduleAutoSelectWh(delayMs: 0)
    }

    func loadWarehouseItems(reset: Bool) {
        guard iboxLoggedIn, let sso = sweepSeller?.sso, sweepGid > 0 else { return }
        if sweepWhLoading || sweepAutoSelecting { return }
        if !reset && !sweepWhHasMore { return }
        if reset {
            sweepWhPage = 1
            sweepWhItems = []
            sweepWhHasMore = false
        }
        sweepWhLoading = true
        sweepHint = ""
        let token = iboxToken
        let gid = sweepGid
        let page = max(1, sweepWhPage)
        Task {
            do {
                let r = try await SweepBrowse.warehouseItems(token: token, sellerSso: sso, groupId: gid, page: page)
                await MainActor.run {
                    let tagged = r.items.map { item -> SweepWhItem in
                        var x = item
                        x.groupId = gid
                        return x
                    }
                    self.sweepWhItems = reset ? tagged : self.sweepWhItems + tagged
                    self.sweepWhHasMore = r.hasMore
                    if !tagged.isEmpty || r.hasMore { self.sweepWhPage = page + 1 }
                    self.sweepWhLoading = false
                }
            } catch {
                await MainActor.run {
                    self.sweepWhLoading = false
                    self.sweepHint = error.localizedDescription
                    self.appendLog(error.localizedDescription, type: "error", mode: .sweep)
                }
            }
        }
    }

    func setSweepPriceQty(maxPrice: String? = nil, qty: String? = nil) {
        if let maxPrice { sweepMaxPrice = maxPrice }
        if let qty { sweepQty = qty }
        scheduleAutoSelectWh()
    }

    func toggleWhItem(_ it: SweepWhItem) {
        if sweepAutoSelecting { return }
        let id = it.digitalCollectionId
        guard id > 0 else { return }
        if let idx = sweepSelected.firstIndex(where: { $0.digitalCollectionId == id }) {
            sweepSelected.remove(at: idx)
            return
        }
        let maxP = Double(sweepMaxPrice) ?? 0
        if it.hasPrice && maxP > 0 && it.price > maxP { return }
        let n = Int(sweepQty) ?? 1
        if sweepSelected.count >= n { return }
        sweepSelected.append(SweepSelectedItem(
            digitalCollectionId: it.digitalCollectionId,
            tokenId: it.tokenId,
            price: it.hasPrice ? it.price : 0,
            groupId: it.groupId > 0 ? it.groupId : sweepGid
        ))
    }

    private func scheduleAutoSelectWh(delayMs: UInt64 = 350) {
        sweepAutoSelectTask?.cancel()
        sweepAutoSelectTask = Task { [weak self] in
            if delayMs > 0 { try? await Task.sleep(nanoseconds: delayMs * 1_000_000) }
            if Task.isCancelled { return }
            await self?.autoSelectWhByPriceQty()
        }
    }

    /// 对齐网站：点对点仓页自动勾选串行翻页间隔
    private static let sweepWhPageGapMs: UInt64 = 1000

    private func autoSelectWhByPriceQty() async {
        let gen = sweepAutoSelectGen + 1
        sweepAutoSelectGen = gen
        let maxP = Double(sweepMaxPrice) ?? 0
        let n = Int(sweepQty) ?? 0
        guard let sso = sweepSeller?.sso, sweepGid > 0, maxP > 0, n >= 1 else {
            sweepAutoSelectMsg = ""
            return
        }
        sweepAutoSelecting = true
        sweepAutoSelectMsg = "自动勾选中… 串行翻页（每页≤20，间隔 \(Self.sweepWhPageGapMs / 1000)s）"
        sweepSelected = []
        sweepWhPage = 1
        sweepWhItems = []
        sweepWhHasMore = true
        sweepHint = ""
        var candidates: [SweepSelectedItem] = []
        let token = iboxToken
        let gid = sweepGid
        do {
            while candidates.count < n && gen == sweepAutoSelectGen {
                let page = max(1, sweepWhPage)
                if page > 1 && !sweepWhHasMore { break }
                if page > 1 {
                    sweepAutoSelectMsg =
                        "自动勾选中… 第 \(page) 页前冷却 \(Self.sweepWhPageGapMs / 1000)s · 已候选 \(candidates.count)/\(n)"
                    try? await Task.sleep(nanoseconds: Self.sweepWhPageGapMs * 1_000_000)
                    if Task.isCancelled || gen != sweepAutoSelectGen { return }
                }
                sweepWhLoading = true
                let r = try await SweepBrowse.warehouseItems(token: token, sellerSso: sso, groupId: gid, page: page)
                if gen != sweepAutoSelectGen { return }
                let tagged = r.items.map { item -> SweepWhItem in
                    var x = item
                    x.groupId = gid
                    return x
                }
                sweepWhItems = page == 1 ? tagged : sweepWhItems + tagged
                sweepWhHasMore = r.hasMore
                sweepWhPage = page + 1
                for it in tagged {
                    if it.digitalCollectionId <= 0 || !it.hasPrice { continue }
                    if it.price > maxP + 0.009 { continue }
                    if candidates.contains(where: { $0.digitalCollectionId == it.digitalCollectionId }) { continue }
                    candidates.append(SweepSelectedItem(digitalCollectionId: it.digitalCollectionId, tokenId: it.tokenId, price: it.price, groupId: it.groupId))
                }
                if r.items.isEmpty || !r.hasMore { break }
            }
            if gen != sweepAutoSelectGen { return }
            let picked = Array(candidates.sorted { $0.price < $1.price }.prefix(n))
            sweepSelected = picked
            sweepAutoSelectMsg = picked.count >= n ? "已自动勾选 \(picked.count)/\(n)" : "仅找到 \(picked.count) 件符合（目标 \(n)）"
            sweepAutoSelecting = false
            sweepWhLoading = false
        } catch {
            if gen == sweepAutoSelectGen {
                sweepHint = error.localizedDescription
                sweepAutoSelectMsg = ""
                sweepAutoSelecting = false
                sweepWhLoading = false
            }
        }
    }

    func startSweep() {
        guard requireVip(), iboxLoggedIn else { appendLog("请先登录 iBox", type: "error", mode: .sweep); return }
        guard let seller = sweepSeller else { appendLog("未确认卖家", type: "error", mode: .sweep); return }
        guard !sweepSelected.isEmpty else { appendLog("未勾选目标", type: "error", mode: .sweep); return }
        let maxP = Double(sweepMaxPrice) ?? 0
        guard maxP > 0 else { appendLog("请填写最高接受价", type: "error", mode: .sweep); return }
        let qty = Int(sweepQty) ?? 0
        guard qty >= 1 else { appendLog("请填写数量", type: "error", mode: .sweep); return }
        if sweepSelected.count > qty { appendLog("已选超过数量", type: "error", mode: .sweep); return }
        if sweepAutoPay && sweepPayPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("开启自动支付需填写支付密码", type: "error", mode: .sweep); return
        }
        guard guardNotRunning(.sweep, prepKey: "sweep") else { return }
        appendLog("⚡本地模式（请保持前台）", mode: .sweep)
        let engine = SweepEngine(cfg: SweepConfig(
            token: iboxToken,
            sellerSso: seller.sso,
            sellerName: seller.name,
            markerGid: sweepMarkerGid,
            groupId: sweepGid,
            collectionName: sweepCname,
            maxPrice: maxP,
            quantity: qty,
            selected: sweepSelected,
            autoPay: sweepAutoPay,
            payPassword: sweepPayPwd
        ), onLog: { [weak self] m in
            Task { @MainActor in self?.appendLog(m, type: m.contains("成功") || m.contains("确认") ? "buy" : "info", mode: .sweep) }
        })
        runner.start(kind: .sweep, stop: { engine.requestStop() }, keepAlive: true) { _ = await engine.run() }
    }

    func startBatch() {
        guard requireVip(), iboxLoggedIn, batchGid > 0 else { appendLog("请搜索并选择藏品", type: "error", mode: .batch); return }
        guard guardNotRunning(.batch, prepKey: "batch") else { return }
        let list = batchAction == "list"
        if list {
            if (Double(batchPrice) ?? 0) <= 0 { appendLog("请填写上架价", type: "error", mode: .batch); return }
            if consignPwd.trimmingCharacters(in: .whitespaces).isEmpty { appendLog("请填写寄售密码", type: "error", mode: .batch); return }
        }
        let engine = BatchEngine(cfg: BatchConfig(token: iboxToken, groupId: batchGid, collectionName: batchCname, action: list ? "list" : "unlist", price: Double(batchPrice) ?? 0, consignPassword: consignPwd, quantity: Int(batchQty) ?? 0, safeMode: batchSafe), onLog: { [weak self] m in
            Task { @MainActor in self?.appendLog(m, mode: .batch) }
        })
        runner.start(kind: .batch, stop: { engine.requestStop() }, keepAlive: true) { _ = try? await engine.run() }
    }

    func startAnnounce() {
        guard requireAnnounceVip(), iboxLoggedIn else {
            if iboxLoggedIn == false { appendLog("请先登录 iBox", type: "error", mode: .announce) }
            return
        }
        guard guardNotRunning(.announce, prepKey: "announce") else { return }
        guard let pt = siteUser?.token else { return }
        if !announceQuota.openNow {
            appendLog("仅北京时间 \(announceQuota.openHours.isEmpty ? "09:00-23:59" : announceQuota.openHours) 可用", type: "error", mode: .announce)
            return
        }
        guard quotaOk(announceQuota, label: "公告锁定") else { return }
        if announceOrderMode == "batch" {
            if (Double(announceMaxPrice) ?? 0) <= 0 { appendLog("批量模式请填写钱包余额", type: "error", mode: .announce); return }
            if (Int(announceMaxCount) ?? 0) < 1 { appendLog("批量模式请填写数量", type: "error", mode: .announce); return }
        }
        guard prepBusy("announce", "扣次中…") else { return }
        Task { [weak self] in
            guard let self else { return }
            defer { clearPrep() }
            do {
                let q = try await api.consumeLocal(platformToken: pt, kind: "announce_lock")
                announceQuota = q
                appendLog("公告锁已扣次 剩 \(q.unlimited ? "不限" : "\(q.remaining)/\(q.limit)")", mode: .announce)
            } catch {
                appendLog("扣次失败: \(error.localizedDescription)", type: "error", mode: .announce)
                return
            }
            busyMsg = "本地监听中"
            let cfg = AnnounceConfig(
                token: iboxToken,
                orderMode: announceOrderMode,
                maxSinglePrice: Double(announceMaxPrice) ?? 0,
                maxCount: Int(announceMaxCount) ?? 1,
                pollMs: 300,
                s1SearchBase: api.siteBase
            )
            appendLog("公告发现本机直连（不走代理）", mode: .announce)
            let engine = AnnounceEngine(cfg: cfg, onLog: { [weak self] m in
                Task { @MainActor in self?.appendLog(m, mode: .announce) }
            })
            clearPrep()
            appendLog("⚡公告锁 · 音频保活（可锁屏/切后台）", mode: .announce)
            runner.start(kind: .announce, stop: { engine.requestStop() }, keepAlive: true) { _ = await engine.run() }
        }
    }

    func startSynth() {
        guard requireVip(), iboxLoggedIn else {
            if !iboxLoggedIn { appendLog("请先登录 iBox（我的 / 抢合页）", type: "error", mode: .synth) }
            return
        }
        guard selectedActivity != nil else { appendLog("请选择活动", type: "error", mode: .synth); return }
        let sid = channelId > 0 ? channelId : (selectedActivity?.id ?? 0)
        guard sid > 0 else { appendLog("请先选择活动", type: "error", mode: .synth); return }
        guard quotaOk(synthQuota, label: "抢合") else { return }
        guard fireTimeNotTooLate() else { return }
        guard guardNotRunning(.synth, prepKey: "synth") else { return }
        guard prepBusy("synth", "扣次中…") else { return }
        let useProxy = synthRoute == "proxy"
        let allowBatch = synthAllowBatch
        let batchChunk = synthBatchChunk
        Task { [weak self] in
            guard let self else { return }
            defer { if activePrep == "synth" { clearPrep() } }
            if let pt = siteUser?.token {
                do {
                    let q = try await api.consumeLocal(platformToken: pt, kind: "synth")
                    synthQuota = q
                    appendLog(q.unlimited ? "扣次成功（不限）" : "扣次成功 今日剩 \(q.remaining)/\(q.limit)", mode: .synth)
                } catch {
                    appendLog("扣次失败: \(error.localizedDescription)", type: "error", mode: .synth)
                    return
                }
            }
            var proxies: [String] = []
            if useProxy {
                busyMsg = "提取易代理…"
                let url = resolveProxyUrl()
                appendLog("易代理抽取 \(ProxyPool.synthExtractN) 条…", mode: .synth)
                let pool = await ProxyPool.extractAliveForSynth(url)
                proxies = pool.proxies
                appendLog("代理就绪 \(proxies.count) | \(pool.detail)", mode: .synth)
                if proxies.isEmpty {
                    appendLog("无存活代理，仅本机一路", mode: .synth)
                }
            }
            let fireAt = todayFireAtEpochSec(h: fireH, m: fireM, s: fireS)
            let batchHint: String = {
                if !proxies.isEmpty { return "每次1" }
                if batchChunk == 10 { return "每次10" }
                if allowBatch && batchChunk == 0 { return "可批量" }
                return "每次1"
            }()
            let modeHint: String = {
                if proxies.isEmpty {
                    return useProxy ? "代理0·降级纯本地" : "纯本地"
                }
                return "本机+易代理×\(proxies.count)"
            }()
            appendLog("启动\(modeHint) 抢合 ID=\(sid) · \(batchHint) · 提前0.8s", mode: .synth)
            busyMsg = proxies.isEmpty ? "本机直连开火中" : "本机+易代理开火中"
            let cfg = FireConfig(
                token: iboxToken,
                syntheticId: sid,
                syntheticNum: Int(synthQty) ?? 1,
                albumIds: Array(checkedAlbums),
                fireAtEpochSec: fireAt,
                workers: 1 + proxies.count,
                proxies: proxies,
                earlyS: 0.8,
                durationS: 0.0,
                allowBatch: allowBatch,
                batchChunk: batchChunk
            )
            let engine = FireEngine(cfg: cfg, onLog: { [weak self] m in
                Task { @MainActor in self?.appendLog(m, mode: .synth) }
            })
            clearPrep()
            runner.start(kind: .synth, stop: { engine.requestStop() }, keepAlive: true) { _ = try? await engine.run() }
        }
    }

    func startPresale() {
        guard requireVip(), iboxLoggedIn else { return }
        guard let item = presaleSelected else { appendLog("请选择发售", type: "error", mode: .presale); return }
        guard quotaOk(presaleQuota, label: "抢购") else { return }
        guard fireTimeNotTooLate() else { return }
        guard guardNotRunning(.presale, prepKey: "presale") else { return }
        if presaleAutoPay && consignPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("开启自动支付需填写支付密码", type: "error", mode: .presale); return
        }
        guard prepBusy("presale", "扣次中…") else { return }
        Task { [weak self] in
            guard let self else { return }
            defer { if activePrep == "presale" { clearPrep() } }
            if let pt = siteUser?.token {
                do {
                    let q = try await api.consumeLocal(platformToken: pt, kind: "presale")
                    presaleQuota = q
                    appendLog(q.unlimited ? "抢购已扣次（不限）" : "抢购已扣次 剩 \(q.remaining)/\(q.limit)", mode: .presale)
                } catch {
                    appendLog("扣次失败: \(error.localizedDescription)", type: "error", mode: .presale)
                    return
                }
            }
            let fireAt = todayFireAtEpochSec(h: fireH, m: fireM, s: fireS)
            let nowSec = Date().timeIntervalSince1970
            let prestoreLead = 160.0
            if Double(fireAt) - nowSec > prestoreLead {
                let waitSec = max(1, Int64(Double(fireAt) - prestoreLead - nowSec))
                busyMsg = "等待预存窗口 \(waitSec)s"
                appendLog("等待至预存窗口 \(waitSec)s (极验~3min有效)", mode: .presale)
                try? await Task.sleep(nanoseconds: UInt64(waitSec) * 1_000_000_000)
            }
            busyMsg = "提取+验活中…"
            appendLog("抽取代理中…", mode: .presale)
            do {
                let pool = try await ProxyPool.extractAlivePool(resolveProxyUrl())
                appendLog("代理 \(pool.proxies.count) 活 | \(pool.detail)", mode: .presale)
                if pool.proxies.count < ProxyPool.minAlive {
                    appendLog("存活过少(\(pool.proxies.count)<\(ProxyPool.minAlive))，放弃", type: "error", mode: .presale)
                    return
                }
                busyMsg = "预存极验中…"
                appendLog("预存极验…", mode: .presale)
                let caps = await PresaleCaptchas.prestored(proxies: pool.proxies, iboxToken: iboxToken) { [weak self] m in
                    Task { @MainActor in self?.appendLog(m, mode: .presale) }
                }
                if caps.isEmpty {
                    appendLog("极验码为 0，放弃", type: "error", mode: .presale)
                    return
                }
                busyMsg = "本地开火中"
                let payProxy = pool.proxies.first ?? ""
                let engine = PresaleEngine(cfg: PresaleConfig(
                    token: iboxToken,
                    saleId: item.saleId,
                    saleName: item.name,
                    quantity: Int(presaleQty) ?? 1,
                    fireAtEpochSec: fireAt,
                    proxies: Array(pool.proxies.prefix(50)),
                    captchas: caps,
                    workers: 6,
                    autoPay: presaleAutoPay,
                    payPassword: presaleAutoPay ? consignPwd : "",
                    payProxy: payProxy
                ), onLog: { [weak self] m in
                    Task { @MainActor in self?.appendLog(m, mode: .presale) }
                })
                clearPrep()
                runner.start(kind: .presale, stop: { engine.requestStop() }, keepAlive: true) { await engine.run() }
            } catch {
                appendLog("代理失败 \(error.localizedDescription)", type: "error", mode: .presale)
            }
        }
    }


    func refreshNbSynthList(silent: Bool = false) async {
        guard nbLoggedIn, !nbToken.isEmpty else {
            if !silent { appendLog("请先登录 NewBee", type: "error", mode: .nb_synth) }
            return
        }
        let list = await NewbeeClient(token: nbToken).mergeList(bfType: nbSynthBfType, subject: nbSynthSearch)
        nbSynthItems = list
        if !silent { appendLog("NB合成活动 \(list.count) 条", mode: .nb_synth) }
    }

    func selectNbSynth(_ item: NbMergeItem) {
        nbSynthSelected = item
        nbSynthMaterials = []
        if let (h, m, s) = parseStartToHms(item.startTime) {
            fireH = h; fireM = m; fireS = s
            appendLog(String(format: "已自动填入开火时间 %02d:%02d:%02d", h, m, s), mode: .nb_synth)
        }
        Task {
            let mats = await NewbeeClient(token: nbToken).getMaterial(mergeId: item.id)
            guard nbSynthSelected?.id == item.id else { return }
            nbSynthMaterials = mats
            if mats.isEmpty {
                appendLog("材料列表空，开火时自动拼 item_ids", mode: .nb_synth)
            } else {
                appendLog("材料 \(mats.count) 组 · 开火时自动选取", mode: .nb_synth)
            }
        }
    }

    func clearNbSynthSelection() {
        guard !runner.isRunning(.nbSynth), activePrep != "nb_synth" else { return }
        nbSynthSelected = nil
        nbSynthMaterials = []
    }

    func startNbSynth(immediate: Bool = false) {
        guard requireVip(), nbLoggedIn else { return }
        guard let item = nbSynthSelected else {
            appendLog("请选择合成活动", type: "error", mode: .nb_synth); return
        }
        if !immediate {
            guard fireTimeNotTooLate() else { return }
        }
        guard guardNotRunning(.nbSynth, prepKey: "nb_synth") else { return }
        guard prepBusy("nb_synth", "提取易代理…") else { return }
        Task { [weak self] in
            guard let self else { return }
            defer { if activePrep == "nb_synth" { clearPrep() } }
            appendLog(
                "启动NB抢合 \(item.name)(\(item.code.isEmpty ? "\(item.id)" : item.code)) · 提前0.8s · 抽\(ProxyPool.synthExtractN)" +
                (immediate ? " · 立即" : ""),
                mode: .nb_synth
            )
            appendLog("易代理抽取 \(ProxyPool.synthExtractN) 条…", mode: .nb_synth)
            let pool = await ProxyPool.extractAliveForSynth(resolveProxyUrl())
            appendLog("代理就绪 \(pool.proxies.count) | \(pool.detail)", mode: .nb_synth)
            if pool.proxies.isEmpty {
                appendLog("无存活代理，仅本机一路", mode: .nb_synth)
            }
            let fireAt: Int64 = immediate ? 0 : todayFireAtEpochSec(h: fireH, m: fireM, s: fireS)
            let workers = max(1, 1 + pool.proxies.count)
            busyMsg = pool.proxies.isEmpty ? "本机直连开火中" : "本机+易代理开火中"
            let engine = NbSynthEngine(cfg: NbSynthConfig(
                token: nbToken,
                mergeId: item.id,
                mergeCode: item.code,
                mergeName: item.name,
                quantity: Int(nbSynthQty) ?? 1,
                fireAtEpochSec: fireAt,
                proxies: pool.proxies,
                workers: workers,
                earlyS: 0.8,
                durationS: 0.0
            ), onLog: { [weak self] m in
                Task { @MainActor in self?.appendLog(m, mode: .nb_synth) }
            })
            clearPrep()
            runner.start(kind: .nbSynth, stop: { engine.requestStop() }, keepAlive: true) {
                _ = await engine.run()
            }
        }
    }

    func startNbPresale() {
        guard requireVip(), nbLoggedIn else { return }
        guard let item = nbPresaleSelected else { appendLog("请选择发售", type: "error", mode: .nb_presale); return }
        guard fireTimeNotTooLate() else { return }
        guard guardNotRunning(.nbPresale, prepKey: "nb_presale") else { return }
        if nbPresaleAutoPay && nbPresalePayPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("开启自动支付需填写支付密码", type: "error", mode: .nb_presale); return
        }
        guard prepBusy("nb_presale", "提取+验活中…") else { return }
        Task { [weak self] in
            guard let self else { return }
            defer { if activePrep == "nb_presale" { clearPrep() } }
            appendLog("提取+验活中…", mode: .nb_presale)
            do {
                let pool = try await ProxyPool.extractAlivePool(resolveProxyUrl())
                appendLog("代理池就绪 \(pool.proxies.count) 条 | \(pool.detail)", mode: .nb_presale)
                if pool.proxies.count < ProxyPool.minAlive {
                    appendLog("存活仅 \(pool.proxies.count) 条，放弃", type: "error", mode: .nb_presale)
                    return
                }
                let fireAt = todayFireAtEpochSec(h: fireH, m: fireM, s: fireS)
                let w = max(1, min(20, min(workers, pool.proxies.count)))
                busyMsg = "本地开火中"
                appendLog("启动 NB抢购 pid=\(item.pid) 高峰\(w)线程×60s→单线程300ms→最长20min\(nbPresaleAutoPay ? " · 自动支付" : "")", mode: .nb_presale)
                let engine = NbPresaleEngine(cfg: NbPresaleConfig(
                    token: nbToken,
                    pid: item.pid,
                    name: item.name,
                    quantity: Int(nbPresaleQty) ?? 1,
                    fireAtEpochSec: fireAt,
                    proxies: pool.proxies,
                    workers: w,
                    proxyExtractUrl: resolveProxyUrl(),
                    autoPay: nbPresaleAutoPay,
                    payPassword: nbPresaleAutoPay ? nbPresalePayPwd : "",
                    siteBase: api.siteBase
                ), onLog: { [weak self] m in
                    Task { @MainActor in self?.appendLog(m, mode: .nb_presale) }
                })
                clearPrep()
                runner.start(kind: .nbPresale, stop: { engine.requestStop() }, keepAlive: true) { await engine.run() }
            } catch {
                appendLog(error.localizedDescription, type: "error", mode: .nb_presale)
            }
        }
    }

    func startNbSnipe() {
        guard requireVip(), nbLoggedIn else { return }
        guard guardNotRunning(.nbSnipe, prepKey: "nb_snipe") else { return }
        guard nbSnipePid > 0 else { appendLog("请搜索并选择商品", type: "error", mode: .nb_snipe); return }
        let price = Double(nbSnipePrice) ?? 0
        let qty = Int(nbSnipeQty) ?? 0
        guard price > 0 else { appendLog("请填写目标价", type: "error", mode: .nb_snipe); return }
        guard qty >= 1 else { appendLog("请填写数量", type: "error", mode: .nb_snipe); return }
        if nbSnipeAutoPay && nbSnipePayPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("开启自动支付需填写支付密码", type: "error", mode: .nb_snipe); return
        }
        let engine = NbSnipeEngine(cfg: NbSnipeConfig(
            token: nbToken,
            productId: nbSnipePid,
            name: nbSnipeName,
            maxPrice: price,
            quantity: qty,
            mode: nbSnipeMode,
            autoPay: nbSnipeAutoPay,
            payPassword: nbSnipePayPwd,
            siteBase: api.siteBase
        ), onLog: { [weak self] m in
            Task { @MainActor in self?.appendLog(m, mode: .nb_snipe) }
        })
        runner.start(kind: .nbSnipe, stop: { engine.requestStop() }, keepAlive: true) { await engine.run() }
    }

    func startTsSnipe() {
        guard requireVip(), tsLoggedIn else { return }
        guard guardNotRunning(.tsSnipe, prepKey: "ts_snipe") else { return }
        guard tsSnipeGid > 0 else { appendLog("请搜索并选择商品", type: "error", mode: .ts_snipe); return }
        let price = Double(tsSnipePrice) ?? 0
        let qty = Int(tsSnipeQty) ?? 0
        guard price > 0 else { appendLog("请填写目标价", type: "error", mode: .ts_snipe); return }
        guard qty >= 1 else { appendLog("请填写数量", type: "error", mode: .ts_snipe); return }
        if tsSnipeAutoPay && tsSnipePayPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("开启自动支付需填写支付密码", type: "error", mode: .ts_snipe); return
        }
        let engine = TsSnipeEngine(cfg: TsSnipeConfig(
            token: tsToken,
            goodsId: tsSnipeGid,
            name: tsSnipeName,
            goodsType: tsSnipeGoodsType,
            maxPrice: price,
            quantity: qty,
            mode: tsSnipeMode,
            preferBatch: tsSnipeBatchPay,
            batchNum: tsSnipeBatchNum,
            autoPay: tsSnipeAutoPay,
            payPassword: tsSnipePayPwd
        ), onLog: { [weak self] m in
            Task { @MainActor in self?.appendLog(m, mode: .ts_snipe) }
        })
        runner.start(kind: .tsSnipe, stop: { engine.requestStop() }, keepAlive: true) { await engine.run() }
    }

    func startIbPresale() {
        guard requireVip(), ibLoggedIn else { return }
        guard let item = ibPresaleSelected else { appendLog("请选择发售", type: "error", mode: .ib_presale); return }
        guard guardNotRunning(.ibPresale, prepKey: "ib_presale") else { return }
        if ibPresaleAutoPay && ibPresalePayPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("开启自动支付需填写支付密码", type: "error", mode: .ib_presale); return
        }
        let fireAt = todayFireAtEpochSec(h: fireH, m: fireM, s: fireS)
        let late = Int64(Date().timeIntervalSince1970) - fireAt
        if late > 30 {
            appendLog("开火时间已过 \(late)s，请改时间后再启动", type: "error", mode: .ib_presale); return
        }
        let useProxy = ibRoute == "proxy"
        guard prepBusy("ib_presale", useProxy ? "提取易代理…" : "本机直连准备…") else { return }
        let deviceId = ensureIbDeviceId()
        let qty = Int(ibPresaleQty) ?? 1
        Task { [weak self] in
            guard let self else { return }
            defer { if activePrep == "ib_presale" { clearPrep() } }
            var proxies: [String] = []
            if useProxy {
                appendLog("易代理抽取中…", mode: .ib_presale)
                let pool = await ProxyPool.extractAliveForSynth(resolveProxyUrl())
                proxies = pool.proxies
                appendLog("代理就绪 \(proxies.count) | \(pool.detail)", mode: .ib_presale)
            }
            let modeHint = proxies.isEmpty ? "纯本机" : "本机+易代理×\(proxies.count)"
            if item.batchId <= 0 {
                appendLog("警告：列表未解析到 batch_id，开火前会再拉列表补齐；仍缺则中止", mode: .ib_presale)
            }
            appendLog("启动\(modeHint)抢购 \(item.name) id=\(item.id) batch=\(item.batchId) x\(max(1, qty))\(ibPresaleAutoPay ? " · 自动支付" : "")", mode: .ib_presale)
            let engine = IbPresaleEngine(cfg: IbPresaleConfig(
                token: ibToken,
                deviceId: deviceId,
                goodsId: item.id,
                goodsType: item.goodsType,
                batchId: item.batchId,
                productName: item.name,
                quantity: max(1, qty),
                fireAtEpochSec: fireAt,
                proxies: proxies,
                autoPay: ibPresaleAutoPay,
                payPassword: ibPresaleAutoPay ? ibPresalePayPwd : ""
            ), onLog: { [weak self] m in
                Task { @MainActor in self?.appendLog(m, mode: .ib_presale) }
            })
            runner.start(kind: .ibPresale, stop: { engine.requestStop() }, keepAlive: true) {
                _ = await engine.run()
            }
        }
    }

    func startIbSnipe() {
        guard requireVip(), ibLoggedIn else { return }
        guard guardNotRunning(.ibSnipe, prepKey: "ib_snipe") else { return }
        guard ibSnipeGid > 0 else { appendLog("请搜索并选择商品", type: "error", mode: .ib_snipe); return }
        let price = Double(ibSnipePrice) ?? 0
        let qty = Int(ibSnipeQty) ?? 0
        guard price > 0 else { appendLog("请填写目标价", type: "error", mode: .ib_snipe); return }
        guard qty >= 1 else { appendLog("请填写数量", type: "error", mode: .ib_snipe); return }
        if ibSnipeAutoPay && ibSnipePayPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("开启自动支付需填写支付密码", type: "error", mode: .ib_snipe); return
        }
        // 对齐 Android：捡漏 = 本机批量 batchBuy；间隔由滑条控制
        let interval = UInt64(min(2000, max(120, ibSnipeIntervalMs)))
        let deviceId = ensureIbDeviceId()
        guard prepBusy("ib_snipe", "本机批量捡漏…") else { return }
        Task { [weak self] in
            guard let self else { return }
            defer { if activePrep == "ib_snipe" { clearPrep() } }
            let engine = IbBatchEngine(cfg: IbSnipeConfig(
                token: ibToken,
                deviceId: deviceId,
                goodsId: ibSnipeGid,
                goodsType: ibSnipeGoodsType,
                goodsName: ibSnipeName,
                maxPrice: price,
                quantity: qty,
                buyMode: "batch",
                intervalMs: interval,
                proxies: [],
                autoPay: ibSnipeAutoPay,
                payPassword: ibSnipeAutoPay ? ibSnipePayPwd : ""
            ), onLog: { [weak self] m in
                Task { @MainActor in self?.appendLog(m, mode: .ib_snipe) }
            })
            appendLog(
                "启动本机批量捡漏 id=\(ibSnipeGid) ≤¥\(price) x\(qty) · 间隔\(interval)ms\(ibSnipeAutoPay ? " · 自动支付" : "")",
                mode: .ib_snipe
            )
            runner.start(kind: .ibSnipe, stop: { engine.requestStop() }, keepAlive: true) {
                _ = await engine.run()
            }
        }
    }

    func startIbSell() {
        guard requireVip() else { return }
        guard ibLoggedIn else {
            appendLog("请先登录 ibPro", type: "error", mode: .ib_sell)
            return
        }
        guard guardNotRunning(.ibSell, prepKey: "ib_sell") else { return }
        guard ibSnipeGid > 0 else { appendLog("请先在捡漏搜索并选择藏品", type: "error", mode: .ib_sell); return }
        let minP = Double(ibSellMinPrice) ?? 0
        let qty = Int(ibSellQty) ?? 0
        guard minP > 0 else { appendLog("请填写最低卖价", type: "error", mode: .ib_sell); return }
        guard qty >= 1 else { appendLog("请填写数量", type: "error", mode: .ib_sell); return }
        if ibSellPayPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("卖求购需填写支付密码", type: "error", mode: .ib_sell); return
        }
        var fireAt: Int64 = 0
        if ibSellTimed {
            fireAt = todayFireAtEpochSec(h: ibSellFireH, m: ibSellFireM, s: ibSellFireS)
            let now = Int64(Date().timeIntervalSince1970)
            // 对齐 APK：已过点则滚到次日
            if fireAt < now - 5 { fireAt += 86_400 }
        }
        let deviceId = ensureIbDeviceId()
        guard prepBusy("ib_sell", fireAt > 0 ? "定时卖求购等待中" : "卖求购进行中") else { return }
        let engine = IbSellEngine(cfg: IbSellConfig(
            token: ibToken,
            deviceId: deviceId,
            goodsId: ibSnipeGid,
            goodsType: ibSnipeGoodsType,
            goodsName: ibSnipeName,
            minPrice: minP,
            quantity: qty,
            payPassword: ibSellPayPwd,
            fireAtEpochSec: fireAt
        ), onLog: { [weak self] m in
            Task { @MainActor in self?.appendLog(m, mode: .ib_sell) }
        })
        clearPrep()
        appendLog("启动卖求购 \(ibSnipeName) id=\(ibSnipeGid) ≥¥\(minP) x\(qty)", mode: .ib_sell)
        runner.start(kind: .ibSell, stop: { engine.requestStop() }, keepAlive: true) {
            _ = await engine.run()
        }
    }

    func startIbQuery() {
        guard requireVip(), ibLoggedIn else { return }
        guard guardNotRunning(.ibQuery, prepKey: "ib_query") else { return }
        guard ibSnipeGid > 0 else { appendLog("请先搜索并选择藏品", type: "error", mode: .ib_query); return }
        let deviceId = ensureIbDeviceId()
        guard prepBusy("ib_query", "查挂单…") else { return }
        let engine = IbQueryEngine(cfg: IbQueryConfig(
            token: ibToken,
            deviceId: deviceId,
            goodsId: ibSnipeGid,
            goodsType: ibSnipeGoodsType,
            goodsName: ibSnipeName,
            depth: ibQueryDepth
        ), onLog: { [weak self] m in
            Task { @MainActor in self?.appendLog(m, mode: .ib_query) }
        })
        clearPrep()
        runner.start(kind: .ibQuery, stop: { engine.requestStop() }, keepAlive: false) {
            _ = await engine.run()
        }
    }

    // MARK: - 全盘捡漏

    func loadSegSnipeSegments(silent: Bool = false) async {
        guard iboxLoggedIn else {
            if !silent { appendLog("请先登录 iBox", type: "error", mode: .seg_snipe) }
            return
        }
        segSnipeSegmentsLoading = true
        defer { segSnipeSegmentsLoading = false }
        let client = IboxClient(token: iboxToken, deviceIdMode: .stableMD5)
        let list = await SegmentSnipeEngine.loadSegments(client)
        segSnipeSegments = list
        if !silent { appendLog("已加载 \(list.count) 个板块", mode: .seg_snipe) }
    }

    func selectSegSnipe(_ seg: SegmentInfo) {
        segSnipeSegmentId = seg.id
        segSnipeSegmentName = seg.name
    }

    func startSegSnipe() {
        guard requireVip(), iboxLoggedIn else { return }
        guard segSnipeSegmentId >= 0 else { appendLog("请选择板块", type: "error", mode: .seg_snipe); return }
        let interval = Double(segSnipeIntervalSec) ?? 3
        guard interval >= 1 && interval <= 60 else { appendLog("间隔请填 1～60 秒", type: "error", mode: .seg_snipe); return }
        let drop = Double(segSnipeDropPct) ?? 0
        guard drop >= 0.1 else { appendLog("跌幅请 ≥ 0.1%", type: "error", mode: .seg_snipe); return }
        let qty = Int(segSnipeQty) ?? 0
        guard qty >= 1 else { appendLog("数量请 ≥ 1", type: "error", mode: .seg_snipe); return }
        let maxOk = Int(segSnipeMaxSuccess) ?? 0
        guard maxOk >= 1 else { appendLog("成功上限请 ≥ 1", type: "error", mode: .seg_snipe); return }
        if segSnipeAutoPay && segSnipePayPwd.trimmingCharacters(in: .whitespaces).isEmpty {
            appendLog("开启自动支付需填写支付密码", type: "error", mode: .seg_snipe); return
        }
        guard guardNotRunning(.segSnipe, prepKey: "seg_snipe") else { return }
        let maxP = Double(segSnipeMaxPrice)
        let cfg = SegmentSnipeConfig(
            token: iboxToken,
            segmentId: segSnipeSegmentId,
            segmentName: segSnipeSegmentName,
            intervalMs: UInt64(interval * 1000),
            dropPercent: drop,
            maxBuyPrice: (maxP ?? 0) > 0 ? maxP : nil,
            quantity: qty,
            maxSuccess: maxOk,
            autoPay: segSnipeAutoPay,
            payPassword: segSnipePayPwd
        )
        let engine = SegmentSnipeEngine(cfg: cfg, onLog: { [weak self] m in
            Task { @MainActor in self?.appendLog(m, mode: .seg_snipe) }
        })
        appendLog("全盘捡漏已启动 · 音频保活可锁屏", mode: .seg_snipe)
        runner.start(kind: .segSnipe, stop: { engine.requestStop() }, keepAlive: true) { _ = await engine.run() }
    }

    // MARK: - 推荐锁定

    func startRecommendLock() {
        guard requireAnnounceVip(), iboxLoggedIn else {
            if !iboxLoggedIn { appendLog("请先登录 iBox", type: "error", mode: .recommend_lock) }
            return
        }
        let qty = Int(recommendLockQty) ?? 0
        guard qty >= 1 else { appendLog("数量请 ≥ 1", type: "error", mode: .recommend_lock); return }
        guard guardNotRunning(.recommendLock, prepKey: "recommend_lock") else { return }
        let maxPrice = Double(recommendLockMaxPrice.trimmingCharacters(in: .whitespaces)) ?? 0
        let cfg = RecommendLockConfig(token: iboxToken, quantity: qty, maxSinglePrice: maxPrice, pollMs: 300)
        let engine = RecommendLockEngine(cfg: cfg, onLog: { [weak self] m in
            Task { @MainActor in self?.appendLog(m, mode: .recommend_lock) }
        })
        appendLog("推荐锁定已启动 · 批量x\(qty) · 间隔300ms（同公告锁）", mode: .recommend_lock)
        runner.start(kind: .recommendLock, stop: { engine.requestStop() }, keepAlive: true) { _ = await engine.run() }
    }

    // MARK: - 推送四路

    func refreshPushWatchConfig(silent: Bool = false) async {
        guard let pt = siteUser?.token else { return }
        pushWatchLoading = true
        defer { pushWatchLoading = false }
        do {
            async let follows = api.followList(platformToken: pt)
            async let blocks = api.blockList(platformToken: pt)
            async let alerts = api.alertList(platformToken: pt)
            pushFollows = try await follows
            pushBlocks = try await blocks
            pushAlerts = try await alerts
            AlertWatchStore.shared.saveFollows(pushFollows)
            AlertWatchStore.shared.saveBlocks(pushBlocks)
            AlertWatchStore.shared.saveAlerts(pushAlerts)
            pushMarketEnabled = AlertWatchStore.shared.marketWatchEnabled
            pushPriceEnabled = AlertWatchStore.shared.priceAlertWatchEnabled
            pushAnnounceEnabled = AlertWatchStore.shared.announcePushEnabled
            pushDiscoverEnabled = AlertWatchStore.shared.discoverPushEnabled
            if pushWxUid.isEmpty { pushWxUid = AlertWatchStore.shared.wxpusherUid }
            if !silent {
                appendLog(
                    "已同步关注\(pushFollows.count) · 屏蔽\(pushBlocks.count) · 预警\(pushAlerts.count)" +
                    " · 异动\(pushMarketEnabled ? "开" : "关") · 预警\(pushPriceEnabled ? "开" : "关")" +
                    " · 公告\(pushAnnounceEnabled ? "开" : "关") · 趋势\(pushDiscoverEnabled ? "开" : "关")",
                    mode: techMode.category == .push_cat ? techMode : .market_push
                )
            }
        } catch {
            if !silent { appendLog("同步推送配置失败: \(String(error.localizedDescription.prefix(40)))", type: "error", mode: .market_push) }
        }
    }

    func bindPushWx() {
        guard let pt = siteUser?.token else { appendLog("请先登录网站", type: "error", mode: .market_push); return }
        let u = pushWxUid.trimmingCharacters(in: .whitespaces)
        guard !u.isEmpty else { appendLog("请填写 WxPusher UID", type: "error", mode: .market_push); return }
        Task {
            do {
                try await api.bindWxpusher(platformToken: pt, uid: u)
                AlertWatchStore.shared.wxpusherUid = u
                appendLog("微信 UID 已绑定", mode: techMode)
            } catch {
                appendLog("绑定失败: \(error.localizedDescription)", type: "error", mode: techMode)
            }
        }
    }

    /// kind: market|price|announce|discover
    func setPushWatchEnabled(_ enabled: Bool, kind: String) {
        guard requireVip() else { return }
        if enabled && !iboxLoggedIn {
            appendLog("监视需先登录 iBox", type: "error", mode: .market_push)
            return
        }
        syncAlertStore()
        let store = AlertWatchStore.shared
        let mode: TechMode
        switch kind {
        case "price":
            store.priceAlertWatchEnabled = enabled; pushPriceEnabled = enabled
            mode = .price_alert
        case "announce":
            store.announcePushEnabled = enabled; pushAnnounceEnabled = enabled
            mode = .announce_push
        case "discover":
            store.discoverPushEnabled = enabled; pushDiscoverEnabled = enabled
            mode = .discover_push
        default:
            store.marketWatchEnabled = enabled; pushMarketEnabled = enabled
            mode = .market_push
        }
        if enabled {
            ensurePushJob(kind: kind, mode: mode)
            appendLog(
                kind == "price" ? "单图价格预警监视已开 · 30s" :
                kind == "announce" ? "公告推送已开 · 约1s 扫列表" :
                kind == "discover" ? "发现趋势推送已开 · 约1s" :
                "全图异动监视已开 · 30s",
                mode: mode
            )
            Task { try? await api.setPushEnabled(platformToken: siteUser?.token ?? "", enabled: store.anyWatchEnabled) }
        } else {
            switch kind {
            case "announce": runner.stop(.announcePush)
            case "discover": runner.stop(.discoverPush)
            default:
                // 全图/单图共用 marketPush 任务
                if !store.marketOrPriceEnabled {
                    runner.stop(.marketPush)
                }
            }
            appendLog(
                (kind == "price" ? "单图价格预警已关" :
                 kind == "announce" ? "公告推送已关" :
                 kind == "discover" ? "发现趋势推送已关" : "全图异动监视已关")
                + (store.anyWatchEnabled ? " · 另一路仍在跑" : ""),
                mode: mode
            )
            Task { try? await api.setPushEnabled(platformToken: siteUser?.token ?? "", enabled: store.anyWatchEnabled) }
        }
    }

    private func ensurePushJob(kind: String, mode: TechMode) {
        syncAlertStore()
        let store = AlertWatchStore.shared
        switch kind {
        case "announce":
            if runner.isRunning(.announcePush) { return }
            let eng = AnnouncePushEngine(store: store, onLog: { [weak self] m in
                Task { @MainActor in self?.appendLog(m, mode: .announce_push) }
            }, onHit: { [weak self] title, body, _ in
                LocalNotify.post(title: "【公告】\(title)", body: body)
                Task { @MainActor in self?.wxPush(body, mode: .announce_push) }
            })
            runner.start(kind: .announcePush, stop: { eng.requestStop() }, keepAlive: true) { await eng.run() }
        case "discover":
            if runner.isRunning(.discoverPush) { return }
            let eng = DiscoverPushEngine(store: store, onLog: { [weak self] m in
                Task { @MainActor in self?.appendLog(m, mode: .discover_push) }
            }, onHit: { [weak self] msg, _, _ in
                LocalNotify.post(title: "发现趋势上新", body: msg)
                Task { @MainActor in self?.wxPush(msg, mode: .discover_push) }
            })
            runner.start(kind: .discoverPush, stop: { eng.requestStop() }, keepAlive: true) { await eng.run() }
        default:
            // market / price 共用一路 AlertWatchEngine（用 marketPush kind）
            if runner.isRunning(.marketPush) { return }
            let eng = AlertWatchEngine(store: store, onLog: { [weak self] m in
                Task { @MainActor in
                    let sink: TechMode = store.marketWatchEnabled ? .market_push : .price_alert
                    self?.appendLog(m, mode: sink)
                }
            }, onWxPush: { [weak self] msg in
                Task { @MainActor in self?.wxPush(msg, mode: .market_push) }
            })
            runner.start(kind: .marketPush, stop: { eng.requestStop() }, keepAlive: true) { await eng.run() }
        }
    }

    func togglePushFollow(_ hit: CollHit) {
        guard let pt = siteUser?.token else { appendLog("请先登录网站", type: "error", mode: .market_push); return }
        Task {
            do {
                let status = try await api.followToggle(platformToken: pt, groupId: hit.id, groupName: hit.name)
                appendLog(status == "removed" ? "已取消关注 \(hit.name)" : "已关注 \(hit.name)", mode: .market_push)
                await refreshPushWatchConfig(silent: true)
            } catch {
                appendLog("关注失败: \(error.localizedDescription)", type: "error", mode: .market_push)
            }
        }
    }

    func togglePushBlock(groupId: Int64, groupName: String) {
        guard let pt = siteUser?.token else { appendLog("请先登录网站", type: "error", mode: .market_push); return }
        Task {
            do {
                let status = try await api.blockToggle(platformToken: pt, groupId: groupId)
                appendLog(status == "unblocked" ? "已取消屏蔽 \(groupName)" : "已屏蔽 \(groupName)", mode: .market_push)
                await refreshPushWatchConfig(silent: true)
            } catch {
                appendLog("屏蔽失败: \(error.localizedDescription)", type: "error", mode: .market_push)
            }
        }
    }

    func pickPushAlertColl(_ hit: CollHit) {
        pushAlertDraftGid = hit.id
        pushAlertDraftName = hit.name
        pushAlertDraftUp = ""
        pushAlertDraftDown = ""
        pushFollowSearch = ""
        collHits = []
        if let existing = pushAlerts.first(where: { $0.groupId == hit.id }) {
            if let u = existing.alertUp { pushAlertDraftUp = "\(Int(u))" }
            if let d = existing.alertDown { pushAlertDraftDown = "\(Int(d))" }
        }
        appendLog("已选 \(hit.name) · 填写涨/跌预警线后保存", mode: .price_alert)
    }

    func clearPushAlertDraft() {
        pushAlertDraftGid = 0
        pushAlertDraftName = ""
        pushAlertDraftUp = ""
        pushAlertDraftDown = ""
    }

    func savePushAlert() {
        guard let pt = siteUser?.token else { appendLog("请先登录网站", type: "error", mode: .price_alert); return }
        let gid = pushAlertDraftGid
        guard gid > 0 else { appendLog("请先搜索并选择藏品", type: "error", mode: .price_alert); return }
        let up = Double(pushAlertDraftUp) ?? 0
        let down = Double(pushAlertDraftDown) ?? 0
        guard up > 0 || down > 0 else { appendLog("请填写上涨或下跌预警价", type: "error", mode: .price_alert); return }
        Task {
            do {
                try await api.alertSet(platformToken: pt, groupId: gid, groupName: pushAlertDraftName, alertUp: up, alertDown: down)
                appendLog("已设置预警 \(pushAlertDraftName)", mode: .price_alert)
                clearPushAlertDraft()
                await refreshPushWatchConfig(silent: true)
            } catch {
                appendLog("设置失败: \(error.localizedDescription)", type: "error", mode: .price_alert)
            }
        }
    }

    func deletePushAlert(groupId: Int64, name: String) {
        guard let pt = siteUser?.token else { return }
        Task {
            do {
                try await api.alertDelete(platformToken: pt, groupId: groupId)
                appendLog("已删除预警 \(name)", mode: .price_alert)
                await refreshPushWatchConfig(silent: true)
            } catch {
                appendLog("删除失败: \(error.localizedDescription)", type: "error", mode: .price_alert)
            }
        }
    }

    // MARK: - 持仓

    func loadHoldings(reset: Bool) async {
        guard iboxLoggedIn else { return }
        if reset {
            holdingsPage = 1
            holdingsItems = []
            holdingsError = ""
        }
        holdingsLoading = true
        defer { holdingsLoading = false }
        do {
            let page = reset ? 1 : holdingsPage + 1
            let r = try await HoldingsBrowse.page(token: iboxToken, pageNo: page, keyword: holdingsKeyword)
            if reset { holdingsItems = r.items } else { holdingsItems += r.items }
            holdingsPage = r.page
            holdingsHasMore = r.hasMore
            // 异步补价
            let token = iboxToken
            let snapshot = holdingsItems
            Task.detached {
                for (i, g) in snapshot.enumerated() {
                    if g.unit != nil { continue }
                    let u = await HoldingsBrowse.quote(token: token, gid: g.id, floorHint: g.floorHint)
                    await MainActor.run { [weak self] in
                        guard let self, i < self.holdingsItems.count, self.holdingsItems[i].id == g.id else { return }
                        self.holdingsItems[i].unit = u
                    }
                }
            }
        } catch {
            holdingsError = String(error.localizedDescription.prefix(120))
        }
    }
}

private extension Comparable {
    func clamped(to range: ClosedRange<Self>) -> Self {
        min(max(self, range.lowerBound), range.upperBound)
    }
}
