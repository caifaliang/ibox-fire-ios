package com.ibox.fire.api

import com.ibox.fire.crypto.IboxCrypto
import com.ibox.fire.fire.IboxClient
import com.ibox.fire.util.JwtUtil
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SynthActivity(
    val id: Long,
    val name: String,
    val startTime: String = "",
    val maxSyntheticNum: Long = 0
)

data class SynthChannel(val id: Long, val name: String)
data class SynthMaterial(val gid: Long, val name: String, val albumId: Long)
data class ActivityDetail(
    val id: Long,
    val name: String,
    val channels: List<SynthChannel>,
    val materials: List<SynthMaterial>
)

data class SiteUser(
    val token: String,
    val username: String,
    val isVip: Boolean,
    val isAdmin: Boolean,
    val isYearVip: Boolean,
    val isMonthVip: Boolean = false,
    val vipExpiresAt: String = "",
    val wxpusherUid: String = ""
)

data class QuotaInfo(
    val used: Int = 0,
    val limit: Int = 0,
    val remaining: Int = 0,
    val unlimited: Boolean = false,
    val openNow: Boolean = true,
    val openHours: String = ""
)

data class PresaleItem(
    val saleId: Long,
    val name: String,
    val price: Double,
    val startTime: String = ""
)

data class CollHit(
    val id: Long,
    val name: String,
    val coverUrl: String = "",
    val consignmentStatus: Int = 0,
    val floorPrice: Double = 0.0,
    val volume: Double = 0.0,
    val source: String = "",
)

data class TradeRecordRow(
    val tradeId: String = "",
    val time: String = "",
    val date: String = "",
    val tokenId: String = "",
    val price: String = "",
    val qty: Int = 1,
)

data class TradeRecordsPage(
    val records: List<TradeRecordRow> = emptyList(),
    val qty24h: String = "",
    val amount24h: String = "",
    val lastPrice: String = "",
    val updatedAt: String = "",
    val source: String = "",
    val note: String = "",
    val hasMore: Boolean = false,
    val dingheOffline: Boolean = false,
)

/** 盯盒大盘成交一行（经站点 /snipe/dinghe/platform-trades） */
data class PlatformTradeRow(
    val tradeId: String = "",
    val tokenId: String = "",
    val albumId: String = "",
    val albumName: String = "",
    val imageUrl: String = "",
    val price: String = "",
    val tradeTime: String = "",
)

data class PlatformTradesPage(
    val items: List<PlatformTradeRow> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = false,
    val dingheOffline: Boolean = false,
    val message: String = "",
)

data class AlbumTradesPage(
    val records: List<TradeRecordRow> = emptyList(),
    val albumId: String = "",
    val name: String = "",
    val cover: String = "",
    val page: Int = 1,
    val hasMore: Boolean = false,
    val dingheOffline: Boolean = false,
    val message: String = "",
)

data class FollowItem(val groupId: Long, val groupName: String)

data class PriceAlertItem(
    val groupId: Long,
    val groupName: String,
    val alertUp: Double? = null,
    val alertDown: Double? = null,
    val enabled: Boolean = true,
)

data class NbMarketHit(
    val id: Long,
    val name: String,
    val floor: String = "",
    val image: String = "",
)

data class AnnounceFeedItem(
    val noticeId: String,
    val seq: Long,
    val title: String,
    val content: String,
    val gids: Map<String, Long>
)

data class AnnounceSubscribeResult(
    val clientId: String,
    val seq: Long,
    val discovererAlive: Boolean
)

data class AndroidAppVersion(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val force: Boolean = false,
    val notes: String = "",
)

data class IboxSegment(val id: Long, val name: String)

data class IboxMarketItem(
    val id: Long,
    val name: String,
    val coverPicUrl: String = "",
    val floorPrice: Double = 0.0,
    val issueNum: Long = 0,
    val circulationNum: Long = 0,
    val tradeVolume: Long = 0,
)

data class PaperSummary(
    val cash: Double = 0.0,
    val marketValue: Double = 0.0,
    val equity: Double = 0.0,
    val pnl: Double = 0.0,
    val pnlRate: Double = 0.0,
    val initialBalance: Double = 100_000.0,
)

data class PaperPosition(
    val gid: Long,
    val name: String,
    val cover: String = "",
    val qty: Int = 0,
    val avgCost: Double = 0.0,
    val floorPrice: Double = 0.0,
    val marketValue: Double = 0.0,
    val pnl: Double = 0.0,
    val stale: Boolean = false,
)

data class PaperBoardRow(
    val userId: Long,
    val displayName: String,
    val pnlRate: Double,
    val equity: Double,
    val rank: Int,
)

data class PaperTradeRow(
    val id: Long,
    val name: String,
    val side: String,
    val qty: Int,
    val price: Double,
    val amount: Double,
    val createdAt: String,
)

data class PaperWalletSnapshot(
    val opened: Boolean,
    val displayName: String = "",
    val summary: PaperSummary? = null,
    val positions: List<PaperPosition> = emptyList(),
    val sellFeeRate: Double = 0.045,
)

