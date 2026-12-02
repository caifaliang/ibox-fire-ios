package com.ibox.fire

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ibox.fire.api.ApiRepository
import com.ibox.fire.api.FollowItem
import com.ibox.fire.api.PresaleItem
import com.ibox.fire.api.PriceAlertItem
import com.ibox.fire.api.QuotaInfo
import com.ibox.fire.api.SynthActivity
import com.ibox.fire.api.SynthChannel
import com.ibox.fire.api.SynthMaterial
import com.ibox.fire.fire.AlertWatchStore
import com.ibox.fire.fire.BackgroundPrefs
import com.ibox.fire.fire.DeviceIdMode
import com.ibox.fire.fire.FireConfig
import com.ibox.fire.fire.FireService
import com.ibox.fire.fire.KeepAliveService
import com.ibox.fire.fire.IboxClient
import com.ibox.fire.fire.LogBus
import com.ibox.fire.fire.RecommendLockConfig
import com.ibox.fire.fire.SegmentSnipeConfig
import com.ibox.fire.fire.SegmentSnipeEngine
import com.ibox.fire.fire.LocalSailAuth
import com.ibox.fire.fire.SmsSender
import com.ibox.fire.fire.SuccessNotifier
import com.ibox.fire.proxy.ProxyPool
import com.ibox.fire.util.BatteryOpt
import com.ibox.fire.util.BjLog
import com.ibox.fire.util.JwtUtil
import com.ibox.fire.util.todayFireAtEpochSec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class UiState {

    // 网站会员
    var siteLoggedIn: Boolean = false
    var platformToken: String = ""
    var siteUser: String = ""
    var isVip: Boolean = false
    var isAdmin: Boolean = false
    var isYearVip: Boolean = false
    var isMonthVip: Boolean = false
    var vipExpiresAt: String = ""
    var siteUserInput: String = ""
    var sitePassInput: String = ""
    var siteLoginLoading: Boolean = false
    var siteLoginErr: String = ""

    // iBox
    var iboxLoggedIn: Boolean = false
    var token: String = ""
    var uid: Long = 0
    var phone: String = ""
    var code: String = ""
    var tokenInput: String = ""
    var smsLoading: Boolean = false
    var loginLoading: Boolean = false
    var loginErr: String = ""
    var smsSent: Boolean = false
    /** local=本机极验弹层；auto=服务端自动过验证后发码；默认自动 */
    var smsCaptchaMode: String = "auto"

    // NewBee
    var nbLoggedIn: Boolean = false
    var nbToken: String = ""
    var nbUid: Long = 0
    var nbMobile: String = ""
    var nbNickname: String = ""
    var nbMobileInput: String = ""
    var nbPassInput: String = ""
    var nbTokenInput: String = ""
    var nbLoginLoading: Boolean = false
    var nbLoginErr: String = ""
    var nbPresaleItems: List<com.ibox.fire.newbee.NbPresaleItem> = emptyList()
    var nbPresaleSelected: com.ibox.fire.newbee.NbPresaleItem? = null
    var nbPresaleRunning: Boolean = false
    var nbPresaleAutoPay: Boolean = true
    var nbPresalePayPwd: String = ""
    // NB 抢合
    var nbSynthItems: List<com.ibox.fire.newbee.NbMergeItem> = emptyList()
    var nbSynthSelected: com.ibox.fire.newbee.NbMergeItem? = null
    var nbSynthMaterials: List<com.ibox.fire.newbee.NbMergeMaterial> = emptyList()
    var nbSynthBfType: Int = 0 // 0限时 1常驻
    var nbSynthSearch: String = ""
    var nbSynthRunning: Boolean = false
    var nbSynthImmediate: Boolean = false
    // NB 捡漏
    var nbSnipeRunning: Boolean = false
    var nbSnipeSearch: String = ""
    var nbSnipeHits: List<com.ibox.fire.api.NbMarketHit> = emptyList()
    var nbSnipePid: Long = 0
    var nbSnipeName: String = ""
    var nbSnipePrice: String = ""
    var nbSnipeQty: String = "1"
    var nbSnipeMode: String = "cross" // fast | batch | cross
    var nbSnipeAutoPay: Boolean = true
    var nbSnipePayPwd: String = ""

    // ibPro
    var ibLoggedIn: Boolean = false
    var ibToken: String = ""
    var ibDeviceId: String = ""
    var ibUid: Long = 0
    var ibNickname: String = ""
    var ibAccountInput: String = ""
    var ibPassInput: String = ""
    var ibTokenInput: String = ""
    var ibLoginLoading: Boolean = false
    var ibLoginErr: String = ""
    var ibPresaleItems: List<com.ibox.fire.ibpro.IbSaleItem> = emptyList()
    var ibPresaleSelected: com.ibox.fire.ibpro.IbSaleItem? = null
    var ibPresaleRunning: Boolean = false
    var ibPresaleAutoPay: Boolean = true
    var ibPresalePayPwd: String = ""
    var ibRoute: String = "direct" // direct | proxy
    var ibSnipeRunning: Boolean = false
    var ibSnipeSearch: String = ""
    var ibSnipeHits: List<com.ibox.fire.ibpro.IbMarketItem> = emptyList()
    var ibSnipeGid: Long = 0
    var ibSnipeName: String = ""
    var ibSnipeGoodsType: Int = 2
    var ibSnipePrice: String = ""
    var ibSnipeQty: String = "1"
    /** 固定 batch；保留字段兼容旧状态 */
    var ibSnipeMode: String = "batch"
    var ibSnipeAutoPay: Boolean = true
    var ibSnipePayPwd: String = ""
    /** 捡漏批量间隔（毫秒），滑条 120–2000 */
    var ibSnipeIntervalMs: Int = 250
    /** 兼容旧 ib_batch 入口（已并入捡漏） */
    var ibBatchRunning: Boolean = false
    var ibBatchPrice: String = ""
    var ibBatchQty: String = "1"
    var ibBatchAutoPay: Boolean = true
    var ibBatchPayPwd: String = ""
    var ibBatchIntervalMs: String = "250"
    /** ibPro 卖求购 */
    var ibSellRunning: Boolean = false
    var ibSellPrice: String = ""
    var ibSellQty: String = "1"
    var ibSellPayPwd: String = ""
    var ibSellTimed: Boolean = false
    var ibSellFireH: Int = 0
    var ibSellFireM: Int = 0
    var ibSellFireS: Int = 0
    /** ibPro 查挂单 */
    var ibQueryRunning: Boolean = false
    var ibQueryDepth: String = "100"

    /** 顶层平台：ibox | newbee | ibpro */
    var appPlatform: String = "ibox"

    var siteBase: String = "https://m.iboxai.top/api"
    var proxyApi: String = ""

    /** 科技页模式：seg_snipe/holdings/announce/buy/batch/sell/synth/presale/sweep/precision/query / profile */
    var techMode: String = "seg_snipe"
    var search: String = ""
    var activities: List<SynthActivity> = emptyList()
    var selected: SynthActivity? = null
    var channels: List<SynthChannel> = emptyList()
    var channelId: Long = 0
    var materials: List<SynthMaterial> = emptyList()
    var checkedAlbums: Set<Long> = emptySet()
    var qty: String = "1"
    /** direct=纯本地 | proxy=本地+易代理（抽 10 并发） */
    var synthRoute: String = "direct"
    var synthAllowBatch: Boolean = true
    /** 0=满额一批 1=每次1 10=每次10 */
    var synthBatchChunk: Int = 0
    var workers: Int = 10
    var fireH: Int = 0
    var fireM: Int = 0
    var fireS: Int = 0
    /** 分模块运行态，互不串台 */
    var synthRunning: Boolean = false
    var presaleRunning: Boolean = false
    var announceRunning: Boolean = false
    var buyRunning: Boolean = false
    var segSnipeRunning: Boolean = false
    var sellRunning: Boolean = false
    var sweepRunning: Boolean = false
    var batchRunning: Boolean = false
    var busyMsg: String = ""
    /** synth / presale / nb_presale / announce / buy / seg_snipe / sell / sweep / batch / "" */
    var activeJob: String = ""

    var synthQuota: QuotaInfo = QuotaInfo(limit = 2, remaining = 2)
    var presaleQuota: QuotaInfo = QuotaInfo(limit = 1, remaining = 1)
    var announceQuota: QuotaInfo = QuotaInfo(limit = 3, remaining = 3)

    var presaleItems: List<PresaleItem> = emptyList()
    var presaleSelected: PresaleItem? = null
    var presaleAutoPay: Boolean = false
    var announceOrderMode: String = "batch"
    var announceMaxPrice: String = ""
    var announceMaxCount: String = "1"

    // 捡漏
    var collSearch: String = ""
    var collHits: List<com.ibox.fire.api.CollHit> = emptyList()
    var collRecentLoading: Boolean = false
    var collRecentHasMore: Boolean = false
    var collSearchMode: String = "query" // query | recent
    var buyGid: Long = 0
    var buyCname: String = ""
    var buyPrice: String = ""
    var buyQty: String = "1"
    var buyMode: String = "cross"
    var buyBatchInterval: String = "6"
    var buyAutoPay: Boolean = false
    var buyPayPwd: String = ""

    // 板块盯盘捡漏
    var segSnipeSegments: List<com.ibox.fire.fire.SegmentInfo> = emptyList()
    var segSnipeSegmentsLoading: Boolean = false
    var segSnipeSegmentId: Int = -1
    var segSnipeSegmentName: String = ""
    var segSnipeIntervalSec: String = "3"
    var segSnipeDropPct: String = "10"
    var segSnipeMaxPrice: String = ""
    var segSnipeQty: String = "1"
    var segSnipeMaxSuccess: String = "1"
    var segSnipeAutoPay: Boolean = false
    var segSnipePayPwd: String = ""
    var segSnipeBatteryOk: Boolean = false
    /** 对齐笔记：后台模式总开关，公告锁/捡漏/盯盘/上下架等共用 */
    var backgroundEnabled: Boolean = false
    /** 本会话是否已关掉「开启后台」提示弹窗 */
    var bgPromptDismissed: Boolean = false

    // 异动推送 / 价格预警（与网站 /follow /alert 同步，本机 30s 扫描；两路开关独立）
    var pushWatchRunning: Boolean = false
    var pushMarketWatchEnabled: Boolean = false
    var pushPriceAlertEnabled: Boolean = false
    var pushAnnounceEnabled: Boolean = false
    var pushDiscoverEnabled: Boolean = false
    var pushWatchLoading: Boolean = false
    // 推荐锁定
    var recommendLockRunning: Boolean = false
    var recommendLockQty: String = "1"
    var recommendLockMaxPrice: String = ""
    var pushWatchWxUid: String = ""
    var pushWatchFollows: List<FollowItem> = emptyList()
    var pushWatchBlocks: List<FollowItem> = emptyList()
    var pushWatchAlerts: List<PriceAlertItem> = emptyList()
    var pushAlertDraftGid: Long = 0
    var pushAlertDraftName: String = ""
    var pushAlertDraftUp: String = ""
    var pushAlertDraftDown: String = ""
    var pushFollowSearch: String = ""

    // 卖求购
    var sellGid: Long = 0
    var sellCname: String = ""
    var sellPrice: String = ""
    var sellQty: String = "1"
    var consignPwd: String = ""
    var sellTimed: Boolean = false
    var sellFireH: Int = 0
    var sellFireM: Int = 0
    var sellFireS: Int = 0

    // 精准射（对齐网站：UUID/翻页选求购单 → 选持仓 → 本地 deal）
    var precisionGid: Long = 0
    var precisionCname: String = ""
    var precisionOrders: List<com.ibox.fire.fire.PrecisionOrder> = emptyList()
    var precisionOrdersTotal: Int = 0
    var precisionOrdersPage: Int = 1
    var precisionOrdersLoading: Boolean = false
    var precisionSelectedOrder: com.ibox.fire.fire.PrecisionOrder? = null
    var precisionHoldings: List<com.ibox.fire.fire.PrecisionHolding> = emptyList()
    var precisionHoldingsLoading: Boolean = false
    var precisionSelectedHoldingId: Long = 0
    var precisionUuid: String = ""
    var precisionUuidLoading: Boolean = false
    var precisionRunning: Boolean = false
    var precisionResult: String = ""

    // 点对点（对齐网站：点选暗号挂单 → 确认卖家 → 仓库勾选 → 只买已选）
    var sweepMarkerSearch: String = ""
    var sweepMarkerHits: List<com.ibox.fire.api.CollHit> = emptyList()
    var sweepMarkerGid: Long = 0
    var sweepMarkerCname: String = ""
    var sweepMarkerOrders: List<com.ibox.fire.fire.SweepMarkerOrder> = emptyList()
    var sweepMarkerSortValues: String = ""
    var sweepMarkerHasMore: Boolean = false
    var sweepMarkerLoading: Boolean = false
    var sweepSeller: com.ibox.fire.fire.SweepSeller? = null
    var sweepSellerConfirm: com.ibox.fire.fire.SweepSeller? = null
    var sweepWhGroups: List<com.ibox.fire.fire.SweepWhGroup> = emptyList()
    var sweepWhItems: List<com.ibox.fire.fire.SweepWhItem> = emptyList()
    var sweepWhPage: Int = 1
    var sweepWhHasMore: Boolean = false
    var sweepWhLoading: Boolean = false
    var sweepSelected: List<com.ibox.fire.fire.SweepSelectedItem> = emptyList()
    var sweepGid: Long = 0
    var sweepCname: String = ""
    var sweepMaxPrice: String = ""
    var sweepQty: String = "1"
    var sweepAutoPay: Boolean = false
    var sweepPayPwd: String = ""
    var sweepAutoSelecting: Boolean = false
    var sweepAutoSelectMsg: String = ""
    var sweepHint: String = ""
    var sweepHelp: Boolean = false

    // 上下架
    var batchGid: Long = 0
    var batchCname: String = ""
    var batchPrice: String = ""
    var batchQty: String = "0"
    var batchAction: String = "list" // list | unlist
    var batchSafe: Boolean = true

    // 查询（求购/挂单）
    var queryGid: Long = 0
    var queryCname: String = ""
    /** purchase | consignment */
    var queryKind: String = "consignment"
    var queryDepth: Int = 1000
    var queryRunning: Boolean = false
    var queryScanned: Int = 0
    var queryApiTotal: Int = 0
    var queryTiers: List<com.ibox.fire.fire.QueryTier> = emptyList()
    var queryProgressMsg: String = ""

    // 成交记录（官方 H5 第四芯片）
    var tradeGid: Long = 0
    var tradeCname: String = ""
    var tradeRecords: List<com.ibox.fire.api.TradeRecordRow> = emptyList()
    var tradeQty24h: String = ""
    var tradeAmount24h: String = ""
    var tradeLastPrice: String = ""
    var tradeUpdatedAt: String = ""
    var tradeSource: String = ""
    var tradePage: Int = 1
    var tradeHasMore: Boolean = false
    var tradeLoading: Boolean = false
    var tradeLoadingMore: Boolean = false
    var tradeErr: String = ""

    // 持仓分组列表（只读）
    var holdingsItems: List<com.ibox.fire.fire.HoldingGroup> = emptyList()
    var holdingsKeyword: String = ""
    var holdingsPage: Int = 0
    var holdingsHasMore: Boolean = false
    var holdingsApiTotal: Int = 0
    var holdingsLoading: Boolean = false
    var holdingsLoadingMore: Boolean = false
    var holdingsError: String = ""
    var holdingsLoadedOnce: Boolean = false
    /** gid → 报价（本地计价） */
    var holdingsQuotes: Map<Long, com.ibox.fire.fire.HoldingQuote> = emptyMap()
    var holdingsMarketValue: Double = 0.0
    /** 上次完整计价成功时的总市值（对比涨跌） */
    var holdingsPrevMarketValue: Double = 0.0
    var holdingsChange: Double? = null
    var holdingsChangePct: Double? = null
    var holdingsPricingActive: Boolean = false
    var holdingsPricedCount: Int = 0
    var holdingsPriceTotal: Int = 0

    /** 应用内更新检测 */
    var updateAvailable: com.ibox.fire.api.AndroidAppVersion? = null
    var updateDialogVisible: Boolean = false
    var updateCheckMsg: String = ""
    /** 成功时系统通知栏提醒（捡漏/公告锁/下单等） */
    var successNotifyEnabled: Boolean = true

    /** 各功能页独立日志（新→旧） */
    var modeLogs: Map<String, List<String>> = emptyMap()

    fun fork(): UiState {
        val n = UiState()
        n.siteLoggedIn = siteLoggedIn
        n.platformToken = platformToken
        n.siteUser = siteUser
        n.isVip = isVip
        n.isAdmin = isAdmin
        n.isYearVip = isYearVip
        n.isMonthVip = isMonthVip
        n.vipExpiresAt = vipExpiresAt
        n.siteUserInput = siteUserInput
        n.sitePassInput = sitePassInput
        n.siteLoginLoading = siteLoginLoading
        n.siteLoginErr = siteLoginErr
        n.iboxLoggedIn = iboxLoggedIn
        n.token = token
        n.uid = uid
        n.phone = phone
        n.code = code
        n.tokenInput = tokenInput
        n.smsLoading = smsLoading
        n.loginLoading = loginLoading
        n.loginErr = loginErr
        n.smsSent = smsSent
        n.smsCaptchaMode = smsCaptchaMode
        n.nbLoggedIn = nbLoggedIn
        n.nbToken = nbToken
        n.nbUid = nbUid
        n.nbMobile = nbMobile
        n.nbNickname = nbNickname
        n.nbMobileInput = nbMobileInput
        n.nbPassInput = nbPassInput
        n.nbTokenInput = nbTokenInput
        n.nbLoginLoading = nbLoginLoading
        n.nbLoginErr = nbLoginErr
        n.nbPresaleItems = nbPresaleItems
        n.nbPresaleSelected = nbPresaleSelected
        n.nbPresaleRunning = nbPresaleRunning
        n.nbPresaleAutoPay = nbPresaleAutoPay
        n.nbPresalePayPwd = nbPresalePayPwd
        n.nbSynthItems = nbSynthItems
        n.nbSynthSelected = nbSynthSelected
        n.nbSynthMaterials = nbSynthMaterials
        n.nbSynthBfType = nbSynthBfType
        n.nbSynthSearch = nbSynthSearch
        n.nbSynthRunning = nbSynthRunning
        n.nbSynthImmediate = nbSynthImmediate
        n.nbSnipeRunning = nbSnipeRunning
        n.nbSnipeSearch = nbSnipeSearch
        n.nbSnipeHits = nbSnipeHits
        n.nbSnipePid = nbSnipePid
        n.nbSnipeName = nbSnipeName
        n.nbSnipePrice = nbSnipePrice
        n.nbSnipeQty = nbSnipeQty
        n.nbSnipeMode = nbSnipeMode
        n.nbSnipeAutoPay = nbSnipeAutoPay
        n.nbSnipePayPwd = nbSnipePayPwd
        n.ibLoggedIn = ibLoggedIn
        n.ibToken = ibToken
        n.ibDeviceId = ibDeviceId
        n.ibUid = ibUid
        n.ibNickname = ibNickname
        n.ibAccountInput = ibAccountInput
        n.ibPassInput = ibPassInput
        n.ibTokenInput = ibTokenInput
        n.ibLoginLoading = ibLoginLoading
        n.ibLoginErr = ibLoginErr
        n.ibPresaleItems = ibPresaleItems
        n.ibPresaleSelected = ibPresaleSelected
        n.ibPresaleRunning = ibPresaleRunning
        n.ibPresaleAutoPay = ibPresaleAutoPay
        n.ibPresalePayPwd = ibPresalePayPwd
        n.ibRoute = ibRoute
        n.ibSnipeRunning = ibSnipeRunning
        n.ibSnipeSearch = ibSnipeSearch
        n.ibSnipeHits = ibSnipeHits
        n.ibSnipeGid = ibSnipeGid
        n.ibSnipeName = ibSnipeName
        n.ibSnipeGoodsType = ibSnipeGoodsType
        n.ibSnipePrice = ibSnipePrice
        n.ibSnipeQty = ibSnipeQty
        n.ibSnipeMode = ibSnipeMode
        n.ibSnipeAutoPay = ibSnipeAutoPay
        n.ibSnipePayPwd = ibSnipePayPwd
        n.ibSnipeIntervalMs = ibSnipeIntervalMs
        n.ibBatchRunning = ibBatchRunning
        n.ibBatchPrice = ibBatchPrice
        n.ibBatchQty = ibBatchQty
        n.ibBatchAutoPay = ibBatchAutoPay
        n.ibBatchPayPwd = ibBatchPayPwd
        n.ibBatchIntervalMs = ibBatchIntervalMs
        n.ibSellRunning = ibSellRunning
        n.ibSellPrice = ibSellPrice
        n.ibSellQty = ibSellQty
        n.ibSellPayPwd = ibSellPayPwd
        n.ibSellTimed = ibSellTimed
        n.ibSellFireH = ibSellFireH
        n.ibSellFireM = ibSellFireM
        n.ibSellFireS = ibSellFireS
        n.ibQueryRunning = ibQueryRunning
        n.ibQueryDepth = ibQueryDepth
        n.appPlatform = appPlatform
        n.siteBase = siteBase
        n.proxyApi = proxyApi
        n.techMode = techMode
        n.search = search
        n.activities = activities
        n.selected = selected
        n.channels = channels
        n.channelId = channelId
        n.materials = materials
        n.checkedAlbums = checkedAlbums
        n.qty = qty
        n.synthRoute = synthRoute
        n.synthAllowBatch = synthAllowBatch
        n.synthBatchChunk = synthBatchChunk
        n.workers = workers
        n.fireH = fireH
        n.fireM = fireM
        n.fireS = fireS
        n.synthRunning = synthRunning
        n.presaleRunning = presaleRunning
        n.announceRunning = announceRunning
        n.buyRunning = buyRunning
        n.segSnipeRunning = segSnipeRunning
        n.sellRunning = sellRunning
        n.sweepRunning = sweepRunning
        n.batchRunning = batchRunning
        n.busyMsg = busyMsg
        n.activeJob = activeJob
        n.synthQuota = synthQuota
        n.presaleQuota = presaleQuota
        n.announceQuota = announceQuota
        n.presaleItems = presaleItems
        n.presaleSelected = presaleSelected
        n.presaleAutoPay = presaleAutoPay
        n.announceOrderMode = announceOrderMode
        n.announceMaxPrice = announceMaxPrice
        n.announceMaxCount = announceMaxCount
        n.collSearch = collSearch
        n.collHits = collHits
        n.collRecentLoading = collRecentLoading
        n.collRecentHasMore = collRecentHasMore
        n.collSearchMode = collSearchMode
        n.buyGid = buyGid
        n.buyCname = buyCname
        n.buyPrice = buyPrice
        n.buyQty = buyQty
        n.buyMode = buyMode
        n.buyBatchInterval = buyBatchInterval
        n.buyAutoPay = buyAutoPay
        n.buyPayPwd = buyPayPwd
        n.segSnipeSegments = segSnipeSegments
        n.segSnipeSegmentsLoading = segSnipeSegmentsLoading
        n.segSnipeSegmentId = segSnipeSegmentId
        n.segSnipeSegmentName = segSnipeSegmentName
        n.segSnipeIntervalSec = segSnipeIntervalSec
        n.segSnipeDropPct = segSnipeDropPct
        n.segSnipeMaxPrice = segSnipeMaxPrice
        n.segSnipeQty = segSnipeQty
        n.segSnipeMaxSuccess = segSnipeMaxSuccess
        n.segSnipeAutoPay = segSnipeAutoPay
        n.segSnipePayPwd = segSnipePayPwd
        n.segSnipeBatteryOk = segSnipeBatteryOk
        n.backgroundEnabled = backgroundEnabled
        n.bgPromptDismissed = bgPromptDismissed
        n.pushWatchRunning = pushWatchRunning
        n.pushMarketWatchEnabled = pushMarketWatchEnabled
        n.pushPriceAlertEnabled = pushPriceAlertEnabled
        n.pushAnnounceEnabled = pushAnnounceEnabled
        n.pushDiscoverEnabled = pushDiscoverEnabled
        n.pushWatchLoading = pushWatchLoading
        n.recommendLockRunning = recommendLockRunning
        n.recommendLockQty = recommendLockQty
        n.recommendLockMaxPrice = recommendLockMaxPrice
        n.pushWatchWxUid = pushWatchWxUid
        n.pushWatchFollows = pushWatchFollows
        n.pushWatchBlocks = pushWatchBlocks
        n.pushWatchAlerts = pushWatchAlerts
        n.pushAlertDraftGid = pushAlertDraftGid
        n.pushAlertDraftName = pushAlertDraftName
        n.pushAlertDraftUp = pushAlertDraftUp
        n.pushAlertDraftDown = pushAlertDraftDown
        n.pushFollowSearch = pushFollowSearch
        n.sellGid = sellGid
        n.sellCname = sellCname
        n.sellPrice = sellPrice
        n.sellQty = sellQty
        n.consignPwd = consignPwd
        n.sellTimed = sellTimed
        n.sellFireH = sellFireH
        n.sellFireM = sellFireM
        n.sellFireS = sellFireS
        n.precisionGid = precisionGid
        n.precisionCname = precisionCname
        n.precisionOrders = precisionOrders
        n.precisionOrdersTotal = precisionOrdersTotal
        n.precisionOrdersPage = precisionOrdersPage
        n.precisionOrdersLoading = precisionOrdersLoading
        n.precisionSelectedOrder = precisionSelectedOrder
        n.precisionHoldings = precisionHoldings
        n.precisionHoldingsLoading = precisionHoldingsLoading
        n.precisionSelectedHoldingId = precisionSelectedHoldingId
        n.precisionUuid = precisionUuid
        n.precisionUuidLoading = precisionUuidLoading
        n.precisionRunning = precisionRunning
        n.precisionResult = precisionResult
        n.sweepMarkerSearch = sweepMarkerSearch
        n.sweepMarkerHits = sweepMarkerHits
        n.sweepMarkerGid = sweepMarkerGid
        n.sweepMarkerCname = sweepMarkerCname
        n.sweepMarkerOrders = sweepMarkerOrders
        n.sweepMarkerSortValues = sweepMarkerSortValues
        n.sweepMarkerHasMore = sweepMarkerHasMore
        n.sweepMarkerLoading = sweepMarkerLoading
        n.sweepSeller = sweepSeller
        n.sweepSellerConfirm = sweepSellerConfirm
        n.sweepWhGroups = sweepWhGroups
        n.sweepWhItems = sweepWhItems
        n.sweepWhPage = sweepWhPage
        n.sweepWhHasMore = sweepWhHasMore
        n.sweepWhLoading = sweepWhLoading
        n.sweepSelected = sweepSelected
        n.sweepGid = sweepGid
        n.sweepCname = sweepCname
        n.sweepMaxPrice = sweepMaxPrice
        n.sweepQty = sweepQty
        n.sweepAutoPay = sweepAutoPay
        n.sweepPayPwd = sweepPayPwd
        n.sweepAutoSelecting = sweepAutoSelecting
        n.sweepAutoSelectMsg = sweepAutoSelectMsg
        n.sweepHint = sweepHint
        n.sweepHelp = sweepHelp
        n.batchGid = batchGid
        n.batchCname = batchCname
        n.batchPrice = batchPrice
        n.batchQty = batchQty
        n.batchAction = batchAction
        n.batchSafe = batchSafe
        n.queryGid = queryGid
        n.queryCname = queryCname
        n.queryKind = queryKind
        n.queryDepth = queryDepth
        n.queryRunning = queryRunning
        n.queryScanned = queryScanned
        n.queryApiTotal = queryApiTotal
        n.queryTiers = queryTiers
        n.queryProgressMsg = queryProgressMsg
        n.tradeGid = tradeGid
        n.tradeCname = tradeCname
        n.tradeRecords = tradeRecords
        n.tradeQty24h = tradeQty24h
        n.tradeAmount24h = tradeAmount24h
        n.tradeLastPrice = tradeLastPrice
        n.tradeUpdatedAt = tradeUpdatedAt
        n.tradeSource = tradeSource
        n.tradePage = tradePage
        n.tradeHasMore = tradeHasMore
        n.tradeLoading = tradeLoading
        n.tradeLoadingMore = tradeLoadingMore
        n.tradeErr = tradeErr
        n.holdingsItems = holdingsItems
        n.holdingsKeyword = holdingsKeyword
        n.holdingsPage = holdingsPage
        n.holdingsHasMore = holdingsHasMore
        n.holdingsApiTotal = holdingsApiTotal
        n.holdingsLoading = holdingsLoading
        n.holdingsLoadingMore = holdingsLoadingMore
        n.holdingsError = holdingsError
        n.holdingsLoadedOnce = holdingsLoadedOnce
        n.holdingsQuotes = holdingsQuotes
        n.holdingsMarketValue = holdingsMarketValue
        n.holdingsPrevMarketValue = holdingsPrevMarketValue
        n.holdingsChange = holdingsChange
        n.holdingsChangePct = holdingsChangePct
        n.holdingsPricingActive = holdingsPricingActive
        n.holdingsPricedCount = holdingsPricedCount
        n.holdingsPriceTotal = holdingsPriceTotal
        n.updateAvailable = updateAvailable
        n.updateDialogVisible = updateDialogVisible
        n.updateCheckMsg = updateCheckMsg
        n.successNotifyEnabled = successNotifyEnabled
        n.modeLogs = modeLogs
        return n
    }
}

