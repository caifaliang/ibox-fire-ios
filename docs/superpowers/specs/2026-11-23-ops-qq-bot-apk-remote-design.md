# Ops QQ Bot APK Remote Control — Design

**Date:** 2026-11-23  
**Status:** Approved for implementation planning  
**Mode:** B — QQ/NapCat session stays on PC/cloud; Ops APK is remote wake + QR + offline alert UI

## Problem

运营版 QQ 机器人（NapCat + `qq_bot/bot.py`）容易掉线。运营 APK 已有「一键上线 / 拉二维码 / status」能力，但仍有：

1. 掉线后 APK「一键上线」常失败或超时，要回电脑再点。
3. 掉线后 APK 不提醒，发现太晚。

用户明确选择：**不把会话迁到手机**；要 **系统通知(A) + 打开时红条自动刷新(C)**；整体采用 **方案 2（APK 监控 + 唤醒链路加固）**。

## Goals

- 离线尽快被发现：系统通知 + 打开运营台时顶部状态条。
- 一键上线在本机 watchdog 正常时多数能在 120s 内恢复；失败原因可读。
- `need_qr` 时 APK 自动出码，扫码后自动刷到在线。
- 不改群聊业务指令集（`bot.py` 功能面保持）。

## Non-Goals

- 不在 APK 内嵌 NapCat / 不把 QQ 会话搬到手机。
- 不做微信推送 / FCM（APK 被杀后可能收不到通知，可接受）。
- 不改抢合/捡漏等交易引擎逻辑。

## Current Architecture (baseline)

```
Ops APK  --X-Ops-Secret-->  ai.iboxai.top /api/ops/bot/*
                                |
                +---------------+----------------+
                | cloud mode                     | agent mode
                v                                v
         Docker NapCat restart            Windows watchdog
         + systemctl ibox-qq-bot          heartbeat/claim/result
                                         QuickLogin + bot.py
```

Key existing pieces:

- Backend: `backend/api/ops_accounts.py` — `/bot/status`, `/bot/qr`, `/bot/wake`, `/bot/agent/heartbeat`, `/bot/agent/result`
- Windows: `qq_bot/watchdog.ps1`, `stable-start.ps1`, `wake-all.ps1`, NapCat OneBot `ws://127.0.0.1:3001`
- Ops APK: `OpsViewModel` bot helpers, `OpsScreens` QR/wake UI, `OpsCloudApi` bot clients
- `OpsFireService` is **抢合专用**前台服务，与 bot 巡检解耦

## Approach (chosen)

**方案 2：** APK 侧监控 + 服务端/agent 唤醒链路加固。主唤醒路径优先 **Windows agent QuickLogin**（`OPS_USE_CLOUD_NAPCAT=0` 时强制 agent）；云 Docker 重启为可选备选。

---

## Section 1 — Offline discovery (A + C)

### Foreground watcher

- New service: `OpsBotWatchService`（与 `OpsFireService` 分开）。
- When Ops Secret is configured: poll `GET /api/ops/bot/status` every **45s**.
- Transition **online → offline**: one high-importance system notification  
  - Title e.g. `QQ 机器人已离线`  
  - Body includes short `detail`/`summary`  
  - Tap → `MainActivity` with intent extra `open_tab=bot` (or existing bottom-bar index for 机器人/日志区 — implement against current `OpsScreens` tab ids).
- Cooldown: same offline episode notifies **once**; reset after back to online.
- Notification channel separate from 抢合 channel (e.g. `ops_bot_watch`, high importance).

### In-app banner (when Ops UI open)

- Top sticky status strip:
  - offline = red
  - waking = orange
  - need_qr = yellow
  - online = green or hidden
- While not online: poll status every **5s**; on `need_qr` auto-fetch QR PNG.
- Copy comes from API `summary` / `detail` only.

### Explicitly out of scope here

- No remote push when process is force-stopped.

---

## Section 2 — Wake path hardening (pain #1)

### Backend `/api/ops/bot/*`

