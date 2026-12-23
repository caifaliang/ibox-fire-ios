package com.ibox.fire.fire

import org.json.JSONObject

/**
 * 本机顶求购：创建 advance-orders → 收银台 → Hfpay 自动付 → 官方 cancel。
 *
 * 官方取消（HAR）：`POST /order-service/advance-orders/{数字id}/cancel`
 * 建单返回的 orderId 常为 **UUID 字符串**，数字 id 在详情
 * `GET /order-service/purchase-consignment-orders/{uuid}` 的 `id` 字段。
 */
object PurchasePlaceClient {
    /** 未完成、会锁余额的状态：0 待付、2 已付待转入。8=退款中不重复取消。 */
    val OPEN_LOCK_STATUSES = listOf(0L, 2L)

    /** 官方取消路径前缀（HAR：POST …/order-service/advance-orders/{数字id}/cancel）。 */
    fun officialCancelPath(orderId: Long): String =
        "/order-service/advance-orders/$orderId/cancel"

    data class Placed(
        val orderId: Long,
        val orderUuid: String,
        val orderRelationId: Long,
        val paid: Boolean,
        val message: String,
    )

    fun client(token: String): IboxClient =
        IboxClient(
            token,
            null,
            connectMs = 10_000,
            readMs = 20_000,
            deviceIdMode = DeviceIdMode.STABLE_MD5,
        )

    fun placeAndPay(
        token: String,
        groupId: Long,
        price: Double,
        payPassword: String,
        buyCount: Int = 1,
        autoPay: Boolean = true,
        onLog: (String) -> Unit = {},
    ): Placed {
        require(groupId > 0) { "GID 无效" }
        require(price > 0) { "价格无效" }
        val qty = buyCount.coerceAtLeast(1)
        if (autoPay) require(payPassword.isNotBlank()) { "缺少支付密码" }

        val ibox = client(token)
        // 硬约束：下单前本 GID 不得再有锁余额求购（C00115 主因）
        ensureCleanBeforePlace(token, groupId, onLog)

        runCatching {
            ibox.get(
                "/public-market-service/digital-collection-groups/$groupId/" +
                    "purchase-consignment-info?configType=1",
            )
            onLog("求购配置已拉取")
        }.onFailure { onLog("求购配置跳过: ${it.message?.take(40)}") }

        val body = JSONObject()
            .put("groupId", groupId)
            .put("buyCount", qty)
            .put("price", price)
            .put("paymentPlatformCode", 30)
        val createR = ibox.postJson("/order-create-service/advance-orders", body)
        val code = createR.optLong("code", -1)
        if (code != 0L) {
            // 创建失败也可能是旧单未清干净，再扫一遍
            runCatching { cancelOpenForGroup(token, groupId) }
            error(createR.optString("message").ifBlank { "求购下单失败 c=$code" }.take(120))
        }
        var data = createR.optJSONObject("data") ?: JSONObject()
        if (data.optBoolean("async", false) || data.optString("taskId").isNotBlank()) {
            val taskId = data.optString("taskId").trim()
            val interval = data.optLong("pollIntervalMs", 400L).coerceIn(200L, 2000L)
            onLog(
                "异步建单 task=${taskId.take(12)}… interval=${interval}ms " +
                    "status=${data.optString("status")}",
            )
            if (taskId.isNotBlank()) {
                data = pollAsyncResult(ibox, taskId, interval, onLog) ?: data
            }
        }
        var parsed = parseCreate(data)
        if (parsed.orderId <= 0 && parsed.orderUuid.isBlank()) {
            error(
                "下单成功但未返回订单号 keys=${data.keys().asSequence().toList().take(12)} " +
                    "orderIdRaw=${data.opt("orderId")}",
            )
        }
        // 建单后立刻解析数字 id（官方 cancel / 卖求购都要）
        parsed = resolveNumericId(token, parsed, onLog)
        onLog(
            "求购单已创建 id=${parsed.orderId} uuid=${parsed.orderUuid.take(20)} " +
                "rel=${parsed.orderRelationId} x$qty",
        )

        if (!autoPay || payPassword.isBlank()) {
            onLog("已跳过自动支付，请手动付款")
            return parsed.copy(paid = false, message = "顶求购已创建（未支付）")
        }

        val payKey = parsed.orderUuid.ifBlank { parsed.orderId.toString() }
        // 建单后稍等再拉收银台，连付时过早 balancepay 易 A40220
        Thread.sleep(900)
        val payer = HfpayPayer(token)
        val outcome = payer.pay(ibox, payKey, payPassword, preferPurchase = true)
        if (!outcome.ok) {
            val tip = outcome.detail
            val cancelled = cancelBestEffort(token, parsed)
            onLog(if (cancelled) "支付失败已取消求购单 id=${parsed.orderId}" else "支付失败取消求购未确认")
            // 未成交一律再扫本 GID 锁余额单，避免孤儿单叠到下一笔
            val again = cancelOpenForGroup(token, groupId)
            if (again > 0) onLog("支付失败后补清理未完成求购 ${again} 单")
            error("自动支付失败: $tip")
        }
        // 支付成功后再补一次数字 id（详情里 status 常变为 2）
        parsed = resolveNumericId(token, parsed.copy(paid = true), onLog)
        onLog("自动支付成功 ${outcome.detail}")
        return parsed.copy(paid = true, message = "顶求购成功并已支付")
    }

