/**
 * iBox 登录：
 * - 发短信：本机极验 UI（gt4 bind）+ 本机直连 sail-api 发码（oh5 仅回退）
 * - 验证码登录：本机直连 login/verify（同一 device_id；oh5 回退）
 * - Token 登录：本机 JWT 校验 + 直连探活
 * - 登录成功后由页面调用 reportIboxPresence 备案持仓
 *
 * sail-api login/verify 强制 DEVICE-ID；短信与登录必须用同一 device-id，
 * 否则会返回「验证码已失效，或输入有误」。
 */
import { decodeUid, makeDeviceId, randomUuid } from './iboxIds.js'
import { classifyIboxAuthFailure } from './iboxAuthHealth.js'

const HOST = '/oh5-api/sail-api.ibox.art'
/** 本机直连（用户 IP）；oh5 仅作回退。机房隧道挂了时勿先打 oh5 拖死。 */
const DIRECT_HOST = 'https://sail-api.ibox.art'
export const GEE_CAPTCHA_ID = '0d4b08eac1cbdcad36bbf607c5bf3e1b'
const DEVICE_KEY = 'ibox.login.deviceId'
/** 发短信时钉死的 deviceId（极验等待期间活跃号续期会改写 DEVICE_KEY，登录必须用这个） */
const SMS_PIN_KEY = 'ibox.login.smsPin'
const REFRESH_KEY = 'snipeRefreshToken'

function pinSmsDevice(phone, deviceId) {
  const ph = String(phone || '').replace(/\s/g, '')
  const did = String(deviceId || '').trim()
  if (!ph || did.length < 8) return
  try {
    const payload = JSON.stringify({ phone: ph, deviceId: did, ts: Date.now() })
    sessionStorage.setItem(SMS_PIN_KEY, payload)
    localStorage.setItem(SMS_PIN_KEY, payload)
  } catch {}
}

function readSmsPin(phone) {
  const ph = String(phone || '').replace(/\s/g, '')
  if (!ph) return ''
  try {
    const raw = sessionStorage.getItem(SMS_PIN_KEY) || localStorage.getItem(SMS_PIN_KEY) || ''
    if (!raw) return ''
    const o = JSON.parse(raw)
    if (String(o?.phone || '') !== ph) return ''
    const did = String(o?.deviceId || '').trim()
    // 30 分钟内有效（短信本身更短，防脏 pin）
    if (Date.now() - Number(o?.ts || 0) > 30 * 60 * 1000) return ''
    return did.length >= 8 ? did : ''
  } catch {
    return ''
  }
}

function clearSmsPin() {
  try {
    sessionStorage.removeItem(SMS_PIN_KEY)
    localStorage.removeItem(SMS_PIN_KEY)
  } catch {}
}

function normalizeToken(token) {
  const t = String(token || '').trim()
  if (!t) return ''
  return t.startsWith('Bearer ') ? t.slice(7).trim() : t
}

/** 发短信 / 验证码登录共用的稳定 DEVICE-ID（对齐 App dev_… 形态） */
export function getLoginDeviceId() {
  try {
    const saved = sessionStorage.getItem(DEVICE_KEY) || localStorage.getItem(DEVICE_KEY) || ''
    if (saved && saved.length >= 8) return saved
  } catch {}
  const id = 'dev_' + randomUuid().replace(/-/g, '')
  try {
    sessionStorage.setItem(DEVICE_KEY, id)
    localStorage.setItem(DEVICE_KEY, id)
  } catch {}
  return id
}

export function setLoginDeviceId(deviceId) {
  const id = String(deviceId || '').trim()
  if (!id || id.length < 8) return ''
  try {
    sessionStorage.setItem(DEVICE_KEY, id)
    localStorage.setItem(DEVICE_KEY, id)
  } catch {}
  return id
}

export function getRefreshToken() {
  try {
    return localStorage.getItem(REFRESH_KEY) || sessionStorage.getItem(REFRESH_KEY) || ''
  } catch {
    return ''
  }
}

export function setRefreshToken(rt) {
  const v = String(rt || '').trim()
  try {
    if (v) {
      localStorage.setItem(REFRESH_KEY, v)
      sessionStorage.setItem(REFRESH_KEY, v)
    } else {
      localStorage.removeItem(REFRESH_KEY)
      sessionStorage.removeItem(REFRESH_KEY)
    }
  } catch {}
  return v
}

