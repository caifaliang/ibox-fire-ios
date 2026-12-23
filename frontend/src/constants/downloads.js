export const EXE_URL = '/downloads/ibox-fire.exe?v=27'
/** 带版本号，避免浏览器缓存旧包；与 android-version.json / ios-version.json 对齐 */
export const FIRE_APK_URL = '/downloads/ibox-fire-0.3.35.apk?v=137'
export const FIRE_IPA_URL = '/downloads/ibox-fire.ipa?v=62'

/** 苹果 IPA 自签教程：整段复制到抖音打开 */
export const DOUYIN_IPA_SIGN_COPY =
  '4.66 复制打开抖音，看看【西瓜爱折腾数码的作品】苹果手机最新全能签完美签名教程 兼容全部苹果系统，... https://v.douyin.com/un3hbol8ow4/ :9pm hod:/ x@F.hO 08/13'

export const FIRE_APK_LABEL = '0.3.35'
export const FIRE_IPA_LABEL = '1.0.51 · b62'

export function detectClientPlatform() {
  const ua = (navigator.userAgent || '').toLowerCase()
  if (/android/.test(ua)) return 'android'
  if (/iphone|ipad|ipod/.test(ua)) return 'ios'
  if (/windows/.test(ua)) return 'windows'
  return 'other'
}
