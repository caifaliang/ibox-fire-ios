<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, RefreshCw, Search } from 'lucide-vue-next'
import api from '@/api'
import { useAppStore } from '@/stores/app'
import { getIboxToken } from '@/utils/iboxSession'
import {
  LIVEHOLD_GAP_MS,
  canUseLocalLiveHold,
  distributionBuckets,
  runLocalLiveHold,
} from '@/lib/localLiveHold'

function liveIboxToken() {
  return String(getIboxToken() || localStorage.getItem('snipeToken') || sessionStorage.getItem('snipeToken') || '').trim()
}

const route = useRoute()
const router = useRouter()
const store = useAppStore()

const keyword = ref('')
const loading = ref(false)
const err = ref('')
const result = ref(null)
const candidates = ref([])
const progress = ref(null)
const segments = ref([])
let metaTimer = null

// ── 本机活扫（仅白名单账号 + IPA/本机；固定 2s；可暂停）──
const showLocalLive = computed(() => canUseLocalLiveHold(store.user))
const lhMaxSso = ref(500)
const lhState = ref('idle') // idle|running|paused|stopped|done|rate_cool
const lhMsg = ref('')
const lhBusy = computed(() => lhState.value === 'running' || lhState.value === 'paused')
const lhProg = ref({
  done: 0,
  total: 0,
  ok: 0,
  locked: 0,
  rate: 0,
  errors: 0,
  holds: [],
  distribution: distributionBuckets([]),
  message: '',
})
const lhDistRows = computed(() => {
  const d = lhProg.value?.distribution || {}
  return ['1-5', '6-10', '11-20', '21-50', '50+'].map((k) => {
    const cell = d[k] || {}
    const count = Number(cell.count || 0)
    const ratio = Number(cell.ratio || 0)
    return { key: k, count, ratio, pct: Math.round(ratio * 1000) / 10 }
  })
})
const lhPct = computed(() => {
  const t = Number(lhProg.value?.total || 0)
  const d = Number(lhProg.value?.done || 0)
  if (t <= 0) return 0
  return Math.min(100, Math.round((d / t) * 1000) / 10)
})

function lhGetState() {
  if (lhState.value === 'paused') return 'paused'
  if (lhState.value === 'stopped') return 'stopped'
  if (lhState.value === 'running') return 'running'
  return 'stopped'
}

async function lhFinalize(summary, name) {
  const gid = Number(result.value?.collection_id || 0)
  if (!gid) return
  try {
    await api.post(
      '/warehouse/local-live/finalize',
      {
        gid,
        name: name || result.value?.collection_name || '',
        holds: summary.holds || [],
        ok: summary.okCount || 0,
        locked: summary.locked || 0,
        rate: summary.rate || 0,
        errors: summary.errors || 0,
        done: summary.done || 0,
        total: summary.total || 0,
        locked_ssos: summary.lockedSsos || [],
        stopped: !!summary.stopped || !!summary.rateHit,
      },
      { timeout: 30000 },
    )
  } catch (e) {
    lhMsg.value = e?.response?.data?.detail || e?.message || '结果保存失败（本地分布仍可用）'
  }
}

