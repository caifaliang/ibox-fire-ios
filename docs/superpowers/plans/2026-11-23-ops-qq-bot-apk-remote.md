# Ops QQ Bot APK Remote Wake/Alert Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Keep NapCat session on PC/cloud while making Ops APK reliably detect QQ-bot offline (system notification + in-app banner) and harden one-click wake (120s timeout, agent QR upload, one auto-retry).

**Architecture:** Backend `ops_accounts` bot runtime remains the source of truth. Windows `watchdog.ps1` heartbeats every 20–30s, claims wake jobs, uploads QR via `POST /api/ops/bot/agent/qr`, and reports results. Ops APK adds `OpsBotWatchService` for 45s polling + offline alerts, a top status banner with 5s refresh while open, and wake polling with one retry. Prefer agent QuickLogin (`OPS_USE_CLOUD_NAPCAT=0`).

**Tech Stack:** FastAPI/Python, Redis+JSON runtime, PowerShell watchdog, Kotlin Compose Ops APK, Android foreground service + notifications.

**Spec:** `docs/superpowers/specs/2026-11-23-ops-qq-bot-apk-remote-design.md`

---

## File map

| File | Responsibility |
|------|----------------|
| `backend/api/ops_accounts.py` | TTL constants, `summary`, QR store/upload, wake timeout 120s |
| `backend/tests/test_ops_bot_runtime.py` | Pure unit tests for public status / timeout / summary |
| `qq_bot/watchdog.ps1` | Faster heartbeat, QR upload after need_qr |
| `ibox-fire-android/ops/.../OpsCloudApi.kt` | Parse `summary`; optional future fields |
| `ibox-fire-android/ops/.../OpsViewModel.kt` | Banner state, 5s poll, wake retry, watch service control |
| `ibox-fire-android/ops/.../OpsBotWatchService.kt` | 45s poll + offline notification |
| `ibox-fire-android/ops/.../MainActivity.kt` | Handle `open_tab=bot` → `setTab(0)` |
| `ibox-fire-android/ops/.../ui/OpsScreens.kt` | Top banner strip |
| `ibox-fire-android/ops/.../AndroidManifest.xml` | Register watch service |

---

### Task 1: Backend — tighten wake TTL + agent_alive + summary helper

**Files:**
- Modify: `backend/api/ops_accounts.py` (constants near lines 32–33; `_bot_public`)
- Create: `backend/tests/test_ops_bot_runtime.py`

- [ ] **Step 1: Write the failing test**

Create `backend/tests/test_ops_bot_runtime.py`:

```python
"""ops bot runtime: timeout + summary helpers."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from api import ops_accounts as oa


def test_wake_ttl_is_120():
    assert oa._WAKE_TTL_S == 120.0


def test_agent_stale_is_90():
    assert oa._AGENT_STALE_S == 90.0


def test_bot_summary_online():
    s = oa._bot_summary(
        {
            "online": True,
            "agent_alive": True,
            "host": "PC1",
            "detail": "healthy",
            "wake": {"status": "ok", "message": "done"},
        }
    )
    assert "在线" in s
    assert "PC1" in s


def test_bot_summary_agent_dead():
    s = oa._bot_summary(
        {
            "online": False,
            "agent_alive": False,
            "host": "",
            "detail": "no heartbeat",
            "wake": None,
        }
    )
    assert "看门狗" in s or "agent" in s.lower()


def test_bot_public_marks_timeout(monkeypatch, tmp_path):
    monkeypatch.setattr(oa, "_BOT_FILE", str(tmp_path / "bot_runtime.json"))
    monkeypatch.setattr(oa, "_redis", lambda: None)
    now = time.time()
    state = {
        "online": False,
        "detail": "x",
        "agent_seen_at": now,
        "host": "h",
        "wake": {
            "id": "w1",
            "requested_at": now - 121,
            "status": "running",
            "message": "…",
            "finished_at": None,
        },
    }
    oa._bot_save(state)
    pub = oa._bot_public(oa._bot_load())
    assert pub["wake"]["status"] == "timeout"
    assert "summary" in pub
```

- [ ] **Step 2: Run test to verify it fails**

Run:

```bash
cd "E:/Camera_debug/Camera ISP/ibox-analytics/backend"
python -m pytest tests/test_ops_bot_runtime.py -v
```

