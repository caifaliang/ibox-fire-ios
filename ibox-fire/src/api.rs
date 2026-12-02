//! iBox 本地直连 + 网站代发短信 / 验证码登录
//!
//! - send_sms_auto、login_sms → 网站（极验与 DEVICE-ID 都在服务端，模型不进客户端）
//! - Token / 活动列表·详情·材料 → 直连 sail-api.ibox.art

use crate::config::{jwt_is_auth_fail, jwt_uid};
use crate::crypto::decrypt_response;
use anyhow::{anyhow, Context, Result};
use serde::{Deserialize, Deserializer, Serialize};
use serde_json::Value;
use std::time::{SystemTime, UNIX_EPOCH};

const IBOX: &str = "https://sail-api.ibox.art";

fn deserialize_flex_string<'de, D>(deserializer: D) -> Result<String, D::Error>
where
    D: Deserializer<'de>,
{
    use serde::de::Visitor;

    struct FlexStr;
    impl<'de> Visitor<'de> for FlexStr {
        type Value = String;
        fn expecting(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
            f.write_str("string or number")
        }
        fn visit_str<E: serde::de::Error>(self, v: &str) -> Result<String, E> {
            Ok(v.to_string())
        }
        fn visit_string<E: serde::de::Error>(self, v: String) -> Result<String, E> {
            Ok(v)
        }
        fn visit_i64<E: serde::de::Error>(self, v: i64) -> Result<String, E> {
            Ok(v.to_string())
        }
        fn visit_u64<E: serde::de::Error>(self, v: u64) -> Result<String, E> {
            Ok(v.to_string())
        }
        fn visit_none<E: serde::de::Error>(self) -> Result<String, E> {
            Ok(String::new())
        }
        fn visit_unit<E: serde::de::Error>(self) -> Result<String, E> {
            Ok(String::new())
        }
    }
    deserializer.deserialize_any(FlexStr)
}

fn deserialize_flex_i64<'de, D>(deserializer: D) -> Result<i64, D::Error>
where
    D: Deserializer<'de>,
{
    use serde::de::Visitor;

    struct FlexI64;
    impl<'de> Visitor<'de> for FlexI64 {
        type Value = i64;
        fn expecting(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
            f.write_str("number or string")
        }
        fn visit_i64<E: serde::de::Error>(self, v: i64) -> Result<i64, E> {
            Ok(v)
        }
        fn visit_u64<E: serde::de::Error>(self, v: u64) -> Result<i64, E> {
            Ok(v as i64)
        }
        fn visit_str<E: serde::de::Error>(self, v: &str) -> Result<i64, E> {
            v.parse().map_err(serde::de::Error::custom)
        }
        fn visit_none<E: serde::de::Error>(self) -> Result<i64, E> {
            Ok(0)
        }
        fn visit_unit<E: serde::de::Error>(self) -> Result<i64, E> {
            Ok(0)
        }
    }
    deserializer.deserialize_any(FlexI64)
}

#[derive(Clone)]
pub struct ApiClient {
    /// 网站 API（仅发短信极验）
    site_base: String,
    http: reqwest::Client,
}

#[derive(Debug, Clone, Deserialize)]
pub struct SynthActivity {
    pub id: i64,
    pub name: String,
    #[serde(
        default,
        alias = "startTime",
        deserialize_with = "deserialize_flex_string"
    )]
    pub start_time: String,
    #[serde(
        default,
        alias = "maxSyntheticNum",
        deserialize_with = "deserialize_flex_i64"
    )]
    pub max_synthetic_num: i64,
}

impl SynthActivity {
    pub fn start_label(&self) -> &str {
        &self.start_time
    }

    pub fn max_num(&self) -> i64 {
        self.max_synthetic_num
    }
}

