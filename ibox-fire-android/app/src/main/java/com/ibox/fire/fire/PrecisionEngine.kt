package com.ibox.fire.fire

import com.ibox.fire.util.JwtUtil
import org.json.JSONArray
import org.json.JSONObject

data class PrecisionOrder(
    val id: Long,
    val orderRelationId: Long,
    val price: Double,
    val orderUuid: String,
    val createdAt: String,
    val orderStatus: Int = 0,
)

data class PrecisionHolding(
    val id: Long,
    val name: String,
    val tokenId: String,
    val ownedAt: String = "",
)

/** 本地精准射：直连 iBox，对齐网站 purchase-orders / holdings-detail / precision-sell。 */
object PrecisionBrowse {
    fun client(token: String, randomDevice: Boolean = false): IboxClient =
        IboxClient(
            token,
            null,
            connectMs = 10_000,
            readMs = 20_000,
            deviceIdMode = if (randomDevice) DeviceIdMode.RANDOM else DeviceIdMode.STABLE_MD5,
        )

    private fun isRateLimited(code: Long, msg: String): Boolean {
        return code == 429L || code == 10002L ||
            msg.contains("429") || msg.contains("频繁") || msg.contains("限流")
    }

    private fun normUuid(s: String): String =
        s.trim().replace("-", "").lowercase()

    data class PurchasePage(
        val orders: List<PrecisionOrder>,
        val total: Int,
        val page: Int,
    )

    fun purchaseOrders(
        token: String,
        groupId: Long,
        page: Int,
    ): PurchasePage {
        val uid = JwtUtil.uid(token) ?: 0L
        val p = page.coerceAtLeast(1)
        val path =
            "/public-market-service/digital-collection-groups/$groupId/purchase-orders" +
                "?pageNo=$p&pageSize=20&sortField=1&sortType=2&uid=$uid"
        val data = client(token).get(path)
        val code = data.optLong("code", -1)
        if (code != 0L) {
            val msg = data.optString("message").ifBlank { "API error code=$code" }
            if (isRateLimited(code, msg)) {
                error("RATE_LIMIT:$msg".take(200))
            }
            error(msg.take(200))
        }
        val payload = data.optJSONObject("data") ?: JSONObject()
        val raw = payload.optJSONArray("list") ?: JSONArray()
        val items = mutableListOf<PrecisionOrder>()
        for (i in 0 until raw.length()) {
            val it = raw.optJSONObject(i) ?: continue
            parseOrder(it)?.let { items.add(it) }
        }
        val total = payload.optInt("total", items.size)
        return PurchasePage(orders = items, total = total, page = p)
    }

    /**
     * 按 orderUuid 翻页匹配（对齐网站）：
     * - 页间隔 1s；不限制页数
     * - 遇 429 退避重试；扫到空页 / 不足一页 / 已满 total 才停
     * - [fromLowPrice]=true 时在价格倒序列表上从末页（低价）往首页翻
     */
    fun findByUuid(
        token: String,
        groupId: Long,
        uuid: String,
        fromLowPrice: Boolean = false,
        onProgress: ((String) -> Unit)? = null,
    ): Pair<PrecisionOrder?, Int> {
        val wantRaw = uuid.trim()
        if (wantRaw.isEmpty()) return null to 1
        val want = normUuid(wantRaw)
        var scanned = 0
        var totalHint = 0
        val pageGapMs = 1000L

        fun match(orders: List<PrecisionOrder>): PrecisionOrder? =
            orders.firstOrNull { o ->
                normUuid(o.orderUuid) == want ||
                    o.id.toString() == wantRaw ||
                    normUuid(o.id.toString()) == want
            }

        fun fetchPage(page: Int): List<PrecisionOrder> {
            var orders: List<PrecisionOrder> = emptyList()
            var ok = false
            for (attempt in 0 until 4) {
                try {
                    val got = purchaseOrders(token, groupId, page)
                    orders = got.orders
                    if (got.total > 0) totalHint = got.total
                    ok = true
                    break
                } catch (e: Exception) {
                    val msg = e.message.orEmpty()
                    if (msg.startsWith("RATE_LIMIT:") || msg.contains("429") || msg.contains("限流") || msg.contains("频繁")) {
                        val wait = 1500L * (attempt + 1)
                        onProgress?.invoke("被限流，${wait / 1000}s 后重试第${page}页…")
                        try {
                            Thread.sleep(wait)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            error("搜索中断")
                        }
                        continue
                    }
                    error(msg.ifBlank { "求购列表拉取失败" }.take(200))
                }
            }
            if (!ok) error("限流多次仍失败（已扫${scanned}条）")
            return orders
        }

        fun sleepGap() {
            try {
                Thread.sleep(pageGapMs)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                error("搜索中断")
            }
        }

        if (fromLowPrice) {
            onProgress?.invoke("搜索中... 取总页（低价往上）…")
            val probe = fetchPage(1)
            val lastPage = ((maxOf(totalHint, probe.size) + 19) / 20).coerceAtLeast(1)
            var page = lastPage
            while (page >= 1) {
                if (page < lastPage) sleepGap()
                onProgress?.invoke(
                    if (totalHint > 0) {
                        "搜索中... 第$page/$lastPage 页·低价往上（已扫$scanned/$totalHint）"
                    } else {
                        "搜索中... 第${page}页·低价往上（已扫$scanned）"
                    },
                )
                val orders = if (page == 1) probe else fetchPage(page)
                if (orders.isEmpty()) {
                    page--
                    continue
                }
                scanned += orders.size
                match(orders)?.let { return it to page }
                if (totalHint > 0 && scanned >= totalHint) break
                page--
            }
            return null to lastPage
        }

        var page = 1
        while (true) {
            if (page > 1) sleepGap()
            onProgress?.invoke(
                if (totalHint > 0) "搜索中... 第${page}页（已扫$scanned/$totalHint）"
                else "搜索中... 第${page}页（已扫$scanned）",
            )
            val orders = fetchPage(page)
            if (orders.isEmpty()) break
            scanned += orders.size
            match(orders)?.let { return it to page }
            if (totalHint > 0 && scanned >= totalHint) break
            if (orders.size < 20) break
            page++
        }
        return null to 1
    }