Expected: FAIL (constants still 120/600 or missing `_bot_summary` / `summary` key).

- [ ] **Step 3: Minimal implementation**

In `backend/api/ops_accounts.py`:

1. Change constants:

```python
_AGENT_STALE_S = 90.0
_WAKE_TTL_S = 120.0
```

2. Add helper before `_bot_public`:

```python
def _bot_summary(pub_like: Dict[str, Any]) -> str:
    online = bool(pub_like.get("online"))
    agent_alive = bool(pub_like.get("agent_alive"))
    host = (pub_like.get("host") or "").strip()
    detail = (pub_like.get("detail") or "").strip()
    wake = pub_like.get("wake") if isinstance(pub_like.get("wake"), dict) else None
    wake_status = (wake or {}).get("status") or ""
    wake_message = ((wake or {}).get("message") or "").strip()
    parts: List[str] = []
    if online:
        parts.append("机器人在线")
    elif agent_alive:
        parts.append("看门狗在线·QQ离线")
    else:
        parts.append("看门狗离线")
    if host:
        parts.append(host)
    if wake_status and wake_status not in ("ok",):
        parts.append(f"唤醒:{wake_status}")
    if wake_message and wake_status in ("fail", "timeout", "need_qr", "running", "pending"):
        parts.append(wake_message[:80])
    elif detail and not online:
        parts.append(detail[:80])
    return " · ".join(parts)
```

3. In `_bot_public`, after building the dict, include:

```python
    pub = {
        "online": bool(state.get("online")) and agent_alive,
        "agent_alive": agent_alive,
        "detail": (state.get("detail") or "").strip(),
        "host": (state.get("host") or "").strip(),
        "agent_seen_at": seen,
        "wake": wake,
        "need_qr": bool(need_qr or wake_status == "need_qr"),
        "qr_url": "/api/ops/bot/qr",
    }
    # Prefer real agent heartbeat; do not treat cloud-only probe as forever-alive when flag off.
    pub["summary"] = _bot_summary(pub)
    return pub
```

Keep existing timeout branch but message:

```python
"message": "唤醒超时（120s，agent 未完成或云端未上线）",
```

- [ ] **Step 4: Run tests to verify they pass**

```bash
cd "E:/Camera_debug/Camera ISP/ibox-analytics/backend"
python -m pytest tests/test_ops_bot_runtime.py -v
```

Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add backend/api/ops_accounts.py backend/tests/test_ops_bot_runtime.py
git commit -m "fix(ops-bot): 120s wake TTL, 90s agent stale, status summary"
```

---

### Task 2: Backend — agent QR upload + GET /bot/qr prefers uploaded

**Files:**
- Modify: `backend/api/ops_accounts.py`
- Modify: `backend/tests/test_ops_bot_runtime.py`

- [ ] **Step 1: Write failing tests for QR path helpers**

Append to `backend/tests/test_ops_bot_runtime.py`:

```python
def test_qr_store_roundtrip(monkeypatch, tmp_path):
    monkeypatch.setattr(oa, "_DIR", str(tmp_path))
    monkeypatch.setattr(oa, "_BOT_QR_FILE", str(tmp_path / "agent_qr.png"))
    png = b"\x89PNG\r\n\x1a\n" + b"0" * 80
    path = oa._store_agent_qr(png)
    assert os.path.isfile(path)
    assert oa._load_agent_qr_bytes() == png


def test_qr_reject_small(monkeypatch, tmp_path):
    monkeypatch.setattr(oa, "_DIR", str(tmp_path))
    monkeypatch.setattr(oa, "_BOT_QR_FILE", str(tmp_path / "agent_qr.png"))
    try:
        oa._store_agent_qr(b"tiny")
        assert False, "expected ValueError"
    except ValueError:
        pass
```

- [ ] **Step 2: Run tests — expect FAIL**

```bash
python -m pytest tests/test_ops_bot_runtime.py::test_qr_store_roundtrip tests/test_ops_bot_runtime.py::test_qr_reject_small -v
```

Expected: FAIL (missing helpers).

- [ ] **Step 3: Implement store + endpoint + bot_qr preference**

Near `_BOT_FILE` add:

```python
_BOT_QR_FILE = os.path.join(_DIR, "agent_qr.png")
```

Add:

```python
def _store_agent_qr(data: bytes) -> str:
    if not data or len(data) < 64:
        raise ValueError("qr too small")
    tmp = _BOT_QR_FILE + ".tmp"
    with open(tmp, "wb") as f:
        f.write(data)
    os.replace(tmp, _BOT_QR_FILE)
    return _BOT_QR_FILE