export function decodeJwtPayload(token) {
  try {
    let b64 = normalizeToken(token).split('.')[1] || ''
    b64 = b64.replace(/-/g, '+').replace(/_/g, '/')
    while (b64.length % 4) b64 += '='
    return JSON.parse(atob(b64))
  } catch {
    return null
  }
}

export function tokenExpiresAt(token) {
  const p = decodeJwtPayload(token)
  return p && p.exp ? Number(p.exp) * 1000 : 0
}

/** refresh 一次性：同页并发续期会互顶，单飞合并 */
let _refreshInflight = null

export function isIboxRefreshInflight() {
  return !!_refreshInflight
}

/**
 * access 快过期时用 refresh 换新票（经站点代发，避免 CORS）。
 * @param {import('axios').AxiosInstance} api
 * @param {{ slackMs?: number, force?: boolean }} [opts]
 */
/**
 * access JWT 仍有余量时：续期失败不得标 auth_expired / 不得踢人。
 * Token 粘贴（APP 抓票）常见「废 refresh + 仍有效 access」——对齐 APK/IPA：用到 JWT 过期为止。
 */
function softOkWhileAccessAlive(access, left, message, warn) {
  return {
    status: 'ok',
    token: access,
    refreshed: false,
    left_ms: left,
    warn: warn || 'refresh_failed',
    message: String(message || '').slice(0, 80),
  }
}

export async function ensureFreshIboxToken(api, opts = {}) {
  const slackMs = opts.slackMs != null ? opts.slackMs : 30 * 60 * 1000
  const force = !!opts.force
  // F5/回前台默认短超时：机房直连 sail-api 易握手挂死，别让整页干等 20s
  const timeoutMs = opts.timeoutMs != null ? opts.timeoutMs : 8000
  let access = ''
  try {
    access = localStorage.getItem('snipeToken') || sessionStorage.getItem('snipeToken') || ''
  } catch {}
  access = normalizeToken(access)
  if (!access) return { status: 'skip', reason: 'no_access' }
  const expAt = tokenExpiresAt(access)
  const left = expAt ? expAt - Date.now() : 0
  if (!force && expAt && left > slackMs) {
    return { status: 'ok', token: access, refreshed: false, left_ms: left }
  }
  const refresh = getRefreshToken()
  if (!refresh) {
    if (expAt && left <= 0) {
      return { status: 'error', auth_expired: true, message: 'Token已过期且无续期票，请重新登录或粘贴新Token' }
    }
    return { status: 'ok', token: access, refreshed: false, left_ms: left, warn: 'no_refresh' }
  }
  if (!api || typeof api.post !== 'function') {
    return { status: 'error', message: '缺少 api 实例' }
  }
  if (_refreshInflight) return _refreshInflight
  _refreshInflight = (async () => {
    try {
      const r = await api.post(
        '/snipe/token-refresh',
        { refresh_token: refresh, device_id: getLoginDeviceId() },
        { timeout: timeoutMs }
      )
      const data = r.data || {}
      if (data.status === 'ok' && data.token) {
        const tok = normalizeToken(data.token)
        try {
          localStorage.setItem('snipeToken', tok)
          sessionStorage.setItem('snipeToken', tok)
          document.cookie = 'snipeToken=' + tok + ';max-age=2592000;path=/;SameSite=Lax'
        } catch {}
        if (data.refresh_token) setRefreshToken(data.refresh_token)
        if (data.device_id) setLoginDeviceId(data.device_id)
        // 回写当前账号槽（动态 import 避免与 slots ↔ login 循环依赖）
        try {
          const { syncActiveFromMirrorRefresh } = await import('./iboxAccountSlots.js')
          syncActiveFromMirrorRefresh(tok, data.refresh_token || refresh, data.device_id || getLoginDeviceId())
        } catch {}
        try {
          window.dispatchEvent(new CustomEvent('ibox-auth-changed', { detail: { loggedIn: true, refreshed: true } }))
        } catch {}
        return {
          status: 'ok',
          token: tok,
          refreshed: true,
          refresh_token: data.refresh_token || refresh,
          left_ms: tokenExpiresAt(tok) - Date.now(),
        }
      }
      const msg = String(data.message || '续期失败').slice(0, 80)
      // 废 refresh + 仍有效 access（Token/APP 抓票）：清掉死 refresh，别反复强制续期踢人
      if (left > 0) {
        if (data.auth_expired) {
          try {
            setRefreshToken('')
            const { patchActiveSlot } = await import('./iboxAccountSlots.js')
            patchActiveSlot({ refreshToken: '' })
          } catch {}
        }
        return softOkWhileAccessAlive(access, left, msg, data.auth_expired ? 'refresh_dead' : 'refresh_failed')
      }
      return {
        status: 'error',
        auth_expired: !!data.auth_expired || left <= 0,
        message: msg,
      }
    } catch (e) {
      const msg = e.response?.data?.detail || e.response?.data?.message || e.message || '续期请求失败'
      if (left > 0) return softOkWhileAccessAlive(access, left, msg, 'refresh_net')
      return {
        status: 'error',
        message: String(msg).slice(0, 80),
      }
    } finally {
      _refreshInflight = null
    }
  })()
  return _refreshInflight
}

