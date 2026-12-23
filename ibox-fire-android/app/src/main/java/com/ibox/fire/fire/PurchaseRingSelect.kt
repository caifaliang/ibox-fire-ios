package com.ibox.fire.fire

import com.ibox.fire.account.IboxAccount

/** 求购互刷选人（纯逻辑，单测友好）。标识一律用手机号。 */
object PurchaseRingSelect {
    const val MAX_ACCOUNTS = 20
    const val MAX_CONSECUTIVE_FAILS = 5

    /** 低价往上匹配开关：仅站点登录账号可见/生效 */
    val scanFromLowAllowUsers: Set<String> = setOf("15363301325")

    fun canShowScanFromLow(siteUser: String?): Boolean =
        scanFromLowAllowUsers.contains(siteUser?.trim().orEmpty())

    data class Slot(
        val phone: String,
        val holdCount: Int,
        val buyCount: Int,
    )

    data class PairPick(
        val sellerPhone: String,
        val buyerPhone: String,
    )

    /**
     * 按池顺序：有货作卖家；买入未满 targetBuys 且 ≠卖家 作买家。
     * [sellerCursor] 用于多货轮询（上次卖家之后的下标）。
     * [skipBuyers] 本轮硬失败买家（如交易密码过期），不再配对。
     */
    fun pickPair(
        slots: List<Slot>,
        targetBuys: Int,
        sellerCursor: Int = 0,
        skipBuyers: Set<String> = emptySet(),
    ): PairPick? {
        if (slots.size < 2 || targetBuys < 1) return null
        val n = slots.size
        val start = ((sellerCursor % n) + n) % n
        for (i in 0 until n) {
            val si = (start + i) % n
            val seller = slots[si]
            if (seller.holdCount <= 0) continue
            for (j in 1 until n) {
                val bi = (si + j) % n
                val buyer = slots[bi]
                if (buyer.buyCount >= targetBuys) continue
                if (buyer.phone == seller.phone) continue
                if (buyer.phone in skipBuyers) continue
                return PairPick(seller.phone, buyer.phone)
            }
        }
        return null
    }

    fun allBuyersDone(slots: List<Slot>, targetBuys: Int): Boolean =
        slots.isNotEmpty() && slots.all { it.buyCount >= targetBuys }

    /** 未满目标且未被跳过的买家是否还存在。 */
    fun hasEligibleBuyer(
        slots: List<Slot>,
        targetBuys: Int,
        skipBuyers: Set<String> = emptySet(),
    ): Boolean =
        slots.any { it.buyCount < targetBuys && it.phone !in skipBuyers }

    /**
     * 账号侧硬失败（支付/寄售/交易密码或原生交易错误）：应立刻停任务，引导用户改号池密码。
     */
    fun isAccountBlocker(message: String?): Boolean {
        val m = message.orEmpty()
        if (m.isBlank()) return false
        return m.contains("交易密码过期") ||
            m.contains("C00003") ||
            m.contains("支付密码") ||
            m.contains("交易密码") ||
            m.contains("寄售密码") ||
            m.contains("密码错误") ||
            m.contains("密码不正确") ||
            m.contains("密码过期") ||
            m.contains("密码失效")
    }

    /** HTTP 429 / 业务过密文案：拉长步间间隔，勿当账号异常停机。 */
    fun isRateLimited(message: String?): Boolean {
        val m = message.orEmpty()
        if (m.isBlank()) return false
        return m.contains("429") ||
            m.contains("过于频繁") ||
            m.contains("请稍后再试") ||
            m.contains("请求过密") ||
            m.contains("列表过密")
    }

    /** 汇付连付拒单（余额够也会出）：冷却重试，不当永久账号异常。 */
    fun isPayCoolDown(message: String?): Boolean {
        val m = message.orEmpty()
        if (m.isBlank()) return false
        return m.contains("A40220") ||
            m.contains("C00097") ||
            m.contains("C00096") ||
            m.contains("并发") ||
            m.contains("系统繁忙") ||
            (m.contains("支付失败") && m.contains("A40"))
    }

    /** 兼容旧名。 */
    fun isPermanentBuyerFail(message: String?): Boolean = isAccountBlocker(message)

    /** 密码/支付类问题归买家；寄售类归卖家。 */
    fun issuePhone(message: String?, sellerPhone: String, buyerPhone: String): String {
        val m = message.orEmpty()
        return if (m.contains("寄售")) sellerPhone else buyerPhone
    }

    fun validateAccountCount(n: Int): String? = when {
        n < 2 -> "至少需要 2 个已登录账号"
        n > MAX_ACCOUNTS -> "本功能最多 ${MAX_ACCOUNTS} 个号"
        else -> null
    }

    fun validateReady(
        accounts: List<IboxAccount>,
        gid: Long,
        price: Double,
        targetBuys: Int,
    ): String? {
        validateAccountCount(accounts.size)?.let { return it }
        if (gid <= 0) return "请先搜索选择藏品"
        if (!(price > 0)) return "请填写求购价格"
        if (targetBuys < 1) return "请填写每号买入次数"
        for (a in accounts) {
            val phone = a.phone.ifBlank { "uid${a.uid}" }
            if (a.payPassword.isBlank()) return "$phone 未设置支付密码"
            if (a.consignPassword.isBlank()) return "$phone 未设置寄售密码"
            if (a.token.isBlank()) return "$phone 缺少 Token"
        }
        return null
    }
}