    /** 买家侧已付求购（status=2）按 uuid 取数字 id/relation。 */
    fun findPaidByUuid(token: String, groupId: Long, uuid: String): Placed? {
        val wantRaw = uuid.trim()
        if (wantRaw.isEmpty()) return null
        val want = wantRaw.replace("-", "").lowercase()
        for (page in 1..5) {
            val path =
                "/order-service/purchase-consignment-orders?pageNo=$page&pageSize=20" +
                    "&orderStatus=2&orderType=1"
            val resp = runCatching { client(token).get(path) }.getOrNull() ?: break
            if (resp.optLong("code", -1) != 0L) break
            val list = resp.optJSONObject("data")?.optJSONArray("list") ?: break
            if (list.length() == 0) break
            for (i in 0 until list.length()) {
                val row = list.optJSONObject(i) ?: continue
                val placed = parseCreate(row)
                val u = placed.orderUuid.replace("-", "").lowercase()
                val idHit = placed.orderId > 0 && placed.orderId.toString() == wantRaw
                if ((u == want || idHit) && placed.orderId > 0) {
                    val gid = rowGroupId(row)
                    // 列表有 GID 才过滤；官方列表常无 GID，uuid 命中即用
                    if (groupId > 0 && gid > 0 && gid != groupId) continue
                    return placed
                }
            }
            if (list.length() < 20) break
        }
        // 列表未命中：uuid 直查详情（详情亦常无 GID，靠 uuid 唯一）
        return fetchDetailByUuid(token, wantRaw)?.takeIf { it.orderId > 0 }
    }

    /**
     * 取消本账号该 GID 下未完成求购：0=待付款、2=已付待转入（锁余额）。
     * 返回成功取消笔数。
     */
    fun cancelOpenForGroup(token: String, groupId: Long): Int {
        if (groupId <= 0) return 0
        var cancelled = 0
        for (status in OPEN_LOCK_STATUSES) {
            cancelled += cancelOrders(token, groupId, status, orderType = 1L)
        }
        return cancelled
    }

    /** 统计本 GID 仍处于锁余额状态的求购笔数（用于下单前自检）。 */
    fun countOpenForGroup(token: String, groupId: Long): Int {
        if (groupId <= 0) return 0
        var n = 0
        for (status in OPEN_LOCK_STATUSES) {
            n += listOpenOrders(token, groupId, status, orderType = 1L).size
        }
        return n
    }