class ApiRepository(
    var siteBase: String = "https://m.iboxai.top/api"
) {
    private val ibox = "https://sail-api.ibox.art"
    private val jsonType = "application/json;charset=UTF-8".toMediaType()

    /** 网站会员/额度：短超时，避免登录卡死触发 ANR */
    private val siteHttp = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .hostnameVerifier { _, _ -> true }
        .build()

    /** iBox 开火/极验：允许更长等待 */
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .hostnameVerifier { _, _ -> true }
        .build()

    /** 登录自动发码硬预算约 3s；客户端侧 15s 兜底即可 */
    private val geetestHttp = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .hostnameVerifier { _, _ -> true }
        .build()

    private fun base() = siteBase.trimEnd('/')

    /** https://ai.iboxai.top/api → https://ai.iboxai.top */
    private fun siteOrigin(): String {
        val b = base()
        return if (b.endsWith("/api")) b.dropLast(4) else b
    }

    /** 公开静态文件，无需签名/登录。 */
    fun fetchAndroidVersion(): AndroidAppVersion? {
        val url = "${siteOrigin()}/downloads/android-version.json?_t=${System.currentTimeMillis()}"
        // #region agent log
        fun dbg(hyp: String, msg: String, data: Map<String, Any?>) {
            try {
                val payload = JSONObject()
                    .put("sessionId", "26f3fa")
                    .put("hypothesisId", hyp)
                    .put("location", "ApiRepository.kt:fetchAndroidVersion")
                    .put("message", msg)
                    .put("data", JSONObject(data))
                    .put("timestamp", System.currentTimeMillis())
                    .put("runId", "pre-fix")
                android.util.Log.e("AGENT_DEBUG", payload.toString())
                val line = payload.toString() + "\n"
                // Prefer app external files for adb pull
                val roots = listOfNotNull(
                    android.os.Environment.getExternalStorageDirectory()?.resolve("Android/data/com.ibox.fire/files"),
                    java.io.File("/sdcard/Android/data/com.ibox.fire/files"),
                )
                for (dir in roots) {
                    try {
                        dir.mkdirs()
                        java.io.File(dir, "debug-26f3fa.log").appendText(line)
                        break
                    } catch (_: Exception) {
                    }
                }
            } catch (_: Exception) {
            }
        }
        // #endregion
        // #region agent log
        dbg(
            "E",
            "fetch_start",
            mapOf(
                "siteBase" to siteBase,
                "siteOrigin" to siteOrigin(),
                "url" to url,
            ),
        )
        // #endregion
        return try {
            val req = Request.Builder().url(url).get().header("Accept", "application/json").build()
            siteHttp.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                // #region agent log
                dbg(
                    "B",
                    "http_response",
                    mapOf(
                        "code" to resp.code,
                        "successful" to resp.isSuccessful,
                        "bodyLen" to body.length,
                        "bodyHead" to body.take(120),
                    ),
                )
                // #endregion
                if (!resp.isSuccessful) {
                    // #region agent log
                    dbg("B", "http_not_success", mapOf("code" to resp.code))
                    // #endregion
                    return null
                }
                if (body.isBlank()) {
                    // #region agent log
                    dbg("C", "body_blank", emptyMap())
                    // #endregion
                    return null
                }
                val o = JSONObject(body)
                val code = o.optInt("versionCode", 0)
                val apk = o.optString("apkUrl").ifBlank {
                    "${siteOrigin()}/downloads/ibox-fire.apk"
                }
                // #region agent log
                dbg(
                    "D",
                    "parsed",
                    mapOf("versionCode" to code, "apkBlank" to apk.isBlank(), "versionName" to o.optString("versionName")),
                )
                // #endregion
                if (code <= 0 || apk.isBlank()) {
                    // #region agent log
                    dbg("D", "invalid_fields", mapOf("versionCode" to code, "apk" to apk.take(80)))
                    // #endregion
                    return null
                }
                AndroidAppVersion(
                    versionCode = code,
                    versionName = o.optString("versionName").ifBlank { code.toString() },
                    apkUrl = apk,
                    force = o.optBoolean("force", false),
                    notes = o.optString("notes"),
                )
            }
        } catch (e: Exception) {
            // #region agent log
            dbg(
                "A",
                "exception",
                mapOf(
                    "type" to (e.javaClass.simpleName),
                    "msg" to (e.message ?: "").take(200),
                ),
            )
            // #endregion
            null
        }
    }

    private fun auth(token: String) = JwtUtil.bearer(token)

    private fun deviceId(token: String): String = IboxClient.makeDeviceId(token)

    private fun parseIboxBody(text: String): JSONObject {
        val v = JSONObject(text)
        return if (v.has("encryptKey")) {
            JSONObject(IboxCrypto.decryptResponse(text))
        } else v
    }

    private fun parseQuota(o: JSONObject) = QuotaInfo(
        used = o.optInt("used"),
        limit = o.optInt("limit"),
        remaining = o.optInt("remaining"),
        unlimited = o.optBoolean("unlimited"),
        openNow = if (o.has("open_now")) o.optBoolean("open_now") else true,
        openHours = o.optString("open_hours")
    )

    // ── 网站会员 ──

    fun siteLogin(username: String, password: String): Result<SiteUser> = runCatching {
        val body = JSONObject()
            .put("username", username.trim())
            .put("password", password)
            .toString()
        val req = Request.Builder()
            .url("${base()}/auth/login")
            .post(body.toRequestBody(jsonType))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 401) error("用户名或密码错误")
            if (!resp.isSuccessful) error("登录失败 ${resp.code}: ${text.take(80)}")
            val o = JSONObject(text)
            val token = o.optString("token")
            if (token.isBlank()) error(o.optString("detail", "登录失败"))
            SiteUser(
                token = token,
                username = o.optString("username", username),
                isVip = o.optBoolean("is_vip"),
                isAdmin = o.optBoolean("is_admin"),
                isYearVip = o.optBoolean("is_year_vip"),
                isMonthVip = o.optBoolean("is_month_vip"),
                vipExpiresAt = o.opt("vip_expires_at")?.toString().orEmpty().removePrefix("null"),
                wxpusherUid = o.optString("wxpusher_uid")
            )
        }
    }

    data class NewbeeLoginResult(
        val token: String,
        val userId: Long,
        val nickname: String,
        val mobile: String,
    )

    /** 网站 OCR 登录 NewBee（验证码在服务端识别）。 */
    fun newbeeLogin(platformToken: String, mobile: String, password: String): Result<NewbeeLoginResult> =
        runCatching {
            val body = JSONObject()
                .put("mobile", mobile.trim())
                .put("password", password)
                .toString()
            val req = Request.Builder()
                .url("${base()}/newbee/login")
                .post(body.toRequestBody(jsonType))
                .header("Authorization", auth(platformToken))
                .build()
            // 登录可能多轮 OCR，略放宽
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .hostnameVerifier { _, _ -> true }
                .build()
                .newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    val o = JSONObject(text.ifBlank { "{}" })
                    if (resp.code == 401) error("网站会员已失效，请重新登录")
                    if (o.optString("status") != "ok") {
                        error(o.optString("message").ifBlank { "NewBee 登录失败" })
                    }
                    val token = o.optString("token")
                    if (token.isBlank()) error("未返回 NewBee token")
                    NewbeeLoginResult(
                        token = token,
                        userId = o.optLong("user_id"),
                        nickname = o.optString("nickname"),
                        mobile = o.optString("mobile").ifBlank { mobile.trim() },
                    )
                }
        }

    data class NbAutopayResult(val paid: Boolean, val message: String, val orderId: String = "")

    /**
     * NewBee 未自动支付时取汇付收银台链接（POST /newbee/orders/pay，对齐网站立即付款）。
     * @return pay_url；失败抛异常
     */
    fun newbeePayLink(
        nbToken: String,
        orderId: String,
        proxy: String = "",
    ): Result<String> = runCatching {
        val oid = orderId.trim()
        if (oid.isEmpty()) error("缺少订单 id")
        val body = JSONObject()
            .put("token", nbToken)
            .put("order_id", oid)
            .put("proxy", proxy)
            .put("pay_type", "140")
            .toString()
        val req = Request.Builder()
            .url("${base()}/newbee/orders/pay")
            .post(body.toRequestBody(jsonType))
            .build()
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .hostnameVerifier { _, _ -> true }
            .build()
            .newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val o = JSONObject(text.ifBlank { "{}" })
                if (o.optString("status") != "ok") {
                    error(o.optString("message").ifBlank { "取支付链接失败" })
                }
                o.optString("pay_url").trim().ifBlank {
                    error("未返回支付链接")
                }
            }
    }

    /** 首发列表走网站（服务端 curl_cffi，避开 EdgeOne 拦 APK 直连）。 */
    fun fetchNbPresaleList(nbToken: String, proxy: String = "", page: Int = 1): Result<List<com.ibox.fire.newbee.NbPresaleItem>> =
        runCatching {
            val q = java.net.URLEncoder.encode(nbToken, "UTF-8")
            val px = java.net.URLEncoder.encode(proxy, "UTF-8")
            val req = Request.Builder()
                .url("${base()}/newbee/tech/presale/list?token=$q&proxy=$px&page=$page&per_page=30")
                .get()
                .build()
            siteHttp.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (text.trimStart().startsWith("<")) {
                    error("网站返回异常页 HTTP${resp.code}，请检查网络/站点")
                }
                val o = JSONObject(text.ifBlank { "{}" })
                if (o.optString("status") != "ok") {
                    error(o.optString("message").ifBlank { "获取首发列表失败" })
                }
                val arr = o.optJSONArray("items") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val it = arr.optJSONObject(i) ?: continue
                        val pid = it.optLong("pid").takeIf { v -> v > 0 }
                            ?: it.optString("pid").toLongOrNull()
                            ?: continue
                        add(
                            com.ibox.fire.newbee.NbPresaleItem(
                                id = it.optLong("id").takeIf { v -> v > 0 } ?: pid,
                                pid = pid,
                                name = it.optString("name").ifBlank { "PID $pid" },
                                price = it.optDouble("price", 0.0),
                                startTime = it.optString("start_time"),
                                status = if (it.has("status") && !it.isNull("status")) it.optInt("status") else null,
                                limit = if (it.has("limit") && !it.isNull("limit")) it.optInt("limit") else null,
                                image = it.optString("image"),
                            )
                        )
                    }
                }
            }
        }

    fun fetchNbPresaleDetail(nbToken: String, pid: Long, proxy: String = ""): Result<com.ibox.fire.newbee.NbPresaleItem> =
        runCatching {
            val q = java.net.URLEncoder.encode(nbToken, "UTF-8")
            val px = java.net.URLEncoder.encode(proxy, "UTF-8")
            val req = Request.Builder()
                .url("${base()}/newbee/tech/presale/detail?token=$q&proxy=$px&id=$pid")
                .get()
                .build()
            siteHttp.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (text.trimStart().startsWith("<")) {
                    error("网站返回异常页 HTTP${resp.code}")
                }
                val o = JSONObject(text.ifBlank { "{}" })
                if (o.optString("status") != "ok") {
                    error(o.optString("message").ifBlank { "获取详情失败" })
                }
                val it = o.optJSONObject("item") ?: error("详情为空")
                val p = it.optLong("pid").takeIf { v -> v > 0 }
                    ?: it.optString("pid").toLongOrNull()
                    ?: pid
                com.ibox.fire.newbee.NbPresaleItem(
                    id = it.optLong("id").takeIf { v -> v > 0 } ?: p,
                    pid = p,
                    name = it.optString("name").ifBlank { "PID $p" },
                    price = it.optDouble("price", 0.0),
                    startTime = it.optString("start_time"),
                    status = if (it.has("status") && !it.isNull("status")) it.optInt("status") else null,
                    limit = if (it.has("limit") && !it.isNull("limit")) it.optInt("limit") else null,
                    image = it.optString("image"),
                )
            }
        }

    /** 市场搜藏品：与抢购列表一样走网站转发（服务器出口调官方），带会员 Authorization 以用私人代理。 */
    fun searchNbMarket(
        nbToken: String,
        keywords: String,
        platformToken: String = "",
        proxy: String = "",
    ): Result<List<NbMarketHit>> =
        runCatching {
            val q = java.net.URLEncoder.encode(nbToken, "UTF-8")
            val px = java.net.URLEncoder.encode(proxy, "UTF-8")
            val kw = java.net.URLEncoder.encode(keywords.trim(), "UTF-8")
            val map = linkedMapOf<Long, NbMarketHit>()
            for (productType in listOf(19, 25)) {
                val url = "${base()}/newbee/market/search?token=$q&proxy=$px&page=1&per_page=20" +
                    "&keywords=$kw&product_type=$productType&time_type=1&sort=DESC&hot=0" +
                    "&market_type=0&hasmarket=-1&order=fluctuation&collection_id="
                val b = Request.Builder().url(url).get()
                if (platformToken.isNotBlank()) b.header("Authorization", auth(platformToken))
                siteHttp.newCall(b.build()).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    val o = JSONObject(text.ifBlank { "{}" })
                    if (o.optString("status") != "ok") {
                        if (map.isEmpty()) error(o.optString("message").ifBlank { "搜索失败" })
                        return@use
                    }
                    val items = o.optJSONArray("items") ?: JSONArray()
                    for (i in 0 until items.length()) {
                        val it = items.optJSONObject(i) ?: continue
                        val id = when (val v = it.opt("id")) {
                            is Number -> v.toLong()
                            is String -> v.toLongOrNull() ?: continue
                            else -> continue
                        }
                        if (id <= 0 || map.containsKey(id)) continue
                        map[id] = NbMarketHit(
                            id = id,
                            name = it.optString("name").ifBlank { "PID $id" },
                            floor = it.opt("floor")?.toString()?.removePrefix("null").orEmpty(),
                            image = it.optString("image"),
                        )
                    }
                }
                if (keywords.isNotBlank() && map.values.any { it.name.contains(keywords, ignoreCase = true) }) break
            }
            map.values.toList()
        }

    /** 抢购成功后汇付自动付（走网站 newbee_pay）。 */
    fun newbeeAutopay(
        nbToken: String,
        payPassword: String,
        orderId: String = "",
        buyMessage: String = "",
        buyData: Any? = null,
        proxy: String = "",
    ): Result<NbAutopayResult> = runCatching {
        val body = JSONObject()
            .put("token", nbToken)
            .put("pay_password", payPassword)
            .put("proxy", proxy)
            .put("order_id", orderId)
            .put("buy_message", buyMessage)
        when (buyData) {
            null -> Unit
            is JSONObject -> body.put("buy_data", buyData)
            is String -> try {
                body.put("buy_data", JSONObject(buyData))
            } catch (_: Exception) {
                body.put("buy_data", buyData)
            }
            else -> body.put("buy_data", buyData.toString())
        }
        val req = Request.Builder()
            .url("${base()}/newbee/tech/autopay")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .hostnameVerifier { _, _ -> true }
            .build()
            .newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val o = JSONObject(text.ifBlank { "{}" })
                val paid = o.optBoolean("paid")
                val msg = o.optString("message").ifBlank { if (paid) "支付成功" else "支付失败" }
                NbAutopayResult(
                    paid = paid,
                    message = msg,
                    orderId = o.optString("order_id"),
                )
            }
    }

    fun siteMe(platformToken: String): Result<SiteUser> = runCatching {
        val req = Request.Builder()
            .url("${base()}/auth/me")
            .get()
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 401) error("登录已过期")
            if (!resp.isSuccessful) error("拉取会员信息失败")
            val o = JSONObject(text)
            SiteUser(
                token = platformToken,
                username = o.optString("username"),
                isVip = o.optBoolean("is_vip"),
                isAdmin = o.optBoolean("is_admin"),
                isYearVip = o.optBoolean("is_year_vip"),
                isMonthVip = o.optBoolean("is_month_vip"),
                vipExpiresAt = o.opt("vip_expires_at")?.toString().orEmpty().removePrefix("null"),
                wxpusherUid = o.optString("wxpusher_uid")
            )
        }
    }

    /** 同步网站会员配置的动态代理提取链接（留空则用 APK 内置默认） */
    fun fetchUserProxy(platformToken: String): Result<String> = runCatching {
        val req = Request.Builder()
            .url("${base()}/auth/user/proxy")
            .get()
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 401) error("登录已过期")
            if (!resp.isSuccessful) error("拉取代理配置失败")
            JSONObject(text.ifBlank { "{}" }).optString("xiequ_url").trim()
        }
    }

    fun fetchSynthQuota(platformToken: String): Result<QuotaInfo> = runCatching {
        val req = Request.Builder()
            .url(
                "${base()}/snipe/synth-quota?client=app&platform_token=" +
                    java.net.URLEncoder.encode(platformToken, "UTF-8"),
            )
            .get()
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty())
            if (resp.code == 403) error(o.optString("detail", "需要 VIP"))
            if (o.optString("status") == "error") error(o.optString("message", "额度查询失败"))
            parseQuota(o)
        }
    }

    fun fetchPresaleQuota(platformToken: String): Result<QuotaInfo> = runCatching {
        val req = Request.Builder()
            .url("${base()}/snipe/presale-quota?platform_token=${java.net.URLEncoder.encode(platformToken, "UTF-8")}")
            .get()
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty())
            if (resp.code == 403) error(o.optString("detail", "需要 VIP"))
            parseQuota(o)
        }
    }

    /** 接入网站共享公告发现（勿直连 sail 轮询列表） */
    fun announceSubscribe(
        platformToken: String,
        iboxToken: String,
        clientId: String = ""
    ): Result<AnnounceSubscribeResult> = runCatching {
        val body = JSONObject()
            .put("platform_token", platformToken)
            .put("token", iboxToken.removePrefix("Bearer ").trim())
            .put("client_id", clientId)
            .toString()
        val req = Request.Builder()
            .url("${base()}/snipe/announce-lock/subscribe")
            .post(body.toRequestBody(jsonType))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty())
            if (resp.code == 403) error(o.optString("detail", o.optString("message", "需要月卡或年卡")))
            if (o.optString("status") != "ok") {
                error(o.optString("message", "订阅失败"))
            }
            AnnounceSubscribeResult(
                clientId = o.optString("client_id").ifBlank { clientId },
                seq = o.optLong("seq"),
                discovererAlive = o.optBoolean("discoverer_alive")
            )
        }
    }

    fun announceFeed(
        platformToken: String,
        sinceSeq: Long,
        clientId: String
    ): Result<Pair<Long, List<AnnounceFeedItem>>> = runCatching {
        val url = buildString {
            append("${base()}/snipe/announce-lock/feed")
            append("?platform_token=").append(java.net.URLEncoder.encode(platformToken, "UTF-8"))
            append("&since_seq=").append(sinceSeq)
            if (clientId.isNotBlank()) {
                append("&client_id=").append(java.net.URLEncoder.encode(clientId, "UTF-8"))
            }
        }
        val req = Request.Builder().url(url).get().build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty())
            if (resp.code == 403) error(o.optString("detail", "需要月卡或年卡"))
            if (o.optString("status") != "ok") {
                error(o.optString("message", "feed 失败"))
            }
            val seq = o.optLong("seq")
            val arr = o.optJSONArray("items") ?: JSONArray()
            val items = buildList {
                for (i in 0 until arr.length()) {
                    val a = arr.getJSONObject(i)
                    val gidsObj = a.optJSONObject("gids") ?: JSONObject()
                    val gids = buildMap {
                        val keys = gidsObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val v = gidsObj.optLong(k).takeIf { it > 0 } ?: continue
                            put(k, v)
                        }
                    }
                    add(
                        AnnounceFeedItem(
                            noticeId = a.optString("notice_id"),
                            seq = a.optLong("seq"),
                            title = a.optString("title"),
                            content = a.optString("content"),
                            gids = gids
                        )
                    )
                }
            }
            seq to items
        }
    }

    fun announceUnsubscribe(platformToken: String, clientId: String): Result<Unit> = runCatching {
        if (clientId.isBlank()) return@runCatching
        val url = "${base()}/snipe/announce-lock/unsubscribe" +
            "?platform_token=${java.net.URLEncoder.encode(platformToken, "UTF-8")}" +
            "&client_id=${java.net.URLEncoder.encode(clientId, "UTF-8")}"
        val req = Request.Builder().url(url).post("".toRequestBody(jsonType)).build()
        siteHttp.newCall(req).execute().use { /* ignore body */ }
    }

    fun fetchAnnounceQuota(platformToken: String): Result<QuotaInfo> = runCatching {
        val req = Request.Builder()
            .url("${base()}/snipe/announce-lock/quota?platform_token=${java.net.URLEncoder.encode(platformToken, "UTF-8")}")
            .get()
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty())
            if (resp.code == 403) error(o.optString("detail", "需要月卡或年卡"))
            parseQuota(o)
        }
    }

    /** 盯盒逐笔成交（经站点，勿直连 dinghe） */
    fun fetchTradeRecords(
        gid: Long,
        name: String = "",
        page: Int = 1,
        limit: Int = 20,
    ): Result<TradeRecordsPage> = runCatching {
        require(gid > 0L) { "gid required" }
        val qs = buildString {
            append("hours=24&sample=0")
            append("&limit=").append(limit.coerceIn(1, 20))
            append("&page=").append(page.coerceAtLeast(1))
            val nm = name.trim()
            if (nm.isNotBlank() && !nm.startsWith("藏品 #") && !nm.matches(Regex("""(?i)GID\s*\d+"""))) {
                append("&name=").append(java.net.URLEncoder.encode(nm, "UTF-8"))
            }
        }
        val req = Request.Builder()
            .url("${base()}/snipe/trade-records/$gid?$qs")
            .get()
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty().trim()
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val o = JSONObject(text.ifBlank { "{}" })
            if (o.optString("status") != "ok") {
                error(o.optString("message").ifBlank { "加载失败" })
            }
            val sum = o.optJSONObject("summary")
            fun sumNum(vararg keys: String): String {
                if (sum == null) return ""
                for (k in keys) {
                    if (!sum.has(k) || sum.isNull(k)) continue
                    val v = sum.opt(k) ?: continue
                    return v.toString()
                }
                return ""
            }
            val arr = o.optJSONArray("records") ?: JSONArray()
            val rows = buildList {
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i) ?: continue
                    add(
                        TradeRecordRow(
                            tradeId = a.optString("trade_id").ifBlank { a.optString("id") },
                            time = a.optString("time"),
                            date = a.optString("date"),
                            tokenId = a.optString("token_id").ifBlank {
                                a.opt("token_id")?.toString()?.takeIf { it != "null" }.orEmpty()
                            },
                            price = a.opt("price")?.toString()?.takeIf { it != "null" }.orEmpty(),
                            qty = a.optInt("qty", 1).coerceAtLeast(1),
                        ),
                    )
                }
            }
            TradeRecordsPage(
                records = rows,
                qty24h = sumNum("qty_24h", "today_qty"),
                amount24h = sumNum("amount_24h", "today_amount"),
                lastPrice = sumNum("last_price"),
                updatedAt = o.optString("updated_at"),
                source = o.optString("source"),
                note = o.optString("note"),
                hasMore = o.optBoolean("has_more", false),
                dingheOffline = o.optBoolean("dinghe_offline", false),
            )
        }
    }

    /** 盯盒大盘成交（站点代理，无需 iBox Token） */
    fun fetchPlatformTrades(page: Int = 1, pageSize: Int = 20): Result<PlatformTradesPage> =
        runCatching {
            val p = page.coerceAtLeast(1)
            val ps = pageSize.coerceIn(1, 20)
            val req = Request.Builder()
                .url("${base()}/snipe/dinghe/platform-trades?page=$p&pageSize=$ps")
                .get()
                .build()
            // 大盘偶发代理慢，用较长超时客户端
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty().trim()
                val o = JSONObject(text.ifBlank { "{}" })
                if (!resp.isSuccessful) {
                    error(o.optString("message").ifBlank { "HTTP ${resp.code}" })
                }
                if (o.optString("status") != "ok") {
                    return@runCatching PlatformTradesPage(
                        dingheOffline = o.optBoolean("dinghe_offline", false),
                        message = o.optString("message").ifBlank { "加载失败" },
                        page = p,
                    )
                }
                val arr = o.optJSONArray("items") ?: JSONArray()
                val rows = buildList {
                    for (i in 0 until arr.length()) {
                        val a = arr.optJSONObject(i) ?: continue
                        add(
                            PlatformTradeRow(
                                tradeId = a.optString("trade_id"),
                                tokenId = a.optString("token_id").ifBlank {
                                    a.opt("token_id")?.toString()?.takeIf { it != "null" }.orEmpty()
                                },
                                albumId = a.optString("album_id"),
                                albumName = a.optString("album_name"),
                                imageUrl = a.optString("image_url"),
                                price = a.opt("price")?.toString()?.takeIf { it != "null" }.orEmpty(),
                                tradeTime = a.optString("trade_time"),
                            ),
                        )
                    }
                }
                PlatformTradesPage(
                    items = rows,
                    page = o.optInt("page", p),
                    hasMore = o.optBoolean("has_more", false),
                )
            }
        }

    /** 盯盒单专辑历史成交 */
    fun fetchAlbumTrades(
        albumId: String,
        page: Int = 1,
        pageSize: Int = 20,
        name: String = "",
        cover: String = "",
    ): Result<AlbumTradesPage> = runCatching {
        val aid = albumId.trim()
        require(aid.isNotEmpty()) { "albumId required" }
        val p = page.coerceAtLeast(1)
        val ps = pageSize.coerceIn(1, 20)
        val qs = buildString {
            append("albumId=").append(java.net.URLEncoder.encode(aid, "UTF-8"))
            append("&page=").append(p)
            append("&pageSize=").append(ps)
            if (name.isNotBlank()) {
                append("&name=").append(java.net.URLEncoder.encode(name.trim(), "UTF-8"))
            }
            if (cover.isNotBlank()) {
                append("&cover=").append(java.net.URLEncoder.encode(cover.trim(), "UTF-8"))
            }
        }
        val req = Request.Builder()
            .url("${base()}/snipe/dinghe/album-trades?$qs")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty().trim()
            val o = JSONObject(text.ifBlank { "{}" })
            if (!resp.isSuccessful) {
                error(o.optString("message").ifBlank { "HTTP ${resp.code}" })
            }
            if (o.optString("status") != "ok") {
                return@runCatching AlbumTradesPage(
                    albumId = aid,
                    dingheOffline = o.optBoolean("dinghe_offline", false),
                    message = o.optString("message").ifBlank { "加载失败" },
                    page = p,
                )
            }
            val sum = o.optJSONObject("summary")
            val arr = o.optJSONArray("records") ?: JSONArray()
            val rows = buildList {
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i) ?: continue
                    add(
                        TradeRecordRow(
                            tradeId = a.optString("trade_id").ifBlank { a.optString("id") },
                            time = a.optString("time"),
                            date = a.optString("date"),
                            tokenId = a.optString("token_id").ifBlank {
                                a.opt("token_id")?.toString()?.takeIf { it != "null" }.orEmpty()
                            },
                            price = a.opt("price")?.toString()?.takeIf { it != "null" }.orEmpty(),
                            qty = a.optInt("qty", 1).coerceAtLeast(1),
                        ),
                    )
                }
            }
            AlbumTradesPage(
                records = rows,
                albumId = o.optString("album_id").ifBlank { aid },
                name = sum?.optString("name").orEmpty().ifBlank { name },
                cover = sum?.optString("cover").orEmpty().ifBlank { cover },
                page = o.optInt("page", p),
                hasMore = o.optBoolean("has_more", false),
            )
        }
    }

    /** 紧凑索引：[[id,name,cover,cs], ...] id 降序 */
    fun fetchFastIndex(): Result<List<CollHit>> = runCatching {
        val req = Request.Builder()
            .url("${base()}/collections/fast-index")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty().trim()
            val o = JSONObject(text.ifBlank { "{}" })
            val arr = o.optJSONArray("items") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val row = arr.optJSONArray(i) ?: continue
                    val id = row.optLong(0).takeIf { it > 0 } ?: continue
                    val name = row.optString(1).trim()
                    if (name.isBlank()) continue
                    add(
                        CollHit(
                            id = id,
                            name = name,
                            coverUrl = row.optString(2),
                            consignmentStatus = row.optInt(3),
                            source = "local",
                        ),
                    )
                }
            }
        }
    }

    /** 已开寄售从新到旧（本地秒出；refresh=1 后台补库） */
    fun recentCollections(offset: Int = 0, limit: Int = 20, refresh: Boolean = false): Result<List<CollHit>> =
        runCatching {
            val req = Request.Builder()
                .url("${base()}/collections/recent?offset=$offset&limit=$limit&refresh=${if (refresh) 1 else 0}")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                parseCollHits(resp.body?.string().orEmpty())
            }
        }

    /** 网站藏品搜索。默认 live=0 本地毫秒级；live=1 才打官方。 */
    fun searchCollections(q: String, live: Boolean = false): Result<List<CollHit>> = runCatching {
        val qq = q.trim()
        if (qq.isBlank()) return@runCatching emptyList()
        val liveQ = if (live) 1 else 0
        val req = Request.Builder()
            .url(
                "${base()}/collections/search?q=${java.net.URLEncoder.encode(qq, "UTF-8")}&live=$liveQ",
            )
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            parseCollHits(resp.body?.string().orEmpty()).filter { it.id > 0 }
        }
    }

    private fun parseCollHits(textRaw: String): List<CollHit> {
        val text = textRaw.trim()
        val arr = when {
            text.startsWith("[") -> JSONArray(text)
            else -> {
                val o = JSONObject(text.ifBlank { "{}" })
                when {
                    o.optJSONArray("items") != null -> o.getJSONArray("items")
                    o.optJSONArray("results") != null -> o.getJSONArray("results")
                    o.optJSONArray("data") != null -> o.getJSONArray("data")
                    o.optJSONObject("data")?.optJSONArray("list") != null ->
                        o.getJSONObject("data").getJSONArray("list")
                    else -> JSONArray()
                }
            }
        }
        return buildList {
            for (i in 0 until arr.length()) {
                val a = arr.getJSONObject(i)
                val id = a.optLong("id").takeIf { it > 0 }
                    ?: a.optLong("groupId").takeIf { it > 0 }
                    ?: continue
                val name = a.optString("name").ifBlank { a.optString("title") }
                add(
                    CollHit(
                        id = id,
                        name = name.ifBlank { "GID $id" },
                        coverUrl = a.optString("cover_url").ifBlank { a.optString("coverUrl") },
                        consignmentStatus = a.optInt("consignment_status", a.optInt("consignmentStatus")),
                        floorPrice = a.optDouble("floor_price", a.optDouble("floorPrice", 0.0)),
                        volume = a.optDouble("volume", 0.0),
                        source = a.optString("source"),
                    ),
                )
            }
        }
    }

    /** 本地开火前扣次（需服务端已部署 /snipe/local/consume） */
    fun consumeLocal(platformToken: String, kind: String): Result<QuotaInfo> = runCatching {
        val body = JSONObject()
            .put("platform_token", platformToken)
            .put("kind", kind)
            .toString()
        val req = Request.Builder()
            .url("${base()}/snipe/local/consume")
            .post(body.toRequestBody(jsonType))
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 403 || resp.code == 401) {
                val detail = runCatching { JSONObject(text).optString("detail") }.getOrNull()
                error(detail?.ifBlank { null } ?: "无权限或登录过期")
            }
            val o = JSONObject(text)
            if (o.optString("status") != "ok") {
                error(o.optString("message", "扣次失败"))
            }
            parseQuota(o.optJSONObject("quota") ?: o)
        }
    }

    fun fetchPresaleList(iboxToken: String, proxyLine: String): Result<List<PresaleItem>> = runCatching {
        // 走网站代理拉列表（与网页一致需要私人代理）；无代理时直连 iBox 公开列表
        if (proxyLine.isNotBlank()) {
            val body = JSONObject()
                .put("token", iboxToken)
                .put("proxy", proxyLine)
                .put("page", 1)
                .toString()
            val req = Request.Builder()
                .url("${base()}/snipe/presale-list")
                .post(body.toRequestBody(jsonType))
                .build()
            http.newCall(req).execute().use { resp ->
                val o = JSONObject(resp.body?.string().orEmpty())
                if (o.optString("status") != "ok") error(o.optString("message", "列表失败"))
                val arr = o.optJSONArray("items") ?: JSONArray()
                return@runCatching parsePresaleItems(arr)
            }
        }
        val data = iboxGet("/public-service/sale-infos?pageNo=1&pageSize=20&sortField=0&sortType=1", iboxToken)
        if (data.optLong("code", -1) != 0L) error(data.optString("message", "列表失败"))
        parsePresaleItems(data.optJSONObject("data")?.optJSONArray("list") ?: JSONArray())
    }

    /** 网站解极验，供本地抢购预存（每条活代理一次） */
    fun presaleVerify(iboxToken: String, preferredProxy: String = ""): Result<com.ibox.fire.fire.CaptchaToken> =
        runCatching {
            val body = JSONObject()
                .put("token", iboxToken)
                .put("proxy", preferredProxy.trim())
                .toString()
            val req = Request.Builder()
                .url("${base()}/snipe/presale-verify")
                .post(body.toRequestBody(jsonType))
                .build()
            geetestHttp.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val o = JSONObject(text.ifBlank { "{}" })
                if (o.optString("status") != "ok") {
                    error(o.optString("message", "极验失败 HTTP${resp.code}"))
                }
                val c = o.optJSONObject("captcha") ?: error("无 captcha 字段")
                com.ibox.fire.fire.CaptchaToken(
                    captchaOutput = c.optString("captcha_output"),
                    genTime = c.optString("gen_time"),
                    passToken = c.optString("pass_token"),
                    lotNumber = c.optString("lot_number"),
                )
            }
        }

    private fun parsePresaleItems(arr: JSONArray): List<PresaleItem> = buildList {
        for (i in 0 until arr.length()) {
            val a = arr.getJSONObject(i)
            val gid = a.optJSONObject("digitalCollectionGroup")
            val saleId = a.optLong("id").takeIf { it > 0 }
                ?: a.optLong("saleId").takeIf { it > 0 }
                ?: a.optLong("groupId")
            if (saleId <= 0) continue
            add(
                PresaleItem(
                    saleId = saleId,
                    name = gid?.optString("name")
                        ?: a.optString("name").ifBlank { "GID $saleId" },
                    price = a.optDouble("price", a.optDouble("salePrice", 0.0)),
                    startTime = a.opt("onSaleTime")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                        ?: a.opt("startTime")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                        ?: a.opt("saleTime")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                        ?: ""
                )
            )
        }
    }

    private fun iboxGet(path: String, token: String): JSONObject {
        // 合成走 IboxClient（3.0.13 + x-installation-id）；其它路径同样走本机直连。
        return IboxClient(
            token,
            deviceIdMode = com.ibox.fire.fire.DeviceIdMode.STABLE_MD5,
        ).get(path)
    }

    /**
     * 网站解极验并发短信。deviceId 必须与随后的 loginSms 相同。
     * 返回服务端确认的 device_id（空则回传入参）。
     */
    fun sendSmsAuto(
        phone: String,
        preferredProxy: String = "",
        deviceId: String,
        chain: String = "auto",
    ): Result<String> = runCatching {
        val body = JSONObject()
            .put("phone", phone)
            .put("proxy", preferredProxy.trim())
            .put("device_id", deviceId)
            .put("chain", chain.ifBlank { "auto" })
            .toString()
        val req = Request.Builder()
            .url("${base()}/snipe/send-sms-auto")
            .post(body.toRequestBody(jsonType))
            .build()
        geetestHttp.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("网站返回 ${resp.code}: ${text.take(80)}")
            val o = JSONObject(text.ifBlank { "{}" })
            if (o.optString("status") != "ok") {
                error(o.optString("message", "发送失败"))
            }
            o.optString("device_id", deviceId).ifBlank { deviceId }
        }
    }

    /** 验证码登录走网站 /snipe/login，带上发短信时的 device_id。 */
    fun loginSms(phone: String, code: String, deviceId: String): Result<Pair<String, Long>> = runCatching {
        val body = JSONObject()
            .put("phone", phone)
            .put("code", code)
            .put("device_id", deviceId)
            .put("direct", "1")
            .toString()
        val req = Request.Builder()
            .url("${base()}/snipe/login")
            .post(body.toRequestBody(jsonType))
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("网站返回 ${resp.code}: ${text.take(80)}")
            val data = JSONObject(text.ifBlank { "{}" })
            if (data.optString("status") != "ok") {
                error(data.optString("message", "登录失败"))
            }
            val token = JwtUtil.normalize(data.optString("token"))
            if (token.isBlank()) error("无 token")
            val uid = data.optLong("user_id").takeIf { it > 0L }
                ?: JwtUtil.uid(token)
                ?: 0L
            token to uid
        }
    }

    fun verifyToken(token: String): Result<Pair<String, Long>> = runCatching {
        val t = JwtUtil.normalize(token)
        if (t.isBlank()) error("Token 无效")
        val uid = JwtUtil.uid(t) ?: error("Token 无效")
        if (JwtUtil.isExpired(t)) error("Token 已过期")
        t to uid
    }

    fun fetchActivities(q: String, token: String): Result<List<SynthActivity>> = runCatching {
        val qq = q.trim()
        if (qq.all { it.isDigit() } && qq.isNotEmpty()) {
            val d = fetchActivityDetail(qq.toLong(), token).getOrThrow()
            return@runCatching listOf(SynthActivity(d.id, d.name))
        }
        var path = "/ibox-synthesis-service-go/synthetic/activity/list?pageNo=1&pageSize=20"
        if (qq.isNotEmpty()) path += "&name=" + java.net.URLEncoder.encode(qq, "UTF-8")
        val data = iboxGet(path, token)
        val code = data.optLong("code", -1)
        val msg = data.optString("message", "拉取失败")
        if (code != 0L) error("[$code] $msg")
        val list = data.optJSONObject("data")?.optJSONArray("list") ?: JSONArray()
        buildList {
            for (i in 0 until list.length()) {
                val a = list.getJSONObject(i)
                val id = a.optLong("id")
                if (id > 0) {
                    add(
                        SynthActivity(
                            id = id,
                            name = a.optString("name"),
                            startTime = a.opt("startTime")?.toString().orEmpty(),
                            maxSyntheticNum = a.optLong("userMaxSyntheticNum")
                                .takeIf { it > 0 } ?: a.optLong("maxSyntheticNum")
                        )
                    )
                }
            }
        }
    }

    fun fetchActivityDetail(id: Long, token: String): Result<ActivityDetail> = runCatching {
        val data = iboxGet("/ibox-synthesis-service-go/synthetic/activity/detail?id=$id", token)
        if (data.optLong("code", -1) != 0L) error(data.optString("message", "详情失败"))
        val a = data.getJSONObject("data")
        val channels = mutableListOf<SynthChannel>()
        val chArr = a.optJSONArray("channels") ?: JSONArray()
        for (i in 0 until chArr.length()) {
            val ch = chArr.getJSONObject(i)
            val cid = ch.optLong("syntheticActivityId")
            if (cid > 0) channels.add(SynthChannel(cid, ch.optString("name")))
        }
        val materials = channels.firstOrNull()?.let {
            fetchChannelMaterials(it.id, token).getOrDefault(emptyList())
        } ?: emptyList()
        ActivityDetail(
            id = a.optLong("id", id),
            name = a.optString("name"),
            channels = channels,
            materials = materials
        )
    }

    fun fetchChannelMaterials(centerId: Long, token: String): Result<List<SynthMaterial>> =
        runCatching {
            val data = iboxGet("/ibox-synthesis-service-go/synthetic/center/$centerId", token)
            if (data.optLong("code", -1) != 0L) error(data.optString("message", "材料失败"))
            val c = data.getJSONObject("data")
            val burn = c.optJSONArray("burnAlbums") ?: JSONArray()
            buildList {
                for (i in 0 until burn.length()) {
                    val bg = burn.getJSONObject(i)
                    val gid = bg.optLong("groupId")
                    val albums = bg.optJSONArray("albums") ?: JSONArray()
                    for (j in 0 until albums.length()) {
                        val alb = albums.getJSONObject(j)
                        add(
                            SynthMaterial(
                                gid = gid,
                                name = alb.optString("name"),
                                albumId = alb.optLong("id")
                            )
                        )
                    }
                }
            }
        }

    // ── 异动推送 / 价格预警（网站配置同步）──

    fun fetchPushEnabled(platformToken: String): Result<Boolean> = runCatching {
        val req = Request.Builder()
            .url("${base()}/user/proxy")
            .get()
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
            if (!resp.isSuccessful) error(o.optString("detail", "读取推送开关失败"))
            o.optBoolean("push_enabled", false)
        }
    }

    fun setPushEnabled(platformToken: String, enabled: Boolean): Result<Boolean> = runCatching {
        val req = Request.Builder()
            .url("${base()}/user/push-toggle?enabled=$enabled")
            .post("".toRequestBody(jsonType))
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
            if (!resp.isSuccessful) error(o.optString("detail", "开关失败"))
            o.optBoolean("push_enabled", enabled)
        }
    }

    fun bindWxpusher(platformToken: String, uid: String): Result<Unit> = runCatching {
        val u = java.net.URLEncoder.encode(uid.trim(), "UTF-8")
        val req = Request.Builder()
            .url("${base()}/push/bind?uid=$u")
            .post("".toRequestBody(jsonType))
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
            if (!resp.isSuccessful) error(o.optString("detail", "绑定失败"))
        }
    }

    fun unbindWxpusher(platformToken: String): Result<Unit> = runCatching {
        val req = Request.Builder()
            .url("${base()}/push/unbind")
            .post("".toRequestBody(jsonType))
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val o = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                error(o.optString("detail", "解绑失败"))
            }
        }
    }

    fun followList(platformToken: String): Result<List<FollowItem>> = runCatching {
        val req = Request.Builder()
            .url("${base()}/follow/list")
            .get()
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            parseFollowArray(resp.body?.string().orEmpty())
        }
    }

    fun followToggle(platformToken: String, groupId: Long, groupName: String): Result<String> = runCatching {
        val name = java.net.URLEncoder.encode(groupName, "UTF-8")
        val req = Request.Builder()
            .url("${base()}/follow/toggle?group_id=$groupId&group_name=$name")
            .post("".toRequestBody(jsonType))
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
            if (!resp.isSuccessful) error(o.optString("detail", "关注失败"))
            o.optString("status", "ok")
        }
    }

    fun blockList(platformToken: String): Result<List<FollowItem>> = runCatching {
        val req = Request.Builder()
            .url("${base()}/push/blocked")
            .get()
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            parseFollowArray(resp.body?.string().orEmpty())
        }
    }

    fun blockToggle(platformToken: String, groupId: Long): Result<String> = runCatching {
        val req = Request.Builder()
            .url("${base()}/push/block?group_id=$groupId")
            .post("".toRequestBody(jsonType))
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
            if (!resp.isSuccessful) error(o.optString("detail", "屏蔽失败"))
            o.optString("status", "ok")
        }
    }

    fun alertList(platformToken: String): Result<List<PriceAlertItem>> = runCatching {
        val req = Request.Builder()
            .url("${base()}/alert/list")
            .get()
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty().trim()
            val arr = when {
                text.startsWith("[") -> JSONArray(text)
                else -> JSONArray()
            }
            buildList {
                for (i in 0 until arr.length()) {
                    val a = arr.getJSONObject(i)
                    val gid = a.optLong("group_id")
                    if (gid <= 0) continue
                    val up = if (a.isNull("alert_up")) null else a.optDouble("alert_up").takeIf { it > 0 }
                    val down = if (a.isNull("alert_down")) null else a.optDouble("alert_down").takeIf { it > 0 }
                    add(
                        PriceAlertItem(
                            groupId = gid,
                            groupName = a.optString("group_name").ifBlank { "GID $gid" },
                            alertUp = up,
                            alertDown = down,
                            enabled = a.optInt("enabled", 1) == 1,
                        )
                    )
                }
            }
        }
    }

    fun alertSet(
        platformToken: String,
        groupId: Long,
        groupName: String,
        alertUp: Double,
        alertDown: Double,
    ): Result<Unit> = runCatching {
        val name = java.net.URLEncoder.encode(groupName, "UTF-8")
        val req = Request.Builder()
            .url("${base()}/alert/set?group_id=$groupId&group_name=$name&alert_up=$alertUp&alert_down=$alertDown")
            .post("".toRequestBody(jsonType))
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val o = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                error(o.optString("detail", "设置预警失败"))
            }
        }
    }

    fun alertDelete(platformToken: String, groupId: Long): Result<Unit> = runCatching {
        val req = Request.Builder()
            .url("${base()}/alert/delete?group_id=$groupId")
            .post("".toRequestBody(jsonType))
            .header("Authorization", auth(platformToken))
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val o = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                error(o.optString("detail", "删除预警失败"))
            }
        }
    }

    /**
     * App 本地异动/预警触发后转发微信。
     * 走线上已有的 /snipe/push-link（支持 content + platform_token 查库补 UID），
     * 避免未部署的 /push-alert 返回 404。
     */
    fun pushAlert(
        platformToken: String,
        content: String,
        wxpusherUid: String = "",
        payLink: String = "",
        action: String = "alert",
    ): Result<Unit> =
        runCatching {
            val body = JSONObject()
                .put("platform_token", platformToken)
                .put("wxpusher_uid", wxpusherUid)
                .put("content", content)
                .put("summary", content.take(40))
                .put("action", action.ifBlank { if (payLink.isNotBlank()) "buy" else "alert" })
                .put("pay_link", payLink)
                .toString()
            val req = Request.Builder()
                .url("${base()}/snipe/push-link")
                .post(body.toRequestBody(jsonType))
                .build()
            siteHttp.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty().ifBlank { "{}" }
                val o = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
                if (!resp.isSuccessful) {
                    error(o.optString("detail", o.optString("message", "HTTP ${resp.code}")))
                }
                if (o.optString("status") != "ok") {
                    error(o.optString("message", o.optString("detail", "微信推送失败")))
                }
            }
        }

    fun fetchIboxSegments(iboxToken: String, timeRange: Int = 0): Result<List<IboxSegment>> = runCatching {
        val enc = java.net.URLEncoder.encode(iboxToken, "UTF-8")
        val req = Request.Builder()
            .url("${base()}/snipe/ibox-segments?token=$enc&timeRange=$timeRange")
            .get()
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val o = JSONObject(text)
            if (o.optString("status") != "ok") error(o.optString("message", "segments fail"))
            val arr = o.optJSONArray("segments") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.getJSONObject(i)
                    val id = s.optLong("id")
                    val name = s.optString("name")
                    if (name.isNotBlank()) add(IboxSegment(id, name))
                }
            }
        }
    }

