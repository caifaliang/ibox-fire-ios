# -*- coding: utf-8 -*-
"""Live per-GID warehouse crawl helpers (SSO pool × dynamic proxy)."""
from __future__ import annotations

import hashlib
import json
import ssl
import time
import uuid
import urllib.error
import urllib.request
from datetime import datetime
from typing import Any, Dict, List, Optional, Tuple

from sqlalchemy.orm import Session

import models
from crawler.warehouse_star import distribution_buckets, warehouse_star_level
from crawler.warehouse_state import job_get, job_set, upsert_history_points

JOB_KEY = "live_crawl_progress"


def empty_progress() -> dict:
    return {
        "status": "idle",
        "job_id": "",
        "gid": 0,
        "name": "",
        "max_sso": 0,
        "total": 0,
        "done": 0,
        "cursor": 0,
        "ok": 0,
        "locked": 0,
        "rate": 0,
        "errors": 0,
        "proxy_pool": 0,
        "holds": [],
        "distribution": {},
        "worker": "",
        "started_at": "",
        "ended_at": "",
        "message": "",
    }


def get_progress(db: Session) -> dict:
    cur = job_get(db, JOB_KEY) or {}
    base = empty_progress()
    base.update(cur if isinstance(cur, dict) else {})
    return base


def set_progress(db: Session, prog: dict) -> dict:
    job_set(db, JOB_KEY, prog)
    return prog


def resolve_gid_name(db: Session, gid: int = 0, keyword: str = "") -> Tuple[int, str]:
    g = int(gid or 0)
    kw = (keyword or "").strip()
    if not g and kw.isdigit():
        g = int(kw)
        kw = ""
    name = ""
    if g:
        cg = db.query(models.CollectionGroup).filter_by(id=g).first()
        if cg:
            name = str(cg.name or "")
        if not name:
            ci = db.query(models.CollectionIndex).filter_by(id=g).first()
            if ci:
                name = str(ci.name or "")
        if not name:
            cens = (
                db.query(models.WarehouseCensus)
                .filter(models.WarehouseCensus.gid == g)
                .order_by(models.WarehouseCensus.id.desc())
                .first()
            )
            if cens:
                name = str(cens.name or "")
        return g, name
    if kw:
        cg = (
            db.query(models.CollectionGroup)
            .filter(models.CollectionGroup.name.contains(kw))
            .order_by(models.CollectionGroup.id.desc())
            .first()
        )
        if cg:
            return int(cg.id), str(cg.name or "")
        ci = (
            db.query(models.CollectionIndex)
            .filter(models.CollectionIndex.name.contains(kw))
            .order_by(models.CollectionIndex.id.desc())
            .first()
        )
        if ci:
            return int(ci.id), str(ci.name or "")
    return 0, ""


def stop_job(db: Session, *, reason: str = "用户停止") -> dict:
    """Mark current live crawl stopped; worker will drain and finalize."""
    prog = get_progress(db)
    if prog.get("status") not in ("queued", "running", "claimed"):
        return {"ok": False, "message": "当前没有进行中的扫描", "progress": prog}
    prog["status"] = "stopping"
    prog["message"] = str(reason or "用户停止")[:120]
    prog["stop_requested"] = True
    set_progress(db, prog)
    return {"ok": True, "message": "已请求停止，正在收尾", "progress": prog}


def is_stop_requested(prog: Optional[dict] = None) -> bool:
    p = prog if isinstance(prog, dict) else {}
    if p.get("stop_requested"):
        return True
    return str(p.get("status") or "") in ("stopping", "stopped")


