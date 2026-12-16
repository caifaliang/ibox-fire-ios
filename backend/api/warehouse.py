# -*- coding: utf-8 -*-
"""Warehouse census API: mirror + own merge, free core metrics."""
from __future__ import annotations

import json
from datetime import datetime
from typing import Any, List, Optional

from fastapi import APIRouter, Depends, Header, HTTPException, Query
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

import models
from database import get_db
from crawler.warehouse_state import (
    census_to_dict,
    history_rows,
    job_get,
    latest_census,
    latest_census_by_name,
    pick_best_census,
)

router = APIRouter(prefix="/api/warehouse", tags=["warehouse"])

# IPA/APK 本机活扫：仅白名单网站账号可见/可拉 SSO 库
LIVEHOLD_LOCAL_ALLOW = {"15363301325"}


def _require_livehold_local_user(
    authorization: str = Header(None),
    db: Session = Depends(get_db),
) -> models.User:
    from api.auth import get_current_user

    user = get_current_user(authorization=authorization, db=db)
    uname = str(getattr(user, "username", "") or "").strip()
    if uname not in LIVEHOLD_LOCAL_ALLOW:
        raise HTTPException(status_code=403, detail="无本机活扫权限")
    return user


class QueryReq(BaseModel):
    keyword: str = ""
    gid: int = 0
    include_history: bool = True


class SeedSsoReq(BaseModel):
    sso: str = ""
    ssos: List[str] = Field(default_factory=list)
    source: str = "seed"


class MirrorRunReq(BaseModel):
    max_items: int = 0  # 0 = full open-consign catalog
    names: List[str] = Field(default_factory=list)


class OwnRunReq(BaseModel):
    max_sso: int = 100
    ibox_token: str = ""  # tech-page snipeToken / any live website iBox JWT


class HarvestReq(BaseModel):
    max_gids: int = 0  # 0 = all open consign
    pages_per_gid: int = 2
    max_resolve: int = 80
    ibox_token: str = ""


class OfferTokenReq(BaseModel):
    ibox_token: str = ""
    device_id: str = ""


class WorkerSecretReq(BaseModel):
    admin_secret: str = ""


class HarvestProgressReq(BaseModel):
    admin_secret: str = ""
    progress: dict = Field(default_factory=dict)


class OwnIngestReq(BaseModel):
    admin_secret: str = ""
    worker: str = "pc"
    ok_sso: int = 0
    locked: int = 0
    errors: int = 0
    holds: dict = Field(default_factory=dict)  # gid -> [holdNum...]
    names: dict = Field(default_factory=dict)
    circs: dict = Field(default_factory=dict)


class NextTokenReq(BaseModel):
    admin_secret: str = ""
    dead_token: str = ""
    device_id: str = ""
    # rate=2800001 短冷却移出；auth=长冷却
    reason: str = "auth"
    cool_sec: float = 0
    # 仅跳过、不冷却（已选中的干净号）
    exclude_token: str = ""
    # rate=2800001 短冷却移出；auth=长冷却
    reason: str = "auth"
    cool_sec: float = 0


class HarvestGidReportReq(BaseModel):
    admin_secret: str = ""
    worker: str = "pc"
    items: List[dict] = Field(default_factory=list)


def _require_worker_secret(secret: str = "") -> None:
    from fastapi import HTTPException
    import config

    want = str(getattr(config, "ADMIN_SECRET", "") or "").strip()
    got = (secret or "").strip()
    if not want or got != want:
        raise HTTPException(status_code=401, detail="worker secret invalid")


class WorkerProgressReq(BaseModel):
    kind: str = "harvest"  # harvest | own
    progress: dict = Field(default_factory=dict)
    admin_secret: str = ""


class OwnIngestReq(BaseModel):
    holds: dict = Field(default_factory=dict)  # gid -> [holdNum, ...]
    names: dict = Field(default_factory=dict)
    circs: dict = Field(default_factory=dict)
    ok_sso: int = 0
    locked: int = 0
    errors: int = 0
    worker: str = "pc"
    admin_secret: str = ""


def _worker_ok(admin_secret: str = "") -> bool:
    try:
        import config as _cfg
        want = str(getattr(_cfg, "ADMIN_SECRET", "") or "").strip()
    except Exception:
        want = ""
    got = (admin_secret or "").strip()
    return bool(want) and got == want