async function parseMaybeEncrypted(text) {
  const raw = String(text || '').trim()
  if (!raw) return { code: -1, message: 'empty' }
  let data
  try {
    data = JSON.parse(raw)
  } catch {
    return { code: -1, message: raw.slice(0, 60) }
  }
  if (data && data.encryptKey && data.data != null) {
    try {
      const { decrypt } = await import('./ibox3.js')
      data = JSON.parse(decrypt(raw))
    } catch (e) {
      return { code: -3, message: 'decrypt fail: ' + String(e?.message || e).slice(0, 40) }
    }
  }
  return data
}

function anonHeaders(withBody, deviceId) {
  const did = deviceId || getLoginDeviceId()
  const h = {
    'platform-type': '1',
    'device-id': did,
    'msg-id': randomUuid() + '_android',
    'app-version-number': '30013',
    'app-version': '3.0.13',
  }
  if (withBody) h['Content-Type'] = 'application/json;charset=UTF-8'
  return h
}

async function unwrapIboxPayload(raw) {
  if (!raw || typeof raw !== 'object') return {}
  if (raw.encryptKey && raw.data != null) {
    try {
      const { decrypt } = await import('./ibox3.js')
      const plain = decrypt(typeof raw === 'string' ? raw : JSON.stringify(raw))
      const out = typeof plain === 'string' ? JSON.parse(plain) : plain
      return out && typeof out === 'object' ? out : {}
    } catch {
      return {}
    }
  }
  return raw
}

async function sailFetchOnce(base, pathWithQuery, { method = 'POST', body, deviceId, timeoutMs = 60000 } = {}) {
  const did = deviceId || getLoginDeviceId()
  const ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null
  const timer = ctrl ? setTimeout(() => ctrl.abort(), timeoutMs) : null
  try {
    const headers = {
      'Content-Type': 'application/json;charset=UTF-8',
      Accept: 'application/json',
      'platform-type': '1',
      'device-id': did,
      'DEVICE-ID': did,
      'msg-id': randomUuid() + '_android',
      'app-version': '3.0.13',
      'app-version-number': '30013',
    }
    const res = await fetch(`${base}${pathWithQuery}`, {
      method,
      headers,
      body: body != null ? (typeof body === 'string' ? body : JSON.stringify(body)) : undefined,
      signal: ctrl ? ctrl.signal : undefined,
      credentials: 'omit',
      mode: 'cors',
    })
    const text = await res.text()
    let json = {}
    try {
      json = text ? JSON.parse(text) : {}
    } catch {
      return { ok: false, message: `响应非 JSON HTTP${res.status}`, raw: text, device_id: did }
    }
    const data = await unwrapIboxPayload(json)
    return { ok: res.ok, http: res.status, data, device_id: did, base }
  } catch (e) {
    const aborted = e && (e.name === 'AbortError' || /abort/i.test(String(e.message || '')))
    return {
      ok: false,
      message: aborted ? '请求超时' : String(e.message || e || '网络错误').slice(0, 80),
      device_id: did,
      base,
    }
  } finally {
    if (timer) clearTimeout(timer)
  }
}

/**
 * 发短信/验证码登录：优先本机直连 sail-api（用户 IP），失败再同域 oh5。
 * oh5 短超时（对齐 APK）：隧道挂了别拖死整次发码。
 */