#[derive(Debug, Clone, Deserialize)]
pub struct ActivityDetail {
    pub id: i64,
    pub name: String,
    #[serde(default)]
    pub channels: Vec<SynthChannel>,
    #[serde(default)]
    pub materials: Vec<SynthMaterial>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct SynthChannel {
    pub id: i64,
    pub name: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct SynthMaterial {
    #[serde(default)]
    pub gid: i64,
    pub name: String,
    #[serde(default, alias = "albumId")]
    pub album_id: i64,
}

impl SynthMaterial {
    pub fn album_id(&self) -> i64 {
        self.album_id
    }
}

fn auth_header(token: &str) -> String {
    let t = token.trim();
    if t.starts_with("Bearer ") {
        t.to_string()
    } else {
        format!("Bearer {t}")
    }
}

fn device_id(token: &str) -> String {
    crate::ibox_client::make_device_id(token)
}

/// 短信与验证码登录共用。换设备号会让已发出的验证码失效。
fn login_device_id() -> String {
    let mut s = crate::settings::load_settings();
    let cur = s.login_device_id.trim().to_string();
    if cur.len() >= 8 {
        return cur;
    }
    let id = format!("dev_{}", uuid::Uuid::new_v4().simple());
    s.login_device_id = id.clone();
    crate::settings::save_settings(&s);
    id
}

fn remember_login_device(id: &str) {
    let id = id.trim();
    if id.len() < 8 {
        return;
    }
    let mut s = crate::settings::load_settings();
    if s.login_device_id != id {
        s.login_device_id = id.to_string();
        crate::settings::save_settings(&s);
    }
}

impl ApiClient {
    pub fn new() -> Self {
        let site_base = std::env::var("IBOX_API_BASE")
            .unwrap_or_else(|_| "https://m.iboxai.top/api".into());
        let site_base = site_base
            .replace("ai.iboxai.top", "m.iboxai.top")
            .trim_end_matches('/')
            .to_string();
        Self {
            site_base,
            http: reqwest::Client::builder()
                .timeout(std::time::Duration::from_secs(45))
                .danger_accept_invalid_certs(true)
                .build()
                .expect("http client"),
        }
    }

    pub fn with_base(base: impl Into<String>) -> Self {
        let mut c = Self::new();
        c.site_base = base.into().trim_end_matches('/').to_string();
        c
    }

    pub fn base_url(&self) -> &str {
        &self.site_base
    }

    // ── 网站：仅发短信自动极验 ──

    pub async fn send_sms_auto(&self, phone: &str, proxy: &str) -> Result<()> {
        #[derive(Serialize)]
        struct Req<'a> {
            phone: &'a str,
            proxy: &'a str,
            device_id: &'a str,
            chain: &'a str,
        }
        #[derive(Deserialize)]
        struct Resp {
            status: String,
            #[serde(default)]
            message: Option<String>,
            #[serde(default)]
            device_id: Option<String>,
        }
        let did = login_device_id();
        let url = format!("{}/snipe/send-sms-auto", self.site_base);
        let resp = self
            .http
            .post(&url)
            .timeout(std::time::Duration::from_secs(8))
            .json(&Req {
                phone,
                proxy,
                device_id: &did,
                chain: "auto",
            })
            .send()
            .await
            .map_err(|e| map_site_err(&url, e))?;
        let status = resp.status();
        let text = resp.text().await?;
        if !status.is_success() {
            return Err(anyhow!(
                "网站返回 {}：{}",
                status,
                text.chars().take(120).collect::<String>()
            ));
        }
        let r: Resp = serde_json::from_str(&text)
            .with_context(|| format!("解析失败: {}", text.chars().take(80).collect::<String>()))?;
        if r.status == "ok" {
            if let Some(back) = r.device_id.as_deref() {
                remember_login_device(back);
            }
            Ok(())
        } else {
            Err(anyhow!(r.message.unwrap_or_else(|| "发送失败".into())))
        }
    }

    // ── 本地直连 iBox ──

    async fn ibox_get_json(&self, path: &str, token: &str) -> Result<Value> {
        let url = format!("{IBOX}{path}");
        let resp = self
            .http
            .get(&url)
            .header("Authorization", auth_header(token))
            .header("platform-type", "1")
            .header("channel", "website")
            .header("device-id", device_id(token))
            .header("User-Agent", "Dart/3.11 (dart:io)")
            .header("accept", "application/json")
            .header("Content-Type", "application/json;charset=UTF-8")
            .send()
            .await
            .map_err(|e| anyhow!("直连 iBox 失败: {e}"))?;
        let text = resp.text().await?;
        parse_ibox_body(&text)
    }

    /// 验证码登录走网站 /snipe/login，带上与发短信相同的 device_id。
    pub async fn login_sms(&self, phone: &str, code: &str, _proxy: &str) -> Result<(String, i64)> {
        let did = login_device_id();
        let url = format!("{}/snipe/login", self.site_base);
        let body = serde_json::json!({
            "phone": phone,
            "code": code,
            "device_id": did,
            "direct": "1",
        });
        let resp = self
            .http
            .post(&url)
            .timeout(std::time::Duration::from_secs(60))
            .json(&body)
            .send()
            .await
            .map_err(|e| map_site_err(&url, e))?;
        let status = resp.status();
        let text = resp.text().await?;
        if !status.is_success() {
            return Err(anyhow!(
                "网站返回 {}：{}",
                status,
                text.chars().take(120).collect::<String>()
            ));
        }
        let data: Value = serde_json::from_str(&text)
            .with_context(|| format!("解析失败: {}", text.chars().take(80).collect::<String>()))?;
        if data.get("status").and_then(|s| s.as_str()) != Some("ok") {
            let msg = data
                .get("message")
                .and_then(|m| m.as_str())
                .unwrap_or("登录失败");
            return Err(anyhow!("{msg}"));
        }
        if let Some(back) = data.get("device_id").and_then(|v| v.as_str()) {
            remember_login_device(back);
        }
        let token = data
            .get("token")
            .and_then(|t| t.as_str())
            .ok_or_else(|| anyhow!("无 token"))?
            .trim()
            .trim_start_matches("Bearer ")
            .to_string();
        let uid = data
            .get("user_id")
            .and_then(|u| u.as_i64())
            .or_else(|| jwt_uid(&token))
            .unwrap_or(0);
        Ok((token, uid))
    }

    /// Token：本地解析 JWT（不经网站）
    pub async fn verify_token(&self, token: &str) -> Result<(String, i64)> {
        let mut t = token.trim().to_string();
        if let Some(rest) = t.strip_prefix("Bearer ") {
            t = rest.to_string();
        }
        let uid = jwt_uid(&t).ok_or_else(|| anyhow!("Token 无效（无法解析 userId）"))?;
        // 检查 exp
        if let Some(exp) = jwt_exp(&t) {
            let now = SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .map(|d| d.as_secs() as i64)
                .unwrap_or(0);
            if exp < now {
                return Err(anyhow!("Token 已过期，请重新登录"));
            }
        }
        Ok((t, uid))
    }

    /// 验活：必须打真实接口（对齐 ops APK SiteApi.verifyToken）。
    /// 仅看 JWT exp 会把「未到点但已服务端作废」的票判成有效。
    pub async fn probe_token_live(&self, token: &str) -> Result<(String, i64)> {
        let (t, uid) = self.verify_token(token).await?;
        let data = self
            .ibox_get_json(
                "/ibox-synthesis-service-go/synthetic/activity/list?pageNo=1&pageSize=1",
                &t,
            )
            .await?;
        let code = data.get("code").and_then(|c| c.as_i64()).unwrap_or(-1);
        let msg = data
            .get("message")
            .and_then(|m| m.as_str())
            .unwrap_or("")
            .trim()
            .to_string();
        if code == 0 {
            return Ok((t, uid));
        }
        if jwt_is_auth_fail(code, &msg) || looks_like_dead_token(code, &msg) {
            return Err(anyhow!(if msg.is_empty() {
                "Token 已失效".into()
            } else {
                msg
            }));
        }
        // 非鉴权业务错（限流等）：仍算票可用
        if code > 0 {
            return Ok((t, uid));
        }
        Err(anyhow!(if msg.is_empty() {
            format!("验活失败 code={code}")
        } else {
            msg
        }))
    }

    pub async fn fetch_activities(&self, q: &str, token: &str) -> Result<Vec<SynthActivity>> {
        let q = q.trim();
        if q.chars().all(|c| c.is_ascii_digit()) && !q.is_empty() {
            if let Ok(detail) = self.fetch_activity_detail(q.parse()?, token).await {
                return Ok(vec![SynthActivity {
                    id: detail.id,
                    name: detail.name,
                    start_time: String::new(),
                    max_synthetic_num: 0,
                }]);
            }
        }
        let mut path =
            "/ibox-synthesis-service-go/synthetic/activity/list?pageNo=1&pageSize=20".to_string();
        if !q.is_empty() {
            path.push_str(&format!("&name={}", urlencoding_lite(q)));
        }
        let data = self.ibox_get_json(&path, token).await?;
        let code = data.get("code").and_then(|c| c.as_i64()).unwrap_or(-1);
        if code != 0 {
            let msg = data
                .get("message")
                .and_then(|m| m.as_str())
                .unwrap_or("拉取活动失败");
            return Err(anyhow!("{msg}"));
        }
        let list = data
            .pointer("/data/list")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        let mut out = Vec::new();
        for a in list {
            let id = a.get("id").and_then(|x| x.as_i64()).unwrap_or(0);
            if id <= 0 {
                continue;
            }
            let name = a
                .get("name")
                .and_then(|x| x.as_str())
                .unwrap_or("")
                .to_string();
            let start_time = match a.get("startTime") {
                Some(Value::String(s)) => s.clone(),
                Some(Value::Number(n)) => n.to_string(),
                _ => String::new(),
            };
            out.push(SynthActivity {
                id,
                name,
                start_time,
                max_synthetic_num: a
                    .get("userMaxSyntheticNum")
                    .or_else(|| a.get("maxSyntheticNum"))
                    .and_then(|x| x.as_i64())
                    .unwrap_or(0),
            });
        }
        Ok(out)
    }

    pub async fn fetch_activity_detail(&self, id: i64, token: &str) -> Result<ActivityDetail> {
        let path = format!("/ibox-synthesis-service-go/synthetic/activity/detail?id={id}");
        let data = self.ibox_get_json(&path, token).await?;
        let code = data.get("code").and_then(|c| c.as_i64()).unwrap_or(-1);
        if code != 0 {
            let msg = data
                .get("message")
                .and_then(|m| m.as_str())
                .unwrap_or("活动详情失败");
            return Err(anyhow!("{msg}"));
        }
        let a = data.get("data").cloned().unwrap_or(Value::Null);
        let name = a
            .get("name")
            .and_then(|x| x.as_str())
            .unwrap_or("")
            .to_string();
        let mut channels = Vec::new();
        let empty = vec![];
        let ch_raw = a
            .get("channels")
            .and_then(|v| v.as_array())
            .unwrap_or(&empty);
        for ch in ch_raw {
            let cid = ch
                .get("syntheticActivityId")
                .and_then(|x| x.as_i64())
                .unwrap_or(0);
            if cid <= 0 {
                continue;
            }
            let cname = ch
                .get("name")
                .or_else(|| ch.get("channelName"))
                .or_else(|| ch.get("title"))
                .and_then(|x| x.as_str())
                .unwrap_or("")
                .trim()
                .to_string();
            channels.push(SynthChannel {
                id: cid,
                name: if cname.is_empty() {
                    format!("通道 {cid}")
                } else {
                    cname
                },
            });
        }
        let mut materials = Vec::new();
        if let Some(first) = channels.first() {
            if let Ok(mats) = self.fetch_channel_materials(first.id, token).await {
                materials = mats;
            }
        }
        Ok(ActivityDetail {
            id: a.get("id").and_then(|x| x.as_i64()).unwrap_or(id),
            name,
            channels,
            materials,
        })
    }

    pub async fn fetch_channel_materials(
        &self,
        center_id: i64,
        token: &str,
    ) -> Result<Vec<SynthMaterial>> {
        let path = format!("/ibox-synthesis-service-go/synthetic/center/{center_id}");
        let data = self.ibox_get_json(&path, token).await?;
        let code = data.get("code").and_then(|c| c.as_i64()).unwrap_or(-1);
        if code != 0 {
            let msg = data
                .get("message")
                .and_then(|m| m.as_str())
                .unwrap_or("获取材料失败");
            return Err(anyhow!("{msg}"));
        }
        let c = data.get("data").cloned().unwrap_or(Value::Null);
        let mut materials = Vec::new();
        let empty = vec![];
        let burn = c
            .get("burnAlbums")
            .and_then(|v| v.as_array())
            .unwrap_or(&empty);
        for bg in burn {
            let gid = bg.get("groupId").and_then(|x| x.as_i64()).unwrap_or(0);
            let albums = bg
                .get("albums")
                .and_then(|v| v.as_array())
                .cloned()
                .unwrap_or_default();
            let group_name = bg
                .get("groupName")
                .or_else(|| bg.get("name"))
                .and_then(|x| x.as_str())
                .unwrap_or("")
                .trim()
                .to_string();
            for alb in albums {
                let aid = alb.get("id").and_then(|x| x.as_i64()).unwrap_or(0);
                let aname = alb
                    .get("name")
                    .or_else(|| alb.get("albumName"))
                    .and_then(|x| x.as_str())
                    .unwrap_or("")
                    .trim()
                    .to_string();
                let name = if !aname.is_empty() {
                    aname
                } else if !group_name.is_empty() {
                    group_name.clone()
                } else if aid > 0 {
                    format!("材料 #{aid}")
                } else {
                    String::new()
                };
                materials.push(SynthMaterial {
                    gid,
                    name,
                    album_id: aid,
                });
            }
        }
        Ok(materials)
    }
}

fn looks_like_dead_token(code: i64, message: &str) -> bool {
    if code == 401 || code == 403 {
        return true;
    }
    let m = message;
    m.contains("密码错误")
        || m.contains("Token无效")
        || m.to_ascii_lowercase().contains("token无效")
        || m.contains("Token 无效")
        || (m.to_ascii_lowercase().contains("token") && m.contains("无效"))
}

fn parse_ibox_body(text: &str) -> Result<Value> {
    let v: Value = serde_json::from_str(text)
        .with_context(|| format!("iBox 响应非 JSON: {}", text.chars().take(80).collect::<String>()))?;
    if v.get("encryptKey").is_some() {
        let plain = decrypt_response(text)?;
        return serde_json::from_str(&plain).context("解密后 JSON 解析失败");
    }
    Ok(v)
}

fn jwt_exp(token: &str) -> Option<i64> {
    let payload = token.split('.').nth(1)?;
    let mut p = payload.to_string();
    while p.len() % 4 != 0 {
        p.push('=');
    }
    use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine};
    let bytes = URL_SAFE_NO_PAD
        .decode(p.as_bytes())
        .or_else(|_| base64::engine::general_purpose::STANDARD.decode(p.as_bytes()))
        .ok()?;
    let v: Value = serde_json::from_slice(&bytes).ok()?;
    v.get("exp").and_then(|x| x.as_i64())
}

fn urlencoding_lite(s: &str) -> String {
    let mut out = String::new();
    for b in s.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(b as char);
            }
            _ => out.push_str(&format!("%{b:02X}")),
        }
    }
    out
}

fn map_site_err(url: &str, e: reqwest::Error) -> anyhow::Error {
    if e.is_connect() {
        anyhow!("无法连接网站 {url}（发短信极验需要网站；登录/活动已本地直连）")
    } else if e.is_timeout() {
        anyhow!("网站请求超时（极验可能较慢，请重试）")
    } else {
        anyhow!("网站网络错误: {e}")
    }
}