def _resolve_rows(db: Session, keyword: str = "", gid: int = 0):
    kw = (keyword or "").strip()
    g = int(gid or 0)
    if not g and kw.isdigit():
        g = int(kw)
        kw = ""
    mirror = own = live = None
    if g:
        mirror = latest_census(db, g, "mirror")
        own = latest_census(db, g, "own")
        live = latest_census(db, g, "live")
    if kw and (mirror is None or own is None or live is None or not g):
        m2 = latest_census_by_name(db, kw, "mirror")
        o2 = latest_census_by_name(db, kw, "own")
        l2 = latest_census_by_name(db, kw, "live")
        mirror = mirror or m2
        own = own or o2
        live = live or l2
        if not g:
            g = int((live or own or mirror).gid) if (live or own or mirror) else 0
            if g:
                mirror = latest_census(db, g, "mirror") or mirror
                own = latest_census(db, g, "own") or own
                live = latest_census(db, g, "live") or live
    return mirror, own, live, g, kw


def _pick_query_census(mirror, own, live):
    """Prefer fresh live scan when it has open-hold samples; else own/mirror."""
    if live is not None and int(live.holder_count or 0) > 0:
        return live, "live"
    if live is not None and int(live.sample_user_count or 0) > 0 and own is None and mirror is None:
        return live, "live"
    best, src = pick_best_census(mirror, own)
    return best, src


def _candidates(db: Session, keyword: str, limit: int = 12) -> List[str]:
    kw = (keyword or "").strip()
    if not kw or len(kw) < 1:
        return []
    rows = (
        db.query(models.WarehouseCensus.name)
        .filter(models.WarehouseCensus.name.contains(kw))
        .distinct()
        .limit(limit)
        .all()
    )
    names = [r[0] for r in rows if r and r[0]]
    if len(names) < limit:
        for r in (
            db.query(models.CollectionGroup.name)
            .filter(models.CollectionGroup.name.contains(kw))
            .limit(limit)
            .all()
        ):
            if r[0] and r[0] not in names:
                names.append(r[0])
    return names[:limit]


@router.post("/query")
def warehouse_query(req: QueryReq, db: Session = Depends(get_db)):
    kw = (req.keyword or "").strip()
    gid = int(req.gid or 0)
    if not kw and not gid:
        return {"ok": False, "message": "请输入藏品名或 ID", "query_status": "no_match"}

    mirror, own, live, g, kw2 = _resolve_rows(db, kw, gid)
    best, src = _pick_query_census(mirror, own, live)
    if best is None:
        cands = _candidates(db, kw or str(gid))
        if len(cands) > 1:
            return {
                "ok": True,
                "message": "匹配到多个藏品，请选择",
                "query_status": "multiple_matches",
                "candidates": cands,
            }
        if len(cands) == 1:
            mirror, own, live, g, _ = _resolve_rows(db, cands[0], 0)
            best, src = _pick_query_census(mirror, own, live)
        if best is None:
            return {"ok": True, "message": "未匹配到藏品", "query_status": "no_match"}

    data = census_to_dict(best)
    data["data_source"] = src
    data["sources_available"] = {
        "mirror": bool(mirror),
        "own": bool(own),
        "live": bool(live),
        "mirror_sample": int(mirror.sample_user_count or 0) if mirror else 0,
        "own_sample": int(own.sample_user_count or 0) if own else 0,
        "live_sample": int(live.sample_user_count or 0) if live else 0,
    }
    if req.include_history:
        data["history_stats"] = history_rows(db, int(best.gid), limit=40)
    return {
        "ok": True,
        "message": "查询成功",
        "query_status": "success",
        "data": data,
    }


@router.get("/query")
def warehouse_query_get(
    keyword: str = "",
    gid: int = 0,
    include_history: bool = True,
    db: Session = Depends(get_db),
):
    return warehouse_query(QueryReq(keyword=keyword, gid=gid, include_history=include_history), db)


@router.get("/history")
def warehouse_history(
    collection_id: str = "",
    collection_name: str = "",
    gid: int = 0,
    db: Session = Depends(get_db),
):
    g = int(gid or 0)
    if not g and collection_id and str(collection_id).isdigit():
        g = int(collection_id)
    if not g and collection_name:
        row = latest_census_by_name(db, collection_name) or latest_census_by_name(db, collection_name, "mirror")
        if row:
            g = int(row.gid)
    if not g:
        return {"ok": False, "message": "缺少 collection_id / name"}
    name = collection_name
    cens = latest_census(db, g) or latest_census(db, g, "mirror") or latest_census(db, g, "own")
    if cens:
        name = cens.name or name
    stats = history_rows(db, g, limit=60)
    return {
        "ok": True,
        "message": "获取成功",
        "data": {
            "collection_id": str(g),
            "collection_name": name or "",
            "history_stats": stats,
            "snapshot_time": stats[-1]["time"] if stats else None,
        },
    }