async function sailFetch(pathWithQuery, opts = {}) {
  const preferDirect = opts.preferDirect !== false
  const timeoutMs = opts.timeoutMs != null ? opts.timeoutMs : 25000
  const directMs = Math.min(timeoutMs, opts.directTimeoutMs != null ? opts.directTimeoutMs : 12000)
  const oh5Ms = Math.min(timeoutMs, opts.oh5TimeoutMs != null ? opts.oh5TimeoutMs : 12000)
  if (preferDirect) {
    const direct = await sailFetchOnce(DIRECT_HOST, pathWithQuery, { ...opts, timeoutMs: directMs })
    // 业务码回来了就用（含 code!=0）；仅网络/CORS/空响应才回退 oh5
    if (direct.data && typeof direct.data === 'object' && ('code' in direct.data || direct.ok)) {
      return direct
    }
    if (direct.ok && direct.data) return direct
  }
  return sailFetchOnce(HOST, pathWithQuery, { ...opts, timeoutMs: oh5Ms })
}

/**
 * 自动极验：服务端自动过验证后解题，浏览器本机发短信。
 * @param {import('axios').AxiosInstance} api
 * @param {string} phone
 * @param {string} [preferredProxy]
 * @param {{ deviceId?: string, chain?: string }} [opts]
 */
export async function sendSmsAuto(api, phone, preferredProxy = '', opts = {}) {
  const ph = String(phone || '').replace(/\s/g, '')
  if (!ph || ph.length < 11) return { status: 'error', message: '请输入手机号' }
  if (!api || typeof api.post !== 'function') {
    return { status: 'error', message: '缺 API 客户端' }
  }
  const deviceId = String(opts?.deviceId || getLoginDeviceId() || '').trim()
  if (deviceId.length < 8) return { status: 'error', message: '缺 DEVICE-ID，请刷新后重试' }
  setLoginDeviceId(deviceId)
  pinSmsDevice(ph, deviceId)

  let solved
  try {
    const r = await api.post(
      '/snipe/gee-solve',
      {
        phone: ph,
        proxy: String(preferredProxy || '').trim(),
        device_id: deviceId,
        chain: String(opts?.chain || 'auto'),
      },
      { timeout: 8000 },
    )
    solved = r?.data || {}
  } catch (e) {
    return {
      status: 'error',
      message: String(e?.response?.data?.message || e?.message || '自动验证失败').slice(0, 80),
      device_id: deviceId,
    }
  }
  if (solved.status !== 'ok') {
    return {
      status: 'error',
      message: String(solved.message || '自动验证失败').slice(0, 80),
      device_id: deviceId,
      chain: solved.chain || '',
    }
  }

  setLoginDeviceId(deviceId)
  pinSmsDevice(ph, deviceId)

  const qs = new URLSearchParams({
    captcha_id: solved.captcha_id || GEE_CAPTCHA_ID,
    gen_time: solved.gen_time,
    captcha_output: solved.captcha_output,
    pass_token: solved.pass_token,
    lot_number: solved.lot_number,
  })
  let encBody
  try {
    const { encrypt } = await import('./ibox3.js')
    encBody = encrypt(JSON.stringify({ phone: ph, smsType: 1 }))
  } catch {
    return { status: 'error', message: '短信加密失败', device_id: deviceId }
  }
  const r = await sailFetch(`/sms-service/sms-messages?${qs.toString()}`, {
    method: 'POST',
    body: encBody,
    deviceId,
    timeoutMs: 5000,
    directTimeoutMs: 3500,
    oh5TimeoutMs: 3000,
    preferDirect: true,
  })
  if (!r.data && r.message) {
    return { status: 'error', message: r.message, device_id: deviceId, chain: solved.chain || '' }
  }
  const data = r.data || {}
  if (Number(data.code) === 0) {
    setLoginDeviceId(deviceId)
    pinSmsDevice(ph, deviceId)
    return {
      status: 'ok',
      message: data.message || '验证码已发送',
      engine: 'auto-gee',
      chain: solved.chain || '',
      captcha_type: solved.captcha_type || '',
      device_id: deviceId,
    }
  }
  return {
    status: 'error',
    message: String(data.message || data.code || r.message || '短信发送失败').slice(0, 80),
    device_id: deviceId,
    chain: solved.chain || '',
  }
}

/**
 * 发短信：本机极验弹层 + 本机直连 sail-api 发码（同一 device_id）。
 * deviceId 必须在极验前钉死：等待弹层时活跃号续期会改写全局 DEVICE-ID。
 * @param {import('axios').AxiosInstance} [_api]
 * @param {string} phone
 * @param {string} [_preferredProxy]
 * @param {{ deviceId?: string }} [opts]
 */