async function lhStart() {
  if (!showLocalLive.value) {
    lhMsg.value = '无本机活扫权限'
    return
  }
  const gid = Number(result.value?.collection_id || 0)
  const name = String(result.value?.collection_name || '')
  if (!gid) {
    lhMsg.value = '请先查询并选中藏品'
    return
  }
  const tok = liveIboxToken()
  if (!tok) {
    lhMsg.value = '请先在科技页登录 iBox'
    return
  }
  if (lhBusy.value) {
    lhMsg.value = '已有本机扫描进行中'
    return
  }
  lhMsg.value = '正在拉取 SSO 地址库…'
  lhState.value = 'running'
  try {
    const { data } = await api.get('/warehouse/sso-pool', {
      params: { limit: Math.max(50, Math.min(5000, Number(lhMaxSso.value) || 500)), unlocked_only: true },
      timeout: 30000,
    })
    if (!data?.ok) {
      lhState.value = 'idle'
      lhMsg.value = data?.detail || data?.message || '拉取地址库失败'
      return
    }
    const ssos = (data.ssos || []).slice(0, Math.max(50, Math.min(5000, Number(lhMaxSso.value) || 500)))
    if (!ssos.length) {
      lhState.value = 'idle'
      lhMsg.value = '地址库为空，请先收割 SSO'
      return
    }
    lhProg.value = {
      done: 0,
      total: ssos.length,
      ok: 0,
      locked: 0,
      rate: 0,
      errors: 0,
      holds: [],
      distribution: distributionBuckets([]),
      message: `准备扫描 ${ssos.length} 个地址 · 间隔 ${LIVEHOLD_GAP_MS / 1000}s`,
    }
    lhMsg.value = `本机直连 · 固定 ${LIVEHOLD_GAP_MS / 1000}s · ${ssos.length} 地址`

    const summary = await runLocalLiveHold({
      token: tok,
      gid,
      ssos,
      gapMs: LIVEHOLD_GAP_MS,
      getState: lhGetState,
      onProgress: (p) => {
        lhProg.value = { ...p }
        if (p.status === 'rate_cool') {
          lhState.value = 'rate_cool'
          lhMsg.value = p.message || '业务频控'
        } else if (lhState.value === 'running' || lhState.value === 'paused') {
          lhMsg.value = p.message || ''
        }
      },
    })

    await lhFinalize(summary, name)
    if (summary.rateHit) {
      lhState.value = 'rate_cool'
      lhMsg.value = '命中业务频控，已保存当前结果；冷却后可再开'
    } else if (summary.stopped) {
      lhState.value = 'stopped'
      lhMsg.value = `已停止 · 完成 ${summary.done}/${summary.total} · 开仓命中 ${summary.holds?.length || 0}`
    } else {
      lhState.value = 'done'
      lhMsg.value = `完成 · ${summary.done}/${summary.total} · 开仓命中 ${summary.holds?.length || 0}`
    }
    // 刷新查询结果，便于匹配刚写入的普查
    await doQuery(String(gid))
  } catch (e) {
    lhState.value = 'idle'
    lhMsg.value = e?.response?.data?.detail || e?.message || '本机扫描失败'
  }
}

function lhPause() {
  if (lhState.value === 'running') {
    lhState.value = 'paused'
    lhMsg.value = '已暂停（恢复后仍保持 2s 间隔）'
  }
}

function lhResume() {
  if (lhState.value === 'paused') {
    lhState.value = 'running'
    lhMsg.value = '继续扫描…'
  }
}

function lhStop() {
  if (lhBusy.value || lhState.value === 'rate_cool') {
    lhState.value = 'stopped'
    lhMsg.value = '正在停止…'
  }
}

const harvestPct = computed(() => {
  const h = progress.value?.harvest
  if (!h) return 0
  if (h.status === 'done' || h.phase === 'done') return 100
  if (h.phase === 'detail') {
    const total = Number(h.total_detail || 0)
    const done = Number(h.done_detail || 0)
    if (total > 0) return Math.min(99, 50 + Math.round((done / total) * 500) / 10)
    return 55
  }
  const total = Number(h.total_gids || 0)
  const done = Number(h.done_gids || 0)
  if (total > 0) return Math.min(50, Math.round((done / total) * 500) / 10)
  return 0
})

const harvestLabel = computed(() => {
  const h = progress.value?.harvest
  if (!h) return '空闲'
  if (h.status === 'done') return '本轮完成'
  if (h.status === 'error') return '异常'
  if (h.phase === 'detail') return '入库中'
  if (h.status === 'running') return '扫列表中'
  return h.status || '空闲'
})

const distRows = computed(() => {
  const d = result.value?.holding_distribution || {}
  const order = ['1-5', '6-10', '11-20', '21-50', '50+']
  return order.map((k) => {
    const cell = d[k] || {}
    const count = Number(cell.count || 0)
    const ratio = Number(cell.ratio || 0)
    return { key: k, count, ratio, pct: Math.round(ratio * 1000) / 10 }
  })
})

const historyRows = computed(() => {
  const rows = result.value?.history_stats || []
  return [...rows].reverse().slice(0, 12)
})

const starText = computed(() => {
  const n = Number(result.value?.star_level || 0)
  if (!n) return '--'
  return '★'.repeat(n)
})

const sourceLabel = computed(() => {
  const s = result.value?.data_source
  if (s === 'live') return '刚扫'
  if (s === 'own') return '自扫'
  if (s === 'mirror') return '镜像'
  return s || '--'
})