@router.get("/segments")
def warehouse_segments(db: Session = Depends(get_db)):
    rows = db.query(models.WarehouseSegmentCache).order_by(models.WarehouseSegmentCache.segment_id.asc()).all()
    segs = []
    snap = ""
    for r in rows:
        snap = snap or (r.warehouse_snapshot_time or "")
        segs.append({
            "segment_id": r.segment_id,
            "name": r.name,
            "star_1_count": r.star_1_count,
            "star_1_delta": r.star_1_delta,
            "star_2_count": r.star_2_count,
            "star_2_delta": r.star_2_delta,
            "star_3_count": r.star_3_count,
            "star_3_delta": r.star_3_delta,
            "star_4_count": r.star_4_count,
            "star_4_delta": r.star_4_delta,
            "star_5_count": r.star_5_count,
            "star_5_delta": r.star_5_delta,
        })
    # Fallback: derive star counts from latest mirror census if cache empty
    if not segs:
        # group by star from latest mirror rows (approximate)
        latest_ids = (
            db.query(models.WarehouseCensus.gid, models.WarehouseCensus.star_level)
            .filter(models.WarehouseCensus.source == "mirror")
            .order_by(models.WarehouseCensus.snapshot_at.desc())
            .limit(500)
            .all()
        )
        counts = {i: 0 for i in range(1, 6)}
        seen = set()
        for gid, star in latest_ids:
            if gid in seen:
                continue
            seen.add(gid)
            s = int(star or 0)
            if 1 <= s <= 5:
                counts[s] += 1
        segs = [{
            "segment_id": "all",
            "name": "全部(自算)",
            "star_1_count": counts[1],
            "star_1_delta": 0,
            "star_2_count": counts[2],
            "star_2_delta": 0,
            "star_3_count": counts[3],
            "star_3_delta": 0,
            "star_4_count": counts[4],
            "star_4_delta": 0,
            "star_5_count": counts[5],
            "star_5_delta": 0,
        }]
    return {
        "ok": True,
        "message": "获取成功",
        "segments": segs,
        "warehouse_snapshot_time": snap,
    }


@router.get("/progress")
def warehouse_progress(db: Session = Depends(get_db)):
    from sqlalchemy import func as sa_func

    mirror = job_get(db, "mirror_progress")
    own = job_get(db, "own_progress")
    harvest = job_get(db, "harvest_progress")
    harvest_lanes = job_get(db, "harvest_lanes") or {}
    iboxjk = job_get(db, "iboxjk_points_meta")
    pool_n = db.query(models.WarehouseSsoPool).count()
    locked_n = (
        db.query(models.WarehouseSsoPool)
        .filter(models.WarehouseSsoPool.locked == 1)
        .count()
    )
    source_rows = (
        db.query(models.WarehouseSsoPool.source, sa_func.count())
        .group_by(models.WarehouseSsoPool.source)
        .all()
    )
    by_source = {str(s or "unknown"): int(c or 0) for s, c in source_rows}
    census_n = db.query(models.WarehouseCensus).count()
    own_n = (
        db.query(models.WarehouseCensus)
        .filter(models.WarehouseCensus.source == "own")
        .count()
    )
    open_n = (
        db.query(models.CollectionIndex)
        .filter(models.CollectionIndex.consignment_status == 1)
        .count()
    )
    return {
        "ok": True,
        "primary": "mirror_then_own",
        "mirror": mirror,
        "own": own,
        "harvest": harvest,
        "harvest_lanes": harvest_lanes,
        "presence_seed": job_get(db, "presence_seed_meta"),
        "live_crawl": job_get(db, "live_crawl_progress"),
        "iboxjk_crawler": (iboxjk or {}).get("crawler_progress_latest"),
        "sso_pool_size": pool_n,
        "sso_pool_locked": locked_n,
        "sso_by_source": by_source,
        "census_rows": census_n,
        "own_census_rows": own_n,
        "open_consign_n": open_n,
        "egress": "harvest=本机; own=广州/admin1; S1仅库+API（WH_CRAWL_ON_S1）",
        "crawl_on_s1": __import__("os").environ.get("WH_CRAWL_ON_S1", "0"),
        "note": "爬虫在本机/广州；香港只收 seed / ingest",
    }


@router.post("/seed-sso")
def warehouse_seed_sso(req: SeedSsoReq, db: Session = Depends(get_db)):
    from crawler.warehouse_crawler import seed_sso

    items = list(req.ssos or [])
    if req.sso:
        items.append(req.sso)
    n = 0
    for s in items:
        if seed_sso(db, s, source=(req.source or "seed")):
            n += 1
    db.commit()
    # also append to queue for crawler bootstrap
    state = job_get(db, "sso_seed_queue")
    q = list(state.get("items") or [])
    for s in items:
        s = str(s or "").strip()
        if s and s not in q:
            q.append(s)
    from crawler.warehouse_state import job_set
    job_set(db, "sso_seed_queue", {"items": q[-5000:]})
    return {"ok": True, "seeded": n, "pool_size": db.query(models.WarehouseSsoPool).count()}