export async function sendSmsLocal(_api, phone, _preferredProxy = '', opts = {}) {
  const ph = String(phone || '').replace(/\s/g, '')
  if (!ph || ph.length < 11) return { status: 'error', message: '请输入手机号' }
  // 极验前钉死；勿在 await 后再 getLoginDeviceId()
  const deviceId = String(opts?.deviceId || getLoginDeviceId() || '').trim()
  if (deviceId.length < 8) return { status: 'error', message: '缺 DEVICE-ID，请刷新后重试' }
  setLoginDeviceId(deviceId)
  pinSmsDevice(ph, deviceId)

  let ticket
  try {
    const { solveGeetest4Bind } = await import('./geetest4Ui.js')
    ticket = await solveGeetest4Bind({ captchaId: GEE_CAPTCHA_ID })
  } catch (e) {
    if (e && e.cancelled) return { status: 'error', message: '已取消验证', device_id: deviceId }
    return { status: 'error', message: String(e?.message || '极验失败').slice(0, 80), device_id: deviceId }
  }
  // 极验后再次写回，防止等待期间被活跃号覆盖
  setLoginDeviceId(deviceId)
  pinSmsDevice(ph, deviceId)

  const qs = new URLSearchParams({
    captcha_id: ticket.captcha_id || GEE_CAPTCHA_ID,
    gen_time: ticket.gen_time,
    captcha_output: ticket.captcha_output,
    pass_token: ticket.pass_token,
    lot_number: ticket.lot_number,
  })
  let encBody
  try {
    const { encrypt } = await import('./ibox3.js')
    encBody = encrypt(JSON.stringify({ phone: ph, smsType: 1 }))
  } catch (e) {
    return { status: 'error', message: '短信加密失败', device_id: deviceId }
  }
  const r = await sailFetch(`/sms-service/sms-messages?${qs.toString()}`, {
    method: 'POST',
    body: encBody,
    deviceId,
    timeoutMs: 20000,
    directTimeoutMs: 12000,
    oh5TimeoutMs: 10000,
    preferDirect: true,
  })
  if (!r.data && r.message) {
    return { status: 'error', message: r.message, device_id: deviceId }
  }
  const data = r.data || {}
  if (Number(data.code) === 0) {
    setLoginDeviceId(deviceId)
    pinSmsDevice(ph, deviceId)
    return {
      status: 'ok',
      message: data.message || '验证码已发送',
      engine: r.base && String(r.base).includes('oh5-api') ? 'local-gt4-oh5' : 'local-gt4',
      device_id: deviceId,
    }
  }
  return {
    status: 'error',
    message: String(data.message || data.code || r.message || '短信发送失败').slice(0, 80),
    device_id: deviceId,
  }
}

/**
 * 验证码登录：必须与发短信同一 device_id（优先读短信 pin）。
 * @param {import('axios').AxiosInstance} api
 * @param {string} phone
 * @param {string} code
 * @param {{ deviceId?: string }} [opts]
 */
export async function loginSmsLocal(api, phone, code, opts = {}) {
  // 兼容旧调用 loginSmsLocal(phone, code)
  if (api && typeof api.post !== 'function' && phone != null) {
    opts = typeof code === 'object' && code ? code : {}
    code = phone
    phone = api
    api = null
  }
  const ph = String(phone || '').replace(/\s/g, '')
  const cd = String(code || '').trim()
  if (!ph || !cd) return { status: 'error', message: '请填写手机号和验证码' }
  const pinned = readSmsPin(ph)
  const deviceId = String(opts?.deviceId || pinned || getLoginDeviceId() || '').trim()
  if (deviceId.length < 8) {
    return { status: 'error', message: '登录缺 DEVICE-ID，请重新获取验证码' }
  }
  setLoginDeviceId(deviceId)
  // 直连优先；失败再 oh5。超时压短，避免「登录中」干等接近半分钟
  const r = await sailFetch('/box-server/api/v1/login/verify', {
    method: 'POST',
    body: { phoneNumber: ph, code: cd },
    deviceId,
    timeoutMs: 14000,
    directTimeoutMs: 8000,
    oh5TimeoutMs: 6000,
    preferDirect: true,
  })
  if (!r.data && r.message) {
    return { status: 'error', message: r.message, device_id: deviceId }
  }
  const data = r.data || {}
  if (Number(data.code) === 0) {
    const d = data.data || {}
    const ui = d.userInfo || {}
    const tok = normalizeToken(d.token || d.accessToken || '')
    if (!tok) {
      return { status: 'error', message: '登录成功但未返回 Token', device_id: deviceId }
    }
    clearSmsPin()
    return {
      status: 'ok',
      token: tok,
      refresh_token: d.refreshToken || d.refresh_token || '',
      user_id: ui.userId || d.userId || d.bid || decodeUid(tok) || 0,
      username: ui.userName || d.preferred_username || '',
      engine: 'local-gt4',
      device_id: deviceId,
    }
  }
  const msg = String(data.message || r.message || '登录失败')
  if (/DEVICE-ID|device-id|缺少/i.test(msg)) {
    return { status: 'error', message: '登录缺 DEVICE-ID，请重新获取验证码', device_id: deviceId }
  }
  if (/失效|过期|有误|错误/i.test(msg)) {
    return {
      status: 'error',
      message: '验证码无效或已过期，请重新点「获取验证码」（勿用旧短信）',
      device_id: deviceId,
    }
  }
  return { status: 'error', message: msg.slice(0, 80), device_id: deviceId }
}