def start_job(
    db: Session,
    *,
    gid: int,
    name: str = "",
    max_sso: int = 500,
    force: bool = False,
) -> dict:
    cur = get_progress(db)
    if cur.get("status") in ("queued", "running", "claimed", "stopping") and not force:
        return {
            "ok": False,
            "message": "已有活扫任务进行中",
            "progress": cur,
        }
    max_sso = max(1, min(10000, int(max_sso or 500)))
    pool_n = (
        db.query(models.WarehouseSsoPool)
        .filter(models.WarehouseSsoPool.locked == 0)
        .count()
    )
    total = min(max_sso, int(pool_n or 0))
    if total <= 0:
        return {"ok": False, "message": "SSO 池为空，请先收割地址库"}
    job_id = "lc_%s_%s" % (gid, int(time.time()))
    prog = empty_progress()
    prog.update(
        {
            "status": "queued",
            "job_id": job_id,
            "gid": int(gid),
            "name": str(name or ""),
            "max_sso": max_sso,
            "total": total,
            "done": 0,
            "cursor": 0,
            "holds": [],
            "started_at": datetime.utcnow().strftime("%Y-%m-%d %H:%M:%S"),
            "message": "等待本机 worker 领取",
            "stop_requested": False,
        }
    )
    set_progress(db, prog)
    return {"ok": True, "job_id": job_id, "progress": prog}


def claim_batch(
    db: Session,
    *,
    worker: str = "pc",
    batch_size: int = 100,
    token_lanes: int = 0,
) -> dict:
    prog = get_progress(db)
    if is_stop_requested(prog):
        return {
            "ok": True,
            "done": True,
            "stopped": True,
            "job_id": prog.get("job_id"),
            "gid": int(prog.get("gid") or 0),
            "name": prog.get("name") or "",
            "ssos": [],
            "tokens": [],
            "token": "",
            "progress": prog,
        }
    if prog.get("status") not in ("queued", "running", "claimed"):
        return {"ok": False, "message": "无待处理活扫任务", "progress": prog}
    if prog.get("status") == "queued":
        prog["status"] = "running"
        prog["worker"] = str(worker or "pc")
        prog["message"] = "worker 已领取"
        set_progress(db, prog)

    total = int(prog.get("total") or 0)
    cursor = int(prog.get("cursor") or 0)
    if cursor >= total:
        return {
            "ok": True,
            "done": True,
            "job_id": prog.get("job_id"),
            "gid": int(prog.get("gid") or 0),
            "name": prog.get("name") or "",
            "ssos": [],
            "offset": cursor,
            "total": total,
            "progress": prog,
        }

    batch_size = max(1, min(500, int(batch_size or 100)))
    rows = (
        db.query(models.WarehouseSsoPool)
        .filter(models.WarehouseSsoPool.locked == 0)
        .order_by(
            models.WarehouseSsoPool.seen_count.desc(),
            models.WarehouseSsoPool.updated_at.desc(),
            models.WarehouseSsoPool.sso.desc(),
        )
        .offset(cursor)
        .limit(batch_size)
        .all()
    )
    ssos = [str(r.sso) for r in rows if r and r.sso]
    # 仅在真正发出非空批次时推进 cursor；空批不推进，避免丢批后无法续扫
    if ssos:
        prog["cursor"] = cursor + len(ssos)
        prog["status"] = "claimed"
        prog["inflight"] = len(ssos)
        prog["inflight_offset"] = cursor
        set_progress(db, prog)
    else:
        prog["status"] = "running"
        set_progress(db, prog)

    from crawler.warehouse_token_pool import list_live_tokens_for_crawl, pick_live_token

    # 0 / 负数 = 不设上限，把当前可用活票全下发
    raw_want = int(token_lanes or 0)
    want_lanes = 0 if raw_want <= 0 else max(1, raw_want)
    tokens = list_live_tokens_for_crawl(limit=want_lanes, min_left_s=90)
    tok = str(tokens[0]["token"]) if tokens else ""
    if not tok:
        picked = pick_live_token(min_left_s=90, smoke=True)
        tok = str(picked.get("token") or "") if picked.get("ok") else ""
        if tok:
            tokens = [
                {
                    "token": tok,
                    "uid": picked.get("uid"),
                    "left_s": picked.get("left_s"),
                    "source": picked.get("source") or "cache",
                }
            ]
    if not tok:
        tok = str((job_get(db, "warehouse_live_token") or {}).get("token") or "")
        if tok:
            tokens = [{"token": tok, "uid": None, "left_s": None, "source": "cache"}]

    return {
        "ok": True,
        "done": not bool(ssos),
        "job_id": prog.get("job_id"),
        "gid": int(prog.get("gid") or 0),
        "name": prog.get("name") or "",
        "ssos": ssos,
        "offset": cursor,
        "total": total,
        "token": tok,
        "tokens": tokens,
        "token_meta": {
            "ok": bool(tok),
            "lanes": len(tokens),
            "source": (tokens[0].get("source") if tokens else ""),
            "left_s": (tokens[0].get("left_s") if tokens else None),
        },
        "progress": prog,
    }