@router.post("/mirror/run")
def warehouse_mirror_run(req: MirrorRunReq):
    from crawler.warehouse_mirror import run_mirror_once
    import threading

    # 0 = full open-consign; hard cap 3000 for safety
    raw = int(req.max_items if req.max_items is not None else 0)
    max_items = 0 if raw <= 0 else max(1, min(3000, raw))
    names = [str(x).strip() for x in (req.names or []) if str(x).strip()]

    def _bg():
        print("[warehouse] mirror run", run_mirror_once(max_items=max_items, names=names or None), flush=True)

    threading.Thread(target=_bg, daemon=True, name="wh-mirror-once").start()
    return {
        "ok": True,
        "message": "镜像同步已启动（开寄售全量）" if max_items == 0 and not names else "镜像同步已启动",
        "max_items": max_items,
        "names": names,
    }


@router.post("/mirror/fill")
def warehouse_mirror_fill():
    """补齐开寄售缺口：优先 history?collection_id=，再慢速 query 扫尾。"""
    from crawler.warehouse_mirror import fill_mirror_gaps
    import threading

    def _bg():
        print("[warehouse] mirror fill", fill_mirror_gaps(only_open_consign=True), flush=True)

    threading.Thread(target=_bg, daemon=True, name="wh-mirror-fill").start()
    return {"ok": True, "message": "缺口补齐已启动（history by gid → query 扫尾）"}


@router.post("/offer-token")
def warehouse_offer_token(req: OfferTokenReq):
    """Cache a live tech-page iBox token for background harvest/own."""
    from crawler.warehouse_crawler import cache_live_token, smoke_bearer

    tok = (req.ibox_token or "").strip()
    if not tok:
        return {"ok": False, "message": "缺少 ibox_token"}
    ok = cache_live_token(tok)
    return {
        "ok": ok,
        "message": "已采纳网站 token" if ok else "token 无效（sail 401）",
        "smoke": smoke_bearer(tok if tok.lower().startswith("bearer ") else "Bearer " + tok, req.device_id or ""),
    }


@router.post("/own/run")
def warehouse_own_run(req: OwnRunReq):
    from crawler.warehouse_crawler import run_own_round, cache_live_token
    from crawler.warehouse_worker_ingest import crawl_on_s1_enabled
    import os
    import threading

    max_sso = max(1, min(5000, int(req.max_sso or 100)))
    tok = (req.ibox_token or "").strip()
    if tok:
        cache_live_token(tok)

    if not crawl_on_s1_enabled():
        return {
            "ok": True,
            "queued": False,
            "crawl_on_s1": False,
            "message": "S1 已关闭本机爬仓；请用本机/广州 worker（/api/warehouse/worker/*）",
            "max_sso": max_sso,
            "token_offered": bool(tok),
        }

    def _bg():
        if tok:
            os.environ["WH_IBOX_TOKEN"] = tok
        try:
            print("[warehouse] own run", run_own_round(max_sso=max_sso), flush=True)
        finally:
            os.environ.pop("WH_IBOX_TOKEN", None)

    threading.Thread(target=_bg, daemon=True, name="wh-own-once").start()
    return {"ok": True, "message": "自扫已启动（S1 兼容路径）", "max_sso": max_sso, "token_offered": bool(tok)}


@router.post("/harvest")
def warehouse_harvest_run(req: HarvestReq):
    """Harvest seller SSO — default off on S1; use PC worker."""
    from crawler.warehouse_sso_harvest import harvest_open_consign_ssos
    from crawler.warehouse_crawler import cache_live_token
    from crawler.warehouse_worker_ingest import crawl_on_s1_enabled
    import os
    import threading

    max_gids = int(req.max_gids or 0)
    pages = max(1, min(5, int(req.pages_per_gid or 2)))
    max_resolve = max(0, min(500, int(req.max_resolve or 80)))
    tok = (req.ibox_token or "").strip()
    if tok:
        cache_live_token(tok)

    if not crawl_on_s1_enabled():
        return {
            "ok": True,
            "queued": False,
            "crawl_on_s1": False,
            "message": "S1 已关闭挂单收割；请在本机跑 ops/warehouse_pc_worker.py",
            "max_gids": max_gids,
            "pages_per_gid": pages,
            "token_offered": bool(tok),
        }

    def _bg():
        if tok:
            os.environ["WH_IBOX_TOKEN"] = tok
        try:
            print(
                "[warehouse] harvest",
                harvest_open_consign_ssos(
                    max_gids=max_gids,
                    pages_per_gid=pages,
                    max_resolve=max_resolve,
                ),
                flush=True,
            )
        finally:
            os.environ.pop("WH_IBOX_TOKEN", None)

    threading.Thread(target=_bg, daemon=True, name="wh-harvest-once").start()
    return {
        "ok": True,
        "message": "SSO 收割已启动（S1 兼容路径）",
        "max_gids": max_gids,
        "pages_per_gid": pages,
        "token_offered": bool(tok),
    }