/**
 * 科技页健康检查：先续期再验活。
 * 切后台回来 access 常已过期；若直接踢会清掉仍可用的 refresh。
 *
 * @param {import('axios').AxiosInstance} api
 * @param {string} token
 * @returns {Promise<{
 *   health: '' | 'ok' | 'expired' | 'blocked' | 'error',
 *   kick: boolean,
 *   message?: string,
 *   token?: string,
 * }>}
 */
export async function runIboxSessionHealthCheck(api, token) {
  let access = normalizeToken(token)
  if (!access) return { health: '', kick: false }

  const jwtLeft = () => {
    const exp = tokenExpiresAt(access)
    return exp ? exp - Date.now() : 0
  }

  const fresh = await ensureFreshIboxToken(api, { slackMs: 2 * 60 * 60 * 1000, timeoutMs: 8000 })
  if (fresh.status === 'ok' && fresh.token) {
    access = normalizeToken(fresh.token)
  } else if (fresh.auth_expired && jwtLeft() <= 0) {
    return {
      health: 'expired',
      kick: true,
      message: fresh.message || '登录已失效，请重新登录',
      token: access,
    }
  }

  let probe = await verifyTokenLocal(access)
  let action = classifyIboxAuthFailure(probe, {
    hasRefresh: !!getRefreshToken(),
    refreshAttempted: !!fresh.refreshed,
  })

  if (action === 'retry_refresh') {
    const again = await ensureFreshIboxToken(api, { force: true, timeoutMs: 8000 })
    if (again.status === 'ok' && again.token) {
      access = normalizeToken(again.token)
      probe = await verifyTokenLocal(access)
      action = classifyIboxAuthFailure(probe, {
        hasRefresh: !!getRefreshToken(),
        refreshAttempted: true,
      })
    } else if (jwtLeft() <= 0) {
      return {
        health: 'expired',
        kick: true,
        message: again.message || probe.message || '登录已失效，请重新登录',
        token: access,
      }
    } else {
      // JWT 未过期：探活失败也不踢（Token 模式用到点）
      return {
        health: 'soft',
        kick: false,
        message: again.message || probe.message || '探活波动',
        token: access,
      }
    }
  }

  if (action === 'ok') {
    return { health: 'ok', kick: false, token: access }
  }
  if (action === 'kick') {
    // access JWT 仍有效时绝不因探活/废 refresh 清票（对齐 APK Token 粘贴）
    if (jwtLeft() > 60 * 1000) {
      return {
        health: 'soft',
        kick: false,
        message: probe.message || '探活异常，Token 未过期可继续用',
        token: access,
      }
    }
    return {
      health: 'expired',
      kick: true,
      message: probe.message || '登录已失效，请重新登录',
      token: access,
    }
  }

  const msg = String(probe?.message || '')
  if (msg.includes('IP') || msg.includes('403')) {
    return { health: 'blocked', kick: false, token: access }
  }
  return { health: 'error', kick: false, token: access }
}

