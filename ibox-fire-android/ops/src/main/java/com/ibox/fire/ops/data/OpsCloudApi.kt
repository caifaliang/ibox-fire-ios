package com.ibox.fire.ops.data

import org.json.JSONArray
import org.json.JSONObject

/** 云端账号池 / 机器人状态 / 二维码。多入口故障切换。 */
class OpsCloudApi(
    private val opsSecret: String,
) {
    private fun auth(): Map<String, String> =
        mapOf("X-Ops-Secret" to opsSecret.trim())

    fun pull(): Result<List<OpsAccount>> = runCatching {
        if (opsSecret.isBlank()) error("未配置 Ops Secret")
        val text = OpsHttp.getText("/api/ops/accounts", auth())
        val o = JSONObject(text.ifBlank { "{}" })
        val arr = o.optJSONArray("accounts") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                val a = arr.getJSONObject(i)
                val token = a.optString("token").trim()
                if (token.isBlank()) continue
                val plat = a.optString("platform_id")
                    .ifBlank { a.optString("platformId") }
                    .ifBlank { OpsPlatform.IBOX.id }
                add(
                    OpsAccount(
                        id = a.optString("id"),
                        phone = a.optString("phone"),
                        uid = a.optLong("uid"),
                        token = token,
                        note = a.optString("note"),
                        qq = a.optString("qq"),
                        source = a.optString("source", "qq"),
                        platformId = OpsPlatform.fromId(plat).id,
                        updatedAt = (a.optDouble("updated_at", 0.0) * 1000).toLong()
                            .takeIf { it > 0 } ?: System.currentTimeMillis(),
                    )
                )
            }
        }
    }

    fun push(accounts: List<OpsAccount>): Result<Int> = runCatching {
        if (opsSecret.isBlank()) error("未配置 Ops Secret")
        val arr = JSONArray()
        for (a in accounts) {
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("phone", a.phone)
                    .put("uid", a.uid)
                    .put("token", a.token)
                    .put("note", a.note)
                    .put("qq", a.qq)
                    .put("source", a.source)
                    .put("platform_id", a.platformId.ifBlank { OpsPlatform.IBOX.id })
                    .put("platformId", a.platformId.ifBlank { OpsPlatform.IBOX.id })
            )
        }
        val body = JSONObject().put("accounts", arr).toString()
        val text = OpsHttp.postJson("/api/ops/accounts/sync", body, auth())
        JSONObject(text.ifBlank { "{}" }).optInt("count", accounts.size)
    }

    data class BotStatus(
        val online: Boolean,
        val agentAlive: Boolean,
        val detail: String,
        val host: String,
        val wakeStatus: String,
        val wakeMessage: String,
        val needQr: Boolean = false,
        /** 服务端 `/api/ops/bot/status` 的 `summary`；优先展示。 */
        val serverSummary: String = "",
    ) {
        val summary: String
            get() = serverSummary.ifBlank {
                buildString {
                    append(
                        if (online) "机器人在线"
                        else if (agentAlive) "看门狗在线·QQ离线"
                        else "看门狗离线",
                    )
                    if (host.isNotBlank()) append(" · $host")
                    if (wakeStatus.isNotBlank() && wakeStatus != "ok") {
                        append(" · 唤醒:$wakeStatus")
                    }
                    if (wakeMessage.isNotBlank()) append(" · $wakeMessage")
                    else if (detail.isNotBlank() && !online) append(" · $detail")
                }
            }
    }

    fun botStatus(): Result<BotStatus> = runCatching {
        if (opsSecret.isBlank()) error("未配置 Ops Secret")
        val text = OpsHttp.getText("/api/ops/bot/status", auth())
        parseBot(JSONObject(text.ifBlank { "{}" }))
    }

    fun botWake(): Result<BotStatus> = runCatching {
        if (opsSecret.isBlank()) error("未配置 Ops Secret")
        val text = OpsHttp.postJson("/api/ops/bot/wake", "{}", auth())
        parseBot(JSONObject(text.ifBlank { "{}" }))
    }

    data class JobNotifyRow(
        val qq: String,
        val phone: String = "",
        val uid: Long = 0L,
        val got: Int = 0,
        val ok: Boolean = got > 0,
    )

    fun jobNotify(
        jobId: String,
        kind: String,
        itemName: String,
        results: List<JobNotifyRow>,
    ): Result<Int> = runCatching {
        if (opsSecret.isBlank()) error("未配置 Ops Secret")
        if (results.isEmpty()) return@runCatching 0
        val arr = JSONArray()
        for (r in results) {
            val qq = r.qq.trim()
            if (qq.isBlank()) continue
            arr.put(
                JSONObject()
                    .put("qq", qq)
                    .put("phone", r.phone)
                    .put("uid", r.uid)
                    .put("got", r.got)
                    .put("ok", r.ok)
            )
        }
        if (arr.length() == 0) return@runCatching 0
        val body = JSONObject()
            .put("job_id", jobId)
            .put("kind", kind)
            .put("item_name", itemName)
            .put("finished_at", System.currentTimeMillis() / 1000.0)
            .put("results", arr)
            .toString()
        val text = OpsHttp.postJson("/api/ops/job-notify", body, auth())
        JSONObject(text.ifBlank { "{}" }).optInt("enqueued", arr.length())
    }

    fun botQrPng(): Result<ByteArray> = runCatching {
        if (opsSecret.isBlank()) error("未配置 Ops Secret")
        try {
            val bytes = OpsHttp.get("/api/ops/bot/qr", auth())
            if (bytes.size >= 64) return@runCatching bytes
        } catch (_: Exception) {
            // public png fallback
        }
        val bytes = OpsHttp.get("/ops-napcat-qr.png?t=${System.currentTimeMillis()}")
        if (bytes.size < 64) error("二维码为空（请先点一键上线）")
        bytes
    }

    fun friendlyNetError(e: Throwable): String {
        val m = (e.message ?: e.javaClass.simpleName).lowercase()
        return when {
            "unexpected end of stream" in m || "connection closed" in m ||
                "connection reset" in m || "empty response" in m || "closed" in m ->
                "当前 WiFi 被代理干扰。请打开手机流量后点「显示登录二维码」"
            "timeout" in m || "timed out" in m ->
                "网络超时。请打开手机流量后重试「显示登录二维码」"
            "failed to connect" in m || "unable to resolve" in m || "unknownhost" in m ->
                "连不上服务器。请打开手机流量后重试"
            else -> "拉码失败：请打开手机流量后点「显示登录二维码」"
        }
    }

    private fun parseBot(o: JSONObject): BotStatus {
        val wake = o.optJSONObject("wake")
        return BotStatus(
            online = o.optBoolean("online"),
            agentAlive = o.optBoolean("agent_alive"),
            detail = o.optString("detail"),
            host = o.optString("host"),
            wakeStatus = wake?.optString("status").orEmpty(),
            wakeMessage = wake?.optString("message").orEmpty(),
            needQr = o.optBoolean("need_qr") || wake?.optString("status") == "need_qr",
            serverSummary = o.optString("summary"),
        )
    }
}