    fun holdings(token: String, groupId: Long): List<PrecisionHolding> {
        val uid = JwtUtil.uid(token) ?: error("JWT 无 userId")
        val out = mutableListOf<PrecisionHolding>()
        var page = 1
        while (page <= 50) {
            val path =
                "/personal-center-service/users/digital-collection-groups/$groupId" +
                    "?pageSize=100&pageNo=$page&uid=$uid"
            val data = client(token).get(path)
            val code = data.optLong("code", -1)
            if (code != 0L && page == 1) {
                error(data.optString("message").ifBlank { "持仓失败 c=$code" }.take(200))
            }
            val payload = data.optJSONObject("data") ?: JSONObject()
            val raw = payload.optJSONArray("list") ?: JSONArray()
            if (raw.length() == 0) break
            for (i in 0 until raw.length()) {
                val it = raw.optJSONObject(i) ?: continue
                val id = it.optLong("id")
                if (id <= 0) continue
                out.add(
                    PrecisionHolding(
                        id = id,
                        name = it.optString("name"),
                        tokenId = it.optString("tokenId"),
                        ownedAt = it.optString("ownedAt"),
                    )
                )
            }
            if (!payload.optBoolean("hasMore")) break
            page++
        }
        return out
    }

    /**
     * 精准成交。返回 Pair(ok, message)。
     * code 对齐网站：0 成功；3600000/3600002 失效；2100001 冷却。
     */
    fun sell(
        token: String,
        orderId: Long,
        orderRelationId: Long,
        digitalCollectionId: Long,
        consignPassword: String,
    ): Pair<Boolean, String> {
        val uid = JwtUtil.uid(token) ?: return false to "JWT 无 userId"
        if (orderId <= 0 || orderRelationId <= 0) return false to "请选择求购单"
        if (digitalCollectionId <= 0) return false to "请选择要卖出的藏品"
        if (consignPassword.isBlank()) return false to "请输入寄售密码"
        val path = "/order-create-service/advance-orders/$orderId/relation/$orderRelationId/deal?uid=$uid"
        val body = JSONObject()
            .put("paymentPlatformCode", 30)
            .put("digitalCollectionId", digitalCollectionId)
            .put("consignPassword", consignPassword)
        val data = client(token, randomDevice = true).postJson(path, body)
        val code = data.optLong("code", -1)
        val msg = data.optString("message")
        return when {
            code == 0L -> true to "精准卖出成功"
            code in setOf(3600000L, 3600002L) -> false to "该求购已失效"
            code == 2100001L -> false to "物品冷却中，请稍后再试"
            msg.contains("密码") -> false to (msg.ifBlank { "寄售密码错误" }.take(100))
            else -> false to (msg.ifBlank { "失败 c=$code" }.take(100))
        }
    }

    private fun parseOrder(it: JSONObject): PrecisionOrder? {
        val id = it.optLong("id")
        if (id <= 0) return null
        val rel = it.optLong("orderRelationId").takeIf { v -> v > 0 }
            ?: it.optLong("groupId").takeIf { v -> v > 0 }
            ?: 0L
        val uuid = it.optString("orderUuid")
            .ifBlank { it.optString("orderUUId") }
            .ifBlank { it.optString("uuid") }
        return PrecisionOrder(
            id = id,
            orderRelationId = rel,
            price = it.optDouble("price", 0.0),
            orderUuid = uuid,
            createdAt = it.optString("createdAt"),
            orderStatus = it.optInt("orderStatus", 0),
        )
    }
}