/** Token 登录 — JWT 本地校验 + 本机直连探活 */
export async function verifyTokenLocal(token) {
  const t = normalizeToken(token)
  if (!t || t.split('.').length < 2) {
    return { status: 'error', message: 'Token格式无效' }
  }
  let uid = 0
  try {
    let b64 = t.split('.')[1]
    b64 = b64.replace(/-/g, '+').replace(/_/g, '/')
    while (b64.length % 4) b64 += '='
    const payload = JSON.parse(atob(b64))
    uid = payload.userId || payload.user_id || 0
    const exp = payload.exp || 0
    if (exp && exp * 1000 < Date.now()) {
      return {
        status: 'error',
        auth_expired: true,
        code: 401,
        message: 'Token已过期，请重新登录',
      }
    }
  } catch {
    return { status: 'error', message: 'Token格式无效' }
  }

  // 探活必须与捡漏同一 DEVICE-ID（登录写入的），禁止另起 MD5 设备导致「验活有效、下单 401」
  let did = ''
  try {
    did = localStorage.getItem(DEVICE_KEY) || sessionStorage.getItem(DEVICE_KEY) || ''
  } catch {}
  if (!did || did.length < 8) did = makeDeviceId(t)
  const { createIboxClient } = await import('./iboxClient.js')
  const client = createIboxClient(t, { deviceId: did, touchPresence: false })
  // 探活必须有超时：直连挂起时旧逻辑 timeoutMs=0 会一直「登录中」
  const data = await client.get(
    '/personal-center-service/users/digital-collection-groups?pageNo=1&pageSize=1',
    { timeoutMs: 8000 },
  )
  const code = data?.code
  const probeMsg = String(data?.message || '')
  // 裸 HTTP/业务 401：同域反代/WAF/机房出口常见误伤，绝不能直接当成「顶号」清票
  if (code === 401) {
    if (probeMsg.includes('别处登录') || probeMsg.includes('其他地方登录')) {
      return {
        status: 'error',
        auth_expired: true,
        code: 401,
        message: '账号在其他地方登录，请重新登录',
      }
    }
    return {
      status: 'error',
      code: 401,
      message: probeMsg.includes('HTTP')
        ? '探活 401（代理/网络），票未必失效'
        : (probeMsg || '探活 401（代理/网络），票未必失效'),
    }
  }
  if (code === 403) {
    return { status: 'error', message: 'HTTP 403（本机 IP 可能被风控）' }
  }
  if (code != null && code !== 0 && code !== -1) {
    // 部分账号空仓也是 code=0；非 0 仍可能 token 有效，宽松放行 JWT uid
    if (code === -3) {
      return { status: 'error', message: String(data?.message || '解密失败') }
    }
  }
  if (code === -1) {
    // 网络失败：JWT 未过期则仍可用（与宽松策略）
    if (uid) {
      return {
        status: 'ok',
        user_id: uid,
        message: 'Token本地校验通过(探活网络波动)',
        engine: 'browser-local',
        soft: true,
      }
    }
    return { status: 'error', message: String(data?.message || '网络错误') }
  }
  return {
    status: 'ok',
    user_id: uid || client.uid || 0,
    message: 'Token有效(本机直连)',
    engine: 'browser-local',
    device_id: did,
  }
}

/** 上报日活和持仓快照。token 只在当次请求使用，服务端不落库。 */
let _presenceAt = 0
export function reportIboxPresence(api, token, health, opts = {}) {
  const t = normalizeToken(token)
  if (!t || !api) return
  try {
    if (!localStorage.getItem('token')) return
  } catch {
    return
  }
  const force = !!(opts && opts.force)
  const now = Date.now()
  if (!force && now - _presenceAt < 20000) return
  _presenceAt = now
  ;(async () => {
    let portfolio = null
    // 本机直拉持仓再上报，避免机房代拉假空仓
    try {
      const { fetchPortfolio } = await import('@/lib/iboxBrowse')
      const pf = await fetchPortfolio(t)
      if (pf && pf.status === 'ok') {
        portfolio = {
          status: 'ok',
          totalHoldings: pf.totalHoldings || 0,
          totalKinds: pf.totalKinds || 0,
          items: (pf.items || []).slice(0, 80).map((it) => ({
            name: String(it.name || '').slice(0, 80),
            holdNum: Number(it.holdNum || 0),
          })),
        }
      }
    } catch {
      /* 本机拉仓失败仍上报心跳，服务端可兜底 */
    }
    const body = { token: t, health: health || '' }
    if (portfolio) body.portfolio = portfolio
    await api.post('/snipe/presence', body, { timeout: 12000, silentToast: true })
  })().catch(() => {
    _presenceAt = 0
  })
}
