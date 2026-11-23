"""接单运营账号池：APK 同步 + QQ 上号写入。

鉴权：Header X-Ops-Secret == env OPS_SECRET（或 QQ_BOT_SECRET 回退）。
存储：Redis + 本地 JSON 文件兜底。
"""
from __future__ import annotations

import json
import os
import threading
import time
import uuid
from typing import Any, Dict, List, Optional, Tuple

from fastapi import APIRouter, Header, HTTPException, Request
from fastapi.responses import Response
from pydantic import BaseModel, Field

router = APIRouter(prefix="/api/ops", tags=["ops"])

_DIR = "/opt/ibox/.ops_accounts"
try:
    os.makedirs(_DIR, exist_ok=True)
except Exception:
    _DIR = os.path.join(os.path.dirname(__file__), "..", "..", ".ops_accounts")
    os.makedirs(_DIR, exist_ok=True)

_POOL_FILE = os.path.join(_DIR, "pool.json")
_PENDING_FILE = os.path.join(_DIR, "qq_pending.json")
_BOT_FILE = os.path.join(_DIR, "bot_runtime.json")
_BOT_QR_FILE = os.path.join(_DIR, "agent_qr.png")
_BOT_QR_MAX_BYTES = 1_048_576
_BOT_QR_TTL_S = 600.0
_JOB_NOTIFY_FILE = os.path.join(_DIR, "job_notify.json")
_AGENT_STALE_S = 90.0
_WAKE_TTL_S = 120.0
_JOB_NOTIFY_REDIS = "ibox:ops_job_notify"
_KIND_LABEL = {
    "ibox_synth": "iBox抢合",
    "ibox_presale": "iBox抢购",
    "nb_synth": "NB抢合",
    "nb_presale": "NB抢购",
}


def _redis():
    try:
        import redis

        return redis.Redis(host="127.0.0.1", port=6379, db=0, socket_timeout=2, decode_responses=True)
    except Exception:
        return None


def _ops_secret_ok(secret: Optional[str]) -> bool:
    expect = (os.getenv("OPS_SECRET") or os.getenv("QQ_BOT_SECRET") or "").strip()
    if not expect:
        return False
    return bool(secret) and secret.strip() == expect