def _draft_distribution(holds: List[int]) -> dict:
    positive = [int(x) for x in (holds or []) if int(x or 0) > 0]
    return distribution_buckets(positive)


def apply_report(
    db: Session,
    *,
    job_id: str = "",
    worker: str = "pc",
    holds: Optional[List[int]] = None,
    locked_ssos: Optional[List[str]] = None,
    ok: int = 0,
    locked: int = 0,
    rate: int = 0,
    errors: int = 0,
    proxy_pool: int = 0,
    done_delta: int = 0,
    finished: bool = False,
    error_text: str = "",
) -> dict:
    prog = get_progress(db)
    if job_id and prog.get("job_id") and str(job_id) != str(prog.get("job_id")):
        return {"ok": False, "message": "job_id 不匹配", "progress": prog}
    if prog.get("status") not in ("queued", "running", "claimed", "stopping"):
        return {"ok": False, "message": "任务已结束或不存在", "progress": prog}

    cur_holds = list(prog.get("holds") or [])
    for h in holds or []:
        try:
            v = int(h)
        except Exception:
            continue
        if v > 0:
            cur_holds.append(v)

    for s in locked_ssos or []:
        s = str(s or "").strip()
        if not s:
            continue
        row = db.query(models.WarehouseSsoPool).filter_by(sso=s).first()
        if row:
            row.locked = 1
            row.last_err = "warehouse_locked"
            row.updated_at = datetime.utcnow()
    try:
        db.commit()
    except Exception:
        db.rollback()

    prog["holds"] = cur_holds
    prog["ok"] = int(prog.get("ok") or 0) + int(ok or 0)
    prog["locked"] = int(prog.get("locked") or 0) + int(locked or 0)
    prog["rate"] = int(prog.get("rate") or 0) + int(rate or 0)
    prog["errors"] = int(prog.get("errors") or 0) + int(errors or 0)
    prog["done"] = min(int(prog.get("total") or 0), int(prog.get("done") or 0) + int(done_delta or 0))
    prog["proxy_pool"] = int(proxy_pool or 0)
    prog["worker"] = str(worker or prog.get("worker") or "pc")
    prog["distribution"] = _draft_distribution(cur_holds)
    stopping = is_stop_requested(prog)
    prog["status"] = "stopping" if stopping else "running"
    if error_text:
        prog["message"] = str(error_text)[:200]
    elif stopping:
        prog["message"] = "正在停止… %s/%s" % (prog.get("done"), prog.get("total"))
    else:
        prog["message"] = "扫描中 %s/%s" % (prog.get("done"), prog.get("total"))

    result: Dict[str, Any] = {"ok": True, "progress": prog}
    done_all = int(prog.get("done") or 0) >= int(prog.get("total") or 0)
    stop_now = bool(finished) or stopping or done_all
    if stop_now:
        fin = finalize_live_census(db, prog, stopped=stopping and not done_all)
        result["finalize"] = fin
        prog = get_progress(db)
        result["progress"] = prog
    else:
        set_progress(db, prog)
    return result