async function loadMeta() {
  try {
    const [{ data: p }, { data: s }] = await Promise.all([
      api.get('/warehouse/progress', { timeout: 20000 }),
      api.get('/warehouse/segments', { timeout: 20000 }),
    ])
    progress.value = p || null
    segments.value = Array.isArray(s?.segments) ? s.segments : []
  } catch {
    /* ignore meta errors */
  }
}

async function doQuery(name) {
  const kw = String(name || keyword.value || '').trim()
  if (!kw) {
    err.value = '请输入藏品名或 ID'
    return
  }
  keyword.value = kw
  loading.value = true
  err.value = ''
  candidates.value = []
  result.value = null
  try {
    const { data } = await api.post(
      '/warehouse/query',
      { keyword: kw, include_history: true },
      { timeout: 30000 },
    )
    if (data?.query_status === 'multiple_matches') {
      candidates.value = data.candidates || []
      err.value = data.message || '匹配到多个藏品'
      return
    }
    if (data?.query_status === 'no_match' || !data?.ok || !data?.data) {
      err.value = data?.message || '未匹配到藏品'
      return
    }
    result.value = data.data
  } catch (e) {
    err.value = e?.response?.data?.detail || e?.message || '查询失败'
  } finally {
    loading.value = false
  }
}

async function offerTokenQuiet() {
  const tok = liveIboxToken()
  if (!tok) return false
  try {
    const { data } = await api.post('/warehouse/offer-token', { ibox_token: tok }, { timeout: 20000 })
    return !!data?.ok
  } catch {
    return false
  }
}

async function triggerOwn() {
  try {
    const tok = liveIboxToken()
    if (!tok) {
      err.value = '请先在科技页登录 iBox（需要有效 token）'
      return
    }
    const offered = await offerTokenQuiet()
    if (!offered) {
      err.value = '当前 token 已失效，请重新登录科技页'
      return
    }
    await api.post(
      '/warehouse/harvest',
      { max_gids: 0, pages_per_gid: 2, ibox_token: tok },
      { timeout: 15000 },
    )
    await api.post('/warehouse/own/run', { max_sso: 500, ibox_token: tok }, { timeout: 15000 })
    await loadMeta()
  } catch (e) {
    err.value = e?.message || '启动自扫失败'
  }
}

async function triggerMirror() {
  try {
    await api.post('/warehouse/mirror/run', {
      max_items: 20,
      names: keyword.value ? [keyword.value] : ['起飞的苹果', '小羊&赛博鸡'],
    })
    await loadMeta()
  } catch (e) {
    err.value = e?.message || '启动镜像失败'
  }
}

onMounted(async () => {
  await offerTokenQuiet()
  await loadMeta()
  metaTimer = setInterval(loadMeta, 5000)
  const q = String(route.query.q || route.query.name || '').trim()
  const gid = String(route.query.gid || '').trim()
  if (q) {
    keyword.value = q
    await doQuery(q)
  } else if (gid) {
    keyword.value = gid
    await doQuery(gid)
  }
})

onUnmounted(() => {
  if (metaTimer) clearInterval(metaTimer)
  if (lhBusy.value) lhState.value = 'stopped'
})
</script>