1. **Wake mode**
   - `OPS_USE_CLOUD_NAPCAT=0` → **agent queue only** (`pending` → claim → `result`).
   - `=1` with cloud compose present → cloud restart allowed; agent heartbeats still required; public `online` must reflect real OneBot online.
2. **Timeout**
   - If wake stays `pending`/`running` longer than **120s** → mark `timeout` with reason (`agent_gone` / `cloud_no_online`).
3. **QR (explicit agent vs cloud)**
   - Cloud mode: keep `docker cp` into host path; `GET /bot/qr` serves that file.
   - Agent mode: watchdog **uploads** PNG via new `POST /api/ops/bot/agent/qr` (raw/body or multipart) after wake produces `qq_bot/qrcode.png`; server stores last QR on disk/redis; `GET /bot/qr` prefers uploaded bytes, else cloud sync.
   - Response: `Cache-Control: no-store`.
4. **Status fields for APK**
   - `online`, `agent_alive`, `wake.status`, `summary`, `need_qr`, `host`, `detail`
   - `agent_alive`: last heartbeat age ≤ **90s**

### Windows watchdog / agent

1. Heartbeat interval **20–30s** (tighter than ~45s).
2. On wake claim → immediately run `stable-start` / `wake-all` (keep anti-duplicate-launcher behavior).
3. Always report result: `ok` | `need_qr` | `fail`.
4. When status is `need_qr` (or local QR file fresher than 2 minutes): `POST /api/ops/bot/agent/qr` with PNG bytes, then report result.
5. Local offline + cooldown elapsed → one local self-heal and include `detail` in heartbeat.

### Ops APK wake UX

1. Tap wake → `POST /bot/wake` → poll status up to **120s**.
2. On `timeout`/`fail`: **auto-retry once**; then show actionable error.
3. On `need_qr`: fetch and show QR immediately; keep polling until online.
4. If `agent_alive=false`: banner warns「本机看门狗离线，唤醒可能失败」— do not fake progress.

---

## Section 3 — Change surface

| Layer | Touchpoints | Work |
|-------|-------------|------|
| Ops APK | `OpsBotWatchService` (new), Manifest, notification permission | 45s poll + offline notify |
| Ops APK | `OpsViewModel`, `OpsScreens` | Banner, 5s poll, wake 120s + 1 retry, auto QR |
| Ops APK | `OpsCloudApi` | Parse new status fields |
| Backend | `backend/api/ops_accounts.py` | 120s timeout, `agent_alive`/`summary`, agent-preferred wake, `POST /bot/agent/qr` |
| Windows | `qq_bot/watchdog.ps1` (+ `stable-start` if needed) | Faster heartbeat, claim→wake, upload QR, report result |

## Acceptance criteria

1. After NapCat is stopped: within **≤60s** Ops APK shows a system notification; opening the app shows red banner and auto-refresh.
2. With healthy local watchdog: APK one-click wake usually reaches online within **≤120s**; failures show clear copy (timeout / agent down / need QR).
3. On `need_qr`: APK shows QR automatically; after successful scan, banner turns green and notify cooldown resets.
4. When watchdog is stopped: banner says agent offline; wake does not spin forever pretending success.
5. Group chat / `bot.py` command behavior unchanged.

## Risks & mitigations

| Risk | Mitigation |
|------|------------|
| Android kills background watcher | Foreground service + sticky; document that force-stop disables alerts |
| Cloud wake still flaky | Prefer `OPS_USE_CLOUD_NAPCAT=0` + Windows QuickLogin as primary |
| Secret mismatch Ops vs bot | Keep existing shared `QQ_BOT_SECRET` / `OPS_SECRET` fallback; APK uses Ops Secret |
| QR stale cache | `no-store` + sync before serve |

## Rollout

1. Backend timeout + status fields (safe, backward compatible extras).
2. Watchdog heartbeat/claim improvements on Windows bot host.
3. Ops APK: banner + wake retry, then `OpsBotWatchService` notifications.
4. Verify against acceptance checklist on real device + PC NapCat.

## Open decisions (resolved in brainstorm)

- Session location: **PC/cloud** (not phone).
- Alerts: **system notification + in-app banner**.
- Approach: **方案 2**.