data class IboxMarketPage(
        val items: List<IboxMarketItem> = emptyList(),
        val hasMore: Boolean = false,
        val total: Int = 0,
    )

    fun fetchIboxMarket(
        token: String,
        timeRange: Int = 0,
        pageNo: Int = 1,
        pageSize: Int = 50,
        segmentId: Int = -1,
        sortField: Int = 2,
        sortType: Int = 0,
        name: String = "",
        /** 0=不展开 1=全量 2=轻量(App) */
        expandCollections: Int = 2,
    ): Result<IboxMarketPage> = runCatching {
        val q = StringBuilder("${base()}/snipe/ibox-market?")
            .append("token=").append(java.net.URLEncoder.encode(token, "UTF-8"))
            .append("&timeRange=").append(timeRange)
            .append("&pageNo=").append(pageNo)
            .append("&pageSize=").append(pageSize)
            .append("&segmentId=").append(segmentId)
            .append("&sortField=").append(sortField)
            .append("&sortType=").append(sortType)
            .append("&expandCollections=").append(expandCollections)
        if (name.isNotBlank()) q.append("&name=").append(java.net.URLEncoder.encode(name, "UTF-8"))
        val req = Request.Builder().url(q.toString()).get().build()
        siteHttp.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val o = JSONObject(text)
            if (o.optString("status") != "ok") error(o.optString("message", "market fail"))
            val arr = o.optJSONArray("items") ?: JSONArray()
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val it = arr.getJSONObject(i)
                    val id = it.optLong("id")
                    if (id <= 0) continue
                    val cover = it.optString("coverPicUrl").ifBlank { it.optString("coverUrl") }
                    add(
                        IboxMarketItem(
                            id = id,
                            name = it.optString("name"),
                            coverPicUrl = cover,
                            floorPrice = it.optDouble("floorPrice"),
                            issueNum = it.optLong("issueNum"),
                            circulationNum = it.optLong("circulationNum"),
                            tradeVolume = it.optLong("tradeVolume"),
                        ),
                    )
                }
            }
            IboxMarketPage(
                items = list,
                hasMore = o.optBoolean("hasMore", false),
                total = o.optInt("total", list.size),
            )
        }
    }

    data class ConsignRow(
        val id: String = "",
        val price: Double = 0.0,
        val tokenId: String = "",
        val sellerName: String = "",
    )

    fun fetchIboxConsign(token: String, groupId: Long): Result<List<ConsignRow>> = runCatching {
        require(groupId > 0) { "groupId required" }
        val q = StringBuilder("${base()}/snipe/ibox-consign?")
            .append("token=").append(java.net.URLEncoder.encode(token, "UTF-8"))
            .append("&group_id=").append(groupId)
        val req = Request.Builder().url(q.toString()).get().build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
            if (o.optString("status") != "ok" && o.optInt("code") != 0) {
                error(o.optString("message").ifBlank { "寄售加载失败" })
            }
            val arr = o.optJSONArray("list")
                ?: o.optJSONArray("items")
                ?: (o.optJSONObject("data")?.optJSONArray("list"))
                ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val it = arr.optJSONObject(i) ?: continue
                    val price = it.optDouble("price").takeIf { !it.isNaN() }
                        ?: it.optString("price").toDoubleOrNull()
                        ?: 0.0
                    add(
                        ConsignRow(
                            id = it.optString("id").ifBlank { it.opt("id")?.toString().orEmpty() },
                            price = price,
                            tokenId = it.optString("tokenId").ifBlank {
                                it.optString("token_id").ifBlank { it.opt("tokenId")?.toString().orEmpty() }
                            },
                            sellerName = it.optString("sellerName").ifBlank {
                                it.optJSONObject("seller")?.optString("name").orEmpty()
                            },
                        ),
                    )
                }
            }
        }
    }

    fun paperWallet(platformToken: String, floorsHint: String = ""): Result<PaperWalletSnapshot> = runCatching {
        val q = StringBuilder("${base()}/paper/wallet")
        if (floorsHint.isNotBlank()) {
            q.append("?floors_hint=").append(java.net.URLEncoder.encode(floorsHint, "UTF-8"))
        }
        val req = Request.Builder()
            .url(q.toString())
            .header("Authorization", auth(platformToken))
            .get()
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty())
            if (!resp.isSuccessful) error(o.optString("detail", "HTTP ${resp.code}"))
            if (o.optString("status") != "ok") error(o.optString("detail", "wallet fail"))
            if (!o.optBoolean("opened")) return@use PaperWalletSnapshot(opened = false)
            val sm = o.optJSONObject("summary")
            val summary = if (sm != null) PaperSummary(
                cash = sm.optDouble("cash"),
                marketValue = sm.optDouble("market_value"),
                equity = sm.optDouble("equity"),
                pnl = sm.optDouble("pnl"),
                pnlRate = sm.optDouble("pnl_rate"),
                initialBalance = sm.optDouble("initial_balance", 100_000.0),
            ) else null
            val arr = o.optJSONArray("positions") ?: JSONArray()
            val positions = buildList {
                for (i in 0 until arr.length()) {
                    val p = arr.getJSONObject(i)
                    add(
                        PaperPosition(
                            gid = p.optLong("gid"),
                            name = p.optString("name"),
                            cover = p.optString("cover"),
                            qty = p.optInt("qty"),
                            avgCost = p.optDouble("avg_cost"),
                            floorPrice = p.optDouble("floor_price"),
                            marketValue = p.optDouble("market_value"),
                            pnl = p.optDouble("pnl"),
                            stale = p.optBoolean("stale"),
                        ),
                    )
                }
            }
            PaperWalletSnapshot(
                opened = true,
                displayName = o.optString("display_name"),
                summary = summary,
                positions = positions,
                sellFeeRate = o.optDouble("sell_fee_rate", 0.045),
            )
        }
    }

    fun paperOpen(platformToken: String, displayName: String): Result<Unit> = runCatching {
        val body = JSONObject().put("display_name", displayName).toString()
            .toRequestBody(jsonType)
        val req = Request.Builder()
            .url("${base()}/paper/open")
            .header("Authorization", auth(platformToken))
            .post(body)
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty())
            if (!resp.isSuccessful) error(o.optString("detail", "开仓失败"))
            if (o.optString("status") != "ok") error(o.optString("detail", "开仓失败"))
        }
    }

    fun paperBuy(
        platformToken: String,
        gid: Long,
        qty: Int,
        name: String,
        cover: String,
        floorPrice: Double,
    ): Result<JSONObject> = paperTrade(platformToken, "buy", gid, qty, name, cover, floorPrice)

    fun paperSell(
        platformToken: String,
        gid: Long,
        qty: Int,
        name: String,
        cover: String,
        floorPrice: Double,
    ): Result<JSONObject> = paperTrade(platformToken, "sell", gid, qty, name, cover, floorPrice)

    private fun paperTrade(
        platformToken: String,
        side: String,
        gid: Long,
        qty: Int,
        name: String,
        cover: String,
        floorPrice: Double,
    ): Result<JSONObject> = runCatching {
        val body = JSONObject()
            .put("gid", gid)
            .put("qty", qty)
            .put("name", name)
            .put("cover", cover)
            .put("floor_price", floorPrice)
            .toString()
            .toRequestBody(jsonType)
        val req = Request.Builder()
            .url("${base()}/paper/$side")
            .header("Authorization", auth(platformToken))
            .post(body)
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty())
            if (!resp.isSuccessful) error(o.optString("detail", "下单失败"))
            if (o.optString("status") != "ok") error(o.optString("detail", "下单失败"))
            o
        }
    }

    fun paperLeaderboard(
        platformToken: String,
        floorsHint: String = "",
        limit: Int = 50,
    ): Result<List<PaperBoardRow>> = runCatching {
        val q = StringBuilder("${base()}/paper/leaderboard?limit=$limit")
        if (floorsHint.isNotBlank()) {
            q.append("&floors_hint=").append(java.net.URLEncoder.encode(floorsHint, "UTF-8"))
        }
        val req = Request.Builder()
            .url(q.toString())
            .header("Authorization", auth(platformToken))
            .get()
            .build()
        siteHttp.newCall(req).execute().use { resp ->
            val o = JSONObject(resp.body?.string().orEmpty())
            if (!resp.isSuccessful) error(o.optString("detail", "榜单失败"))
            val arr = o.optJSONArray("items") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    add(
                        PaperBoardRow(
                            userId = r.optLong("user_id"),
                            displayName = r.optString("display_name"),
                            pnlRate = r.optDouble("pnl_rate"),
                            equity = r.optDouble("equity"),
                            rank = r.optInt("rank"),
                        ),
                    )
                }
            }
        }
    }

    fun paperTrades(platformToken: String, page: Int = 1, pageSize: Int = 40): Result<List<PaperTradeRow>> =
        runCatching {
            val req = Request.Builder()
                .url("${base()}/paper/trades?page=$page&page_size=$pageSize")
                .header("Authorization", auth(platformToken))
                .get()
                .build()
            siteHttp.newCall(req).execute().use { resp ->
                val o = JSONObject(resp.body?.string().orEmpty())
                if (!resp.isSuccessful) error(o.optString("detail", "流水失败"))
                val arr = o.optJSONArray("items") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val t = arr.getJSONObject(i)
                        add(
                            PaperTradeRow(
                                id = t.optLong("id"),
                                name = t.optString("name"),
                                side = t.optString("side"),
                                qty = t.optInt("qty"),
                                price = t.optDouble("price"),
                                amount = t.optDouble("amount"),
                                createdAt = t.optString("created_at"),
                            ),
                        )
                    }
                }
            }
        }

    private fun parseFollowArray(text: String): List<FollowItem> {
        val raw = text.trim()
        val arr = when {
            raw.startsWith("[") -> JSONArray(raw)
            else -> JSONArray()
        }
        return buildList {
            for (i in 0 until arr.length()) {
                val a = arr.getJSONObject(i)
                val gid = a.optLong("group_id")
                if (gid <= 0) continue
                add(FollowItem(gid, a.optString("group_name").ifBlank { "GID $gid" }))
            }
        }
    }
}
