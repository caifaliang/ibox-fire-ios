package com.ibox.fire.fire

import android.net.Uri
import android.util.Base64
import com.ibox.fire.proxy.ProxyPool
import com.ibox.fire.util.JwtUtil
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** 汇付 HFPWALLET 自动支付（对齐 backend event_api._do_pay）。 */
class HfpayPayer(iboxToken: String, proxyLine: String? = null) {
    companion object {
        /** 仅拉收银台链接，不预热汇付会话。preferPurchase 时先 type=1。 */
        fun cashiersLink(ibox: IboxClient, orderId: String, preferPurchase: Boolean = false): String {
            val oid = orderId.trim()
            if (oid.isBlank()) return ""
            val order = if (preferPurchase) listOf(1, 0) else listOf(0, 1)
            for (init in order) {
                val path = "/payment-service/cashiers/gain?orderUUId=$oid&paymentInitiatorType=$init"
                val link = runCatching {
                    val data = ibox.get(path).optJSONObject("data") ?: return@runCatching ""
                    sequenceOf("link", "url", "payUrl", "pay_url", "cashierUrl", "cashier_url")
                        .map { data.optString(it).trim() }
                        .firstOrNull { it.startsWith("http") }
                        .orEmpty()
                }.getOrDefault("")
                if (link.isNotBlank()) return link
            }
            return ""
        }
    }
    private val hfpayBase = "https://hfpay.cloudpnr.com"
    private val ua = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X) AppleWebKit/605.1.15"
    private val rawToken = JwtUtil.normalize(iboxToken)
    private val deviceId = UUID.randomUUID().toString()
    private val jsonType = "application/json".toMediaType()
    private val http: OkHttpClient

    init {
        val b = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .hostnameVerifier { _, _ -> true }
        val px = proxyLine?.trim().orEmpty()
        if (px.isNotBlank()) {
            val p = ProxyPool.parseHttpProxy(px)
            if (p != null) {
                b.proxy(p)
                val cred = ProxyPool.proxyAuth(px)
                if (cred != null) {
                    b.proxyAuthenticator(object : Authenticator {
                        override fun authenticate(route: Route?, response: Response): Request? {
                            if (response.request.header("Proxy-Authorization") != null) return null
                            return response.request.newBuilder()
                                .header("Proxy-Authorization", Credentials.basic(cred.first, cred.second))
                                .build()
                        }
                    })
                }
            }
        }
        http = b.build()
        warmSession()
    }

    private fun warmSession() {
        runCatching {
            val req = Request.Builder()
                .url("$hfpayBase/h5/")
                .get()
                .header("User-Agent", ua)
                .header("Cookie", cookieHeader())
                .build()
            http.newCall(req).execute().close()
        }
    }

    private fun cookieHeader() = "token=$rawToken; deviceId=$deviceId"

    fun fetchPayUuid(ibox: IboxClient, orderId: String, preferPurchase: Boolean = false): String {
        val link = fetchPayLink(ibox, orderId, preferPurchase)
        if (link.isBlank()) return ""
        return Uri.parse(link).getQueryParameter("uuid").orEmpty()
    }

    /** 收银台完整支付页链接（未开自动支付时给用户点开）。 */
    fun fetchPayLink(ibox: IboxClient, orderId: String, preferPurchase: Boolean = false): String =
        cashiersLink(ibox, orderId, preferPurchase)

    fun pay(
        ibox: IboxClient,
        orderId: String,
        payPassword: String,
        preferPurchase: Boolean = false,
    ): PayOutcome {
        val pwd = payPassword.trim()
        val t0 = System.currentTimeMillis()
        var lastErr = ""
        repeat(3) { attempt ->
            try {
                val uuid = fetchPayUuid(ibox, orderId, preferPurchase)
                if (uuid.isBlank()) return PayOutcome(false, "收银台无支付链接", passwordError = false)
                if (uuid.length < 25) return PayOutcome(false, "支付uuid异常", passwordError = false)

                transVerify(uuid)
                val encPwd = HfpayCrypto.encryptPassword(pwd, uuid)
                val (body, cv) = HfpayCrypto.makeBalancePayBody(encPwd, uuid)
                val mer = uuid.substring(9, 25.coerceAtMost(uuid.length))
                val pageUrl = "$hfpayBase/h5/pages/cashier/index?uuid=$uuid"

                val req = Request.Builder()
                    .url("$hfpayBase/api/hfpwalleth5/balancepay")
                    .post(body.toString().toRequestBody(jsonType))
                    .header("Content-Type", "application/json")
                    .header("uuid", uuid)
                    .header("mer_cust_id", mer)
                    .header("hide_head", "0")
                    .header("Origin", hfpayBase)
                    .header("Referer", pageUrl)
                    .header("User-Agent", ua)
                    .header("Connection", "keep-alive")
                    .header("check_value", cv)
                    .header("Cookie", cookieHeader())
                    .build()

                http.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    val payResp = runCatching { JSONObject(text) }.getOrElse {
                        return PayOutcome(false, "支付响应异常", passwordError = false)
                    }
                    val code = payResp.optString("resp_code", "?")
                    val msg = payResp.optString("resp_msg").ifBlank { payResp.optString("resp_desc") }
                    val ms = System.currentTimeMillis() - t0
                    if (code == "C00000" || payResp.optString("trans_stat") == "S") {
                        return PayOutcome(true, "${ms}ms", passwordError = false)
                    }
                    val err = "$code ${msg.take(60)}"
                    if (msg.contains("密码")) {
                        return PayOutcome(false, err, passwordError = true)
                    }
                    lastErr = err
                    // A40220 等连付拒单：立刻返回，由环刷拉长冷却
                    if (code == "A40220" || code.startsWith("A40") || code == "C00097" || code == "C00096" ||
                        msg.contains("余额") || msg.contains("不足") || code == "C00115"
                    ) {
                        return PayOutcome(false, err, passwordError = false)
                    }
                }
            } catch (e: Exception) {
                lastErr = e.message?.take(80) ?: "支付异常"
            }
            if (attempt < 2) Thread.sleep(400)
        }
        return PayOutcome(false, lastErr.ifBlank { "支付失败" }, passwordError = lastErr.contains("密码"))
    }

    private fun transVerify(uuid: String) {
        val devJson = """{"devType":"2","devSysType":"H5","mobileFlag":"Y"}"""
        val tvBody = JSONObject()
            .put("dev_info_json", devJson)
            .put("trans_type", "30")
        val tvCv = HfpayCrypto.hmacSha256("dev_info_json=$devJson&trans_type=30", "chinapnr")
        val mer = uuid.substring(9, 25.coerceAtMost(uuid.length))
        val pageUrl = "$hfpayBase/h5/pages/cashier/index?uuid=$uuid"
        runCatching {
            val req = Request.Builder()
                .url("$hfpayBase/api/hfpwalleth5/transverifyquery")
                .post(tvBody.toString().toRequestBody(jsonType))
                .header("Content-Type", "application/json")
                .header("uuid", uuid)
                .header("mer_cust_id", mer)
                .header("hide_head", "0")
                .header("Origin", hfpayBase)
                .header("Referer", pageUrl)
                .header("User-Agent", ua)
                .header("check_value", tvCv)
                .header("Cookie", cookieHeader())
                .build()
            http.newCall(req).execute().close()
        }
    }
}