def finalize_live_census(db: Session, prog: dict, stopped: bool = False) -> dict:
    gid = int(prog.get("gid") or 0)
    if not gid:
        prog["status"] = "error"
        prog["message"] = "缺少 gid"
        prog["ended_at"] = datetime.utcnow().strftime("%Y-%m-%d %H:%M:%S")
        set_progress(db, prog)
        return {"ok": False, "message": "缺少 gid"}

    holds_i = [int(x) for x in (prog.get("holds") or []) if int(x or 0) > 0]
    holder_count = len(holds_i)
    total_holding = sum(holds_i)
    avg = round(total_holding / holder_count, 2) if holder_count else 0.0
    name = str(prog.get("name") or "")
    circ = 0
    cg = db.query(models.CollectionGroup).filter_by(id=gid).first()
    if cg:
        circ = int(cg.circulation_num or 0)
        if not name:
            name = str(cg.name or "")
    star = warehouse_star_level(holder_count, circ) or 0
    dist = distribution_buckets(holds_i)
    ok_sso = int(prog.get("ok") or 0)
    sample = ok_sso if ok_sso > 0 else holder_count

    rnd = models.WarehouseRound(
        source="live",
        status="done",
        target_n=int(prog.get("total") or 0),
        done_n=int(prog.get("done") or 0),
        sample_n=sample,
        started_at=datetime.utcnow(),
        ended_at=datetime.utcnow(),
        error_text=("live:%s" % (prog.get("worker") or "pc"))[:200],
    )
    db.add(rnd)
    db.commit()
    db.refresh(rnd)

    snap_at = datetime.utcnow()
    payload = {
        "name": name,
        "holder_count": holder_count,
        "total_holding": total_holding,
        "avg_holding": avg,
        "sample_user_count": sample,
        "circulation": circ,
        "star_level": int(star),
        "segment_id": "",
        "distribution_json": json.dumps(dist, ensure_ascii=False),
        "snapshot_at": snap_at,
    }
    # also write as own so pick_best can prefer it when sample enough
    for source in ("live", "own"):
        row = (
            db.query(models.WarehouseCensus)
            .filter_by(round_id=rnd.id, gid=gid, source=source)
            .first()
        )
        if row:
            for k, v in payload.items():
                setattr(row, k, v)
        else:
            db.add(models.WarehouseCensus(round_id=rnd.id, gid=gid, source=source, **payload))
        upsert_history_points(
            db,
            gid,
            name,
            [
                {
                    "time": snap_at.strftime("%Y-%m-%d %H:%M:%S"),
                    "holder_count": holder_count,
                    "total_holding": total_holding,
                    "avg_holding_per_user": avg,
                    "star_level": star,
                    "circulation_num": circ,
                }
            ],
            source,
        )
    db.commit()

    prog["status"] = "stopped" if stopped else "done"
    prog["name"] = name
    prog["distribution"] = dist
    prog["ended_at"] = snap_at.strftime("%Y-%m-%d %H:%M:%S")
    prog["stop_requested"] = False
    if stopped:
        prog["message"] = "已停止 · 开仓命中 %s · 样本 %s（已保存当前结果）" % (holder_count, sample)
    else:
        prog["message"] = "完成 · 开仓命中 %s · 样本 %s" % (holder_count, sample)
    prog["round_id"] = rnd.id
    set_progress(db, prog)
    return {
        "ok": True,
        "round_id": rnd.id,
        "gid": gid,
        "holder_count": holder_count,
        "sample": sample,
        "distribution": dist,
    }


def stable_device_id(token: str) -> str:
    """Align H5/EXE makeDeviceId：按票派生固定 device-id，避免每请求随机像多端乱跳。"""
    raw = (token or "").strip()
    if raw.lower().startswith("bearer "):
        raw = raw[7:].strip()
    h = hashlib.md5((raw or "ibox").encode("utf-8")).hexdigest()
    return (
        h[0:12]
        + "-"
        + h[12:16]
        + "-5"
        + h[16:20]
        + "-8"
        + h[20:24]
        + "-"
        + h[24:32]
    )


