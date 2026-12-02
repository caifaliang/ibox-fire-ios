//! 本地设置持久化（易代理链接等）

use serde::{Deserialize, Serialize};
use std::path::PathBuf;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LocalSettings {
    #[serde(default)]
    pub proxy_api: String,
    #[serde(default)]
    pub api_base: String,
    #[serde(default)]
    pub workers: Option<usize>,
    /// 网站会员 JWT（不存密码）
    #[serde(default)]
    pub site_token: String,
    /// 网站用户名（仅展示恢复）
    #[serde(default)]
    pub site_user: String,
    /// iBox 开火 Token
    #[serde(default)]
    pub ibox_token: String,
    /// 成功时 Windows Toast 提醒（对齐 APK）
    #[serde(default = "default_true")]
    pub success_notify: bool,
    /// 持仓市值上次完整计价（涨跌对比）
    #[serde(default)]
    pub holdings_prev_mv: f64,
    /// 短信与验证码登录共用的 DEVICE-ID（极验在网站，不进客户端）
    #[serde(default)]
    pub login_device_id: String,
    /// local=本机极验；auto=服务端自动发码（默认）
    #[serde(default = "default_sms_captcha_mode")]
    pub sms_captcha_mode: String,
    /// 抢合路由：local | proxy（对齐 APK synthRoute）
    #[serde(default = "default_synth_route")]
    pub synth_route: String,
    /// 抢合可批量
    #[serde(default = "default_true")]
    pub synth_allow_batch: bool,
    /// 0=满额一批 1=每次1 10=每次10
    #[serde(default)]
    pub synth_batch_chunk: u32,
    #[serde(default)]
    pub nb_token: String,
    #[serde(default)]
    pub ib_token: String,
    /// 用户点「稍后」跳过的线上 versionCode；同号不再弹，更高号再提醒
    #[serde(default)]
    pub skipped_update_code: i32,
}

fn default_true() -> bool {
    true
}

fn default_synth_route() -> String {
    "local".into()
}

fn default_sms_captcha_mode() -> String {
    "auto".into()
}

impl Default for LocalSettings {
    fn default() -> Self {
        Self {
            proxy_api: String::new(),
            api_base: String::new(),
            workers: None,
            site_token: String::new(),
            site_user: String::new(),
            ibox_token: String::new(),
            success_notify: true,
            holdings_prev_mv: 0.0,
            login_device_id: String::new(),
            sms_captcha_mode: default_sms_captcha_mode(),
            synth_route: default_synth_route(),
            synth_allow_batch: true,
            synth_batch_chunk: 0,
            nb_token: String::new(),
            ib_token: String::new(),
            skipped_update_code: 0,
        }
    }
}

fn settings_path() -> PathBuf {
    // %LOCALAPPDATA%\ibox-fire\settings.json （Windows）
    if let Ok(base) = std::env::var("LOCALAPPDATA") {
        let p = PathBuf::from(base).join("ibox-fire");
        let _ = std::fs::create_dir_all(&p);
        return p.join("settings.json");
    }
    PathBuf::from("ibox-fire-settings.json")
}

pub fn load_settings() -> LocalSettings {
    let path = settings_path();
    match std::fs::read_to_string(&path) {
        Ok(s) => serde_json::from_str(&s).unwrap_or_default(),
        Err(_) => LocalSettings::default(),
    }
}

pub fn save_settings(s: &LocalSettings) {
    let path = settings_path();
    if let Ok(text) = serde_json::to_string_pretty(s) {
        let _ = std::fs::write(path, text);
    }
}