data class PayOutcome(val ok: Boolean, val detail: String, val passwordError: Boolean)

object HfpayCrypto {
    /** 对齐 backend `_encrypt_pwd`：3DES-CBC，key=uuid[:24]，iv=chinapnr，仅手动 PKCS7（勿再开 Cipher 自动填充）。 */
    fun encryptPassword(pwd: String, payUuid: String): String {
        val keyBytes = payUuid.toByteArray(Charsets.UTF_8).copyOf(24)
        val iv = "chinapnr".toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("DESede/CBC/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "DESede"), IvParameterSpec(iv))
        val raw = pwd.toByteArray(Charsets.UTF_8)
        val padLen = 8 - raw.size % 8
        val padded = raw + ByteArray(padLen) { padLen.toByte() }
        return Base64.encodeToString(cipher.doFinal(padded), Base64.NO_WRAP)
    }

    fun makeBalancePayBody(encPwd: String, randomFactor: String): Pair<JSONObject, String> {
        val devInfo = """{"devType":"2","devSysType":"H5","mobileFlag":"Y"}"""
        val sorted = sortedMapOf(
            "dev_info_json" to devInfo,
            "password" to encPwd,
            "random_factor" to randomFactor,
        )
        val signStr = sorted.keys.joinToString("&") { "$it=${sorted[it]}" }
        val body = JSONObject()
        sorted.forEach { (k, v) -> body.put(k, v) }
        return body to hmacSha256(signStr, "chinapnr")
    }

    fun hmacSha256(data: String, key: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