def _prioritize_open_gids(db: Session, rows: list, limit: int = 800) -> list:
    """Prefer never-scanned / previously yielding SSOs; demote zero-yield & high-anon."""
    from datetime import datetime as _dt

    stats = job_get(db, "harvest_gid_stats") or {}
    now = _dt.utcnow().timestamp()
    scored = []
    for r in rows:
        gid = int(r[0])
        name = str(r[1] or "")
        st = stats.get(str(gid)) or {}
        seeded = int(st.get("seeded_total") or 0)
        rounds = int(st.get("rounds") or 0)
        anon = int(st.get("anon_total") or 0)
        named = int(st.get("named_total") or 0)
        last_seeded = int(st.get("last_seeded") or 0)
        skip_until = float(st.get("skip_until") or 0)
        if skip_until and now < skip_until:
            score = -1000.0
        elif rounds <= 0:
            score = 1000.0 + gid / 1e9  # 从未扫：优先，新 id 略靠前
        else:
            score = 0.0
            score += min(80.0, seeded * 4.0)  # 曾经产出过
            score += min(40.0, last_seeded * 8.0)  # 上轮有新入库
            if last_seeded == 0 and rounds >= 2:
                score -= 60.0  # 连续空转降权
            total_seen = anon + named
            if total_seen > 0 and anon / max(1, total_seen) >= 0.85 and seeded == 0:
                score -= 80.0  # 高匿名且无产出
            score += (gid % 97) / 100.0  # 轻微打散，避免永远同一批
        scored.append((score, {"id": gid, "name": name, "score": round(score, 2)}))
    scored.sort(key=lambda x: (-x[0], -x[1]["id"]))
    return [x[1] for x in scored[: max(1, int(limit))]]


@router.post("/worker/bootstrap")
def warehouse_worker_bootstrap(req: WorkerSecretReq, db: Session = Depends(get_db)):
    """PC/GZ worker 拉取开寄售 gid + 日活有效票 + SSO 池（需 admin_secret）。"""
    _require_worker_secret(req.admin_secret)
    from crawler.warehouse_token_pool import list_presence_tokens, pick_live_token

    rows = (
        db.query(models.CollectionIndex.id, models.CollectionIndex.name)
        .filter(models.CollectionIndex.consignment_status == 1)
        .order_by(models.CollectionIndex.id.desc())
        .limit(800)
        .all()
    )
    gids = _prioritize_open_gids(db, rows, limit=800)
    picked = pick_live_token(min_left_s=120, smoke=True)
    tok = str(picked.get("token") or "") if picked.get("ok") else ""
    if not tok:
        tok = str((job_get(db, "warehouse_live_token") or {}).get("token") or "")
    pool = [
        r.sso
        for r in (
            db.query(models.WarehouseSsoPool)
            .filter(models.WarehouseSsoPool.locked == 0)
            .order_by(models.WarehouseSsoPool.seen_count.desc())
            .limit(500)
            .all()
        )
    ]
    cands = list_presence_tokens(min_left_s=120, limit=40)
    return {
        "ok": True,
        "open_gids": gids,
        "token": tok,
        "token_meta": {
            "ok": bool(tok),
            "source": picked.get("source") if picked.get("ok") else "",
            "uid": picked.get("uid") if picked.get("ok") else None,
            "left_s": picked.get("left_s") if picked.get("ok") else None,
            "presence_candidates": len(cands),
        },
        "sso_pool": pool,
        "sso_pool_size": db.query(models.WarehouseSsoPool).count(),
    }