<template>
  <div class="min-h-screen bg-[#F7F8FA] pb-24 text-[#0A0B0D]">
    <header class="sticky top-0 z-20 border-b border-[#E8EBEE] bg-white/95 backdrop-blur">
      <div class="mx-auto flex max-w-lg items-center gap-2 px-3 py-2.5">
        <button type="button" class="rounded-lg p-2 text-[#5B616E] active:bg-[#EEF0F3]" @click="router.back()">
          <ArrowLeft :size="18" />
        </button>
        <h1 class="flex-1 text-[15px] font-bold">爬仓普查</h1>
        <button type="button" class="rounded-lg p-2 text-[#5B616E] active:bg-[#EEF0F3]" @click="loadMeta">
          <RefreshCw :size="16" />
        </button>
      </div>
    </header>

    <div class="mx-auto max-w-lg px-4 pt-3 space-y-3">
      <div class="flex gap-2">
        <div class="flex flex-1 items-center gap-2 rounded-xl border border-[#E8EBEE] bg-white px-3 py-2">
          <Search :size="15" class="text-[#9AA0A6]" />
          <input
            v-model="keyword"
            class="w-full bg-transparent text-[14px] outline-none placeholder:text-[#C4C8CE]"
            placeholder="藏品名 / ID"
            @keyup.enter="doQuery()"
          />
        </div>
        <button
          type="button"
          class="shrink-0 rounded-xl bg-[#0A0B0D] px-4 text-[13px] font-semibold text-white disabled:opacity-50"
          :disabled="loading"
          @click="doQuery()"
        >
          {{ loading ? '…' : '查询' }}
        </button>
      </div>

      <div class="rounded-xl border border-[#E8EBEE] bg-white px-3 py-3 text-[11px] text-[#5B616E]">
        <div class="mb-2 flex items-end justify-between gap-2">
          <div>
            <div class="text-[10px] font-semibold uppercase tracking-wide text-[#9AA0A6]">自建地址库</div>
            <div class="mt-0.5 text-[22px] font-bold tabular-nums text-[#0A0B0D]">{{ progress?.sso_pool_size ?? 0 }}</div>
          </div>
          <div class="text-right">
            <div
              class="text-[12px] font-semibold"
              :class="progress?.harvest?.status === 'running' ? 'text-emerald-600' : 'text-[#0A0B0D]'"
            >{{ harvestLabel }}</div>
            <div class="text-[10px] text-[#9AA0A6]">
              <template v-if="progress?.harvest?.phase === 'detail'">
                detail {{ progress?.harvest?.done_detail ?? 0 }}/{{ progress?.harvest?.total_detail ?? 0 }} · 新入库 {{ progress?.harvest?.seeded ?? 0 }}
              </template>
              <template v-else-if="progress?.harvest?.status === 'running'">
                列表 {{ progress?.harvest?.done_gids ?? 0 }}/{{ progress?.harvest?.total_gids ?? 0 }} · {{ harvestPct }}%
              </template>
              <template v-else>
                本轮新入库 +{{ progress?.harvest?.seeded ?? 0 }}
              </template>
            </div>
          </div>
        </div>
        <div class="mb-2 h-2 overflow-hidden rounded-full bg-[#EEF0F3]">
          <div
            class="h-full rounded-full transition-all duration-500"
            :class="progress?.harvest?.status === 'running' ? 'bg-emerald-500' : 'bg-[#0A0B0D]'"
            :style="{ width: harvestPct + '%' }"
          />
        </div>
        <div class="flex flex-wrap gap-x-3 gap-y-1">
          <span>开寄售: {{ progress?.open_consign_n ?? '-' }}</span>
          <span>镜像: {{ progress?.mirror?.status || '-' }}</span>
          <span>自扫: {{ progress?.own?.status || '-' }}</span>
          <span>普查行: {{ progress?.own_census_rows ?? 0 }}</span>
        </div>
        <p class="mt-1 text-[10px] text-[#9AA0A6]">{{ progress?.note || '' }} · 每 5 秒刷新</p>
        <div class="mt-1.5 flex flex-wrap gap-3">
          <button type="button" class="text-[11px] font-semibold text-[#0A0B0D]" @click="triggerMirror">合入对方总库</button>
          <button type="button" class="text-[11px] font-medium text-[#5B616E]" @click="triggerOwn">收割SSO + 补扫</button>
        </div>
      </div>

      <p v-if="err" class="text-center text-[12px] text-[#C41E3A]">{{ err }}</p>

      <!-- 本机活扫：仅白名单账号；用登录票 + SSO 库；固定 2s；可暂停 -->
      <section
        v-if="showLocalLive"
        class="rounded-xl border border-emerald-200 bg-emerald-50/40 p-4 space-y-3"
      >
        <div class="flex items-start justify-between gap-2">
          <div>
            <div class="text-[13px] font-semibold text-[#0A0B0D]">本机持仓活扫</div>
            <p class="mt-0.5 text-[11px] leading-relaxed text-[#5B616E]">
              用当前登录票、直连本机、固定间隔 {{ LIVEHOLD_GAP_MS / 1000 }} 秒扫地址库，汇总该藏品持仓分布。不经代理。
            </p>
          </div>
          <span class="shrink-0 rounded-full bg-white px-2 py-0.5 text-[10px] font-medium text-emerald-700 ring-1 ring-emerald-200">
            本地 {{ LIVEHOLD_GAP_MS / 1000 }}s
          </span>
        </div>

        <div class="flex items-center gap-2">
          <label class="text-[11px] text-[#5B616E]">扫描地址数</label>
          <input
            v-model.number="lhMaxSso"
            type="number"
            min="50"
            max="5000"
            class="h-9 w-24 rounded-lg border border-[#E8EBEE] bg-white px-2 text-[13px] tabular-nums outline-none"
            :disabled="lhBusy"
          />
        </div>

        <div class="flex flex-wrap gap-2">
          <button
            type="button"
            class="rounded-xl bg-emerald-600 px-4 py-2 text-[13px] font-semibold text-white disabled:opacity-50"
            :disabled="lhBusy || !result?.collection_id"
            @click="lhStart"
          >
            {{ lhBusy ? '扫描中…' : '开始本机扫描' }}
          </button>
          <button
            v-if="lhState === 'running'"
            type="button"
            class="rounded-xl border border-amber-300 bg-amber-50 px-4 py-2 text-[13px] font-semibold text-amber-800"
            @click="lhPause"
          >
            暂停
          </button>
          <button
            v-if="lhState === 'paused'"
            type="button"
            class="rounded-xl border border-emerald-300 bg-white px-4 py-2 text-[13px] font-semibold text-emerald-800"
            @click="lhResume"
          >
            继续
          </button>
          <button
            v-if="lhBusy || lhState === 'rate_cool'"
            type="button"
            class="rounded-xl border border-red-200 bg-red-50 px-4 py-2 text-[13px] font-semibold text-red-600"
            @click="lhStop"
          >
            停止
          </button>
        </div>

        <p v-if="!result?.collection_id" class="text-[11px] text-amber-700">请先上方查询并选中藏品</p>
        <p v-if="lhMsg" class="text-[11px] text-[#5B616E]">{{ lhMsg }}</p>

        <div v-if="lhProg.total > 0" class="space-y-2">
          <div class="flex justify-between text-[11px] text-[#5B616E]">
            <span>{{ lhProg.done }}/{{ lhProg.total }} · {{ lhPct }}%</span>
            <span class="tabular-nums">
              开仓{{ lhProg.ok }} · 关仓{{ lhProg.locked }} · 频控{{ lhProg.rate }} · 失败{{ lhProg.errors }}
            </span>
          </div>
          <div class="h-2 overflow-hidden rounded-full bg-white">
            <div class="h-full rounded-full bg-emerald-500 transition-all" :style="{ width: lhPct + '%' }" />
          </div>
          <div class="rounded-lg bg-white p-3">
            <div class="mb-2 text-[12px] font-semibold text-[#0A0B0D]">持仓分布（有效开仓样本）</div>
            <div v-for="row in lhDistRows" :key="row.key" class="mb-1.5">
              <div class="mb-0.5 flex justify-between text-[11px] text-[#5B616E]">
                <span>{{ row.key }}</span>
                <span class="tabular-nums">{{ row.count }} ({{ row.pct }}%)</span>
              </div>
              <div class="h-1.5 overflow-hidden rounded-full bg-[#EEF0F3]">
                <div class="h-full rounded-full bg-emerald-600" :style="{ width: Math.min(100, row.pct) + '%' }" />
              </div>
            </div>
          </div>
        </div>
      </section>

      <div v-if="candidates.length" class="rounded-xl border border-[#E8EBEE] bg-white p-3">
        <div class="mb-2 text-[12px] font-semibold">候选藏品</div>
        <button
          v-for="c in candidates"
          :key="c"
          type="button"
          class="mb-1 block w-full rounded-lg bg-[#F1F3F5] px-3 py-2 text-left text-[13px] active:bg-[#E8EBEE]"
          @click="doQuery(c)"
        >
          {{ c }}
        </button>
      </div>

      <section v-if="result" class="space-y-3">
        <div class="rounded-xl border border-[#E8EBEE] bg-white p-4">
          <div class="flex items-start justify-between gap-2">
            <div>
              <div class="text-[15px] font-bold">{{ result.collection_name }}</div>
              <div class="mt-0.5 text-[11px] text-[#9AA0A6]">ID {{ result.collection_id }} · {{ result.snapshot_updated_at || '--' }}</div>
            </div>
            <span class="rounded-full bg-[#F1F3F5] px-2 py-0.5 text-[11px] font-medium">{{ sourceLabel }}</span>
          </div>
          <div class="mt-3 grid grid-cols-3 gap-2 text-center">
            <div class="rounded-lg bg-[#F7F8FA] px-2 py-2">
              <div class="text-[10px] text-[#9AA0A6]">持有人数</div>
              <div class="text-[15px] font-bold tabular-nums">{{ result.holder_count }}</div>
            </div>
            <div class="rounded-lg bg-[#F7F8FA] px-2 py-2">
              <div class="text-[10px] text-[#9AA0A6]">总持仓</div>
              <div class="text-[15px] font-bold tabular-nums">{{ result.total_holding }}</div>
            </div>
            <div class="rounded-lg bg-[#F7F8FA] px-2 py-2">
              <div class="text-[10px] text-[#9AA0A6]">人均</div>
              <div class="text-[15px] font-bold tabular-nums">{{ Number(result.avg_holding_per_user || 0).toFixed(2) }}</div>
            </div>
            <div class="rounded-lg bg-[#F7F8FA] px-2 py-2">
              <div class="text-[10px] text-[#9AA0A6]">样本</div>
              <div class="text-[15px] font-bold tabular-nums">{{ result.sample_user_count }}</div>
            </div>
            <div class="rounded-lg bg-[#F7F8FA] px-2 py-2">
              <div class="text-[10px] text-[#9AA0A6]">流通</div>
              <div class="text-[15px] font-bold tabular-nums">{{ result.circulation_num }}</div>
            </div>
            <div class="rounded-lg bg-[#F7F8FA] px-2 py-2">
              <div class="text-[10px] text-[#9AA0A6]">星级</div>
              <div class="text-[15px] font-bold text-amber-600">{{ starText }}</div>
            </div>
          </div>
          <div v-if="result.sources_available" class="mt-2 text-[10px] text-[#9AA0A6]">
            镜像样本 {{ result.sources_available.mirror_sample }}
            · 自扫样本 {{ result.sources_available.own_sample }}
          </div>
        </div>

        <div class="rounded-xl border border-[#E8EBEE] bg-white p-4">
          <div class="mb-2 text-[13px] font-semibold">持仓分布</div>
          <div v-for="row in distRows" :key="row.key" class="mb-2">
            <div class="mb-0.5 flex justify-between text-[11px] text-[#5B616E]">
              <span>{{ row.key }}</span>
              <span class="tabular-nums">{{ row.count }} ({{ row.pct }}%)</span>
            </div>
            <div class="h-1.5 overflow-hidden rounded-full bg-[#EEF0F3]">
              <div class="h-full rounded-full bg-[#0A0B0D]" :style="{ width: Math.min(100, row.pct) + '%' }" />
            </div>
          </div>
        </div>

        <div v-if="historyRows.length" class="rounded-xl border border-[#E8EBEE] bg-white p-4">
          <div class="mb-2 text-[13px] font-semibold">历史</div>
          <div class="space-y-1.5">
            <div
              v-for="(h, i) in historyRows"
              :key="i"
              class="flex items-center justify-between text-[11px] text-[#5B616E]"
            >
              <span class="tabular-nums">{{ h.time }}</span>
              <span class="tabular-nums">人{{ h.holder_count }} / 仓{{ h.total_holding }}</span>
            </div>
          </div>
        </div>
      </section>

      <section v-if="segments.length" class="rounded-xl border border-[#E8EBEE] bg-white p-4">
        <div class="mb-2 text-[13px] font-semibold">分区星级一览</div>
        <div v-for="seg in segments" :key="seg.segment_id" class="mb-2 border-b border-[#F1F3F5] pb-2 last:border-0">
          <div class="text-[12px] font-medium">{{ seg.name }}</div>
          <div class="mt-1 flex flex-wrap gap-2 text-[10px] text-[#5B616E]">
            <span>1★ {{ seg.star_1_count }}</span>
            <span>2★ {{ seg.star_2_count }}</span>
            <span>3★ {{ seg.star_3_count }}</span>
            <span>4★ {{ seg.star_4_count }}</span>
            <span>5★ {{ seg.star_5_count }}</span>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>
