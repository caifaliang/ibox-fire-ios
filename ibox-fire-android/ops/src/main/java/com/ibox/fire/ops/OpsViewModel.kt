package com.ibox.fire.ops

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ibox.fire.ops.data.AccountStore
import com.ibox.fire.ops.data.OpsAccount
import com.ibox.fire.ops.data.OpsCloudApi
import com.ibox.fire.ops.data.OpsDirectNetwork
import com.ibox.fire.ops.data.OpsEndpoints
import com.ibox.fire.ops.data.OpsHttp
import com.ibox.fire.ops.data.OpsPlatform
import com.ibox.fire.ops.data.SiteApi
import com.ibox.fire.ops.data.SynthChannel
import com.ibox.fire.ops.data.SynthHit
import com.ibox.fire.ops.data.SynthMaterial
import com.ibox.fire.fire.DeviceIdMode
import com.ibox.fire.fire.IboxClient
import com.ibox.fire.api.ApiRepository
import com.ibox.fire.api.NbMarketHit
import com.ibox.fire.fire.prestoredCaptchasViaSite
import com.ibox.fire.newbee.NbMergeItem
import com.ibox.fire.newbee.NbPresaleItem
import com.ibox.fire.newbee.NewbeeClient
import com.ibox.fire.ops.fire.MultiAccountBatch
import com.ibox.fire.ops.fire.MultiAccountBuy
import com.ibox.fire.ops.fire.MultiAccountFire
import com.ibox.fire.ops.fire.MultiAccountNbPresale
import com.ibox.fire.ops.fire.MultiAccountNbSnipe
import com.ibox.fire.ops.fire.MultiAccountNbSynth
import com.ibox.fire.ops.fire.MultiAccountPresale
import com.ibox.fire.ops.fire.MultiAccountSell
import com.ibox.fire.ops.ui.OpsCollHit
import com.ibox.fire.ops.ui.OpsH5Activity
import com.ibox.fire.ops.ui.OpsNbH5Activity
import com.ibox.fire.proxy.ProxyPool
import com.ibox.fire.util.JwtUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class OpsPresaleItem(
    val saleId: Long,
    val name: String,
    val price: Double = 0.0,
    val startTime: String = "",
)

data class OpsUiState(
    val tab: Int = 0, // 0账号 1平台 2日志 3官方H5
    // ── 网站会员（未登录整 App 不可用）──
    val siteLoggedIn: Boolean = false,
    val platformToken: String = "",
    val siteUser: String = "",
    val isVip: Boolean = false,
    val isAdmin: Boolean = false,
    val isYearVip: Boolean = false,
    val isMonthVip: Boolean = false,
    val vipExpiresAt: String = "",
    val siteUserInput: String = "",
    val sitePassInput: String = "",
    val siteLoginLoading: Boolean = false,
    val siteLoginErr: String = "",
    val accounts: List<OpsAccount> = emptyList(),
    /** 账号页展开的平台 */
    val accountsExpandedId: String = OpsPlatform.IBOX.id,
    /** 平台页展开的平台 */
    val platformExpandedId: String = OpsPlatform.IBOX.id,
    /** 官方H5 Tab：空=选平台；ibox|newbee=选账号 */
    val h5ParkPlatform: String = "",
    val verifying: Boolean = false,
    val phone: String = "",
    val code: String = "",
    val tokenInput: String = "",
    val noteInput: String = "",
    val opsSecret: String = "",
    val botStatusText: String = "",
    val botBusy: Boolean = false,
    /** NapCat 登录二维码 PNG；need_qr 时展示 */
    val botQrPng: ByteArray? = null,
    val botNeedQr: Boolean = false,
    /** 顶栏机器人状态条：hidden|green|orange|yellow|red（green 展示时收起为 hidden） */
    val botBannerLevel: String = "hidden",
    val botBannerText: String = "",
    val botUiPolling: Boolean = false,
    val extractUrl: String = "",
    // ── 对齐用户版 SynthPane ──
    val synthQuery: String = "",
    val activities: List<SynthHit> = emptyList(),
    val selected: SynthHit? = null,
    val listExpanded: Boolean = true,
    val busyMsg: String = "",
    val channels: List<SynthChannel> = emptyList(),
    val channelId: Long = 0L,
    val materials: List<SynthMaterial> = emptyList(),
    val checkedAlbums: Set<Long> = emptySet(),
    val fireH: Int = 0,
    val fireM: Int = 0,
    val fireS: Int = 0,
    val qty: String = "1",
    val synthRoute: String = "proxy", // direct | proxy
    val synthAllowBatch: Boolean = true,
    val synthBatchChunk: Int = 10, // 0满额 1每次1 10每次10
    val running: Boolean = false,
    val accountLogs: Map<String, List<String>> = emptyMap(),
    val logFilterId: String = "",
    val status: String = "",
    val statusIsError: Boolean = false,
    val smsLoading: Boolean = false,
    val smsSent: Boolean = false,
    val loginLoading: Boolean = false,
    val fireResults: Map<String, Int> = emptyMap(),
    /** 平台工作区：空=模块入口；ibox: synth|buy|sell|unlist|presale；nb: nb_synth|nb_snipe|nb_presale */
    val platformWorkTab: String = "",
    // ── 批量捡漏 / 卖求购 / 上下架（读账号设置密码）──
    val batchKind: String = "buy", // buy | sell | unlist
    /** 上下架页：list | unlist */
    val batchAction: String = "list",
    val batchSearch: String = "",
    val batchHits: List<OpsCollHit> = emptyList(),
    val batchGid: Long = 0L,
    val batchName: String = "",
    val batchPrice: String = "",
    val batchQty: String = "1",
    val batchBuyMode: String = "cross",
    val batchBuyInterval: String = "6",
    val batchRequirePay: Boolean = true,
    val batchSellTimed: Boolean = false,
    val batchFireH: Int = 0,
    val batchFireM: Int = 0,
    val batchFireS: Int = 0,
    val batchSafeMode: Boolean = true,
    val tradeRunning: Boolean = false,
    // ── iBox 抢购 ──
    val presaleItems: List<OpsPresaleItem> = emptyList(),
    val presaleSelected: OpsPresaleItem? = null,
    val presaleListExpanded: Boolean = true,
    val presaleQty: String = "1",
    val presaleBusy: String = "",
    // ── NewBee 登录表单 ──
    val nbPassInput: String = "",
    val nbLoginErr: String = "",
    // ── NewBee 抢合 ──
    val nbSynthQuery: String = "",
    val nbSynthItems: List<com.ibox.fire.newbee.NbMergeItem> = emptyList(),
    val nbSynthSelected: com.ibox.fire.newbee.NbMergeItem? = null,
    val nbSynthMaterials: List<com.ibox.fire.newbee.NbMergeMaterial> = emptyList(),
    val nbSynthBfType: Int = 0,
    val nbSynthQty: String = "1",
    val nbSynthBusy: String = "",
    val nbSynthListExpanded: Boolean = true,
    // ── NewBee 捡漏 ──
    val nbSnipeSearch: String = "",
    val nbSnipeHits: List<com.ibox.fire.api.NbMarketHit> = emptyList(),
    val nbSnipePid: Long = 0L,
    val nbSnipeName: String = "",
    val nbSnipePrice: String = "",
    val nbSnipeQty: String = "1",
    val nbSnipeMode: String = "cross",
    // ── NewBee 抢购 ──
    val nbPresaleItems: List<com.ibox.fire.newbee.NbPresaleItem> = emptyList(),
    val nbPresaleSelected: com.ibox.fire.newbee.NbPresaleItem? = null,
    val nbPresaleQty: String = "1",
    val nbPresaleBusy: String = "",
    val nbPresaleListExpanded: Boolean = true,
)

class OpsViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AccountStore(app)
    private val site = SiteApi()
    private val nbApi = ApiRepository()
    private val prefs = app.getSharedPreferences("ops_prefs", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(OpsUiState())
    val state: StateFlow<OpsUiState> = _state
    private var fire: MultiAccountFire? = null
    private var buyFire: MultiAccountBuy? = null
    private var sellFire: MultiAccountSell? = null
    private var batchFire: MultiAccountBatch? = null
    private var presaleFire: MultiAccountPresale? = null
    private var nbSynthFire: MultiAccountNbSynth? = null
    private var nbSnipeFire: MultiAccountNbSnipe? = null
    private var nbPresaleFire: MultiAccountNbPresale? = null
    private var presaleJobRunning = false
    private var nbSnipeSearchJob: Job? = null
    private var botUiJob: Job? = null
    private val collHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.CHINA)
    private var loginDeviceId: String =
        prefs.getString("login_device", "")!!.ifBlank {
            UUID.randomUUID().toString().also {
                prefs.edit().putString("login_device", it).apply()
            }
        }

    init {
        // 绑定非 VPN 网卡，避免家里 Clash 假 IP 掐断云端请求
        runCatching {
            OpsDirectNetwork.ensure(getApplication())
            OpsHttp.refreshClient()
        }
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        val pt = prefs.getString("platform_token", "")!!
        val siteUser = prefs.getString("site_user", "")!!
        _state.update {
            it.copy(
                accounts = store.load(),
                platformToken = pt,
                siteUser = siteUser,
                siteLoggedIn = pt.isNotBlank(),
                isVip = prefs.getBoolean("is_vip", false),
                isAdmin = prefs.getBoolean("is_admin", false),
                isYearVip = prefs.getBoolean("is_year_vip", false),
                isMonthVip = prefs.getBoolean("is_month_vip", false),
                vipExpiresAt = prefs.getString("vip_expires_at", "")!!,
                siteUserInput = siteUser,
                opsSecret = prefs.getString("ops_secret", "")!!,
                extractUrl = prefs.getString("extract_url", ProxyPool.DEFAULT_EXTRACT_URL)!!,
                synthRoute = prefs.getString("synth_route", "proxy")!!.ifBlank { "proxy" },
                synthBatchChunk = prefs.getInt("synth_batch_chunk", 10),
                synthAllowBatch = prefs.getBoolean("synth_allow_batch", true),
                qty = prefs.getString("qty", "1")!!,
                fireH = cal.get(Calendar.HOUR_OF_DAY),
                fireM = cal.get(Calendar.MINUTE),
                fireS = 0,
                batchFireH = cal.get(Calendar.HOUR_OF_DAY),
                batchFireM = cal.get(Calendar.MINUTE),
                batchFireS = 0,
            )
        }
        if (pt.isNotBlank()) refreshSiteMe()
    }

    fun setSiteUserInput(v: String) = _state.update { it.copy(siteUserInput = v) }
    fun setSitePassInput(v: String) = _state.update { it.copy(sitePassInput = v) }

    private fun persistSiteSession() {
        val s = _state.value
        prefs.edit()
            .putString("platform_token", s.platformToken)
            .putString("site_user", s.siteUser)
            .putBoolean("is_vip", s.isVip)
            .putBoolean("is_admin", s.isAdmin)
            .putBoolean("is_year_vip", s.isYearVip)
            .putBoolean("is_month_vip", s.isMonthVip)
            .putString("vip_expires_at", s.vipExpiresAt)
            .apply()
    }

    fun siteLogin() {
        val user = _state.value.siteUserInput.trim()
        val pass = _state.value.sitePassInput
        if (user.isBlank() || pass.isBlank()) {
            _state.update { it.copy(siteLoginErr = "请输入用户名和密码") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(siteLoginLoading = true, siteLoginErr = "") }
            val r = withContext(Dispatchers.IO) { site.siteLogin(user, pass) }
            r.fold(
                onSuccess = { u ->
                    _state.update {
                        it.copy(
                            siteLoginLoading = false,
                            siteLoggedIn = true,
                            platformToken = u.token,
                            siteUser = u.username,
                            isVip = u.isVip,
                            isAdmin = u.isAdmin,
                            isYearVip = u.isYearVip,
                            isMonthVip = u.isMonthVip,
                            vipExpiresAt = u.vipExpiresAt,
                            sitePassInput = "",
                            siteLoginErr = "",
                            status = buildString {
                                append("网站登录成功 ${u.username}")
                                when {
                                    u.isAdmin -> append(" · 管理员")
                                    u.isYearVip -> append(" · 年卡")
                                    u.isMonthVip -> append(" · 月卡")
                                    u.isVip -> append(" · VIP")
                                    else -> append(" · 非VIP")
                                }
                            },
                            statusIsError = !u.isVip && !u.isAdmin,
                        )
                    }
                    persistSiteSession()
                    appendSys(
                        "网站登录 ${u.username} VIP=${u.isVip}" +
                            when {
                                u.isYearVip || u.isAdmin -> " 年卡"
                                u.isMonthVip -> " 月卡"
                                else -> ""
                            },
                    )
                    if (!u.isVip && !u.isAdmin) {
                        appendSys("非 VIP：可浏览，不可开火（与网站一致）")
                    }
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            siteLoginLoading = false,
                            siteLoginErr = e.message ?: "登录失败",
                        )
                    }
                },
            )
        }
    }

    fun refreshSiteMe() {
        val pt = _state.value.platformToken
        if (pt.isBlank()) return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { site.siteMe(pt) }
            r.fold(
                onSuccess = { u ->
                    _state.update {
                        it.copy(
                            siteLoggedIn = true,
                            siteUser = u.username.ifBlank { it.siteUser },
                            isVip = u.isVip,
                            isAdmin = u.isAdmin,
                            isYearVip = u.isYearVip,
                            isMonthVip = u.isMonthVip,
                            vipExpiresAt = u.vipExpiresAt,
                        )
                    }
                    persistSiteSession()
                },
                onFailure = { e ->
                    if (e.message?.contains("过期") == true || e.message?.contains("401") == true) {
                        siteLogout(silent = true)
                        setStatus("网站会员已过期，请重新登录", true)
                    }
                },
            )
        }
    }

    fun siteLogout(silent: Boolean = false) {
        stopFire()
        _state.update {
            it.copy(
                siteLoggedIn = false,
                platformToken = "",
                siteUser = "",
                isVip = false,
                isAdmin = false,
                isYearVip = false,
                isMonthVip = false,
                vipExpiresAt = "",
                sitePassInput = "",
                siteLoginErr = "",
                status = if (silent) it.status else "已退出网站会员",
                statusIsError = false,
            )
        }
        persistSiteSession()
        if (!silent) appendSys("已退出网站会员")
    }

    /** 未登录 / 非 VIP：拦截开火。浏览与账号管理在登录后可用。 */
    private fun ensureSiteVip(action: String): Boolean {
        val s = _state.value
        if (!s.siteLoggedIn || s.platformToken.isBlank()) {
            setStatus("请先登录网站会员", true)
            return false
        }
        if (!s.isVip && !s.isAdmin) {
            setStatus("非 VIP，无法$action（与网站一致）", true)
            return false
        }
        return true
    }

    fun setPlatformWorkTab(tab: String) {
        val t = when (tab.trim()) {
            "", "synth", "buy", "sell", "unlist", "presale",
            "nb_synth", "nb_snipe", "nb_presale",
            -> tab.trim()
            else -> ""
        }
        _state.update {
            it.copy(
                platformWorkTab = t,
                batchKind = when (t) {
                    "sell" -> "sell"
                    "unlist" -> "unlist"
                    "buy" -> "buy"
                    else -> it.batchKind
                },
            )
        }
        when (t) {
            "presale" -> if (_state.value.presaleItems.isEmpty()) refreshPresaleList()
            "nb_presale" -> if (_state.value.nbPresaleItems.isEmpty()) refreshNbPresaleList()
            "nb_synth" -> if (_state.value.nbSynthItems.isEmpty()) refreshNbSynthList()
        }
    }

    fun setNbPassInput(v: String) = _state.update { it.copy(nbPassInput = v) }
    fun setNbSynthBfType(v: Int) = _state.update {
        it.copy(nbSynthBfType = if (v == 1) 1 else 0)
    }
    fun setNbSynthQuery(v: String) = _state.update { it.copy(nbSynthQuery = v) }
    fun setNbSynthQty(v: String) = _state.update { it.copy(nbSynthQty = v.filter { ch -> ch.isDigit() }.ifBlank { v }) }
    fun setNbSnipePrice(v: String) = _state.update { it.copy(nbSnipePrice = v) }
    fun setNbSnipeQty(v: String) = _state.update { it.copy(nbSnipeQty = v) }
    fun setNbSnipeMode(v: String) = _state.update {
        it.copy(nbSnipeMode = if (v in setOf("fast", "batch", "cross")) v else "cross")
    }
    fun setNbPresaleQty(v: String) = _state.update { it.copy(nbPresaleQty = v) }

    fun setBatchKind(v: String) = _state.update {
        it.copy(batchKind = when (v) {
            "sell" -> "sell"
            "unlist" -> "unlist"
            else -> "buy"
        })
    }

    fun setBatchAction(v: String) = _state.update {
        it.copy(batchAction = if (v == "unlist") "unlist" else "list")
    }

    fun setBatchSafeMode(v: Boolean) = _state.update { it.copy(batchSafeMode = v) }
    fun setPresaleQty(v: String) = _state.update { it.copy(presaleQty = v) }

    fun refreshPresaleList() {
        val token = anyToken(OpsPlatform.IBOX.id)
        if (token.isNullOrBlank()) {
            setStatus("请先添加 iBox 账号", true)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(presaleBusy = "拉取发售列表…") }
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val client = IboxClient(token, deviceIdMode = DeviceIdMode.STABLE_MD5)
                    val data = client.get("/public-service/sale-infos?pageNo=1&pageSize=30&sortField=0&sortType=1")
                    if (data.optLong("code", -1) != 0L) {
                        error(data.optString("message", "列表失败"))
                    }
                    val arr = data.optJSONObject("data")?.optJSONArray("list") ?: JSONArray()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val a = arr.optJSONObject(i) ?: continue
                            val gid = a.optJSONObject("digitalCollectionGroup")
                            val saleId = a.optLong("id").takeIf { it > 0 }
                                ?: a.optLong("saleId").takeIf { it > 0 }
                                ?: continue
                            add(
                                OpsPresaleItem(
                                    saleId = saleId,
                                    name = gid?.optString("name")
                                        ?: a.optString("name").ifBlank { "发售 #$saleId" },
                                    price = a.optDouble("price", a.optDouble("salePrice", 0.0)),
                                    startTime = a.opt("onSaleTime")?.toString()
                                        ?.takeIf { it.isNotBlank() && it != "null" }
                                        ?: a.opt("startTime")?.toString()
                                            ?.takeIf { it.isNotBlank() && it != "null" }
                                        ?: "",
                                ),
                            )
                        }
                    }
                }
            }
            r.fold(
                onSuccess = { items ->
                    _state.update {
                        it.copy(
                            presaleItems = items,
                            presaleBusy = "",
                            presaleListExpanded = it.presaleSelected == null,
                            status = "发售 ${items.size} 条",
                            statusIsError = false,
                        )
                    }
                },
                onFailure = { e ->
                    _state.update { it.copy(presaleBusy = "") }
                    setStatus(e.message ?: "发售列表失败", true)
                },
            )
        }
    }

    fun selectPresale(item: OpsPresaleItem) {
        _state.update {
            it.copy(
                presaleSelected = item,
                presaleListExpanded = false,
            )
        }
        parseStartToHms(item.startTime)?.let { (h, m, sec) ->
            _state.update { it.copy(fireH = h, fireM = m, fireS = sec) }
            appendSys("抢购已填开火时间 %02d:%02d:%02d".format(h, m, sec))
        }
    }

    fun clearPresaleSelection() {
        _state.update {
            it.copy(presaleSelected = null, presaleListExpanded = true)
        }
    }

    fun setPresaleListExpanded(v: Boolean) = _state.update { it.copy(presaleListExpanded = v) }

    fun searchBatchColl(q: String) {
        _state.update { it.copy(batchSearch = q) }
        val qq = q.trim()
        if (qq.isBlank()) {
            _state.update { it.copy(batchHits = emptyList()) }
            return
        }
        viewModelScope.launch {
            val hits = withContext(Dispatchers.IO) {
                runCatching {
                    val url = "https://ai.iboxai.top/api/collections/search?q=" +
                        java.net.URLEncoder.encode(qq, "UTF-8")
                    val req = Request.Builder().url(url).get().build()
                    collHttp.newCall(req).execute().use { resp ->
                        val text = resp.body?.string().orEmpty().trim()
                        val arr = when {
                            text.startsWith("[") -> JSONArray(text)
                            else -> {
                                val o = JSONObject(text.ifBlank { "{}" })
                                o.optJSONArray("items")
                                    ?: o.optJSONArray("results")
                                    ?: o.optJSONArray("data")
                                    ?: o.optJSONObject("data")?.optJSONArray("list")
                                    ?: JSONArray()
                            }
                        }
                        buildList {
                            for (i in 0 until arr.length()) {
                                val a = arr.optJSONObject(i) ?: continue
                                val id = a.optLong("id").takeIf { it > 0 }
                                    ?: a.optLong("groupId").takeIf { it > 0 }
                                    ?: continue
                                val name = a.optString("name").ifBlank { a.optString("title") }
                                add(OpsCollHit(id, name.ifBlank { "GID $id" }))
                            }
                        }
                    }
                }.getOrElse { emptyList() }
            }
            _state.update { it.copy(batchHits = hits) }
        }
    }

    fun pickBatchColl(hit: OpsCollHit) {
        _state.update {
            it.copy(
                batchGid = hit.id,
                batchName = hit.name,
                batchSearch = "",
                batchHits = emptyList(),
            )
        }
    }

    fun clearBatchColl() {
        _state.update { it.copy(batchGid = 0, batchName = "", batchHits = emptyList()) }
    }

    fun setBatchPrice(v: String) = _state.update { it.copy(batchPrice = v) }
    fun setBatchQty(v: String) = _state.update { it.copy(batchQty = v) }
    fun setBatchBuyMode(v: String) = _state.update { it.copy(batchBuyMode = v) }
    fun setBatchBuyInterval(v: String) = _state.update { it.copy(batchBuyInterval = v) }
    fun setBatchRequirePay(v: Boolean) = _state.update { it.copy(batchRequirePay = v) }
    fun setBatchSellTimed(v: Boolean) = _state.update { it.copy(batchSellTimed = v) }
    fun setBatchFireH(v: Int) = _state.update { it.copy(batchFireH = v) }
    fun setBatchFireM(v: Int) = _state.update { it.copy(batchFireM = v) }
    fun setBatchFireS(v: Int) = _state.update { it.copy(batchFireS = v) }

    fun setTab(v: Int) = _state.update {
        it.copy(
            tab = v.coerceIn(0, 3),
            h5ParkPlatform = if (v == 3) it.h5ParkPlatform else it.h5ParkPlatform,
        )
    }

    fun setH5ParkPlatform(id: String) = _state.update {
        it.copy(h5ParkPlatform = when (id.trim()) {
            OpsPlatform.IBOX.id, OpsPlatform.NEWBEE.id -> id.trim()
            else -> ""
        })
    }

    fun toggleAccountsPlatform(id: String) {
        _state.update {
            it.copy(accountsExpandedId = if (it.accountsExpandedId == id) "" else id)
        }
    }

    fun togglePlatformPanel(id: String) {
        _state.update {
            val closing = it.platformExpandedId == id
            it.copy(
                platformExpandedId = if (closing) "" else id,
                // 展开平台时回到模块入口，不默认展开某一个功能
                platformWorkTab = if (closing) it.platformWorkTab else "",
            )
        }
    }

    fun accountsOf(platformId: String): List<OpsAccount> =
        _state.value.accounts.filter {
            OpsPlatform.fromId(it.platformId).id == OpsPlatform.fromId(platformId).id
        }

    fun setPhone(v: String) = _state.update { it.copy(phone = v.filter { ch -> !ch.isWhitespace() }) }
    fun setCode(v: String) = _state.update { it.copy(code = v.trim()) }
    fun setTokenInput(v: String) = _state.update { it.copy(tokenInput = v) }
    fun setNoteInput(v: String) = _state.update { it.copy(noteInput = v) }
    fun setOpsSecret(v: String) {
        prefs.edit().putString("ops_secret", v).apply()
        _state.update { it.copy(opsSecret = v) }
        ensureBotWatchRunning()
    }

    fun ensureBotWatchRunning() {
        val secret = _state.value.opsSecret
        val app = getApplication<Application>()
        if (secret.isBlank()) OpsBotWatchService.stop(app)
        else OpsBotWatchService.start(app, secret)
    }
    fun setExtractUrl(v: String) {
        prefs.edit().putString("extract_url", v).apply()
        _state.update { it.copy(extractUrl = v) }
    }
    fun setSynthQuery(v: String) = _state.update { it.copy(synthQuery = v) }
    fun setQty(v: String) {
        prefs.edit().putString("qty", v).apply()
        _state.update { it.copy(qty = v) }
    }
    fun setFireH(v: Int) = _state.update { it.copy(fireH = v) }
    fun setFireM(v: Int) = _state.update { it.copy(fireM = v) }
    fun setFireS(v: Int) = _state.update { it.copy(fireS = v) }
    fun setListExpanded(v: Boolean) = _state.update { it.copy(listExpanded = v) }
    fun setLogFilter(id: String) = _state.update { it.copy(logFilterId = id) }

    fun setSynthRoute(route: String) {
        prefs.edit().putString("synth_route", route).apply()
        _state.update { it.copy(synthRoute = route) }
    }

    fun setBatchMode(allowBatch: Boolean, chunk: Int) {
        prefs.edit().putBoolean("synth_allow_batch", allowBatch).putInt("synth_batch_chunk", chunk).apply()
        _state.update { it.copy(synthAllowBatch = allowBatch, synthBatchChunk = chunk) }
    }

    fun toggleSelect(id: String) {
        val list = _state.value.accounts.map {
            if (it.id == id) it.copy(selected = !it.selected) else it
        }
        store.save(list)
        _state.update { it.copy(accounts = list) }
    }

    fun selectAll(sel: Boolean) {
        val list = _state.value.accounts.map { it.copy(selected = sel) }
        store.save(list)
        _state.update { it.copy(accounts = list) }
    }

    fun selectAllInPlatform(platformId: String, sel: Boolean) {
        val pid = OpsPlatform.fromId(platformId).id
        val list = _state.value.accounts.map {
            if (OpsPlatform.fromId(it.platformId).id == pid) it.copy(selected = sel) else it
        }
        store.save(list)
        _state.update { it.copy(accounts = list) }
    }

    fun removeAccount(id: String) {
        val list = _state.value.accounts.filterNot { it.id == id }
        store.save(list)
        _state.update { it.copy(accounts = list) }
    }

    fun copyToken(a: OpsAccount) {
        val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ops-token", a.token))
        setStatus("已复制 token", false)
    }

    /** 本机保存支付/寄售密码，不上传云端。 */
    fun saveAccountSecrets(id: String, payPassword: String, consignPassword: String) {
        val list = _state.value.accounts.map {
            if (it.id != id) it
            else it.copy(
                payPassword = payPassword.trim(),
                consignPassword = consignPassword.trim(),
                updatedAt = System.currentTimeMillis(),
            )
        }
        store.save(list)
        _state.update { it.copy(accounts = list) }
        setStatus("已保存账号密码配置", false)
    }

    fun openH5(a: OpsAccount) {
        val p = OpsPlatform.fromId(a.platformId)
        if (!p.h5Ready) {
            setStatus("${p.title} 官方 H5 尚未接入", true)
            return
        }
        when (p) {
            OpsPlatform.NEWBEE -> {
                OpsNbH5Activity.open(
                    getApplication(),
                    token = a.token,
                    uid = a.uid.takeIf { it > 0 }?.toString().orEmpty(),
                )
            }
            else -> {
                val did = a.deviceId.ifBlank { loginDeviceId }
                OpsH5Activity.open(
                    getApplication(),
                    token = a.token,
                    deviceId = did,
                    uid = a.uid,
                    accountId = a.id,
                    payPassword = a.payPassword,
                    consignPassword = a.consignPassword,
                )
            }
        }
    }

    fun verifyOne(id: String) {
        val a = _state.value.accounts.find { it.id == id } ?: return
        viewModelScope.launch {
            _state.update { it.copy(verifying = true, status = "验活中…", statusIsError = false) }
            val r = withContext(Dispatchers.IO) { verifyAccountToken(a) }
            val ok = r.isSuccess
            val err = r.exceptionOrNull()?.message.orEmpty()
            if (ok) {
                patchAlive(id, true)
                setStatus("${accountTag(a)} 有效", false)
            } else if (shouldKickAfterVerify(a, err)) {
                kickAccount(id, "验活踢出 ${accountTag(a)}：$err")
                setStatus("${accountTag(a)} Token 无效，已踢出账号池", true)
            } else {
                patchAlive(id, false)
                setStatus("${accountTag(a)} 验活失败：${err.take(48).ifBlank { "未知错误" }}", true)
            }
            _state.update { it.copy(verifying = false) }
        }
    }

    fun verifyPlatform(platformId: String) {
        val list = accountsOf(platformId)
        if (list.isEmpty()) {
            setStatus("该平台暂无账号", true)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(verifying = true, status = "一键验活 ${list.size} 号…", statusIsError = false) }
            val results = withContext(Dispatchers.IO) {
                coroutineScope {
                    list.map { a ->
                        async {
                            val r = verifyAccountToken(a)
                            Triple(a, r.isSuccess, r.exceptionOrNull()?.message.orEmpty())
                        }
                    }.awaitAll()
                }
            }
            val kickIds = results
                .filter { (a, ok, err) -> !ok && shouldKickAfterVerify(a, err) }
                .map { it.first.id }
                .toSet()
            var cur = store.load()
            results.forEach { (a, ok, _) ->
                if (a.id in kickIds) return@forEach
                cur = cur.map { if (it.id == a.id) it.copy(alive = ok) else it }
            }
            val kicked = cur.filter { it.id in kickIds }
            cur = cur.filterNot { it.id in kickIds }
            store.save(cur)
            val live = results.count { it.second }
            val total = results.size
            val kickN = kickIds.size
            _state.update {
                it.copy(
                    accounts = cur,
                    verifying = false,
                    status = buildString {
                        append("验活完成 · 有效 $live / $total")
                        if (kickN > 0) append(" · 踢出 $kickN 个失效号")
                    },
                    statusIsError = live < total,
                )
            }
            kicked.forEach { appendSys("验活踢出 ${accountTag(it)}") }
            appendSys("验活 ${OpsPlatform.fromId(platformId).title} · 有效 $live/$total · 踢出 $kickN")
        }
    }

    private fun verifyAccountToken(a: OpsAccount): Result<Pair<String, Long>> =
        when (OpsPlatform.fromId(a.platformId)) {
            OpsPlatform.NEWBEE -> site.verifyNewbeeToken(a.token)
            else -> site.verifyToken(a.token)
        }

    private fun shouldKickAfterVerify(a: OpsAccount, message: String): Boolean {
        if (OpsPlatform.fromId(a.platformId) == OpsPlatform.NEWBEE) {
            return SiteApi.isNewbeeAuthExpired(message) || shouldKickDeadToken(message)
        }
        return JwtUtil.isAuthMessage(message) || shouldKickDeadToken(message)
    }

    private fun shouldKickDeadToken(message: String): Boolean {
        val m = message
        return m.contains("密码错误") ||
            m.contains("Token无效") ||
            m.contains("token无效", ignoreCase = true) ||
            m.contains("Token 无效") ||
            m.contains("已过期") ||
            m.contains("已失效") ||
            (m.contains("[401]") || m.contains("HTTP 401"))
    }

    private fun kickAccount(id: String, log: String) {
        val list = _state.value.accounts.filterNot { it.id == id }
        store.save(list)
        _state.update { it.copy(accounts = list) }
        if (log.isNotBlank()) appendSys(log)
    }

    private fun patchAlive(id: String, ok: Boolean) {
        val list = _state.value.accounts.map { if (it.id == id) it.copy(alive = ok) else it }
        store.save(list)
        _state.update { it.copy(accounts = list) }
    }

    fun sendSms() {
        val phone = _state.value.phone.filter { !it.isWhitespace() }
        if (phone.length < 11) {
            setStatus("请输入11位手机号", true)
            return
        }
        viewModelScope.launch {
            _state.update {
                it.copy(
                    smsLoading = true,
                    smsSent = false,
                    status = "正在走网站极验发码（与用户版相同接口，约10～60秒）…",
                    statusIsError = false,
                )
            }
            appendSys("发码请求 phone=$phone · /api/snipe/send-sms-auto")
            val r = withContext(Dispatchers.IO) { site.sendSmsAuto(phone, loginDeviceId) }
            r.onSuccess { back ->
                if (back.isNotBlank()) {
                    loginDeviceId = back
                    prefs.edit().putString("login_device", back).apply()
                }
            }
            _state.update {
                it.copy(
                    smsLoading = false,
                    smsSent = r.isSuccess,
                    status = if (r.isSuccess) "验证码已发送，请查收短信"
                    else (r.exceptionOrNull()?.message ?: "发码失败"),
                    statusIsError = r.isFailure,
                )
            }
            appendSys(if (r.isSuccess) "发码成功" else "发码失败: ${r.exceptionOrNull()?.message}")
        }
    }

    fun loginSms() {
        val s = _state.value
        val phone = s.phone.filter { !it.isWhitespace() }
        val code = s.code.trim()
        if (phone.isBlank() || code.isBlank()) {
            setStatus("请输入手机号和验证码", true)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(loginLoading = true, status = "登录中…", statusIsError = false) }
            val r = withContext(Dispatchers.IO) { site.loginSms(phone, code, loginDeviceId) }
            r.fold(
                onSuccess = { (token, uid) ->
                    addAccount(token, uid, phone, s.noteInput, "apk")
                    _state.update {
                        it.copy(loginLoading = false, code = "", status = "已上号 uid=$uid", statusIsError = false)
                    }
                    appendSys("短信登录成功 uid=$uid phone=$phone")
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(loginLoading = false, status = e.message ?: "登录失败", statusIsError = true)
                    }
                    appendSys("登录失败: ${e.message}")
                }
            )
        }
    }

    fun addToken() {
        val raw = _state.value.tokenInput
        val platform = OpsPlatform.fromId(_state.value.accountsExpandedId)
        viewModelScope.launch {
            _state.update { it.copy(loginLoading = true, status = "校验 Token…", statusIsError = false) }
            // NewBee：官网 H5 票不走 iBox 验活，直接落库
            if (platform == OpsPlatform.NEWBEE) {
                val token = JwtUtil.normalize(raw)
                if (token.isBlank()) {
                    _state.update {
                        it.copy(loginLoading = false, status = "Token 无效", statusIsError = true)
                    }
                    return@launch
                }
                val uid = JwtUtil.uid(token) ?: 0L
                addAccount(token, uid, "", _state.value.noteInput, "apk")
                _state.update {
                    it.copy(
                        loginLoading = false,
                        tokenInput = "",
                        status = "已添加 NewBee${if (uid > 0) " uid=$uid" else ""}",
                        statusIsError = false,
                    )
                }
                appendSys("NewBee Token 上号${if (uid > 0) " uid=$uid" else ""}")
                return@launch
            }
            val r = withContext(Dispatchers.IO) { site.verifyToken(raw) }
            r.fold(
                onSuccess = { (token, uid) ->
                    addAccount(token, uid, "", _state.value.noteInput, "apk")
                    _state.update {
                        it.copy(loginLoading = false, tokenInput = "", status = "已添加 uid=$uid", statusIsError = false)
                    }
                    appendSys("Token 上号 uid=$uid")
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(loginLoading = false, status = e.message ?: "Token 无效", statusIsError = true)
                    }
                }
            )
        }
    }

    private fun addAccount(token: String, uid: Long, phone: String, note: String, source: String) {
        val platformId = _state.value.accountsExpandedId
            .ifBlank { OpsPlatform.IBOX.id }
            .let { OpsPlatform.fromId(it).id }
        val acc = OpsAccount(
            id = UUID.randomUUID().toString(),
            phone = phone,
            uid = uid,
            token = JwtUtil.normalize(token),
            note = note.trim(),
            source = source,
            platformId = platformId,
            deviceId = loginDeviceId,
            selected = true,
            alive = true,
        )
        store.upsert(acc)
        _state.update { it.copy(accounts = store.load(), noteInput = "") }
    }

    /** 拉活动/详情用票：优先「已选且验活通过」→「验活通过」→「已选」→ 任意。 */
    private fun tokenCandidates(platformId: String = OpsPlatform.IBOX.id): List<OpsAccount> {
        val pid = OpsPlatform.fromId(platformId).id
        val pool = _state.value.accounts.filter { OpsPlatform.fromId(it.platformId).id == pid }
        val ordered = linkedSetOf<OpsAccount>()
        pool.filter { it.selected && it.alive == true }.forEach { ordered.add(it) }
        pool.filter { it.alive == true }.forEach { ordered.add(it) }
        pool.filter { it.selected && it.alive != false }.forEach { ordered.add(it) }
        pool.filter { it.alive != false }.forEach { ordered.add(it) }
        pool.forEach { ordered.add(it) }
        return ordered.toList()
    }

    private fun anyToken(platformId: String = OpsPlatform.IBOX.id): String? =
        tokenCandidates(platformId).firstOrNull()?.token

    fun refreshActivities() {
        val q = _state.value.synthQuery.trim()
        val candidates = tokenCandidates(OpsPlatform.IBOX.id)
        if (candidates.isEmpty()) {
            setStatus("请先在「账号」页为 iBox 添加账号", true)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busyMsg = "搜索活动…") }
            var lastErr: String? = null
            for (acc in candidates) {
                val r = withContext(Dispatchers.IO) { site.searchSynth(acc.token, q) }
                val ok = r.getOrNull()
                if (ok != null) {
                    if (acc.alive != true) patchAlive(acc.id, true)
                    _state.update {
                        it.copy(
                            activities = ok,
                            busyMsg = "",
                            listExpanded = it.selected == null,
                            status = "找到 ${ok.size} 个活动 · 用 ${accountTag(acc)}",
                            statusIsError = false,
                        )
                    }
                    return@launch
                }
                val err = r.exceptionOrNull()?.message.orEmpty()
                lastErr = err
                if (JwtUtil.isAuthMessage(err) || shouldKickDeadToken(err)) {
                    kickAccount(acc.id, "拉活动 401，踢出 ${accountTag(acc)}")
                    continue
                }
                break
            }
            _state.update { it.copy(busyMsg = "") }
            setStatus(lastErr ?: "查询失败", true)
        }
    }

    fun selectActivity(a: SynthHit) {
        _state.update {
            it.copy(selected = a, listExpanded = false, busyMsg = "加载详情…", channels = emptyList(), materials = emptyList())
        }
        parseStartToHms(a.startTime)?.let { (h, m, sec) ->
            _state.update { it.copy(fireH = h, fireM = m, fireS = sec) }
            appendSys("已自动填入开火时间 %02d:%02d:%02d".format(h, m, sec))
        }
        viewModelScope.launch {
            var lastErr: String? = null
            for (acc in tokenCandidates(OpsPlatform.IBOX.id)) {
                val r = withContext(Dispatchers.IO) { site.fetchActivityDetail(a.id, acc.token) }
                val d = r.getOrNull()
                if (d != null) {
                    if (acc.alive != true) patchAlive(acc.id, true)
                    val ch0 = d.channels.firstOrNull()?.id ?: 0L
                    _state.update {
                        it.copy(
                            channels = d.channels,
                            channelId = ch0,
                            materials = d.materials,
                            checkedAlbums = d.materials.map { m -> m.albumId }.filter { id -> id > 0 }.toSet(),
                            busyMsg = "",
                            selected = a.copy(name = d.name.ifBlank { a.name }),
                        )
                    }
                    appendSys("活动详情已加载 · 通道${d.channels.size} · 材料${d.materials.size} · ${accountTag(acc)}")
                    return@launch
                }
                val err = r.exceptionOrNull()?.message.orEmpty()
                lastErr = err
                if (JwtUtil.isAuthMessage(err) || shouldKickDeadToken(err)) {
                    kickAccount(acc.id, "详情 401，踢出 ${accountTag(acc)}")
                    continue
                }
                break
            }
            _state.update { it.copy(busyMsg = "") }
            appendSys("详情失败: ${lastErr ?: "无可用账号"}")
        }
    }

    fun clearSynthSelection() {
        if (_state.value.running) {
            setStatus("抢合进行中，请先停止", true)
            return
        }
        _state.update {
            it.copy(
                selected = null,
                listExpanded = true,
                channels = emptyList(),
                channelId = 0L,
                materials = emptyList(),
                checkedAlbums = emptySet(),
            )
        }
    }

    fun selectChannel(cid: Long) {
        _state.update { it.copy(channelId = cid) }
        viewModelScope.launch {
            for (acc in tokenCandidates(OpsPlatform.IBOX.id)) {
                val r = withContext(Dispatchers.IO) { site.fetchChannelMaterials(cid, acc.token) }
                val mats = r.getOrNull()
                if (mats != null) {
                    if (acc.alive != true) patchAlive(acc.id, true)
                    _state.update {
                        it.copy(
                            materials = mats,
                            checkedAlbums = mats.map { m -> m.albumId }.filter { id -> id > 0 }.toSet(),
                        )
                    }
                    return@launch
                }
                val err = r.exceptionOrNull()?.message.orEmpty()
                if (JwtUtil.isAuthMessage(err) || shouldKickDeadToken(err)) {
                    kickAccount(acc.id, "材料 401，踢出 ${accountTag(acc)}")
                    continue
                }
                appendSys("材料失败: $err")
                return@launch
            }
            appendSys("材料失败: 无可用账号")
        }
    }

    fun toggleAlbum(albumId: Long, checked: Boolean) {
        _state.update {
            val set = it.checkedAlbums.toMutableSet()
            if (checked) set.add(albumId) else set.remove(albumId)
            it.copy(checkedAlbums = set)
        }
    }

    fun syncPull() {
        val secret = _state.value.opsSecret
        viewModelScope.launch {
            setStatus("拉取云端账号…", false)
            val r = withContext(Dispatchers.IO) { OpsCloudApi(opsSecret = secret).pull() }
            r.fold(
                onSuccess = { remote ->
                    for (a in remote) store.upsert(a)
                    _state.update {
                        it.copy(accounts = store.load(), status = "已拉取 ${remote.size} 个账号", statusIsError = false)
                    }
                },
                onFailure = { e -> setStatus(e.message ?: "拉取失败", true) }
            )
        }
    }

    fun syncPush() {
        val secret = _state.value.opsSecret
        val accounts = _state.value.accounts
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { OpsCloudApi(opsSecret = secret).push(accounts) }
            setStatus(
                r.fold(
                    onSuccess = { "已推送 $it 个到云端" },
                    onFailure = { e -> e.message ?: "推送失败" }
                ),
                r.isFailure
            )
        }
    }

    /**
     * 整轮抢合/抢购结束后，把带 qq 的号结果上报云端，由机器人私聊推送。
     * 必须在任务全部结束后调用；失败只记日志。
     */
    private fun reportJobNotify(
        kind: String,
        itemName: String,
        accounts: List<OpsAccount>,
        results: Map<String, Int>,
    ) {
        val secret = _state.value.opsSecret
        if (secret.isBlank()) {
            appendSys("跳过 QQ 结果推送：未配置 Ops Secret")
            return
        }
        val rows = accounts.mapNotNull { a ->
            val qq = a.qq.trim()
            if (qq.isBlank()) return@mapNotNull null
            val got = results[a.id] ?: 0
            OpsCloudApi.JobNotifyRow(
                qq = qq,
                phone = a.phone,
                uid = a.uid,
                got = got,
                ok = got > 0,
            )
        }
        if (rows.isEmpty()) {
            appendSys("跳过 QQ 结果推送：本轮无带 qq 的号")
            return
        }
        val jobId = UUID.randomUUID().toString()
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                OpsCloudApi(opsSecret = secret).jobNotify(
                    jobId = jobId,
                    kind = kind,
                    itemName = itemName,
                    results = rows,
                )
            }
            r.fold(
                onSuccess = { n -> appendSys("已排队 QQ 结果推送 $n 人") },
                onFailure = { e -> appendSys("QQ 结果推送失败: ${e.message}") },
            )
        }
    }

    fun mapBotBanner(st: OpsCloudApi.BotStatus): Pair<String, String> {
        val level = when {
            st.online -> "green"
            st.wakeStatus in listOf("pending", "running") -> "orange"
            st.needQr || st.wakeStatus == "need_qr" -> "yellow"
            else -> "red"
        }
        return level to st.summary
    }

    fun startBotUiPolling() {
        ensureBotWatchRunning()
        if (botUiJob?.isActive == true) return
        botUiJob = viewModelScope.launch {
            _state.update { it.copy(botUiPolling = true) }
            while (isActive) {
                val secret = _state.value.opsSecret
                if (secret.isNotBlank()) {
                    val api = OpsCloudApi(opsSecret = secret)
                    val r = withContext(Dispatchers.IO) { api.botStatus() }
                    r.getOrNull()?.let { s ->
                        val (lvl, text) = mapBotBanner(s)
                        _state.update {
                            it.copy(
                                botBannerLevel = if (lvl == "green") "hidden" else lvl,
                                botBannerText = text,
                                botStatusText = s.summary,
                                botNeedQr = s.needQr || !s.online,
                            )
                        }
                        if (!s.online && (s.needQr || s.wakeStatus == "need_qr") && _state.value.botQrPng == null) {
                            refreshBotQr(silent = true)
                        }
                    }
                }
                delay(5_000)
            }
        }
    }

    fun stopBotUiPolling() {
        botUiJob?.cancel()
        botUiJob = null
        _state.update { it.copy(botUiPolling = false) }
    }

    fun refreshBotStatus() {
        val secret = _state.value.opsSecret
        if (secret.isBlank()) {
            _state.update { it.copy(botStatusText = "未配置 Ops Secret", botBusy = false) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(botBusy = true) }
            val api = OpsCloudApi(opsSecret = secret)
            val r = withContext(Dispatchers.IO) { api.botStatus() }
            val st = r.getOrNull()
            _state.update {
                it.copy(
                    botBusy = false,
                    botStatusText = r.fold(
                        onSuccess = { s -> s.summary },
                        onFailure = { e -> api.friendlyNetError(e) },
                    ),
                    statusIsError = r.isFailure,
                    botNeedQr = st?.needQr == true || st?.wakeStatus == "need_qr" || st?.online != true,
                )
            }
            if (st == null || st.needQr || st.wakeStatus == "need_qr" || !st.online) {
                refreshBotQr(silent = true)
            } else if (st.online) {
                _state.update { it.copy(botQrPng = null, botNeedQr = false) }
            }
        }
    }

    fun refreshBotQr(silent: Boolean = false) {
        val secret = _state.value.opsSecret
        if (secret.isBlank()) {
            if (!silent) setStatus("未配置 Ops Secret", true)
            return
        }
        viewModelScope.launch {
            if (!silent) {
                _state.update {
                    it.copy(
                        botBusy = true,
                        botStatusText = "正在拉取登录二维码…",
                        status = "正在拉取登录二维码…",
                        statusIsError = false,
                    )
                }
            }
            withContext(Dispatchers.IO) {
                OpsDirectNetwork.prepare(getApplication(), waitMs = 4_000L)
                OpsHttp.refreshClient()
            }
            val api = OpsCloudApi(opsSecret = secret)
            val r = withContext(Dispatchers.IO) { api.botQrPng() }
            r.fold(
                onSuccess = { bytes ->
                    val via = OpsHttp.lastNetworkLabel?.let { "（经$it）" }.orEmpty()
                    _state.update {
                        it.copy(
                            botQrPng = bytes,
                            botNeedQr = true,
                            botBusy = false,
                            botStatusText = "请用【机器人QQ】扫下方二维码$via",
                            status = "请用【机器人QQ】扫下方二维码$via",
                            statusIsError = false,
                        )
                    }
                },
                onFailure = { e ->
                    val msg = api.friendlyNetError(e)
                    _state.update {
                        it.copy(
                            botBusy = false,
                            botStatusText = msg,
                            status = msg,
                            statusIsError = true,
                        )
                    }
                },
            )
        }
    }

    /** 兼容旧按钮：改走同一套拉码逻辑。 */
    fun openQrInBrowser() {
        refreshBotQr(silent = false)
    }

    /**
     * 轮询唤醒结果至多 24×5s；过程中更新 UI / 拉 QR。
     * @return 终态 wakeStatus：`ok` / `fail` / `need_qr` / `timeout`
     */
    private suspend fun pollWakeUntilTerminal(api: OpsCloudApi): String {
        var last: OpsCloudApi.BotStatus? = null
        repeat(24) {
            delay(5_000)
            val st = withContext(Dispatchers.IO) { api.botStatus() }
            val s = st.getOrNull() ?: return@repeat
            last = s
            if (!s.agentAlive) {
                val warn = "本机看门狗离线，唤醒可能失败"
                val text = if (s.summary.contains(warn)) s.summary else "${s.summary} · $warn"
                _state.update {
                    it.copy(botStatusText = text, status = warn, statusIsError = true)
                }
            } else {
                _state.update { it.copy(botStatusText = s.summary) }
            }
            val wantQr = !s.online && (s.needQr || s.wakeStatus in listOf("need_qr", "running", "pending", ""))
            _state.update { it.copy(botNeedQr = wantQr || s.wakeStatus == "need_qr") }
            if (wantQr && _state.value.botQrPng == null) {
                val qr = withContext(Dispatchers.IO) { api.botQrPng() }
                qr.getOrNull()?.let { bytes ->
                    _state.update { it.copy(botQrPng = bytes, botNeedQr = true) }
                }
            }
            val ws = s.wakeStatus
            if (ws in listOf("ok", "fail", "need_qr", "timeout")) {
                if ((ws == "need_qr" || s.needQr) && _state.value.botQrPng == null) {
                    val qr = withContext(Dispatchers.IO) { api.botQrPng() }
                    qr.getOrNull()?.let { bytes ->
                        _state.update { it.copy(botQrPng = bytes, botNeedQr = true) }
                    }
                }
                return ws
            }
        }
        // 轮询耗尽仍无终态 → 尽量给一张码，按 timeout 处理
        if (_state.value.botQrPng == null) {
            val qr = withContext(Dispatchers.IO) { api.botQrPng() }
            qr.getOrNull()?.let { bytes ->
                _state.update { it.copy(botQrPng = bytes, botNeedQr = true) }
            }
        }
        last?.let { s ->
            _state.update { it.copy(botStatusText = s.summary) }
        }
        return "timeout"
    }

    /** 下发一次 wake 并轮询至终态；网络失败返回 `fail`。 */
    private suspend fun doWakeAndPoll(api: OpsCloudApi): String {
        val wakeR = withContext(Dispatchers.IO) { api.botWake() }
        if (wakeR.isFailure) {
            val msg = api.friendlyNetError(wakeR.exceptionOrNull() ?: Exception("唤醒失败"))
            _state.update {
                it.copy(botStatusText = msg, status = msg, statusIsError = true)
            }
            return "fail"
        }
        val woken = wakeR.getOrNull()
        if (woken != null && !woken.agentAlive) {
            val warn = "本机看门狗离线，唤醒可能失败"
            val base = woken.summary.ifBlank { "已下发一键上线" }
            val text = if (base.contains(warn)) base else "$base · $warn"
            _state.update {
                it.copy(
                    botStatusText = text,
                    status = warn,
                    statusIsError = true,
                )
            }
        } else {
            _state.update {
                it.copy(
                    botStatusText = woken?.summary.orEmpty(),
                    status = "已下发一键上线，云端重启中…",
                    statusIsError = false,
                )
            }
        }
        return pollWakeUntilTerminal(api)
    }

    fun wakeBot() {
        val secret = _state.value.opsSecret
        if (secret.isBlank()) {
            setStatus("未配置 Ops Secret", true)
            return
        }
        viewModelScope.launch {
            _state.update {
                it.copy(
                    botBusy = true,
                    botStatusText = "正在下发一键上线…",
                    statusIsError = false,
                    botNeedQr = true, // 重启中也可能出码，先露出扫码区
                )
            }
            val api = OpsCloudApi(opsSecret = secret)
            // 唤醒前先摸一下状态：看门狗离线时提前提示
            val pre = withContext(Dispatchers.IO) { api.botStatus() }.getOrNull()
            if (pre != null && !pre.agentAlive) {
                val warn = "本机看门狗离线，唤醒可能失败"
                _state.update {
                    it.copy(
                        botStatusText = warn,
                        status = warn,
                        statusIsError = true,
                    )
                }
            }
            var ws = doWakeAndPoll(api)
            // timeout/fail 自动再试一次；need_qr / ok 不重试
            if (ws == "timeout" || ws == "fail") {
                _state.update {
                    it.copy(
                        botBusy = true,
                        botStatusText = "首次唤醒失败($ws)，自动重试…",
                        status = "首次唤醒失败($ws)，自动重试…",
                        statusIsError = false,
                    )
                }
                ws = doWakeAndPoll(api)
            }
            val failDetail = _state.value.botStatusText
            _state.update {
                it.copy(
                    botBusy = false,
                    status = when (ws) {
                        "ok" -> "机器人已上线"
                        "need_qr" -> "请扫描下方二维码登录 QQ"
                        "timeout" -> "唤醒超时：可再点一键或扫码"
                        else -> failDetail.ifBlank { "唤醒失败" }
                    },
                    statusIsError = ws != "ok",
                    botNeedQr = when (ws) {
                        "ok" -> false
                        "need_qr" -> true
                        else -> it.botNeedQr || it.botQrPng != null
                    },
                    botQrPng = if (ws == "ok") null else it.botQrPng,
                )
            }
        }
    }

    fun startFire() {
        if (!ensureSiteVip("抢合")) return
        val s = _state.value
        val selectedAcc = s.accounts.filter {
            it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX
        }
        if (selectedAcc.isEmpty()) {
            setStatus("请先在「账号」页勾选 iBox 账号", true)
            return
        }
        val sid = if (s.channelId > 0) s.channelId else (s.selected?.id ?: 0L)
        if (sid <= 0L) {
            setStatus("请先选择合成活动", true)
            return
        }
        val num = s.qty.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val fireAt = todayFireAtEpochSec(s.fireH, s.fireM, s.fireS)
        val late = System.currentTimeMillis() / 1000 - fireAt
        if (late > 3600) {
            setStatus("开火时间已过 ${late}s（>1小时），请改时间后再启动", true)
            return
        }
        if (s.running || s.tradeRunning || presaleJobRunning) {
            setStatus("已有任务在跑，请先停止", true)
            return
        }

        val useProxy = s.synthRoute == "proxy"
        val albumIds = s.checkedAlbums.filter { it > 0 }.toList()

        viewModelScope.launch {
            _state.update {
                it.copy(
                    running = true,
                    tab = 2,
                    accountLogs = emptyMap(),
                    fireResults = emptyMap(),
                    logFilterId = "",
                    status = "并行开火 ${selectedAcc.size} 号…",
                    statusIsError = false,
                )
            }
            startFg()
            if (late > 1) appendSys("已过开火点 ${late}s · 将立即连打")
            appendSys("════ 启动并行 ${selectedAcc.size} 账号 · 合#$sid x$num · ${if (useProxy) "本机+易代理" else "纯本地"} ════")
            selectedAcc.forEach { a ->
                appendAcc(a.id, "▶ 协程就绪 · 等待并行开火")
                appendSys("挂载 ${accountTag(a)}")
            }
            val runner = MultiAccountFire { accId, line ->
                if (accId == "*") appendSys(line) else appendAcc(accId, line)
            }
            fire = runner
            val results = withContext(Dispatchers.IO) {
                runner.run(
                    accounts = selectedAcc,
                    syntheticId = sid,
                    syntheticNum = num,
                    albumIds = albumIds,
                    fireAtEpochSec = fireAt,
                    extractUrl = s.extractUrl,
                    useProxy = useProxy,
                    allowBatch = s.synthAllowBatch,
                    batchChunk = s.synthBatchChunk,
                )
            }
            val sum = results.values.sum()
            results.forEach { (id, got) -> appendAcc(id, "■ 本号结束 到手=$got") }
            _state.update {
                it.copy(
                    running = false,
                    fireResults = results,
                    status = "全部结束 · ${results.size}号并行 · 累计到手=$sum",
                    statusIsError = false,
                )
            }
            appendSys("════ 全部结束 累计到手=$sum ════")
            reportJobNotify(
                kind = "ibox_synth",
                itemName = s.selected?.name?.ifBlank { null } ?: "合#$sid",
                accounts = selectedAcc,
                results = results,
            )
            stopFg()
            fire = null
        }
    }

    fun startBatchBuy() {
        if (!ensureSiteVip("捡漏")) return
        val s = _state.value
        if (s.running || s.tradeRunning || presaleJobRunning) {
            setStatus("已有任务在跑，请先停止", true)
            return
        }
        val selectedAcc = s.accounts.filter {
            it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX
        }
        if (selectedAcc.isEmpty()) {
            setStatus("请先勾选 iBox 账号", true)
            return
        }
        if (s.batchGid <= 0) {
            setStatus("请先搜索并选择藏品", true)
            return
        }
        val price = s.batchPrice.toDoubleOrNull() ?: 0.0
        if (price <= 0) {
            setStatus("请填写目标价", true)
            return
        }
        val qty = s.batchQty.toIntOrNull() ?: 0
        if (qty < 1) {
            setStatus("请填写数量", true)
            return
        }
        val ready = if (s.batchRequirePay) {
            selectedAcc.filter { it.payPassword.isNotBlank() }
        } else selectedAcc
        if (ready.isEmpty()) {
            setStatus("已选账号均未配置支付密码（账号→设置）", true)
            return
        }
        val skipped = selectedAcc.size - ready.size
        viewModelScope.launch {
            _state.update {
                it.copy(
                    tradeRunning = true,
                    tab = 2,
                    accountLogs = emptyMap(),
                    fireResults = emptyMap(),
                    logFilterId = "",
                    status = "并行捡漏 ${ready.size} 号…",
                    statusIsError = false,
                )
            }
            startFg()
            appendSys("════ 批量捡漏 ${ready.size} 号 · GID ${s.batchGid} ≤¥$price x$qty ════")
            if (skipped > 0) appendSys("跳过 $skipped 号（无支付密码）")
            ready.forEach { appendAcc(it.id, "▶ 捡漏就绪") }
            val runner = MultiAccountBuy { id, line ->
                if (id == "*") appendSys(line) else appendAcc(id, line)
            }
            buyFire = runner
            val results = withContext(Dispatchers.IO) {
                runner.run(
                    accounts = ready,
                    groupId = s.batchGid,
                    collectionName = s.batchName,
                    targetPrice = price,
                    quantity = qty,
                    buyMode = s.batchBuyMode,
                    batchIntervalS = (s.batchBuyInterval.toDoubleOrNull() ?: 6.0).coerceAtLeast(1.0),
                    requirePayPassword = s.batchRequirePay,
                )
            }
            val sum = results.values.sum()
            _state.update {
                it.copy(
                    tradeRunning = false,
                    fireResults = results,
                    status = "捡漏结束 · ${results.size}号 · 累计到手=$sum",
                    statusIsError = false,
                )
            }
            appendSys("════ 捡漏结束 累计到手=$sum ════")
            stopFg()
            buyFire = null
        }
    }

    fun startBatchSell() {
        if (!ensureSiteVip("卖求购")) return
        val s = _state.value
        if (s.running || s.tradeRunning || presaleJobRunning) {
            setStatus("已有任务在跑，请先停止", true)
            return
        }
        val selectedAcc = s.accounts.filter {
            it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX
        }
        if (selectedAcc.isEmpty()) {
            setStatus("请先勾选 iBox 账号", true)
            return
        }
        if (s.batchGid <= 0) {
            setStatus("请先搜索并选择藏品", true)
            return
        }
        val price = s.batchPrice.toDoubleOrNull() ?: 0.0
        if (price <= 0) {
            setStatus("请填写最低接受价", true)
            return
        }
        val qty = s.batchQty.toIntOrNull() ?: 0
        if (qty < 1) {
            setStatus("请填写数量", true)
            return
        }
        val ready = selectedAcc.filter { it.consignPassword.isNotBlank() }
        if (ready.isEmpty()) {
            setStatus("已选账号均未配置寄售密码（账号→设置）", true)
            return
        }
        val skipped = selectedAcc.size - ready.size
        var fireAt = 0L
        if (s.batchSellTimed) {
            fireAt = todayFireAtEpochSec(s.batchFireH, s.batchFireM, s.batchFireS)
            val late = System.currentTimeMillis() / 1000 - fireAt
            if (late > 3600) {
                setStatus("开火时间已过 ${late}s，请改时间", true)
                return
            }
        }
        viewModelScope.launch {
            _state.update {
                it.copy(
                    tradeRunning = true,
                    tab = 2,
                    accountLogs = emptyMap(),
                    fireResults = emptyMap(),
                    logFilterId = "",
                    status = "并行卖求购 ${ready.size} 号…",
                    statusIsError = false,
                )
            }
            startFg()
            appendSys("════ 批量卖求购 ${ready.size} 号 · GID ${s.batchGid} ≥¥$price x$qty ════")
            if (skipped > 0) appendSys("跳过 $skipped 号（无寄售密码）")
            ready.forEach { appendAcc(it.id, "▶ 卖求购就绪") }
            val runner = MultiAccountSell { id, line ->
                if (id == "*") appendSys(line) else appendAcc(id, line)
            }
            sellFire = runner
            val results = withContext(Dispatchers.IO) {
                runner.run(
                    accounts = ready,
                    groupId = s.batchGid,
                    collectionName = s.batchName,
                    targetPrice = price,
                    quantity = qty,
                    fireAtEpochSec = fireAt,
                )
            }
            val sum = results.values.sum()
            _state.update {
                it.copy(
                    tradeRunning = false,
                    fireResults = results,
                    status = "卖求购结束 · ${results.size}号 · 累计成交=$sum",
                    statusIsError = false,
                )
            }
            appendSys("════ 卖求购结束 累计成交=$sum ════")
            stopFg()
            sellFire = null
        }
    }

    /** 批量上架/下架：对齐用户版 BatchPane；上架寄售密码读账号设置。 */
    fun startBatchListUnlist() {
        if (!ensureSiteVip(if (_state.value.batchAction == "unlist") "下架" else "上架")) return

        val s = _state.value
        if (s.running || s.tradeRunning || presaleJobRunning) {
            setStatus("已有任务在跑，请先停止", true)
            return
        }
        val action = if (s.batchAction == "unlist") "unlist" else "list"
        val label = if (action == "unlist") "下架" else "上架"
        val selectedAcc = s.accounts.filter {
            it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX
        }
        if (selectedAcc.isEmpty()) {
            setStatus("请先勾选 iBox 账号", true)
            return
        }
        if (s.batchGid <= 0) {
            setStatus("请先搜索并选择藏品", true)
            return
        }
        val qty = s.batchQty.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val price = if (action == "list") (s.batchPrice.toDoubleOrNull() ?: 0.0) else 0.0
        if (action == "list" && price <= 0) {
            setStatus("请填写上架价", true)
            return
        }
        val runAcc = if (action == "list") {
            val ready = selectedAcc.filter { it.consignPassword.isNotBlank() }
            if (ready.isEmpty()) {
                setStatus("已选账号均未配置寄售密码（账号→设置）", true)
                return
            }
            ready
        } else {
            selectedAcc
        }
        val skipped = selectedAcc.size - runAcc.size
        viewModelScope.launch {
            _state.update {
                it.copy(
                    tradeRunning = true,
                    tab = 2,
                    accountLogs = emptyMap(),
                    fireResults = emptyMap(),
                    logFilterId = "",
                    status = "并行$label ${runAcc.size} 号…",
                    statusIsError = false,
                )
            }
            startFg()
            appendSys(
                if (action == "list") "════ 批量上架 ${runAcc.size} 号 · GID ${s.batchGid} ¥$price x$qty ════"
                else "════ 批量下架 ${runAcc.size} 号 · GID ${s.batchGid} x$qty ════",
            )
            if (skipped > 0) appendSys("跳过 $skipped 号（无寄售密码）")
            runAcc.forEach { appendAcc(it.id, "▶ $label 就绪") }
            val runner = MultiAccountBatch { id, line ->
                if (id == "*") appendSys(line) else appendAcc(id, line)
            }
            batchFire = runner
            val results = withContext(Dispatchers.IO) {
                runner.run(
                    accounts = runAcc,
                    groupId = s.batchGid,
                    collectionName = s.batchName,
                    action = action,
                    price = price,
                    quantity = qty,
                    safeMode = s.batchSafeMode,
                )
            }
            val sum = results.values.sum()
            _state.update {
                it.copy(
                    tradeRunning = false,
                    fireResults = results,
                    status = "$label 结束 · ${results.size}号 · 成功=$sum",
                    statusIsError = false,
                )
            }
            appendSys("════ $label 结束 成功=$sum ════")
            stopFg()
            batchFire = null
        }
    }

    @Deprecated("use startBatchListUnlist", ReplaceWith("startBatchListUnlist()"))
    fun startBatchUnlist() = startBatchListUnlist()

    /**
     * 多账号抢购实打：对齐用户版 startPresaleLocal。
     * 易代理抽活 → 网站 `/snipe/presale-verify` 预存极验 → PresaleEngine 风暴下单。
     */
    fun startPresale() {
        if (!ensureSiteVip("抢购")) return
        val s = _state.value
        if (s.running || s.tradeRunning || presaleJobRunning) {
            setStatus("已有任务在跑，请先停止", true)
            return
        }
        val item = s.presaleSelected
        if (item == null) {
            setStatus("请先选择发售", true)
            return
        }
        val selectedAcc = s.accounts.filter {
            it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX
        }
        if (selectedAcc.isEmpty()) {
            setStatus("请先勾选 iBox 账号", true)
            return
        }
        val qty = s.presaleQty.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val fireAt = todayFireAtEpochSec(s.fireH, s.fireM, s.fireS)
        val late = System.currentTimeMillis() / 1000 - fireAt
        if (late > 10) {
            setStatus("开火时间已过 ${late}s", true)
            return
        }
        val extractUrl = ProxyPool.effectiveExtractUrl(s.extractUrl)
        viewModelScope.launch {
            presaleJobRunning = true
            _state.update {
                it.copy(
                    tradeRunning = true,
                    tab = 2,
                    accountLogs = emptyMap(),
                    fireResults = emptyMap(),
                    logFilterId = "",
                    status = "抢购准备 ${selectedAcc.size} 号…",
                    statusIsError = false,
                )
            }
            startFg()
            appendSys("════ 抢购 · ${item.name} #${item.saleId} x$qty · ${selectedAcc.size}号 ════")
            try {
                // 极验约 3min 有效：距开售 >160s 等到 T-160
                val nowSec = System.currentTimeMillis() / 1000.0
                val prestoreLead = 160.0
                if (fireAt - nowSec > prestoreLead) {
                    val waitSec = (fireAt - prestoreLead - nowSec).toLong().coerceAtLeast(1)
                    appendSys("等待至预存窗口 ${waitSec}s（极验~3min有效）")
                    _state.update { it.copy(status = "等待预存窗口…") }
                    var left = waitSec
                    while (presaleJobRunning && left > 0) {
                        delay(1000)
                        left--
                        if (left in 1..5 || left % 30L == 0L) appendSys("预存倒计时 ${left}s")
                    }
                    if (!presaleJobRunning) {
                        appendSys("已停止")
                        return@launch
                    }
                }
                appendSys("提取易代理…")
                _state.update { it.copy(status = "提取代理…") }
                val pool = withContext(Dispatchers.IO) {
                    ProxyPool.extractAlivePool(extractUrl)
                }
                appendSys("代理 ${pool.proxies.size} 活 | ${pool.detail}")
                if (pool.proxies.size < ProxyPool.MIN_ALIVE) {
                    setStatus("存活过少(${pool.proxies.size}<${ProxyPool.MIN_ALIVE})，放弃", true)
                    appendSys("存活过少，放弃")
                    return@launch
                }
                if (!presaleJobRunning) {
                    appendSys("已停止")
                    return@launch
                }
                appendSys("网站预存极验（/snipe/presale-verify）…")
                _state.update { it.copy(status = "网站预存极验…") }
                val verifyToken = selectedAcc.first().token
                val captchaList = withContext(Dispatchers.IO) {
                    prestoredCaptchasViaSite(site, verifyToken, pool.proxies) { appendSys(it) }
                }
                if (captchaList.isEmpty()) {
                    setStatus("极验码为 0，放弃", true)
                    appendSys("极验码为 0，放弃")
                    return@launch
                }
                if (!presaleJobRunning) {
                    appendSys("已停止")
                    return@launch
                }
                selectedAcc.forEach { acc ->
                    val pay = if (acc.payPassword.isNotBlank()) "自动付" else "不付"
                    appendAcc(acc.id, "▶ 就绪 · #$qty · $pay")
                }
                _state.update { it.copy(status = "本地风暴开火…") }
                val runner = MultiAccountPresale { id, line ->
                    if (id == "*") appendSys(line) else appendAcc(id, line)
                }
                presaleFire = runner
                val fireProxies = pool.proxies.take(50)
                val results = withContext(Dispatchers.IO) {
                    runner.run(
                        accounts = selectedAcc,
                        saleId = item.saleId,
                        saleName = item.name,
                        quantity = qty,
                        fireAtEpochSec = fireAt,
                        proxies = fireProxies,
                        captchas = captchaList,
                        // 码尽后复用同一批活代理 IP 再走网站解极验（不二次抽易代理）
                        refillCaptchas = { px ->
                            prestoredCaptchasViaSite(site, verifyToken, px) { line ->
                                appendSys("补码 $line")
                            }
                        },
                    )
                }
                val sum = results.values.sum()
                _state.update {
                    it.copy(
                        tradeRunning = false,
                        fireResults = results,
                        status = "抢购结束 · ${results.size}号 · 成功=$sum",
                        statusIsError = false,
                    )
                }
                appendSys("════ 抢购结束 成功=$sum ════")
                reportJobNotify(
                    kind = "ibox_presale",
                    itemName = item.name,
                    accounts = selectedAcc,
                    results = results,
                )
            } catch (e: Exception) {
                appendSys("抢购异常: ${e.message}")
                _state.update {
                    it.copy(
                        tradeRunning = false,
                        status = e.message ?: "抢购失败",
                        statusIsError = true,
                    )
                }
            } finally {
                stopFg()
                presaleFire = null
                presaleJobRunning = false
                _state.update { it.copy(tradeRunning = false) }
            }
        }
    }

    @Deprecated("use startPresale", ReplaceWith("startPresale()"))
    fun startPresaleSkeleton() = startPresale()

    // ── NewBee 账号 / 科技 ──

    private fun selectedNbAccounts(): List<OpsAccount> =
        _state.value.accounts.filter {
            it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.NEWBEE
        }

    private fun anyNbToken(): String? =
        tokenCandidates(OpsPlatform.NEWBEE.id).firstOrNull()?.token

    fun nbLoginByPassword() {
        val s = _state.value
        val mobile = s.phone.filter { !it.isWhitespace() }
        val pass = s.nbPassInput
        if (!Regex("^1\\d{10}$").matches(mobile)) {
            _state.update { it.copy(nbLoginErr = "请输入11位手机号", statusIsError = true, status = "请输入11位手机号") }
            return
        }
        if (pass.length < 4) {
            _state.update { it.copy(nbLoginErr = "请输入密码", statusIsError = true, status = "请输入密码") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(loginLoading = true, nbLoginErr = "", status = "NewBee 登录中…", statusIsError = false) }
            val pt = _state.value.platformToken
            val r = withContext(Dispatchers.IO) { site.newbeeLogin(mobile, pass, pt) }
            r.fold(
                onSuccess = { (token, uid, phone) ->
                    // 确保账号落在 NewBee 池
                    _state.update { it.copy(accountsExpandedId = OpsPlatform.NEWBEE.id) }
                    addAccount(token, uid, phone.ifBlank { mobile }, s.noteInput, "nb_pwd")
                    _state.update {
                        it.copy(
                            loginLoading = false,
                            nbPassInput = "",
                            phone = "",
                            status = "NewBee 已上号 uid=$uid",
                            statusIsError = false,
                            nbLoginErr = "",
                        )
                    }
                    appendSys("NewBee 密码登录成功 uid=$uid phone=$phone")
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            loginLoading = false,
                            nbLoginErr = e.message ?: "登录失败",
                            status = e.message ?: "NewBee 登录失败",
                            statusIsError = true,
                        )
                    }
                },
            )
        }
    }

    fun refreshNbPresaleList() {
        val token = anyNbToken()
        if (token.isNullOrBlank()) {
            setStatus("请先添加 NewBee 账号", true)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(nbPresaleBusy = "拉取首发…") }
            val r = withContext(Dispatchers.IO) { nbApi.fetchNbPresaleList(token) }
            r.fold(
                onSuccess = { list ->
                    _state.update {
                        it.copy(
                            nbPresaleItems = list,
                            nbPresaleBusy = "",
                            nbPresaleListExpanded = it.nbPresaleSelected == null,
                        )
                    }
                    appendSys("NB首发 ${list.size} 条")
                },
                onFailure = { e ->
                    _state.update { it.copy(nbPresaleBusy = "") }
                    setStatus(e.message ?: "NB首发失败", true)
                },
            )
        }
    }

    fun selectNbPresale(item: NbPresaleItem) {
        _state.update {
            it.copy(nbPresaleSelected = item, nbPresaleListExpanded = false)
        }
        parseStartToHms(item.startTime)?.let { (h, m, sec) ->
            _state.update { st -> st.copy(fireH = h, fireM = m, fireS = sec) }
            appendSys("NB抢购已填开火时间 %02d:%02d:%02d".format(h, m, sec))
        }
        viewModelScope.launch {
            val token = anyNbToken() ?: return@launch
            val detail = withContext(Dispatchers.IO) {
                nbApi.fetchNbPresaleDetail(token, item.pid).getOrNull()
            } ?: return@launch
            _state.update { st ->
                if (st.nbPresaleSelected?.pid != item.pid) st
                else st.copy(
                    nbPresaleSelected = detail,
                    nbPresaleQty = (detail.limit ?: st.nbPresaleQty.toIntOrNull() ?: 1).toString(),
                )
            }
        }
    }

    fun clearNbPresaleSelection() = _state.update {
        it.copy(nbPresaleSelected = null, nbPresaleListExpanded = true)
    }

    fun setNbPresaleListExpanded(v: Boolean) = _state.update { it.copy(nbPresaleListExpanded = v) }

    fun refreshNbSynthList() {
        val token = anyNbToken()
        if (token.isNullOrBlank()) {
            setStatus("请先添加 NewBee 账号", true)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(nbSynthBusy = "拉取合成…") }
            val q = _state.value.nbSynthQuery.trim()
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    NewbeeClient(token).mergeList(bfType = _state.value.nbSynthBfType, subject = q)
                }
            }
            r.fold(
                onSuccess = { list ->
                    _state.update {
                        it.copy(
                            nbSynthItems = list,
                            nbSynthBusy = "",
                            nbSynthListExpanded = it.nbSynthSelected == null,
                        )
                    }
                    appendSys("NB合成 ${list.size} 条")
                },
                onFailure = { e ->
                    _state.update { it.copy(nbSynthBusy = "") }
                    setStatus(e.message ?: "NB合成列表失败", true)
                },
            )
        }
    }

    fun selectNbSynth(item: NbMergeItem) {
        _state.update {
            it.copy(nbSynthSelected = item, nbSynthMaterials = emptyList(), nbSynthListExpanded = false)
        }
        parseStartToHms(item.startTime)?.let { (h, m, sec) ->
            _state.update { st -> st.copy(fireH = h, fireM = m, fireS = sec) }
            appendSys("NB抢合已填开火时间 %02d:%02d:%02d".format(h, m, sec))
        }
        val token = anyNbToken() ?: return
        viewModelScope.launch {
            val mat = withContext(Dispatchers.IO) {
                runCatching { NewbeeClient(token).getMaterial(item.id) }.getOrNull()
            }
            _state.update { st ->
                if (st.nbSynthSelected?.id != item.id) st
                else st.copy(nbSynthMaterials = mat?.materials.orEmpty())
            }
        }
    }

    fun clearNbSynthSelection() = _state.update {
        it.copy(nbSynthSelected = null, nbSynthMaterials = emptyList(), nbSynthListExpanded = true)
    }

    fun setNbSynthListExpanded(v: Boolean) = _state.update { it.copy(nbSynthListExpanded = v) }

    fun searchNbSnipe(qRaw: String) {
        val q = qRaw.trim()
        _state.update { it.copy(nbSnipeSearch = qRaw) }
        if (q.isBlank()) {
            _state.update { it.copy(nbSnipeHits = emptyList()) }
            return
        }
        val asPid = q.toLongOrNull()
        if (asPid != null && asPid > 0) {
            _state.update {
                it.copy(nbSnipeHits = listOf(NbMarketHit(id = asPid, name = "PID $asPid")))
            }
            return
        }
        nbSnipeSearchJob?.cancel()
        nbSnipeSearchJob = viewModelScope.launch {
            delay(350)
            if (_state.value.nbSnipeSearch.trim() != q) return@launch
            val token = anyNbToken()
            if (token.isNullOrBlank()) {
                setStatus("请先添加 NewBee 账号", true)
                return@launch
            }
            val r = withContext(Dispatchers.IO) {
                runCatching { NewbeeClient(token).marketSearch(q) }
            }
            r.onSuccess { hits ->
                _state.update {
                    it.copy(
                        nbSnipeHits = hits.map { h ->
                            NbMarketHit(id = h.id, name = h.name, floor = h.floor, image = h.image)
                        },
                    )
                }
            }.onFailure { e ->
                setStatus(e.message ?: "搜藏品失败", true)
                _state.update { it.copy(nbSnipeHits = emptyList()) }
            }
        }
    }

    fun pickNbSnipe(hit: NbMarketHit) {
        _state.update {
            it.copy(
                nbSnipePid = hit.id,
                nbSnipeName = hit.name,
                nbSnipeSearch = "",
                nbSnipeHits = emptyList(),
                nbSnipePrice = hit.floor.filter { c -> c.isDigit() || c == '.' }
                    .ifBlank { it.nbSnipePrice },
            )
        }
    }

    fun clearNbSnipeSelection() = _state.update {
        it.copy(nbSnipePid = 0, nbSnipeName = "", nbSnipeHits = emptyList())
    }

    fun startNbSynth(immediate: Boolean = false) {
        if (!ensureSiteVip("NB抢合")) return
        val s = _state.value
        if (s.running || s.tradeRunning || presaleJobRunning) {
            setStatus("已有任务在跑，请先停止", true)
            return
        }
        val item = s.nbSynthSelected
        if (item == null) {
            setStatus("请选择合成活动", true)
            return
        }
        val selectedAcc = selectedNbAccounts()
        if (selectedAcc.isEmpty()) {
            setStatus("请先勾选 NewBee 账号", true)
            return
        }
        val qty = s.nbSynthQty.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val fireAt = if (immediate) 0L else todayFireAtEpochSec(s.fireH, s.fireM, s.fireS)
        val extractUrl = ProxyPool.effectiveExtractUrl(s.extractUrl)
        viewModelScope.launch {
            _state.update {
                it.copy(
                    tradeRunning = true,
                    tab = 2,
                    accountLogs = emptyMap(),
                    fireResults = emptyMap(),
                    status = "NB抢合 ${selectedAcc.size} 号…",
                    statusIsError = false,
                )
            }
            startFg()
            appendSys("════ NB抢合 · ${item.name} · ${selectedAcc.size}号 ════")
            val proxies = if (s.synthRoute == "proxy") {
                appendSys("提取易代理…")
                withContext(Dispatchers.IO) {
                    runCatching { ProxyPool.extractAlivePool(extractUrl).proxies }.getOrDefault(emptyList())
                }
            } else emptyList()
            if (s.synthRoute == "proxy") appendSys("代理 ${proxies.size} 活")
            val runner = MultiAccountNbSynth { id, line ->
                if (id == "*") appendSys(line) else appendAcc(id, line)
            }
            nbSynthFire = runner
            val results = withContext(Dispatchers.IO) {
                runner.run(
                    accounts = selectedAcc,
                    mergeId = item.id,
                    mergeCode = item.code,
                    mergeName = item.name,
                    quantity = qty,
                    fireAtEpochSec = fireAt,
                    proxies = proxies,
                )
            }
            val sum = results.values.sum()
            _state.update {
                it.copy(
                    tradeRunning = false,
                    fireResults = results,
                    status = "NB抢合结束 · 成功=$sum",
                    statusIsError = false,
                )
            }
            appendSys("════ NB抢合结束 成功=$sum ════")
            reportJobNotify(
                kind = "nb_synth",
                itemName = item.name,
                accounts = selectedAcc,
                results = results,
            )
            stopFg()
            nbSynthFire = null
        }
    }

    fun startNbSnipe() {
        if (!ensureSiteVip("NB捡漏")) return
        val s = _state.value
        if (s.running || s.tradeRunning || presaleJobRunning) {
            setStatus("已有任务在跑，请先停止", true)
            return
        }
        if (s.nbSnipePid <= 0) {
            setStatus("请先选择藏品", true)
            return
        }
        val maxPrice = s.nbSnipePrice.toDoubleOrNull()
        if (maxPrice == null || maxPrice <= 0) {
            setStatus("请填写目标价", true)
            return
        }
        val qty = s.nbSnipeQty.toIntOrNull() ?: 0
        if (qty < 1) {
            setStatus("请填写数量", true)
            return
        }
        val selectedAcc = selectedNbAccounts()
        if (selectedAcc.isEmpty()) {
            setStatus("请先勾选 NewBee 账号", true)
            return
        }
        viewModelScope.launch {
            _state.update {
                it.copy(
                    tradeRunning = true,
                    tab = 2,
                    accountLogs = emptyMap(),
                    fireResults = emptyMap(),
                    status = "NB捡漏 ${selectedAcc.size} 号…",
                    statusIsError = false,
                )
            }
            startFg()
            appendSys("════ NB捡漏 · ${s.nbSnipeName} ≤¥$maxPrice x$qty · ${selectedAcc.size}号 ════")
            val runner = MultiAccountNbSnipe { id, line ->
                if (id == "*") appendSys(line) else appendAcc(id, line)
            }
            nbSnipeFire = runner
            val results = withContext(Dispatchers.IO) {
                runner.run(
                    accounts = selectedAcc,
                    productId = s.nbSnipePid,
                    productName = s.nbSnipeName,
                    maxPrice = maxPrice,
                    quantity = qty,
                    buyMode = s.nbSnipeMode,
                )
            }
            val sum = results.values.sum()
            _state.update {
                it.copy(
                    tradeRunning = false,
                    fireResults = results,
                    status = "NB捡漏结束 · 成功=$sum",
                    statusIsError = false,
                )
            }
            appendSys("════ NB捡漏结束 成功=$sum ════")
            stopFg()
            nbSnipeFire = null
        }
    }

    fun startNbPresale() {
        if (!ensureSiteVip("NB抢购")) return
        val s = _state.value
        if (s.running || s.tradeRunning || presaleJobRunning) {
            setStatus("已有任务在跑，请先停止", true)
            return
        }
        val item = s.nbPresaleSelected
        if (item == null) {
            setStatus("请选择首发", true)
            return
        }
        val selectedAcc = selectedNbAccounts()
        if (selectedAcc.isEmpty()) {
            setStatus("请先勾选 NewBee 账号", true)
            return
        }
        val qty = s.nbPresaleQty.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val fireAt = todayFireAtEpochSec(s.fireH, s.fireM, s.fireS)
        val late = System.currentTimeMillis() / 1000 - fireAt
        if (late > 10) {
            setStatus("开火时间已过 ${late}s", true)
            return
        }
        val extractUrl = ProxyPool.effectiveExtractUrl(s.extractUrl)
        viewModelScope.launch {
            _state.update {
                it.copy(
                    tradeRunning = true,
                    tab = 2,
                    accountLogs = emptyMap(),
                    fireResults = emptyMap(),
                    status = "NB抢购准备 ${selectedAcc.size} 号…",
                    statusIsError = false,
                )
            }
            startFg()
            appendSys("════ NB抢购 · ${item.name} pid=${item.pid} x$qty · ${selectedAcc.size}号 ════")
            appendSys("提取易代理…")
            val pool = withContext(Dispatchers.IO) {
                runCatching { ProxyPool.extractAlivePool(extractUrl) }
            }.getOrElse {
                setStatus("代理失败: ${it.message}", true)
                appendSys("代理失败: ${it.message}")
                _state.update { st -> st.copy(tradeRunning = false) }
                stopFg()
                return@launch
            }
            appendSys("代理 ${pool.proxies.size} 活 | ${pool.detail}")
            if (pool.proxies.size < ProxyPool.MIN_ALIVE) {
                setStatus("存活过少，放弃", true)
                _state.update { it.copy(tradeRunning = false) }
                stopFg()
                return@launch
            }
            val runner = MultiAccountNbPresale { id, line ->
                if (id == "*") appendSys(line) else appendAcc(id, line)
            }
            nbPresaleFire = runner
            val results = withContext(Dispatchers.IO) {
                runner.run(
                    accounts = selectedAcc,
                    pid = item.pid,
                    productName = item.name,
                    quantity = qty,
                    fireAtEpochSec = fireAt,
                    proxies = pool.proxies.take(50),
                    extractUrl = extractUrl,
                )
            }
            val sum = results.values.sum()
            _state.update {
                it.copy(
                    tradeRunning = false,
                    fireResults = results,
                    status = "NB抢购结束 · 成功=$sum",
                    statusIsError = false,
                )
            }
            appendSys("════ NB抢购结束 成功=$sum ════")
            reportJobNotify(
                kind = "nb_presale",
                itemName = item.name,
                accounts = selectedAcc,
                results = results,
            )
            stopFg()
            nbPresaleFire = null
        }
    }

    fun stopFire() {
        fire?.requestStop()
        buyFire?.requestStop()
        sellFire?.requestStop()
        batchFire?.requestStop()
        presaleFire?.requestStop()
        nbSynthFire?.requestStop()
        nbSnipeFire?.requestStop()
        nbPresaleFire?.requestStop()
        presaleJobRunning = false
        appendSys("已请求停止全部账号")
        _state.update { it.copy(running = false, tradeRunning = false) }
    }

    fun clearLogs() = _state.update { it.copy(accountLogs = emptyMap(), fireResults = emptyMap()) }

    fun accountTag(a: OpsAccount): String {
        val base = a.phone.ifBlank { "uid${a.uid}" }.ifBlank { a.id.take(6) }
        return if (a.note.isNotBlank()) "$base(${a.note})" else base
    }

    private fun todayFireAtEpochSec(h: Int, m: Int, s: Int): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        cal.set(Calendar.HOUR_OF_DAY, h)
        cal.set(Calendar.MINUTE, m)
        cal.set(Calendar.SECOND, s)
        cal.set(Calendar.MILLISECOND, 0)
        var epoch = cal.timeInMillis / 1000L
        if (epoch < System.currentTimeMillis() / 1000L - 5) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
            epoch = cal.timeInMillis / 1000L
        }
        return epoch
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
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai")).apply { timeInMillis = ms }
        return Triple(
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            cal.get(Calendar.SECOND),
        )
    }

    private fun setStatus(msg: String, err: Boolean) =
        _state.update { it.copy(status = msg, statusIsError = err) }

    private fun stamp(line: String) = "${timeFmt.format(Date())} $line"

    private fun appendSys(line: String) = appendAcc("*", line)

    private fun appendAcc(accountId: String, line: String) {
        val stamped = stamp(line)
        _state.update { st ->
            val cur = st.accountLogs.toMutableMap()
            val prev = cur[accountId].orEmpty()
            cur[accountId] = (prev + stamped).takeLast(500)
            st.copy(accountLogs = cur)
        }
    }

    private fun startFg() {
        val ctx = getApplication<Application>()
        ContextCompat.startForegroundService(ctx, Intent(ctx, OpsFireService::class.java))
    }

    private fun stopFg() {
        val ctx = getApplication<Application>()
        val i = Intent(ctx, OpsFireService::class.java).setAction(OpsFireService.ACTION_STOP)
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
    }
}