    /**
     * 下单前必须干净：清两轮；仍有挂单则报错，避免再叠单触发 C00115。
     */
    fun ensureCleanBeforePlace(
        token: String,
        groupId: Long,
        onLog: (String) -> Unit = {},
    ) {
        var cleared = cancelOpenForGroup(token, groupId)
        onLog(if (cleared > 0) "已清理本藏品未完成求购 ${cleared} 单" else "无待清理求购单")
        if (cleared > 0) Thread.sleep(700)
        var left = countOpenForGroup(token, groupId)
        if (left > 0) {
            onLog("仍有 $left 笔未完成求购，再清一轮…")
            cleared = cancelOpenForGroup(token, groupId)
            onLog("第二轮清理 $cleared 单")
            Thread.sleep(700)
            left = countOpenForGroup(token, groupId)
        }
        if (left > 0) {
            error("本藏品仍有 $left 笔未完成求购（锁余额），已中止下单，请手动确认求购页后重试")
        }
    }

    private fun cancelOrders(
        token: String,
        groupId: Long,
        orderStatus: Long,
        orderType: Long,
    ): Int {
        var cancelled = 0
        val rows = listOpenOrders(token, groupId, orderStatus, orderType)
        for (row in rows) {
            val placed = parseCreate(row)
            if (placed.orderId <= 0 && placed.orderUuid.isBlank()) continue
            if (cancelBestEffort(token, placed)) cancelled++
            Thread.sleep(200)
        }
        return cancelled
    }