def _require_ops(x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    if not (os.getenv("OPS_SECRET") or os.getenv("QQ_BOT_SECRET") or "").strip():
        raise HTTPException(status_code=503, detail="服务端未配置 OPS_SECRET")
    if not _ops_secret_ok(x_ops_secret):
        raise HTTPException(status_code=401, detail="Ops 密钥无效")


def _load_pool() -> List[Dict[str, Any]]:
    r = _redis()
    if r is not None:
        try:
            raw = r.get("ibox:ops_account_pool")
            if raw:
                data = json.loads(raw)
                if isinstance(data, list):
                    return data
        except Exception:
            pass
    try:
        with open(_POOL_FILE, "r", encoding="utf-8") as f:
            data = json.load(f)
        if isinstance(data, list):
            return data
    except Exception:
        pass
    return []


def _save_pool(accounts: List[Dict[str, Any]]) -> None:
    raw = json.dumps(accounts, ensure_ascii=False)
    r = _redis()
    if r is not None:
        try:
            r.set("ibox:ops_account_pool", raw)
        except Exception:
            pass
    tmp = _POOL_FILE + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        f.write(raw)
    os.replace(tmp, _POOL_FILE)


def _norm_platform(pid: str) -> str:
    p = (pid or "").strip().lower()
    if p in ("newbee", "nb", "新蜂"):
        return "newbee"
    return "ibox"


def _upsert(pool: List[Dict[str, Any]], acc: Dict[str, Any]) -> List[Dict[str, Any]]:
    token = (acc.get("token") or "").strip()
    if not token:
        return pool
    uid = int(acc.get("uid") or 0)
    phone = (acc.get("phone") or "").strip()
    platform_id = _norm_platform(str(acc.get("platform_id") or acc.get("platformId") or "ibox"))
    purpose = (acc.get("purpose") or "").strip()
    aid = (acc.get("id") or "").strip() or str(uuid.uuid4())
    now = time.time()
    idx = -1
    for i, old in enumerate(pool):
        old_plat = _norm_platform(str(old.get("platform_id") or old.get("platformId") or "ibox"))
        if aid and old.get("id") == aid:
            idx = i
            break
        if (old.get("token") or "") == token:
            idx = i
            break
        # 同平台 + 同 uid / 同手机 才合并，避免 iBox/NB 互相覆盖
        if old_plat == platform_id and uid > 0 and int(old.get("uid") or 0) == uid:
            idx = i
            break
        if old_plat == platform_id and phone and (old.get("phone") or "") == phone:
            idx = i
            break
    row = {
        "id": pool[idx]["id"] if idx >= 0 else aid,
        "phone": phone or (pool[idx].get("phone") if idx >= 0 else ""),
        "uid": uid or (int(pool[idx].get("uid") or 0) if idx >= 0 else 0),
        "token": token,
        "note": (acc.get("note") or (pool[idx].get("note") if idx >= 0 else "") or "").strip(),
        "qq": (acc.get("qq") or (pool[idx].get("qq") if idx >= 0 else "") or "").strip(),
        "source": (acc.get("source") or (pool[idx].get("source") if idx >= 0 else "apk") or "apk"),
        "platform_id": platform_id,
        "purpose": purpose or ((pool[idx].get("purpose") if idx >= 0 else "") or ""),
        "updated_at": now,
    }
    if idx >= 0:
        pool[idx] = row
    else:
        pool.insert(0, row)
    return pool


class AccountIn(BaseModel):
    id: str = ""
    phone: str = ""
    uid: int = 0
    token: str
    note: str = ""
    qq: str = ""
    source: str = "apk"
    platform_id: str = "ibox"
    platformId: str = ""  # APK camelCase 兼容
    purpose: str = ""


class SyncBody(BaseModel):
    accounts: List[AccountIn] = Field(default_factory=list)


class QqSmsBody(BaseModel):
    qq: str
    phone: str
    device_id: str = ""
    kind: str = "ibox合成"  # ibox合成 | ibox抢购


class QqYzmBody(BaseModel):
    qq: str
    code: str
    note: str = ""
    phone: str = ""
    kind: str = ""


class QqNbLoginBody(BaseModel):
    qq: str
    phone: str
    password: str
    kind: str = "NB抢合"  # NB抢合 | NB抢购


@router.get("/accounts")
def list_accounts(x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    _require_ops(x_ops_secret)
    return {"accounts": _load_pool()}


@router.post("/accounts/sync")
def sync_accounts(body: SyncBody, x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    _require_ops(x_ops_secret)
    pool = _load_pool()
    for a in body.accounts:
        pool = _upsert(pool, a.model_dump())
    _save_pool(pool)
    return {"ok": True, "count": len(pool)}


@router.post("/accounts/upsert")
def upsert_one(body: AccountIn, x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    _require_ops(x_ops_secret)
    pool = _upsert(_load_pool(), body.model_dump())
    _save_pool(pool)
    return {"ok": True, "count": len(pool)}


def _pending_load() -> Dict[str, Any]:
    try:
        with open(_PENDING_FILE, "r", encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return {}


def _pending_save(data: Dict[str, Any]) -> None:
    tmp = _PENDING_FILE + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False)
    os.replace(tmp, _PENDING_FILE)


def _snipe_base() -> str:
    return (os.getenv("OPS_SNIPE_BASE") or "http://127.0.0.1:8003").rstrip("/")


def _http_json(method: str, url: str, payload: dict, timeout: int = 90) -> dict:
    import urllib.request

    data = json.dumps(payload).encode()
    req = urllib.request.Request(
        url,
        data=data,
        headers={"Content-Type": "application/json"},
        method=method,
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        text = resp.read().decode("utf-8", "ignore")
        return json.loads(text or "{}")


def _kind_meta(kind: str) -> Dict[str, str]:
    k = (kind or "").strip()
    kl = k.lower().replace(" ", "")
    if kl in ("ibox抢购", "ibox购", "iboxsnipe"):
        return {"kind": "ibox抢购", "platform_id": "ibox", "purpose": "snipe", "label": "iBox抢购"}
    if kl in ("nb抢合", "newbee抢合", "nb合成", "新蜂抢合"):
        return {"kind": "NB抢合", "platform_id": "newbee", "purpose": "synth", "label": "NB抢合"}
    if kl in ("nb抢购", "newbee抢购", "nb购", "新蜂抢购"):
        return {"kind": "NB抢购", "platform_id": "newbee", "purpose": "snipe", "label": "NB抢购"}
    # default / ibox合成
    return {"kind": "ibox合成", "platform_id": "ibox", "purpose": "synth", "label": "iBox合成"}


@router.post("/qq/sms")
def qq_sms(body: QqSmsBody, x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    """QQ 上号第一步：登记手机号并发短信（iBox 合成/抢购）。"""
    _require_ops(x_ops_secret)
    phone = body.phone.strip()
    qq = body.qq.strip()
    meta = _kind_meta(body.kind)
    if meta["platform_id"] != "ibox":
        raise HTTPException(400, detail="该业务请用密码上号：NB抢合-手机号-密码")
    if len(phone) < 11 or not qq:
        raise HTTPException(400, detail="qq/phone 无效")
    device_id = (body.device_id or "").strip() or str(uuid.uuid4())
    try:
        data = _http_json(
            "POST",
            f"{_snipe_base()}/api/snipe/send-sms-auto",
            {"phone": phone, "proxy": "", "device_id": device_id},
            timeout=90,
        )
    except Exception as e:
        raise HTTPException(502, detail=f"发短信上游失败: {e}") from e
    if data.get("status") != "ok":
        raise HTTPException(400, detail=data.get("message") or "发送失败")
    did = (data.get("device_id") or device_id) or device_id
    pend = _pending_load()
    pend[qq] = {
        "phone": phone,
        "device_id": did,
        "ts": time.time(),
        "kind": meta["kind"],
        "platform_id": meta["platform_id"],
        "purpose": meta["purpose"],
    }
    _pending_save(pend)
    return {"ok": True, "device_id": did, "kind": meta["kind"]}


@router.post("/qq/yzm")
def qq_yzm(body: QqYzmBody, x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    """QQ 上号第二步：验证码换 token 并写入账号池（iBox）。"""
    _require_ops(x_ops_secret)
    qq = body.qq.strip()
    code = body.code.strip()
    if not qq or not code:
        raise HTTPException(400, detail="qq/code 无效")
    pend = _pending_load()
    info = pend.get(qq) or {}
    phone = (info.get("phone") or "").strip()
    device_id = (info.get("device_id") or "").strip()
    if not phone or not device_id:
        raise HTTPException(400, detail="请先发送验证码（ibox合成/ibox抢购-手机号-发送）")
    phone_hint = (body.phone or "").strip()
    if phone_hint and phone_hint != phone:
        raise HTTPException(400, detail=f"手机号不一致：待验证 {phone}，指令 {phone_hint}")
    meta = _kind_meta(body.kind or info.get("kind") or "ibox合成")
    try:
        data = _http_json(
            "POST",
            f"{_snipe_base()}/api/snipe/login",
            {"phone": phone, "code": code, "device_id": device_id, "direct": "1"},
            timeout=60,
        )
    except Exception as e:
        raise HTTPException(502, detail=f"登录上游失败: {e}") from e
    if data.get("status") != "ok":
        raise HTTPException(400, detail=data.get("message") or "登录失败")
    token = (data.get("token") or "").strip()
    uid = int(data.get("user_id") or 0)
    if not token:
        raise HTTPException(400, detail="无 token")
    pool = _upsert(
        _load_pool(),
        {
            "id": str(uuid.uuid4()),
            "phone": phone,
            "uid": uid,
            "token": token,
            "note": (body.note or "").strip() or f"QQ:{meta['kind']}",
            "qq": qq,
            "source": "qq",
            "platform_id": meta["platform_id"],
            "purpose": meta["purpose"],
        },
    )
    _save_pool(pool)
    pend.pop(qq, None)
    _pending_save(pend)
    return {
        "ok": True,
        "uid": uid,
        "phone": phone,
        "kind": meta["kind"],
        "platform_id": meta["platform_id"],
        "count": len(pool),
    }


@router.post("/qq/nb-login")
def qq_nb_login(body: QqNbLoginBody, x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    """QQ NewBee 密码上号（抢合/抢购），写入 newbee 平台号池。"""
    _require_ops(x_ops_secret)
    qq = body.qq.strip()
    phone = body.phone.strip()
    password = body.password.strip()
    meta = _kind_meta(body.kind)
    if meta["platform_id"] != "newbee":
        raise HTTPException(400, detail="kind 须为 NB抢合 或 NB抢购")
    if len(phone) < 11 or len(password) < 4 or not qq:
        raise HTTPException(400, detail="qq/phone/password 无效")
    try:
        data = _http_json(
            "POST",
            f"{_snipe_base()}/api/newbee/login",
            {"mobile": phone, "password": password, "proxy": ""},
            timeout=90,
        )
    except Exception as e:
        raise HTTPException(502, detail=f"NB 登录上游失败: {e}") from e
    if data.get("status") != "ok":
        raise HTTPException(400, detail=data.get("message") or "NB 登录失败")
    token = (data.get("token") or "").strip()
    uid = int(data.get("user_id") or 0)
    if not token:
        raise HTTPException(400, detail="无 token")
    pool = _upsert(
        _load_pool(),
        {
            "id": str(uuid.uuid4()),
            "phone": phone or (data.get("mobile") or ""),
            "uid": uid,
            "token": token,
            "note": f"QQ:{meta['kind']}",
            "qq": qq,
            "source": "qq",
            "platform_id": "newbee",
            "purpose": meta["purpose"],
        },
    )
    _save_pool(pool)
    return {
        "ok": True,
        "uid": uid,
        "phone": phone,
        "kind": meta["kind"],
        "platform_id": "newbee",
        "count": len(pool),
    }


# ── QQ 机器人一键上线（APK 下发 → 本机/常驻机 agent 执行 NapCat QuickLogin）──


def _bot_default() -> Dict[str, Any]:
    return {
        "online": False,
        "detail": "",
        "agent_seen_at": 0.0,
        "host": "",
        "wake": None,
    }


def _bot_load() -> Dict[str, Any]:
    r = _redis()
    if r is not None:
        try:
            raw = r.get("ibox:ops_bot_runtime")
            if raw:
                data = json.loads(raw)
                if isinstance(data, dict):
                    return {**_bot_default(), **data}
        except Exception:
            pass
    try:
        with open(_BOT_FILE, "r", encoding="utf-8") as f:
            data = json.load(f)
        if isinstance(data, dict):
            return {**_bot_default(), **data}
    except Exception:
        pass
    return _bot_default()


def _bot_save(state: Dict[str, Any]) -> None:
    raw = json.dumps(state, ensure_ascii=False)
    r = _redis()
    if r is not None:
        try:
            r.set("ibox:ops_bot_runtime", raw)
        except Exception:
            pass
    tmp = _BOT_FILE + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        f.write(raw)
    os.replace(tmp, _BOT_FILE)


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
    if wake_status and wake_status != "ok":
        parts.append(f"唤醒:{wake_status}")
    if wake_message and wake_status in ("fail", "timeout", "need_qr", "running", "pending"):
        parts.append(wake_message[:80])
    elif detail and not online:
        parts.append(detail[:80])
    return " · ".join(parts)


def _bot_public(state: Dict[str, Any]) -> Dict[str, Any]:
    now = time.time()
    seen = float(state.get("agent_seen_at") or 0)
    agent_alive = seen > 0 and (now - seen) <= _AGENT_STALE_S
    wake = state.get("wake") if isinstance(state.get("wake"), dict) else None
    if wake:
        age = now - float(wake.get("requested_at") or 0)
        if wake.get("status") in ("pending", "running") and age > _WAKE_TTL_S:
            wake = {
                **wake,
                "status": "timeout",
                "message": f"唤醒超时（{int(_WAKE_TTL_S)}s，agent 未完成或云端未上线）",
                "finished_at": now,
            }
            state = {**state, "wake": wake}
            _bot_save(state)
    wake_status = (wake or {}).get("status") if isinstance(wake, dict) else ""
    need_qr = wake_status == "need_qr" or (
        agent_alive and not (bool(state.get("online")) and agent_alive)
        and _cloud_mode_ready()
        and not bool(state.get("online"))
    )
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


class BotHeartbeatBody(BaseModel):
    online: bool = False
    detail: str = ""
    host: str = ""


class BotWakeResultBody(BaseModel):
    id: str
    status: str  # ok | fail | need_qr
    message: str = ""
    online: bool = False


def _cloud_napcat_dir() -> str:
    return (os.getenv("OPS_NAPCAT_DIR") or "/opt/ibox/napcat").rstrip("/")


def _cloud_mode_ready() -> bool:
    """云端 Docker NapCat 可用时走云端唤醒。

    最稳方案是 Windows QuickLogin：设 OPS_USE_CLOUD_NAPCAT=0 后回退本机 agent。
    """
    flag = (os.getenv("OPS_USE_CLOUD_NAPCAT") or "1").strip().lower()
    if flag in ("0", "false", "no", "off"):
        return False
    return os.path.isfile(os.path.join(_cloud_napcat_dir(), "compose.yaml"))


def _probe_napcat_online(timeout_s: float = 3.5) -> Tuple[bool, str]:
    """Probe OneBot get_status on 127.0.0.1:3001."""
    try:
        import websocket  # type: ignore
    except Exception:
        # fallback: TCP only
        import socket

        try:
            s = socket.create_connection(("127.0.0.1", 3001), timeout=2)
            s.close()
            return False, "ws_lib_missing_but_port_open"
        except Exception as e:
            return False, f"port_closed:{e}"

    box: Dict[str, Any] = {}

    def on_msg(_ws, m):
        try:
            ev = json.loads(m)
        except Exception:
            return
        if ev.get("echo") == "st":
            box["st"] = ev

    def on_err(_ws, e):
        box["err"] = str(e)

    try:
        ws = websocket.WebSocketApp(
            "ws://127.0.0.1:3001",
            on_open=lambda w: w.send(json.dumps({"action": "get_status", "params": {}, "echo": "st"})),
            on_message=on_msg,
            on_error=on_err,
        )
        t = threading.Thread(target=lambda: ws.run_forever(ping_interval=None), daemon=True)
        t.start()
        time.sleep(timeout_s)
        try:
            ws.close()
        except Exception:
            pass
    except Exception as e:
        return False, f"ws_fail:{e}"

    st = box.get("st") or {}
    data = st.get("data") if isinstance(st, dict) else None
    if isinstance(data, dict) and data.get("online"):
        return True, "online"
    if "st" in box:
        return False, "offline"
    return False, (box.get("err") or "no_ws")


def _bot_service_active() -> bool:
    try:
        import subprocess

        p = subprocess.run(
            ["systemctl", "is-active", "ibox-qq-bot"],
            capture_output=True,
            text=True,
            timeout=5,
        )
        return (p.stdout or "").strip() == "active"
    except Exception:
        return False


def _cloud_refresh_status(state: Dict[str, Any]) -> Dict[str, Any]:
    online, detail = _probe_napcat_online()
    svc = _bot_service_active()
    state["online"] = bool(online)
    state["detail"] = f"{detail}; bot_svc={'active' if svc else 'down'}"
    state["host"] = "cloud"
    state["agent_seen_at"] = time.time()  # treat cloud probe as alive agent
    _bot_save(state)
    return state


def _sync_napcat_qr() -> Tuple[bool, str]:
    """Copy live QR from NapCat container → host path for APK/Caddy."""
    import subprocess

    dest = os.path.join(_cloud_napcat_dir(), "qrcode.png")
    try:
        r = subprocess.run(
            ["docker", "cp", "ibox-napcat:/app/napcat/cache/qrcode.png", dest],
            capture_output=True,
            text=True,
            timeout=20,
        )
        if r.returncode != 0:
            return False, ((r.stderr or r.stdout or "docker_cp_fail").strip())[:200]
        if not os.path.isfile(dest) or os.path.getsize(dest) < 64:
            return False, "qr_missing_or_small"
        return True, dest
    except Exception as e:
        return False, str(e)[:200]


def _cloud_do_wake() -> Dict[str, Any]:
    """Restart NapCat container + qq-bot service; wait briefly for online."""
    import subprocess

    napcat = _cloud_napcat_dir()
    steps = []
    try:
        r1 = subprocess.run(
            ["docker", "compose", "restart", "napcat"],
            cwd=napcat,
            capture_output=True,
            text=True,
            timeout=90,
        )
        steps.append(f"compose_restart={r1.returncode}")
    except Exception as e:
        steps.append(f"compose_err={e}")
    try:
        r2 = subprocess.run(
            ["systemctl", "restart", "ibox-qq-bot"],
            capture_output=True,
            text=True,
            timeout=30,
        )
        steps.append(f"bot_restart={r2.returncode}")
    except Exception as e:
        steps.append(f"bot_err={e}")

    online = False
    detail = ""
    for _ in range(12):
        time.sleep(5)
        online, detail = _probe_napcat_online(timeout_s=3.0)
        if online:
            break
    svc = _bot_service_active()
    qr_ok = False
    if online:
        status = "ok"
        message = "云端 NapCat 已在线；" + ("bot 服务正常" if svc else "请检查 ibox-qq-bot")
    else:
        # session gone → need QR; sync PNG so APK can show it
        status = "need_qr"
        qr_ok, qr_info = _sync_napcat_qr()
        steps.append(f"qr_sync={'ok' if qr_ok else qr_info}")
        message = (
            "已重启但仍离线，请用手机 QQ 扫描 APK 内二维码。"
            if qr_ok
            else "已重启但仍离线，二维码暂未生成，请稍后点「刷新二维码」。"
        )
        message += f" detail={detail}; " + ",".join(steps)
    return {
        "status": status,
        "message": message,
        "online": online,
        "detail": detail,
        "svc": svc,
        "steps": steps,
        "qr_ready": qr_ok,
    }


@router.get("/bot/status")
def bot_status(x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    """运营台：机器人在线状态 + 最近一次唤醒结果。"""
    _require_ops(x_ops_secret)
    state = _bot_load()
    if _cloud_mode_ready():
        state = _cloud_refresh_status(state)
        # keep host QR fresh while waiting for scan
        wake = state.get("wake") if isinstance(state.get("wake"), dict) else None
        if wake and wake.get("status") == "need_qr":
            _sync_napcat_qr()
    return _bot_public(state)


def _store_agent_qr(data: bytes) -> str:
    if not data:
        raise ValueError("qr empty")
    if len(data) < 64:
        raise ValueError("qr too small")
    if len(data) > _BOT_QR_MAX_BYTES:
        raise ValueError("qr too large")
    tmp = _BOT_QR_FILE + ".tmp"
    with open(tmp, "wb") as f:
        f.write(data)
    os.replace(tmp, _BOT_QR_FILE)
    return _BOT_QR_FILE


def _clear_agent_qr() -> None:
    try:
        if os.path.isfile(_BOT_QR_FILE):
            os.remove(_BOT_QR_FILE)
    except Exception:
        pass


def _load_agent_qr_bytes() -> Optional[bytes]:
    try:
        if not os.path.isfile(_BOT_QR_FILE):
            return None
        age = time.time() - os.path.getmtime(_BOT_QR_FILE)
        if age > _BOT_QR_TTL_S:
            return None
        with open(_BOT_QR_FILE, "rb") as f:
            data = f.read()
        return data if len(data) >= 64 else None
    except Exception:
        return None


@router.get("/bot/qr")
def bot_qr(x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    """返回最新 NapCat 登录二维码 PNG（需 Ops Secret）。优先 agent 上传。"""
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
        headers={
            "Cache-Control": "no-store",
            "X-Ops-Qr-Synced": "1" if ok else "0",
            "X-Ops-Qr-Source": "cloud",
        },
    )


@router.post("/bot/wake")
def bot_wake(x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    """运营台一键上线：云端重启 NapCat+bot；无云端部署时回退排队给本机 agent。"""
    _require_ops(x_ops_secret)
    state = _bot_load()
    now = time.time()

    if _cloud_mode_ready():
        wake_id = str(uuid.uuid4())
        state["wake"] = {
            "id": wake_id,
            "requested_at": now,
            "status": "running",
            "message": "云端重启 NapCat + bot…",
            "finished_at": None,
        }
        state["host"] = "cloud"
        _bot_save(state)

        def _cloud_wake_job(wid: str, requested_at: float) -> None:
            try:
                result = _cloud_do_wake()
                st = _bot_load()
                st["wake"] = {
                    "id": wid,
                    "requested_at": requested_at,
                    "status": result["status"],
                    "message": result["message"],
                    "finished_at": time.time(),
                }
                st["online"] = bool(result.get("online"))
                st["detail"] = result.get("message") or ""
                st["host"] = "cloud"
                st["agent_seen_at"] = time.time()
                _bot_save(st)
            except Exception as e:
                st = _bot_load()
                st["wake"] = {
                    "id": wid,
                    "requested_at": requested_at,
                    "status": "fail",
                    "message": f"云端唤醒异常: {e}",
                    "finished_at": time.time(),
                }
                st["host"] = "cloud"
                _bot_save(st)

        threading.Thread(
            target=_cloud_wake_job,
            args=(wake_id, now),
            name="ops-cloud-wake",
            daemon=True,
        ).start()
        pub = _bot_public(state)
        return {
            "ok": True,
            "queued": True,
            "mode": "cloud",
            "wake": state["wake"],
            **{k: pub[k] for k in ("online", "agent_alive", "detail", "host")},
        }

    # fallback: Windows agent queue
    pub = _bot_public(state)
    wake = pub.get("wake") if isinstance(pub.get("wake"), dict) else None
    if wake and wake.get("status") in ("pending", "running"):
        return {
            "ok": True,
            "queued": False,
            "mode": "agent",
            "wake": wake,
            **{k: pub[k] for k in ("online", "agent_alive", "detail", "host")},
        }
    wake = {
        "id": str(uuid.uuid4()),
        "requested_at": now,
        "status": "pending",
        "message": "已排队，等待本机 agent（云端 NapCat 未部署）",
        "finished_at": None,
    }
    state["wake"] = wake
    _bot_save(state)
    pub = _bot_public(state)
    return {
        "ok": True,
        "queued": True,
        "mode": "agent",
        "wake": wake,
        **{k: pub[k] for k in ("online", "agent_alive", "detail", "host")},
    }


@router.post("/bot/agent/heartbeat")
def bot_agent_heartbeat(
    body: BotHeartbeatBody,
    x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret"),
):
    """本机看门狗心跳：上报 NapCat/bot 是否在线。"""
    _require_ops(x_ops_secret)
    state = _bot_load()
    state["online"] = bool(body.online)
    state["detail"] = (body.detail or "").strip()[:200]
    state["host"] = (body.host or "").strip()[:80]
    state["agent_seen_at"] = time.time()
    _bot_save(state)
    wake = state.get("wake") if isinstance(state.get("wake"), dict) else None
    claim = None
    if wake and wake.get("status") == "pending":
        wake = {**wake, "status": "running", "message": "agent 执行 QuickLogin…"}
        state["wake"] = wake
        _bot_save(state)
        claim = wake
    return {"ok": True, "claim": claim, "wake": state.get("wake")}


@router.post("/bot/agent/result")
def bot_agent_result(
    body: BotWakeResultBody,
    x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret"),
):
    """本机 agent 回报唤醒结果。"""
    _require_ops(x_ops_secret)
    st = (body.status or "").strip().lower()
    if st not in ("ok", "fail", "need_qr"):
        raise HTTPException(400, detail="status 须为 ok|fail|need_qr")
    state = _bot_load()
    wake = state.get("wake") if isinstance(state.get("wake"), dict) else None
    if not wake or wake.get("id") != body.id.strip():
        raise HTTPException(404, detail="无匹配的 wake 任务")
    now = time.time()
    state["wake"] = {
        **wake,
        "status": st,
        "message": (body.message or "").strip()[:300],
        "finished_at": now,
    }
    state["online"] = bool(body.online) if st == "ok" else bool(body.online)
    state["detail"] = (body.message or state.get("detail") or "").strip()[:200]
    state["agent_seen_at"] = now
    if st == "ok":
        _clear_agent_qr()
    _bot_save(state)
    return {"ok": True, "wake": state["wake"]}


@router.post("/bot/agent/qr")
async def bot_agent_qr(
    request: Request,
    x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret"),
):
    """本机 agent 上传最新登录二维码 PNG。"""
    _require_ops(x_ops_secret)
    data = await request.body()
    try:
        _store_agent_qr(data)
    except ValueError as e:
        raise HTTPException(400, detail=str(e))
    return {"ok": True, "bytes": len(data)}


# ── 抢合/抢购结束后 QQ 私聊结果推送 ──────────────────────────────────────────


def _load_job_notify() -> Dict[str, Any]:
    r = _redis()
    if r is not None:
        try:
            raw = r.get(_JOB_NOTIFY_REDIS)
            if raw:
                data = json.loads(raw)
                if isinstance(data, dict):
                    return data
        except Exception:
            pass
    try:
        with open(_JOB_NOTIFY_FILE, "r", encoding="utf-8") as f:
            data = json.load(f)
        if isinstance(data, dict):
            return data
    except Exception:
        pass
    return {"jobs": {}, "items": []}


def _save_job_notify(state: Dict[str, Any]) -> None:
    raw = json.dumps(state, ensure_ascii=False)
    r = _redis()
    if r is not None:
        try:
            r.set(_JOB_NOTIFY_REDIS, raw)
        except Exception:
            pass
    tmp = _JOB_NOTIFY_FILE + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        f.write(raw)
    os.replace(tmp, _JOB_NOTIFY_FILE)


def _format_job_text(kind: str, ok: bool, got: int, item_name: str) -> str:
    label = _KIND_LABEL.get(kind, kind or "任务")
    name = (item_name or "").strip() or "未知藏品"
    return f"【{label}】{'成功' if ok else '失败'} 到手{int(got)} · {name}"


class JobNotifyResultIn(BaseModel):
    qq: str = ""
    phone: str = ""
    uid: int = 0
    got: int = 0
    ok: Optional[bool] = None


class JobNotifyBody(BaseModel):
    job_id: str = Field(..., min_length=4, max_length=80)
    kind: str = Field(..., min_length=2, max_length=40)
    item_name: str = ""
    finished_at: float = 0
    results: List[JobNotifyResultIn] = Field(default_factory=list)


class JobNotifyAckBody(BaseModel):
    ids: List[str] = Field(default_factory=list)


@router.post("/job-notify")
def job_notify(body: JobNotifyBody, x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret")):
    """Ops APK：整轮抢合/抢购结束后上报，入队 QQ 私聊。"""
    _require_ops(x_ops_secret)
    job_id = (body.job_id or "").strip()
    kind = (body.kind or "").strip()
    if kind not in _KIND_LABEL:
        raise HTTPException(400, detail=f"kind 须为 {', '.join(_KIND_LABEL)}")
    state = _load_job_notify()
    jobs = state.setdefault("jobs", {})
    if not isinstance(jobs, dict):
        jobs = {}
        state["jobs"] = jobs
    if job_id in jobs:
        return {"ok": True, "deduped": True, "enqueued": 0, "job_id": job_id}

    items = state.get("items")
    if not isinstance(items, list):
        items = []
        state["items"] = items

    now = time.time()
    enqueued = 0
    for row in body.results or []:
        qq = str(row.qq or "").strip()
        if not qq or not qq.isdigit():
            continue
        got = int(row.got or 0)
        ok = bool(row.ok) if row.ok is not None else got > 0
        items.append(
            {
                "id": str(uuid.uuid4()),
                "job_id": job_id,
                "kind": kind,
                "qq": qq,
                "phone": (row.phone or "").strip(),
                "uid": int(row.uid or 0),
                "got": got,
                "ok": ok,
                "text": _format_job_text(kind, ok, got, body.item_name),
                "created_at": now,
                "acked_at": None,
            }
        )
        enqueued += 1

    jobs[job_id] = {
        "kind": kind,
        "item_name": (body.item_name or "").strip(),
        "finished_at": float(body.finished_at or now),
        "enqueued": enqueued,
        "created_at": now,
    }
    # 裁剪过旧已 ack，防文件膨胀
    if len(items) > 2000:
        items[:] = [x for x in items if not x.get("acked_at")][-1500:]
    _save_job_notify(state)
    return {"ok": True, "deduped": False, "enqueued": enqueued, "job_id": job_id}


@router.get("/job-notify/outbound")
def job_notify_outbound(
    limit: int = 20,
    x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret"),
    x_bot_secret: Optional[str] = Header(None, alias="X-Bot-Secret"),
):
    """bot：拉取未 ack 的私聊出站。"""
    if not (_ops_secret_ok(x_ops_secret) or _ops_secret_ok(x_bot_secret)):
        raise HTTPException(status_code=401, detail="密钥无效")
    lim = max(1, min(int(limit or 20), 50))
    state = _load_job_notify()
    items = state.get("items") if isinstance(state.get("items"), list) else []
    out = []
    for it in items:
        if not isinstance(it, dict):
            continue
        if it.get("acked_at"):
            continue
        out.append(
            {
                "id": it.get("id"),
                "qq": it.get("qq"),
                "text": it.get("text") or "",
                "job_id": it.get("job_id") or "",
                "kind": it.get("kind") or "",
                "created_at": it.get("created_at") or 0,
            }
        )
        if len(out) >= lim:
            break
    return {"ok": True, "items": out}


@router.post("/job-notify/outbound/ack")
def job_notify_ack(
    body: JobNotifyAckBody,
    x_ops_secret: Optional[str] = Header(None, alias="X-Ops-Secret"),
    x_bot_secret: Optional[str] = Header(None, alias="X-Bot-Secret"),
):
    if not (_ops_secret_ok(x_ops_secret) or _ops_secret_ok(x_bot_secret)):
        raise HTTPException(status_code=401, detail="密钥无效")
    ids = {str(x).strip() for x in (body.ids or []) if str(x).strip()}
    if not ids:
        return {"ok": True, "acked": 0}
    state = _load_job_notify()
    items = state.get("items") if isinstance(state.get("items"), list) else []
    now = time.time()
    n = 0
    for it in items:
        if not isinstance(it, dict):
            continue
        if it.get("id") in ids and not it.get("acked_at"):
            it["acked_at"] = now
            n += 1
    _save_job_notify(state)
    return {"ok": True, "acked": n}
