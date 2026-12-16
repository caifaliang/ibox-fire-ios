# -*- coding: utf-8 -*-
"""Warehouse token pool: auto-pick from 日活 presence, rotate on expiry/401.

S1 侧使用。Worker 通过 /api/warehouse/worker/bootstrap 与 /next-token 取票。
"""
from __future__ import annotations

import os
import threading
import time
from datetime import datetime
from typing import Any, Dict, List, Optional, Set, Tuple

_lock = threading.Lock()
_dead_jtis: Set[str] = set()
_dead_until: Dict[str, float] = {}

# 跨 gunicorn worker 共享：2800001 冷却必须落库，否则烫号会被别的 worker 再次下发
COOL_JOB_KEY = "warehouse_token_cool"
RATE_COOL_SEC = float(os.environ.get("WH_TOKEN_RATE_COOL") or "210")  # ≈5 分钟文案 + 缓冲
AUTH_COOL_SEC = float(os.environ.get("WH_TOKEN_AUTH_COOL") or "3600")


def _token_exp(tok: str) -> int:
    from crawler.ibox_auth import _token_exp as _exp

    return int(_exp(tok) or 0)


def _jti(tok: str) -> str:
    try:
        import base64
        import json

        raw = tok[7:].strip() if tok.lower().startswith("bearer ") else tok.strip()
        part = raw.split(".")[1]
        part += "=" * ((4 - len(part) % 4) % 4)
        claims = json.loads(base64.urlsafe_b64decode(part.encode()).decode("utf-8", "replace"))
        return str(claims.get("jti") or claims.get("sid") or raw[-24:])
    except Exception:
        return (tok or "")[-24:]


def _load_cool_map() -> Dict[str, float]:
    """jti -> until_ts；顺带清过期。"""
    try:
        from crawler.warehouse_state import job_get, job_set
        from database import SessionLocal

        db = SessionLocal()
        try:
            raw = job_get(db, COOL_JOB_KEY) or {}
            items = dict(raw.get("items") or {})
            now = time.time()
            cleaned = {str(k): float(v) for k, v in items.items() if float(v or 0) > now}
            if len(cleaned) != len(items):
                job_set(
                    db,
                    COOL_JOB_KEY,
                    {
                        "items": cleaned,
                        "updated_at": datetime.utcnow().strftime("%Y-%m-%d %H:%M:%S"),
                    },
                )
            return cleaned
        finally:
            db.close()
    except Exception as e:
        print("[wh-token] cool load", str(e)[:80], flush=True)
        return {}


def _persist_cool(jti: str, until: float) -> None:
    if not jti:
        return
    try:
        from crawler.warehouse_state import job_get, job_set
        from database import SessionLocal

        db = SessionLocal()
        try:
            raw = job_get(db, COOL_JOB_KEY) or {}
            items = dict(raw.get("items") or {})
            now = time.time()
            items = {str(k): float(v) for k, v in items.items() if float(v or 0) > now}
            prev = float(items.get(jti) or 0)
            items[jti] = max(prev, float(until))
            job_set(
                db,
                COOL_JOB_KEY,
                {
                    "items": items,
                    "updated_at": datetime.utcnow().strftime("%Y-%m-%d %H:%M:%S"),
                },
            )
        finally:
            db.close()
    except Exception as e:
        print("[wh-token] cool persist", str(e)[:80], flush=True)


def mark_token_dead(tok: str, cool_sec: float = 3600) -> None:
    """移出候选；cool_sec 内 bootstrap/next-token/list 都不会再发这张票。"""
    j = _jti(tok)
    if not j:
        return
    until = time.time() + max(60.0, float(cool_sec))
    with _lock:
        _dead_jtis.add(j)
        _dead_until[j] = max(float(_dead_until.get(j) or 0), until)
    _persist_cool(j, until)


def mark_token_rate_cool(tok: str, cool_sec: Optional[float] = None) -> float:
    """2800001 / 行为异常：短冷却移出，默认约 210s。"""
    sec = float(RATE_COOL_SEC if cool_sec is None else cool_sec)
    mark_token_dead(tok, sec)
    return sec


def _is_dead(tok: str) -> bool:
    j = _jti(tok)
    now = time.time()
    with _lock:
        until = float(_dead_until.get(j) or 0)
        if until and now < until:
            return True
        if until and now >= until:
            _dead_jtis.discard(j)
            _dead_until.pop(j, None)
        if j in _dead_jtis and until <= 0:
            return True
    # 跨进程：读落库冷却表
    cool = _load_cool_map()
    until2 = float(cool.get(j) or 0)
    if until2 > now:
        with _lock:
            _dead_jtis.add(j)
            _dead_until[j] = until2
        return True
    return False