    private fun listOpenOrders(
        token: String,
        groupId: Long,
        orderStatus: Long,
        orderType: Long,
    ): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        val ibox = client(token)
        for (page in 1..8) {
            val path =
                "/order-service/purchase-consignment-orders?pageNo=$page&pageSize=20" +
                    "&orderStatus=$orderStatus&orderType=$orderType"
            var resp: JSONObject? = null
            var listOk = false
            for (attempt in 0 until 3) {
                resp = runCatching { ibox.get(path) }.getOrNull()
                if (resp == null) break
                val code = resp.optLong("code", -1)
                val msg = resp.optString("message")
                if (code == 0L) {
                    listOk = true
                    break
                }
                if (code == 429L || msg.contains("429") || msg.contains("频繁")) {
                    try {
                        Thread.sleep(800L * (attempt + 1))
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return out
                    }
                    continue
                }
                break
            }
            if (!listOk || resp == null) break
            val list = resp.optJSONObject("data")?.optJSONArray("list") ?: break
            if (list.length() == 0) break
            for (i in 0 until list.length()) {
                val row = list.optJSONObject(i) ?: continue
                val gid = rowGroupId(row)
                // 列表项常无 groupId：无则保留（靠后续详情/本 GID 互刷场景）
                if (gid > 0 && gid != groupId) continue
                out.add(row)
            }
            if (list.length() < 20) break
        }
        return out
    }

    /** 官方路径：`/order-service/advance-orders/{数字id}/cancel` */
    fun cancel(token: String, orderId: Long): Boolean {
        if (orderId <= 0) return false
        val r = client(token).postJson(officialCancelPath(orderId), JSONObject())
        return r.optLong("code", -1) == 0L
    }

    /**
     * 优先数字 id 官方 cancel；仅有 uuid 时先拉详情取 id。
     * 不再打错误的 purchase-consign-orders/.../cancel。
     */
    fun cancelBestEffort(token: String, placed: Placed): Boolean {
        var p = placed
        if (p.orderId <= 0 && p.orderUuid.isNotBlank()) {
            p = resolveNumericId(token, p)
        }
        if (p.orderId > 0 && cancel(token, p.orderId)) return true
        val key = p.orderUuid.trim()
        if (key.isNotBlank() && key.all { it.isDigit() }) {
            val id = key.toLongOrNull() ?: 0L
            if (id > 0 && cancel(token, id)) return true
        }
        return false
    }

    /** uuid → 详情数字 id（对齐官方取消前查单）。 */
    fun resolveNumericId(
        token: String,
        placed: Placed,
        onLog: (String) -> Unit = {},
    ): Placed {
        if (placed.orderId > 0) return placed
        val uuid = placed.orderUuid.trim()
        if (uuid.isBlank()) return placed
        val detail = fetchDetailByUuid(token, uuid) ?: return placed
        if (detail.orderId > 0) {
            onLog("已解析求购数字 id=${detail.orderId}（uuid=${uuid.take(16)}）")
        }
        return placed.copy(
            orderId = detail.orderId.takeIf { it > 0 } ?: placed.orderId,
            orderUuid = detail.orderUuid.ifBlank { placed.orderUuid },
            orderRelationId = detail.orderRelationId.takeIf { it > 0 } ?: placed.orderRelationId,
        )
    }

    fun fetchDetailByUuid(token: String, uuid: String): Placed? {
        val u = uuid.trim()
        if (u.isEmpty()) return null
        val resp = runCatching {
            client(token).get("/order-service/purchase-consignment-orders/$u")
        }.getOrNull() ?: return null
        if (resp.optLong("code", -1) != 0L) return null
        val data = resp.optJSONObject("data") ?: return null
        return parseCreate(data)
    }

    private fun rowGroupId(row: JSONObject): Long =
        row.optLong("groupId").takeIf { it > 0 }
            ?: row.optLong("digitalCollectionGroupId").takeIf { it > 0 }
            ?: row.optJSONObject("productPreview")?.optLong("groupId")?.takeIf { it > 0 }
            ?: row.optJSONObject("productPreview")?.optLong("id")?.takeIf { it > 0 }
            ?: 0L

    /**
     * 对齐网站/官方 H5：
     * - 支付用 uuid；建单 `orderId` 常为 **字符串 UUID**（不能 optLong）
     * - 列表/详情里纯数字 `id` 才是可 cancel 的数字单号
     */
    internal fun parseCreate(data: JSONObject): Placed {
        fun from(o: JSONObject): Placed {
            val rawOrderId = o.opt("orderId")?.toString()?.trim().orEmpty()
            val rawId = o.opt("id")?.toString()?.trim().orEmpty()
            // 数字 id：优先字段 id，其次纯数字 orderId
            val numericId = when {
                rawId.isNotEmpty() && rawId.all { it.isDigit() } -> rawId.toLongOrNull() ?: 0L
                rawOrderId.isNotEmpty() && rawOrderId.all { it.isDigit() } ->
                    rawOrderId.toLongOrNull() ?: 0L
                else -> o.optLong("id").takeIf { it > 0 } ?: 0L
            }
            var uuid = o.optString("orderUuid")
                .ifBlank { o.optString("orderUUId") }
                .ifBlank { o.optString("uuid") }
                .trim()
            if (uuid.isBlank() && rawOrderId.isNotBlank() && !rawOrderId.all { it.isDigit() }) {
                uuid = rawOrderId
            }
            val rel = o.optLong("orderRelationId").takeIf { it > 0 }
                ?: o.optLong("groupId").takeIf { it > 0 }
                ?: 0L
            return Placed(numericId, uuid, rel, false, "")
        }
        var p = from(data)
        if (p.orderId > 0 || p.orderUuid.isNotBlank()) return p
        for (k in listOf("order", "advanceOrder", "result", "data")) {
            val nested = data.optJSONObject(k) ?: continue
            p = from(nested)
            if (p.orderId > 0 || p.orderUuid.isNotBlank()) return p
        }
        return p
    }

    private fun pollAsyncResult(
        ibox: IboxClient,
        taskId: String,
        intervalMs: Long,
        onLog: (String) -> Unit,
    ): JSONObject? {
        val paths = listOf(
            "/order-create-service/advance-orders/task/$taskId",
            "/order-create-service/task/$taskId",
            "/order-create-service/orders/task/$taskId",
        )
        repeat(25) { i ->
            try {
                Thread.sleep(intervalMs)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return null
            }
            for (path in paths) {
                val resp = runCatching { ibox.get(path) }.getOrNull() ?: continue
                if (resp.optLong("code", -1) != 0L) continue
                val d = resp.optJSONObject("data") ?: continue
                val parsed = parseCreate(d)
                if (parsed.orderUuid.isNotBlank() || parsed.orderId > 0) {
                    onLog("异步建单完成 #${i + 1} uuid=${parsed.orderUuid.take(16)}")
                    return d
                }
                val st = d.optString("status")
                if (st.isNotBlank() && st.contains("fail", ignoreCase = true)) {
                    error("异步建单失败: ${d.optString("failCode").ifBlank { st }}")
                }
            }
        }
        onLog("异步轮询超时，尝试用首包 orderId")
        return null
    }
}