@router.post("/worker/next-token")
def warehouse_worker_next_token(req: NextTokenReq):
    """当前票过期/401/频控时换下一张日活有效票；烫号按 reason 冷却移出共享池。"""
    _require_worker_secret(req.admin_secret)
    from crawler.warehouse_token_pool import cool_snapshot, rotate_live_token

    cool = float(req.cool_sec or 0) or None
    picked = rotate_live_token(
        dead_token=(req.dead_token or "").strip(),
        device_id=(req.device_id or "").strip(),
        min_left_s=90,
        reason=(req.reason or "auth"),
        cool_sec=cool,
        exclude_token=(req.exclude_token or "").strip(),
    )
    if not picked.get("ok"):
        return {
            "ok": False,
            "message": picked.get("message") or "no token",
            "tried": picked.get("tried"),
            "cool": picked.get("cool") or cool_snapshot(),
        }
    return {
        "ok": True,
        "token": picked.get("token"),
        "uid": picked.get("uid"),
        "left_s": picked.get("left_s"),
        "source": picked.get("source"),
        "tried": picked.get("tried"),
        "cool": picked.get("cool") or cool_snapshot(),
    }


@router.post("/worker/harvest-progress")
def warehouse_worker_harvest_progress(req: HarvestProgressReq, db: Session = Depends(get_db)):
    _require_worker_secret(req.admin_secret)
    from crawler.warehouse_state import job_get, job_set

    prog = dict(req.progress or {})
    worker = str(prog.get("worker") or "pc").strip() or "pc"
    prog["worker"] = worker
    # 多路并行：每路单独存，并保留一份最新作主进度
    job_set(db, f"harvest_progress_{worker}", prog)
    job_set(db, "harvest_progress", prog)
    lanes = dict(job_get(db, "harvest_lanes") or {})
    lanes[worker] = prog
    job_set(db, "harvest_lanes", lanes)
    return {"ok": True}


@router.post("/worker/harvest-gid-report")
def warehouse_worker_harvest_gid_report(req: HarvestGidReportReq, db: Session = Depends(get_db)):
    """Merge per-GID harvest stats for next-round scheduling."""
    _require_worker_secret(req.admin_secret)
    from crawler.warehouse_state import job_get, job_set
    from datetime import datetime as _dt

    stats = dict(job_get(db, "harvest_gid_stats") or {})
    now = _dt.utcnow()
    now_ts = now.timestamp()
    skip_empty_h = float(__import__("os").environ.get("WH_GID_SKIP_EMPTY_HOURS", "6"))
    for it in req.items or []:
        if not isinstance(it, dict):
            continue
        try:
            gid = int(it.get("gid") or 0)
        except Exception:
            gid = 0
        if not gid:
            continue
        key = str(gid)
        cur = dict(stats.get(key) or {})
        seeded = int(it.get("seeded") or 0)
        anon = int(it.get("anon") or 0)
        named = int(it.get("named") or 0)
        cur["rounds"] = int(cur.get("rounds") or 0) + 1
        cur["seeded_total"] = int(cur.get("seeded_total") or 0) + seeded
        cur["anon_total"] = int(cur.get("anon_total") or 0) + anon
        cur["named_total"] = int(cur.get("named_total") or 0) + named
        cur["last_seeded"] = seeded
        cur["last_at"] = now.strftime("%Y-%m-%d %H:%M:%S")
        cur["last_worker"] = str(req.worker or "pc")
        # 连续空转且高匿名 → 跳过数小时
        if seeded <= 0 and cur["rounds"] >= 2:
            total = int(cur["anon_total"]) + int(cur["named_total"])
            if total >= 8 and int(cur["anon_total"]) / max(1, total) >= 0.8:
                cur["skip_until"] = now_ts + skip_empty_h * 3600
            elif cur["rounds"] >= 3 and int(cur.get("seeded_total") or 0) == 0:
                cur["skip_until"] = now_ts + skip_empty_h * 3600
        elif seeded > 0:
            cur["skip_until"] = 0
        stats[key] = cur
    # 防止无限膨胀
    if len(stats) > 5000:
        items = sorted(
            stats.items(),
            key=lambda kv: str((kv[1] or {}).get("last_at") or ""),
            reverse=True,
        )
        stats = dict(items[:4000])
    job_set(db, "harvest_gid_stats", stats)
    return {"ok": True, "tracked": len(stats)}