def cool_snapshot() -> Dict[str, Any]:
    """调试：当前冷却票数量。"""
    cool = _load_cool_map()
    now = time.time()
    return {
        "cooling": len(cool),
        "items_left_s": sorted(
            (max(0, int(v - now)) for v in cool.values()), reverse=True
        )[:20],
    }


def list_presence_tokens(min_left_s: int = 120, limit: int = 60) -> List[Dict[str, Any]]:
    """Newest-first live tokens from ibox_presence."""
    os.environ.setdefault("IBOX_CRAWLER_BORROW_PRESENCE", "1")
    try:
        from api.ibox_token_crypto import decrypt_ibox_token
        from api.presence import ensure_presence_schema
        from database import SessionLocal
        import models
    except Exception as e:
        print("[wh-token] import fail", str(e)[:80], flush=True)
        return []

    try:
        ensure_presence_schema()
    except Exception:
        pass

    now = int(time.time())
    need = now + max(30, int(min_left_s))
    out: List[Dict[str, Any]] = []
    db = SessionLocal()
    try:
        rows = (
            db.query(models.IboxPresence)
            .filter(
                models.IboxPresence.ibox_token_enc.isnot(None),
                models.IboxPresence.ibox_token_enc != "",
                models.IboxPresence.health == "ok",
            )
            .order_by(models.IboxPresence.last_seen.desc())
            .limit(max(10, int(limit)))
            .all()
        )
        for row in rows:
            raw = decrypt_ibox_token(row.ibox_token_enc or "") or ""
            if not raw or raw.count(".") < 2:
                continue
            exp = _token_exp(raw)
            if exp and exp < need:
                continue
            if _is_dead(raw):
                continue
            out.append(
                {
                    "token": raw,
                    "uid": int(row.ibox_uid or 0),
                    "site_user_id": int(row.site_user_id or 0),
                    "exp": exp,
                    "left_s": max(0, exp - now) if exp else 0,
                    "jti": _jti(raw),
                }
            )
    except Exception as e:
        print("[wh-token] list fail", str(e)[:100], flush=True)
    finally:
        db.close()
    return out


def _clear_presence_token_row(site_user_id: int = 0, uid: int = 0) -> None:
    if not site_user_id and not uid:
        return
    try:
        from database import SessionLocal
        import models

        db = SessionLocal()
        try:
            q = db.query(models.IboxPresence)
            row = None
            if site_user_id:
                row = q.filter_by(site_user_id=int(site_user_id)).first()
            if row is None and uid:
                row = q.filter_by(ibox_uid=int(uid)).first()
            if row is None:
                return
            row.ibox_token_enc = ""
            row.health = "expired"
            db.commit()
        finally:
            db.close()
    except Exception as e:
        print("[wh-token] clear row", str(e)[:80], flush=True)


def pick_live_token(
    device_id: str = "",
    min_left_s: int = 120,
    exclude_jtis: Optional[Set[str]] = None,
    smoke: bool = True,
) -> Dict[str, Any]:
    """Pick one smoke-OK presence token; cache into warehouse_live_token."""
    from crawler.warehouse_crawler import smoke_bearer, cache_live_token
    from crawler.warehouse_state import job_get, job_set
    from database import SessionLocal

    exclude = set(exclude_jtis or ())
    # 1) cached job token if still good
    try:
        db = SessionLocal()
        try:
            cached = job_get(db, "warehouse_live_token")
            t = str(cached.get("token") or "").strip()
            j = _jti(t) if t else ""
            if t and j not in exclude and not _is_dead(t) and _token_exp(t) >= int(time.time()) + 60:
                bearer = t if t.lower().startswith("bearer ") else ("Bearer " + t)
                if (not smoke) or smoke_bearer(bearer, device_id):
                    return {
                        "ok": True,
                        "token": t[7:].strip() if t.lower().startswith("bearer ") else t,
                        "source": "cache",
                        "exp": _token_exp(t),
                        "left_s": max(0, _token_exp(t) - int(time.time())),
                    }
                mark_token_dead(t, 1800)
        finally:
            db.close()
    except Exception:
        pass

    cands = list_presence_tokens(min_left_s=min_left_s, limit=80)
    tried = 0
    for c in cands:
        tok = str(c.get("token") or "")
        j = str(c.get("jti") or _jti(tok))
        if not tok or j in exclude or _is_dead(tok):
            continue
        tried += 1
        bearer = "Bearer " + tok
        if smoke and not smoke_bearer(bearer, device_id):
            mark_token_dead(tok, 1800)
            _clear_presence_token_row(
                site_user_id=int(c.get("site_user_id") or 0),
                uid=int(c.get("uid") or 0),
            )
            continue
        # persist
        try:
            cache_live_token(tok)
        except Exception:
            try:
                db = SessionLocal()
                try:
                    job_set(
                        db,
                        "warehouse_live_token",
                        {
                            "token": tok,
                            "uid": c.get("uid"),
                            "source": "presence",
                            "updated_at": datetime.utcnow().strftime("%Y-%m-%d %H:%M:%S"),
                        },
                    )
                finally:
                    db.close()
            except Exception:
                pass
        print(
            "[wh-token] pick uid={} left_s={} tried={}".format(
                c.get("uid"), c.get("left_s"), tried
            ),
            flush=True,
        )
        return {
            "ok": True,
            "token": tok,
            "source": "presence",
            "uid": c.get("uid"),
            "exp": c.get("exp"),
            "left_s": c.get("left_s"),
            "tried": tried,
        }

    return {"ok": False, "message": "no live presence token", "tried": tried, "candidates": len(cands)}