def _load_agent_qr_bytes() -> Optional[bytes]:
    try:
        if not os.path.isfile(_BOT_QR_FILE):
            return None
        with open(_BOT_QR_FILE, "rb") as f:
            data = f.read()
        return data if len(data) >= 64 else None
    except Exception:
        return None
```

Add endpoint (after `bot_agent_result`):

```python
@router.post("/bot/agent/qr")
async def bot_agent_qr(
    request: Request,
    x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret"),
):
    """本机 agent 上传最新登录二维码 PNG。"""
    from fastapi import Request  # or top-level import
    _require_ops(x_ops_secret)
    data = await request.body()
    try:
        path = _store_agent_qr(data)
    except ValueError as e:
        raise HTTPException(400, detail=str(e))
    return {"ok": True, "bytes": len(data), "path": path}
```

Ensure `Request` is imported from `fastapi` at module top.

Update `bot_qr`:

```python
@router.get("/bot/qr")
def bot_qr(x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    _require_ops(x_ops_secret)
    uploaded = _load_agent_qr_bytes()
    if uploaded:
        return Response(
            content=uploaded,
            media_type="image/png",
            headers={"Cache-Control": "no-store", "X-Ops-Qr-Source": "agent"},
        )
    ok, info = _sync_napcat_qr()
    path = info if ok else os.path.join(_cloud_napcat_dir(), "qrcode.png")
    if not os.path.isfile(path) or os.path.getsize(path) < 64:
        raise HTTPException(status_code=404, detail=f"二维码暂不可用: {info if not ok else 'empty'}")
    with open(path, "rb") as f:
        data = f.read()
    return Response(
        content=data,
        media_type="image/png",
        headers={"Cache-Control": "no-store", "X-Ops-Qr-Synced": "1" if ok else "0", "X-Ops-Qr-Source": "cloud"},
    )
```

- [ ] **Step 4: Run tests — expect PASS**

```bash
python -m pytest tests/test_ops_bot_runtime.py -v
```

- [ ] **Step 5: Commit**

```bash
git add backend/api/ops_accounts.py backend/tests/test_ops_bot_runtime.py
git commit -m "feat(ops-bot): agent QR upload endpoint for APK pull"
```

---

### Task 3: Windows watchdog — 25s heartbeat + upload QR on need_qr

**Files:**
- Modify: `qq_bot/watchdog.ps1`

- [ ] **Step 1: Change default IntervalSec to 25**

At `param(` block:

```powershell
param(
  [int]$IntervalSec = 25,
  [int]$CooldownSec = 180
)
```

- [ ] **Step 2: Add Upload-AgentQr function**

After `Complete-WakeClaim` definition, add:

```powershell
function Upload-AgentQr {
  $qr = Join-Path $BotDir "qrcode.png"
  if (-not (Test-Path -LiteralPath $qr)) {
    Log "qr upload skip: missing qrcode.png"
    return $false
  }
  $len = (Get-Item -LiteralPath $qr).Length
  if ($len -lt 64) {
    Log "qr upload skip: too small"
    return $false
  }
  try {
    $cfg = Get-OpsConfig
    $base = ([string]$cfg.api_base).TrimEnd('/')
    $secret = [string]$cfg.bot_secret
    $bytes = [System.IO.File]::ReadAllBytes($qr)
    $url = "$base/api/ops/bot/agent/qr"
    Invoke-RestMethod -Uri $url -Method Post -Headers @{
      "X-Ops-Secret" = $secret
      "Content-Type" = "application/octet-stream"
      "User-Agent"   = "ibox-qq-watchdog"
    } -Body $bytes -TimeoutSec 25 | Out-Null
    Log ("qr uploaded bytes={0}" -f $bytes.Length)
    return $true
  } catch {
    Log ("qr upload fail: {0}" -f $_.Exception.Message)
    return $false
  }
}
```

- [ ] **Step 3: Call upload before reporting need_qr**

In `Complete-WakeClaim`, when `$status` becomes `need_qr` (both branches), call `Upload-AgentQr` before `Invoke-OpsJson` result:

```powershell
  if ($status -eq "need_qr") {
    [void](Upload-AgentQr)
  }
```

Also after local self-heal when still offline, if `qrcode.png` exists, upload once before heartbeat.

- [ ] **Step 4: Manual smoke on Windows bot host**

1. Restart watchdog: `powershell -NoProfile -ExecutionPolicy Bypass -File qq_bot\watchdog.ps1`
2. Confirm log shows interval 25s and heartbeats.
3. Force need_qr path (or place a valid PNG as `qq_bot\qrcode.png`) and confirm log `qr uploaded bytes=…`.
4. `GET https://ai.iboxai.top/api/ops/bot/qr` with Ops secret returns PNG (after deploy of Task 2).

- [ ] **Step 5: Commit**

```bash
git add qq_bot/watchdog.ps1
git commit -m "fix(qq-bot): faster watchdog heartbeat and agent QR upload"
```

---

### Task 4: Ops APK — parse server summary + wake one auto-retry

**Files:**
- Modify: `ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/data/OpsCloudApi.kt`
- Modify: `ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/OpsViewModel.kt`

- [ ] **Step 1: Extend BotStatus with serverSummary**

In `OpsCloudApi.BotStatus` add field `serverSummary: String = ""` and in `parseBot`:

```kotlin
serverSummary = o.optString("summary"),
```

Update `summary` getter to prefer server:

```kotlin
val summary: String
    get() = serverSummary.ifBlank {
        buildString {
            append(if (online) "机器人在线" else if (agentAlive) "看门狗在线·QQ离线" else "看门狗离线")
            // ... keep existing fallback formatting ...
        }
    }
```

- [ ] **Step 2: Refactor wakeBot to retry once**

Replace the end of `wakeBot()` success path so after first poll loop ends without `ok`, if last status was `timeout`/`fail` (not `need_qr`), call `api.botWake()` again and poll another 24×5s. Pseudocode:

```kotlin
suspend fun pollWake(api: OpsCloudApi): String {
    repeat(24) {
        delay(5_000)
        val s = withContext(Dispatchers.IO) { api.botStatus() }.getOrNull() ?: return@repeat
        // update UI + QR as today
        val ws = s.wakeStatus
        if (ws in listOf("ok", "fail", "need_qr", "timeout")) return ws
    }
    return "timeout"
}

fun wakeBot() {
    // ... existing guards ...
    viewModelScope.launch {
        // set busy...
        if (!agentHintOk()) { /* optional early banner via status */ }
        var ws = doWakeAndPoll()
        if (ws in listOf("timeout", "fail")) {
            _state.update { it.copy(botStatusText = "首次唤醒失败($ws)，自动重试…") }
            ws = doWakeAndPoll()
        }
        // finalize messages as today for ok/need_qr/timeout/fail
    }
}
```

Keep existing QR pull behavior inside the poll helper. Do **not** auto-retry when result is `need_qr`.

If `agentAlive == false` after status, set banner/status text to include「本机看门狗离线，唤醒可能失败」before/while waking.

- [ ] **Step 3: Build ops debug APK**

```bash
cd "E:/Camera_debug/Camera ISP/ibox-analytics/ibox-fire-android"
.\gradlew.bat :ops:assembleDebug
```

Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/data/OpsCloudApi.kt ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/OpsViewModel.kt
git commit -m "feat(ops-apk): prefer server bot summary and wake auto-retry once"
```

---

### Task 5: Ops APK — in-app banner + 5s refresh while open

**Files:**
- Modify: `ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/OpsViewModel.kt` (`UiState` + collectors)
- Modify: `ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/ui/OpsScreens.kt` (`OpsApp` top area)

- [ ] **Step 1: Add banner fields to UiState**

```kotlin
val botBannerLevel: String = "hidden", // hidden|green|orange|yellow|red
val botBannerText: String = "",
val botUiPolling: Boolean = false,
```

Add mapper:

```kotlin
fun mapBotBanner(st: OpsCloudApi.BotStatus): Pair<String, String> {
    val level = when {
        st.online -> "green"
        st.wakeStatus in listOf("pending", "running") -> "orange"
        st.needQr || st.wakeStatus == "need_qr" -> "yellow"
        else -> "red"
    }
    return level to st.summary
}
```

- [ ] **Step 2: Start/stop 5s poll when Ops UI visible**

In `OpsViewModel`:

```kotlin
private var botUiJob: Job? = null

fun startBotUiPolling() {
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
```

Call `startBotUiPolling()` from `OpsApp` `DisposableEffect(Unit)` and `stopBotUiPolling()` onDispose. Also call `startBotWatchService()` when secret becomes non-blank (Task 6).

- [ ] **Step 3: Draw banner in OpsApp**

Near the top of the main scaffold content (above bottomBar content), when `botBannerLevel != "hidden"`:

```kotlin
val bg = when (s.botBannerLevel) {
    "red" -> Color(0xFFB91C1C)
    "orange" -> Color(0xFFC2410C)
    "yellow" -> Color(0xFFA16207)
    else -> Color(0xFF15803D)
}
Surface(color = bg, modifier = Modifier.fillMaxWidth()) {
    Text(
        text = s.botBannerText.ifBlank { "机器人状态异常" },
        color = Color.White,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall,
    )
}
```

- [ ] **Step 4: assembleDebug again**

```bash
.\gradlew.bat :ops:assembleDebug
```

- [ ] **Step 5: Commit**

```bash
git add ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/OpsViewModel.kt ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/ui/OpsScreens.kt
git commit -m "feat(ops-apk): bot status banner with 5s refresh while open"
```

---

### Task 6: Ops APK — OpsBotWatchService + notification + deep link

**Files:**
- Create: `ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/OpsBotWatchService.kt`
- Modify: `ibox-fire-android/ops/src/main/AndroidManifest.xml`
- Modify: `ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/MainActivity.kt`
- Modify: `ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/OpsViewModel.kt` (start/stop helpers + prefs for lastOnline)

- [ ] **Step 1: Create OpsBotWatchService**

```kotlin
package com.ibox.fire.ops

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.ibox.fire.ops.data.OpsCloudApi
import kotlinx.coroutines.*

class OpsBotWatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            job?.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val notif = buildOngoing("正在监控 QQ 机器人…")
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        if (job?.isActive != true) job = scope.launch { loop() }
        return START_STICKY
    }

    private suspend fun loop() {
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        while (isActive) {
            val secret = prefs.getString(KEY_SECRET, "").orEmpty()
            if (secret.isBlank()) {
                delay(45_000)
                continue
            }
            try {
                val st = OpsCloudApi(opsSecret = secret).botStatus().getOrNull()
                if (st != null) {
                    val prev = prefs.getBoolean(KEY_LAST_ONLINE, true)
                    val nowOnline = st.online
                    if (prev && !nowOnline) {
                        notifyOffline(st.summary)
                    }
                    prefs.edit().putBoolean(KEY_LAST_ONLINE, nowOnline).apply()
                    val nm = getSystemService(NotificationManager::class.java)
                    nm.notify(NOTIF_ID, buildOngoing(st.summary))
                }
            } catch (_: Exception) {
            }
            delay(45_000)
        }
    }

    private fun notifyOffline(summary: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CH_ALERT, "机器人掉线", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "bot")
        }
        val pi = PendingIntent.getActivity(
            this, 1, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle("QQ 机器人已离线")
            .setContentText(summary)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        nm.notify(ALERT_ID, n)
    }

    private fun buildOngoing(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CH_ONGOING, "机器人监控", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_TAB, "bot")
        }
        val pi = PendingIntent.getActivity(
            this, 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle("iBox接单台·机器人监控")
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.ibox.fire.ops.STOP_BOT_WATCH"
        const val EXTRA_OPEN_TAB = "open_tab"
        const val PREFS = "ops_bot_watch"
        const val KEY_SECRET = "ops_secret"
        const val KEY_LAST_ONLINE = "last_online"
        private const val CH_ONGOING = "ops_bot_watch"
        private const val CH_ALERT = "ops_bot_alert"
        private const val NOTIF_ID = 4202
        private const val ALERT_ID = 4203

        fun start(ctx: Context, secret: String) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_SECRET, secret).apply()
            val i = Intent(ctx, OpsBotWatchService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            val i = Intent(ctx, OpsBotWatchService::class.java).setAction(ACTION_STOP)
            ctx.startService(i)
        }
    }
}
```

- [ ] **Step 2: Manifest registration**

Inside `<application>` after `OpsFireService`:

```xml
        <service
            android:name=".OpsBotWatchService"
            android:exported="false"
            android:foregroundServiceType="dataSync" />
