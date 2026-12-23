package com.ibox.fire.fire

import com.ibox.fire.account.IboxAccount
import java.util.concurrent.atomic.AtomicBoolean

data class PurchaseRingConfig(
    val accounts: List<IboxAccount>,
    val groupId: Long,
    val collectionName: String,
    val price: Double,
    val targetBuys: Int,
    val stepGapMs: Long = 2000L,
    /** 匹配求购单时从低价末页往上翻（默认仍高价首页往下） */
    val scanFromLowPrice: Boolean = false,
)

data class RingProgress(
    val buyCounts: Map<String, Int>,
    val holdCounts: Map<String, Int>,
)

/**
 * 多号求购互刷：顶求购(固定价×1)+自动付 → 持仓卖求购；买家成功才计数。
 * 账号唯一键用 [IboxAccount.slotKey]（id），展示用 [IboxAccount.displayLabel]。
 */
class PurchaseRingEngine(
    private val cfg: PurchaseRingConfig,
    private val onLog: (String) -> Unit,
    private val onProgress: (RingProgress) -> Unit = {},
    private val onAccountIssue: (phone: String, message: String) -> Unit = { _, _ -> },
) {
    private val stop = AtomicBoolean(false)
    private var sellerCursor = 0
    private var consecutiveFails = 0
    private var pendingCancel: Pair<String, Long>? = null // slotKey to numeric orderId
    private var pendingCancelUuid: Pair<String, String>? = null // slotKey to orderUuid

    fun requestStop() {
        stop.set(true)
    }

    fun run(): Int {
        val accs = cfg.accounts.take(PurchaseRingSelect.MAX_ACCOUNTS)
        if (accs.size < 2) {
            onLog("[全局] 账号不足，结束")
            return 0
        }
        // 必须按 id 建索引，禁止按手机号 associateBy（Token 误继承手机号会撞键丢号）
        val byKey = LinkedHashMap<String, IboxAccount>()
        for (a in accs) {
            val k = a.slotKey()
            if (byKey.containsKey(k)) {
                onLog("[全局] 跳过重复账号键 ${a.displayLabel()}（id=$k）")
                continue
            }
            byKey[k] = a
        }
        val keys = byKey.keys.toList()
        if (keys.size < 2) {
            onLog("[全局] 有效账号不足（可能手机号撞车），请检查号池后重试")
            return 0
        }
        val buyCounts = keys.associateWith { 0 }.toMutableMap()
        val holdIds = keys.associateWith { mutableListOf<Long>() }.toMutableMap()

        onLog(
            "[全局] 求购互刷启动 GID=${cfg.groupId} ${cfg.collectionName} " +
                "¥${cfg.price}×1 目标每号买${cfg.targetBuys} · ${keys.size}号 · " +
                (if (cfg.scanFromLowPrice) "匹配低价往上 · " else "") +
                keys.joinToString(",") { byKey[it]?.displayLabel() ?: it },
        )
        probeAll(byKey, holdIds)
        // 跑前清挂单：两侧账号本 GID 未完成求购（锁余额）一律清掉，防 C00115 毁进程
        clearOpenOrdersAll(byKey, "启动前")
        emitProgress(keys, buyCounts, holdIds)

        var totalBuys = 0
        while (!stop.get()) {
            val slots = slotsOf(keys, buyCounts, holdIds)
            if (PurchaseRingSelect.allBuyersDone(slots, cfg.targetBuys)) {
                onLog("[全局] 全部账号已买满 ${cfg.targetBuys} 次，结束")
                break
            }
            if (!PurchaseRingSelect.hasEligibleBuyer(slots, cfg.targetBuys)) {
                onLog("[全局] 无可配对买家，结束")
                break
            }
            var pick = PurchaseRingSelect.pickPair(slots, cfg.targetBuys, sellerCursor)
            if (pick == null) {
                onLog("[全局] 暂无配对，重新探测持仓…")
                probeAll(byKey, holdIds)
                emitProgress(keys, buyCounts, holdIds)
                pick = PurchaseRingSelect.pickPair(
                    slotsOf(keys, buyCounts, holdIds),
                    cfg.targetBuys,
                    sellerCursor,
                )
            }
            if (pick == null) {
                onLog("[全局] 无法继续（无货或买家已满），停止")
                break
            }

            val seller = byKey[pick.sellerPhone]
            val buyer = byKey[pick.buyerPhone]
            if (seller == null || buyer == null) {
                consecutiveFails++
                onLog("[全局] 账号丢失 seller=${pick.sellerPhone} buyer=${pick.buyerPhone}")
                if (consecutiveFails >= PurchaseRingSelect.MAX_CONSECUTIVE_FAILS) break
                continue
            }

            onLog(
                "[全局] 配对 卖=${tag(seller)} 买=${tag(buyer)} " +
                    "进度 ${progressLine(keys, buyCounts, byKey)}",
            )

            var failMsg: String? = null
            val ok = try {
                step(seller, buyer, holdIds)
            } catch (e: Exception) {
                failMsg = e.message
                onLog("[全局] 本步失败: ${failMsg?.take(160)}")
                false
            }
            // 失败后：取消本步 pending + 买家侧本 GID 未完成求购，避免孤儿单锁余额
            if (!ok) {
                flushPendingCancel(byKey, "本步失败")
                clearOpenOrdersOne(buyer, "本步失败后")
                if (isBalanceLockFail(failMsg)) {
                    // C00115 / 余额不足：两侧都清一轮再短歇重试，不立刻毁进程
                    clearOpenOrdersOne(seller, "余额不足后")
                    consecutiveFails = 0
                    val cool = (cfg.stepGapMs * 3).coerceAtLeast(2500L)
                    onLog("[全局] 支付锁余额类失败，已清挂单，短歇 ${cool}ms 后继续")
                    sleep(cool)
                    val si = keys.indexOf(pick.sellerPhone)
                    if (si >= 0) sellerCursor = si + 1
                    continue
                }
            }

            if (ok) {
                consecutiveFails = 0
                buyCounts[pick.buyerPhone] = (buyCounts[pick.buyerPhone] ?: 0) + 1
                totalBuys++
                onLog(
                    "[${tag(buyer)}] 买入计数 ${(buyCounts[pick.buyerPhone])}/${cfg.targetBuys}",
                )
                emitProgress(keys, buyCounts, holdIds)
            } else if (PurchaseRingSelect.isAccountBlocker(failMsg)) {
                val issueKey = PurchaseRingSelect.issuePhone(
                    failMsg,
                    pick.sellerPhone,
                    pick.buyerPhone,
                )
                val hint = failMsg?.take(160).orEmpty()
                onAccountIssue(issueKey, hint)
                val issueLabel = byKey[issueKey]?.displayLabel() ?: issueKey
                onLog(
                    "[全局] 账号异常已停止 · $issueLabel · $hint · " +
                        "请到「上号」改支付/寄售密码后重试",
                )
                break
            } else if (PurchaseRingSelect.isRateLimited(failMsg)) {
                // 页内已有短退避；这里只短歇（对齐 findByUuid 页节奏）
                consecutiveFails = 0
                val cool = (cfg.stepGapMs * 2).coerceAtLeast(1500L)
                onLog("[全局] 本步过密，短歇 ${cool}ms 后继续")
                sleep(cool)
            } else if (PurchaseRingSelect.isPayCoolDown(failMsg)) {
                consecutiveFails = 0
                val cool = (cfg.stepGapMs * 8).coerceAtLeast(8000L)
                onLog("[全局] 汇付支付冷却码，歇 ${cool}ms 后继续（非余额不足）")
                sleep(cool)
            } else {
                consecutiveFails++
                if (consecutiveFails >= PurchaseRingSelect.MAX_CONSECUTIVE_FAILS) {
                    onLog("[全局] 连续失败 ${consecutiveFails} 次，停止")
                    break
                }
                sleep((cfg.stepGapMs * 3).coerceAtLeast(2500L))
            }

            val si = keys.indexOf(pick.sellerPhone)
            if (si >= 0) sellerCursor = si + 1

            if (stop.get()) break
            // 成交后给汇付结算空隙，降低连付 A40220
            if (ok) sleep(cfg.stepGapMs.coerceAtLeast(2500L))
        }

        flushPendingCancel(byKey, "停止时")
        // 停机再扫一遍两侧未完成求购，防止留下锁余额单
        clearOpenOrdersAll(byKey, "停止时")

        onLog("[全局] 结束 · 本轮成交 $totalBuys · ${progressLine(keys, buyCounts, byKey)}")
        return totalBuys
    }

    /** C00115 / 余额不足：挂单锁余额导致，应清单重试而非当账号永久异常。 */
    private fun isBalanceLockFail(msg: String?): Boolean {
        val m = msg.orEmpty()
        return m.contains("C00115") || m.contains("余额") || m.contains("不足") ||
            m.contains("未完成求购")
    }

    private fun clearOpenOrdersAll(byKey: Map<String, IboxAccount>, reason: String) {
        for ((_, acc) in byKey) {
            if (stop.get() && reason != "停止时") return
            clearOpenOrdersOne(acc, reason)
        }
    }

    private fun clearOpenOrdersOne(acc: IboxAccount, reason: String) {
        val n = runCatching {
            PurchasePlaceClient.cancelOpenForGroup(acc.token, cfg.groupId)
        }.getOrDefault(0)
        if (n > 0) {
            onLog("[${tag(acc)}] ${reason}清理未完成求购 ${n} 单")
        } else if (reason == "启动前" || reason == "停止时") {
            onLog("[${tag(acc)}] ${reason}无待清理求购单")
        }
    }

    private fun step(
        seller: IboxAccount,
        buyer: IboxAccount,
        holdIds: MutableMap<String, MutableList<Long>>,
    ): Boolean {
        val sellerKey = seller.slotKey()
        val buyerKey = buyer.slotKey()
        val slog = tag(seller)
        val blog = tag(buyer)

        onLog("[$blog] 顶求购 GID=${cfg.groupId} ¥${cfg.price}×1 …")
        val placed = try {
            PurchasePlaceClient.placeAndPay(
                token = buyer.token,
                groupId = cfg.groupId,
                price = cfg.price,
                payPassword = buyer.payPassword,
            ) { msg -> onLog("[$blog] $msg") }
        } catch (e: Exception) {
            pendingCancel = null
            pendingCancelUuid = null
            throw e
        }
        if (placed.orderId > 0) pendingCancel = buyerKey to placed.orderId
        if (placed.orderUuid.isNotBlank()) pendingCancelUuid = buyerKey to placed.orderUuid

        try {
            var orderId = placed.orderId
            var relId = placed.orderRelationId
            if (relId <= 0 || orderId <= 0) {
                val uuid = placed.orderUuid.ifBlank { orderId.toString() }
                sleep(400)
                val mine = PurchasePlaceClient.findPaidByUuid(buyer.token, cfg.groupId, uuid)
                if (mine != null && mine.orderId > 0 && mine.orderRelationId > 0) {
                    orderId = mine.orderId
                    relId = mine.orderRelationId
                    onLog("[$blog] 买家侧已匹配 id=$orderId rel=$relId")
                }
            }
            if (relId <= 0 || orderId <= 0) {
                onLog("[$slog] 解析求购 relation，按 uuid 匹配…")
                sleep(600)
                val found = PrecisionBrowse.findByUuid(
                    seller.token,
                    cfg.groupId,
                    placed.orderUuid.ifBlank { orderId.toString() },
                    fromLowPrice = cfg.scanFromLowPrice,
                ) { p -> onLog("[$slog] $p") }
                val order = found.first
                    ?: error("未找到已支付求购单 uuid=${placed.orderUuid.take(20)}")
                orderId = order.id
                relId = order.orderRelationId
                onLog("[$slog] 已匹配求购 id=$orderId rel=$relId")
            }

            var holdings = holdIds[sellerKey].orEmpty()
            if (holdings.isEmpty()) {
                holdings = PrecisionBrowse.holdings(seller.token, cfg.groupId).map { it.id }
                holdIds[sellerKey] = holdings.toMutableList()
            }
            if (holdings.isEmpty()) {
                error("卖家无可用持仓")
            }
            val dcId = holdings.first()
            onLog("[$slog] 卖求购 deal dcId=$dcId → $blog …")
            val (ok, msg) = PrecisionBrowse.sell(
                token = seller.token,
                orderId = orderId,
                orderRelationId = relId,
                digitalCollectionId = dcId,
                consignPassword = seller.consignPassword,
            )
            if (!ok) {
                onLog("[$slog] 卖求购失败: $msg")
                error(msg)
            }
            onLog("[$slog] 卖求购 OK →$blog 持仓-1")
            holdIds[sellerKey] = holdings.drop(1).toMutableList()
            holdIds.getOrPut(buyerKey) { mutableListOf() }.add(dcId)
            pendingCancel = null
            pendingCancelUuid = null
            return true
        } catch (e: Exception) {
            // 匹配/持仓/卖出任一失败：取消本步已支付求购，避免下一单覆盖后留下孤儿单
            runCatching { PurchasePlaceClient.cancelBestEffort(buyer.token, placed) }
            onLog("[$blog] 本步未成交，已尝试取消求购单")
            pendingCancel = null
            pendingCancelUuid = null
            throw e
        }
    }

    private fun flushPendingCancel(byKey: Map<String, IboxAccount>, reason: String) {
        pendingCancel?.let { (key, oid) ->
            val tok = byKey[key]?.token
            if (tok != null && oid > 0) {
                runCatching { PurchasePlaceClient.cancel(tok, oid) }
                onLog("[${byKey[key]?.displayLabel() ?: key}] ${reason}取消未成交求购 id=$oid")
            }
            pendingCancel = null
        }
        pendingCancelUuid?.let { (key, uuid) ->
            val tok = byKey[key]?.token
            if (tok != null && uuid.isNotBlank()) {
                runCatching {
                    PurchasePlaceClient.cancelBestEffort(
                        tok,
                        PurchasePlaceClient.Placed(0, uuid, 0, false, ""),
                    )
                }
                onLog(
                    "[${byKey[key]?.displayLabel() ?: key}] ${reason}取消未成交求购 uuid=${uuid.take(16)}",
                )
            }
            pendingCancelUuid = null
        }
    }

    private fun probeAll(
        byKey: Map<String, IboxAccount>,
        holdIds: MutableMap<String, MutableList<Long>>,
    ) {
        for ((key, acc) in byKey) {
            if (stop.get()) return
            val label = acc.displayLabel()
            onLog("[$label] 探测持仓 GID=${cfg.groupId} …")
            val list = runCatching {
                PrecisionBrowse.holdings(acc.token, cfg.groupId).map { it.id }
            }.onFailure {
                onLog("[$label] 持仓失败: ${it.message?.take(80)}")
            }.getOrDefault(emptyList())
            holdIds[key] = list.toMutableList()
            onLog("[$label] 持仓 ${list.size} 件")
        }
    }

    private fun slotsOf(
        keys: List<String>,
        buyCounts: Map<String, Int>,
        holdIds: Map<String, List<Long>>,
    ) = keys.map {
        PurchaseRingSelect.Slot(
            phone = it,
            holdCount = holdIds[it]?.size ?: 0,
            buyCount = buyCounts[it] ?: 0,
        )
    }

    private fun emitProgress(
        keys: List<String>,
        buyCounts: Map<String, Int>,
        holdIds: Map<String, List<*>>,
    ) {
        onProgress(
            RingProgress(
                buyCounts = buyCounts.toMap(),
                holdCounts = holdIds.mapValues { it.value.size },
            ),
        )
        onLog("[全局] 进度 ${progressLine(keys, buyCounts)}")
    }

    private fun progressLine(
        keys: List<String>,
        buyCounts: Map<String, Int>,
        byKey: Map<String, IboxAccount>? = null,
    ): String =
        keys.joinToString(" · ") { k ->
            val label = byKey?.get(k)?.displayLabel() ?: k
            "$label ${buyCounts[k] ?: 0}/${cfg.targetBuys}"
        }

    private fun tag(a: IboxAccount): String {
        val label = a.displayLabel()
        return if (a.note.isNotBlank() && !label.contains(a.note)) {
            "$label · ${a.note}"
        } else {
            label
        }
    }

    private fun sleep(ms: Long) {
        if (ms <= 0 || stop.get()) return
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            stop.set(true)
        }
    }
}