private const val KEY_LOGIN_DEVICE = "ibox.login.deviceId"
private const val KEY_SMS_CAPTCHA_MODE = "ibox.sms.captcha_mode"

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("ibox_fire", Context.MODE_PRIVATE)
    private val api = ApiRepository(prefs.getString("site_base", "https://m.iboxai.top/api")!!)

    /** 爬仓等 UI 直调站点/代拉 API */
    fun apiRepo(): ApiRepository = api

    /** 与网站一样：短信和验证码登录共用，极验模型不放进 App。 */
    private fun loginDeviceId(): String {
        val saved = prefs.getString(KEY_LOGIN_DEVICE, "").orEmpty()
        if (saved.length >= 8) return saved
        val id = "dev_" + java.util.UUID.randomUUID().toString().replace("-", "")
        prefs.edit().putString(KEY_LOGIN_DEVICE, id).apply()
        return id
    }

    /** 官方 H5 注入用 DEVICE-ID（与短信登录同值） */
    fun currentLoginDeviceId(): String = loginDeviceId()

    private fun initialProxyApi(): String {
        val saved = prefs.getString("proxy_api", "")!!.trim()
        val resolved = ProxyPool.effectiveExtractUrl(saved)
        // 空配置或旧默认订单 → 写入新默认链接
        if (saved != resolved) {
            prefs.edit().putString("proxy_api", resolved).apply()
        }
        return resolved
    }

    private val _state = MutableStateFlow(
        UiState().apply {
            siteBase = (prefs.getString("site_base", "https://m.iboxai.top/api") ?: "https://m.iboxai.top/api")
                .replace("ai.iboxai.top", "m.iboxai.top")
            proxyApi = initialProxyApi()
            workers = prefs.getInt("workers", 10)
            synthRoute = prefs.getString("synth_route", "direct")!!.ifBlank { "direct" }
            synthAllowBatch = prefs.getBoolean("synth_allow_batch", true)
            synthBatchChunk = prefs.getInt(
                "synth_batch_chunk",
                if (prefs.getBoolean("synth_allow_batch", true)) 0 else 1,
            )
            smsCaptchaMode =
                if (prefs.getString(KEY_SMS_CAPTCHA_MODE, "auto") == "local") "local" else "auto"
            platformToken = prefs.getString("platform_token", "")!!
            siteUser = prefs.getString("site_user", "")!!
            isVip = prefs.getBoolean("is_vip", false)
            isAdmin = prefs.getBoolean("is_admin", false)
            isYearVip = prefs.getBoolean("is_year_vip", false)
            isMonthVip = prefs.getBoolean("is_month_vip", false)
            siteLoggedIn = prefs.getString("platform_token", "")!!.isNotBlank()
        }.let { base ->
            var s = base
            loadIboxSession()?.let { (token, uid, phone) ->
                s = s.fork().apply {
                    iboxLoggedIn = true
                    this.token = token
                    this.uid = uid
                    this.phone = phone
                }
            }
            loadNbSession()?.let { (token, uid, mobile, nick) ->
                s = s.fork().apply {
                    nbLoggedIn = true
                    nbToken = token
                    nbUid = uid
                    nbMobile = mobile
                    nbNickname = nick
                }
            }
            loadIbSession()?.let { (token, deviceId, uid, nick) ->
                s = s.fork().apply {
                    ibLoggedIn = true
                    ibToken = token
                    ibDeviceId = deviceId
                    ibUid = uid
                    ibNickname = nick
                    ibRoute = prefs.getString("ib_route", "direct")!!.ifBlank { "direct" }
                }
            }
            val plat = prefs.getString("app_platform", "ibox")!!.let {
                when (it) {
                    "newbee" -> "newbee"
                    "ibpro" -> "ibpro"
                    else -> "ibox"
                }
            }
            val bg = BackgroundPrefs.get(getApplication())
            val aw = AlertWatchStore.get(getApplication())
            val segRunning = KeepAliveService.engineRunning || (bg.enabled && bg.segSnipeActive)
            val pushRunning = KeepAliveService.alertWatchRunning || (bg.enabled && aw.anyWatchEnabled)
            s = s.fork().apply {
                    appPlatform = plat
                    techMode = when {
                    segRunning -> "seg_snipe"
                    pushRunning && aw.marketWatchEnabled -> "market_push"
                    pushRunning && aw.priceAlertWatchEnabled -> "price_alert"
                    plat == "newbee" -> "nb_presale"
                    plat == "ibpro" -> "ib_presale"
                    else -> "seg_snipe"
                }
                    successNotifyEnabled = prefs.getBoolean("success_notify", true)
                    holdingsPrevMarketValue = runCatching {
                    prefs.getFloat("holdings_prev_mv", 0f).toDouble()
                }.getOrDefault(0.0)
                    backgroundEnabled = bg.enabled
                    segSnipeRunning = segRunning
                    pushWatchRunning = pushRunning
                    pushMarketWatchEnabled = aw.marketWatchEnabled
                    pushPriceAlertEnabled = aw.priceAlertWatchEnabled
                    pushAnnounceEnabled = aw.announcePushEnabled
                    pushDiscoverEnabled = aw.discoverPushEnabled
                    pushWatchWxUid = aw.wxpusherUid
                    pushWatchFollows = aw.loadFollows()
                    pushWatchBlocks = aw.loadBlocks()
                    pushWatchAlerts = aw.loadAlerts()
                    activeJob = when {
                    segRunning -> "seg_snipe"
                    pushRunning -> "push_watch"
                    else -> ""
                }
                }
            // 恢复上次保存的板块配置到 UI
            bg.loadSegSnipeConfig()?.let { cfg ->
                s = s.fork().apply {
                    segSnipeSegmentId = cfg.segmentId
                    segSnipeSegmentName = cfg.segmentName
                    segSnipeIntervalSec = (cfg.intervalMs / 1000.0).let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() }
                    segSnipeDropPct = cfg.dropPercent.toString()
                    segSnipeMaxPrice = cfg.maxBuyPrice?.toString().orEmpty()
                    segSnipeQty = cfg.quantity.toString()
                    segSnipeMaxSuccess = cfg.maxSuccess.toString()
                    segSnipeAutoPay = cfg.autoPay
                }
            }
            s
        }
    )
    val state = _state.asStateFlow()

    /** Tab 切换后的额度刷新：延后+节流，避免拖慢首帧 */
    private var tabRefreshJob: kotlinx.coroutines.Job? = null
    private var lastTabRefreshAt = 0L
    private var queryJob: kotlinx.coroutines.Job? = null
    private var queryEngine: com.ibox.fire.fire.QueryEngine? = null
    private var sweepAutoSelectJob: kotlinx.coroutines.Job? = null
    private var sweepAutoSelectGen = 0
    private var sweepMarkerLoadJob: kotlinx.coroutines.Job? = null
    private var holdingsLoadJob: kotlinx.coroutines.Job? = null
    private var holdingsSearchJob: kotlinx.coroutines.Job? = null
    private var holdingsPriceJob: kotlinx.coroutines.Job? = null
    @Volatile private var holdingsPriceStop = false

    private val logListener: (String, String) -> Unit = { line, kind ->
        val stamped = BjLog.stamp(line)
        viewModelScope.launch(Dispatchers.Main.immediate) {
            val sink = kind.ifBlank { _state.value.activeJob }.ifBlank { _state.value.techMode }
            appendLogLine(stamped, sink)
        }
    }
    private val doneListener: (String, Int) -> Unit = { kind, _ ->
        viewModelScope.launch(Dispatchers.Main.immediate) {
            _state.update { s ->
                when (kind) {
                    "synth" -> s.fork().apply { synthRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "synth") "" else s.activeJob }
                    "presale" -> s.fork().apply { presaleRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "presale") "" else s.activeJob }
                    "nb_presale" -> s.fork().apply { nbPresaleRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "nb_presale") "" else s.activeJob }
                    "nb_synth" -> s.fork().apply { nbSynthRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "nb_synth") "" else s.activeJob }
                    "nb_snipe" -> s.fork().apply { nbSnipeRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "nb_snipe") "" else s.activeJob }
                    "ib_presale" -> s.fork().apply { ibPresaleRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "ib_presale") "" else s.activeJob }
                    "ib_snipe" -> s.fork().apply { ibSnipeRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "ib_snipe") "" else s.activeJob }
                    "ib_batch" -> s.fork().apply { ibBatchRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "ib_batch") "" else s.activeJob }
                    "ib_sell" -> s.fork().apply { ibSellRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "ib_sell") "" else s.activeJob }
                    "ib_query" -> s.fork().apply { ibQueryRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "ib_query") "" else s.activeJob }
                    "announce" -> s.fork().apply { announceRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "announce") "" else s.activeJob }
                    "recommend_lock" -> s.fork().apply { recommendLockRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "recommend_lock") "" else s.activeJob }
                    "buy" -> s.fork().apply { buyRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "buy") "" else s.activeJob }
                    "seg_snipe" -> s.fork().apply {
                    segSnipeRunning = false
                    busyMsg = ""
                    activeJob = if (s.activeJob == "seg_snipe") "" else s.activeJob
                    backgroundEnabled = BackgroundPrefs.get(getApplication()).enabled
                }
                    "push_watch" -> {
                        val aw = AlertWatchStore.get(getApplication())
                        s.fork().apply {
                    pushWatchRunning = KeepAliveService.alertWatchRunning || aw.anyWatchEnabled
                    pushMarketWatchEnabled = aw.marketWatchEnabled
                    pushPriceAlertEnabled = aw.priceAlertWatchEnabled
                    pushAnnounceEnabled = aw.announcePushEnabled
                    pushDiscoverEnabled = aw.discoverPushEnabled
                    busyMsg = ""
                    activeJob = if (s.activeJob == "push_watch") "" else s.activeJob
                    backgroundEnabled = BackgroundPrefs.get(getApplication()).enabled
                }
                    }
                    "sell" -> s.fork().apply { sellRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "sell") "" else s.activeJob }
                    "sweep" -> s.fork().apply { sweepRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "sweep") "" else s.activeJob }
                    "batch" -> s.fork().apply { batchRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "batch") "" else s.activeJob }
                    "query" -> s.fork().apply { queryRunning = false; busyMsg = ""; activeJob = if (s.activeJob == "query") "" else s.activeJob }
                    else -> s.fork().apply {
                    synthRunning = false
                    presaleRunning = false
                    nbPresaleRunning = false
                    nbSynthRunning = false
                    nbSnipeRunning = false
                    ibPresaleRunning = false
                    ibSnipeRunning = false
                    ibBatchRunning = false
                    ibSellRunning = false
                    ibQueryRunning = false
                    announceRunning = false
                    buyRunning = false
                    segSnipeRunning = false
                    pushWatchRunning = false
                    recommendLockRunning = false
                    sellRunning = false
                    sweepRunning = false
                    batchRunning = false
                    queryRunning = false
                    busyMsg = ""
                    activeJob = ""
                }
                }
            }
        }
    }

    private val authLostListener: () -> Unit = {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            // 不自动踢出登录页（403/网络误判会闪回）；只提示，用户可自行「我的」里重登
            if (_state.value.loginLoading) return@launch
            pushLog("鉴权异常，请到「我的」检查/重新登录 iBox", _state.value.techMode.ifBlank { "batch" })
        }
    }

    init {
        LogBus.add(logListener)
        LogBus.addDone(doneListener)
        LogBus.addAuthLost(authLostListener)
        LocalSailAuth.configureFromSiteBase(
            prefs.getString("site_base", "https://m.iboxai.top/api") ?: "https://m.iboxai.top/api",
        )
        ensureFastIndex()
        SuccessNotifier.onPaySuccess = { title, body, _kind ->
            viewModelScope.launch(Dispatchers.IO) {
                val s = _state.value
                val pt = s.platformToken.trim()
                val uid = s.pushWatchWxUid.trim()
                    .ifBlank { AlertWatchStore.get(getApplication()).wxpusherUid.trim() }
                if (pt.isBlank() && uid.isBlank()) {
                    withContext(Dispatchers.Main.immediate) {
                        pushLog("微信推送跳过：未绑定 WxPusher / 未登录站点", "push_watch")
                    }
                    return@launch
                }
                val payUrl = Regex("""https?://[^\s\u3000\]\)\",'。、]+""")
                    .find(body)
                    ?.value
                    ?.trimEnd(')', ']', ',', '.', '。', '、', '"', '\'')
                    ?.takeIf { it.startsWith("http") }
                    .orEmpty()
                val content = "[$title] $body".take(200)
                val action = when {
                    title.contains("支付成功") || title.contains("下单成功") ||
                        title.contains("待支付") || title.contains("捡漏成功") -> "buy"
                    else -> "alert"
                }
                api.pushAlert(pt, content, uid, payLink = payUrl, action = action)
                    .onSuccess {
                        withContext(Dispatchers.Main.immediate) {
                            pushLog("已推送到微信", _kind.ifBlank { "push_watch" })
                        }
                    }
                    .onFailure { e ->
                        withContext(Dispatchers.Main.immediate) {
                            pushLog(
                                "下单/支付微信推送失败: ${e.message?.take(60) ?: "error"}",
                                "push_watch",
                            )
                        }
                    }
            }
        }
        syncAlertWatchCredentials()
        if (_state.value.siteLoggedIn) {
            refreshSiteMe()
            syncUserProxyFromSite()
            refreshAllQuotas()
            refreshPushWatchConfig(silent = true)
        }
        if (_state.value.iboxLoggedIn) {
            refreshActivities("")
            if (_state.value.siteLoggedIn) refreshPresaleList(silent = true)
        }
        if (_state.value.nbLoggedIn) {
            refreshNbPresaleList(silent = true)
        }
        // 启动后延迟检测更新，不挡首屏
        viewModelScope.launch {
            delay(1500)
            checkAppUpdate(silent = true)
        }
    }

    /** 从本地恢复 iBox 登录（进程被杀 / 冷启动后仍保持登录） */
    private fun loadIboxSession(): Triple<String, Long, String>? {
        val raw = prefs.getString(PREF_IBOX_TOKEN, "").orEmpty()
        val token = JwtUtil.normalize(raw)
        if (token.isBlank()) {
            if (raw.isNotBlank()) clearIboxSessionPrefs()
            return null
        }
        if (JwtUtil.isExpired(token)) {
            clearIboxSessionPrefs()
            return null
        }
        val uid = prefs.getLong(PREF_IBOX_UID, 0L).takeIf { it > 0 }
            ?: JwtUtil.uid(token)
            ?: return null
        val phone = prefs.getString(PREF_IBOX_PHONE, "").orEmpty()
        // 旧版 prefs 可能存了带换行的 token，恢复后写回干净值
        if (token != raw.trim()) {
            prefs.edit().putString(PREF_IBOX_TOKEN, token).apply()
        }
        return Triple(token, uid, phone)
    }

    private fun persistIboxSession() {
        val s = _state.value
        if (!s.iboxLoggedIn || s.token.isBlank()) {
            clearIboxSessionPrefs()
            return
        }
        prefs.edit()
            .putString(PREF_IBOX_TOKEN, JwtUtil.normalize(s.token))
            .putLong(PREF_IBOX_UID, s.uid)
            .putString(PREF_IBOX_PHONE, s.phone.filter { !it.isWhitespace() })
            .apply()
    }

    private fun clearIboxSessionPrefs() {
        prefs.edit()
            .remove(PREF_IBOX_TOKEN)
            .remove(PREF_IBOX_UID)
            .remove(PREF_IBOX_PHONE)
            .apply()
    }

    private fun loadNbSession(): Quadruple? {
        val token = prefs.getString(PREF_NB_TOKEN, "").orEmpty().trim()
        if (token.isBlank()) return null
        val uid = prefs.getLong(PREF_NB_UID, 0L)
        val mobile = prefs.getString(PREF_NB_MOBILE, "").orEmpty()
        val nick = prefs.getString(PREF_NB_NICK, "").orEmpty()
        return Quadruple(token, uid, mobile, nick)
    }

    private data class Quadruple(val token: String, val uid: Long, val mobile: String, val nick: String)

    private fun persistNbSession() {
        val s = _state.value
        if (!s.nbLoggedIn || s.nbToken.isBlank()) {
            clearNbSessionPrefs()
            return
        }
        prefs.edit()
            .putString(PREF_NB_TOKEN, s.nbToken.trim())
            .putLong(PREF_NB_UID, s.nbUid)
            .putString(PREF_NB_MOBILE, s.nbMobile)
            .putString(PREF_NB_NICK, s.nbNickname)
            .apply()
    }

    private fun clearNbSessionPrefs() {
        prefs.edit()
            .remove(PREF_NB_TOKEN)
            .remove(PREF_NB_UID)
            .remove(PREF_NB_MOBILE)
            .remove(PREF_NB_NICK)
            .apply()
    }

    private data class IbSession(val token: String, val deviceId: String, val uid: Long, val nick: String)

    private fun loadIbSession(): IbSession? {
        val token = prefs.getString(PREF_IB_TOKEN, "").orEmpty().trim()
        if (token.isBlank()) return null
        val deviceId = prefs.getString(PREF_IB_DEVICE, "").orEmpty().ifBlank {
            com.ibox.fire.ibpro.IbproClient.stableDeviceId("ibpro")
        }
        val uid = prefs.getLong(PREF_IB_UID, 0L)
        val nick = prefs.getString(PREF_IB_NICK, "").orEmpty()
        return IbSession(token, deviceId, uid, nick)
    }

    private fun persistIbSession() {
        val s = _state.value
        if (!s.ibLoggedIn || s.ibToken.isBlank()) {
            clearIbSessionPrefs()
            return
        }
        prefs.edit()
            .putString(PREF_IB_TOKEN, s.ibToken.trim())
            .putString(PREF_IB_DEVICE, s.ibDeviceId.trim().ifBlank {
                com.ibox.fire.ibpro.IbproClient.stableDeviceId(s.ibToken)
            })
            .putLong(PREF_IB_UID, s.ibUid)
            .putString(PREF_IB_NICK, s.ibNickname)
            .putString("ib_route", s.ibRoute.ifBlank { "direct" })
            .apply()
    }

    private fun clearIbSessionPrefs() {
        prefs.edit()
            .remove(PREF_IB_TOKEN)
            .remove(PREF_IB_DEVICE)
            .remove(PREF_IB_UID)
            .remove(PREF_IB_NICK)
            .apply()
    }

    /** token 失效 / 未登录：清会话并回到登录卡（功能页用 ibLoggedIn 判断） */
    private fun markIbAuthExpired(reason: String = "登录已失效，请重新登录", logMode: String? = null) {
        clearIbSessionPrefs()
        val tip = reason.ifBlank { "登录已失效，请重新登录" }
        val mode = logMode ?: _state.value.techMode.ifBlank { "ib_presale" }
        _state.update {
            it.fork().apply {
                    ibLoggedIn = false
                    ibToken = ""
                    ibUid = 0
                    ibNickname = ""
                    ibLoginErr = tip
                    ibPresaleItems = emptyList()
                    ibPresaleSelected = null
                    ibPresaleRunning = false
                    ibSnipeRunning = false
                    ibBatchRunning = false
                    ibSellRunning = false
                    ibQueryRunning = false
                    ibSnipeGid = 0
                    ibSnipeName = ""
                    ibSnipeHits = emptyList()
                    ibSnipeSearch = ""
                }
        }
        pushLog(tip, mode)
    }

    private fun isIbAuthMessage(msg: String?): Boolean {
        val t = (msg ?: "").trim()
        if (t.isEmpty()) return false
        if (t.contains("请登录") || t.contains("请登陆") || t.contains("未登录") ||
            t.contains("登录失效") || t.contains("登陆失效") ||
            t.contains("请先登录") || t.contains("请先登陆")
        ) return true
        return t.contains("token", ignoreCase = true) &&
            (t.contains("过期") || t.contains("无效") || t.contains("失效"))
    }

    private fun ensureIbDeviceId(): String {
        val cur = _state.value.ibDeviceId.trim()
        if (cur.isNotBlank()) return cur
        val id = com.ibox.fire.ibpro.IbproClient.stableDeviceId(
            _state.value.ibToken.ifBlank { "ibpro-${System.currentTimeMillis()}" },
        )
        _state.update { it.fork().apply { ibDeviceId = id } }
        return id
    }

    private fun proxyExtractUrl(custom: String = _state.value.proxyApi): String =
        ProxyPool.effectiveExtractUrl(custom)

    private fun syncUserProxyFromSite() {
        val pt = _state.value.platformToken
        if (pt.isBlank()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { api.fetchUserProxy(pt) }
                .onSuccess { url ->
                    if (url.isNotBlank()) {
                        _state.update { it.fork().apply { proxyApi = url } }
                        persist()
                    }
                }
        }
    }

    override fun onCleared() {
        LogBus.remove(logListener)
        LogBus.removeDone(doneListener)
        LogBus.removeAuthLost(authLostListener)
        if (SuccessNotifier.onPaySuccess != null) {
            SuccessNotifier.onPaySuccess = null
        }
        super.onCleared()
    }

    fun update(block: UiState.() -> Unit) {
        _state.update { it.fork().apply(block) }
    }

    fun localVersionCode(): Int {
        return try {
            val pm = getApplication<Application>().packageManager
            val pkg = getApplication<Application>().packageName
            val info = pm.getPackageInfo(pkg, 0)
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else @Suppress("DEPRECATION") info.versionCode
        } catch (_: Exception) {
            0
        }
    }

    fun localVersionName(): String {
        return try {
            getApplication<Application>().packageManager
                .getPackageInfo(getApplication<Application>().packageName, 0)
                .versionName ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /** silent=true：仅有新版时弹窗；false：手动检查，无新版也提示。 */
    fun checkAppUpdate(silent: Boolean = true) {
        viewModelScope.launch {
            val local = localVersionCode()
            // #region agent log
            try {
                val payload = org.json.JSONObject()
                    .put("sessionId", "26f3fa")
                    .put("hypothesisId", "E")
                    .put("location", "AppViewModel.kt:checkAppUpdate")
                    .put("message", "check_start")
                    .put(
                        "data",
                        org.json.JSONObject()
                            .put("silent", silent)
                            .put("local", local)
                            .put("siteBase", _state.value.siteBase),
                    )
                    .put("timestamp", System.currentTimeMillis())
                    .put("runId", "pre-fix")
                android.util.Log.e("AGENT_DEBUG", payload.toString())
                val dir = getApplication<Application>().getExternalFilesDir(null)
                if (dir != null) {
                    java.io.File(dir, "debug-26f3fa.log").appendText(payload.toString() + "\n")
                }
            } catch (_: Exception) {
            }
            // #endregion
            val remote = withContext(Dispatchers.IO) {
                runCatching { api.fetchAndroidVersion() }.getOrNull()
            }
            // #region agent log
            try {
                val payload = org.json.JSONObject()
                    .put("sessionId", "26f3fa")
                    .put("hypothesisId", "A")
                    .put("location", "AppViewModel.kt:checkAppUpdate")
                    .put("message", "check_result")
                    .put(
                        "data",
                        org.json.JSONObject()
                            .put("remoteNull", remote == null)
                            .put("remoteCode", remote?.versionCode ?: -1)
                            .put("local", local),
                    )
                    .put("timestamp", System.currentTimeMillis())
                    .put("runId", "pre-fix")
                android.util.Log.e("AGENT_DEBUG", payload.toString())
                val dir = getApplication<Application>().getExternalFilesDir(null)
                if (dir != null) {
                    java.io.File(dir, "debug-26f3fa.log").appendText(payload.toString() + "\n")
                }
            } catch (_: Exception) {
            }
            // #endregion
            if (remote == null) {
                if (!silent) {
                    _state.update { it.fork().apply { updateCheckMsg = "检查失败，请稍后重试" } }
                }
                return@launch
            }
            if (remote.versionCode > local) {
                _state.update {
                    it.fork().apply {
                    updateAvailable = remote
                    updateDialogVisible = true
                    updateCheckMsg = "发现新版本 ${remote.versionName}"
                }
                }
            } else {
                _state.update {
                    it.fork().apply {
                    updateAvailable = null
                    updateDialogVisible = false
                    updateCheckMsg = if (silent) "" else "已是最新版 ${localVersionName()} ($local)"
                }
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        _state.update { it.fork().apply { updateDialogVisible = false } }
    }

    fun clearUpdateCheckMsg() {
        _state.update { it.fork().apply { updateCheckMsg = "" } }
    }

    fun setSuccessNotifyEnabled(on: Boolean) {
        SuccessNotifier.setEnabled(getApplication(), on)
        _state.update { it.fork().apply { successNotifyEnabled = on } }
    }

    fun persist() {
        val s = _state.value
        prefs.edit()
            .putString("site_base", s.siteBase)
            .putString("proxy_api", s.proxyApi)
            .putInt("workers", s.workers)
            .putString("synth_route", s.synthRoute)
            .putString("ib_route", s.ibRoute.ifBlank { "direct" })
            .putBoolean("synth_allow_batch", s.synthAllowBatch)
            .putInt("synth_batch_chunk", s.synthBatchChunk)
            .putString("platform_token", s.platformToken)
            .putString("site_user", s.siteUser)
            .putBoolean("is_vip", s.isVip)
            .putBoolean("is_admin", s.isAdmin)
            .putBoolean("is_year_vip", s.isYearVip)
            .putBoolean("is_month_vip", s.isMonthVip)
            .apply()
        api.siteBase = s.siteBase
        LocalSailAuth.configureFromSiteBase(s.siteBase)
    }

    fun setAppPlatform(platform: String) {
        val p = when (platform) {
            "newbee" -> "newbee"
            "ibpro" -> "ibpro"
            else -> "ibox"
        }
        val s = _state.value
        if (s.appPlatform == p) return
        val nextMode = when (p) {
            "newbee" -> if (s.techMode.startsWith("nb_")) s.techMode else "nb_presale"
            "ibpro" -> if (s.techMode.startsWith("ib_")) s.techMode else "ib_presale"
            else -> when {
                s.techMode.startsWith("nb_") || s.techMode.startsWith("ib_") -> "seg_snipe"
                else -> s.techMode.ifBlank { "seg_snipe" }
            }
        }
        prefs.edit().putString("app_platform", p).apply()
        val keepProfile = s.techMode == "profile"
        _state.update {
            it.fork().apply {
                appPlatform = p
                techMode = if (keepProfile) "profile" else nextMode
            }
        }
        if (p == "newbee" && nextMode == "nb_presale" && _state.value.nbLoggedIn) {
            refreshNbPresaleList(silent = true)
        }
        if (p == "ibpro" && nextMode == "ib_presale" && _state.value.ibLoggedIn) {
            refreshIbPresaleList(silent = true)
        }
    }

    fun setTechMode(mode: String) {
        val allowed = setOf(
            "announce", "synth", "presale", "buy", "seg_snipe", "recommend_lock",
            "push_watch", "market_push", "price_alert", "announce_push", "discover_push",
            "sell", "precision", "batch", "sweep", "holdings",
            "query", "query_purchase", "query_consignment", "records",
            "nb_presale", "nb_synth", "nb_snipe", "ib_presale", "ib_snipe", "ib_batch", "ib_sell", "ib_query", "profile",
        )
        // 兼容旧 push_watch → 全图异动；旧 ib_batch 并入捡漏
        val raw = when (mode) {
            "push_watch" -> "market_push"
            "query" -> "query_consignment"
            "ib_batch" -> "ib_snipe"
            else -> mode
        }
        val m = raw.ifBlank { "seg_snipe" }.let { if (it in allowed) it else "seg_snipe" }
        val s = _state.value
        // 再次点击当前 tab：详情退回列表；已在列表则不再刷新，避免卡顿
        if (s.techMode == m) {
            popModuleDetail(m)
            return
        }
        // 切到非当前平台功能时自动切平台
        val platform = when {
            m.startsWith("nb_") -> "newbee"
            m.startsWith("ib_") -> "ibpro"
            m == "profile" -> s.appPlatform
            else -> "ibox"
        }
        val queryKind = when (m) {
            "query_purchase" -> "purchase"
            "query_consignment" -> "consignment"
            else -> s.queryKind
        }
        _state.update {
            it.fork().apply {
                    techMode = m
                    appPlatform = platform
                    this.queryKind = queryKind
                    queryTiers = if (m.startsWith("query_")) emptyList() else it.queryTiers
                }
        }
        if (platform != s.appPlatform) prefs.edit().putString("app_platform", platform).apply()
        if (m == "holdings") ensureHoldingsLoaded()
        if (m == "seg_snipe") {
            refreshSegSnipeBatteryOk()
            loadSegmentSnipeSegments(silent = true)
        }
        if (m == "market_push" || m == "price_alert" || m == "announce_push" || m == "discover_push") {
            applyAlertWatchCacheToUi()
            refreshPushWatchConfig(silent = true)
        }
        // 网络刷新延后并节流，不占切换首帧
        tabRefreshJob?.cancel()
        tabRefreshJob = viewModelScope.launch {
            delay(120)
            if (_state.value.techMode != m) return@launch
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastTabRefreshAt < 12_000L) return@launch
            lastTabRefreshAt = now
            when (m) {
                "synth", "announce" -> refreshAllQuotas()
                "presale" -> {
                    refreshAllQuotas()
                    if (_state.value.iboxLoggedIn) refreshPresaleList(silent = true)
                }
                "nb_presale" -> {
                    if (_state.value.nbLoggedIn) refreshNbPresaleList(silent = true)
                }
                "nb_synth" -> {
                    if (_state.value.nbLoggedIn) refreshNbSynthList(silent = true)
                }
                "ib_presale" -> {
                    if (_state.value.ibLoggedIn) refreshIbPresaleList(silent = true)
                }
                "seg_snipe" -> loadSegmentSnipeSegments(silent = true)
                "market_push", "price_alert" -> refreshPushWatchConfig(silent = true)
            }
        }
    }

    /** @deprecated 用 setTechMode */
    fun setMainTab(tab: Int) {
        setTechMode(
            when (tab) {
                1 -> "presale"
                2 -> "announce"
                4 -> "profile"
                else -> "synth"
            }
        )
    }

    fun clearSelection() {
        when {
            _state.value.selected != null && !_state.value.synthRunning -> {
                _state.update {
                    it.fork().apply {
                    selected = null
                    channels = emptyList()
                    channelId = 0
                    materials = emptyList()
                    checkedAlbums = emptySet()
                }
                }
            }
            _state.value.presaleSelected != null && !_state.value.presaleRunning -> {
                _state.update { it.fork().apply { presaleSelected = null } }
            }
        }
    }

    fun clearPresaleSelection() {
        if (_state.value.presaleRunning) return
        _state.update { it.fork().apply { presaleSelected = null } }
    }

    fun clearNbPresaleSelection() {
        if (_state.value.nbPresaleRunning) return
        _state.update { it.fork().apply { nbPresaleSelected = null } }
    }

    fun clearSynthSelection() {
        if (_state.value.synthRunning) return
        _state.update {
            it.fork().apply {
                    selected = null
                    channels = emptyList()
                    channelId = 0
                    materials = emptyList()
                    checkedAlbums = emptySet()
                }
        }
    }

    /** 详情页退回列表；进行中或未在详情时返回 false */
    fun popModuleDetail(mode: String = _state.value.techMode): Boolean {
        val s = _state.value
        return when (mode) {
            "synth" -> when {
                s.selected == null -> false
                s.synthRunning -> false
                else -> {
                    clearSynthSelection()
                    true
                }
            }
            "presale" -> when {
                s.presaleSelected == null -> false
                s.presaleRunning -> false
                else -> {
                    clearPresaleSelection()
                    true
                }
            }
            "nb_presale" -> when {
                s.nbPresaleSelected == null -> false
                s.nbPresaleRunning -> false
                else -> {
                    clearNbPresaleSelection()
                    true
                }
            }
            "nb_synth" -> when {
                s.nbSynthSelected == null -> false
                s.nbSynthRunning -> false
                else -> {
                    clearNbSynthSelection()
                    true
                }
            }
            "nb_snipe" -> when {
                s.nbSnipePid <= 0L -> false
                s.nbSnipeRunning -> false
                else -> {
                    clearNbSnipeSelection()
                    true
                }
            }
            "ib_presale" -> when {
                s.ibPresaleSelected == null -> false
                s.ibPresaleRunning -> false
                else -> {
                    clearIbPresaleSelection()
                    true
                }
            }
            "ib_snipe", "ib_batch", "ib_sell", "ib_query" -> when {
                s.ibSnipeGid <= 0L -> false
                s.ibSnipeRunning || s.ibBatchRunning || s.ibSellRunning || s.ibQueryRunning -> false
                else -> {
                    clearIbSnipeSelection()
                    true
                }
            }
            "query" -> when {
                s.queryGid <= 0L -> false
                s.queryRunning -> false
                else -> {
                    _state.update {
                        it.fork().apply {
                    queryGid = 0
                    queryCname = ""
                    queryTiers = emptyList()
                    queryScanned = 0
                    queryApiTotal = 0
                    queryProgressMsg = ""
                    collHits = emptyList()
                }
                    }
                    true
                }
            }
            else -> false
        }
    }

    // ── 网站会员 ──

    fun siteLogin() {
        val user = _state.value.siteUserInput.trim()
        val pass = _state.value.sitePassInput
        if (user.isBlank() || pass.isBlank()) {
            _state.update { it.fork().apply { siteLoginErr = "请输入用户名和密码" } }
            return
        }
        _state.update { it.fork().apply { siteLoginLoading = true; siteLoginErr = "" } }
        viewModelScope.launch {
            try {
                val r = withContext(Dispatchers.IO) {
                    withTimeout(15_000) { api.siteLogin(user, pass) }
                }
                r.onSuccess { u ->
                    _state.update {
                        it.fork().apply {
                    siteLoginLoading = false
                    siteLoggedIn = true
                    platformToken = u.token
                    siteUser = u.username
                    isVip = u.isVip
                    isAdmin = u.isAdmin
                    isYearVip = u.isYearVip
                    isMonthVip = u.isMonthVip
                    vipExpiresAt = u.vipExpiresAt
                    pushWatchWxUid = u.wxpusherUid
                    siteLoginErr = ""
                }
                    }
                    persist()
                    syncAlertWatchCredentials()
                    pushLog(
                        "网站登录成功 ${u.username} VIP=${u.isVip}" +
                            when {
                                u.isYearVip || u.isAdmin -> " 年卡"
                                u.isMonthVip -> " 月卡"
                                else -> ""
                            }
                    )
                    if (!u.isVip && !u.isAdmin) {
                        pushLog("非 VIP：可浏览，不可真正开任务（与网站一致）")
                    }
                    syncUserProxyFromSite()
                    // 先让主界面完成切换，再后台拉额度
                    launch { refreshAllQuotas() }
                    launch { refreshPushWatchConfig(silent = true) }
                }.onFailure { e ->
                    _state.update {
                        it.fork().apply { siteLoginLoading = false; siteLoginErr = e.message ?: "登录失败" }
                    }
                }
            } catch (_: TimeoutCancellationException) {
                _state.update {
                    it.fork().apply { siteLoginLoading = false; siteLoginErr = "登录超时，请检查网络后重试" }
                }
            } catch (e: Exception) {
                _state.update {
                    it.fork().apply { siteLoginLoading = false; siteLoginErr = e.message ?: "登录失败" }
                }
            }
        }
    }

    fun refreshSiteMe() {
        val pt = _state.value.platformToken
        if (pt.isBlank()) return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { api.siteMe(pt) }
            r.onSuccess { u ->
                _state.update {
                    it.fork().apply {
                    siteLoggedIn = true
                    siteUser = u.username
                    isVip = u.isVip
                    isAdmin = u.isAdmin
                    isYearVip = u.isYearVip
                    isMonthVip = u.isMonthVip
                    vipExpiresAt = u.vipExpiresAt
                    pushWatchWxUid = u.wxpusherUid.ifBlank { it.pushWatchWxUid }
                }
                }
                persist()
                syncAlertWatchCredentials()
            }.onFailure {
                if (it.message?.contains("过期") == true) {
                    siteLogout()
                }
            }
            syncUserProxyFromSite()
        }
    }

    fun siteLogout() {
        _state.update {
            it.fork().apply {
                    siteLoggedIn = false
                    platformToken = ""
                    siteUser = ""
                    isVip = false
                    isAdmin = false
                    isYearVip = false
                    isMonthVip = false
                    synthRunning = false
                    presaleRunning = false
                    nbPresaleRunning = false
                    announceRunning = false
                    activeJob = ""
                }
        }
        persist()
    }

    fun refreshAllQuotas() {
        val s = _state.value
        if (!s.siteLoggedIn || (!s.isVip && !s.isAdmin)) return
        val pt = s.platformToken
        viewModelScope.launch {
            val synth = withContext(Dispatchers.IO) { api.fetchSynthQuota(pt).getOrNull() }
            if (synth != null) _state.update { it.fork().apply { synthQuota = synth } }
            val presale = withContext(Dispatchers.IO) { api.fetchPresaleQuota(pt).getOrNull() }
            if (presale != null) _state.update { it.fork().apply { presaleQuota = presale } }
            if (s.isYearVip || s.isMonthVip || s.isAdmin || s.isVip) {
                val announce = withContext(Dispatchers.IO) { api.fetchAnnounceQuota(pt).getOrNull() }
                if (announce != null) _state.update { it.fork().apply { announceQuota = announce } }
            }
        }
    }

    private fun requireVip(): Boolean {
        val s = _state.value
        if (s.isVip || s.isAdmin) return true
        pushLog("该功能需要网站 VIP，请先开通")
        return false
    }

    /** 公告锁定：年卡或月卡 */
    /** 公告锁定：年/月卡；有效 VIP 先放行，服务端再校验（避免旧缓存误拦） */
    private fun requireAnnounceVip(): Boolean {
        val s = _state.value
        if (s.isAdmin || s.isYearVip || s.isMonthVip || s.isVip) return true
        pushLog("公告锁定仅月卡/年卡可用")
        return false
    }

    // ── iBox ──

    fun setSmsCaptchaMode(mode: String) {
        val m = if (mode == "auto") "auto" else "local"
        prefs.edit().putString(KEY_SMS_CAPTCHA_MODE, m).apply()
        _state.update { it.fork().apply { smsCaptchaMode = m } }
    }

    /** 由 UI 拉起本机极验后调用；ticket=null 表示取消。 */
    fun sendSmsAfterGeetest(ticket: com.ibox.fire.ui.Geetest4Activity.Companion.Ticket?) {
        if (!requireVip()) return
        if (ticket == null) {
            _state.update { it.fork().apply { smsLoading = false; loginErr = "已取消验证" } }
            return
        }
        val phone = _state.value.phone.filter { !it.isWhitespace() }
        if (phone.length < 11) {
            _state.update { it.fork().apply { smsLoading = false; loginErr = "请输入手机号" } }
            return
        }
        _state.update { it.fork().apply { smsLoading = true; loginErr = ""; smsSent = false } }
        viewModelScope.launch {
            val did = loginDeviceId()
            val r = withContext(Dispatchers.IO) {
                SmsSender.sendViaLocalGt4(phone, did, ticket) { pushLog(it) }
            }
            r.onSuccess { back ->
                if (back.isNotBlank()) prefs.edit().putString(KEY_LOGIN_DEVICE, back).apply()
            }
            _state.update {
                it.fork().apply {
                    smsLoading = false
                    smsSent = r.isSuccess
                    loginErr = r.exceptionOrNull()?.message.orEmpty()
                }
            }
            if (r.isSuccess) pushLog("验证码已发送")
        }
    }

    /** @return true 表示需要 UI 拉起本机极验弹层 */
    fun sendSms(): Boolean {
        if (!requireVip()) return false
        val phone = _state.value.phone.filter { !it.isWhitespace() }
        if (phone.length < 11) {
            _state.update { it.fork().apply { loginErr = "请输入手机号" } }
            return false
        }
        if (_state.value.smsCaptchaMode == "auto") {
            _state.update { it.fork().apply { smsLoading = true; loginErr = ""; smsSent = false } }
            viewModelScope.launch {
                val did = loginDeviceId()
                val userProxy = prefs.getString("snipe_proxy", "").orEmpty().ifBlank {
                    prefs.getString("global_proxy", "").orEmpty()
                }
                val r = withContext(Dispatchers.IO) {
                    SmsSender.sendViaSite(api, phone, userProxy, did) { pushLog(it) }
                }
                r.onSuccess { back ->
                    if (back.isNotBlank()) prefs.edit().putString(KEY_LOGIN_DEVICE, back).apply()
                }
                _state.update {
                    it.fork().apply {
                        smsLoading = false
                        smsSent = r.isSuccess
                        loginErr = r.exceptionOrNull()?.message.orEmpty()
                    }
                }
                if (r.isSuccess) pushLog("自动验证码已发送")
            }
            return false
        }
        _state.update { it.fork().apply { smsLoading = true; loginErr = "请完成本地验证…"; smsSent = false } }
        return true
    }

    fun loginSms() {
        if (!requireVip()) return
        val s = _state.value
        val phone = s.phone.filter { !it.isWhitespace() }
        _state.update { it.fork().apply { loginLoading = true; loginErr = "" } }
        viewModelScope.launch {
            val did = loginDeviceId()
            val r = withContext(Dispatchers.IO) {
                com.ibox.fire.fire.LocalSailAuth.loginVerify(phone, s.code.trim(), did)
            }
            r.onSuccess { (token, uid) ->
                val clean = JwtUtil.normalize(token)
                _state.update {
                    it.fork().apply {
                    loginLoading = false
                    iboxLoggedIn = true
                    this.token = clean
                    this.uid = uid
                    loginErr = ""
                }
                }
                persistIboxSession()
                syncAlertWatchCredentials()
                pushLog("iBox 登录成功 UID=$uid · 可在「我的」复制 Token")
                refreshActivities("")
            }.onFailure { e ->
                _state.update { it.fork().apply { loginLoading = false; loginErr = e.message ?: "登录失败" } }
            }
        }
    }

    fun loginToken() {
        if (!requireVip()) return
        val t = _state.value.tokenInput
        _state.update { it.fork().apply { loginLoading = true; loginErr = "" } }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { api.verifyToken(t) }
            r.onSuccess { (token, uid) ->
                val clean = JwtUtil.normalize(token)
                _state.update {
                    it.fork().apply {
                    loginLoading = false
                    iboxLoggedIn = true
                    this.token = clean
                    this.uid = uid
                    loginErr = ""
                }
                }
                persistIboxSession()
                syncAlertWatchCredentials()
                pushLog("iBox Token 登录 UID=$uid · 可在「我的」复制 Token")
                // 后台拉列表，失败不影响登录态
                refreshActivities("")
            }.onFailure { e ->
                _state.update { it.fork().apply { loginLoading = false; loginErr = e.message ?: "失败" } }
            }
        }
    }

    fun iboxLogout() {
        clearIboxSessionPrefs()
        holdingsLoadJob?.cancel()
        holdingsSearchJob?.cancel()
        holdingsPriceStop = true
        holdingsPriceJob?.cancel()
        _state.update {
            it.fork().apply {
                    iboxLoggedIn = false
                    token = ""
                    uid = 0
                    phone = ""
                    activities = emptyList()
                    selected = null
                    presaleSelected = null
                    synthRunning = false
                    presaleRunning = false
                    nbPresaleRunning = false
                    announceRunning = false
                    activeJob = ""
                    holdingsItems = emptyList()
                    holdingsKeyword = ""
                    holdingsPage = 0
                    holdingsHasMore = false
                    holdingsApiTotal = 0
                    holdingsLoading = false
                    holdingsLoadingMore = false
                    holdingsError = ""
                    holdingsLoadedOnce = false
                    holdingsQuotes = emptyMap()
                    holdingsMarketValue = 0.0
                    holdingsChange = null
                    holdingsChangePct = null
                    holdingsPricingActive = false
                    holdingsPricedCount = 0
                    holdingsPriceTotal = 0
                }
        }
    }

    fun refreshActivities(q: String) {
        if (!_state.value.iboxLoggedIn) return
        val token = JwtUtil.normalize(_state.value.token)
        if (token.isBlank()) return
        if (token != _state.value.token) {
            _state.update { it.fork().apply { this.token = token } }
            persistIboxSession()
        }
        if (JwtUtil.isExpired(token)) {
            pushLog("iBox Token 已过期，请重新登录")
            return
        }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { api.fetchActivities(q, token) }
            r.onSuccess { list ->
                _state.update { it.fork().apply { activities = list } }
                pushLog("活动列表 ${list.size} 条")
            }.onFailure { e ->
                pushLog("活动列表失败: ${e.message.orEmpty()}")
            }
        }
    }

    fun selectActivity(a: SynthActivity) {
        _state.update { it.fork().apply { selected = a; busyMsg = "加载详情…" } }
        parseStartToHms(a.startTime)?.let { (h, m, sec) ->
            _state.update { it.fork().apply { fireH = h; fireM = m; fireS = sec } }
            pushLog("已自动填入开火时间 %02d:%02d:%02d".format(h, m, sec))
        }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                api.fetchActivityDetail(a.id, _state.value.token)
            }
            r.onSuccess { d -> applyDetail(d); pushLog("活动详情已加载") }
                .onFailure { e -> pushLog("详情失败: ${e.message}") }
            _state.update { it.fork().apply { busyMsg = "" } }
        }
    }

    private fun applyDetail(d: com.ibox.fire.api.ActivityDetail) {
        val ch0 = d.channels.firstOrNull()?.id ?: 0
        _state.update {
            it.fork().apply {
                    channels = d.channels
                    channelId = ch0
                    materials = d.materials
                    checkedAlbums = d.materials.map { m -> m.albumId }.filter { id -> id > 0 }.toSet()
                }
        }
    }

    fun selectChannel(cid: Long) {
        _state.update { it.fork().apply { channelId = cid } }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                api.fetchChannelMaterials(cid, _state.value.token)
            }
            r.onSuccess { mats ->
                _state.update {
                    it.fork().apply {
                    materials = mats
                    checkedAlbums = mats.map { m -> m.albumId }.filter { id -> id > 0 }.toSet()
                }
                }
            }.onFailure { e -> pushLog("材料失败: ${e.message}") }
        }
    }

    fun startFire(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) {
            pushLog("请先登录 iBox（我的 / 抢合页）")
            return
        }
        val useProxy = s.synthRoute == "proxy"
        val fireAt = todayFireAtEpochSec(s.fireH, s.fireM, s.fireS)
        val late = System.currentTimeMillis() / 1000 - fireAt
        // 仅极晚（>1h）才拒；抽代理拖过开火点由引擎立即开火，不在此误杀
        if (late > 3600) {
            pushLog("开火时间已过 ${late}s（>1小时），请改时间后再启动")
            return
        }
        if (late > 1) pushLog("已过开火点 ${late}s · 将立即连打（北京时间）")
        val sid = if (s.channelId > 0) s.channelId else (s.selected?.id ?: 0)
        if (sid <= 0) {
            pushLog("请先选择活动")
            return
        }
        if (!s.synthQuota.unlimited && s.synthQuota.remaining <= 0) {
            pushLog("今日抢合次数已用完（每天限${s.synthQuota.limit}次）")
            return
        }
        persist()
        _state.update { it.fork().apply { synthRunning = true; activeJob = "synth"; busyMsg = "扣次中…" } }
        viewModelScope.launch {
            val consumed = withContext(Dispatchers.IO) {
                api.consumeLocal(s.platformToken, "synth")
            }
            consumed.onFailure { e ->
                pushLog("扣次失败: ${e.message}")
                _state.update { it.fork().apply { synthRunning = false; activeJob = ""; busyMsg = "" } }
                return@launch
            }
            consumed.onSuccess { q ->
                _state.update { it.fork().apply { synthQuota = q } }
                pushLog(
                    if (q.unlimited) "扣次成功（不限）"
                    else "扣次成功 今日剩 ${q.remaining}/${q.limit}"
                )
            }

            var proxies = emptyList<String>()
            if (useProxy) {
                _state.update { it.fork().apply { busyMsg = "提取易代理…" } }
                val proxyUrl = proxyExtractUrl(s.proxyApi)
                pushLog("易代理抽取 ${ProxyPool.SYNTH_EXTRACT_N} 条…")
                val alive = withContext(Dispatchers.IO) {
                    runCatching { ProxyPool.extractAliveForSynth(proxyUrl) }
                }
                alive.onFailure { e ->
                    pushLog("代理抽取失败: ${e.message}，改纯本机继续")
                }
                alive.onSuccess { pool ->
                    proxies = pool.proxies
                    pushLog("代理就绪 ${proxies.size} | ${pool.detail}")
                    if (proxies.isEmpty()) pushLog("无存活代理，仅本机一路")
                }
            }

            val batchHint = when {
                proxies.isNotEmpty() -> "每次1"
                s.synthBatchChunk == 10 -> "每次10"
                s.synthAllowBatch && s.synthBatchChunk == 0 -> "可批量"
                else -> "每次1"
            }
            val modeHint = if (proxies.isEmpty()) "纯本地" else "本机+易代理全活×${proxies.size}"
            pushLog("启动$modeHint 抢合 ID=$sid · $batchHint · 提前0.8s · 代理已抽好到点只开火")
            val cfg = FireConfig(
                token = s.token,
                syntheticId = sid,
                syntheticNum = s.qty.toIntOrNull() ?: 1,
                albumIds = s.checkedAlbums.toList(),
                fireAtEpochSec = fireAt,
                workers = 1 + proxies.size, // 本机 + 全部存活代理，不截断
                proxies = proxies,
                earlyS = 0.8,
                durationS = 0.0, // 不限时，手动停止才停
                allowBatch = s.synthAllowBatch,
                batchChunk = s.synthBatchChunk,
            )
            FireService.pendingConfig = cfg
            startSvc(ctx, FireService.ACTION_START_SYNTH)
            _state.update {
                it.fork().apply { busyMsg = if (proxies.isEmpty()) "本机直连开火中" else "本机+易代理开火中" }
            }
        }
    }

    fun stopFire(ctx: Context, kind: String? = null) {
        if (kind == "query") {
            queryEngine?.requestStop()
            queryJob?.cancel()
            queryJob = null
            queryEngine = null
            _state.update { s -> clearRunning(s, "query") }
            pushLog("已停止查询", "query")
            return
        }
        if (kind.isNullOrBlank() && _state.value.queryRunning) {
            queryEngine?.requestStop()
            queryJob?.cancel()
            queryJob = null
            queryEngine = null
        }
        if (kind == "seg_snipe") {
            // 只停盯盘，后台总开关保持开启
            BackgroundPrefs.get(ctx).clearSegSnipe()
            KeepAliveService.stopSegSnipe(ctx)
            _state.update { s -> clearRunning(s, "seg_snipe") }
            pushLog("已停止全盘捡漏 · 后台模式仍开启", "seg_snipe")
            return
        }
        if (kind == "push_watch" || kind == "market_push" || kind == "price_alert" ||
            kind == "announce_push" || kind == "discover_push"
        ) {
            val store = AlertWatchStore.get(ctx)
            when (kind) {
                "market_push" -> store.marketWatchEnabled = false
                "price_alert" -> store.priceAlertWatchEnabled = false
                "announce_push" -> store.announcePushEnabled = false
                "discover_push" -> store.discoverPushEnabled = false
                else -> {
                    store.marketWatchEnabled = false
                    store.priceAlertWatchEnabled = false
                    store.announcePushEnabled = false
                    store.discoverPushEnabled = false
                }
            }
            KeepAliveService.stopAlertWatch(ctx)
            val still = store.anyWatchEnabled
            _state.update { s ->
                clearRunning(s, "push_watch").fork().apply {
                    pushWatchRunning = still && KeepAliveService.alertWatchRunning
                    pushMarketWatchEnabled = store.marketWatchEnabled
                    pushPriceAlertEnabled = store.priceAlertWatchEnabled
                    pushAnnounceEnabled = store.announcePushEnabled
                    pushDiscoverEnabled = store.discoverPushEnabled
                }
            }
            pushLog(
                when (kind) {
                    "market_push" -> "已关闭全图异动监视"
                    "price_alert" -> "已关闭单图价格预警监视"
                    "announce_push" -> "已关闭公告推送"
                    "discover_push" -> "已关闭发现趋势推送"
                    else -> "已停止推送监视"
                } + if (still) " · 另一路仍在跑" else " · 后台模式仍开启",
                when (kind) {
                    "announce_push" -> "announce_push"
                    "discover_push" -> "discover_push"
                    else -> "push_watch"
                },
            )
            syncSitePushEnabled(store.anyWatchEnabled)
            return
        }
        if (kind.isNullOrBlank()) {
            // 全部停止：关掉后台总开关
            BackgroundPrefs.get(ctx).enabled = false
            BackgroundPrefs.get(ctx).clearSegSnipe()
            AlertWatchStore.get(ctx).apply {
                marketWatchEnabled = false
                priceAlertWatchEnabled = false
                announcePushEnabled = false
                discoverPushEnabled = false
            }
            KeepAliveService.stop(ctx)
            val intent = Intent(ctx, FireService::class.java).setAction(FireService.ACTION_STOP)
            ctx.startService(intent)
            _state.update { s ->
                clearRunning(s, null).fork().apply {
                    backgroundEnabled = false
                    pushMarketWatchEnabled = false
                    pushPriceAlertEnabled = false
                    pushAnnounceEnabled = false
                    pushDiscoverEnabled = false
                }
            }
            pushLog("已全部停止", _state.value.techMode)
            return
        }
        val intent = Intent(ctx, FireService::class.java).setAction(FireService.ACTION_STOP)
        intent.putExtra(FireService.EXTRA_KIND, kind)
        ctx.startService(intent)
        _state.update { s -> clearRunning(s, kind) }
        pushLog("已停止 $kind", kind)
    }

    private fun clearRunning(s: UiState, kind: String?): UiState {
        if (kind.isNullOrBlank()) {
            return s.fork().apply {
                    synthRunning = false
                    presaleRunning = false
                    nbPresaleRunning = false
                    nbSynthRunning = false
                    nbSnipeRunning = false
                    ibPresaleRunning = false
                    ibSnipeRunning = false
                    ibBatchRunning = false
                    ibSellRunning = false
                    ibQueryRunning = false
                    announceRunning = false
                    buyRunning = false
                    segSnipeRunning = false
                    pushWatchRunning = false
                    recommendLockRunning = false
                    sellRunning = false
                    sweepRunning = false
                    batchRunning = false
                    queryRunning = false
                    activeJob = ""
                    busyMsg = ""
                }
        }
        val nextJob = nextActiveJob(s, kind)
        return when (kind) {
            "synth" -> s.fork().apply { synthRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "presale" -> s.fork().apply { presaleRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "nb_presale" -> s.fork().apply { nbPresaleRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "nb_synth" -> s.fork().apply { nbSynthRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "nb_snipe" -> s.fork().apply { nbSnipeRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "ib_presale" -> s.fork().apply { ibPresaleRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "ib_snipe" -> s.fork().apply { ibSnipeRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "ib_batch" -> s.fork().apply { ibBatchRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "ib_sell" -> s.fork().apply { ibSellRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "ib_query" -> s.fork().apply { ibQueryRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "announce" -> s.fork().apply { announceRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "recommend_lock" -> s.fork().apply { recommendLockRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "buy" -> s.fork().apply { buyRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "seg_snipe" -> s.fork().apply { segSnipeRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "push_watch" -> s.fork().apply { pushWatchRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "sell" -> s.fork().apply { sellRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "sweep" -> s.fork().apply { sweepRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "batch" -> s.fork().apply { batchRunning = false; activeJob = nextJob; busyMsg = if (nextJob.isBlank()) "" else s.busyMsg }
            "query" -> s.fork().apply {
                    queryRunning = false
                    activeJob = nextJob
                    busyMsg = if (nextJob.isBlank()) "" else s.busyMsg
                    queryProgressMsg = ""
                }
            else -> s
        }
    }

    private fun nextActiveJob(s: UiState, excluding: String): String {
        val order = listOf(
            "announce" to s.announceRunning,
            "recommend_lock" to s.recommendLockRunning,
            "buy" to s.buyRunning,
            "seg_snipe" to s.segSnipeRunning,
            "push_watch" to s.pushWatchRunning,
            "sell" to s.sellRunning,
            "batch" to s.batchRunning,
            "query" to s.queryRunning,
            "sweep" to s.sweepRunning,
            "presale" to s.presaleRunning,
            "nb_presale" to s.nbPresaleRunning,
            "nb_synth" to s.nbSynthRunning,
            "nb_snipe" to s.nbSnipeRunning,
            "ib_presale" to s.ibPresaleRunning,
            "ib_snipe" to s.ibSnipeRunning,
            "ib_batch" to s.ibBatchRunning,
            "ib_sell" to s.ibSellRunning,
            "ib_query" to s.ibQueryRunning,
            "synth" to s.synthRunning,
        )
        return order.firstOrNull { it.first != excluding && it.second }?.first.orEmpty()
    }

    // ── 抢购 ──

    fun refreshPresaleList(silent: Boolean = false) {
        val s = _state.value
        if (!s.iboxLoggedIn) {
            if (!silent) pushLog("抢购需先登录 iBox")
            return
        }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                api.fetchPresaleList(s.token, "")
            }
            r.onSuccess { list ->
                _state.update { it.fork().apply { presaleItems = list } }
                if (!silent) pushLog("发售列表 ${list.size} 条")
            }.onFailure { e ->
                if (!silent) pushLog("发售列表失败: ${e.message}")
            }
        }
    }

    fun selectPresale(item: PresaleItem) {
        _state.update { it.fork().apply { presaleSelected = item } }
        parseStartToHms(item.startTime)?.let { (h, m, sec) ->
            _state.update { it.fork().apply { fireH = h; fireM = m; fireS = sec } }
            pushLog("已自动填入开火时间 %02d:%02d:%02d".format(h, m, sec))
        } ?: run {
            if (item.startTime.isNotBlank()) {
                pushLog("未能解析开售时间: ${item.startTime.take(40)}")
            }
        }
    }

    fun startPresaleLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) {
            pushLog("请先登录 iBox")
            return
        }
        val item = s.presaleSelected
        if (item == null) {
            pushLog("请选择发售")
            return
        }
        if (!s.presaleQuota.unlimited && s.presaleQuota.remaining <= 0) {
            pushLog("今日抢购次数已用完（每天限${s.presaleQuota.limit}次）")
            return
        }
        val proxyUrl = proxyExtractUrl(s.proxyApi)
        val fireAt = todayFireAtEpochSec(s.fireH, s.fireM, s.fireS)
        val late = System.currentTimeMillis() / 1000 - fireAt
        if (late > 10) {
            pushLog("开火时间已过 ${late}s")
            return
        }
        if (s.presaleAutoPay && s.consignPwd.isBlank()) {
            pushLog("开启自动支付需填写支付密码")
            return
        }
        persist()
        _state.update { it.fork().apply { presaleRunning = true; activeJob = "presale"; busyMsg = "抢购扣次…" } }
        viewModelScope.launch {
            val consumed = withContext(Dispatchers.IO) {
                api.consumeLocal(s.platformToken, "presale")
            }
            consumed.onFailure { e ->
                pushLog("扣次失败: ${e.message}")
                _state.update { it.fork().apply { presaleRunning = false; activeJob = ""; busyMsg = "" } }
                return@launch
            }
            consumed.onSuccess { q ->
                _state.update { it.fork().apply { presaleQuota = q } }
                pushLog("抢购已扣次 剩 ${if (q.unlimited) "不限" else "${q.remaining}/${q.limit}"}")
            }
            // 对齐 celery：极验约3分钟有效，距开售>160s 则等到 T-160s
            val nowSec = System.currentTimeMillis() / 1000.0
            val prestoreLead = 160.0
            if (fireAt - nowSec > prestoreLead) {
                val waitSec = (fireAt - prestoreLead - nowSec).toLong().coerceAtLeast(1)
                pushLog("等待至预存窗口 ${waitSec}s (极验~3min有效)")
                _state.update { it.fork().apply { busyMsg = "等待预存窗口…" } }
                delay(waitSec * 1000)
            }
            _state.update { it.fork().apply { busyMsg = "提取代理…" } }
            val alive = withContext(Dispatchers.IO) {
                runCatching { ProxyPool.extractAlivePool(proxyUrl) }
            }
            alive.onFailure { e ->
                pushLog("代理失败: ${e.message}")
                _state.update { it.fork().apply { presaleRunning = false; activeJob = ""; busyMsg = "" } }
                return@launch
            }
            val pool = alive.getOrThrow()
            pushLog("代理 ${pool.proxies.size} 活 | ${pool.detail}")
            if (pool.proxies.size < ProxyPool.MIN_ALIVE) {
                pushLog("存活过少(${pool.proxies.size}<${ProxyPool.MIN_ALIVE})，放弃")
                _state.update { it.fork().apply { presaleRunning = false; activeJob = ""; busyMsg = "" } }
                return@launch
            }
            _state.update { it.fork().apply { busyMsg = "网站预存极验…" } }
            val captchaList = try {
                com.ibox.fire.fire.prestoredCaptchasViaSite(api, s.token, pool.proxies) { pushLog(it) }
            } catch (e: Exception) {
                pushLog("极验预存失败: ${e.message}")
                _state.update { it.fork().apply { presaleRunning = false; activeJob = ""; busyMsg = "" } }
                return@launch
            }
            if (captchaList.isEmpty()) {
                pushLog("极验码为 0，放弃")
                _state.update { it.fork().apply { presaleRunning = false; activeJob = ""; busyMsg = "" } }
                return@launch
            }
            val cfg = com.ibox.fire.fire.PresaleConfig(
                token = s.token,
                saleId = item.saleId,
                saleName = item.name,
                quantity = s.qty.toIntOrNull() ?: 1,
                fireAtEpochSec = fireAt,
                proxies = pool.proxies.take(50),
                captchas = captchaList,
                workers = 6,
                autoPay = s.presaleAutoPay,
                payPassword = if (s.presaleAutoPay) s.consignPwd else "",
                payProxy = pool.proxies.firstOrNull().orEmpty(),
            )
            FireService.pendingPresale = cfg
            startSvc(ctx, FireService.ACTION_START_PRESALE)
            _state.update { it.fork().apply { busyMsg = "本地抢购中" } }
        }
    }

    // ── NewBee 登录 / 抢购 ──

    fun nbLoginByPassword() {
        val s = _state.value
        if (!s.siteLoggedIn || s.platformToken.isBlank()) {
            _state.update { it.fork().apply { nbLoginErr = "请先登录网站会员" } }
            return
        }
        val mobile = s.nbMobileInput.trim()
        val pass = s.nbPassInput
        if (!Regex("^1\\d{10}$").matches(mobile)) {
            _state.update { it.fork().apply { nbLoginErr = "请输入11位手机号" } }
            return
        }
        if (pass.length < 4) {
            _state.update { it.fork().apply { nbLoginErr = "请输入密码" } }
            return
        }
        _state.update { it.fork().apply { nbLoginLoading = true; nbLoginErr = "" } }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                api.newbeeLogin(s.platformToken, mobile, pass)
            }
            r.onSuccess { u ->
                _state.update {
                    it.fork().apply {
                    nbLoggedIn = true
                    nbToken = u.token
                    nbUid = u.userId
                    nbMobile = u.mobile
                    nbNickname = u.nickname
                    nbLoginLoading = false
                    nbLoginErr = ""
                    nbPassInput = ""
                }
                }
                persistNbSession()
                pushLog("NewBee 登录成功 uid=${u.userId}", "nb_presale")
                refreshNbPresaleList()
            }.onFailure { e ->
                _state.update { it.fork().apply { nbLoginLoading = false; nbLoginErr = e.message ?: "登录失败" } }
            }
        }
    }

    fun nbLoginByToken() {
        val token = _state.value.nbTokenInput.trim()
        if (token.length < 8) {
            _state.update { it.fork().apply { nbLoginErr = "请粘贴有效 NewBee Token" } }
            return
        }
        _state.update {
            it.fork().apply {
                    nbLoggedIn = true
                    nbToken = token
                    nbUid = 0
                    nbMobile = ""
                    nbNickname = ""
                    nbLoginErr = ""
                    nbTokenInput = ""
                }
        }
        persistNbSession()
        pushLog("NewBee Token 已保存", "nb_presale")
        refreshNbPresaleList()
    }

    fun nbLogout() {
        _state.update {
            it.fork().apply {
                    nbLoggedIn = false
                    nbToken = ""
                    nbUid = 0
                    nbMobile = ""
                    nbNickname = ""
                    nbPresaleItems = emptyList()
                    nbPresaleSelected = null
                    nbPresaleRunning = false
                    nbSynthItems = emptyList()
                    nbSynthSelected = null
                    nbSynthMaterials = emptyList()
                    nbSynthRunning = false
                    nbSnipeRunning = false
                    nbSnipeHits = emptyList()
                    nbSnipePid = 0
                    nbSnipeName = ""
                }
        }
        clearNbSessionPrefs()
        pushLog("已退出 NewBee", "nb_presale")
    }

    fun refreshNbPresaleList(silent: Boolean = false) {
        val s = _state.value
        if (!s.nbLoggedIn || s.nbToken.isBlank()) {
            if (!silent) pushLog("请先登录 NewBee", "nb_presale")
            return
        }
        viewModelScope.launch {
            // 列表走网站（curl_cffi），避免 APK 直连被 EdgeOne 回 HTML
            val r = withContext(Dispatchers.IO) {
                api.fetchNbPresaleList(s.nbToken, "")
            }
            r.onSuccess { list ->
                _state.update { it.fork().apply { nbPresaleItems = list } }
                if (!silent) pushLog("NB首发 ${list.size} 条", "nb_presale")
            }.onFailure { e ->
                val msg = e.message.orEmpty()
                if (msg.contains("login", true) || msg.contains("登录")) {
                    pushLog("NewBee 鉴权失效，请重新登录", "nb_presale")
                }
                if (!silent) pushLog("NB首发列表失败: ${e.message}", "nb_presale")
            }
        }
    }

    fun selectNbPresale(item: com.ibox.fire.newbee.NbPresaleItem) {
        _state.update { it.fork().apply { nbPresaleSelected = item } }
        parseStartToHms(item.startTime)?.let { (h, m, sec) ->
            _state.update { it.fork().apply { fireH = h; fireM = m; fireS = sec } }
            pushLog("已自动填入开火时间 %02d:%02d:%02d".format(h, m, sec), "nb_presale")
        }
        // 补详情限购（同样走网站）
        viewModelScope.launch {
            val token = _state.value.nbToken
            if (token.isBlank()) return@launch
            val detail = withContext(Dispatchers.IO) {
                api.fetchNbPresaleDetail(token, item.pid).getOrNull()
            } ?: return@launch
            _state.update { st ->
                if (st.nbPresaleSelected?.pid != item.pid) st
                else st.fork().apply {
                    nbPresaleSelected = detail
                    qty = (detail.limit ?: st.qty.toIntOrNull() ?: 1).toString()
                }
            }
            parseStartToHms(detail.startTime)?.let { (h, m, sec) ->
                _state.update { it.fork().apply { fireH = h; fireM = m; fireS = sec } }
            }
        }
    }

    fun startNbPresaleLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.nbLoggedIn || s.nbToken.isBlank()) {
            pushLog("请先登录 NewBee", "nb_presale")
            return
        }
        val item = s.nbPresaleSelected
        if (item == null) {
            pushLog("请选择首发藏品", "nb_presale")
            return
        }
        val proxyUrl = proxyExtractUrl(s.proxyApi)
        val fireAt = todayFireAtEpochSec(s.fireH, s.fireM, s.fireS)
        val late = System.currentTimeMillis() / 1000 - fireAt
        if (late > 10) {
            pushLog("开火时间已过 ${late}s，请改时间后再启动", "nb_presale")
            return
        }
        if (s.nbPresaleAutoPay && s.nbPresalePayPwd.isBlank()) {
            pushLog("开启自动支付需填写支付密码", "nb_presale")
            return
        }
        persist()
        _state.update {
            it.fork().apply {
                    nbPresaleRunning = true
                    activeJob = "nb_presale"
                    busyMsg = "提取+验活中…"
                    techMode = "nb_presale"
                }
        }
        viewModelScope.launch {
            pushLog(
                "启动本地NB抢购 pid=${item.pid} 高峰${s.workers}线程×60s→单线程300ms→最长20min" +
                    if (s.nbPresaleAutoPay) " · 自动支付" else "",
                "nb_presale",
            )
            val alive = withContext(Dispatchers.IO) {
                runCatching { ProxyPool.extractAlivePool(proxyUrl) }
            }
            alive.onFailure { e ->
                pushLog("代理提取失败: ${e.message}", "nb_presale")
                _state.update { it.fork().apply { nbPresaleRunning = false; activeJob = ""; busyMsg = "" } }
                return@launch
            }
            val pool = alive.getOrThrow()
            pushLog("代理池就绪 ${pool.proxies.size} 条 | ${pool.detail}", "nb_presale")
            if (pool.proxies.size < 12) {
                pushLog("存活仅 ${pool.proxies.size} 条，放弃", "nb_presale")
                _state.update { it.fork().apply { nbPresaleRunning = false; activeJob = ""; busyMsg = "" } }
                return@launch
            }
            val workers = s.workers.coerceIn(1, 20).coerceAtMost(pool.proxies.size)
            val cfg = com.ibox.fire.fire.NbPresaleConfig(
                token = s.nbToken,
                pid = item.pid,
                productName = item.name,
                quantity = s.qty.toIntOrNull() ?: 1,
                fireAtEpochSec = fireAt,
                proxies = pool.proxies,
                workers = workers,
                peakAfterS = 60.0,
                durationS = 1200.0,
                postPeakIntervalMs = 300,
                proxyExtractUrl = proxyUrl,
                autoPay = s.nbPresaleAutoPay,
                payPassword = if (s.nbPresaleAutoPay) s.nbPresalePayPwd else "",
                siteBase = s.siteBase.trimEnd('/'),
            )
            FireService.pendingNbPresale = cfg
            startSvc(ctx, FireService.ACTION_START_NB_PRESALE)
            _state.update { it.fork().apply { busyMsg = "本地NB开火中" } }
        }
    }


    // ── NB 抢合 ──

    fun clearNbSynthSelection() {
        _state.update {
            it.fork().apply {
                nbSynthSelected = null
                nbSynthMaterials = emptyList()
            }
        }
    }

    fun refreshNbSynthList(silent: Boolean = false) {
        val s = _state.value
        if (!s.nbLoggedIn || s.nbToken.isBlank()) {
            if (!silent) pushLog("请先登录 NewBee", "nb_synth")
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    com.ibox.fire.newbee.NewbeeClient(s.nbToken).mergeList(
                        bfType = s.nbSynthBfType,
                        subject = s.nbSynthSearch.trim(),
                    )
                }
            }.onSuccess { list ->
                _state.update { it.fork().apply { nbSynthItems = list } }
                if (!silent) pushLog("NB合成活动 ${list.size} 条", "nb_synth")
            }.onFailure { e ->
                if (e.message?.contains("鉴权") == true || e.message?.contains("登录") == true) {
                    pushLog("NewBee 鉴权失效，请重新登录", "nb_synth")
                }
                if (!silent) pushLog("NB合成列表失败: ${e.message}", "nb_synth")
            }
        }
    }

    fun selectNbSynth(item: com.ibox.fire.newbee.NbMergeItem) {
        _state.update {
            it.fork().apply {
                nbSynthSelected = item
                nbSynthMaterials = emptyList()
                nbSynthImmediate = false
            }
        }
        parseStartToHms(item.startTime)?.let { (h, m, sec) ->
            _state.update { it.fork().apply { fireH = h; fireM = m; fireS = sec } }
            pushLog("已自动填入开火时间 %02d:%02d:%02d".format(h, m, sec), "nb_synth")
        }
        val token = _state.value.nbToken
        if (token.isBlank()) return
        viewModelScope.launch {
            val mat = withContext(Dispatchers.IO) {
                runCatching {
                    com.ibox.fire.newbee.NewbeeClient(token).getMaterial(item.id)
                }.getOrElse {
                    com.ibox.fire.newbee.NbMaterialResult(
                        materials = emptyList(),
                        code = -1,
                        msg = it.message?.take(80).orEmpty().ifBlank { "材料请求失败" },
                    )
                }
            }
            _state.update { st ->
                if (st.nbSynthSelected?.id != item.id) st
                else st.fork().apply { nbSynthMaterials = mat.materials }
            }
            val native = "code=${mat.code} msg=${mat.msg}" +
                (mat.remain?.let { " remain=$it" }.orEmpty()) +
                " product_list=${mat.materials.size}"
            if (mat.materials.isEmpty()) {
                pushLog("$native · 材料列表空，开火时自动拼 item_ids", "nb_synth")
            } else {
                pushLog("$native · 材料 ${mat.materials.size} 组 · 开火时自动选取", "nb_synth")
            }
        }
    }

    fun startNbSynthLocal(ctx: Context, immediate: Boolean = false) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.nbLoggedIn || s.nbToken.isBlank()) {
            pushLog("请先登录 NewBee", "nb_synth")
            return
        }
        val item = s.nbSynthSelected
        if (item == null) {
            pushLog("请选择合成活动", "nb_synth")
            return
        }
        val fireAt = if (immediate) 0L else todayFireAtEpochSec(s.fireH, s.fireM, s.fireS)
        if (!immediate) {
            val late = System.currentTimeMillis() / 1000 - fireAt
            if (late > 3600) {
                pushLog("开火时间已过 ${late}s（>1小时），请改时间或选立即开火", "nb_synth")
                return
            }
            if (late > 1) {
                pushLog("已过开火点 ${late}s · 将立即连打（北京时间 ${"%02d:%02d:%02d".format(s.fireH, s.fireM, s.fireS)}）", "nb_synth")
            } else {
                val wait = fireAt - System.currentTimeMillis() / 1000
                if (wait > 0) {
                    pushLog(
                        "定时北京 ${"%02d:%02d:%02d".format(s.fireH, s.fireM, s.fireS)} · 约${wait}s后开火（抽代理期间超时也不放弃）",
                        "nb_synth",
                    )
                }
            }
        }
        persist()
        _state.update {
            it.fork().apply {
                nbSynthRunning = true
                nbSynthImmediate = immediate
                activeJob = "nb_synth"
                busyMsg = "提取易代理…"
                techMode = "nb_synth"
            }
        }
        viewModelScope.launch {
            val proxyUrl = proxyExtractUrl(s.proxyApi)
            pushLog(
                "启动NB抢合 ${item.name}(${item.code.ifBlank { item.id.toString() }}) · 提前0.8s · 抽${com.ibox.fire.proxy.ProxyPool.SYNTH_EXTRACT_N}" +
                    if (immediate) " · 立即" else "",
                "nb_synth",
            )
            pushLog("易代理抽取 ${com.ibox.fire.proxy.ProxyPool.SYNTH_EXTRACT_N} 条…", "nb_synth")
            val alive = withContext(Dispatchers.IO) {
                runCatching { com.ibox.fire.proxy.ProxyPool.extractAliveForSynth(proxyUrl) }
            }
            var proxies = emptyList<String>()
            alive.onFailure { e ->
                pushLog("代理抽取失败: ${e.message}，改纯本机继续", "nb_synth")
            }
            alive.onSuccess { pool ->
                proxies = pool.proxies
                pushLog("代理就绪 ${proxies.size} | ${pool.detail}", "nb_synth")
                if (proxies.isEmpty()) pushLog("无存活代理，仅本机一路", "nb_synth")
            }
            val workers = (1 + proxies.size).coerceAtLeast(1)
            val cfg = com.ibox.fire.fire.NbSynthConfig(
                token = s.nbToken,
                mergeId = item.id,
                mergeCode = item.code,
                mergeName = item.name,
                quantity = s.qty.toIntOrNull() ?: 1,
                fireAtEpochSec = fireAt,
                proxies = proxies,
                workers = workers,
                earlyS = 0.8,
                durationS = 0.0,
            )
            com.ibox.fire.fire.FireService.pendingNbSynth = cfg
            startSvc(ctx, com.ibox.fire.fire.FireService.ACTION_START_NB_SYNTH)
            _state.update {
                it.fork().apply {
                    busyMsg = if (proxies.isEmpty()) "本机直连开火中" else "本机+易代理开火中"
                }
            }
        }
    }

    // ── NB 捡漏 ──


    private var nbSnipeSearchJob: kotlinx.coroutines.Job? = null

    fun searchNbSnipe(query: String) {
        _state.update { it.fork().apply { nbSnipeSearch = query } }
        val s = _state.value
        if (!s.nbLoggedIn || s.nbToken.isBlank()) return
        val q = query.trim()
        if (q.isBlank()) {
            nbSnipeSearchJob?.cancel()
            _state.update { it.fork().apply { nbSnipeHits = emptyList() } }
            return
        }
        // 纯数字：直接当 product_id（无需联网）
        q.toLongOrNull()?.takeIf { it > 0 }?.let { pid ->
            nbSnipeSearchJob?.cancel()
            _state.update {
                it.fork().apply {
                    nbSnipeHits = listOf(
                        com.ibox.fire.api.NbMarketHit(id = pid, name = "PID $pid"),
                    )
                }
            }
            return
        }
        nbSnipeSearchJob?.cancel()
        nbSnipeSearchJob = viewModelScope.launch {
            delay(350)
            if (_state.value.nbSnipeSearch.trim() != q) return@launch
            val token = _state.value.nbToken
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.ibox.fire.newbee.NewbeeClient(token, proxyUrl = "").marketSearch(q)
                }
            }
            r.onSuccess { hits ->
                _state.update {
                    it.fork().apply {
                    nbSnipeHits = hits.map { h ->
                            com.ibox.fire.api.NbMarketHit(
                                id = h.id,
                                name = h.name,
                                floor = h.floor,
                                image = h.image,
                            )
                        }
                }
                }
                if (hits.isEmpty()) pushLog("未找到「$q」", "nb_snipe")
            }.onFailure { e ->
                pushLog("搜藏品失败: ${e.message}", "nb_snipe")
                _state.update { it.fork().apply { nbSnipeHits = emptyList() } }
            }
        }
    }

    fun pickNbSnipe(hit: com.ibox.fire.api.NbMarketHit) {
        _state.update {
            it.fork().apply {
                    nbSnipePid = hit.id
                    nbSnipeName = hit.name
                    nbSnipeSearch = ""
                    nbSnipeHits = emptyList()
                    nbSnipePrice = hit.floor.filter { c -> c.isDigit() || c == '.' }.ifBlank { it.nbSnipePrice }
                }
        }
    }

    fun clearNbSnipeSelection() {
        if (_state.value.nbSnipeRunning) return
        _state.update { it.fork().apply { nbSnipePid = 0; nbSnipeName = ""; nbSnipeHits = emptyList() } }
    }

    fun startNbSnipeLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.nbLoggedIn || s.nbToken.isBlank()) {
            pushLog("请先登录 NewBee", "nb_snipe")
            return
        }
        if (s.nbSnipePid <= 0) {
            pushLog("请先选择藏品", "nb_snipe")
            return
        }
        val maxPrice = s.nbSnipePrice.toDoubleOrNull()
        if (maxPrice == null || maxPrice <= 0) {
            pushLog("请填写目标价", "nb_snipe")
            return
        }
        val qty = s.nbSnipeQty.toIntOrNull() ?: 0
        if (qty < 1) {
            pushLog("请填写数量", "nb_snipe")
            return
        }
        if (s.nbSnipeAutoPay && s.nbSnipePayPwd.isBlank()) {
            pushLog("开启自动支付需填写支付密码", "nb_snipe")
            return
        }
        val mode = s.nbSnipeMode.lowercase().let {
            if (it in setOf("fast", "batch", "cross")) it else "cross"
        }
        persist()
        val cfg = com.ibox.fire.fire.NbSnipeConfig(
            token = s.nbToken,
            productId = s.nbSnipePid,
            productName = s.nbSnipeName,
            maxPrice = maxPrice,
            quantity = qty,
            buyMode = mode,
            proxy = "",
            autoPay = s.nbSnipeAutoPay,
            payPassword = if (s.nbSnipeAutoPay) s.nbSnipePayPwd else "",
            siteBase = s.siteBase.trimEnd('/'),
        )
        FireService.pendingNbSnipe = cfg
        _state.update {
            it.fork().apply {
                    nbSnipeRunning = true
                    activeJob = "nb_snipe"
                    techMode = "nb_snipe"
                    appPlatform = "newbee"
                    busyMsg = "NB捡漏进行中"
                }
        }
        pushLog(
            "启动本地NB捡漏 pid=${cfg.productId} ≤¥$maxPrice x$qty · $mode" +
                if (cfg.autoPay) " · 自动支付" else "",
            "nb_snipe",
        )
        startSvc(ctx, FireService.ACTION_START_NB_SNIPE)
    }

    // ── ibPro ──

    fun ibLoginByPassword() {
        val s = _state.value
        val account = s.ibAccountInput.trim()
        val pass = s.ibPassInput
        if (account.isBlank() || pass.isBlank()) {
            _state.update { it.fork().apply { ibLoginErr = "请填写账号和密码" } }
            return
        }
        _state.update { it.fork().apply { ibLoginLoading = true; ibLoginErr = "" } }
        viewModelScope.launch {
            val deviceId = ensureIbDeviceId()
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.ibox.fire.ibpro.IbproClient("", deviceId).loginAccount(account, pass)
                }
            }
            r.onFailure { e ->
                _state.update { it.fork().apply { ibLoginLoading = false; ibLoginErr = e.message ?: "登录失败" } }
                return@launch
            }
            val res = r.getOrThrow()
            val token = com.ibox.fire.ibpro.IbproClient.extractTokenFromLogin(res)
            if (token.isBlank()) {
                _state.update {
                    it.fork().apply { ibLoginLoading = false; ibLoginErr = res.msg.ifBlank { "登录失败 code=${res.code}" } }
                }
                return@launch
            }
            val info = res.data.optJSONObject("userinfo") ?: res.data
            val uid = info.optLong("id", 0L)
            val nick = info.optString("nickname").ifBlank { info.optString("username") }.ifBlank { account }
            _state.update {
                it.fork().apply {
                    ibLoggedIn = true
                    ibToken = token
                    ibDeviceId = deviceId
                    ibUid = uid
                    ibNickname = nick
                    ibLoginLoading = false
                    ibLoginErr = ""
                    ibPassInput = ""
                }
            }
            persistIbSession()
            pushLog("ibPro 登录成功 $nick", "ib_presale")
            refreshIbPresaleList(silent = true)
        }
    }

    fun ibLoginByToken() {
        val token = _state.value.ibTokenInput.trim()
        if (token.isBlank()) {
            _state.update { it.fork().apply { ibLoginErr = "Token 为空" } }
            return
        }
        val deviceId = ensureIbDeviceId()
        _state.update {
            it.fork().apply {
                    ibLoggedIn = true
                    ibToken = token
                    ibDeviceId = deviceId
                    ibLoginErr = ""
                    ibTokenInput = ""
                }
        }
        persistIbSession()
        pushLog("已保存 ibPro Token", "ib_presale")
        refreshIbPresaleList(silent = true)
    }

    fun ibLogout() {
        clearIbSessionPrefs()
        _state.update {
            it.fork().apply {
                    ibLoggedIn = false
                    ibToken = ""
                    ibUid = 0
                    ibNickname = ""
                    ibPresaleItems = emptyList()
                    ibPresaleSelected = null
                    ibPresaleRunning = false
                    ibSnipeRunning = false
                    ibBatchRunning = false
                    ibSellRunning = false
                    ibQueryRunning = false
                    ibSnipeGid = 0
                    ibSnipeName = ""
                    ibSnipeHits = emptyList()
                    ibLoginErr = ""
                }
        }
    }

    fun refreshIbPresaleList(silent: Boolean = false) {
        val s = _state.value
        if (!s.ibLoggedIn || s.ibToken.isBlank()) {
            if (!silent) pushLog("请先登录 ibPro", "ib_presale")
            return
        }
        viewModelScope.launch {
            val deviceId = ensureIbDeviceId()
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.ibox.fire.ibpro.IbproClient(s.ibToken, deviceId).saleList()
                }
            }
            r.onSuccess { list ->
                _state.update { it.fork().apply { ibPresaleItems = list } }
                if (!silent) pushLog("发售列表 ${list.size} 条", "ib_presale")
            }.onFailure { e ->
                val msg = e.message.orEmpty()
                if (isIbAuthMessage(msg)) {
                    markIbAuthExpired("登录已失效：${msg.take(40)}", "ib_presale")
                } else if (!silent) {
                    pushLog("发售列表失败: $msg", "ib_presale")
                }
            }
        }
    }

    fun selectIbPresale(item: com.ibox.fire.ibpro.IbSaleItem) {
        _state.update { it.fork().apply { ibPresaleSelected = item } }
        parseStartToHms(item.startTime)?.let { (h, m, sec) ->
            _state.update { it.fork().apply { fireH = h; fireM = m; fireS = sec } }
        }
    }

    fun clearIbPresaleSelection() {
        if (_state.value.ibPresaleRunning) return
        _state.update { it.fork().apply { ibPresaleSelected = null } }
    }

    fun startIbPresaleLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.ibLoggedIn || s.ibToken.isBlank()) {
            pushLog("请先登录 ibPro", "ib_presale")
            return
        }
        val item = s.ibPresaleSelected
        if (item == null) {
            pushLog("请选择发售商品", "ib_presale")
            return
        }
        val fireAt = todayFireAtEpochSec(s.fireH, s.fireM, s.fireS)
        val late = System.currentTimeMillis() / 1000 - fireAt
        if (late > 30) {
            pushLog("开火时间已过 ${late}s，请改时间后再启动", "ib_presale")
            return
        }
        if (s.ibPresaleAutoPay && s.ibPresalePayPwd.isBlank()) {
            pushLog("开启自动支付需填写支付密码", "ib_presale")
            return
        }
        val useProxy = s.ibRoute == "proxy"
        persist()
        persistIbSession()
        val deviceId = ensureIbDeviceId()
        _state.update {
            it.fork().apply {
                    ibPresaleRunning = true
                    activeJob = "ib_presale"
                    busyMsg = if (useProxy) "提取易代理…" else "本机直连准备…"
                    techMode = "ib_presale"
                    appPlatform = "ibpro"
                }
        }
        viewModelScope.launch {
            var proxies = emptyList<String>()
            if (useProxy) {
                val proxyUrl = proxyExtractUrl(s.proxyApi)
                pushLog("易代理抽取 ${ProxyPool.SYNTH_EXTRACT_N} 条…", "ib_presale")
                val alive = withContext(Dispatchers.IO) {
                    runCatching { ProxyPool.extractAliveForSynth(proxyUrl) }
                }
                alive.onFailure { e ->
                    pushLog("代理抽取失败: ${e.message}，改纯本机继续", "ib_presale")
                }
                alive.onSuccess { pool ->
                    proxies = pool.proxies
                    pushLog("代理就绪 ${proxies.size} | ${pool.detail}", "ib_presale")
                }
            }
            val modeHint = if (proxies.isEmpty()) "纯本机" else "本机+易代理×${proxies.size}"
            if (item.batchId <= 0) {
                pushLog(
                    "警告：${item.name} 列表未解析到 batch_id，开火前会再拉列表补齐；仍缺则中止",
                    "ib_presale",
                )
            }
            pushLog(
                "启动$modeHint 抢购 ${item.name} id=${item.id} batch=${item.batchId} x${s.qty}" +
                    if (s.ibPresaleAutoPay) " · 自动支付" else "",
                "ib_presale",
            )
            val cfg = com.ibox.fire.fire.IbPresaleConfig(
                token = s.ibToken,
                deviceId = deviceId,
                goodsId = item.id,
                goodsType = item.goodsType,
                batchId = item.batchId,
                productName = item.name,
                quantity = s.qty.toIntOrNull() ?: 1,
                fireAtEpochSec = fireAt,
                earlyMs = 800,
                durationS = 0.0,
                proxies = proxies,
                autoPay = s.ibPresaleAutoPay,
                payPassword = if (s.ibPresaleAutoPay) s.ibPresalePayPwd else "",
            )
            FireService.pendingIbPresale = cfg
            startSvc(ctx, FireService.ACTION_START_IB_PRESALE)
            _state.update {
                it.fork().apply { busyMsg = if (proxies.isEmpty()) "本机直连开火中" else "本机+易代理开火中" }
            }
        }
    }

    private var ibSnipeSearchJob: kotlinx.coroutines.Job? = null

    fun searchIbSnipe(query: String) {
        _state.update { it.fork().apply { ibSnipeSearch = query } }
        val s = _state.value
        if (!s.ibLoggedIn || s.ibToken.isBlank()) {
            // 仅在有搜索输入时强制回登录卡，避免空串反复清会话
            if (query.isNotBlank()) {
                markIbAuthExpired("请先登录 ibPro", s.techMode.ifBlank { "ib_snipe" })
            }
            return
        }
        val q = query.trim()
        if (q.isBlank()) {
            ibSnipeSearchJob?.cancel()
            _state.update { it.fork().apply { ibSnipeHits = emptyList() } }
            return
        }
        q.toLongOrNull()?.takeIf { it > 0 }?.let { gid ->
            ibSnipeSearchJob?.cancel()
            _state.update {
                it.fork().apply {
                    ibSnipeHits = listOf(
                        com.ibox.fire.ibpro.IbMarketItem(id = gid, name = "ID $gid"),
                    )
                }
            }
            return
        }
        ibSnipeSearchJob?.cancel()
        ibSnipeSearchJob = viewModelScope.launch {
            delay(350)
            if (_state.value.ibSnipeSearch.trim() != q) return@launch
            val token = _state.value.ibToken
            val deviceId = ensureIbDeviceId()
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val hot = com.ibox.fire.ibpro.IbproClient(token, deviceId).marketList("hot", 1, 40)
                    val latest = com.ibox.fire.ibpro.IbproClient(token, deviceId).marketList("latest", 1, 40)
                    (hot + latest).distinctBy { it.id }.filter {
                        it.name.contains(q, ignoreCase = true) || it.id.toString().contains(q)
                    }.take(40)
                }
            }
            r.onSuccess { hits ->
                _state.update { it.fork().apply { ibSnipeHits = hits } }
                if (hits.isEmpty()) pushLog("未找到「$q」", "ib_snipe")
            }.onFailure { e ->
                val msg = e.message.orEmpty()
                if (isIbAuthMessage(msg)) {
                    markIbAuthExpired("登录已失效：${msg.take(40)}", _state.value.techMode.ifBlank { "ib_snipe" })
                } else {
                    pushLog("搜藏品失败: $msg", "ib_snipe")
                    _state.update { it.fork().apply { ibSnipeHits = emptyList() } }
                }
            }
        }
    }

    fun pickIbSnipe(item: com.ibox.fire.ibpro.IbMarketItem) {
        val floor = item.floor.filter { c -> c.isDigit() || c == '.' }
        _state.update {
            it.fork().apply {
                    ibSnipeGid = item.id
                    ibSnipeName = item.name
                    ibSnipeGoodsType = item.goodsType
                    ibSnipeSearch = ""
                    ibSnipeHits = emptyList()
                    ibSnipePrice = floor.ifBlank { it.ibSnipePrice }
                    if (ibBatchPrice.isBlank()) ibBatchPrice = floor
                    if (ibSellPrice.isBlank()) ibSellPrice = floor
                }
        }
    }

    fun clearIbSnipeSelection() {
        val s = _state.value
        if (s.ibSnipeRunning || s.ibBatchRunning || s.ibSellRunning || s.ibQueryRunning) return
        _state.update { it.fork().apply { ibSnipeGid = 0; ibSnipeName = ""; ibSnipeHits = emptyList() } }
    }

    fun startIbSnipeLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.ibLoggedIn || s.ibToken.isBlank()) {
            pushLog("请先登录 ibPro", "ib_snipe")
            return
        }
        if (s.ibSnipeGid <= 0) {
            pushLog("请先选择藏品", "ib_snipe")
            return
        }
        val maxPrice = s.ibSnipePrice.toDoubleOrNull()
        if (maxPrice == null || maxPrice <= 0) {
            pushLog("请填写最高价", "ib_snipe")
            return
        }
        val qty = s.ibSnipeQty.toIntOrNull() ?: 0
        if (qty < 1) {
            pushLog("请填写数量", "ib_snipe")
            return
        }
        if (s.ibSnipeAutoPay && s.ibSnipePayPwd.isBlank()) {
            pushLog("开启自动支付需填写支付密码", "ib_snipe")
            return
        }
        // 捡漏 = 本机批量购买；间隔由滑条控制
        val interval = s.ibSnipeIntervalMs.coerceIn(120, 2000).toLong()
        persist()
        persistIbSession()
        val deviceId = ensureIbDeviceId()
        val cfg = com.ibox.fire.fire.IbSnipeConfig(
            token = s.ibToken,
            deviceId = deviceId,
            goodsId = s.ibSnipeGid,
            goodsType = s.ibSnipeGoodsType,
            goodsName = s.ibSnipeName,
            maxPrice = maxPrice,
            quantity = qty,
            buyMode = "batch",
            intervalMs = interval,
            proxies = emptyList(),
            autoPay = s.ibSnipeAutoPay,
            payPassword = if (s.ibSnipeAutoPay) s.ibSnipePayPwd else "",
        )
        FireService.pendingIbSnipe = cfg
        _state.update {
            it.fork().apply {
                    ibSnipeRunning = true
                    ibSnipeMode = "batch"
                    activeJob = "ib_snipe"
                    techMode = "ib_snipe"
                    appPlatform = "ibpro"
                    busyMsg = "ibPro捡漏进行中"
                }
        }
        pushLog(
            "启动本机批量捡漏 id=${cfg.goodsId} ≤¥$maxPrice x$qty · 间隔${interval}ms" +
                if (cfg.autoPay) " · 自动支付" else "",
            "ib_snipe",
        )
        startSvc(ctx, FireService.ACTION_START_IB_SNIPE)
    }

    fun startIbBatchLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.ibLoggedIn || s.ibToken.isBlank()) {
            pushLog("请先登录 ibPro", "ib_batch")
            return
        }
        if (s.ibSnipeGid <= 0) {
            pushLog("请先选择藏品", "ib_batch")
            return
        }
        val maxPrice = s.ibBatchPrice.ifBlank { s.ibSnipePrice }.toDoubleOrNull()
        if (maxPrice == null || maxPrice <= 0) {
            pushLog("请填写最高价", "ib_batch")
            return
        }
        val qty = s.ibBatchQty.toIntOrNull() ?: 0
        if (qty < 1) {
            pushLog("请填写数量", "ib_batch")
            return
        }
        if (s.ibBatchAutoPay && s.ibBatchPayPwd.isBlank()) {
            pushLog("开启自动支付需填写支付密码", "ib_batch")
            return
        }
        val interval = s.ibBatchIntervalMs.toLongOrNull()?.coerceIn(120L, 2000L) ?: 250L
        val useProxy = s.ibRoute == "proxy"
        persist()
        persistIbSession()
        val deviceId = ensureIbDeviceId()
        _state.update {
            it.fork().apply {
                    ibBatchRunning = true
                    activeJob = "ib_batch"
                    techMode = "ib_batch"
                    appPlatform = "ibpro"
                    busyMsg = if (useProxy) "提取易代理…" else "ibPro批量购买进行中"
                }
        }
        viewModelScope.launch {
            var proxies = emptyList<String>()
            if (useProxy) {
                val proxyUrl = proxyExtractUrl(s.proxyApi)
                val alive = withContext(Dispatchers.IO) {
                    runCatching { ProxyPool.extractAliveForSynth(proxyUrl) }
                }
                alive.onFailure { e -> pushLog("代理抽取失败: ${e.message}，改纯本机", "ib_batch") }
                alive.onSuccess { pool ->
                    proxies = pool.proxies
                    pushLog("代理就绪 ${proxies.size} | ${pool.detail}", "ib_batch")
                }
            }
            val cfg = com.ibox.fire.fire.IbSnipeConfig(
                token = s.ibToken,
                deviceId = deviceId,
                goodsId = s.ibSnipeGid,
                goodsType = s.ibSnipeGoodsType,
                goodsName = s.ibSnipeName,
                maxPrice = maxPrice,
                quantity = qty,
                buyMode = "batch",
                intervalMs = interval,
                proxies = proxies,
                autoPay = s.ibBatchAutoPay,
                payPassword = if (s.ibBatchAutoPay) s.ibBatchPayPwd else "",
            )
            FireService.pendingIbBatch = cfg
            pushLog(
                "启动极速批量 id=${cfg.goodsId} ≤¥$maxPrice x$qty · ${interval}ms" +
                    if (cfg.autoPay) " · 自动支付" else "",
                "ib_batch",
            )
            startSvc(ctx, FireService.ACTION_START_IB_BATCH)
            _state.update { it.fork().apply { busyMsg = "ibPro批量购买进行中" } }
        }
    }

    fun startIbSellLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.ibLoggedIn || s.ibToken.isBlank()) {
            pushLog("请先登录 ibPro", "ib_sell")
            return
        }
        if (s.ibSnipeGid <= 0) {
            pushLog("请先选择藏品", "ib_sell")
            return
        }
        val minPrice = s.ibSellPrice.toDoubleOrNull()
        if (minPrice == null || minPrice <= 0) {
            pushLog("请填写最低卖价", "ib_sell")
            return
        }
        val qty = s.ibSellQty.toIntOrNull() ?: 0
        if (qty < 1) {
            pushLog("请填写数量", "ib_sell")
            return
        }
        if (s.ibSellPayPwd.isBlank()) {
            pushLog("请填写支付密码", "ib_sell")
            return
        }
        var fireAt = 0L
        if (s.ibSellTimed) {
            val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Shanghai"))
            cal.set(java.util.Calendar.HOUR_OF_DAY, s.ibSellFireH)
            cal.set(java.util.Calendar.MINUTE, s.ibSellFireM)
            cal.set(java.util.Calendar.SECOND, s.ibSellFireS)
            cal.set(java.util.Calendar.MILLISECOND, 0)
            fireAt = cal.timeInMillis / 1000
            val now = System.currentTimeMillis() / 1000
            if (fireAt < now - 5) fireAt += 86400
        }
        persist()
        persistIbSession()
        val deviceId = ensureIbDeviceId()
        val cfg = com.ibox.fire.fire.IbSellConfig(
            token = s.ibToken,
            deviceId = deviceId,
            goodsId = s.ibSnipeGid,
            goodsType = s.ibSnipeGoodsType,
            goodsName = s.ibSnipeName,
            minPrice = minPrice,
            quantity = qty,
            payPassword = s.ibSellPayPwd,
            fireAtEpochSec = fireAt,
        )
        FireService.pendingIbSell = cfg
        _state.update {
            it.fork().apply {
                    ibSellRunning = true
                    activeJob = "ib_sell"
                    techMode = "ib_sell"
                    appPlatform = "ibpro"
                    busyMsg = if (fireAt > 0) "定时卖求购等待中" else "ibPro卖求购进行中"
                }
        }
        pushLog("启动卖求购 id=${cfg.goodsId} ≥¥$minPrice x$qty", "ib_sell")
        startSvc(ctx, FireService.ACTION_START_IB_SELL)
    }

    fun startIbQueryLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.ibLoggedIn || s.ibToken.isBlank()) {
            pushLog("请先登录 ibPro", "ib_query")
            return
        }
        if (s.ibSnipeGid <= 0) {
            pushLog("请先选择藏品", "ib_query")
            return
        }
        val depth = s.ibQueryDepth.toIntOrNull()?.coerceIn(20, 5000) ?: 100
        persist()
        persistIbSession()
        val deviceId = ensureIbDeviceId()
        val cfg = com.ibox.fire.fire.IbQueryConfig(
            token = s.ibToken,
            deviceId = deviceId,
            goodsId = s.ibSnipeGid,
            goodsType = s.ibSnipeGoodsType,
            goodsName = s.ibSnipeName,
            depth = depth,
        )
        FireService.pendingIbQuery = cfg
        _state.update {
            it.fork().apply {
                    ibQueryRunning = true
                    activeJob = "ib_query"
                    techMode = "ib_query"
                    appPlatform = "ibpro"
                    busyMsg = "ibPro查挂单进行中"
                }
        }
        pushLog("启动查挂单 id=${cfg.goodsId} 深度$depth", "ib_query")
        startSvc(ctx, FireService.ACTION_START_IB_QUERY)
    }

    // ── 公告锁 ──

    fun startAnnounceLocal(ctx: Context) {
        if (!requireAnnounceVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) {
            pushLog("请先登录 iBox")
            return
        }
        // 时段限制已取消；openNow 仅兼容字段，不再拦截
        if (!s.announceQuota.unlimited && s.announceQuota.remaining <= 0) {
            pushLog("今日公告锁定次数已用完（每天限${s.announceQuota.limit}次）")
            return
        }
        if (s.announceOrderMode == "batch") {
            if ((s.announceMaxPrice.toDoubleOrNull() ?: 0.0) <= 0) {
                pushLog("批量模式请填写钱包余额")
                return
            }
            if ((s.announceMaxCount.toIntOrNull() ?: 0) < 1) {
                pushLog("批量模式请填写数量")
                return
            }
        }
        persist()
        _state.update { it.fork().apply { announceRunning = true; activeJob = "announce"; busyMsg = "公告锁扣次…" } }
        viewModelScope.launch {
            val consumed = withContext(Dispatchers.IO) {
                api.consumeLocal(s.platformToken, "announce_lock")
            }
            consumed.onFailure { e ->
                pushLog("扣次失败: ${e.message}")
                _state.update { it.fork().apply { announceRunning = false; activeJob = ""; busyMsg = "" } }
                return@launch
            }
            consumed.onSuccess { q ->
                _state.update { it.fork().apply { announceQuota = q } }
                pushLog("公告锁已扣次 剩 ${if (q.unlimited) "不限" else "${q.remaining}/${q.limit}"}")
            }
            // 本地模式：发现 + 锁单均本机直连，不抽易代理
            val cfg = com.ibox.fire.fire.AnnounceConfig(
                token = s.token,
                orderMode = s.announceOrderMode,
                maxSinglePrice = s.announceMaxPrice.toDoubleOrNull() ?: 0.0,
                maxCount = s.announceMaxCount.toIntOrNull() ?: 1,
                durationS = 0.0, // 不限时；旧默认 1h 会自动停
                pollMs = 300,
                discoverProxy = "",
                s1SearchBase = s.siteBase.trimEnd('/'),
            )
            pushLog("公告发现本机直连（不走代理）")
            FireService.pendingAnnounce = cfg
            startSvc(ctx, FireService.ACTION_START_ANNOUNCE)
            _state.update { it.fork().apply { busyMsg = "本地公告锁定中" } }
        }
    }

    // ── 藏品搜索（内存索引秒开，对齐网站 fast-index） ──
    private var fastIndex: List<com.ibox.fire.api.CollHit> = emptyList()
    private var fastIndexReady = false
    private var recentOffset = 0
    private val recentPage = 20

    fun ensureFastIndex(force: Boolean = false) {
        if (!force && fastIndexReady && fastIndex.isNotEmpty()) return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { api.fetchFastIndex() }
            r.onSuccess { list ->
                fastIndex = list
                fastIndexReady = list.isNotEmpty()
            }
        }
    }

    private fun localFilterByName(q: String, limit: Int = 30): List<com.ibox.fire.api.CollHit> {
        val needle = q.trim()
        if (needle.isEmpty()) return emptyList()
        val lower = needle.lowercase()
        val prefix = mutableListOf<com.ibox.fire.api.CollHit>()
        val mid = mutableListOf<com.ibox.fire.api.CollHit>()
        for (it in fastIndex) {
            val nm = it.name
            when {
                nm.startsWith(needle) || nm.lowercase().startsWith(lower) -> prefix.add(it)
                nm.contains(needle) || nm.lowercase().contains(lower) -> mid.add(it)
            }
        }
        val rank = compareByDescending<com.ibox.fire.api.CollHit> { it.consignmentStatus }
            .thenByDescending { it.id }
        return (prefix.sortedWith(rank) + mid.sortedWith(rank)).take(limit)
    }

    fun searchColl(q: String, forMarker: Boolean = false) {
        _state.update {
            if (forMarker) it.fork().apply { sweepMarkerSearch = q }
            else it.fork().apply { collSearch = q; collSearchMode = "query"; collRecentHasMore = false }
        }
        if (q.trim().isEmpty()) {
            _state.update {
                if (forMarker) it.fork().apply { sweepMarkerHits = emptyList() }
                else it.fork().apply { collHits = emptyList() }
            }
            return
        }
        // 内存索引已热：同步过滤
        if (!forMarker && fastIndexReady && fastIndex.isNotEmpty()) {
            val local = localFilterByName(q)
            _state.update { it.fork().apply { collHits = local } }
            if (local.size < 3) {
                viewModelScope.launch {
                    val r = withContext(Dispatchers.IO) { api.searchCollections(q, live = true) }
                    r.onSuccess { list ->
                        if (_state.value.collSearch.trim() == q.trim()) {
                            _state.update { it.fork().apply { collHits = list.take(30).filter { h -> h.id > 0 } } }
                        }
                    }
                }
            }
            return
        }
        viewModelScope.launch {
            ensureFastIndex()
            val r = withContext(Dispatchers.IO) { api.searchCollections(q, live = false) }
            r.onSuccess { list ->
                _state.update {
                    if (forMarker) it.fork().apply { sweepMarkerHits = list.take(20) }
                    else it.fork().apply { collHits = list.take(20) }
                }
            }
        }
    }

    fun fetchRecentCollections(reset: Boolean = true) {
        viewModelScope.launch {
            if (reset) {
                _state.update {
                    it.fork().apply {
                        collRecentLoading = true
                        collSearchMode = "recent"
                        collSearch = ""
                        collHits = emptyList()
                    }
                }
                recentOffset = 0
            } else {
                if (!_state.value.collRecentHasMore || _state.value.collRecentLoading) return@launch
                _state.update { it.fork().apply { collRecentLoading = true } }
            }
            if (!fastIndexReady || fastIndex.isEmpty()) {
                val idx = withContext(Dispatchers.IO) { api.fetchFastIndex() }
                idx.onSuccess {
                    fastIndex = it
                    fastIndexReady = it.isNotEmpty()
                }
            }
            var rows = if (fastIndexReady) {
                fastIndex.filter { it.consignmentStatus == 1 }
                    .drop(if (reset) 0 else recentOffset)
                    .take(recentPage)
            } else emptyList()
            if (rows.isEmpty() && reset) {
                val r = withContext(Dispatchers.IO) { api.recentCollections(0, recentPage, refresh = false) }
                rows = r.getOrElse { emptyList() }
            }
            recentOffset = (if (reset) 0 else recentOffset) + rows.size
            _state.update {
                it.fork().apply {
                    collHits = if (reset) rows else collHits + rows
                    collRecentHasMore = rows.size >= recentPage
                    collRecentLoading = false
                    collSearchMode = "recent"
                }
            }
            if (reset) ensureFastIndex()
        }
    }

    fun pickColl(hit: com.ibox.fire.api.CollHit, target: String) {
        when (target) {
            "buy" -> _state.update { it.fork().apply {
                    buyGid = hit.id
                    buyCname = hit.name
                    collHits = emptyList()
                    collSearch = hit.name
                } }
            "sell" -> _state.update { it.fork().apply {
                    sellGid = hit.id
                    sellCname = hit.name
                    collHits = emptyList()
                    collSearch = hit.name
                } }
            "precision" -> {
                _state.update {
                    it.fork().apply {
                    precisionGid = hit.id
                    precisionCname = hit.name
                    collHits = emptyList()
                    collSearch = hit.name
                    precisionSelectedOrder = null
                    precisionHoldings = emptyList()
                    precisionSelectedHoldingId = 0
                    precisionResult = ""
                    precisionOrders = emptyList()
                    precisionOrdersTotal = 0
                    precisionOrdersPage = 1
                }
                }
                loadPrecisionOrders(1)
            }
            "batch" -> _state.update { it.fork().apply {
                    batchGid = hit.id
                    batchCname = hit.name
                    collHits = emptyList()
                    collSearch = hit.name
                } }
            "query" -> _state.update {
                it.fork().apply {
                    queryGid = hit.id
                    queryCname = hit.name
                    collHits = emptyList()
                    collSearch = hit.name
                    queryTiers = emptyList()
                    queryScanned = 0
                    queryApiTotal = 0
                    queryProgressMsg = ""
                }
            }
            "sweep" -> _state.update { it.fork().apply {
                    sweepGid = hit.id
                    sweepCname = hit.name
                    collHits = emptyList()
                    collSearch = hit.name
                } }
            "sweepMarker" -> {
                _state.update {
                    it.fork().apply {
                    sweepMarkerGid = hit.id
                    sweepMarkerCname = hit.name
                    sweepMarkerHits = emptyList()
                    sweepMarkerSearch = hit.name
                }
                }
                clearSweepSeller()
                loadMarkerOrders(reset = true)
            }
        }
    }

    fun clearPrecision() {
        _state.update {
            it.fork().apply {
                    precisionGid = 0
                    precisionCname = ""
                    precisionOrders = emptyList()
                    precisionOrdersTotal = 0
                    precisionOrdersPage = 1
                    precisionSelectedOrder = null
                    precisionHoldings = emptyList()
                    precisionSelectedHoldingId = 0
                    precisionUuid = ""
                    precisionResult = ""
                    collSearch = ""
                    collHits = emptyList()
                }
        }
    }

    fun setPrecisionUuid(v: String) {
        _state.update { it.fork().apply { precisionUuid = v } }
    }

    fun loadPrecisionOrders(page: Int = 1) {
        val s = _state.value
        if (!s.iboxLoggedIn || s.precisionGid <= 0) return
        _state.update { it.fork().apply { precisionOrdersLoading = true; precisionResult = "" } }
        viewModelScope.launch {
            val cur = _state.value
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.ibox.fire.fire.PrecisionBrowse.purchaseOrders(cur.token, cur.precisionGid, page)
                }
            }
            r.onSuccess { page ->
                _state.update {
                    val dedup = page.orders.distinctBy { o -> o.id }
                    it.fork().apply {
                    precisionOrders = dedup
                    precisionOrdersTotal = page.total
                    precisionOrdersPage = page.page
                    precisionOrdersLoading = false
                }
                }
            }.onFailure { e ->
                _state.update {
                    it.fork().apply {
                    precisionOrdersLoading = false
                    precisionResult = e.message ?: "求购列表失败"
                }
                }
                pushLog(e.message ?: "求购列表失败", "precision")
            }
        }
    }

    fun selectPrecisionOrder(order: com.ibox.fire.fire.PrecisionOrder) {
        _state.update {
            it.fork().apply {
                    precisionSelectedOrder = order
                    precisionSelectedHoldingId = 0
                    precisionResult = ""
                }
        }
    }

    fun loadPrecisionHoldings() {
        val s = _state.value
        if (!s.iboxLoggedIn || s.precisionGid <= 0) return
        _state.update { it.fork().apply { precisionHoldingsLoading = true; precisionResult = "" } }
        viewModelScope.launch {
            val cur = _state.value
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.ibox.fire.fire.PrecisionBrowse.holdings(cur.token, cur.precisionGid)
                }
            }
            r.onSuccess { items ->
                _state.update {
                    it.fork().apply {
                    precisionHoldings = items
                    precisionHoldingsLoading = false
                    precisionSelectedHoldingId = items.firstOrNull()?.id ?: 0
                    precisionResult = if (items.isEmpty()) "无持仓" else ""
                }
                }
            }.onFailure { e ->
                _state.update {
                    it.fork().apply {
                    precisionHoldingsLoading = false
                    precisionResult = e.message ?: "加载失败"
                }
                }
            }
        }
    }

    fun selectPrecisionHolding(id: Long) {
        _state.update { it.fork().apply { precisionSelectedHoldingId = id } }
    }

    fun searchPrecisionUuid() {
        val s = _state.value
        val uuid = s.precisionUuid.trim()
        if (uuid.isEmpty()) {
            _state.update { it.fork().apply { precisionResult = "请输入求购订单号" } }
            return
        }
        if (!s.iboxLoggedIn) {
            _state.update { it.fork().apply { precisionResult = "请先登录 iBox" } }
            return
        }
        if (s.precisionGid <= 0) {
            _state.update { it.fork().apply { precisionResult = "请先选择藏品" } }
            return
        }
        _state.update { it.fork().apply { precisionUuidLoading = true; precisionResult = "搜索中..." } }
        viewModelScope.launch {
            val cur = _state.value
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.ibox.fire.fire.PrecisionBrowse.findByUuid(
                        cur.token,
                        cur.precisionGid,
                        uuid,
                    ) { msg ->
                        // 进度在 IO 线程；只改文案，避免命中后立刻拉整页把 UI 打崩
                        _state.update { it.fork().apply { precisionResult = msg } }
                    }
                }
            }
            r.onSuccess { (found, page) ->
                if (found != null) {
                    _state.update {
                        val rest = it.precisionOrders.filter { o -> o.id != found.id }
                        it.fork().apply {
                    precisionSelectedOrder = found
                    precisionOrders = listOf(found) + rest
                    precisionSelectedHoldingId = 0
                    precisionUuidLoading = false
                    precisionResult = "已匹配: ¥${found.price}"
                    precisionOrdersPage = page.coerceAtLeast(1)
                }
                    }
                } else {
                    _state.update {
                        it.fork().apply {
                    precisionUuidLoading = false
                    precisionResult = "未找到（确认藏品与订单号是否对应）"
                }
                    }
                }
            }.onFailure { e ->
                val msg = e.message.orEmpty()
                _state.update {
                    it.fork().apply {
                    precisionUuidLoading = false
                    precisionResult = when {
                            msg.startsWith("未找到") -> msg
                            msg.isNotBlank() -> msg
                            else -> "搜索失败"
                        }
                }
                }
            }
        }
    }

    fun doPrecisionSell() {
        if (!requireVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) { _state.update { it.fork().apply { precisionResult = "请先登录 iBox" } }; return }
        val order = s.precisionSelectedOrder
        if (order == null) { _state.update { it.fork().apply { precisionResult = "请选求购单" } }; return }
        if (order.orderRelationId <= 0) { _state.update { it.fork().apply { precisionResult = "求购单缺 relationId" } }; return }
        val holdId = s.precisionSelectedHoldingId
        if (holdId <= 0) { _state.update { it.fork().apply { precisionResult = "请选藏品" } }; return }
        if (s.consignPwd.isBlank()) { _state.update { it.fork().apply { precisionResult = "请输入寄售密码" } }; return }
        if (s.precisionRunning) return
        _state.update { it.fork().apply { precisionRunning = true; precisionResult = "执行中..."; techMode = "precision" } }
        viewModelScope.launch {
            val cur = _state.value
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.ibox.fire.fire.PrecisionBrowse.sell(
                        cur.token,
                        order.id,
                        order.orderRelationId,
                        holdId,
                        cur.consignPwd,
                    )
                }
            }
            r.onSuccess { (ok, msg) ->
                _state.update { st ->
                    val holdings = if (ok) st.precisionHoldings.filter { it.id != holdId } else st.precisionHoldings
                    st.fork().apply {
                    precisionRunning = false
                    precisionResult = if (ok) "成功!" else msg
                    precisionHoldings = holdings
                    precisionSelectedHoldingId = if (ok) (holdings.firstOrNull()?.id ?: 0) else st.precisionSelectedHoldingId
                }
                }
                pushLog(if (ok) "精准卖出成功 ¥${order.price}" else msg, "precision")
            }.onFailure { e ->
                _state.update {
                    it.fork().apply { precisionRunning = false; precisionResult = "错误: ${e.message ?: ""}" }
                }
                pushLog(e.message ?: "精准卖出异常", "precision")
            }
        }
    }

    private suspend fun prepareProxy(minWant: Int = 1): String? {
        val proxyUrl = proxyExtractUrl(_state.value.proxyApi)
        val pool = withContext(Dispatchers.IO) {
            runCatching { ProxyPool.extractFewAlive(proxyUrl, minWant.coerceAtLeast(1)) }
        }
        if (pool.isFailure) {
            pushLog("代理失败: ${pool.exceptionOrNull()?.message}")
            return null
        }
        val p = pool.getOrThrow()
        if (p.proxies.isEmpty()) {
            pushLog("无存活代理")
            return null
        }
        pushLog("代理就绪 ${p.proxies.size} | ${p.detail}")
        return p.proxies.first()
    }

    /** 任意本地开火前确保后台总开关已开（公告锁/捡漏/上下架等共用） */
    private fun ensureBackgroundForFire(ctx: Context, logKind: String = "") {
        val bg = BackgroundPrefs.get(ctx)
        if (!bg.enabled) {
            bg.enabled = true
            _state.update { it.fork().apply { backgroundEnabled = true; bgPromptDismissed = true } }
            pushLog("已自动开启后台模式", logKind.ifBlank { _state.value.techMode })
        }
        KeepAliveService.ensureAlive(ctx)
        refreshSegSnipeBatteryOk()
    }

    private fun startSvc(ctx: Context, action: String) {
        ensureBackgroundForFire(ctx)
        val intent = Intent(ctx, FireService::class.java).setAction(action)
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(intent)
        else ctx.startService(intent)
    }

    fun dismissBgPrompt() {
        _state.update { it.fork().apply { bgPromptDismissed = true } }
    }

    fun startBuyLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) { pushLog("请先登录 iBox", "buy"); return }
        if (s.buyGid <= 0) { pushLog("请搜索并选择藏品", "buy"); return }
        val price = s.buyPrice.toDoubleOrNull() ?: 0.0
        if (price <= 0) { pushLog("请填写目标价", "buy"); return }
        val qty = s.buyQty.toIntOrNull() ?: 0
        if (qty < 1) { pushLog("请填写数量", "buy"); return }
        if (s.buyAutoPay && s.buyPayPwd.isBlank()) { pushLog("开启自动支付需填写支付密码", "buy"); return }
        persist()
        _state.update { it.fork().apply {
                    buyRunning = true
                    activeJob = "buy"
                    techMode = "buy"
                    busyMsg = "捡漏准备中"
                } }
        viewModelScope.launch {
            // 捡漏本机直连，不要求易代理（仅抢合/抢购需要）
            FireService.pendingBuy = com.ibox.fire.fire.BuyConfig(
                token = s.token,
                groupId = s.buyGid,
                collectionName = s.buyCname,
                targetPrice = price,
                quantity = qty,
                buyMode = s.buyMode,
                batchIntervalS = (s.buyBatchInterval.toDoubleOrNull() ?: 6.0).coerceAtLeast(1.0),
                proxy = "",
                autoPay = s.buyAutoPay,
                payPassword = s.buyPayPwd,
            )
            startSvc(ctx, FireService.ACTION_START_BUY)
            _state.update { it.fork().apply { busyMsg = "本地捡漏中" } }
        }
    }

    fun refreshSegSnipeBatteryOk() {
        val ctx = getApplication<Application>()
        _state.update { it.fork().apply { segSnipeBatteryOk = BatteryOpt.isIgnoring(ctx) } }
    }

    /** 从通知点回 / onResume：同步后台运行态，切到对应页，绝不停止服务 */
    fun syncBackgroundState(ctx: Context) {
        val bg = BackgroundPrefs.get(ctx)
        val aw = AlertWatchStore.get(ctx)
        val segRunning = KeepAliveService.engineRunning || (bg.segSnipeActive && KeepAliveService.isServiceAlive(ctx))
        val pushRunning = KeepAliveService.alertWatchRunning || (bg.enabled && aw.anyWatchEnabled && KeepAliveService.isServiceAlive(ctx))
        _state.update {
            it.fork().apply {
                    backgroundEnabled = bg.enabled
                    segSnipeRunning = segRunning || (it.segSnipeRunning && KeepAliveService.isServiceAlive(ctx))
                    pushWatchRunning = pushRunning
                    pushMarketWatchEnabled = aw.marketWatchEnabled
                    pushPriceAlertEnabled = aw.priceAlertWatchEnabled
                    pushAnnounceEnabled = aw.announcePushEnabled
                    pushDiscoverEnabled = aw.discoverPushEnabled
                    busyMsg = when {
                    segRunning -> "全盘捡漏中"
                    pushRunning -> "推送监视中"
                    else -> it.busyMsg
                }
                    activeJob = when {
                    segRunning -> "seg_snipe"
                    pushRunning -> "push_watch"
                    else -> it.activeJob
                }
                }
        }
        refreshSegSnipeBatteryOk()
    }

    fun onOpenedFromKeepAlive(preferredMode: String = "") {
        val bg = BackgroundPrefs.get(getApplication())
        val aw = AlertWatchStore.get(getApplication())
        val segRunning = KeepAliveService.engineRunning || bg.segSnipeActive
        val pushRunning = KeepAliveService.alertWatchRunning || (bg.enabled && aw.anyWatchEnabled)
        val mode = when {
            preferredMode in setOf("price_alert", "announce_push", "discover_push", "market_push") -> preferredMode
            preferredMode == "push_watch" || (!segRunning && pushRunning) -> "market_push"
            else -> "seg_snipe"
        }
        _state.update {
            it.fork().apply {
                    techMode = mode
                    appPlatform = "ibox"
                    segSnipeRunning = segRunning
                    pushWatchRunning = pushRunning
                    pushMarketWatchEnabled = aw.marketWatchEnabled
                    pushPriceAlertEnabled = aw.priceAlertWatchEnabled
                    pushAnnounceEnabled = aw.announcePushEnabled
                    pushDiscoverEnabled = aw.discoverPushEnabled
                    backgroundEnabled = bg.enabled
                    activeJob = when {
                    segRunning -> "seg_snipe"
                    pushRunning -> "push_watch"
                    else -> it.activeJob
                }
                    busyMsg = when {
                    segRunning -> "全盘捡漏中"
                    pushRunning -> "推送监视中"
                    else -> it.busyMsg
                }
                }
        }
        pushLog(
            if (mode == "push_watch") "已从通知返回 · 异动监视继续"
            else if (segRunning) "已从通知返回 · 盯盘继续运行"
            else "已从通知返回",
            mode,
        )
    }

    /**
     * 从官方 H5 顶栏打开某功能；带入 GID 时优先用中文藏品名（必要时搜索解析）。
     * @param onReady 名称解析完成后回调（回传最终展示名）
     */
    fun openTechFromExternal(
        mode: String,
        groupId: Long = 0L,
        groupName: String = "",
        onReady: ((String) -> Unit)? = null,
    ) {
        val allowed = setOf(
            "buy", "query_consignment", "query_purchase", "seg_snipe",
            "holdings", "sell", "batch", "sweep", "records",
        )
        val m = mode.ifBlank { "buy" }.let { if (it in allowed) it else "buy" }
        setTechMode(m)
        if (groupId <= 0L) {
            if (m == "records") {
                _state.update {
                    it.fork().apply {
                    tradeGid = 0
                    tradeCname = ""
                    tradeRecords = emptyList()
                    tradeErr = "请先打开某个藏品"
                    tradeLoading = false
                    tradeHasMore = false
                }
                }
            }
            pushLog("已从官方 H5 打开 · 请搜索藏品", m)
            onReady?.invoke("")
            return
        }
        // 先用提示名占位，避免浮层空白；解析完成后再写成中文名
        val hint = sanitizeAlbumName(groupName)
        applyExternalAlbum(m, groupId, hint.ifBlank { "解析中…" })
        viewModelScope.launch {
            val resolved = resolveAlbumName(groupId, hint)
            applyExternalAlbum(m, groupId, resolved)
            pushLog("已从官方 H5 打开 · $resolved ($groupId)", m)
            if (m == "records") {
                loadTradeRecords(reset = true)
            }
            onReady?.invoke(resolved)
        }
    }

    /** 爬仓详情内嵌成交：只写 tradeGid，不切科技页 mode */
    fun prepareTradeRecords(groupId: Long, groupName: String) {
        if (groupId <= 0L) return
        _state.update {
            it.fork().apply {
                tradeGid = groupId
                tradeCname = groupName
                queryGid = groupId
                queryCname = groupName
            }
        }
        loadTradeRecords(reset = true)
    }

    fun loadTradeRecords(reset: Boolean = false) {
        val s0 = _state.value
        val gid = s0.tradeGid.takeIf { it > 0 } ?: s0.queryGid.takeIf { it > 0 } ?: s0.buyGid
        val name = s0.tradeCname.ifBlank { s0.queryCname }.ifBlank { s0.buyCname }
        if (gid <= 0L) {
            _state.update {
                it.fork().apply {
                    tradeErr = "请先打开某个藏品"
                    tradeLoading = false
                    tradeLoadingMore = false
                    tradeRecords = if (reset) emptyList() else it.tradeRecords
                }
            }
            return
        }
        if (!reset && (s0.tradeLoadingMore || !s0.tradeHasMore)) return
        if (reset && s0.tradeLoading) return
        val page = if (reset) 1 else s0.tradePage + 1
        _state.update {
            it.fork().apply {
                    tradeGid = gid
                    tradeCname = name
                    tradeLoading = reset
                    tradeLoadingMore = !reset
                    tradeErr = if (reset) "" else it.tradeErr
                }
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                api.fetchTradeRecords(gid, name, page = page, limit = 20)
            }
            result.fold(
                onSuccess = { pageData ->
                    _state.update { cur ->
                        val merged = if (reset) {
                            pageData.records
                        } else {
                            val seen = cur.tradeRecords.map {
                                it.tradeId.ifBlank { "${it.date}-${it.time}-${it.tokenId}-${it.price}" }
                            }.toMutableSet()
                            cur.tradeRecords + pageData.records.filter { row ->
                                val k = row.tradeId.ifBlank { "${row.date}-${row.time}-${row.tokenId}-${row.price}" }
                                seen.add(k)
                            }
                        }
                        val err = when {
                            pageData.dingheOffline && merged.isEmpty() ->
                                pageData.note.ifBlank { "盯盒登录已失效" }
                            else -> ""
                        }
                        cur.fork().apply {
                    tradeRecords = merged
                    tradeQty24h = pageData.qty24h.ifBlank { if (reset) "" else cur.tradeQty24h }
                    tradeAmount24h = pageData.amount24h.ifBlank { if (reset) "" else cur.tradeAmount24h }
                    tradeLastPrice = pageData.lastPrice.ifBlank { if (reset) "" else cur.tradeLastPrice }
                    tradeUpdatedAt = pageData.updatedAt.ifBlank { cur.tradeUpdatedAt }
                    tradeSource = pageData.source.ifBlank { cur.tradeSource }
                    tradePage = page
                    tradeHasMore = pageData.hasMore && pageData.source == "dinghe"
                    tradeLoading = false
                    tradeLoadingMore = false
                    tradeErr = err
                }
                    }
                },
                onFailure = { e ->
                    val msg = e.message.orEmpty()
                    _state.update {
                        it.fork().apply {
                    tradeLoading = false
                    tradeLoadingMore = false
                    tradeErr = when {
                                msg.contains("timeout", true) -> "加载超时，请重试"
                                msg.isNotBlank() -> msg.take(80)
                                else -> "加载失败"
                            }
                }
                    }
                },
            )
        }
    }

    private fun sanitizeAlbumName(raw: String): String {
        var s = raw.replace(Regex("""\s+"""), " ").trim()
        if (s.isBlank()) return ""
        s = s.replace(Regex("""\s*[-|·—]\s*iBox.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^iBox\s*[-|·—]\s*""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (s.equals("ibox", true) || s.all { it.isDigit() } ||
            s.matches(Regex("""(?i)GID\s*\d+""")) || s == "解析中…"
        ) {
            return ""
        }
        return s.take(48)
    }

    private suspend fun resolveAlbumName(groupId: Long, hint: String): String {
        val cleaned = sanitizeAlbumName(hint)
        if (cleaned.isNotBlank()) return cleaned

        // 1) 官方公开藏品详情（按 GID，需 iBox 票；站内 search 对纯数字无效）
        val token = _state.value.token.trim()
        if (token.isNotBlank()) {
            val fromSail = withContext(Dispatchers.IO) {
                runCatching {
                    val client = IboxClient(token, deviceIdMode = DeviceIdMode.STABLE_MD5)
                    val data = client.get("/public-service/digital-collection-groups/$groupId")
                    if (data.optLong("code", -1) != 0L) return@runCatching ""
                    val dataObj = data.optJSONObject("data")
                    val coll = dataObj?.optJSONObject("digitalCollectionGroup") ?: dataObj
                    sanitizeAlbumName(
                        coll?.optString("name").orEmpty()
                            .ifBlank { coll?.optString("groupName").orEmpty() }
                            .ifBlank { coll?.optString("title").orEmpty() },
                    )
                }.getOrNull().orEmpty()
            }
            if (fromSail.isNotBlank()) return fromSail
        }

        // 2) 站内索引兜底（仅精确 id 命中；跳过「未找到」占位）
        val hits = withContext(Dispatchers.IO) {
            api.searchCollections(groupId.toString()).getOrNull().orEmpty()
        }
        val exact = hits.firstOrNull { it.id == groupId }?.name?.let { sanitizeAlbumName(it) }
        if (!exact.isNullOrBlank()) return exact
        return "GID $groupId"
    }

    private fun applyExternalAlbum(mode: String, groupId: Long, name: String) {
        when (mode) {
            "buy" -> _state.update {
                it.fork().apply {
                    buyGid = groupId
                    buyCname = name
                    collHits = emptyList()
                    collSearch = name
                }
            }
            "query_consignment", "query_purchase", "query" -> _state.update {
                it.fork().apply {
                    queryGid = groupId
                    queryCname = name
                    queryKind = if (mode == "query_purchase") "purchase" else "consignment"
                    queryTiers = emptyList()
                    queryScanned = 0
                    queryApiTotal = 0
                    queryProgressMsg = ""
                    collHits = emptyList()
                    collSearch = name
                }
            }
            "records" -> _state.update {
                it.fork().apply {
                    tradeGid = groupId
                    tradeCname = name
                    queryGid = groupId
                    queryCname = name
                    collHits = emptyList()
                    collSearch = name
                }
            }
            "sweep" -> _state.update {
                it.fork().apply {
                    sweepGid = groupId
                    sweepCname = name
                    collHits = emptyList()
                    collSearch = name
                }
            }
            "sell" -> _state.update {
                it.fork().apply {
                    sellGid = groupId
                    sellCname = name
                    collHits = emptyList()
                    collSearch = name
                }
            }
            "batch" -> _state.update {
                it.fork().apply {
                    batchGid = groupId
                    batchCname = name
                    collHits = emptyList()
                    collSearch = name
                }
            }
            else -> Unit
        }
    }

    /**
     * 后台模式总开关（对齐笔记「已启用后台」）：
     * 开 → 常驻前台服务 + 可锁屏，覆盖公告锁/捡漏/盯盘/上下架等；
     * 关 → 停止 KeepAlive 与全部本地开火任务。
     */
    fun setBackgroundEnabled(ctx: Context, enabled: Boolean) {
        val bg = BackgroundPrefs.get(ctx)
        if (enabled) {
            if (!requireVip()) return
            refreshSegSnipeBatteryOk()
            if (!BatteryOpt.isIgnoring(ctx)) {
                BatteryOpt.requestIgnore(ctx)
            }
            bg.enabled = true
            KeepAliveService.ensureAlive(ctx)
            syncAlertWatchCredentials()
            if (AlertWatchStore.get(ctx).anyWatchEnabled) {
                KeepAliveService.startAlertWatch(ctx)
            }
            _state.update {
                val aw = AlertWatchStore.get(ctx)
                it.fork().apply {
                    backgroundEnabled = true
                    bgPromptDismissed = true
                    pushWatchRunning = KeepAliveService.alertWatchRunning || aw.anyWatchEnabled
                    pushMarketWatchEnabled = aw.marketWatchEnabled
                    pushPriceAlertEnabled = aw.priceAlertWatchEnabled
                    pushAnnounceEnabled = aw.announcePushEnabled
                    pushDiscoverEnabled = aw.discoverPushEnabled
                }
            }
            pushLog("后台模式已开启 · 状态栏「iBox科技正在运行」· 全功能共用", _state.value.techMode)
        } else {
            bg.enabled = false
            bg.clearSegSnipe()
            AlertWatchStore.get(ctx).apply {
                marketWatchEnabled = false
                priceAlertWatchEnabled = false
                announcePushEnabled = false
                discoverPushEnabled = false
            }
            KeepAliveService.stop(ctx)
            // 关掉总开关时停掉所有本地任务
            val intent = Intent(ctx, FireService::class.java).setAction(FireService.ACTION_STOP)
            ctx.startService(intent)
            _state.update { s ->
                clearRunning(s, null).fork().apply {
                    backgroundEnabled = false
                    pushMarketWatchEnabled = false
                    pushPriceAlertEnabled = false
                    pushAnnounceEnabled = false
                    pushDiscoverEnabled = false
                }
            }
            pushLog("后台模式已关闭 · 本地任务已全部停止", _state.value.techMode)
        }
    }

    fun loadSegmentSnipeSegments(silent: Boolean = false) {
        val s = _state.value
        if (!s.iboxLoggedIn) {
            if (!silent) pushLog("请先登录 iBox", "seg_snipe")
            return
        }
        if (s.segSnipeSegmentsLoading) return
        _state.update { it.fork().apply { segSnipeSegmentsLoading = true } }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val client = IboxClient(s.token, deviceIdMode = DeviceIdMode.STABLE_MD5)
                    SegmentSnipeEngine.loadSegments(client)
                }
            }
            r.onSuccess { list ->
                _state.update { st ->
                    val picked = if (st.segSnipeSegmentId >= 0 && list.any { it.id == st.segSnipeSegmentId }) {
                        st.segSnipeSegmentId to st.segSnipeSegmentName
                    } else {
                        val first = list.firstOrNull()
                        (first?.id ?: -1) to (first?.name.orEmpty())
                    }
                    st.fork().apply {
                    segSnipeSegments = list
                    segSnipeSegmentsLoading = false
                    segSnipeSegmentId = picked.first
                    segSnipeSegmentName = picked.second
                }
                }
                if (!silent) pushLog("已加载 ${list.size} 个板块", "seg_snipe")
            }.onFailure { e ->
                _state.update { it.fork().apply { segSnipeSegmentsLoading = false } }
                if (!silent) pushLog("板块加载失败: ${e.message}", "seg_snipe")
            }
        }
    }

    fun selectSegmentSnipe(id: Int, name: String) {
        _state.update { it.fork().apply { segSnipeSegmentId = id; segSnipeSegmentName = name } }
    }

    fun startSegSnipeLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) { pushLog("请先登录 iBox", "seg_snipe"); return }
        if (s.segSnipeSegmentId < 0) { pushLog("请选择板块", "seg_snipe"); return }
        val intervalSec = s.segSnipeIntervalSec.toDoubleOrNull() ?: 0.0
        if (intervalSec < 1.0 || intervalSec > 60.0) {
            pushLog("间隔请填 1～60 秒", "seg_snipe"); return
        }
        val drop = s.segSnipeDropPct.toDoubleOrNull() ?: 0.0
        if (drop < 0.1) { pushLog("跌幅请 ≥ 0.1%", "seg_snipe"); return }
        val qty = s.segSnipeQty.toIntOrNull() ?: 0
        if (qty < 1) { pushLog("数量请 ≥ 1", "seg_snipe"); return }
        val maxOk = s.segSnipeMaxSuccess.toIntOrNull() ?: 0
        if (maxOk < 1) { pushLog("成功上限请 ≥ 1", "seg_snipe"); return }
        if (s.segSnipeAutoPay && s.segSnipePayPwd.isBlank()) {
            pushLog("开启自动支付需填写支付密码", "seg_snipe"); return
        }
        refreshSegSnipeBatteryOk()
        if (!BatteryOpt.isIgnoring(ctx)) {
            pushLog("建议先关闭电池优化，锁屏更稳", "seg_snipe")
            BatteryOpt.requestIgnore(ctx)
        }
        ensureBackgroundForFire(ctx, "seg_snipe")
        persist()
        _state.update {
            it.fork().apply {
                    segSnipeRunning = true
                    backgroundEnabled = true
                    bgPromptDismissed = true
                    activeJob = "seg_snipe"
                    techMode = "seg_snipe"
                    busyMsg = "板块盯盘准备中"
                }
        }
        viewModelScope.launch {
            val maxPrice = s.segSnipeMaxPrice.trim().toDoubleOrNull()?.takeIf { it > 0 }
            val cfg = SegmentSnipeConfig(
                token = s.token,
                segmentId = s.segSnipeSegmentId,
                segmentName = s.segSnipeSegmentName,
                intervalMs = (intervalSec * 1000).toLong(),
                dropPercent = drop,
                maxBuyPrice = maxPrice,
                quantity = qty,
                maxSuccess = maxOk.coerceAtLeast(1),
                autoPay = s.segSnipeAutoPay,
                payPassword = s.segSnipePayPwd,
                proxy = "",
            )
            KeepAliveService.startSegSnipe(ctx, cfg)
            _state.update { it.fork().apply { busyMsg = "板块盯盘中" } }
            pushLog("盯盘已启动 · 可切桌面/锁屏，点通知不会停止", "seg_snipe")
        }
    }

    fun startSellLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) { pushLog("请先登录 iBox", "sell"); return }
        if (s.sellGid <= 0) { pushLog("请选择藏品", "sell"); return }
        val price = s.sellPrice.toDoubleOrNull() ?: 0.0
        if (price <= 0) { pushLog("请填写最低接受价", "sell"); return }
        if (s.consignPwd.isBlank()) { pushLog("请填写寄售密码", "sell"); return }
        val qty = s.sellQty.toIntOrNull() ?: 0
        if (qty < 1) { pushLog("请填写数量", "sell"); return }
        var fireAt = 0L
        if (s.sellTimed) {
            fireAt = todayFireAtEpochSec(s.sellFireH, s.sellFireM, s.sellFireS)
            val late = System.currentTimeMillis() / 1000 - fireAt
            if (late > 10) {
                pushLog("开火时间已过 ${late}s，请改时间后再启动", "sell")
                return
            }
        }
        persist()
        _state.update { it.fork().apply {
                    sellRunning = true
                    activeJob = "sell"
                    techMode = "sell"
                    busyMsg = if (s.sellTimed) "定时卖求购等待中" else "卖求购准备中"
                } }
        viewModelScope.launch {
            FireService.pendingSell = com.ibox.fire.fire.SellConfig(
                token = s.token,
                groupId = s.sellGid,
                collectionName = s.sellCname,
                targetPrice = price,
                quantity = qty,
                consignPassword = s.consignPwd,
                proxy = "",
                fireAtEpochSec = fireAt,
            )
            startSvc(ctx, FireService.ACTION_START_SELL)
            _state.update { it.fork().apply { busyMsg = "本地卖求购中" } }
        }
    }

    fun loadMarkerOrders(reset: Boolean) {
        val s = _state.value
        if (!s.iboxLoggedIn || s.sweepMarkerGid <= 0) return
        if (!reset && s.sweepMarkerLoading) return
        if (!reset && !s.sweepMarkerHasMore) return
        if (reset) {
            sweepMarkerLoadJob?.cancel()
            _state.update {
                it.fork().apply {
                    sweepMarkerSortValues = ""
                    sweepMarkerOrders = emptyList()
                    sweepMarkerHasMore = false
                    sweepHint = ""
                }
            }
        }
        _state.update { it.fork().apply { sweepMarkerLoading = true; sweepHint = "" } }
        sweepMarkerLoadJob = viewModelScope.launch {
            val cur = _state.value
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.ibox.fire.fire.SweepBrowse.markerOrders(
                        cur.token, cur.sweepMarkerGid, cur.sweepMarkerSortValues,
                    )
                }
            }
            r.onSuccess { (items, nextSv, hasMore) ->
                _state.update { st ->
                    val seen = st.sweepMarkerOrders.map { o -> o.orderId.ifBlank { o.digitalCollectionId.toString() } }.toMutableSet()
                    val fresh = items.filter { o ->
                        val k = o.orderId.ifBlank { o.digitalCollectionId.toString() }
                        if (k.isBlank() || k in seen) false else { seen.add(k); true }
                    }
                    val merged = if (reset) items else st.sweepMarkerOrders + fresh
                    st.fork().apply {
                    sweepMarkerOrders = merged
                    sweepMarkerSortValues = nextSv
                    sweepMarkerHasMore = hasMore && nextSv.isNotEmpty() && (reset || fresh.isNotEmpty())
                    sweepMarkerLoading = false
                }
                }
            }.onFailure { e ->
                _state.update { it.fork().apply { sweepMarkerLoading = false; sweepHint = e.message ?: "挂单加载失败" } }
                pushLog(e.message ?: "挂单加载失败", "sweep")
            }
        }
    }

    fun pickMarkerOrder(order: com.ibox.fire.fire.SweepMarkerOrder) {
        val s = _state.value
        if (!s.iboxLoggedIn) { pushLog("请先登录 iBox", "sweep"); return }
        if (order.digitalCollectionId <= 0) return
        _state.update { it.fork().apply { sweepHint = "" } }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.ibox.fire.fire.SweepBrowse.resolveSeller(s.token, order.digitalCollectionId)
                }
            }
            r.onSuccess { seller ->
                _state.update {
                    it.fork().apply {
                    sweepSellerConfirm = seller.copy(
                            markerOrderId = order.orderId,
                            markerGid = it.sweepMarkerGid,
                            name = seller.name.ifBlank { order.sellerName }.ifBlank { "未知卖家" },
                        )
                }
                }
            }.onFailure { e ->
                _state.update { it.fork().apply { sweepHint = e.message ?: "无法解析卖家，请换一单" } }
                pushLog(e.message ?: "无法解析卖家，请换一单", "sweep")
            }
        }
    }

    fun confirmSweepSeller() {
        val pending = _state.value.sweepSellerConfirm ?: return
        _state.update { it.fork().apply { sweepSeller = pending; sweepSellerConfirm = null } }
        resetSweepWarehouse()
        loadWarehouseGroups()
    }

    fun cancelSweepSellerConfirm() {
        _state.update { it.fork().apply { sweepSellerConfirm = null } }
    }

    fun clearSweepSeller() {
        sweepAutoSelectGen += 1
        sweepAutoSelectJob?.cancel()
        _state.update {
            it.fork().apply {
                    sweepSeller = null
                    sweepSellerConfirm = null
                }
        }
        resetSweepWarehouse()
    }

    fun reselectSweepSeller() {
        clearSweepSeller()
        if (_state.value.sweepMarkerGid > 0) loadMarkerOrders(reset = true)
    }

    private fun resetSweepWarehouse() {
        sweepAutoSelectGen += 1
        sweepAutoSelectJob?.cancel()
        _state.update {
            it.fork().apply {
                    sweepWhGroups = emptyList()
                    sweepWhItems = emptyList()
                    sweepWhPage = 1
                    sweepWhHasMore = false
                    sweepWhLoading = false
                    sweepSelected = emptyList()
                    sweepGid = 0
                    sweepCname = ""
                    sweepAutoSelecting = false
                    sweepAutoSelectMsg = ""
                }
        }
    }

    fun loadWarehouseGroups() {
        val s = _state.value
        val sso = s.sweepSeller?.sso ?: return
        if (!s.iboxLoggedIn) return
        _state.update { it.fork().apply { sweepWhLoading = true; sweepHint = "" } }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { com.ibox.fire.fire.SweepBrowse.warehouseGroups(s.token, sso) }
            }
            r.onSuccess { groups ->
                _state.update {
                    it.fork().apply {
                    sweepWhGroups = groups
                    sweepWhLoading = false
                    sweepHint = if (groups.isEmpty()) "卖家仓库为空或不可见" else ""
                }
                }
            }.onFailure { e ->
                _state.update { it.fork().apply { sweepWhLoading = false; sweepHint = e.message ?: "仓库加载失败" } }
                pushLog(e.message ?: "仓库加载失败", "sweep")
            }
        }
    }

    fun selectWhGroup(g: com.ibox.fire.fire.SweepWhGroup) {
        if (g.groupId <= 0) return
        _state.update {
            it.fork().apply {
                    sweepGid = g.groupId
                    sweepCname = g.name
                    sweepSelected = emptyList()
                }
        }
        scheduleAutoSelectWh(0)
    }

    fun loadWarehouseItems(reset: Boolean) {
        val s = _state.value
        val sso = s.sweepSeller?.sso ?: return
        if (!s.iboxLoggedIn || s.sweepGid <= 0) return
        if (s.sweepWhLoading || s.sweepAutoSelecting) return
        if (!reset && !s.sweepWhHasMore) return
        if (reset) {
            _state.update { it.fork().apply { sweepWhPage = 1; sweepWhItems = emptyList(); sweepWhHasMore = false } }
        }
        _state.update { it.fork().apply { sweepWhLoading = true; sweepHint = "" } }
        viewModelScope.launch {
            val cur = _state.value
            val page = cur.sweepWhPage.coerceAtLeast(1)
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.ibox.fire.fire.SweepBrowse.warehouseItems(cur.token, sso, cur.sweepGid, page)
                }
            }
            r.onSuccess { (items, hasMore) ->
                _state.update { st ->
                    val tagged = items.map { it.copy(groupId = st.sweepGid) }
                    st.fork().apply {
                    sweepWhItems = if (reset) tagged else st.sweepWhItems + tagged
                    sweepWhHasMore = hasMore
                    sweepWhPage = if (tagged.isNotEmpty() || hasMore) page + 1 else st.sweepWhPage
                    sweepWhLoading = false
                }
                }
            }.onFailure { e ->
                _state.update { it.fork().apply { sweepWhLoading = false; sweepHint = e.message ?: "仓库明细加载失败" } }
                pushLog(e.message ?: "仓库明细加载失败", "sweep")
            }
        }
    }

    fun setSweepPriceQty(maxPrice: String? = null, qty: String? = null) {
        _state.update {
            it.fork().apply {
                    sweepMaxPrice = maxPrice ?: it.sweepMaxPrice
                    sweepQty = qty ?: it.sweepQty
                }
        }
        scheduleAutoSelectWh()
    }

    fun toggleWhItem(it: com.ibox.fire.fire.SweepWhItem) {
        val s = _state.value
        if (s.sweepAutoSelecting) return
        val id = it.digitalCollectionId
        if (id <= 0) return
        val selected = s.sweepSelected
        val idx = selected.indexOfFirst { x -> x.digitalCollectionId == id }
        if (idx >= 0) {
            _state.update { st -> st.fork().apply { sweepSelected = st.sweepSelected.filterNot { x -> x.digitalCollectionId == id } } }
            return
        }
        val maxP = s.sweepMaxPrice.toDoubleOrNull() ?: 0.0
        if (it.hasPrice() && maxP > 0 && it.price > maxP) return
        val n = s.sweepQty.toIntOrNull() ?: 1
        if (selected.size >= n) return
        _state.update { st ->
            st.fork().apply {
                    sweepSelected = st.sweepSelected + com.ibox.fire.fire.SweepSelectedItem(
                    digitalCollectionId = it.digitalCollectionId,
                    tokenId = it.tokenId,
                    price = if (it.hasPrice()) it.price else 0.0,
                    groupId = it.groupId.takeIf { g -> g > 0 } ?: st.sweepGid,
                )
                }
        }
    }

    private fun scheduleAutoSelectWh(delayMs: Long = 350) {
        sweepAutoSelectJob?.cancel()
        sweepAutoSelectJob = viewModelScope.launch {
            if (delayMs > 0) delay(delayMs)
            autoSelectWhByPriceQty()
        }
    }

    private suspend fun autoSelectWhByPriceQty() {
        val gen = ++sweepAutoSelectGen
        val s0 = _state.value
        val maxP = s0.sweepMaxPrice.toDoubleOrNull() ?: 0.0
        val n = s0.sweepQty.toIntOrNull() ?: 0
        val sso = s0.sweepSeller?.sso
        if (sso.isNullOrBlank() || s0.sweepGid <= 0 || !(maxP > 0) || n < 1) {
            _state.update { it.fork().apply { sweepAutoSelectMsg = "" } }
            return
        }
        _state.update {
            it.fork().apply {
                    sweepAutoSelecting = true
                    sweepAutoSelectMsg = "自动勾选中…"
                    sweepSelected = emptyList()
                    sweepWhPage = 1
                    sweepWhItems = emptyList()
                    sweepWhHasMore = true
                    sweepHint = ""
                }
        }
        val candidates = mutableListOf<com.ibox.fire.fire.SweepSelectedItem>()
        try {
            while (candidates.size < n && gen == sweepAutoSelectGen) {
                val cur = _state.value
                val page = cur.sweepWhPage.coerceAtLeast(1)
                if (page > 1 && !cur.sweepWhHasMore) break
                _state.update { it.fork().apply { sweepWhLoading = true } }
                val r = withContext(Dispatchers.IO) {
                    runCatching {
                        com.ibox.fire.fire.SweepBrowse.warehouseItems(cur.token, sso, cur.sweepGid, page)
                    }
                }
                if (gen != sweepAutoSelectGen) return
                val (items, hasMore) = r.getOrElse { e ->
                    _state.update {
                        it.fork().apply {
                    sweepHint = e.message ?: "仓库明细加载失败"
                    sweepAutoSelectMsg = ""
                    sweepAutoSelecting = false
                    sweepWhLoading = false
                }
                    }
                    return
                }
                val tagged = items.map { it.copy(groupId = cur.sweepGid) }
                _state.update { st ->
                    st.fork().apply {
                    sweepWhItems = if (page == 1) tagged else st.sweepWhItems + tagged
                    sweepWhHasMore = hasMore
                    sweepWhPage = page + 1
                }
                }
                for (it in tagged) {
                    if (it.digitalCollectionId <= 0 || !it.hasPrice()) continue
                    if (it.price > maxP + 0.009) continue
                    if (candidates.any { c -> c.digitalCollectionId == it.digitalCollectionId }) continue
                    candidates.add(
                        com.ibox.fire.fire.SweepSelectedItem(
                            digitalCollectionId = it.digitalCollectionId,
                            tokenId = it.tokenId,
                            price = it.price,
                            groupId = it.groupId,
                        )
                    )
                }
                if (items.isEmpty() || !hasMore) break
            }
            if (gen != sweepAutoSelectGen) return
            val picked = candidates.sortedBy { it.price }.take(n)
            _state.update {
                it.fork().apply {
                    sweepSelected = picked
                    sweepAutoSelectMsg = if (picked.size >= n) "已自动勾选 ${picked.size}/$n" else "仅找到 ${picked.size} 件符合（目标 $n）"
                    sweepAutoSelecting = false
                    sweepWhLoading = false
                }
            }
        } catch (e: Exception) {
            if (gen == sweepAutoSelectGen) {
                _state.update {
                    it.fork().apply {
                    sweepHint = e.message ?: "仓库明细加载失败"
                    sweepAutoSelectMsg = ""
                    sweepAutoSelecting = false
                    sweepWhLoading = false
                }
                }
            }
        }
    }

    fun startSweepLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) { pushLog("请先登录 iBox", "sweep"); return }
        val seller = s.sweepSeller
        if (seller == null) { pushLog("未确认卖家", "sweep"); return }
        if (s.sweepSelected.isEmpty()) { pushLog("未勾选目标", "sweep"); return }
        val maxP = s.sweepMaxPrice.toDoubleOrNull() ?: 0.0
        if (!(maxP > 0)) { pushLog("请填写最高接受价", "sweep"); return }
        val qty = s.sweepQty.toIntOrNull() ?: 0
        if (qty < 1) { pushLog("请填写数量", "sweep"); return }
        if (s.sweepSelected.size > qty) { pushLog("已选超过数量", "sweep"); return }
        if (s.sweepAutoPay && s.sweepPayPwd.isBlank()) { pushLog("开启自动支付需填写支付密码", "sweep"); return }
        persist()
        _state.update { it.fork().apply {
                    sweepRunning = true
                    activeJob = "sweep"
                    techMode = "sweep"
                    busyMsg = "点对点准备中"
                    sweepHint = ""
                } }
        viewModelScope.launch {
            FireService.pendingSweep = com.ibox.fire.fire.SweepConfig(
                token = s.token,
                sellerSso = seller.sso,
                sellerName = seller.name,
                markerGid = s.sweepMarkerGid,
                groupId = s.sweepGid,
                collectionName = s.sweepCname,
                maxPrice = maxP,
                quantity = qty,
                selected = s.sweepSelected,
                autoPay = s.sweepAutoPay,
                payPassword = s.sweepPayPwd,
                proxy = "",
            )
            startSvc(ctx, FireService.ACTION_START_SWEEP)
            _state.update { it.fork().apply { busyMsg = "本地点对点中" } }
        }
    }

    // ── 持仓分组列表 ──

    fun ensureHoldingsLoaded() {
        val s = _state.value
        if (!s.iboxLoggedIn) return
        if (s.holdingsLoadedOnce || s.holdingsLoading) return
        loadHoldings(force = true)
    }

    fun setHoldingsKeyword(q: String) {
        _state.update { it.fork().apply { holdingsKeyword = q } }
        holdingsSearchJob?.cancel()
        holdingsSearchJob = viewModelScope.launch {
            delay(400)
            if (_state.value.holdingsKeyword != q) return@launch
            loadHoldings(force = true)
        }
    }

    fun loadHoldings(force: Boolean = false, more: Boolean = false) {
        val s = _state.value
        if (!s.iboxLoggedIn) {
            _state.update { it.fork().apply { holdingsError = "请先登录 iBox" } }
            return
        }
        if (more) {
            if (!s.holdingsHasMore || s.holdingsLoading || s.holdingsLoadingMore) return
        } else if (!force) {
            if (s.holdingsLoadedOnce || s.holdingsLoading) return
        }

        val token = s.token
        val keyword = s.holdingsKeyword
        val pageNo = if (more) s.holdingsPage + 1 else 1
        holdingsLoadJob?.cancel()
        _state.update {
            it.fork().apply {
                    holdingsLoading = !more
                    holdingsLoadingMore = more
                    holdingsError = if (more) it.holdingsError else ""
                }
        }
                holdingsLoadJob = viewModelScope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    com.ibox.fire.fire.HoldingsBrowse.page(token, pageNo, keyword)
                }
                // #region agent log
                runCatching {
                    val withCover = page.items.count { it.coverPicUrl.isNotBlank() }
                    val samples = org.json.JSONArray()
                    page.items.take(3).forEach { g ->
                        samples.put(
                            org.json.JSONObject()
                                .put("id", g.id)
                                .put("name", g.name.take(16))
                                .put("coverLen", g.coverPicUrl.length)
                                .put("coverPrefix", g.coverPicUrl.take(72)),
                        )
                    }
                    val payload = org.json.JSONObject()
                        .put("sessionId", "26f3fa")
                        .put("runId", "holdings-cover")
                        .put("hypothesisId", "B")
                        .put("location", "AppViewModel.kt:loadHoldings")
                        .put("message", "holdings page cover stats")
                        .put(
                            "data",
                            org.json.JSONObject()
                                .put("page", page.page)
                                .put("count", page.items.size)
                                .put("withCover", withCover)
                                .put("samples", samples),
                        )
                        .put("timestamp", System.currentTimeMillis())
                    val dir = getApplication<Application>().getExternalFilesDir(null)
                    if (dir != null) {
                        java.io.File(dir, "debug-26f3fa.log").appendText(payload.toString() + "\n")
                    }
                    android.util.Log.i("AGENT_DEBUG", payload.toString())
                }
                // #endregion
                _state.update { cur ->
                    val items = if (more) cur.holdingsItems + page.items else page.items
                    cur.fork().apply {
                    holdingsItems = items
                    holdingsPage = page.page
                    holdingsHasMore = page.hasMore
                    holdingsApiTotal = page.total
                    holdingsLoading = false
                    holdingsLoadingMore = false
                    holdingsError = ""
                    holdingsLoadedOnce = true
                    holdingsQuotes = if (more) cur.holdingsQuotes else emptyMap()
                    holdingsMarketValue = if (more) cur.holdingsMarketValue else 0.0
                    holdingsChange = if (more) cur.holdingsChange else null
                    holdingsChangePct = if (more) cur.holdingsChangePct else null
                }
                }
                startHoldingsPricing(onlyMissing = more)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.fork().apply {
                    holdingsLoading = false
                    holdingsLoadingMore = false
                    holdingsError = (e.message ?: "持仓加载失败").take(120)
                    holdingsLoadedOnce = true
                }
                }
            }
        }
    }

    /** 本地直连计价：单价 = max(地板, 求购最高)。onlyMissing=true 时只补未报价品种。 */
    fun startHoldingsPricing(onlyMissing: Boolean = false) {
        val s = _state.value
        if (!s.iboxLoggedIn) return
        val token = s.token
        val existing = s.holdingsQuotes
        val targets = if (onlyMissing) {
            s.holdingsItems.filter { g -> existing[g.id]?.unit == null }
        } else {
            s.holdingsItems
        }
        if (targets.isEmpty()) {
            recomputeHoldingsMarket(finalize = true)
            return
        }
        holdingsPriceStop = true
        holdingsPriceJob?.cancel()
        holdingsPriceStop = false
        val prevBaseline = prefs.getFloat("holdings_prev_mv", 0f).toDouble().let {
            if (it > 0) it else s.holdingsPrevMarketValue
        }
        _state.update {
            it.fork().apply {
                    holdingsPricingActive = true
                    holdingsPricedCount = if (onlyMissing) existing.count { e -> e.value.unit != null } else 0
                    holdingsPriceTotal = it.holdingsItems.size
                    holdingsQuotes = if (onlyMissing) existing else emptyMap()
                }
        }
        holdingsPriceJob = viewModelScope.launch(Dispatchers.IO) {
            // #region agent log
            runCatching {
                val payload = org.json.JSONObject()
                    .put("sessionId", "26f3fa")
                    .put("runId", "holdings-mv")
                    .put("hypothesisId", "MV1")
                    .put("location", "AppViewModel.kt:startHoldingsPricing")
                    .put("message", "pricing start")
                    .put(
                        "data",
                        org.json.JSONObject()
                            .put("onlyMissing", onlyMissing)
                            .put("targets", targets.size)
                            .put("prevBaseline", prevBaseline)
                            .put("items", s.holdingsItems.size),
                    )
                    .put("timestamp", System.currentTimeMillis())
                val dir = getApplication<Application>().getExternalFilesDir(null)
                if (dir != null) java.io.File(dir, "debug-26f3fa.log").appendText(payload.toString() + "\n")
                android.util.Log.i("AGENT_DEBUG", payload.toString())
            }
            // #endregion
            val acc = java.util.concurrent.ConcurrentHashMap<Long, com.ibox.fire.fire.HoldingQuote>()
            if (onlyMissing) acc.putAll(existing)
            com.ibox.fire.fire.HoldingsBrowse.priceGroups(
                token = token,
                groups = targets,
                concurrency = 5,
                shouldStop = { holdingsPriceStop || !isActive },
            ) { _, _, quote ->
                acc[quote.gid] = quote
                val snapshot = acc.toMap()
                val itemsNow = _state.value.holdingsItems
                val mv = itemsNow.sumOf { g -> (snapshot[g.id]?.unit ?: 0.0) * g.holdNum }
                viewModelScope.launch(Dispatchers.Main.immediate) {
                    _state.update {
                        it.fork().apply {
                    holdingsQuotes = snapshot
                    holdingsPricedCount = snapshot.size
                    holdingsPriceTotal = it.holdingsItems.size
                    holdingsMarketValue = mv
                    holdingsPricingActive = true
                }
                    }
                }
            }
            if (holdingsPriceStop || !isActive) return@launch
            val finalMap = acc.toMap()
            val items = _state.value.holdingsItems
            val mv = items.sumOf { g -> (finalMap[g.id]?.unit ?: 0.0) * g.holdNum }
            val change = if (prevBaseline > 0) mv - prevBaseline else null
            val pct = if (prevBaseline > 0 && change != null) change / prevBaseline * 100.0 else null
            prefs.edit().putFloat("holdings_prev_mv", mv.toFloat()).apply()
            // #region agent log
            runCatching {
                val bySrc = mutableMapOf<String, Int>()
                finalMap.values.forEach { q -> bySrc[q.source] = (bySrc[q.source] ?: 0) + 1 }
                val bySrcJson = org.json.JSONObject()
                bySrc.forEach { (k, v) -> bySrcJson.put(k, v) }
                val samples = org.json.JSONArray()
                items.take(5).forEach { g ->
                    val q = finalMap[g.id]
                    samples.put(
                        org.json.JSONObject()
                            .put("gid", g.id)
                            .put("hold", g.holdNum)
                            .put("floor", q?.floor ?: org.json.JSONObject.NULL)
                            .put("purchase", q?.purchaseMax ?: org.json.JSONObject.NULL)
                            .put("unit", q?.unit ?: org.json.JSONObject.NULL)
                            .put("source", q?.source ?: "missing")
                            .put("sub", if (q?.unit != null) q.unit!! * g.holdNum else org.json.JSONObject.NULL),
                    )
                }
                val payload = org.json.JSONObject()
                    .put("sessionId", "26f3fa")
                    .put("runId", "holdings-mv")
                    .put("hypothesisId", "MV2")
                    .put("location", "AppViewModel.kt:startHoldingsPricing")
                    .put("message", "market value priced")
                    .put(
                        "data",
                        org.json.JSONObject()
                            .put("count", items.size)
                            .put("priced", finalMap.values.count { it.unit != null })
                            .put("bySource", bySrcJson)
                            .put("mv", mv)
                            .put("prev", prevBaseline)
                            .put("change", change ?: org.json.JSONObject.NULL)
                            .put("pct", pct ?: org.json.JSONObject.NULL)
                            .put("samples", samples),
                    )
                    .put("timestamp", System.currentTimeMillis())
                val dir = getApplication<Application>().getExternalFilesDir(null)
                if (dir != null) java.io.File(dir, "debug-26f3fa.log").appendText(payload.toString() + "\n")
                android.util.Log.i("AGENT_DEBUG", payload.toString())
            }
            // #endregion
            withContext(Dispatchers.Main.immediate) {
                _state.update {
                    it.fork().apply {
                    holdingsQuotes = finalMap
                    holdingsMarketValue = mv
                    holdingsPrevMarketValue = mv
                    holdingsChange = change
                    holdingsChangePct = pct
                    holdingsPricingActive = false
                    holdingsPricedCount = items.size
                    holdingsPriceTotal = items.size
                }
                }
            }
        }
    }

    private fun recomputeHoldingsMarket(finalize: Boolean) {
        val s = _state.value
        val mv = s.holdingsItems.sumOf { g -> (s.holdingsQuotes[g.id]?.unit ?: 0.0) * g.holdNum }
        if (!finalize) {
            _state.update { it.fork().apply { holdingsMarketValue = mv } }
            return
        }
        val prev = prefs.getFloat("holdings_prev_mv", 0f).toDouble().let {
            if (it > 0) it else s.holdingsPrevMarketValue
        }
        val change = if (prev > 0) mv - prev else null
        val pct = if (prev > 0 && change != null) change / prev * 100.0 else null
        if (mv > 0) prefs.edit().putFloat("holdings_prev_mv", mv.toFloat()).apply()
        _state.update {
            it.fork().apply {
                    holdingsMarketValue = mv
                    holdingsPrevMarketValue = if (mv > 0) mv else it.holdingsPrevMarketValue
                    holdingsChange = change
                    holdingsChangePct = pct
                    holdingsPricingActive = false
                }
        }
    }

    /**
     * 爬仓详情内嵌查挂单/查求购：不切 techMode，留在爬仓页展示价位表。
     */
    fun startQueryInPlace(
        kind: String,
        groupId: Long,
        groupName: String,
        depth: Int = 200,
    ) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) { pushLog("请先登录 iBox", "query"); return }
        if (groupId <= 0L) { pushLog("无效藏品", "query"); return }
        val d = if (depth in QUERY_DEPTHS) depth else 200
        val k = if (kind == "purchase") "purchase" else "consignment"
        if (s.queryRunning) { pushLog("查询进行中", "query"); return }
        queryEngine?.requestStop()
        queryJob?.cancel()
        _state.update {
            it.fork().apply {
                queryGid = groupId
                queryCname = groupName
                queryKind = k
                queryDepth = d
                queryRunning = true
                activeJob = "query"
                busyMsg = "查询中"
                queryScanned = 0
                queryApiTotal = 0
                queryTiers = emptyList()
                queryProgressMsg = "准备中…"
            }
        }
        val engine = com.ibox.fire.fire.QueryEngine(
            com.ibox.fire.fire.QueryConfig(
                token = s.token,
                groupId = groupId,
                collectionName = groupName,
                kind = k,
                depth = d,
            ),
        ) { msg -> pushLog(msg, "query") }
        queryEngine = engine
        queryJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    engine.run { scanned, target ->
                        _state.update {
                            it.fork().apply {
                                queryScanned = scanned
                                queryProgressMsg = "已扫 $scanned / $target"
                            }
                        }
                    }
                }
                _state.update {
                    it.fork().apply {
                        queryRunning = false
                        busyMsg = ""
                        activeJob = if (it.activeJob == "query") "" else it.activeJob
                        queryScanned = result.scanned
                        queryApiTotal = result.apiTotal
                        queryTiers = result.tiers
                        queryProgressMsg = "完成 ${result.scanned} 单 · ${result.tiers.size} 价位"
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.update {
                    it.fork().apply {
                        queryRunning = false
                        busyMsg = ""
                        activeJob = if (it.activeJob == "query") "" else it.activeJob
                        queryProgressMsg = "已取消"
                    }
                }
            } catch (e: Exception) {
                pushLog("查询异常: ${e.message?.take(80)}", "query")
                _state.update {
                    it.fork().apply {
                        queryRunning = false
                        busyMsg = ""
                        activeJob = if (it.activeJob == "query") "" else it.activeJob
                        queryProgressMsg = e.message?.take(40) ?: "失败"
                    }
                }
            }
        }
    }

    fun startQueryLocal() {
        if (!requireVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) { pushLog("请先登录 iBox", "query"); return }
        if (s.queryGid <= 0) { pushLog("请搜索并选择藏品", "query"); return }
        val depth = s.queryDepth
        if (depth !in QUERY_DEPTHS) { pushLog("请选择查询深度", "query"); return }
        val kind = if (s.queryKind == "purchase") "purchase" else "consignment"
        if (s.queryRunning) { pushLog("查询进行中", "query"); return }
        queryEngine?.requestStop()
        queryJob?.cancel()
        _state.update {
            it.fork().apply {
                    queryRunning = true
                    activeJob = "query"
                    techMode = "query"
                    busyMsg = "查询中"
                    queryScanned = 0
                    queryApiTotal = 0
                    queryTiers = emptyList()
                    queryProgressMsg = "准备中…"
                }
        }
        val engine = com.ibox.fire.fire.QueryEngine(
            com.ibox.fire.fire.QueryConfig(
                token = s.token,
                groupId = s.queryGid,
                collectionName = s.queryCname,
                kind = kind,
                depth = depth,
            ),
        ) { msg -> pushLog(msg, "query") }
        queryEngine = engine
        queryJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    engine.run { scanned, target ->
                        _state.update {
                            it.fork().apply {
                    queryScanned = scanned
                    queryProgressMsg = "已扫 $scanned / $target"
                }
                        }
                    }
                }
                _state.update {
                    it.fork().apply {
                    queryRunning = false
                    busyMsg = ""
                    activeJob = if (it.activeJob == "query") "" else it.activeJob
                    queryScanned = result.scanned
                    queryApiTotal = result.apiTotal
                    queryTiers = result.tiers
                    queryProgressMsg = "完成 ${result.scanned} 单 · ${result.tiers.size} 价位"
                }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.update {
                    it.fork().apply {
                    queryRunning = false
                    busyMsg = ""
                    activeJob = if (it.activeJob == "query") "" else it.activeJob
                    queryProgressMsg = "已取消"
                }
                }
            } catch (e: Exception) {
                pushLog("查询异常: ${e.message?.take(80)}", "query")
                _state.update {
                    it.fork().apply {
                    queryRunning = false
                    busyMsg = ""
                    activeJob = if (it.activeJob == "query") "" else it.activeJob
                    queryProgressMsg = "失败"
                }
                }
            } finally {
                queryEngine = null
                queryJob = null
            }
        }
    }

    fun startBatchLocal(ctx: Context) {
        if (!requireVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) { pushLog("请先登录 iBox", "batch"); return }
        if (s.batchGid <= 0) { pushLog("请选择藏品", "batch"); return }
        val action = if (s.batchAction == "unlist") "unlist" else "list"
        if (action == "list") {
            if ((s.batchPrice.toDoubleOrNull() ?: 0.0) <= 0) { pushLog("请填写上架价", "batch"); return }
            if (s.consignPwd.isBlank()) { pushLog("请填写寄售密码", "batch"); return }
        }
        persist()
        _state.update { it.fork().apply {
                    batchRunning = true
                    activeJob = "batch"
                    techMode = "batch"
                    busyMsg = "上下架准备中"
                } }
        viewModelScope.launch {
            FireService.pendingBatch = com.ibox.fire.fire.BatchConfig(
                token = s.token,
                groupId = s.batchGid,
                collectionName = s.batchCname,
                action = action,
                price = s.batchPrice.toDoubleOrNull() ?: 0.0,
                consignPassword = s.consignPwd,
                quantity = s.batchQty.toIntOrNull() ?: 0,
                safeMode = s.batchSafe,
                proxy = ""
            )
            startSvc(ctx, FireService.ACTION_START_BATCH)
            _state.update { it.fork().apply { busyMsg = "本地上下架中" } }
        }
    }

    // ── 异动推送 / 价格预警 ──

    /** 把当前登录凭证写入 AlertWatchStore，供 KeepAlive 无 UI 读取 */
    fun syncAlertWatchCredentials() {
        val s = _state.value
        val store = AlertWatchStore.get(getApplication())
        store.platformToken = s.platformToken
        store.iboxToken = s.token
        store.siteBase = s.siteBase
        if (s.pushWatchWxUid.isNotBlank()) store.wxpusherUid = s.pushWatchWxUid
        else if (store.wxpusherUid.isNotBlank()) {
            _state.update { it.fork().apply { pushWatchWxUid = store.wxpusherUid } }
        }
    }

    private fun applyAlertWatchCacheToUi() {
        val store = AlertWatchStore.get(getApplication())
        val bg = BackgroundPrefs.get(getApplication())
        val running = KeepAliveService.alertWatchRunning || (bg.enabled && store.anyWatchEnabled)
        _state.update {
            it.fork().apply {
                    pushMarketWatchEnabled = store.marketWatchEnabled
                    pushPriceAlertEnabled = store.priceAlertWatchEnabled
                    pushAnnounceEnabled = store.announcePushEnabled
                    pushDiscoverEnabled = store.discoverPushEnabled
                    pushWatchRunning = running
                    pushWatchWxUid = store.wxpusherUid.ifBlank { it.pushWatchWxUid }
                    pushWatchFollows = store.loadFollows()
                    pushWatchBlocks = store.loadBlocks()
                    pushWatchAlerts = store.loadAlerts()
                }
        }
    }

    fun refreshPushWatchConfig(silent: Boolean = false) {
        val s = _state.value
        if (!s.siteLoggedIn || s.platformToken.isBlank()) {
            if (!silent) pushLog("请先登录网站会员", "push_watch")
            applyAlertWatchCacheToUi()
            return
        }
        if (s.pushWatchLoading) return
        _state.update { it.fork().apply { pushWatchLoading = true } }
        syncAlertWatchCredentials()
        viewModelScope.launch {
            val pt = s.platformToken
            val store = AlertWatchStore.get(getApplication())
            val follows = withContext(Dispatchers.IO) { api.followList(pt).getOrElse { emptyList() } }
            val blocks = withContext(Dispatchers.IO) { api.blockList(pt).getOrElse { emptyList() } }
            val alerts = withContext(Dispatchers.IO) { api.alertList(pt).getOrElse { emptyList() } }
            val me = withContext(Dispatchers.IO) { api.siteMe(pt).getOrNull() }
            store.saveFollows(follows)
            store.saveBlocks(blocks)
            store.saveAlerts(alerts)
            // 本机两路开关独立，不同步覆盖网站 push_enabled
            val wx = me?.wxpusherUid.orEmpty().ifBlank { store.wxpusherUid }
            if (wx.isNotBlank()) store.wxpusherUid = wx
            store.platformToken = pt
            store.iboxToken = _state.value.token
            store.siteBase = _state.value.siteBase
            val bg = BackgroundPrefs.get(getApplication())
            val running = KeepAliveService.alertWatchRunning || (bg.enabled && store.anyWatchEnabled)
            _state.update {
                it.fork().apply {
                    pushWatchLoading = false
                    pushMarketWatchEnabled = store.marketWatchEnabled
                    pushPriceAlertEnabled = store.priceAlertWatchEnabled
                    pushAnnounceEnabled = store.announcePushEnabled
                    pushDiscoverEnabled = store.discoverPushEnabled
                    pushWatchRunning = running
                    pushWatchWxUid = wx
                    pushWatchFollows = store.loadFollows()
                    pushWatchBlocks = store.loadBlocks()
                    pushWatchAlerts = store.loadAlerts()
                }
            }
            if (!silent) {
                pushLog(
                    "已同步 · 关注${follows.size} · 屏蔽${blocks.size} · 预警${alerts.size}" +
                        " · 全图${if (store.marketWatchEnabled) "开" else "关"}" +
                        " · 单图${if (store.priceAlertWatchEnabled) "开" else "关"}" +
                        " · 公告${if (store.announcePushEnabled) "开" else "关"}" +
                        " · 趋势${if (store.discoverPushEnabled) "开" else "关"}",
                    "push_watch",
                )
            }
            if (store.anyWatchEnabled && bg.enabled && !KeepAliveService.alertWatchRunning) {
                KeepAliveService.startAlertWatch(getApplication())
                _state.update { it.fork().apply { pushWatchRunning = true } }
            }
        }
    }

    fun bindPushWatchWx(uid: String) {
        val pt = _state.value.platformToken
        if (pt.isBlank()) { pushLog("请先登录网站", "push_watch"); return }
        val u = uid.trim()
        if (u.isBlank()) { pushLog("请填写 WxPusher UID", "push_watch"); return }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { api.bindWxpusher(pt, u) }
            r.onSuccess {
                AlertWatchStore.get(getApplication()).wxpusherUid = u
                _state.update { it.fork().apply { pushWatchWxUid = u } }
                pushLog("微信 UID 已绑定", "push_watch")
            }.onFailure { e ->
                pushLog("绑定失败: ${e.message}", "push_watch")
            }
        }
    }

    private fun syncSitePushEnabled(anyOn: Boolean) {
        val pt = _state.value.platformToken
        if (pt.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { api.setPushEnabled(pt, anyOn) }
                .onFailure {
                    viewModelScope.launch(Dispatchers.Main.immediate) {
                        pushLog("网站开关同步失败: ${it.message?.take(40)}", "push_watch")
                    }
                }
        }
    }

    /** @param kind market|price|announce|discover */
    fun setPushWatchEnabled(ctx: Context, enabled: Boolean, kind: String) {
        if (enabled && !requireVip()) return
        if (enabled && !_state.value.iboxLoggedIn) {
            pushLog("监视需先登录 iBox", "push_watch")
            return
        }
        syncAlertWatchCredentials()
        val store = AlertWatchStore.get(ctx)
        when (kind) {
            "price" -> store.priceAlertWatchEnabled = enabled
            "announce" -> store.announcePushEnabled = enabled
            "discover" -> store.discoverPushEnabled = enabled
            else -> store.marketWatchEnabled = enabled
        }
        val logKind = when (kind) {
            "announce" -> "announce_push"
            "discover" -> "discover_push"
            else -> "push_watch"
        }
        val mode = when (kind) {
            "price" -> "price_alert"
            "announce" -> "announce_push"
            "discover" -> "discover_push"
            else -> "market_push"
        }
        if (enabled) {
            ensureBackgroundForFire(ctx, logKind)
            KeepAliveService.startAlertWatch(ctx)
            _state.update {
                it.fork().apply {
                    pushMarketWatchEnabled = store.marketWatchEnabled
                    pushPriceAlertEnabled = store.priceAlertWatchEnabled
                    pushAnnounceEnabled = store.announcePushEnabled
                    pushDiscoverEnabled = store.discoverPushEnabled
                    pushWatchRunning = true
                    backgroundEnabled = true
                    activeJob = "push_watch"
                    techMode = mode
                    busyMsg = when (kind) {
                        "price" -> "单图预警监视中"
                        "announce" -> "公告推送中"
                        "discover" -> "发现趋势推送中"
                        else -> "全图异动监视中"
                    }
                }
            }
            pushLog(
                when (kind) {
                    "price" -> "单图价格预警监视已开 · 30s"
                    "announce" -> "公告推送已开 · 约1s 扫列表"
                    "discover" -> "发现趋势推送已开 · 约1s"
                    else -> "全图异动监视已开 · 30s"
                },
                logKind,
            )
        } else {
            KeepAliveService.stopAlertWatch(ctx)
            val still = store.anyWatchEnabled
            _state.update { s ->
                s.fork().apply {
                    pushMarketWatchEnabled = store.marketWatchEnabled
                    pushPriceAlertEnabled = store.priceAlertWatchEnabled
                    pushAnnounceEnabled = store.announcePushEnabled
                    pushDiscoverEnabled = store.discoverPushEnabled
                    pushWatchRunning = still && (KeepAliveService.alertWatchRunning || still)
                    busyMsg = if (still) s.busyMsg else ""
                    activeJob = if (still) s.activeJob else if (s.activeJob == "push_watch") "" else s.activeJob
                }
            }
            pushLog(
                when (kind) {
                    "price" -> "单图价格预警已关"
                    "announce" -> "公告推送已关"
                    "discover" -> "发现趋势推送已关"
                    else -> "全图异动监视已关"
                } + if (still) " · 另一路仍在跑" else "",
                logKind,
            )
        }
        syncSitePushEnabled(store.anyWatchEnabled)
    }

    fun startRecommendLockLocal(ctx: Context) {
        if (!requireAnnounceVip()) return
        val s = _state.value
        if (!s.iboxLoggedIn) { pushLog("请先登录 iBox", "recommend_lock"); return }
        val qty = s.recommendLockQty.toIntOrNull() ?: 0
        if (qty < 1) { pushLog("数量请 ≥ 1", "recommend_lock"); return }
        val maxPrice = s.recommendLockMaxPrice.trim().toDoubleOrNull() ?: 0.0
        ensureBackgroundForFire(ctx, "recommend_lock")
        persist()
        _state.update {
            it.fork().apply {
                    recommendLockRunning = true
                    activeJob = "recommend_lock"
                    techMode = "recommend_lock"
                    busyMsg = "推荐锁定中"
                }
        }
        viewModelScope.launch {
            FireService.pendingRecommendLock = RecommendLockConfig(
                token = s.token,
                quantity = qty,
                maxSinglePrice = maxPrice,
                pollMs = 300,
            )
            startSvc(ctx, FireService.ACTION_START_RECOMMEND_LOCK)
            pushLog("推荐锁定已启动 · 批量x$qty · 间隔300ms（同公告锁）", "recommend_lock")
        }
    }

    fun togglePushFollow(hit: com.ibox.fire.api.CollHit) {
        val pt = _state.value.platformToken
        if (pt.isBlank()) { pushLog("请先登录网站", "push_watch"); return }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { api.followToggle(pt, hit.id, hit.name) }
            r.onSuccess { status ->
                pushLog(if (status == "removed") "已取消关注 ${hit.name}" else "已关注 ${hit.name}", "push_watch")
                refreshPushWatchConfig(silent = true)
            }.onFailure { e -> pushLog("关注失败: ${e.message}", "push_watch") }
        }
    }

    fun togglePushBlock(groupId: Long, groupName: String) {
        val pt = _state.value.platformToken
        if (pt.isBlank()) { pushLog("请先登录网站", "push_watch"); return }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { api.blockToggle(pt, groupId) }
            r.onSuccess { status ->
                pushLog(if (status == "unblocked") "已取消屏蔽 $groupName" else "已屏蔽 $groupName", "push_watch")
                refreshPushWatchConfig(silent = true)
            }.onFailure { e -> pushLog("屏蔽失败: ${e.message}", "push_watch") }
        }
    }

    fun savePushAlert() {
        val s = _state.value
        val pt = s.platformToken
        if (pt.isBlank()) { pushLog("请先登录网站", "push_watch"); return }
        val gid = s.pushAlertDraftGid
        if (gid <= 0) { pushLog("请先搜索并选择藏品", "push_watch"); return }
        val up = s.pushAlertDraftUp.toDoubleOrNull() ?: 0.0
        val down = s.pushAlertDraftDown.toDoubleOrNull() ?: 0.0
        if (up <= 0 && down <= 0) { pushLog("请填写上涨或下跌预警价", "push_watch"); return }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                api.alertSet(pt, gid, s.pushAlertDraftName, up, down)
            }
            r.onSuccess {
                pushLog("已设置预警 ${s.pushAlertDraftName}", "push_watch")
                _state.update {
                    it.fork().apply {
                    pushAlertDraftGid = 0
                    pushAlertDraftName = ""
                    pushAlertDraftUp = ""
                    pushAlertDraftDown = ""
                }
                }
                refreshPushWatchConfig(silent = true)
            }.onFailure { e -> pushLog("设置失败: ${e.message}", "push_watch") }
        }
    }

    fun deletePushAlert(groupId: Long, name: String) {
        val pt = _state.value.platformToken
        if (pt.isBlank()) return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { api.alertDelete(pt, groupId) }
            r.onSuccess {
                pushLog("已删除预警 $name", "push_watch")
                refreshPushWatchConfig(silent = true)
            }.onFailure { e -> pushLog("删除失败: ${e.message}", "push_watch") }
        }
    }

    fun pickPushAlertColl(hit: com.ibox.fire.api.CollHit) {
        // 选图后直接进入该图预警编辑页（不再二次点选）
        _state.update {
            it.fork().apply {
                    techMode = "price_alert"
                    pushAlertDraftGid = hit.id
                    pushAlertDraftName = hit.name
                    pushAlertDraftUp = ""
                    pushAlertDraftDown = ""
                    pushFollowSearch = ""
                    collHits = emptyList()
                }
        }
        pushLog("已选 ${hit.name} · 填写涨/跌预警线后保存", "push_watch")
    }

    fun editPushAlert(item: PriceAlertItem) {
        _state.update {
            it.fork().apply {
                    techMode = "price_alert"
                    pushAlertDraftGid = item.groupId
                    pushAlertDraftName = item.groupName
                    pushAlertDraftUp = item.alertUp?.let { v ->
                    if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
                }.orEmpty()
                    pushAlertDraftDown = item.alertDown?.let { v ->
                    if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
                }.orEmpty()
                    collHits = emptyList()
                    pushFollowSearch = ""
                }
        }
    }

    fun clearPushAlertDraft() {
        _state.update {
            it.fork().apply {
                    pushAlertDraftGid = 0
                    pushAlertDraftName = ""
                    pushAlertDraftUp = ""
                    pushAlertDraftDown = ""
                }
        }
    }

    fun clearLogs(mode: String? = null) {
        val m = mode ?: _state.value.techMode
        _state.update { s ->
            val map = s.modeLogs.toMutableMap()
            map[m] = emptyList()
            s.fork().apply { modeLogs = map }
        }
    }

    fun logsText(mode: String? = null): String {
        val m = mode ?: _state.value.techMode
        return (_state.value.modeLogs[m] ?: emptyList()).joinToString("\n")
    }

    fun logsOf(mode: String): List<String> = _state.value.modeLogs[mode] ?: emptyList()

    private fun pushLog(msg: String, mode: String? = null) {
        appendLogLine(BjLog.stamp(msg), mode)
    }

    private fun appendLogLine(line: String, mode: String? = null) {
        val m = mode ?: when (val j = _state.value.activeJob) {
            "synth", "presale", "nb_presale", "nb_synth", "announce", "recommend_lock", "buy", "seg_snipe",
            "push_watch", "announce_push", "discover_push",
            "sell", "precision", "sweep", "batch", "query", "nb_snipe", "ib_presale", "ib_snipe",
            "ib_batch", "ib_sell", "ib_query",
            -> j
            else -> _state.value.techMode
        }.ifBlank { "synth" }
        _state.update { s ->
            val cur = s.modeLogs[m] ?: emptyList()
            val next = (listOf(line) + cur).take(500)
            s.fork().apply { modeLogs = s.modeLogs + (m to next) }
        }
    }

    private fun parseStartToHms(raw: String): Triple<Int, Int, Int>? {
        val s = raw.trim()
        if (s.isBlank() || s == "null" || s == "0") return null
        if (s.contains(":")) {
            val m = Regex("""(\d{1,2}):(\d{2}):(\d{2})""").find(s) ?: return null
            return Triple(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        val digits = s.filter { it.isDigit() }
        val n = digits.toLongOrNull() ?: return null
        if (n <= 0) return null
        val ms = if (n > 10_000_000_000L) n else n * 1000
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Shanghai")).apply {
            timeInMillis = ms
        }
        return Triple(
            cal.get(java.util.Calendar.HOUR_OF_DAY),
            cal.get(java.util.Calendar.MINUTE),
            cal.get(java.util.Calendar.SECOND)
        )
    }

    companion object {
        val QUERY_DEPTHS = listOf(500, 1000, 2000, 3000, 4000, 5000, 6000, 10000)
        private const val PREF_IBOX_TOKEN = "ibox_token"
        private const val PREF_IBOX_UID = "ibox_uid"
        private const val PREF_IBOX_PHONE = "ibox_phone"
        private const val PREF_NB_TOKEN = "nb_token"
        private const val PREF_NB_UID = "nb_uid"
        private const val PREF_NB_MOBILE = "nb_mobile"
        private const val PREF_NB_NICK = "nb_nick"
        private const val PREF_IB_TOKEN = "ib_token"
        private const val PREF_IB_DEVICE = "ib_device_id"
        private const val PREF_IB_UID = "ib_uid"
        private const val PREF_IB_NICK = "ib_nick"
    }
}
