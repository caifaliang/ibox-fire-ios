# -*- coding: utf-8 -*-
"""本机活扫 worker：易代理 IP × 多活票车道 × SSO 池。

模型（避免单票「用户行为异常」）：
  - N 张活票 = N 条车道并行
  - 每车道内部串行，间隔 WH_LIVE_REQ_GAP（默认 0.7s）
  - 某票频控 → 仅冷却该票，其它车道继续
  - 坏代理只换 IP

环境：
  WH_XIEQU_URL / WH_API_BASE / WH_ADMIN_SECRET
  WH_LIVE_TOKEN_LANES  0=不设上限（默认），有多少活票开多少车道；>0 才截断
  WH_LIVE_REQ_GAP      单票请求间隔，默认 0.7
  WH_LIVE_EXTRACT_N    默认 20
  WH_LIVE_BATCH        默认 60
"""
from __future__ import annotations

import json
import os
import ssl
import sys
import threading
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from typing import Any, Dict, List, Optional, Tuple

HERE = os.path.dirname(os.path.abspath(__file__))
BACKEND = os.path.dirname(HERE)
if BACKEND not in sys.path:
    sys.path.insert(0, BACKEND)

API = (os.environ.get("WH_API_BASE") or "http://127.0.0.1:18003").rstrip("/")
SECRET = (os.environ.get("WH_ADMIN_SECRET") or "").strip()
XIEQU_URL = (os.environ.get("WH_XIEQU_URL") or "").strip()
WORKER = (os.environ.get("WH_WORKER_NAME") or "pc").strip() or "pc"
# 0 = 不设上限，claim 侧按全部活票下发
TOKEN_LANES = max(0, int(os.environ.get("WH_LIVE_TOKEN_LANES") or "0"))
EXTRACT_N = max(5, min(100, int(os.environ.get("WH_LIVE_EXTRACT_N") or "20")))
BATCH = max(8, min(300, int(os.environ.get("WH_LIVE_BATCH") or "60")))
POLL_SEC = max(3, int(os.environ.get("WH_LIVE_POLL_SEC") or "8"))
PROXY_TTL = max(10, int(os.environ.get("WH_LIVE_PROXY_TTL") or "55"))
REQ_GAP = max(0.3, float(os.environ.get("WH_LIVE_REQ_GAP") or "0.7"))
TOKEN_COOL_S = max(60.0, float(os.environ.get("WH_LIVE_TOKEN_COOL") or "200"))
PROXY_RETRY = max(1, min(3, int(os.environ.get("WH_LIVE_PROXY_RETRY") or "2")))

CTX = ssl.create_default_context()
CTX.check_hostname = False
CTX.verify_mode = ssl.CERT_NONE

_proxy_lock = threading.Lock()
_proxy_pool: List[Tuple[str, float]] = []
_extract_lock = threading.Lock()


