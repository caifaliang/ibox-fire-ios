/**
 * IPA/本机持仓活扫：用户登录票 + SSO 库 + 直连 sail，固定间隔 2s，可暂停。
 * 禁止代理；单票串行。
 */
import { createIboxClient } from './iboxClient.js'

export const LIVEHOLD_LOCAL_PHONES = ['15363301325']
export const LIVEHOLD_GAP_MS = 2000

export function canUseLocalLiveHold(user) {
  const u = String(user?.username || '').replace(/\s/g, '')
  return LIVEHOLD_LOCAL_PHONES.includes(u)
}

export function distributionBuckets(holds) {
  const buckets = {
    '1-5': { count: 0, ratio: 0 },
    '6-10': { count: 0, ratio: 0 },
    '11-20': { count: 0, ratio: 0 },
    '21-50': { count: 0, ratio: 0 },
    '50+': { count: 0, ratio: 0 },
  }
  const pos = (holds || []).map((x) => Number(x) || 0).filter((v) => v > 0)
  const n = pos.length || 1
  for (const v of pos) {
    if (v <= 5) buckets['1-5'].count += 1
    else if (v <= 10) buckets['6-10'].count += 1
    else if (v <= 20) buckets['11-20'].count += 1
    else if (v <= 50) buckets['21-50'].count += 1
    else buckets['50+'].count += 1
  }
  for (const k of Object.keys(buckets)) {
    buckets[k].ratio = Math.round((buckets[k].count / n) * 1000) / 1000
  }
  return buckets
}

function sleep(ms, shouldAbort) {
  return new Promise((resolve) => {
    const t0 = Date.now()
    const tick = () => {
      if (shouldAbort && shouldAbort()) {
        resolve('aborted')
        return
      }
      if (Date.now() - t0 >= ms) {
        resolve('ok')
        return
      }
      setTimeout(tick, 50)
    }
    tick()
  })
}

function isRate(data) {
  if (!data || typeof data !== 'object') return false
  const code = data.code
  if (code === 2800001 || code === '2800001' || code === 429 || code === '429') return true
  const msg = String(data.message || '')
  return /用户行为异常|行为异常|5分钟|过于频繁|操作频繁|rate limit/i.test(msg)
}

function isLocked(data) {
  if (!data || typeof data !== 'object') return false
  const code = data.code
  const msg = String(data.message || '')
  return (
    code === 200002 ||
    code === '200002' ||
    /上锁|未开放|已关闭|关闭持仓|无法查看|仓库上锁/i.test(msg)
  )
}

function holdFromGroups(data, gid) {
  const payload = data?.data && typeof data.data === 'object' ? data.data : {}
  const list = Array.isArray(payload.list) ? payload.list : []
  const want = Number(gid) || 0
  for (const g of list) {
    const id = Number(g?.id || g?.groupId || g?.digitalCollectionGroupId || 0)
    const alt = Number(g?.albumId || g?.collectionId || 0)
    if (id !== want && alt !== want) continue
    return Number(g?.holdNum || g?.quantity || g?.count || 0) || 0
  }
  return 0
}

/**
 * @param {object} opts
 * @param {string} opts.token
 * @param {number} opts.gid
 * @param {string[]} opts.ssos
 * @param {number} [opts.gapMs]
 * @param {() => 'running'|'paused'|'stopped'} opts.getState
 * @param {(p: object) => void} [opts.onProgress]
 */
export async function runLocalLiveHold(opts) {
  const token = String(opts.token || '').trim()
  const gid = Number(opts.gid) || 0
  const ssos = (opts.ssos || []).map((s) => String(s || '').trim()).filter(Boolean)
  const gapMs = Math.max(LIVEHOLD_GAP_MS, Number(opts.gapMs) || LIVEHOLD_GAP_MS)
  const getState = opts.getState || (() => 'running')
  const onProgress = typeof opts.onProgress === 'function' ? opts.onProgress : () => {}

  if (!token) return { ok: false, message: '请先登录 iBox' }
  if (!gid) return { ok: false, message: '请先选择藏品' }
  if (!ssos.length) return { ok: false, message: 'SSO 库为空' }

  const client = createIboxClient(token, {
    deviceIdMode: 'stable',
    serial: true,
    minGapMs: gapMs,
    hostMode: 'direct',
    touchPresence: false,
  })

  const holds = []
  const lockedSsos = []
  let ok = 0
  let locked = 0
  let rate = 0
  let errors = 0
  let done = 0
  let lastFire = 0
  let stoppedEarly = false
  let rateHit = false

  const pathOf = (sso) =>
    `/personal-center-service/users/other/${encodeURIComponent(sso)}/digital-collection-groups` +
    `?pageNo=1&pageSize=50&groupType=0`

  for (let i = 0; i < ssos.length; i++) {
    // 暂停：停在间隔门上，不发请求
    while (getState() === 'paused') {
      const w = await sleep(200, () => getState() === 'stopped')
      if (w === 'aborted' || getState() === 'stopped') break
    }
    if (getState() === 'stopped') {
      stoppedEarly = true
      break
    }

    // 固定间隔：距上一枪发起至少 gapMs（含跨暂停恢复后）
    const now = Date.now()
    if (lastFire > 0) {
      const wait = lastFire + gapMs - now
      if (wait > 0) {
        const w = await sleep(wait, () => getState() === 'stopped')
        if (w === 'aborted' || getState() === 'stopped') {
          stoppedEarly = true
          break
        }
      }
    }
    while (getState() === 'paused') {
      const w = await sleep(200, () => getState() === 'stopped')
      if (w === 'aborted' || getState() === 'stopped') break
    }
    if (getState() === 'stopped') {
      stoppedEarly = true
      break
    }

    const sso = ssos[i]
    lastFire = Date.now()
    let data
    try {
      data = await client.get(pathOf(sso), { timeoutMs: 18000 })
    } catch (e) {
      data = { code: -1, message: String(e?.message || e).slice(0, 80) }
    }

    done += 1
    if (isRate(data)) {
      rate += 1
      rateHit = true
      onProgress({
        done,
        total: ssos.length,
        ok,
        locked,
        rate,
        errors,
        holds: [...holds],
        lockedSsos: [...lockedSsos],
        distribution: distributionBuckets(holds),
        status: 'rate_cool',
        message: String(data?.message || '业务频控，请稍后继续'),
        lastSso: sso,
      })
      stoppedEarly = true
      break
    }
    if (isLocked(data)) {
      locked += 1
      lockedSsos.push(sso)
    } else if (data && (data.code === 0 || data.code === '0')) {
      ok += 1
      const h = holdFromGroups(data, gid)
      if (h > 0) holds.push(h)
    } else {
      errors += 1
    }

    onProgress({
      done,
      total: ssos.length,
      ok,
      locked,
      rate,
      errors,
      holds: [...holds],
      lockedSsos: [...lockedSsos],
      distribution: distributionBuckets(holds),
      status: getState() === 'paused' ? 'paused' : 'running',
      message: `扫描中 ${done}/${ssos.length}`,
      lastSso: sso,
    })
  }

  const finishedAll = done >= ssos.length && !rateHit && !stoppedEarly
  return {
    ok: true,
    finishedAll,
    stopped: stoppedEarly || getState() === 'stopped',
    rateHit,
    done,
    total: ssos.length,
    okCount: ok,
    locked,
    rate,
    errors,
    holds,
    lockedSsos,
    distribution: distributionBuckets(holds),
  }
}