@router.post("/seed-presence")
def warehouse_seed_presence(req: WorkerSecretReq, db: Session = Depends(get_db)):
    """从日活 presence JWT 抽取 ssoUserId 入库（不打盘口，无 429）。"""
    _require_worker_secret(req.admin_secret)
    import base64
    import time
    from crawler.warehouse_crawler import seed_sso

    now = int(time.time())
    ssos = []
    dec_err = 0
    rows = (
        db.query(models.IboxPresence)
        .filter(models.IboxPresence.ibox_token_enc.isnot(None), models.IboxPresence.ibox_token_enc != "")
        .order_by(models.IboxPresence.id.desc())
        .limit(800)
        .all()
    )
    try:
        from api.ibox_token_crypto import decrypt_ibox_token
    except Exception as e:
        return {"ok": False, "message": f"decrypt import fail: {e}"}

    for row in rows:
        try:
            tok = decrypt_ibox_token(row.ibox_token_enc or "") or ""
            raw = tok[7:] if str(tok).lower().startswith("bearer ") else str(tok)
            if raw.count(".") < 2:
                dec_err += 1
                continue
            part = raw.split(".")[1]
            part += "=" * ((4 - len(part) % 4) % 4)
            claims = json.loads(base64.urlsafe_b64decode(part.encode()).decode("utf-8", "replace"))
            if int(claims.get("exp") or 0) < now - 120:
                continue
            s = str(claims.get("ssoUserId") or "").strip()
            if len(s) >= 8:
                ssos.append(s)
        except Exception:
            dec_err += 1
            continue

    uniq = list(set(ssos))
    n = 0
    for s in uniq:
        if seed_sso(db, s, source="presence_jwt"):
            n += 1
    db.commit()
    from crawler.warehouse_state import job_set

    job_set(
        db,
        "presence_seed_meta",
        {
            "at": datetime.utcnow().strftime("%Y-%m-%d %H:%M:%S"),
            "unique": len(uniq),
            "seeded_new": n,
            "decrypt_err": dec_err,
            "rows": len(rows),
        },
    )
    return {
        "ok": True,
        "unique": len(uniq),
        "seeded_new": n,
        "decrypt_err": dec_err,
        "pool_size": db.query(models.WarehouseSsoPool).count(),
    }


@router.post("/worker/own-ingest")
def warehouse_worker_own_ingest(req: OwnIngestReq):
    _require_worker_secret(req.admin_secret)
    from crawler.warehouse_worker_ingest import ingest_own_holds

    return ingest_own_holds(
        holds=req.holds or {},
        names=req.names or {},
        circs=req.circs or {},
        ok_sso=int(req.ok_sso or 0),
        locked=int(req.locked or 0),
        errors=int(req.errors or 0),
        worker=str(req.worker or "pc"),
    )


@router.get("/summary")
def warehouse_summary(gid: int = 0, name: str = "", db: Session = Depends(get_db)):
    """Compact summary for Detail page."""
    mirror, own, live, g, _ = _resolve_rows(db, name, gid)
    best, src = _pick_query_census(mirror, own, live)
    if not best:
        return {"ok": False, "message": "暂无普查数据"}
    d = census_to_dict(best)
    return {
        "ok": True,
        "data": {
            "gid": int(best.gid),
            "name": d["collection_name"],
            "holder_count": d["holder_count"],
            "total_holding": d["total_holding"],
            "avg_holding_per_user": d["avg_holding_per_user"],
            "sample_user_count": d["sample_user_count"],
            "star_level": d["star_level"],
            "circulation_num": d["circulation_num"],
            "source": src,
            "snapshot_updated_at": d["snapshot_updated_at"],
        },
    }


class LiveCrawlStartReq(BaseModel):
    gid: int = 0
    keyword: str = ""
    max_sso: int = 500
    ibox_token: str = ""
    force: bool = False


class LiveCrawlClaimReq(BaseModel):
    admin_secret: str = ""
    worker: str = "pc"
    batch_size: int = 100
    token_lanes: int = 0  # 0=全部活票，不设上限


class LiveCrawlReportReq(BaseModel):
    admin_secret: str = ""
    worker: str = "pc"
    job_id: str = ""
    holds: List[int] = Field(default_factory=list)
    locked_ssos: List[str] = Field(default_factory=list)
    ok: int = 0
    locked: int = 0
    rate: int = 0
    errors: int = 0
    proxy_pool: int = 0
    done_delta: int = 0
    finished: bool = False
    error_text: str = ""


class LocalLiveFinalizeReq(BaseModel):
    gid: int = 0
    name: str = ""
    holds: List[int] = Field(default_factory=list)
    ok: int = 0
    locked: int = 0
    rate: int = 0
    errors: int = 0
    done: int = 0
    total: int = 0
    locked_ssos: List[str] = Field(default_factory=list)
    stopped: bool = False


@router.get("/sso-pool")
def warehouse_sso_pool(
    limit: int = Query(2000, ge=1, le=10000),
    unlocked_only: bool = Query(True),
    db: Session = Depends(get_db),
    user: models.User = Depends(_require_livehold_local_user),
):
    """IPA 本机活扫：下发 SSO 地址库（需白名单账号）。"""
    q = db.query(models.WarehouseSsoPool)
    if unlocked_only:
        q = q.filter(models.WarehouseSsoPool.locked == 0)
    rows = (
        q.order_by(models.WarehouseSsoPool.seen_count.desc())
        .limit(int(limit))
        .all()
    )
    ssos = [str(r.sso) for r in rows if r.sso]
    return {
        "ok": True,
        "ssos": ssos,
        "count": len(ssos),
        "pool_size": db.query(models.WarehouseSsoPool).count(),
        "user": str(user.username or ""),
    }


