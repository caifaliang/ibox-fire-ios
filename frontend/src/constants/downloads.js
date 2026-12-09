export const EXE_URL = '/downloads/ibox-fire.exe?v=27'
/** 带版本号，避免浏览器缓存旧 APK；同步改 android-version.json / _upload_apk_fast */
export const FIRE_APK_URL = '/downloads/ibox-fire-0.3.16.apk?v=118&r=2'
export const FIRE_IPA_URL = '/downloads/ibox-fire.ipa?v=39'

export function detectClientPlatform() {
  const ua = (navigator.userAgent || '').toLowerCase()
  if (/android/.test(ua)) return 'android'
  if (/iphone|ipad|ipod/.test(ua)) return 'ios'
  if (/windows/.test(ua)) return 'windows'
  return 'other'
}