def api_post(path: str, body: dict) -> dict:
    data = json.dumps(body, ensure_ascii=False).encode()
    req = urllib.request.Request(
        API + path,
        data=data,
        headers={"Content-Type": "application/json", "accept": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, context=CTX, timeout=90) as resp:
        return json.loads(resp.read().decode("utf-8", "replace"))


def api_get(path: str) -> dict:
    req = urllib.request.Request(
        API + path,
        headers={"accept": "application/json"},
        method="GET",
    )
    with urllib.request.urlopen(req, context=CTX, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8", "replace"))


def _refill_proxies(min_need: int = 10) -> int:
    global _proxy_pool
    from crawler.warehouse_live_crawl import extract_proxies_sync

    now = time.time()
    with _proxy_lock:
        _proxy_pool = [(p, exp) for p, exp in _proxy_pool if exp > now + 2]
        have = len(_proxy_pool)
        if have >= min_need:
            return have
    if not XIEQU_URL:
        return have
    with _extract_lock:
        now = time.time()
        with _proxy_lock:
            _proxy_pool = [(p, exp) for p, exp in _proxy_pool if exp > now + 2]
            have = len(_proxy_pool)
            if have >= min_need:
                return have
        fresh = extract_proxies_sync(XIEQU_URL, n=EXTRACT_N)
        exp = time.time() + PROXY_TTL
        with _proxy_lock:
            for p in fresh:
                if p:
                    _proxy_pool.append((p, exp))
            n = len(_proxy_pool)
        print("[live] extract", len(fresh), "pool", n, flush=True)
        return n


def _take_proxy() -> str:
    now = time.time()
    with _proxy_lock:
        while _proxy_pool:
            p, exp = _proxy_pool.pop(0)
            if exp > now + 1:
                return p
    _refill_proxies(min_need=max(8, 20))
    with _proxy_lock:
        while _proxy_pool:
            p, exp = _proxy_pool.pop(0)
            if exp > now + 1:
                return p
    return ""


def _recycle_proxy(proxy: str) -> None:
    if not proxy:
        return
    with _proxy_lock:
        _proxy_pool.append((proxy, time.time() + min(20, PROXY_TTL)))


def _norm_tok(tok: str) -> str:
    t = (tok or "").strip()
    return t[7:].strip() if t.lower().startswith("bearer ") else t


def _proxy_dead_msg(payload: Any) -> bool:
    msg = str((payload or {}).get("message") or "") if isinstance(payload, dict) else str(payload or "")
    return any(
        h in msg
        for h in (
            "407",
            "Proxy Authentication",
            "Tunnel connection failed",
            "timed out",
            "Remote end closed",
            "Connection reset",
            "IncompleteRead",
        )
    )


def _replace_token(dead: str, reason: str = "auth") -> Optional[Dict[str, Any]]:
    try:
        from crawler.warehouse_live_crawl import stable_device_id

        r = api_post(
            "/api/warehouse/worker/next-token",
            {
                "admin_secret": SECRET,
                "dead_token": dead or "",
                "reason": reason or "auth",
            },
        )
        if r.get("ok") and r.get("token"):
            tok = _norm_tok(str(r["token"]))
            return {
                "token": tok,
                "uid": r.get("uid"),
                "device_id": stable_device_id(tok),
                "last_fire": 0.0,
                "cool_until": 0.0,
                "lock": threading.Lock(),
            }
    except Exception as e:
        print("[live] next-token err", e, flush=True)
    return None


def _lane_pace(lane: Dict[str, Any]) -> bool:
    """Wait for per-lane gap. Return False if lane still cooling."""
    now = time.time()
    cool = float(lane.get("cool_until") or 0)
    if cool > now:
        return False
    wait = REQ_GAP - (now - float(lane.get("last_fire") or 0))
    if wait > 0:
        time.sleep(wait)
    lane["last_fire"] = time.time()
    return True


def _one_sso_on_lane(lane: Dict[str, Any], sso: str, gid: int) -> Dict[str, Any]:
    from crawler.warehouse_live_crawl import fetch_hold_for_gid
    from crawler.warehouse_rate_limit import note_rate_hit, note_success

    with lane["lock"]:
        if not _lane_pace(lane):
            # 冷却中：短等后若仍冷却则记 rate，让上层可重分配（本批直接记 rate）
            left = float(lane.get("cool_until") or 0) - time.time()
            if left > 0:
                time.sleep(min(left, 3.0))
            if float(lane.get("cool_until") or 0) > time.time():
                return {"status": "rate", "sso": sso, "hold": 0, "reason": "lane_cool"}
            lane["last_fire"] = time.time()

        bearer = str(lane.get("token") or "")
        if not bearer:
            return {"status": "error", "sso": sso, "hold": 0, "reason": "no_token"}

        last = {"status": "error", "sso": sso, "hold": 0, "reason": "no_proxy"}
        for _ in range(PROXY_RETRY):
            proxy = _take_proxy()
            if not proxy:
                _refill_proxies(min_need=8)
                proxy = _take_proxy()
            if not proxy:
                return {"status": "error", "sso": sso, "hold": 0, "reason": "no_proxy"}

            did = str(lane.get("device_id") or "") or None
            status, hold, payload = fetch_hold_for_gid(
                bearer, sso, gid, proxy=proxy, device_id=did or ""
            )
            if status == "auth":
                nb = _replace_token(bearer)
                if nb:
                    from crawler.warehouse_live_crawl import stable_device_id

                    lane["token"] = nb["token"]
                    lane["uid"] = nb.get("uid")
                    lane["device_id"] = stable_device_id(nb["token"])
                    bearer = nb["token"]
                    did = lane["device_id"]
                    status, hold, payload = fetch_hold_for_gid(
                        bearer, sso, gid, proxy=proxy, device_id=did
                    )
                else:
                    return {"status": "auth", "sso": sso, "hold": 0, "reason": "auth"}

            if status == "rate":
                cool = note_rate_hit(
                    payload if isinstance(payload, dict) else {"code": 2800001, "message": "用户行为异常"}
                )
                cool = max(cool, TOKEN_COOL_S)
                lane["cool_until"] = time.time() + cool
                print(
                    "[live] lane cool uid=%s %ss" % (lane.get("uid"), int(cool)),
                    flush=True,
                )
                # 2800001：短冷却移出该票，换一张；其它车道不受影响
                nb = _replace_token(bearer, reason="rate")
                if nb:
                    lane.update(nb)
                return {"status": "rate", "sso": sso, "hold": 0, "reason": "rate"}

            if status == "ok":
                note_success()
                _recycle_proxy(proxy)
                return {"status": "ok", "sso": sso, "hold": int(hold or 0), "reason": "ok"}

            if status == "locked":
                return {"status": "locked", "sso": sso, "hold": 0, "reason": "locked"}

            reason = status
            if isinstance(payload, dict):
                reason = "%s:%s" % (status, str(payload.get("message") or payload.get("code") or "")[:60])
            last = {"status": "error", "sso": sso, "hold": 0, "reason": reason}
            if _proxy_dead_msg(payload) or _proxy_dead_msg(reason):
                continue
            return last
        return last


def _run_lane(lane: Dict[str, Any], chunk: List[str], gid: int) -> List[Dict[str, Any]]:
    out = []
    for sso in chunk:
        out.append(_one_sso_on_lane(lane, sso, gid))
    return out


def _build_lanes(tokens: List[dict], seed: str = "") -> List[Dict[str, Any]]:
    lanes: List[Dict[str, Any]] = []
    seen = set()
    for t in tokens or []:
        raw = _norm_tok(str(t.get("token") or ""))
        if not raw or raw in seen:
            continue
        seen.add(raw)
        from crawler.warehouse_live_crawl import stable_device_id

        lanes.append(
            {
                "token": raw,
                "uid": t.get("uid"),
                "device_id": stable_device_id(raw),
                "last_fire": 0.0,
                "cool_until": 0.0,
                "lock": threading.Lock(),
            }
        )
        if TOKEN_LANES > 0 and len(lanes) >= TOKEN_LANES:
            break
    if not lanes and seed:
        from crawler.warehouse_live_crawl import stable_device_id

        raw = _norm_tok(seed)
        lanes.append(
            {
                "token": raw,
                "uid": None,
                "device_id": stable_device_id(raw),
                "last_fire": 0.0,
                "cool_until": 0.0,
                "lock": threading.Lock(),
            }
        )
    return lanes


def _split_round_robin(ssos: List[str], n: int) -> List[List[str]]:
    n = max(1, n)
    chunks: List[List[str]] = [[] for _ in range(n)]
    for i, s in enumerate(ssos):
        chunks[i % n].append(s)
    return chunks


def _report(job_id: str, **kwargs) -> dict:
    body = {"admin_secret": SECRET, "worker": WORKER, "job_id": job_id}
    body.update(kwargs)
    return api_post("/api/warehouse/worker/live-crawl-report", body)


def process_job_once() -> bool:
    claim = api_post(
        "/api/warehouse/worker/live-crawl-claim",
        {
            "admin_secret": SECRET,
            "worker": WORKER,
            "batch_size": BATCH,
            "token_lanes": TOKEN_LANES if TOKEN_LANES > 0 else 0,
        },
    )
    if not claim.get("ok"):
        return False
    if claim.get("done") and not claim.get("ssos"):
        prog = claim.get("progress") or {}
        jid = str(claim.get("job_id") or prog.get("job_id") or "")
        if claim.get("stopped") or prog.get("status") in (
            "running",
            "claimed",
            "queued",
            "stopping",
        ):
            print("[live] finalize stop/drain", prog.get("status"), flush=True)
            _report(
                jid,
                finished=True,
                error_text=("user_stop" if claim.get("stopped") else "cursor_exhausted_finalize"),
            )
        return False

    ssos = list(claim.get("ssos") or [])
    if not ssos:
        return False

    job_id = str(claim.get("job_id") or "")
    gid = int(claim.get("gid") or 0)
    lanes = _build_lanes(list(claim.get("tokens") or []), str(claim.get("token") or ""))
    if not lanes:
        print("[live] no token lanes", flush=True)
        return False

    chunks = _split_round_robin(ssos, len(lanes))
    # 去掉空车道
    paired = [(lanes[i], chunks[i]) for i in range(len(lanes)) if chunks[i]]
    print(
        "[live] batch ssos=%s gid=%s lanes=%s gap=%s job=%s"
        % (len(ssos), gid, len(paired), REQ_GAP, job_id),
        flush=True,
    )

    _refill_proxies(min_need=min(EXTRACT_N, max(10, len(paired) * 2)))

    holds: List[int] = []
    locked_ssos: List[str] = []
    ok = locked = rate = errors = 0
    reasons: Dict[str, int] = {}

    with ThreadPoolExecutor(max_workers=max(1, len(paired))) as ex:
        futs = [ex.submit(_run_lane, lane, chunk, gid) for lane, chunk in paired]
        for fut in as_completed(futs):
            try:
                rows = fut.result()
            except Exception as e:
                errors += 1
                reasons["exc:%s" % str(e)[:40]] = reasons.get("exc:%s" % str(e)[:40], 0) + 1
                continue
            for r in rows:
                st = r.get("status")
                reason = str(r.get("reason") or st or "unknown")
                reasons[reason] = reasons.get(reason, 0) + 1
                if st == "ok":
                    ok += 1
                    h = int(r.get("hold") or 0)
                    if h > 0:
                        holds.append(h)
                elif st == "locked":
                    locked += 1
                    locked_ssos.append(str(r.get("sso") or ""))
                elif st == "rate":
                    rate += 1
                else:
                    errors += 1

    with _proxy_lock:
        pool_n = len(_proxy_pool)
    prog = claim.get("progress") or {}
    finished = int(prog.get("cursor") or 0) >= int(prog.get("total") or 0)
    rep = _report(
        job_id,
        holds=holds,
        locked_ssos=locked_ssos,
        ok=ok,
        locked=locked,
        rate=rate,
        errors=errors,
        proxy_pool=pool_n,
        done_delta=len(ssos),
        finished=finished,
    )
    print(
        "[live] report",
        {
            "ok": ok,
            "locked": locked,
            "rate": rate,
            "errors": errors,
            "hits": len(holds),
            "lanes": len(paired),
            "finished": finished,
            "finalize": bool((rep or {}).get("finalize")),
            "reasons": sorted(reasons.items(), key=lambda x: -x[1])[:8],
        },
        flush=True,
    )
    return True


def main() -> None:
    if not SECRET:
        print("set WH_ADMIN_SECRET", flush=True)
        raise SystemExit(2)
    if not XIEQU_URL:
        print("set WH_XIEQU_URL", flush=True)
        raise SystemExit(2)
    print(
        "[live] start api=%s lanes=%s gap=%ss batch=%s extract=%s"
        % (API, ("all" if TOKEN_LANES <= 0 else TOKEN_LANES), REQ_GAP, BATCH, EXTRACT_N),
        flush=True,
    )
    idle = 0
    while True:
        try:
            if process_job_once():
                idle = 0
                continue
            idle += 1
            if idle == 1 or idle % 8 == 0:
                try:
                    p = api_get("/api/warehouse/live-crawl/progress").get("progress") or {}
                    print(
                        "[live] idle status=%s done=%s/%s"
                        % (p.get("status"), p.get("done"), p.get("total")),
                        flush=True,
                    )
                except Exception:
                    pass
            time.sleep(POLL_SEC)
        except Exception as e:
            print("[live] loop err", e, flush=True)
            time.sleep(POLL_SEC)


if __name__ == "__main__":
    main()