@router.post("/local-live/finalize")
def warehouse_local_live_finalize(
    req: LocalLiveFinalizeReq,
    db: Session = Depends(get_db),
    user: models.User = Depends(_require_livehold_local_user),
):
    """IPA 本机活扫结束：把持仓样本落成 live/own 普查，供查询页匹配。"""
    from crawler.warehouse_live_crawl import finalize_live_census
    from crawler.warehouse_live_crawl import empty_progress, set_progress

    gid = int(req.gid or 0)
    if not gid:
        return {"ok": False, "message": "缺少 gid"}

    for s in req.locked_ssos or []:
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

    prog = empty_progress()
    prog.update(
        {
            "status": "stopping" if req.stopped else "running",
            "job_id": "local_%s_%s" % (gid, int(datetime.utcnow().timestamp())),
            "gid": gid,
            "name": str(req.name or ""),
            "total": int(req.total or 0),
            "done": int(req.done or 0),
            "ok": int(req.ok or 0),
            "locked": int(req.locked or 0),
            "rate": int(req.rate or 0),
            "errors": int(req.errors or 0),
            "holds": [int(x) for x in (req.holds or []) if int(x or 0) > 0],
            "worker": "ipa:%s" % str(user.username or ""),
            "stop_requested": bool(req.stopped),
            "message": "本机活扫收尾",
        }
    )
    set_progress(db, prog)
    fin = finalize_live_census(db, prog, stopped=bool(req.stopped))
    return {"ok": True, "finalize": fin, "progress": job_get(db, "live_crawl_progress")}


@router.post("/live-crawl/start")
def warehouse_live_crawl_start(req: LiveCrawlStartReq, db: Session = Depends(get_db)):
    """Queue a per-GID live crawl for PC worker (SSO pool × dynamic proxy)."""
    from crawler.warehouse_crawler import cache_live_token
    from crawler.warehouse_live_crawl import resolve_gid_name, start_job

    tok = (req.ibox_token or "").strip()
    if tok:
        cache_live_token(tok)

    gid, name = resolve_gid_name(db, int(req.gid or 0), req.keyword or "")
    if not gid:
        # fall back to census / index resolve used by query
        mirror, own, live, g, _ = _resolve_rows(db, req.keyword or "", int(req.gid or 0))
        gid = int(g or 0)
        if live or own or mirror:
            name = str((live or own or mirror).name or "")
    if not gid:
        return {"ok": False, "message": "请先选择有效藏品 GID"}
    return start_job(
        db,
        gid=gid,
        name=name,
        max_sso=int(req.max_sso or 500),
        force=bool(req.force),
    )


@router.get("/live-crawl/progress")
def warehouse_live_crawl_progress(db: Session = Depends(get_db)):
    from crawler.warehouse_live_crawl import get_progress

    return {"ok": True, "progress": get_progress(db)}


@router.post("/live-crawl/stop")
def warehouse_live_crawl_stop(db: Session = Depends(get_db)):
    """用户停止当前持仓活扫；worker 收尾并保存已扫结果。"""
    from crawler.warehouse_live_crawl import stop_job

    return stop_job(db, reason="用户停止")


@router.post("/worker/live-crawl-claim")
def warehouse_live_crawl_claim(req: LiveCrawlClaimReq, db: Session = Depends(get_db)):
    _require_worker_secret(req.admin_secret)
    from crawler.warehouse_live_crawl import claim_batch

    return claim_batch(
        db,
        worker=str(req.worker or "pc"),
        batch_size=int(req.batch_size or 100),
        token_lanes=int(req.token_lanes or 0),
    )


@router.post("/worker/live-crawl-report")
def warehouse_live_crawl_report(req: LiveCrawlReportReq, db: Session = Depends(get_db)):
    _require_worker_secret(req.admin_secret)
    from crawler.warehouse_live_crawl import apply_report

    return apply_report(
        db,
        job_id=str(req.job_id or ""),
        worker=str(req.worker or "pc"),
        holds=list(req.holds or []),
        locked_ssos=list(req.locked_ssos or []),
        ok=int(req.ok or 0),
        locked=int(req.locked or 0),
        rate=int(req.rate or 0),
        errors=int(req.errors or 0),
        proxy_pool=int(req.proxy_pool or 0),
        done_delta=int(req.done_delta or 0),
        finished=bool(req.finished),
        error_text=str(req.error_text or ""),
    )