def fetch_hold_for_gid(
    bearer: str,
    sso: str,
    gid: int,
    *,
    proxy: str = "",
    device_id: str = "",
    timeout: float = 18.0,
) -> Tuple[str, int, Any]:
    """Return (status, hold_num, payload_or_err). status: ok|locked|rate|error|auth."""
    from crawler.warehouse_rate_limit import classify_other_wallet
    from crawler.warehouse_token_pool import is_auth_fail

    path = (
        f"/personal-center-service/users/other/{sso}/digital-collection-groups"
        f"?pageNo=1&pageSize=50&groupType=0"
    )
    did = (device_id or "").strip() or stable_device_id(bearer)
    data = _proxy_get(path, bearer, proxy=proxy, device_id=did, timeout=timeout)
    if is_auth_fail(data):
        return "auth", 0, data
    kind, _ = classify_other_wallet(data)
    if kind == "rate":
        return "rate", 0, data
    if kind == "locked":
        return "locked", 0, data
    if kind != "ok":
        return "error", 0, data
    payload = data.get("data") if isinstance(data.get("data"), dict) else {}
    groups = list(payload.get("list") or [])
    hold = 0
    for g in groups:
        try:
            g_id = int(g.get("id") or g.get("groupId") or g.get("digitalCollectionGroupId") or 0)
        except Exception:
            g_id = 0
        if g_id != int(gid):
            # some payloads use albumId / collectionId
            try:
                alt = int(g.get("albumId") or g.get("collectionId") or 0)
            except Exception:
                alt = 0
            if alt != int(gid):
                continue
        try:
            hold = int(g.get("holdNum") or g.get("quantity") or g.get("count") or 0)
        except Exception:
            hold = 0
        break
    return "ok", hold, data