```

- [ ] **Step 3: MainActivity deep link**

```kotlin
override fun onCreate(savedInstanceState: Bundle?) {
    // ... existing edge-to-edge ...
    super.onCreate(savedInstanceState)
    handleOpenTab(intent)
    setContent { OpsApp(vm) }
}

override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleOpenTab(intent)
}

private fun handleOpenTab(intent: Intent?) {
    if (intent?.getStringExtra(OpsBotWatchService.EXTRA_OPEN_TAB) == "bot") {
        vm.setTab(0) // 账号页含机器人扫码区
    }
}
```

- [ ] **Step 4: Start/stop watch from ViewModel when secret set**

In `setOpsSecret` / after loading saved secret:

```kotlin
fun ensureBotWatchRunning() {
    val secret = _state.value.opsSecret
    val app = getApplication<Application>()
    if (secret.isBlank()) OpsBotWatchService.stop(app)
    else OpsBotWatchService.start(app, secret)
}
```

Call from `startBotUiPolling()` and when secret changes.

Request `POST_NOTIFICATIONS` at runtime on Android 13+ when starting the service (use existing Activity permission flow if any; otherwise `ActivityCompat.requestPermissions` from MainActivity once).

- [ ] **Step 5: assembleDebug + manual check**

```bash
.\gradlew.bat :ops:assembleDebug
```

On device: set Ops Secret → ongoing monitor notification appears; stop NapCat → within ~60s alert notification; tap opens 账号 tab.

- [ ] **Step 6: Commit**

```bash
git add ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/OpsBotWatchService.kt ibox-fire-android/ops/src/main/AndroidManifest.xml ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/MainActivity.kt ibox-fire-android/ops/src/main/java/com/ibox/fire/ops/OpsViewModel.kt
git commit -m "feat(ops-apk): foreground bot watch service with offline alerts"
```

---

### Task 7: Deploy + end-to-end acceptance

**Files:** none (ops/runbook)

- [ ] **Step 1: Deploy backend** to `ai.iboxai.top` (`ops_accounts.py`) and restart `ibox-backend`.

- [ ] **Step 2: On Windows bot host** set/confirm `OPS_USE_CLOUD_NAPCAT=0` is intended for agent-primary; restart `watchdog.ps1` (25s). Ensure `config.json` `api_base` + `bot_secret` match server.

- [ ] **Step 3: Install new Ops APK** and configure Ops Secret.

- [ ] **Step 4: Run acceptance checklist from spec**

1. Stop NapCat → ≤60s system notification; open app → red banner auto-refresh.
2. With healthy watchdog → one-click online ≤120s most times; failures show timeout/agent/need_qr text.
3. `need_qr` → QR appears; after scan → green/hidden banner; notify cooldown resets.
4. Stop watchdog → banner says 看门狗离线; wake does not spin forever.
5. Group chat commands still work when online.

- [ ] **Step 5: Commit any small follow-up fixes** found during acceptance (separate commits).

---

## Spec coverage self-check

| Spec requirement | Task |
|------------------|------|
| A system notification on online→offline | Task 6 |
| C in-app banner + 5s refresh | Task 5 |
| Wake 120s timeout | Task 1 |
| agent_alive ≤90s | Task 1 |
| Prefer Windows agent / flag | Task 7 + existing `_cloud_mode_ready` |
| Agent QR upload + GET prefer uploaded | Task 2–3 |
| APK wake auto-retry once | Task 4 |
| agent_alive=false banner warning | Task 4–5 |
| Deep link to bot UI | Task 6 |
| No session move / no FCM / no bot.py command changes | All tasks respect |

## Placeholder / consistency scan

- No TBD left.
- Constants: wake 120s, agent stale 90s, UI poll 5s, watch poll 45s, heartbeat 25s — consistent across tasks.
- Intent extra name: `open_tab=bot` → `setTab(0)` locked.
- Endpoint path: `/api/ops/bot/agent/qr` locked for watchdog + backend.