def list_live_tokens_for_crawl(
    limit: int = 0,
    min_left_s: int = 90,
    exclude_tokens: Optional[List[str]] = None,
) -> List[Dict[str, Any]]:
    """Return distinct presence tokens for parallel live-crawl lanes.

    limit<=0 → 不设上限，凡未过期、未标死的活票都下发。
    Does not mark tokens dead; no smoke.
    """
    exclude = {_jti(t) for t in (exclude_tokens or []) if t}
    lim = int(limit or 0)
    # 列表扫描要足够宽；不设上限时拉一大批 presence
    scan = 2000 if lim <= 0 else max(40, lim * 3)
    cands = list_presence_tokens(min_left_s=min_left_s, limit=scan)
    out: List[Dict[str, Any]] = []
    seen_uid: Set[int] = set()
    for c in cands:
        tok = str(c.get("token") or "")
        j = str(c.get("jti") or _jti(tok))
        if not tok or j in exclude or _is_dead(tok):
            continue
        uid = int(c.get("uid") or 0)
        if uid and uid in seen_uid:
            continue
        if uid:
            seen_uid.add(uid)
        exclude.add(j)
        out.append(
            {
                "token": tok,
                "uid": uid or None,
                "left_s": c.get("left_s"),
                "exp": c.get("exp"),
                "source": "presence",
            }
        )
        if lim > 0 and len(out) >= lim:
            break
    return out


def rotate_live_token(
    dead_token: str = "",
    device_id: str = "",
    min_left_s: int = 120,
    *,
    reason: str = "auth",
    cool_sec: Optional[float] = None,
    exclude_token: str = "",
) -> Dict[str, Any]:
    """Mark current token cooled/dead and pick another from 日活.

    reason=rate → 短冷却（默认 ~210s）；auth/其他 → 长冷却（默认 3600s）。
    exclude_token → 仅跳过不冷却（已选中的干净号）。
    """
    if dead_token:
        reason_l = str(reason or "auth").strip().lower()
        if cool_sec is not None:
            sec = float(cool_sec)
        elif reason_l in ("rate", "2800001", "behavior"):
            sec = RATE_COOL_SEC
        else:
            sec = AUTH_COOL_SEC
        if reason_l in ("rate", "2800001", "behavior"):
            mark_token_rate_cool(dead_token, sec)
        else:
            mark_token_dead(dead_token, sec)
        # drop cache if same
        try:
            from crawler.warehouse_state import job_get, job_set
            from database import SessionLocal

            db = SessionLocal()
            try:
                cached = job_get(db, "warehouse_live_token")
                cur = str(cached.get("token") or "")
                if cur and _jti(cur) == _jti(dead_token):
                    job_set(
                        db,
                        "warehouse_live_token",
                        {
                            "token": "",
                            "updated_at": datetime.utcnow().strftime("%Y-%m-%d %H:%M:%S"),
                        },
                    )
            finally:
                db.close()
        except Exception:
            pass
    exclude: Set[str] = set()
    if dead_token:
        exclude.add(_jti(dead_token))
    if exclude_token:
        exclude.add(_jti(exclude_token))
    picked = pick_live_token(
        device_id=device_id, min_left_s=min_left_s, exclude_jtis=exclude, smoke=True
    )
    snap = cool_snapshot()
    if isinstance(picked, dict):
        picked["cool"] = snap
    return picked


def is_auth_fail(payload: Any, http_hint: str = "") -> bool:
    msg = ""
    code = None
    if isinstance(payload, dict):
        code = payload.get("code")
        msg = str(payload.get("message") or "")
    blob = (msg + " " + str(http_hint or "")).lower()
    if code in (401, "401", 403, "403"):
        # 403 HTML WAF ≠ token dead；仅业务 401 / Token 文案
        if code in (401, "401"):
            return True
    return any(
        x in blob
        for x in (
            "token无效",
            "token 无效",
            "账号密码错误",
            "未登录",
            "登录已过期",
            "authorization",
            "unauthorized",
        )
    )
