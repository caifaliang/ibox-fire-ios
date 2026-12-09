<script setup>
import { ref, watch, onMounted, computed } from 'vue'
import { X, Smartphone, Monitor } from 'lucide-vue-next'
import { Capacitor } from '@capacitor/core'
import { useAppStore } from '@/stores/app'
import { EXE_URL, FIRE_APK_URL, FIRE_IPA_URL, detectClientPlatform } from '@/constants/downloads'

const PROMPT_KEY = 'ibox_client_download_prompt'
const PROMPT_VER = 'fire-client-v4-039-ipa37'

const store = useAppStore()
const visible = ref(false)
const platform = detectClientPlatform()
const isNativeApp = Capacitor.isNativePlatform?.() || false

const hint = computed(() => {
  if (platform === 'android') return '推荐安装 Android 科技版，公告锁/捡漏等可本地运行。'
  if (platform === 'windows') return '可下 Windows / Android / iOS；iPhone 请下 IPA 后用侧载工具签名安装。'
  if (platform === 'ios') return '推荐下载 iOS 科技版 IPA，用侧载工具签名安装（Sideloadly / 巨魔 / 爱思等）。'
  return '科技客户端已上线：Windows / Android / iOS（IPA 需侧载签名）。'
})

function cstDateKey() {
  return new Date(Date.now() + 8 * 3600 * 1000).toISOString().slice(0, 10)
}

function shouldShow() {
  try {
    const raw = localStorage.getItem(PROMPT_KEY)
    if (!raw) return true
    const saved = JSON.parse(raw)
    if (saved?.ver !== PROMPT_VER) return true
    return saved?.day !== cstDateKey()
  } catch {
    return true
  }
}

function markClosed() {
  try {
    localStorage.setItem(
      PROMPT_KEY,
      JSON.stringify({ ver: PROMPT_VER, day: cstDateKey(), closedAt: Date.now() }),
    )
  } catch {}
}

function close() {
  visible.value = false
  markClosed()
}

function tryShow() {
  if (visible.value || isNativeApp || !store.user || !shouldShow()) return
  visible.value = true
}

onMounted(() => {
  if (store.user && !isNativeApp) setTimeout(tryShow, 600)
})

watch(() => store.user, (u) => {
  if (u && !isNativeApp) setTimeout(tryShow, 600)
})
</script>

<template>
  <Teleport to="body">
    <transition name="dl">
      <div
        v-if="visible"
        class="fixed inset-0 z-[199] flex items-end justify-center bg-black/45 px-4 pb-6 pt-16 sm:items-center sm:pb-0 sm:pt-0"
        @click.self="close"
      >
        <div
          class="w-full max-w-[420px] overflow-hidden rounded-2xl bg-white shadow-2xl ring-1 ring-black/5"
          role="dialog"
          aria-modal="true"
          aria-label="下载科技客户端"
        >
          <div class="flex items-start gap-3 border-b border-slate-100 px-4 py-3.5">
            <div class="mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-blue-600 text-white">
              <Smartphone :size="18" />
            </div>
            <div class="min-w-0 flex-1">
              <span class="mb-1 inline-block rounded-md bg-blue-50 px-2 py-0.5 text-[11px] font-medium text-blue-700">客户端</span>
              <h2 class="text-[15px] font-semibold leading-snug text-slate-900">下载 iBox 科技客户端</h2>
              <p class="mt-1 text-[12px] leading-relaxed text-slate-500">{{ hint }}</p>
            </div>
            <button
              type="button"
              class="shrink-0 rounded-full p-1.5 text-slate-400 transition hover:bg-slate-100 hover:text-slate-600"
              aria-label="关闭"
              @click="close"
            >
              <X :size="18" />
            </button>
          </div>

          <div class="space-y-2 px-4 py-3">
            <a
              :href="FIRE_IPA_URL"
              download="ibox-fire.ipa"
              class="flex items-center gap-3 rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-3 transition hover:border-zinc-300 hover:bg-white"
              :class="platform === 'ios' ? 'ring-2 ring-zinc-900/10' : ''"
              @click="markClosed"
            >
              <div class="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-zinc-900 text-white">
                <Smartphone :size="18" />
              </div>
              <div class="min-w-0 flex-1">
                <div class="text-[14px] font-medium text-slate-900">iOS 科技版</div>
                                <div class="text-[12px] text-slate-400">ibox-fire.ipa 1.0.27 · 需侧载签名</div>
              </div>
              <span class="shrink-0 text-[13px] font-medium text-zinc-900">下载 ›</span>
            </a>

            <a
              :href="FIRE_APK_URL"
              download="ibox-fire.apk"
              class="flex items-center gap-3 rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-3 transition hover:border-zinc-300 hover:bg-white"
              :class="platform === 'android' ? 'ring-2 ring-zinc-900/10' : ''"
              @click="markClosed"
            >
              <div class="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-zinc-900 text-white">
                <Smartphone :size="18" />
              </div>
              <div class="min-w-0 flex-1">
                <div class="text-[14px] font-medium text-slate-900">Android 科技版</div>
                <div class="text-[12px] text-slate-400">ibox-fire 0.3.15 · APK</div>
              </div>
              <span class="shrink-0 text-[13px] font-medium text-zinc-900">下载 ›</span>
            </a>

            <a
              :href="EXE_URL"
              download="ibox-fire.exe"
              class="flex items-center gap-3 rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-3 transition hover:border-zinc-300 hover:bg-white"
              :class="platform === 'windows' ? 'ring-2 ring-zinc-900/10' : ''"
              @click="markClosed"
            >
              <div class="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-zinc-900 text-white">
                <Monitor :size="18" />
              </div>
              <div class="min-w-0 flex-1">
                <div class="text-[14px] font-medium text-slate-900">Windows 客户端</div>
                <div class="text-[12px] text-slate-400">ibox-fire.exe · 约 11MB</div>
              </div>
              <span class="shrink-0 text-[13px] font-medium text-zinc-900">下载 ›</span>
            </a>

            <p class="rounded-xl bg-slate-50 px-3 py-2.5 text-[12px] leading-relaxed text-slate-500">
              iOS 包未签名：用电脑 Sideloadly，或手机巨魔 / 爱思等工具安装。
            </p>
          </div>

          <div class="border-t border-slate-100 px-4 py-3">
            <button
              type="button"
              class="h-11 w-full rounded-xl bg-zinc-900 text-[14px] font-medium text-white transition hover:bg-zinc-800"
              @click="close"
            >稍后再说</button>
          </div>
        </div>
      </div>
    </transition>
  </Teleport>
</template>

<style scoped>
.dl-enter-active,
.dl-leave-active {
  transition: opacity 0.22s ease;
}
.dl-enter-active > div,
.dl-leave-active > div {
  transition: transform 0.22s ease, opacity 0.22s ease;
}
.dl-enter-from,
.dl-leave-to {
  opacity: 0;
}
.dl-enter-from > div,
.dl-leave-to > div {
  opacity: 0;
  transform: translateY(16px) scale(0.98);
}
</style>