def _proxy_get(
    path: str,
    bearer: str,
    *,
    proxy: str = "",
    device_id: str = "",
    timeout: float = 18.0,
) -> dict:
    base = "https://sail-api.ibox.art"
    url = base + path
    tok = bearer if str(bearer).lower().startswith("bearer ") else ("Bearer " + str(bearer))
    # 与 iboxClient 对齐：小写 device-id、按票稳定；勿带 channel；msg-id 每次可变
    did = (device_id or "").strip() or stable_device_id(bearer)
    headers = {
        "Authorization": tok,
        "Content-Type": "application/json;charset=UTF-8",
        "User-Agent": "Dart/3.11 (dart:io)",
        "accept": "application/json",
        "platform-type": "1",
        "device-id": did,
        "msg-id": str(uuid.uuid4()) + "_android",
        "app-version": "3.0.13",
        "app-version-number": "30013",
    }
    ctx = ssl.create_default_context()
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    req = urllib.request.Request(url, headers=headers, method="GET")
    try:
        if proxy:
            opener = urllib.request.build_opener(
                urllib.request.ProxyHandler({"http": proxy, "https": proxy}),
                urllib.request.HTTPSHandler(context=ctx),
            )
        else:
            opener = urllib.request.build_opener(
                urllib.request.ProxyHandler({}),
                urllib.request.HTTPSHandler(context=ctx),
            )
        with opener.open(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", "replace")
            try:
                obj = json.loads(raw)
            except Exception:
                return {"code": -1, "message": "bad json", "raw": raw[:200]}
            if isinstance(obj, dict) and obj.get("encryptKey") and obj.get("data") is not None:
                try:
                    from crawler.ibox_auth import _unwrap_ibox_body

                    obj = _unwrap_ibox_body(obj)
                except Exception as e:
                    return {"code": -1, "message": "decrypt fail: %s" % str(e)[:80]}
            return obj if isinstance(obj, dict) else {"code": -1, "message": "bad unwrap"}
    except urllib.error.HTTPError as e:
        body = ""
        try:
            body = e.read().decode("utf-8", "replace")[:200]
        except Exception:
            pass
        if e.code == 429:
            return {"code": 429, "message": "HTTP 429", "raw": body}
        return {"code": e.code, "message": "HTTP %s" % e.code, "raw": body}
    except Exception as e:
        return {"code": -1, "message": str(e)[:180]}


def _looks_like_proxy(p: str) -> bool:
    import re

    s = (p or "").strip()
    if not s.startswith("http://") and not s.startswith("https://"):
        return False
    host = s.split("://", 1)[-1]
    # ip:port or user:pass@ip:port
    if "@" in host:
        host = host.rsplit("@", 1)[-1]
    return bool(re.match(r"^\d{1,3}(?:\.\d{1,3}){3}:\d{2,5}$", host))


def _extract_via_http_proxy(url: str, proxy: str, timeout: float = 15.0) -> List[str]:
    """urllib extract through HTTP proxy (Windows-safe; no shell & splitting)."""
    from crawler.xiequ_pool import _parse_proxy_lines

    ctx = ssl.create_default_context()
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    req = urllib.request.Request(
        url,
        headers={"User-Agent": "ibox-live-crawl/1.0", "Accept": "*/*"},
        method="GET",
    )
    opener = urllib.request.build_opener(
        urllib.request.ProxyHandler({"http": proxy, "https": proxy}),
        urllib.request.HTTPSHandler(context=ctx),
    )
    with opener.open(req, timeout=timeout) as resp:
        raw = resp.read().decode("utf-8", "replace")
    return _parse_proxy_lines(raw)


def extract_proxies_sync(extract_url: str, n: int = 50) -> List[str]:
    """Pull short-TTL proxies.

    携趣常校验提取端白名单：本机未加白时走 XIEQU_EXIT_PROXY / admin1 出口提取。
    Windows 不用 shell curl（URL 里的 & 会被拆开）。
    """
    import os

    from crawler.xiequ_pool import (
        _PROXY,
        _extract_direct,
        _set_count,
        is_direct_provider,
        is_xiequ,
        last_extract_error,
    )

    url = (extract_url or "").strip()
    if not url:
        return []
    n = max(1, min(100, int(n or 50)))
    u = _set_count(url, n)
    out: List[str] = []
    last_err = ""

    # 统一出口加白后：优先本机直提；失败再走 XIEQU_EXIT_PROXY / admin1
    force_exit = (os.environ.get("WH_XIEQU_EXIT") or "").strip()
    prefer_direct = (os.environ.get("WH_XIEQU_PREFER_DIRECT") or "1").strip() not in (
        "0",
        "false",
        "no",
    )
    exit_px = force_exit or (os.environ.get("XIEQU_EXIT_PROXY") or "").strip() or _PROXY

    def _try_direct() -> List[str]:
        nonlocal last_err
        try:
            return _extract_direct(u) or []
        except Exception as e:
            last_err = str(e)[:120]
            print("[live-crawl] direct extract fail", e, flush=True)
            return []

    def _try_exit() -> List[str]:
        nonlocal last_err
        try:
            return _extract_via_http_proxy(u, exit_px) or []
        except Exception as e:
            last_err = str(e)[:120]
            print("[live-crawl] exit extract fail", e, flush=True)
            return []

    if is_direct_provider(u) and not force_exit:
        out = _try_direct()
    elif prefer_direct and not force_exit:
        out = _try_direct()
        if not out:
            out = _try_exit()
    else:
        out = _try_exit()
        if not out:
            out = _try_direct()

    cleaned = [p for p in (out or []) if _looks_like_proxy(p)]
    if not cleaned:
        msg = last_extract_error() or last_err or ("raw=%s" % ((out or [])[:2],))
        if out and not cleaned:
            msg = "filtered_invalid raw=%s" % ((out or [])[:2],)
        # surface whitelist hints
        for sample in list(out or [])[:1]:
            if "白名单" in str(sample) or "DB1" in str(sample):
                msg = str(sample)[:160]
        print("[live-crawl] extract empty", msg, flush=True)
    return cleaned
