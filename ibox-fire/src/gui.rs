//! Windows GUI — 对齐 Android APK Tabs（Screens.kt）本地客户端

use chrono::Timelike;
use eframe::egui;
use ibox_fire::alert_watch_engine::{AlertWatchConfig, AlertWatchEngine};
use ibox_fire::announce_engine::{AnnounceConfig, AnnounceEngine};
use ibox_fire::api::{ActivityDetail, ApiClient, SynthActivity, SynthChannel, SynthMaterial};
use ibox_fire::batch_engine::{BatchConfig, BatchEngine};
use ibox_fire::buy_engine::{BuyConfig, BuyEngine};
use ibox_fire::presale_engine::{prestored_captchas, PresaleConfig, PresaleEngine};
use ibox_fire::holdings_engine::{HoldingGroup, HoldingQuote, HoldingsBrowse, HoldingsPage};
use ibox_fire::precision_engine::{PrecisionBrowse, PrecisionHolding, PrecisionOrder};
use ibox_fire::proxy::{
    effective_extract_url, extract_alive_for_synth, extract_alive_pool, MIN_ALIVE, SYNTH_EXTRACT_N,
};
use ibox_fire::recommend_lock_engine::{RecommendLockConfig, RecommendLockEngine};
use ibox_fire::segment_snipe_engine::{
    load_segments, SegmentInfo, SegmentSnipeConfig, SegmentSnipeEngine,
};
use ibox_fire::query_engine::{QueryConfig, QueryEngine, QueryResult};
use ibox_fire::sell_engine::{SellConfig, SellEngine};
use ibox_fire::settings::{load_settings, save_settings, LocalSettings};
use ibox_fire::success_notify;
use ibox_fire::multi_tech::{
    IbMarketItem, IbSaleItem, NbMarketHit, NbPresaleItem, PlatformLoginOk, TechTaskStatus,
};
use ibox_fire::site_api::{
    AlbumTradeRecord, AlbumTradesPage, CollHit, IboxMarketItem, PaperBoardRow, PaperTradeRow,
    PaperWalletSnapshot, PlatformTradeRow, PlatformTradesPage, PresaleItem, QuotaInfo, SiteClient,
    SiteUser,
};
use ibox_fire::sweep_engine::{
    SweepBrowse, SweepConfig, SweepEngine, SweepMarkerOrder, SweepSelectedItem, SweepSeller,
    SweepWhGroup, SweepWhItem,
};
use ibox_fire::{
    get_materials, merge_list, parse_fire_time_hms, FireConfig, FireEngine, NbMergeItem,
    NbMergeMaterial, NbSynthConfig, NbSynthEngine,
};
use std::collections::{HashMap, HashSet};
use std::sync::mpsc;
use std::sync::Arc;

/// 持仓市值卡片版本
const APP_VERSION_CODE: i32 = 32;
const APP_VERSION_NAME: &str = "0.3.31";

fn open_url(url: &str) {
    let _ = std::process::Command::new("cmd")
        .args(["/C", "start", "", url])
        .spawn();
}

fn json_enc_string(s: &str) -> String {
    serde_json::to_string(s).unwrap_or_else(|_| format!("\"{s}\""))
}

fn jwt_payload_json(token: &str) -> serde_json::Value {
    let raw = token.trim().strip_prefix("Bearer ").unwrap_or(token.trim());
    let Some(part) = raw.split('.').nth(1) else {
        return serde_json::json!({});
    };
    let mut b64 = part.replace('-', "+").replace('_', "/");
    while b64.len() % 4 != 0 {
        b64.push('=');
    }
    match base64::Engine::decode(&base64::engine::general_purpose::STANDARD, &b64) {
        Ok(bytes) => serde_json::from_slice(&bytes).unwrap_or(serde_json::json!({})),
        Err(_) => serde_json::json!({}),
    }
}

/// 构建官方 H5 注入包并打开外置浏览器（同源 /oh5/pc-boot.html）
fn open_official_h5_browser(access: &str, uid: i64, device_id: &str) -> Result<(), String> {
    let access = access
        .trim()
        .strip_prefix("Bearer ")
        .unwrap_or(access.trim());
    if access.is_empty() || !access.starts_with("eyJ") {
        return Err("请先登录 iBox".into());
    }
    let payload = jwt_payload_json(access);
    let uid = if uid > 0 {
        uid
    } else {
        payload
            .get("userId")
            .or_else(|| payload.get("user_id"))
            .and_then(|v| v.as_i64())
            .unwrap_or(0)
    };
    let exp_sec = payload.get("exp").and_then(|v| v.as_i64()).unwrap_or(0);
    let exp_ms = if exp_sec > 0 { exp_sec * 1000 } else { 0 };
    let sso = payload
        .get("ssoUserId")
        .or_else(|| payload.get("sub"))
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let mobile = payload
        .get("preferred_username")
        .or_else(|| payload.get("phone"))
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let wallet = payload
        .get("walletAddress")
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let did = {
        let d = device_id.trim();
        if d.len() >= 8 {
            d.to_string()
        } else {
            ibox_fire::ibox_client::make_device_id(access)
        }
    };
    // 对齐 APK SharedPrefsPack：缺 kycRecord.secondKycStatus 会误弹「实名认证后才能购买」
    let user_info = serde_json::json!({
        "userId": uid,
        "walletAddress": wallet,
        "userName": if !mobile.is_empty() {
            mobile.clone()
        } else if uid > 0 {
            format!("u{uid}")
        } else {
            "ibox".into()
        },
        "avatar": "",
        "mobile": mobile,
        "ssoUserId": sso,
        "kycRecord": {
            "idCardName": "",
            "idCardNo": "",
            "firstKycStatus": 1,
            "secondKycStatus": 1,
            "operationTime": ""
        },
        "rwaQualityInspector": false,
    });
    let mut entries = serde_json::Map::new();
    entries.insert(
        "access_token".into(),
        serde_json::Value::String(json_enc_string(access)),
    );
    entries.insert(
        "device_id".into(),
        serde_json::Value::String(json_enc_string(&did)),
    );
    if uid > 0 {
        entries.insert(
            "user_id".into(),
            serde_json::Value::String(uid.to_string()),
        );
    }
    if exp_ms > 0 {
        entries.insert(
            "ibTokenExpiredAt".into(),
            serde_json::Value::String(exp_ms.to_string()),
        );
    }
    if !sso.is_empty() {
        entries.insert(
            "ssoUserId".into(),
            serde_json::Value::String(json_enc_string(&sso)),
        );
    }
    entries.insert(
        "login_type".into(),
        serde_json::Value::String("1".into()),
    );
    // 跳过官方隐私欢迎页，避免 PC 弹窗后黑屏卡住
    entries.insert(
        "privacy_consent_accepted".into(),
        serde_json::Value::String("true".into()),
    );
    entries.insert(
        "authPrivacyCacheKey".into(),
        serde_json::Value::String(json_enc_string("1")),
    );
    entries.insert(
        "user_info".into(),
        serde_json::Value::String(json_enc_string(&user_info.to_string())),
    );
    let pack = serde_json::json!({
        "entries": entries,
        "cookieToken": access,
        "cookieExpiredAt": if exp_ms > 0 { exp_ms.to_string() } else { String::new() },
        "deviceId": did,
        "uid": uid,
    });
    let raw = serde_json::to_vec(&pack).map_err(|e| e.to_string())?;
    let b64 = base64::Engine::encode(&base64::engine::general_purpose::URL_SAFE_NO_PAD, &raw);
    let url = format!("https://m.iboxai.top/oh5/pc-boot.html?v=20261130d#pack={b64}");
    open_url(&url);
    Ok(())
}

/// NewBee 官方 H5：外置浏览器打开，URL 带 token（对齐 APK OfficialNbH5 默认市场）
fn open_nb_official_h5_browser(token: &str) -> Result<(), String> {
    let token = token.trim();
    if token.is_empty() {
        return Err("请先登录 NewBee".into());
    }
    let enc = urlencoding::encode(token);
    let url = format!("https://h5.newbee.net.cn/?token={enc}#/pages/musicMarket/index");
    open_url(&url);
    Ok(())
}

/// 全局 UI Token — 左导航壳 · 浅底 · 蓝主色
mod theme {
    use eframe::egui::{self, Color32, Frame, Margin, RichText, Sense, Stroke, Vec2};

    pub const BG: Color32 = Color32::from_rgb(243, 244, 246); // BG_APP
    pub const SURFACE: Color32 = Color32::from_rgb(255, 255, 255);
    pub const CARD: Color32 = SURFACE;
    pub const SURFACE_MUTED: Color32 = Color32::from_rgb(248, 249, 251); // SURFACE_2
    pub const BORDER: Color32 = Color32::from_rgb(227, 230, 235);
    pub const BORDER_SUBTLE: Color32 = Color32::from_rgb(241, 245, 249);
    pub const BORDER_HI: Color32 = Color32::from_rgb(201, 207, 216);
    pub const BORDER_FOCUS: Color32 = Color32::from_rgb(47, 111, 235);
    pub const TEXT: Color32 = Color32::from_rgb(31, 35, 41);
    pub const TEXT_SECONDARY: Color32 = Color32::from_rgb(91, 100, 112);
    pub const MUTED: Color32 = Color32::from_rgb(154, 163, 175);
    pub const BRAND: Color32 = TEXT;
    pub const PRIMARY: Color32 = Color32::from_rgb(47, 111, 235);
    pub const PRIMARY_HOVER: Color32 = Color32::from_rgb(37, 95, 212);
    pub const PRIMARY_SOFT: Color32 = Color32::from_rgb(232, 240, 254);
    pub const ACCENT: Color32 = PRIMARY;
    pub const ACCENT_SOFT: Color32 = PRIMARY_SOFT;
    pub const BLUE: Color32 = PRIMARY;
    pub const GREEN: Color32 = Color32::from_rgb(22, 163, 74);
    pub const GREEN_BG: Color32 = Color32::from_rgb(220, 252, 231);
    pub const RED: Color32 = Color32::from_rgb(220, 38, 38);
    pub const RED_BG: Color32 = Color32::from_rgb(254, 226, 226);
    pub const WARN: Color32 = Color32::from_rgb(217, 119, 6);
    pub const WARN_BG: Color32 = Color32::from_rgb(255, 247, 237);
    pub const INFO_BG: Color32 = PRIMARY_SOFT;
    pub const TOPBAR: Color32 = SURFACE;
    pub const TOPBAR_TEXT: Color32 = TEXT;
    pub const TOPBAR_SUB: Color32 = MUTED;
    pub const INPUT_BG: Color32 = SURFACE_MUTED;
    pub const DIVIDER: Color32 = BORDER;
    pub const LOG_BG: Color32 = SURFACE_MUTED;
    pub const TAB_BAR: Color32 = SURFACE;

    pub fn apply(ctx: &egui::Context) {
        let mut style = (*ctx.style()).clone();
        style.spacing.item_spacing = Vec2::new(8.0, 6.0);
        style.spacing.button_padding = Vec2::new(12.0, 5.0);
        style.spacing.indent = 12.0;
        style.spacing.interact_size.y = 28.0;
        style.text_styles.insert(
            egui::TextStyle::Body,
            egui::FontId::new(13.0, egui::FontFamily::Proportional),
        );
        style.text_styles.insert(
            egui::TextStyle::Button,
            egui::FontId::new(13.0, egui::FontFamily::Proportional),
        );
        style.text_styles.insert(
            egui::TextStyle::Heading,
            egui::FontId::new(18.0, egui::FontFamily::Proportional),
        );
        style.text_styles.insert(
            egui::TextStyle::Small,
            egui::FontId::new(11.5, egui::FontFamily::Proportional),
        );
        style.text_styles.insert(
            egui::TextStyle::Monospace,
            egui::FontId::new(12.0, egui::FontFamily::Monospace),
        );
        ctx.set_style(style);

        let mut v = egui::Visuals::light();
        v.panel_fill = BG;
        v.window_fill = SURFACE;
        v.extreme_bg_color = SURFACE;
        v.faint_bg_color = SURFACE_MUTED;
        v.widgets.noninteractive.bg_fill = SURFACE;
        v.widgets.noninteractive.bg_stroke = Stroke::new(1.0_f32, BORDER);
        v.widgets.noninteractive.fg_stroke = Stroke::new(1.0_f32, TEXT);
        v.widgets.inactive.bg_fill = SURFACE;
        v.widgets.inactive.weak_bg_fill = SURFACE;
        v.widgets.inactive.bg_stroke = Stroke::new(1.0_f32, BORDER_HI);
        v.widgets.inactive.fg_stroke = Stroke::new(1.0_f32, TEXT);
        v.widgets.hovered.bg_fill = PRIMARY_SOFT;
        v.widgets.hovered.weak_bg_fill = PRIMARY_SOFT;
        v.widgets.hovered.bg_stroke = Stroke::new(1.0_f32, PRIMARY);
        v.widgets.active.bg_fill = PRIMARY_SOFT;
        v.widgets.active.bg_stroke = Stroke::new(1.5_f32, PRIMARY);
        v.selection.bg_fill = PRIMARY_SOFT;
        v.selection.stroke = Stroke::new(1.0_f32, PRIMARY);
        let r = egui::Rounding::same(8.0);
        v.widgets.noninteractive.rounding = r;
        v.widgets.inactive.rounding = r;
        v.widgets.hovered.rounding = r;
        v.widgets.active.rounding = r;
        v.window_rounding = egui::Rounding::same(12.0);
        ctx.set_visuals(v);
    }

    pub fn card_frame() -> Frame {
        Frame::none()
            .fill(CARD)
            .stroke(Stroke::new(1.0_f32, BORDER))
            .rounding(egui::Rounding::same(12.0))
            .inner_margin(Margin::same(12.0))
            .outer_margin(Margin::symmetric(0.0, 4.0))
    }

    pub fn quota_banner() -> Frame {
        Frame::none()
            .fill(WARN_BG)
            .stroke(Stroke::new(1.0_f32, Color32::from_rgb(253, 230, 138)))
            .rounding(egui::Rounding::same(8.0))
            .inner_margin(Margin::symmetric(12.0, 9.0))
            .outer_margin(Margin::symmetric(0.0, 4.0))
    }

    pub fn info_banner() -> Frame {
        Frame::none()
            .fill(INFO_BG)
            .stroke(Stroke::new(1.0_f32, Color32::from_rgb(191, 219, 254)))
            .rounding(egui::Rounding::same(8.0))
            .inner_margin(Margin::symmetric(12.0, 9.0))
            .outer_margin(Margin::symmetric(0.0, 4.0))
    }

    pub fn compact_list_frame() -> Frame {
        Frame::none()
            .fill(SURFACE)
            .stroke(Stroke::new(1.0_f32, BORDER_SUBTLE))
            .rounding(egui::Rounding::same(8.0))
            .inner_margin(Margin::symmetric(0.0, 0.0))
    }

    pub fn soft_card() -> Frame {
        Frame::none()
            .fill(SURFACE)
            .stroke(Stroke::new(1.0_f32, DIVIDER))
            .rounding(egui::Rounding::same(12.0))
            .inner_margin(Margin::symmetric(16.0, 16.0))
    }

    pub fn input_height() -> f32 {
        28.0
    }

    pub fn section_gap(ui: &mut egui::Ui) {
        ui.add_space(12.0);
    }

    pub fn field_label(ui: &mut egui::Ui, text: &str) {
        ui.label(RichText::new(text).size(11.5).color(MUTED));
        ui.add_space(3.0);
    }

    pub fn section_title(ui: &mut egui::Ui, text: &str) {
        ui.label(RichText::new(text).size(13.0).strong().color(TEXT));
        ui.add_space(8.0);
    }

    pub fn hint(ui: &mut egui::Ui, text: &str) {
        info_banner().show(ui, |ui| {
            ui.label(RichText::new(text).size(12.0).color(TEXT_SECONDARY));
        });
    }

    pub fn primary_button(ui: &mut egui::Ui, text: &str, enabled: bool) -> egui::Response {
        let size = Vec2::new(ui.available_width().max(88.0), 30.0);
        let fill = if enabled {
            PRIMARY
        } else {
            Color32::from_rgb(203, 213, 225)
        };
        let btn = egui::Button::new(RichText::new(text).size(13.0).color(Color32::WHITE).strong())
            .fill(fill)
            .rounding(egui::Rounding::same(8.0))
            .min_size(size);
        ui.add_enabled(enabled, btn)
    }

    pub fn danger_button(ui: &mut egui::Ui, text: &str) -> egui::Response {
        let size = Vec2::new(ui.available_width().max(88.0), 30.0);
        ui.add(
            egui::Button::new(RichText::new(text).size(13.0).color(Color32::WHITE).strong())
                .fill(RED)
                .rounding(egui::Rounding::same(8.0))
                .min_size(size),
        )
    }

    pub fn secondary_button(ui: &mut egui::Ui, text: &str, enabled: bool) -> egui::Response {
        let btn = egui::Button::new(RichText::new(text).size(13.0).color(TEXT))
            .fill(SURFACE)
            .stroke(Stroke::new(1.0_f32, BORDER_HI))
            .rounding(egui::Rounding::same(8.0))
            .min_size(Vec2::new(0.0, 30.0));
        ui.add_enabled(enabled, btn)
    }

    pub fn blue_button(ui: &mut egui::Ui, text: &str) -> egui::Response {
        ui.add(
            egui::Button::new(RichText::new(text).size(13.0).color(Color32::WHITE).strong())
                .fill(PRIMARY)
                .rounding(egui::Rounding::same(8.0))
                .min_size(Vec2::new(88.0, input_height())),
        )
    }

    pub fn state_chip(ui: &mut egui::Ui, label: &str, kind: ChipKind) {
        let (fg, bg) = match kind {
            ChipKind::Idle => (TEXT_SECONDARY, SURFACE_MUTED),
            ChipKind::Ok => (GREEN, GREEN_BG),
            ChipKind::Warn => (WARN, WARN_BG),
            ChipKind::Err => (RED, RED_BG),
            ChipKind::Info => (PRIMARY, PRIMARY_SOFT),
        };
        Frame::none()
            .fill(bg)
            .rounding(egui::Rounding::same(999.0))
            .inner_margin(Margin::symmetric(8.0, 2.0))
            .show(ui, |ui| {
                ui.label(RichText::new(label).size(11.5).color(fg));
            });
    }

    #[derive(Clone, Copy)]
    pub enum ChipKind {
        Idle,
        Ok,
        Warn,
        Err,
        Info,
    }

    pub fn mode_chip(ui: &mut egui::Ui, label: &str, selected: bool) -> egui::Response {
        let fill = if selected { PRIMARY_SOFT } else { SURFACE };
        let fg = if selected { PRIMARY } else { TEXT_SECONDARY };
        let stroke = if selected { PRIMARY } else { BORDER };
        let text = if selected {
            RichText::new(label).size(12.5).strong().color(fg)
        } else {
            RichText::new(label).size(12.5).color(fg)
        };
        ui.add(
            egui::Button::new(text)
                .fill(fill)
                .stroke(Stroke::new(1.0_f32, stroke))
                .rounding(egui::Rounding::same(8.0))
                .min_size(Vec2::new(0.0, 28.0)),
        )
    }

    /// 左侧导航项：选中浅蓝底 + 左侧色条
    pub fn nav_item(ui: &mut egui::Ui, label: &str, selected: bool, collapsed: bool) -> egui::Response {
        let h = 34.0;
        let w = ui.available_width();
        let (rect, resp) = ui.allocate_exact_size(Vec2::new(w, h), Sense::click());
        let p = ui.painter();
        if selected {
            p.rect_filled(rect, 8.0, PRIMARY_SOFT);
            p.rect_filled(
                egui::Rect::from_min_size(rect.min, Vec2::new(3.0, rect.height())),
                2.0,
                PRIMARY,
            );
        } else if resp.hovered() {
            p.rect_filled(rect, 8.0, SURFACE_MUTED);
        }
        let text = if collapsed {
            label
                .chars()
                .next()
                .map(|c| c.to_string())
                .unwrap_or_default()
        } else {
            label.to_string()
        };
        let fg = if selected { PRIMARY } else { TEXT };
        let offset_x = if collapsed { w * 0.5 } else { 14.0 };
        let align = if collapsed {
            egui::Align2::CENTER_CENTER
        } else {
            egui::Align2::LEFT_CENTER
        };
        let pos = if collapsed {
            rect.center()
        } else {
            rect.left_center() + Vec2::new(offset_x, 0.0)
        };
        p.text(
            pos,
            align,
            text,
            egui::FontId::proportional(13.0),
            fg,
        );
        resp
    }

    /// 紧凑描边输入（随列宽收缩，避免拉成一条）
    pub fn text_input(
        ui: &mut egui::Ui,
        text: &mut String,
        hint: &str,
        password: bool,
    ) -> egui::Response {
        let w = ui.available_width().clamp(72.0, 640.0);
        let id = ui.next_auto_id();
        let focused = ui.memory(|m| m.has_focus(id));

        let stroke = if focused {
            Stroke::new(1.5_f32, BORDER_FOCUS)
        } else {
            Stroke::new(1.0_f32, BORDER)
        };

        let resp = Frame::none()
            .fill(if focused { SURFACE } else { INPUT_BG })
            .stroke(stroke)
            .rounding(egui::Rounding::same(10.0))
            .inner_margin(Margin::symmetric(10.0, 9.0))
            .show(ui, |ui| {
                ui.set_min_width((w - 20.0).max(56.0));
                let mut edit = egui::TextEdit::singleline(text)
                    .id(id)
                    .hint_text(RichText::new(hint).size(13.0).color(MUTED))
                    .desired_width(ui.available_width())
                    .frame(false)
                    .margin(egui::vec2(0.0, 0.0))
                    .font(egui::TextStyle::Body)
                    .lock_focus(true);
                if password {
                    edit = edit.password(true);
                }
                ui.add(edit)
            })
            .inner;

        let _ = ui.interact(resp.rect.expand2(Vec2::new(2.0, 1.0)), id, Sense::click());
        resp
    }

}

fn platform_row_key(row: &PlatformTradeRow) -> String {
    if !row.trade_id.is_empty() {
        row.trade_id.clone()
    } else {
        format!("{}-{}-{}", row.trade_time, row.token_id, row.price)
    }
}

fn album_record_key(row: &AlbumTradeRecord) -> String {
    if !row.trade_id.is_empty() {
        row.trade_id.clone()
    } else {
        format!("{}-{}-{}", row.time, row.token_id, row.price)
    }
}

fn fmt_price(p: &str) -> String {
    if let Ok(n) = p.parse::<f64>() {
        if n >= 1.0 {
            format!("{n:.2}")
        } else {
            p.to_string()
        }
    } else if p.is_empty() {
        "--".into()
    } else {
        p.to_string()
    }
}

fn fmt_trade_time(t: &str) -> String {
    let s = t.trim();
    if s.len() >= 19 {
        s[5..].to_string()
    } else if s.is_empty() {
        "--".into()
    } else {
        s.to_string()
    }
}

fn fmt_album_time(row: &AlbumTradeRecord) -> String {
    let date = row.date.trim();
    let time = row.time.trim();
    if !date.is_empty() && !time.is_empty() {
        format!("{date} {time}")
    } else if !time.is_empty() {
        fmt_trade_time(time)
    } else if !date.is_empty() {
        date.to_string()
    } else {
        "--".into()
    }
}

fn setup_chinese_fonts(ctx: &egui::Context) {
    // 西文默认字体放前面，CJK 仅作 fallback。
    // 把 msyh.ttc 插到第 0 位会导致输入极卡 / 难打字。
    let candidates = [
        r"C:\Windows\Fonts\simhei.ttf",
        r"C:\Windows\Fonts\msyh.ttf",
        r"C:\Windows\Fonts\simsun.ttc",
        r"C:\Windows\Fonts\msyh.ttc",
    ];
    for path in candidates {
        let Ok(bytes) = std::fs::read(path) else {
            continue;
        };
        // 超大 TTC 只作 fallback，仍可能偏慢；优先已用 ttf
        let mut fonts = egui::FontDefinitions::default();
        fonts
            .font_data
            .insert("cjk".to_owned(), egui::FontData::from_owned(bytes).into());
        for family in [egui::FontFamily::Proportional, egui::FontFamily::Monospace] {
            fonts
                .families
                .entry(family)
                .or_default()
                .push("cjk".to_owned()); // 追加，不要 insert(0)
        }
        ctx.set_fonts(fonts);
        return;
    }
}

fn fmt_quota(q: &QuotaInfo, label: &str) -> String {
    if q.unlimited {
        format!("不限次 · {label}")
    } else {
        format!(
            "今日{label}剩余 {} / {} 次（每次启动计1次）",
            q.remaining, q.limit
        )
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum NavGroup {
    Trade,
    Data,
    Newbee,
    Ibpro,
    System,
}

impl NavGroup {
    fn all() -> &'static [NavGroup] {
        &[
            NavGroup::Trade,
            NavGroup::Data,
            NavGroup::Newbee,
            NavGroup::Ibpro,
            NavGroup::System,
        ]
    }
    fn label(self) -> &'static str {
        match self {
            NavGroup::Trade => "交易",
            NavGroup::Data => "数据",
            NavGroup::Newbee => "NewBee",
            NavGroup::Ibpro => "ibPro",
            NavGroup::System => "系统",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum ModeTab {
    SegSnipe,
    RecommendLock,
    Announce,
    Buy,
    Batch,
    Sell,
    Synth,
    Presale,
    Sweep,
    Precision,
    QueryPurchase,
    QueryConsignment,
    Holdings,
    MarketPush,
    PriceAlert,
    NbPresale,
    NbSynth,
    NbSnipe,
    NbMine,
    IbPresale,
    IbSnipe,
    IbMine,
    Profile,
}

impl ModeTab {
    fn trade_tabs() -> &'static [ModeTab] {
        &[
            ModeTab::SegSnipe,
            ModeTab::RecommendLock,
            ModeTab::Announce,
            ModeTab::Buy,
            ModeTab::Batch,
            ModeTab::Sell,
            ModeTab::Synth,
            ModeTab::Presale,
            ModeTab::Sweep,
            ModeTab::Precision,
        ]
    }

    fn data_tabs() -> &'static [ModeTab] {
        &[
            ModeTab::QueryPurchase,
            ModeTab::QueryConsignment,
            ModeTab::Holdings,
        ]
    }

    fn newbee_tabs() -> &'static [ModeTab] {
        &[ModeTab::NbPresale, ModeTab::NbSynth, ModeTab::NbSnipe, ModeTab::NbMine]
    }

    fn ibpro_tabs() -> &'static [ModeTab] {
        &[ModeTab::IbPresale, ModeTab::IbSnipe, ModeTab::IbMine]
    }

    fn system_tabs() -> &'static [ModeTab] {
        &[ModeTab::MarketPush, ModeTab::PriceAlert, ModeTab::Profile]
    }

    fn group_tabs(g: NavGroup) -> &'static [ModeTab] {
        match g {
            NavGroup::Trade => Self::trade_tabs(),
            NavGroup::Data => Self::data_tabs(),
            NavGroup::Newbee => Self::newbee_tabs(),
            NavGroup::Ibpro => Self::ibpro_tabs(),
            NavGroup::System => Self::system_tabs(),
        }
    }

    fn group(self) -> NavGroup {
        match self {
            ModeTab::QueryPurchase | ModeTab::QueryConsignment | ModeTab::Holdings => {
                NavGroup::Data
            }
            ModeTab::NbPresale | ModeTab::NbSynth | ModeTab::NbSnipe | ModeTab::NbMine => NavGroup::Newbee,
            ModeTab::IbPresale | ModeTab::IbSnipe | ModeTab::IbMine => NavGroup::Ibpro,
            ModeTab::MarketPush | ModeTab::PriceAlert | ModeTab::Profile => NavGroup::System,
            _ => NavGroup::Trade,
        }
    }

    fn label(self) -> &'static str {
        match self {
            ModeTab::SegSnipe => "全盘捡漏",
            ModeTab::RecommendLock => "推荐锁定",
            ModeTab::Announce => "公告锁定",
            ModeTab::Synth => "抢合",
            ModeTab::Presale => "抢购",
            ModeTab::Buy => "捡漏",
            ModeTab::Sell => "卖求购",
            ModeTab::Precision => "精准射",
            ModeTab::Batch => "上下架",
            ModeTab::Sweep => "点对点",
            ModeTab::Holdings => "爬仓",
            ModeTab::QueryPurchase => "查求购",
            ModeTab::QueryConsignment => "查挂单",
            ModeTab::MarketPush => "全图异动",
            ModeTab::PriceAlert => "单图预警",
            ModeTab::NbPresale => "NB抢购",
            ModeTab::NbSynth => "NB抢合",
            ModeTab::NbSnipe => "NB捡漏",
            ModeTab::NbMine => "NB账号",
            ModeTab::IbPresale => "ib抢购",
            ModeTab::IbSnipe => "ib捡漏",
            ModeTab::IbMine => "ib账号",
            ModeTab::Profile => "我的",
        }
    }

    fn kind(self) -> Option<&'static str> {
        match self {
            ModeTab::SegSnipe => Some("seg_snipe"),
            ModeTab::RecommendLock => Some("recommend_lock"),
            ModeTab::Announce => Some("announce"),
            ModeTab::Synth => Some("synth"),
            ModeTab::Presale => Some("presale"),
            ModeTab::Buy => Some("buy"),
            ModeTab::Sell => Some("sell"),
            ModeTab::Precision => Some("precision"),
            ModeTab::Batch => Some("batch"),
            ModeTab::Sweep => Some("sweep"),
            ModeTab::Holdings => Some("pacang"),
            ModeTab::QueryPurchase | ModeTab::QueryConsignment => Some("query"),
            ModeTab::MarketPush => Some("market_push"),
            ModeTab::PriceAlert => Some("price_alert"),
            ModeTab::NbPresale => Some("nb_presale"),
            ModeTab::NbSynth => Some("nb_synth"),
            ModeTab::NbSnipe => Some("nb_snipe"),
            ModeTab::IbPresale => Some("ib_presale"),
            ModeTab::IbSnipe => Some("ib_snipe"),
            ModeTab::NbMine | ModeTab::IbMine | ModeTab::Profile => None,
        }
    }

    fn is_new(self) -> bool {
        matches!(
            self,
            ModeTab::SegSnipe
                | ModeTab::RecommendLock
                | ModeTab::Precision
                | ModeTab::Sweep
                | ModeTab::Holdings
                | ModeTab::QueryPurchase
                | ModeTab::QueryConsignment
                | ModeTab::MarketPush
                | ModeTab::PriceAlert
                | ModeTab::NbPresale
                | ModeTab::NbSynth
                | ModeTab::NbSnipe
                | ModeTab::IbPresale
                | ModeTab::IbSnipe
        )
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum PacangSub {
    Platform,
    Activity,
    Paper,
    Holdings,
}

enum AsyncMsg {
    SiteLogin(Result<SiteUser, String>),
    SiteMe(Result<SiteUser, String>),
    Quotas {
        synth: Result<QuotaInfo, String>,
        presale: Result<QuotaInfo, String>,
        announce: Result<QuotaInfo, String>,
    },
    SearchHits(Result<Vec<CollHit>, String>),
    PresaleList(Result<Vec<PresaleItem>, String>),
    Sms(Result<(), String>),
    IboxLogin(Result<(String, i64), String>),
    TokenOk(Result<(String, i64), String>),
    Activities(Result<Vec<SynthActivity>, String>),
    Detail(Result<ActivityDetail, String>),
    Materials(Result<(i64, Vec<SynthMaterial>), String>),
    FirePrep(String),
    EngineReady(Arc<FireEngine>),
    PresaleEngReady(Arc<PresaleEngine>),
    SegEngReady(Arc<SegmentSnipeEngine>),
    RecEngReady(Arc<RecommendLockEngine>),
    SegSegments(Result<Vec<SegmentInfo>, String>),
    ProxySynced(String),
    FireDone(Result<u32, String>),
    JobDone {
        kind: &'static str,
        ok: bool,
        msg: String,
        session: u64,
    },
    Log {
        kind: &'static str,
        msg: String,
        session: u64,
    },
    ConsumeFail {
        kind: &'static str,
        err: String,
        session: u64,
    },
    QuotaAfterConsume {
        kind: &'static str,
        q: QuotaInfo,
        session: u64,
    },
    PrecOrders(Result<(Vec<PrecisionOrder>, i32, i32), String>),
    PrecUuid(Result<(Option<PrecisionOrder>, i32), String>),
    PrecHoldings(Result<Vec<PrecisionHolding>, String>),
    PrecSold(Result<String, String>),
    SweepMarkers(Result<(Vec<SweepMarkerOrder>, String, bool), String>),
    SweepSellerResolved(Result<SweepSeller, String>),
    SweepGroups(Result<Vec<SweepWhGroup>, String>),
    SweepItems(Result<Vec<SweepWhItem>, String>),
    QueryDone(Result<QueryResult, String>),
    HoldingsPage {
        more: bool,
        result: Result<HoldingsPage, String>,
    },
    HoldingsQuote {
        done: usize,
        total: usize,
        quote: HoldingQuote,
        market_value: f64,
    },
    HoldingsPricingDone {
        quotes: std::collections::HashMap<i64, HoldingQuote>,
        market_value: f64,
        change: Option<f64>,
        change_pct: Option<f64>,
    },
    PlatformTrades {
        more: bool,
        result: Result<PlatformTradesPage, String>,
    },
    AlbumTrades {
        more: bool,
        result: Result<AlbumTradesPage, String>,
    },
    ActivityMarket {
        more: bool,
        result: Result<(Vec<IboxMarketItem>, bool), String>,
        segments: Option<Result<Vec<SegmentInfo>, String>>,
    },
    PaperWallet(Result<PaperWalletSnapshot, String>),
    PaperTrades(Result<Vec<PaperTradeRow>, String>),
    PaperBoard(Result<Vec<PaperBoardRow>, String>),
    PaperAction(Result<String, String>),
    PaperBuyHits(Result<Vec<IboxMarketItem>, String>),
    NbLogin(Result<PlatformLoginOk, String>),
    NbPresaleList(Result<Vec<NbPresaleItem>, String>),
    NbMergeList(Result<Vec<NbMergeItem>, String>),
    NbMergeMaterials(Result<(i64, Vec<NbMergeMaterial>), String>),
    NbSynthEngReady(Arc<NbSynthEngine>),
    NbSynthDone(Result<u32, String>),
    NbSnipeHits(Result<Vec<NbMarketHit>, String>),
    NbTaskStarted {
        kind: &'static str,
        result: Result<String, String>,
    },
    NbTaskPoll {
        kind: &'static str,
        task_id: String,
        status: Result<TechTaskStatus, String>,
    },
    IbLogin(Result<PlatformLoginOk, String>),
    IbSaleList(Result<Vec<IbSaleItem>, String>),
    IbMarketList(Result<Vec<IbMarketItem>, String>),
    IbTaskStarted {
        kind: &'static str,
        result: Result<String, String>,
    },
    IbTaskPoll {
        kind: &'static str,
        task_id: String,
        status: Result<TechTaskStatus, String>,
    },
    AppUpdate(Result<Option<(i32, String, String, String, bool)>, String>),
}

pub fn run_gui() -> anyhow::Result<()> {
    let opts = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([720.0, 900.0])
            .with_min_inner_size([560.0, 720.0])
            .with_title("iBox科技"),
        ..Default::default()
    };
    eframe::run_native(
        "iBox Fire",
        opts,
        Box::new(|cc| {
            setup_chinese_fonts(&cc.egui_ctx);
            theme::apply(&cc.egui_ctx);
            Ok(Box::new(FireApp::new()))
        }),
    )
    .map_err(|e| anyhow::anyhow!("{}", e))
}

struct FireApp {
    rt: tokio::runtime::Runtime,
    async_tx: mpsc::Sender<AsyncMsg>,
    async_rx: mpsc::Receiver<AsyncMsg>,
    site: SiteClient,
    api: ApiClient,

    tab: ModeTab,
    logs_by_kind: HashMap<&'static str, Vec<String>>,

    // 网站会员
    site_user_input: String,
    site_pass_input: String,
    site_token: String,
    site_user: String,
    /// 站点账号绑定的 WxPusher UID（登录/me 回填）
    wxpusher_uid: String,
    site_logged_in: bool,
    is_vip: bool,
    is_admin: bool,
    is_year_vip: bool,
    is_month_vip: bool,
    vip_expires_at: String,
    site_login_loading: bool,
    site_login_err: String,
    site_login_focus_done: bool,
    quotas_text: String,
    synth_quota: QuotaInfo,
    presale_quota: QuotaInfo,
    announce_quota: QuotaInfo,

    // iBox
    phone: String,
    code: String,
    token_input: String,
    show_token_login: bool,
    sms_sent: bool,
    sms_loading: bool,
    /// local | auto（默认 auto）
    sms_captcha_mode: String,
    login_loading: bool,
    login_err: String,
    ibox_token: String,
    uid: i64,
    ibox_logged_in: bool,
    api_base: String,

    proxy_api: String,

    // running
    running_kinds: HashSet<&'static str>,
    fire_eng: Option<Arc<FireEngine>>,
    /// 已灌入 UI 的抢合日志，清空时一并丢掉，防止回填
    fire_log_seen: HashSet<String>,
    announce_eng: Option<Arc<AnnounceEngine>>,
    /// 每次启动公告锁递增，用于丢弃上一轮 tokio 任务的残留日志/完成事件
    announce_session: u64,
    /// 全图异动 / 单图预警共用本机扫描引擎
    alert_eng: Option<Arc<AlertWatchEngine>>,
    alert_session: u64,
    push_market_want: bool,
    push_price_want: bool,
    buy_eng: Option<Arc<BuyEngine>>,
    sell_eng: Option<Arc<SellEngine>>,
    batch_eng: Option<Arc<BatchEngine>>,
    presale_eng: Option<Arc<PresaleEngine>>,
    sweep_eng: Option<Arc<SweepEngine>>,
    query_eng: Option<Arc<QueryEngine>>,

    // Announce
    announce_order_mode: String,
    announce_max_price: String,
    announce_max_count: String,

    // Synth
    synth_search: String,
    synth_results: Vec<SynthActivity>,
    synth_selected: Option<SynthActivity>,
    synth_detail: Option<ActivityDetail>,
    synth_channels: Vec<SynthChannel>,
    synth_channel_id: i64,
    synth_materials: Vec<SynthMaterial>,
    synth_checked: Vec<i64>,
    synth_qty: String,
    synth_threads: usize,
    /// 单路时可一次提交满额（对齐 APK synthAllowBatch）
    synth_allow_batch: bool,
    /// 0=满额一批 1=每次1 10=每次10
    synth_batch_chunk: u32,
    /// local | proxy
    synth_route: String,
    fire_h: u32,
    fire_m: u32,
    fire_s: u32,

    // 全盘捡漏
    seg_segments: Vec<SegmentInfo>,
    seg_segments_loading: bool,
    seg_segment_id: i32,
    seg_segment_name: String,
    seg_interval_sec: String,
    seg_drop_pct: String,
    seg_qty: String,
    seg_max_success: String,
    seg_max_price: String,
    seg_auto_pay: bool,
    seg_pay_pwd: String,
    seg_eng: Option<Arc<SegmentSnipeEngine>>,
    seg_log_seen: HashSet<String>,

    // 推荐锁定
    rec_qty: String,
    rec_max_price: String,
    rec_eng: Option<Arc<RecommendLockEngine>>,
    rec_log_seen: HashSet<String>,

    // Presale
    presale_search: String,
    presale_items: Vec<PresaleItem>,
    presale_selected: Option<PresaleItem>,
    presale_qty: String,
    presale_workers: usize,
    presale_auto_pay: bool,
    presale_pay_pwd: String,

    // Buy / Sell / Batch / Precision / Sweep / Query shared search
    coll_search: String,
    coll_hits: Vec<CollHit>,
    coll_target: &'static str,

    buy_gid: i64,
    buy_cname: String,
    buy_price: String,
    buy_qty: String,
    buy_mode: String,
    buy_batch_interval: String,
    buy_auto_pay: bool,
    buy_pay_pwd: String,

    sell_gid: i64,
    sell_cname: String,
    sell_price: String,
    sell_qty: String,
    consign_pwd: String,
    sell_timed: bool,
    sell_fire_h: u32,
    sell_fire_m: u32,
    sell_fire_s: u32,

    // Precision
    prec_gid: i64,
    prec_cname: String,
    prec_uuid: String,
    prec_page: i32,
    prec_total: i32,
    prec_orders: Vec<PrecisionOrder>,
    prec_selected: Option<PrecisionOrder>,
    prec_holdings: Vec<PrecisionHolding>,
    prec_holding_id: i64,
    prec_busy: bool,

    batch_gid: i64,
    batch_cname: String,
    batch_action: String,
    batch_price: String,
    batch_qty: String,
    batch_safe: bool,

    // Sweep
    sweep_marker_gid: i64,
    sweep_marker_cname: String,
    sweep_marker_orders: Vec<SweepMarkerOrder>,
    sweep_sort_values: String,
    sweep_marker_has_more: bool,
    sweep_seller: Option<SweepSeller>,
    sweep_seller_pending: Option<SweepSeller>,
    sweep_wh_groups: Vec<SweepWhGroup>,
    sweep_wh_items: Vec<SweepWhItem>,
    sweep_wh_gid: i64,
    sweep_wh_cname: String,
    sweep_selected: HashSet<i64>,
    sweep_max_price: String,
    sweep_qty: String,
    sweep_auto_pay: bool,
    sweep_pay_pwd: String,
    sweep_hint: String,

    // Query
    query_gid: i64,
    query_cname: String,
    query_kind: String,
    query_depth: String,
    query_result: Option<QueryResult>,
    query_busy: bool,

    // 爬仓
    pacang_sub: PacangSub,
    pt_items: Vec<PlatformTradeRow>,
    pt_page: i32,
    pt_has_more: bool,
    pt_loading: bool,
    pt_loading_more: bool,
    pt_error: String,
    pt_loaded_once: bool,
    pt_view_album: bool,
    pt_album_id: String,
    pt_album_name: String,
    pt_album_cover: String,
    pt_album_records: Vec<AlbumTradeRecord>,
    pt_album_page: i32,
    pt_album_has_more: bool,
    pt_album_loading: bool,
    pt_album_loading_more: bool,
    pt_album_error: String,

    // 活动市场
    am_segments: Vec<SegmentInfo>,
    am_seg_id: i32,
    am_keyword: String,
    am_items: Vec<IboxMarketItem>,
    am_page: i32,
    am_has_more: bool,
    am_loading: bool,
    am_loading_more: bool,
    am_error: String,
    am_loaded_once: bool,

    // 模拟仓
    paper_wallet: Option<PaperWalletSnapshot>,
    paper_trades: Vec<PaperTradeRow>,
    paper_board: Vec<PaperBoardRow>,
    paper_loading: bool,
    paper_busy: bool,
    paper_tip: String,
    paper_name_draft: String,
    paper_buy_kw: String,
    paper_buy_qty: String,
    paper_selected: Option<IboxMarketItem>,
    paper_buy_hits: Vec<IboxMarketItem>,

    // Holdings (group list)
    holdings_items: Vec<HoldingGroup>,
    holdings_keyword: String,
    holdings_page: i32,
    holdings_has_more: bool,
    holdings_api_total: i32,
    holdings_loading: bool,
    holdings_loading_more: bool,
    holdings_error: String,
    holdings_loaded_once: bool,
    holdings_quotes: std::collections::HashMap<i64, HoldingQuote>,
    holdings_market_value: f64,
    holdings_prev_market_value: f64,
    holdings_change: Option<f64>,
    holdings_change_pct: Option<f64>,
    holdings_pricing: bool,
    holdings_priced: usize,
    holdings_price_total: usize,
    holdings_price_stop: Arc<std::sync::atomic::AtomicBool>,

    // App update
    app_update_msg: String,
    app_update_available: Option<(i32, String, String, String)>,
    app_update_dialog: bool,
    app_update_force: bool,
    app_update_checked_once: bool,
    /// 成功时 Windows Toast（对齐 APK）
    success_notify_enabled: bool,
    /// 应用内成功横幅（title, body, 消失时间 epoch_ms）
    ui_toast: Option<(String, String, u64)>,

    /// 左侧导航收起（窄屏 / 手动）
    nav_collapsed: bool,
    /// 底栏日志可见
    show_log: bool,

    // NewBee
    nb_token: String,
    nb_logged_in: bool,
    nb_nick: String,
    nb_mobile_input: String,
    nb_pass_input: String,
    nb_token_input: String,
    nb_login_busy: bool,
    nb_login_err: String,
    nb_presale_items: Vec<NbPresaleItem>,
    nb_presale_selected: Option<NbPresaleItem>,
    nb_presale_qty: String,
    nb_presale_threads: String,
    nb_presale_fire: String,
    nb_presale_auto_pay: bool,
    nb_presale_pay_pwd: String,
    nb_presale_task: String,
    nb_synth_items: Vec<NbMergeItem>,
    nb_synth_selected: Option<NbMergeItem>,
    nb_synth_materials: Vec<NbMergeMaterial>,
    nb_synth_bf_type: i32,
    nb_synth_search: String,
    nb_synth_qty: String,
    nb_synth_eng: Option<Arc<NbSynthEngine>>,
    nb_snipe_kw: String,
    nb_snipe_hits: Vec<NbMarketHit>,
    nb_snipe_selected: Option<NbMarketHit>,
    nb_snipe_max: String,
    nb_snipe_qty: String,
    nb_snipe_mode: String,
    nb_snipe_auto_pay: bool,
    nb_snipe_pay_pwd: String,
    nb_snipe_task: String,

    // ibPro
    ib_token: String,
    ib_logged_in: bool,
    ib_nick: String,
    ib_account_input: String,
    ib_pass_input: String,
    ib_token_input: String,
    ib_login_busy: bool,
    ib_login_err: String,
    ib_sale_items: Vec<IbSaleItem>,
    ib_sale_selected: Option<IbSaleItem>,
    ib_presale_qty: String,
    ib_presale_threads: String,
    ib_presale_fire: String,
    ib_presale_auto_pay: bool,
    ib_presale_pay_pwd: String,
    ib_presale_task: String,
    ib_market_items: Vec<IbMarketItem>,
    ib_market_tab: String,
    ib_snipe_selected: Option<IbMarketItem>,
    ib_snipe_max: String,
    ib_snipe_tip: String,
}

impl FireApp {
    fn new() -> Self {
        let (async_tx, async_rx) = mpsc::channel();
        let api = ApiClient::new();
        let site = SiteClient::new();
        let api_base = api.base_url().to_string();
        let saved = load_settings();
        let workers = match saved.workers {
            Some(w) if (1..=20).contains(&w) => {
                if w == 6 {
                    10
                } else {
                    w
                }
            }
            _ => 10,
        };
        let mut app = Self {
            rt: tokio::runtime::Runtime::new().expect("tokio"),
            async_tx,
            async_rx,
            site,
            api,
            tab: ModeTab::SegSnipe,
            logs_by_kind: {
                let mut m = HashMap::new();
                m.insert(
                    "announce",
                    vec!["本地客户端 · 抢合对齐APK：submit→confirm · 本机/易代理抽20全活上 · 不限时".into()],
                );
                m
            },
            site_user_input: saved.site_user.clone(),
            site_pass_input: String::new(),
            site_token: saved.site_token.clone(),
            site_user: saved.site_user,
            wxpusher_uid: String::new(),
            site_logged_in: false,
            is_vip: false,
            is_admin: false,
            is_year_vip: false,
            is_month_vip: false,
            vip_expires_at: String::new(),
            site_login_loading: false,
            site_login_err: String::new(),
            site_login_focus_done: false,
            quotas_text: String::new(),
            synth_quota: QuotaInfo::default(),
            presale_quota: QuotaInfo::default(),
            announce_quota: QuotaInfo {
                open_now: true,
                open_hours: "09:00-23:59".into(),
                ..Default::default()
            },
            phone: String::new(),
            code: String::new(),
            token_input: saved.ibox_token.clone(),
            show_token_login: !saved.ibox_token.is_empty(),
            sms_sent: false,
            sms_loading: false,
            sms_captcha_mode: if saved.sms_captcha_mode == "local" {
                "local".into()
            } else {
                "auto".into()
            },
            login_loading: false,
            login_err: String::new(),
            ibox_token: String::new(),
            uid: 0,
            ibox_logged_in: false,
            api_base,
            proxy_api: saved.proxy_api,
            running_kinds: HashSet::new(),
            fire_eng: None,
            fire_log_seen: HashSet::new(),
            announce_eng: None,
            announce_session: 0,
            alert_eng: None,
            alert_session: 0,
            push_market_want: false,
            push_price_want: false,
            buy_eng: None,
            sell_eng: None,
            batch_eng: None,
            presale_eng: None,
            sweep_eng: None,
            query_eng: None,
            announce_order_mode: "batch".into(),
            announce_max_price: String::new(),
            announce_max_count: "1".into(),
            synth_search: String::new(),
            synth_results: Vec::new(),
            synth_selected: None,
            synth_detail: None,
            synth_channels: Vec::new(),
            synth_channel_id: 0,
            synth_materials: Vec::new(),
            synth_checked: Vec::new(),
            synth_qty: "1".into(),
            synth_threads: workers,
            synth_allow_batch: saved.synth_allow_batch,
            synth_batch_chunk: if saved.synth_batch_chunk == 10 {
                10
            } else if !saved.synth_allow_batch {
                1
            } else {
                saved.synth_batch_chunk
            },
            synth_route: if saved.synth_route == "proxy" {
                "proxy".into()
            } else {
                "local".into()
            },
            fire_h: 0,
            fire_m: 0,
            fire_s: 0,
            seg_segments: Vec::new(),
            seg_segments_loading: false,
            seg_segment_id: 0,
            seg_segment_name: String::new(),
            seg_interval_sec: "3".into(),
            seg_drop_pct: "10".into(),
            seg_qty: "1".into(),
            seg_max_success: "1".into(),
            seg_max_price: String::new(),
            seg_auto_pay: false,
            seg_pay_pwd: String::new(),
            seg_eng: None,
            seg_log_seen: HashSet::new(),
            rec_qty: "1".into(),
            rec_max_price: String::new(),
            rec_eng: None,
            rec_log_seen: HashSet::new(),
            presale_search: String::new(),
            presale_items: Vec::new(),
            presale_selected: None,
            presale_qty: "1".into(),
            presale_workers: 6,
            presale_auto_pay: false,
            presale_pay_pwd: String::new(),
            coll_search: String::new(),
            coll_hits: Vec::new(),
            coll_target: "buy",
            buy_gid: 0,
            buy_cname: String::new(),
            buy_price: String::new(),
            buy_qty: "1".into(),
            buy_mode: "cross".into(),
            buy_batch_interval: "6".into(),
            buy_auto_pay: false,
            buy_pay_pwd: String::new(),
            sell_gid: 0,
            sell_cname: String::new(),
            sell_price: String::new(),
            sell_qty: "1".into(),
            consign_pwd: String::new(),
            sell_timed: false,
            sell_fire_h: 0,
            sell_fire_m: 0,
            sell_fire_s: 0,
            prec_gid: 0,
            prec_cname: String::new(),
            prec_uuid: String::new(),
            prec_page: 1,
            prec_total: 0,
            prec_orders: Vec::new(),
            prec_selected: None,
            prec_holdings: Vec::new(),
            prec_holding_id: 0,
            prec_busy: false,
            batch_gid: 0,
            batch_cname: String::new(),
            batch_action: "list".into(),
            batch_price: String::new(),
            batch_qty: "0".into(),
            batch_safe: true,
            sweep_marker_gid: 0,
            sweep_marker_cname: String::new(),
            sweep_marker_orders: Vec::new(),
            sweep_sort_values: String::new(),
            sweep_marker_has_more: false,
            sweep_seller: None,
            sweep_seller_pending: None,
            sweep_wh_groups: Vec::new(),
            sweep_wh_items: Vec::new(),
            sweep_wh_gid: 0,
            sweep_wh_cname: String::new(),
            sweep_selected: HashSet::new(),
            sweep_max_price: String::new(),
            sweep_qty: "1".into(),
            sweep_auto_pay: false,
            sweep_pay_pwd: String::new(),
            sweep_hint: String::new(),
            query_gid: 0,
            query_cname: String::new(),
            query_kind: "purchase".into(),
            query_depth: "1000".into(),
            query_result: None,
            query_busy: false,
            pacang_sub: PacangSub::Platform,
            pt_items: Vec::new(),
            pt_page: 0,
            pt_has_more: false,
            pt_loading: false,
            pt_loading_more: false,
            pt_error: String::new(),
            pt_loaded_once: false,
            pt_view_album: false,
            pt_album_id: String::new(),
            pt_album_name: String::new(),
            pt_album_cover: String::new(),
            pt_album_records: Vec::new(),
            pt_album_page: 0,
            pt_album_has_more: false,
            pt_album_loading: false,
            pt_album_loading_more: false,
            pt_album_error: String::new(),
            am_segments: Vec::new(),
            am_seg_id: -1,
            am_keyword: String::new(),
            am_items: Vec::new(),
            am_page: 0,
            am_has_more: false,
            am_loading: false,
            am_loading_more: false,
            am_error: String::new(),
            am_loaded_once: false,
            paper_wallet: None,
            paper_trades: Vec::new(),
            paper_board: Vec::new(),
            paper_loading: false,
            paper_busy: false,
            paper_tip: String::new(),
            paper_name_draft: String::new(),
            paper_buy_kw: String::new(),
            paper_buy_qty: "1".into(),
            paper_selected: None,
            paper_buy_hits: Vec::new(),
            holdings_items: Vec::new(),
            holdings_keyword: String::new(),
            holdings_page: 0,
            holdings_has_more: false,
            holdings_api_total: 0,
            holdings_loading: false,
            holdings_loading_more: false,
            holdings_error: String::new(),
            holdings_loaded_once: false,
            holdings_quotes: std::collections::HashMap::new(),
            holdings_market_value: 0.0,
            holdings_prev_market_value: saved.holdings_prev_mv,
            holdings_change: None,
            holdings_change_pct: None,
            holdings_pricing: false,
            holdings_priced: 0,
            holdings_price_total: 0,
            holdings_price_stop: Arc::new(std::sync::atomic::AtomicBool::new(false)),
            app_update_msg: String::new(),
            app_update_available: None,
            app_update_dialog: false,
            app_update_force: false,
            app_update_checked_once: false,
            success_notify_enabled: saved.success_notify,
            ui_toast: None,
            nav_collapsed: false,
            show_log: true,
            nb_token: saved.nb_token.clone(),
            nb_logged_in: !saved.nb_token.is_empty(),
            nb_nick: String::new(),
            nb_mobile_input: String::new(),
            nb_pass_input: String::new(),
            nb_token_input: saved.nb_token.clone(),
            nb_login_busy: false,
            nb_login_err: String::new(),
            nb_presale_items: Vec::new(),
            nb_presale_selected: None,
            nb_presale_qty: "1".into(),
            nb_presale_threads: "4".into(),
            nb_presale_fire: String::new(),
            nb_presale_auto_pay: false,
            nb_presale_pay_pwd: String::new(),
            nb_presale_task: String::new(),
            nb_synth_items: Vec::new(),
            nb_synth_selected: None,
            nb_synth_materials: Vec::new(),
            nb_synth_bf_type: 0,
            nb_synth_search: String::new(),
            nb_synth_qty: "1".into(),
            nb_synth_eng: None,
            nb_snipe_kw: String::new(),
            nb_snipe_hits: Vec::new(),
            nb_snipe_selected: None,
            nb_snipe_max: String::new(),
            nb_snipe_qty: "1".into(),
            nb_snipe_mode: "cross".into(),
            nb_snipe_auto_pay: false,
            nb_snipe_pay_pwd: String::new(),
            nb_snipe_task: String::new(),
            ib_token: saved.ib_token.clone(),
            ib_logged_in: !saved.ib_token.is_empty(),
            ib_nick: String::new(),
            ib_account_input: String::new(),
            ib_pass_input: String::new(),
            ib_token_input: saved.ib_token.clone(),
            ib_login_busy: false,
            ib_login_err: String::new(),
            ib_sale_items: Vec::new(),
            ib_sale_selected: None,
            ib_presale_qty: "1".into(),
            ib_presale_threads: "4".into(),
            ib_presale_fire: String::new(),
            ib_presale_auto_pay: false,
            ib_presale_pay_pwd: String::new(),
            ib_presale_task: String::new(),
            ib_market_items: Vec::new(),
            ib_market_tab: "hot".into(),
            ib_snipe_selected: None,
            ib_snipe_max: String::new(),
            ib_snipe_tip: String::new(),
        };
        if !app.site_token.is_empty() {
            app.spawn_site_me();
        }
        if !saved.ibox_token.is_empty() {
            app.token_input = saved.ibox_token;
            app.spawn_token_login();
        }
        success_notify::set_enabled(app.success_notify_enabled);
        app
    }

    fn persist_settings(&self) {
        let prev = load_settings();
        save_settings(&LocalSettings {
            proxy_api: self.proxy_api.trim().to_string(),
            api_base: self.api_base.trim().to_string(),
            workers: Some(self.synth_threads),
            site_token: self.site_token.clone(),
            site_user: self.site_user.clone(),
            ibox_token: self.ibox_token.clone(),
            success_notify: self.success_notify_enabled,
            holdings_prev_mv: self.holdings_prev_market_value,
            login_device_id: prev.login_device_id,
            sms_captcha_mode: self.sms_captcha_mode.clone(),
            synth_route: self.synth_route.clone(),
            synth_allow_batch: self.synth_allow_batch,
            synth_batch_chunk: self.synth_batch_chunk,
            nb_token: self.nb_token.clone(),
            ib_token: self.ib_token.clone(),
            skipped_update_code: prev.skipped_update_code,
        });
    }

    fn skip_app_update(&mut self, code: i32) {
        let mut s = load_settings();
        s.skipped_update_code = code.max(0);
        save_settings(&s);
        self.app_update_dialog = false;
    }

    fn current_log_kind(&self) -> &'static str {
        self.tab.kind().unwrap_or("profile")
    }

    fn logs_mut(&mut self, kind: &'static str) -> &mut Vec<String> {
        self.logs_by_kind.entry(kind).or_default()
    }

    fn logs_ref(&self, kind: &str) -> &[String] {
        self.logs_by_kind
            .get(kind)
            .map(|v| v.as_slice())
            .unwrap_or(&[])
    }

    fn push_log_for(&mut self, kind: &'static str, msg: impl Into<String>) {
        let m = msg.into();
        if let Some((title, body)) = success_notify::on_log(kind, &m) {
            self.spawn_wx_push(kind, title, body);
        }
        let ts = chrono::Local::now().format("%H:%M:%S").to_string();
        let list = self.logs_mut(kind);
        list.insert(0, format!("[{ts}] {m}"));
        if list.len() > 400 {
            list.truncate(400);
        }
    }

    fn push_log(&mut self, msg: impl Into<String>) {
        self.push_log_for(self.current_log_kind(), msg);
    }

    /// 下单/支付成功等 → 站点 WxPusher（对齐 APK SuccessNotifier.onPaySuccess）
    fn spawn_wx_push(&self, kind: &'static str, title: String, body: String) {
        let site = self.site.clone();
        let token = self.site_token.clone();
        let uid = self.wxpusher_uid.clone();
        let tx = self.async_tx.clone();
        let pay_url = {
            let re = regex::Regex::new(r"https?://\S+").ok();
            re.and_then(|r| {
                r.find(&body).map(|m| {
                    m.as_str()
                        .trim_end_matches(|c: char| {
                            matches!(
                                c,
                                ')' | ']' | ',' | '.' | '。' | '、' | '"' | '\'' | '）'
                            )
                        })
                        .to_string()
                })
            })
            .filter(|u| u.starts_with("http"))
            .unwrap_or_default()
        };
        let content = format!("[{title}] {body}");
        let content = content.chars().take(200).collect::<String>();
        let summary = title.chars().take(40).collect::<String>();
        self.rt.spawn(async move {
            if token.trim().is_empty() && uid.trim().is_empty() {
                let _ = tx.send(AsyncMsg::Log {
                    kind,
                    msg: "微信推送跳过：未绑定 WxPusher / 未登录站点".into(),
                    session: 0,
                });
                return;
            }
            match site
                .push_notify(&uid, &token, &summary, &content, &pay_url)
                .await
            {
                Ok(()) => {
                    let _ = tx.send(AsyncMsg::Log {
                        kind,
                        msg: "已推送到微信".into(),
                        session: 0,
                    });
                }
                Err(e) => {
                    let err = e.to_string();
                    let short: String = err.chars().take(60).collect();
                    let _ = tx.send(AsyncMsg::Log {
                        kind,
                        msg: format!("下单/支付微信推送失败: {short}"),
                        session: 0,
                    });
                }
            }
        });
    }

    fn clear_logs(&mut self) {
        let kind = self.current_log_kind();
        if let Some(list) = self.logs_by_kind.get_mut(kind) {
            list.clear();
        }
        if kind == "synth" {
            // 避免抢合引擎快照下一帧又把旧日志灌回来
            self.fire_log_seen.clear();
        }
    }

    fn is_running(&self, kind: &str) -> bool {
        self.running_kinds.contains(kind)
    }

    fn set_running(&mut self, kind: &'static str, on: bool) {
        if on {
            self.running_kinds.insert(kind);
        } else {
            self.running_kinds.remove(kind);
        }
    }

    fn apply_site_user(&mut self, u: SiteUser) {
        self.site_token = u.token;
        if !u.username.is_empty() {
            self.site_user = u.username.clone();
            self.site_user_input = u.username;
        }
        if !u.wxpusher_uid.trim().is_empty() {
            self.wxpusher_uid = u.wxpusher_uid.trim().to_string();
        }
        self.is_vip = u.is_vip;
        self.is_admin = u.is_admin;
        self.is_year_vip = u.is_year_vip;
        self.is_month_vip = u.is_month_vip;
        self.vip_expires_at = u.vip_expires_at;
        self.site_logged_in = true;
        self.site_login_err.clear();
        self.site_pass_input.clear();
        self.persist_settings();
        self.spawn_refresh_quotas();
        self.spawn_user_proxy();
        if !self.app_update_checked_once {
            self.app_update_checked_once = true;
            self.spawn_check_app_update(true);
        }
    }

    fn fire_time_str(&self) -> String {
        format!("{:02}:{:02}:{:02}", self.fire_h, self.fire_m, self.fire_s)
    }

    fn apply_start_time_from_activity(&mut self, start: &str) {
        if start.is_empty() {
            return;
        }
        let dt = if let Ok(n) = start.parse::<i64>() {
            let ms = if n < 1_000_000_000_000 { n * 1000 } else { n };
            chrono::DateTime::from_timestamp_millis(ms).map(|d| d.with_timezone(&chrono::Local))
        } else {
            let normalized = start.replace(' ', "T");
            chrono::NaiveDateTime::parse_from_str(&normalized, "%Y-%m-%dT%H:%M:%S")
                .ok()
                .and_then(|ndt| {
                    use chrono::TimeZone;
                    chrono::Local.from_local_datetime(&ndt).single()
                })
        };
        if let Some(t) = dt {
            self.fire_h = t.hour();
            self.fire_m = t.minute();
            self.fire_s = t.second();
            self.push_log(format!("已自动填入开火时间 {}", self.fire_time_str()));
        }
    }

    fn apply_presale_start(&mut self, start: &str) {
        self.apply_start_time_from_activity(start);
    }

    fn select_activity(&mut self, a: SynthActivity) {
        self.apply_start_time_from_activity(a.start_label());
        let id = a.id;
        self.synth_selected = Some(a);
        self.synth_results.clear();
        self.synth_search.clear();
        self.synth_channels.clear();
        self.synth_materials.clear();
        self.synth_checked.clear();
        self.synth_channel_id = 0;
        self.spawn_activity_detail(id);
    }

    fn make_log_fn(&self, kind: &'static str) -> Arc<dyn Fn(String) + Send + Sync> {
        self.make_log_fn_session(kind, 0)
    }

    fn make_log_fn_session(
        &self,
        kind: &'static str,
        session: u64,
    ) -> Arc<dyn Fn(String) + Send + Sync> {
        let log_tx = self.async_tx.clone();
        Arc::new(move |m| {
            let _ = log_tx.send(AsyncMsg::Log {
                kind,
                msg: m,
                session,
            });
        })
    }

    fn announce_session_match(&self, kind: &str, session: u64) -> bool {
        session == 0 || kind != "announce" || session == self.announce_session
    }

    fn stop_kind(&mut self, kind: &'static str) {
        match kind {
            "synth" => {
                if let Some(e) = &self.fire_eng {
                    e.request_stop();
                }
            }
            "announce" => {
                if let Some(e) = &self.announce_eng {
                    e.request_stop();
                }
            }
            "buy" => {
                if let Some(e) = &self.buy_eng {
                    e.request_stop();
                }
            }
            "sell" => {
                if let Some(e) = &self.sell_eng {
                    e.request_stop();
                }
            }
            "batch" => {
                if let Some(e) = &self.batch_eng {
                    e.request_stop();
                }
            }
            "presale" => {
                if let Some(e) = &self.presale_eng {
                    e.request_stop();
                }
            }
            "sweep" => {
                if let Some(e) = &self.sweep_eng {
                    e.request_stop();
                }
            }
            "query" => {
                if let Some(e) = &self.query_eng {
                    e.request_stop();
                }
            }
            "seg_snipe" => {
                if let Some(e) = &self.seg_eng {
                    e.request_stop();
                }
            }
            "recommend_lock" => {
                if let Some(e) = &self.rec_eng {
                    e.request_stop();
                }
            }
            "market_push" => {
                self.push_market_want = false;
                self.resync_alert_watch();
            }
            "price_alert" => {
                self.push_price_want = false;
                self.resync_alert_watch();
            }
            "nb_presale" => {
                let tid = self.nb_presale_task.clone();
                if !tid.is_empty() {
                    self.spawn_nb_task_stop("nb_presale", tid);
                }
                self.nb_presale_task.clear();
            }
            "nb_synth" => {
                if let Some(e) = &self.nb_synth_eng {
                    e.request_stop();
                }
            }
            "nb_snipe" => {
                let tid = self.nb_snipe_task.clone();
                if !tid.is_empty() {
                    self.spawn_nb_task_stop("nb_snipe", tid);
                }
                self.nb_snipe_task.clear();
            }
            "ib_presale" => {
                let tid = self.ib_presale_task.clone();
                if !tid.is_empty() {
                    self.spawn_ib_task_stop(tid);
                }
                self.ib_presale_task.clear();
            }
            _ => {}
        }
        self.set_running(kind, false);
        self.push_log(format!("已请求停止 {kind}"));
    }

    fn spawn_nb_login(&mut self) {
        let mobile = self.nb_mobile_input.trim().to_string();
        let pass = self.nb_pass_input.clone();
        if mobile.len() != 11 || pass.is_empty() {
            self.nb_login_err = "请填写 11 位手机号和密码".into();
            return;
        }
        self.nb_login_busy = true;
        self.nb_login_err.clear();
        let site = self.site.clone();
        let pt = self.site_token.clone();
        let proxy = self.proxy_api.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site
                .newbee_login(&pt, &mobile, &pass, &proxy)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::NbLogin(r));
        });
    }

    fn save_nb_token_paste(&mut self) {
        let t = self.nb_token_input.trim().to_string();
        if t.len() < 8 {
            self.nb_login_err = "请粘贴有效 NewBee Token".into();
            return;
        }
        self.nb_token = t.clone();
        self.nb_logged_in = true;
        self.nb_login_err.clear();
        self.persist_settings();
        self.push_log_for("nb_presale", "NewBee Token 已保存");
    }


    fn spawn_nb_synth_list(&mut self) {
        if self.nb_token.trim().is_empty() {
            self.push_log_for("nb_synth", "请先登录 NewBee");
            return;
        }
        let tok = self.nb_token.clone();
        let bf = self.nb_synth_bf_type;
        let subj = self.nb_synth_search.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = merge_list(&tok, bf, &subj, "")
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::NbMergeList(r));
        });
    }

    fn spawn_nb_synth_materials(&mut self, merge_id: i64) {
        if self.nb_token.trim().is_empty() || merge_id <= 0 {
            return;
        }
        let tok = self.nb_token.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = get_materials(&tok, merge_id, "")
                .await
                .map(|m| (merge_id, m))
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::NbMergeMaterials(r));
        });
    }

    fn start_nb_synth(&mut self, immediate: bool) {
        if !self.require_vip() {
            return;
        }
        if self.nb_token.trim().is_empty() {
            self.push_log_for("nb_synth", "请先登录 NewBee");
            return;
        }
        let Some(item) = self.nb_synth_selected.clone() else {
            self.push_log_for("nb_synth", "请选择合成活动");
            return;
        };
        let fire_at = if immediate {
            0.0
        } else {
            let fire_str = self.fire_time_str();
            match parse_fire_time_hms(&fire_str) {
                Some(t) => t as f64,
                None => {
                    self.push_log_for("nb_synth", "开火时间无效");
                    return;
                }
            }
        };
        if !immediate {
            let late = chrono::Utc::now().timestamp() as f64 - fire_at;
            if late > 3600.0 {
                self.push_log_for(
                    "nb_synth",
                    format!("开火时间已过 {late:.0}s（>1小时），请改时间"),
                );
                return;
            }
            if late > 1.0 {
                self.push_log_for(
                    "nb_synth",
                    format!("已过开火点 {late:.0}s · 将立即连打（北京时间）"),
                );
            }
        }
        let proxy_api = effective_extract_url(&self.proxy_api);
        self.persist_settings();
        self.set_running("nb_synth", true);
        self.nb_synth_eng = None;
        let qty = self.nb_synth_qty.parse().unwrap_or(1);
        let tok = self.nb_token.clone();
        let on_log = self.make_log_fn("nb_synth");
        let tx = self.async_tx.clone();
        self.push_log_for(
            "nb_synth",
            format!(
                "启动NB抢合 {}({}) · 提前0.8s · 抽{SYNTH_EXTRACT_N}{}",
                item.name,
                if item.code.is_empty() {
                    item.id.to_string()
                } else {
                    item.code.clone()
                },
                if immediate { " · 立即" } else { "" }
            ),
        );
        self.rt.spawn(async move {
            on_log(format!("易代理抽取 {SYNTH_EXTRACT_N} 条…"));
            let alive = extract_alive_for_synth(&proxy_api).await;
            on_log(format!("代理就绪 {} | {}", alive.proxies.len(), alive.detail));
            if alive.proxies.is_empty() {
                on_log("无存活代理，仅本机一路".into());
            }
            let workers = (1 + alive.proxies.len()).max(1);
            let cfg = NbSynthConfig {
                token: tok,
                merge_id: item.id,
                merge_code: item.code,
                merge_name: item.name,
                quantity: qty,
                fire_at,
                early_s: 0.8,
                proxies: alive.proxies,
                workers,
            };
            let eng = NbSynthEngine::new(cfg);
            let _ = tx.send(AsyncMsg::NbSynthEngReady(eng.clone()));
            let r = eng.run(on_log).await.map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::NbSynthDone(r));
        });
    }

    fn spawn_nb_presale_list(&mut self) {
        if self.nb_token.trim().is_empty() {
            self.push_log_for("nb_presale", "请先登录 NewBee");
            return;
        }
        let site = self.site.clone();
        let pt = self.site_token.clone();
        let tok = self.nb_token.clone();
        let proxy = self.proxy_api.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site
                .newbee_presale_list(&pt, &tok, &proxy)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::NbPresaleList(r));
        });
    }

    fn spawn_nb_snipe_search(&mut self) {
        let kw = self.nb_snipe_kw.trim().to_string();
        if self.nb_token.trim().is_empty() {
            self.push_log_for("nb_snipe", "请先登录 NewBee");
            return;
        }
        if kw.is_empty() {
            return;
        }
        if let Ok(pid) = kw.parse::<i64>() {
            if pid > 0 {
                self.nb_snipe_hits = vec![NbMarketHit {
                    id: pid,
                    name: format!("PID {pid}"),
                    floor: String::new(),
                }];
                return;
            }
        }
        let site = self.site.clone();
        let pt = self.site_token.clone();
        let tok = self.nb_token.clone();
        let proxy = self.proxy_api.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site
                .newbee_market_search(&pt, &tok, &kw, &proxy)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::NbSnipeHits(r));
        });
    }

    fn spawn_nb_presale_start(&mut self) {
        let Some(item) = self.nb_presale_selected.clone() else {
            self.push_log_for("nb_presale", "请先选择首发藏品");
            return;
        };
        if self.nb_presale_auto_pay && self.nb_presale_pay_pwd.trim().is_empty() {
            self.push_log_for("nb_presale", "开启自动支付需填写支付密码");
            return;
        }
        let qty = self.nb_presale_qty.parse().unwrap_or(1);
        let threads = self.nb_presale_threads.parse().unwrap_or(4);
        let site = self.site.clone();
        let pt = self.site_token.clone();
        let tok = self.nb_token.clone();
        let proxy = self.proxy_api.clone();
        let fire = self.nb_presale_fire.clone();
        let auto_pay = self.nb_presale_auto_pay;
        let pay_pwd = self.nb_presale_pay_pwd.clone();
        let wx = self.wxpusher_uid.clone();
        let tx = self.async_tx.clone();
        self.set_running("nb_presale", true);
        self.rt.spawn(async move {
            let r = site
                .newbee_presale_start(
                    &pt, &tok, &proxy, item.pid, &item.name, qty, threads, &fire, auto_pay,
                    &pay_pwd, &wx,
                )
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::NbTaskStarted {
                kind: "nb_presale",
                result: r,
            });
        });
    }

    fn spawn_nb_snipe_start(&mut self) {
        let Some(hit) = self.nb_snipe_selected.clone() else {
            self.push_log_for("nb_snipe", "请先选择藏品");
            return;
        };
        let max_price = self.nb_snipe_max.parse::<f64>().unwrap_or(0.0);
        if max_price <= 0.0 {
            self.push_log_for("nb_snipe", "请填写最高价");
            return;
        }
        if self.nb_snipe_auto_pay && self.nb_snipe_pay_pwd.trim().is_empty() {
            self.push_log_for("nb_snipe", "开启自动支付需填写支付密码");
            return;
        }
        let qty = self.nb_snipe_qty.parse().unwrap_or(1);
        let mode = self.nb_snipe_mode.clone();
        let site = self.site.clone();
        let pt = self.site_token.clone();
        let tok = self.nb_token.clone();
        let proxy = self.proxy_api.clone();
        let auto_pay = self.nb_snipe_auto_pay;
        let pay_pwd = self.nb_snipe_pay_pwd.clone();
        let wx = self.wxpusher_uid.clone();
        let tx = self.async_tx.clone();
        self.set_running("nb_snipe", true);
        self.rt.spawn(async move {
            let r = site
                .newbee_snipe_start(
                    &pt, &tok, &proxy, hit.id, &hit.name, max_price, qty, &mode, auto_pay,
                    &pay_pwd, &wx,
                )
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::NbTaskStarted {
                kind: "nb_snipe",
                result: r,
            });
        });
    }

    fn spawn_nb_task_poll(&mut self, kind: &'static str, task_id: String) {
        let site = self.site.clone();
        let tid = task_id.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            tokio::time::sleep(std::time::Duration::from_millis(800)).await;
            let status = site
                .newbee_task_status(&tid)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::NbTaskPoll {
                kind,
                task_id,
                status,
            });
        });
    }

    fn spawn_nb_task_stop(&mut self, _kind: &'static str, task_id: String) {
        let site = self.site.clone();
        let pt = self.site_token.clone();
        let tok = self.nb_token.clone();
        let proxy = self.proxy_api.clone();
        self.rt.spawn(async move {
            let _ = site.newbee_task_stop(&pt, &tok, &proxy, &task_id).await;
        });
    }

    fn spawn_ib_login(&mut self) {
        let account = self.ib_account_input.trim().to_string();
        let pass = self.ib_pass_input.clone();
        if account.is_empty() || pass.is_empty() {
            self.ib_login_err = "请填写账号和密码".into();
            return;
        }
        self.ib_login_busy = true;
        self.ib_login_err.clear();
        let site = self.site.clone();
        let pt = self.site_token.clone();
        let proxy = self.proxy_api.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site
                .ibpro_login(&pt, &account, &pass, &proxy)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::IbLogin(r));
        });
    }

    fn save_ib_token_paste(&mut self) {
        let t = self.ib_token_input.trim().to_string();
        if t.len() < 8 {
            self.ib_login_err = "请粘贴有效 ibPro Token".into();
            return;
        }
        self.ib_token = t.clone();
        self.ib_logged_in = true;
        self.ib_login_err.clear();
        self.persist_settings();
        self.push_log_for("ib_presale", "ibPro Token 已保存");
    }

    fn spawn_ib_sale_list(&mut self) {
        if self.ib_token.trim().is_empty() {
            self.push_log_for("ib_presale", "请先登录 ibPro");
            return;
        }
        let site = self.site.clone();
        let pt = self.site_token.clone();
        let tok = self.ib_token.clone();
        let proxy = self.proxy_api.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site
                .ibpro_sale_list(&pt, &tok, &proxy)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::IbSaleList(r));
        });
    }

    fn spawn_ib_market_list(&mut self) {
        if self.ib_token.trim().is_empty() {
            self.ib_snipe_tip = "请先登录 ibPro".into();
            return;
        }
        let site = self.site.clone();
        let pt = self.site_token.clone();
        let tok = self.ib_token.clone();
        let proxy = self.proxy_api.clone();
        let tab = self.ib_market_tab.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site
                .ibpro_market_list(&pt, &tok, &proxy, &tab)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::IbMarketList(r));
        });
    }

    fn spawn_ib_presale_start(&mut self) {
        let Some(item) = self.ib_sale_selected.clone() else {
            self.push_log_for("ib_presale", "请先选择公售商品");
            return;
        };
        if self.ib_presale_auto_pay && self.ib_presale_pay_pwd.trim().is_empty() {
            self.push_log_for("ib_presale", "开启自动支付需填写支付密码");
            return;
        }
        let qty = self.ib_presale_qty.parse().unwrap_or(1);
        let threads = self.ib_presale_threads.parse().unwrap_or(4);
        let site = self.site.clone();
        let pt = self.site_token.clone();
        let tok = self.ib_token.clone();
        let proxy = self.proxy_api.clone();
        let fire = self.ib_presale_fire.clone();
        let auto_pay = self.ib_presale_auto_pay;
        let pay_pwd = self.ib_presale_pay_pwd.clone();
        let tx = self.async_tx.clone();
        self.set_running("ib_presale", true);
        self.rt.spawn(async move {
            let r = site
                .ibpro_presale_start(
                    &pt, &tok, &proxy, &item, qty, threads, &fire, auto_pay, &pay_pwd,
                )
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::IbTaskStarted {
                kind: "ib_presale",
                result: r,
            });
        });
    }

    fn spawn_ib_task_poll(&mut self, kind: &'static str, task_id: String) {
        let site = self.site.clone();
        let tid = task_id.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            tokio::time::sleep(std::time::Duration::from_millis(800)).await;
            let status = site
                .ibpro_task_status(&tid)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::IbTaskPoll {
                kind,
                task_id,
                status,
            });
        });
    }

    fn spawn_ib_task_stop(&mut self, task_id: String) {
        let site = self.site.clone();
        let pt = self.site_token.clone();
        let tok = self.ib_token.clone();
        let proxy = self.proxy_api.clone();
        self.rt.spawn(async move {
            let _ = site.ibpro_task_stop(&pt, &tok, &proxy, &task_id).await;
        });
    }

    // ── async poll ──

    fn poll_async(&mut self) {
        while let Ok(msg) = self.async_rx.try_recv() {
            match msg {
                AsyncMsg::SiteLogin(r) => {
                    self.site_login_loading = false;
                    match r {
                        Ok(u) => {
                            self.push_log(format!("网站会员登录成功 · {}", u.username));
                            self.apply_site_user(u);
                        }
                        Err(e) => {
                            self.site_login_err = e.clone();
                            self.push_log(format!("网站登录失败: {e}"));
                        }
                    }
                }
                AsyncMsg::SiteMe(r) => {
                    self.site_login_loading = false;
                    match r {
                        Ok(u) => {
                            self.push_log(format!("网站会话恢复 · {}", u.username));
                            self.apply_site_user(u);
                        }
                        Err(e) => {
                            self.site_logged_in = false;
                            self.site_token.clear();
                            self.site_login_err = e.clone();
                            self.push_log(format!("网站会话失效: {e}"));
                            self.persist_settings();
                        }
                    }
                }
                AsyncMsg::Quotas {
                    synth,
                    presale,
                    announce,
                } => {
                    if let Ok(q) = synth {
                        self.synth_quota = q;
                    }
                    if let Ok(q) = presale {
                        self.presale_quota = q;
                    }
                    if let Ok(q) = announce {
                        self.announce_quota = q;
                    }
                    self.quotas_text = format!(
                        "抢合 {} · 抢购 {} · 公告 {}",
                        if self.synth_quota.unlimited {
                            "不限".into()
                        } else {
                            format!("{}/{}", self.synth_quota.remaining, self.synth_quota.limit)
                        },
                        if self.presale_quota.unlimited {
                            "不限".into()
                        } else {
                            format!(
                                "{}/{}",
                                self.presale_quota.remaining, self.presale_quota.limit
                            )
                        },
                        if self.announce_quota.unlimited {
                            "不限".into()
                        } else {
                            format!(
                                "{}/{}",
                                self.announce_quota.remaining, self.announce_quota.limit
                            )
                        },
                    );
                    self.push_log(format!("额度已刷新 · {}", self.quotas_text));
                }
                AsyncMsg::SearchHits(r) => match r {
                    Ok(hits) => self.coll_hits = hits,
                    Err(e) => self.push_log(format!("藏品搜索失败: {e}")),
                },
                AsyncMsg::PresaleList(r) => match r {
                    Ok(list) => {
                        self.presale_items = list;
                        self.push_log(format!("发售列表 {} 条", self.presale_items.len()));
                    }
                    Err(e) => self.push_log(format!("发售列表失败: {e}")),
                },
                AsyncMsg::Sms(r) => {
                    self.sms_loading = false;
                    match r {
                        Ok(()) => {
                            self.sms_sent = true;
                            self.login_err.clear();
                            self.push_log("验证码已发送");
                        }
                        Err(e) => self.login_err = e,
                    }
                }
                AsyncMsg::IboxLogin(r) | AsyncMsg::TokenOk(r) => {
                    self.login_loading = false;
                    match r {
                        Ok((token, uid)) => {
                            self.ibox_token = token;
                            self.uid = uid;
                            self.ibox_logged_in = true;
                            self.login_err.clear();
                            self.persist_settings();
                            self.push_log(format!("iBox 登录成功 UID={uid}"));
                        }
                        Err(e) => self.login_err = e,
                    }
                }
                AsyncMsg::Activities(r) => match r {
                    Ok(list) => {
                        self.synth_results = list;
                        self.push_log(format!("活动列表 {} 条", self.synth_results.len()));
                    }
                    Err(e) => self.push_log(format!("获取活动失败: {e}")),
                },
                AsyncMsg::Detail(r) => match r {
                    Ok(detail) => {
                        self.synth_channels = detail.channels.clone();
                        self.synth_materials = detail.materials.clone();
                        self.synth_channel_id =
                            detail.channels.first().map(|c| c.id).unwrap_or(0);
                        self.synth_checked = detail
                            .materials
                            .iter()
                            .map(|m| m.album_id())
                            .filter(|id| *id > 0)
                            .collect();
                        self.synth_detail = Some(detail);
                        self.push_log("活动详情已加载（通道/材料）");
                        if self.synth_channel_id > 0 {
                            self.spawn_channel_materials(self.synth_channel_id);
                        }
                    }
                    Err(e) => self.push_log(format!("活动详情失败: {e}")),
                },
                AsyncMsg::Materials(r) => match r {
                    Ok((cid, mats)) => {
                        if cid == self.synth_channel_id {
                            self.synth_materials = mats;
                            self.synth_checked = self
                                .synth_materials
                                .iter()
                                .map(|m| m.album_id())
                                .filter(|id| *id > 0)
                                .collect();
                            self.push_log(format!(
                                "通道 {} 材料已刷新（{} 项）",
                                cid,
                                self.synth_materials.len()
                            ));
                        }
                    }
                    Err(e) => self.push_log(format!("材料刷新失败: {e}")),
                },
                AsyncMsg::FirePrep(msg) => self.push_log_for("synth", msg),
                AsyncMsg::EngineReady(eng) => {
                    self.fire_eng = Some(eng);
                }
                AsyncMsg::PresaleEngReady(eng) => {
                    self.presale_eng = Some(eng);
                }
                AsyncMsg::ProxySynced(url) => {
                    // 对齐 APK：网站返回则覆盖本地自定义
                    if !url.trim().is_empty() {
                        self.proxy_api = url;
                        self.persist_settings();
                        self.push_log("已同步网站易代理链接");
                    }
                }
                AsyncMsg::SegSegments(r) => {
                    self.seg_segments_loading = false;
                    match r {
                        Ok(list) => {
                            self.seg_segments = list;
                            if self.seg_segment_id == 0 {
                                if let Some(first) = self.seg_segments.first() {
                                    self.seg_segment_id = first.id;
                                    self.seg_segment_name = first.name.clone();
                                }
                            }
                        }
                        Err(e) => self.push_log_for("seg_snipe", format!("板块加载失败: {e}")),
                    }
                }
                AsyncMsg::SegEngReady(eng) => {
                    self.seg_eng = Some(eng);
                }
                AsyncMsg::RecEngReady(eng) => {
                    self.rec_eng = Some(eng);
                }
                AsyncMsg::FireDone(r) => {
                    self.set_running("synth", false);
                    match r {
                        Ok(n) => {
                            self.push_log_for("synth", format!("抢合结束，成功 {n} 次"));
                            success_notify::on_done("synth", n);
                        }
                        Err(e) => self.push_log_for("synth", format!("抢合失败: {e}")),
                    }
                }
                AsyncMsg::JobDone {
                    kind,
                    ok,
                    msg,
                    session,
                } => {
                    if kind == "alert_watch" {
                        if session != 0 && session != self.alert_session {
                            continue;
                        }
                        if !self.push_market_want {
                            self.set_running("market_push", false);
                        }
                        if !self.push_price_want {
                            self.set_running("price_alert", false);
                        }
                        if !self.push_market_want && !self.push_price_want {
                            let log_kind = if self.tab == ModeTab::PriceAlert {
                                "price_alert"
                            } else {
                                "market_push"
                            };
                            if ok {
                                self.push_log_for(log_kind, format!("异动监视结束 · {msg}"));
                            } else {
                                self.push_log_for(log_kind, format!("异动监视异常 · {msg}"));
                            }
                        }
                        continue;
                    }
                    if !self.announce_session_match(kind, session) {
                        continue;
                    }
                    self.set_running(kind, false);
                    if ok {
                        self.push_log_for(kind, format!("[{kind}] 完成 · {msg}"));
                        if let Some(n) = success_notify::parse_success_count(&msg) {
                            success_notify::on_done(kind, n);
                        }
                    } else {
                        self.push_log_for(kind, format!("[{kind}] 失败 · {msg}"));
                    }
                }
                AsyncMsg::Log {
                    kind,
                    msg,
                    session,
                } => {
                    if !self.announce_session_match(kind, session) {
                        continue;
                    }
                    self.push_log_for(kind, msg);
                }
                AsyncMsg::ConsumeFail {
                    kind,
                    err,
                    session,
                } => {
                    if !self.announce_session_match(kind, session) {
                        continue;
                    }
                    self.set_running(kind, false);
                    self.push_log_for(kind, format!("[{kind}] 扣次失败: {err}"));
                }
                AsyncMsg::QuotaAfterConsume { kind, q, session } => {
                    if !self.announce_session_match(kind, session) {
                        continue;
                    }
                    match kind {
                        "synth" => self.synth_quota = q.clone(),
                        "presale" => self.presale_quota = q.clone(),
                        "announce" | "announce_lock" => self.announce_quota = q.clone(),
                        _ => {}
                    }
                    let log_kind = match kind {
                        "announce" | "announce_lock" => "announce",
                        "presale" => "presale",
                        "synth" => "synth",
                        other => other,
                    };
                    self.push_log_for(
                        log_kind,
                        if q.unlimited {
                            format!("[{kind}] 扣次成功（不限）")
                        } else {
                            format!("[{kind}] 扣次成功 今日剩 {}/{}", q.remaining, q.limit)
                        },
                    );
                }
                AsyncMsg::PrecOrders(r) => {
                    self.prec_busy = false;
                    match r {
                        Ok((orders, total, page)) => {
                            self.prec_orders = orders;
                            self.prec_total = total;
                            self.prec_page = page;
                            self.push_log_for(
                                "precision",
                                format!("求购列表 第{page}页 · 共{total}"),
                            );
                        }
                        Err(e) => self.push_log_for("precision", format!("求购列表失败: {e}")),
                    }
                }
                AsyncMsg::PrecUuid(r) => {
                    self.prec_busy = false;
                    match r {
                        Ok((Some(o), page)) => {
                            self.prec_selected = Some(o.clone());
                            self.prec_page = page;
                            self.push_log_for(
                                "precision",
                                format!("已匹配 UUID · ¥{} · 第{page}页", o.price),
                            );
                            self.spawn_prec_orders(page);
                        }
                        Ok((None, _)) => {
                            self.push_log_for(
                                "precision",
                                "未找到（确认藏品与订单号是否对应）",
                            );
                        }
                        Err(e) => self.push_log_for("precision", format!("UUID 定位失败: {e}")),
                    }
                }
                AsyncMsg::PrecHoldings(r) => {
                    self.prec_busy = false;
                    match r {
                        Ok(list) => {
                            self.prec_holdings = list;
                            if self.prec_holding_id <= 0 {
                                self.prec_holding_id =
                                    self.prec_holdings.first().map(|h| h.id).unwrap_or(0);
                            }
                            self.push_log_for(
                                "precision",
                                format!("持仓 {} 件", self.prec_holdings.len()),
                            );
                        }
                        Err(e) => self.push_log_for("precision", format!("持仓加载失败: {e}")),
                    }
                }
                AsyncMsg::PrecSold(r) => {
                    self.prec_busy = false;
                    self.set_running("precision", false);
                    match r {
                        Ok(msg) => self.push_log_for("precision", msg),
                        Err(e) => self.push_log_for("precision", format!("精准卖出失败: {e}")),
                    }
                }
                AsyncMsg::SweepMarkers(r) => match r {
                    Ok((items, next_sv, has_more)) => {
                        if self.sweep_sort_values.is_empty() {
                            self.sweep_marker_orders = items;
                        } else {
                            self.sweep_marker_orders.extend(items);
                        }
                        self.sweep_sort_values = next_sv;
                        self.sweep_marker_has_more = has_more;
                        self.push_log_for(
                            "sweep",
                            format!("暗号挂单 {} 条", self.sweep_marker_orders.len()),
                        );
                    }
                    Err(e) => {
                        self.sweep_hint = e.clone();
                        self.push_log_for("sweep", format!("挂单加载失败: {e}"));
                    }
                },
                AsyncMsg::SweepSellerResolved(r) => match r {
                    Ok(seller) => {
                        self.sweep_seller_pending = Some(seller.clone());
                        self.sweep_hint.clear();
                        self.push_log_for(
                            "sweep",
                            format!("定位卖家：{}", if seller.name.is_empty() { "未知" } else { &seller.name }),
                        );
                    }
                    Err(e) => {
                        self.sweep_hint = e.clone();
                        self.push_log_for("sweep", format!("解析卖家失败: {e}"));
                    }
                },
                AsyncMsg::SweepGroups(r) => match r {
                    Ok(groups) => {
                        self.sweep_wh_groups = groups;
                        self.push_log_for(
                            "sweep",
                            format!("仓库分组 {} 个", self.sweep_wh_groups.len()),
                        );
                    }
                    Err(e) => {
                        self.sweep_hint = e.clone();
                        self.push_log_for("sweep", format!("仓库分组失败: {e}"));
                    }
                },
                AsyncMsg::SweepItems(r) => match r {
                    Ok(items) => {
                        self.sweep_wh_items = items;
                        self.auto_select_sweep_items();
                        self.push_log_for(
                            "sweep",
                            format!("仓库持仓 {} 件", self.sweep_wh_items.len()),
                        );
                    }
                    Err(e) => {
                        self.sweep_hint = e.clone();
                        self.push_log_for("sweep", format!("仓库持仓失败: {e}"));
                    }
                },
                AsyncMsg::QueryDone(r) => {
                    self.query_busy = false;
                    self.set_running("query", false);
                    match r {
                        Ok(res) => {
                            self.push_log_for(
                                "query",
                                format!(
                                    "完成 · 扫描 {} · API总数 {} · {} 档",
                                    res.scanned,
                                    res.api_total,
                                    res.tiers.len()
                                ),
                            );
                            self.query_result = Some(res);
                        }
                        Err(e) => self.push_log_for("query", format!("查询失败: {e}")),
                    }
                }
                AsyncMsg::HoldingsPage { more, result } => {
                    self.holdings_loading = false;
                    self.holdings_loading_more = false;
                    match result {
                        Ok(page) => {
                            if more {
                                self.holdings_items.extend(page.items);
                            } else {
                                self.holdings_items = page.items;
                                self.holdings_quotes.clear();
                                self.holdings_market_value = 0.0;
                                self.holdings_change = None;
                                self.holdings_change_pct = None;
                            }
                            self.holdings_page = page.page;
                            self.holdings_has_more = page.has_more;
                            self.holdings_api_total = page.total;
                            self.holdings_error.clear();
                            self.holdings_loaded_once = true;
                            self.spawn_holdings_pricing(more);
                        }
                        Err(e) => {
                            self.holdings_error = e;
                            self.holdings_loaded_once = true;
                        }
                    }
                }
                AsyncMsg::HoldingsQuote {
                    done,
                    total,
                    quote,
                    market_value,
                } => {
                    self.holdings_quotes.insert(quote.gid, quote);
                    self.holdings_priced = done;
                    self.holdings_price_total = total.max(self.holdings_items.len());
                    self.holdings_market_value = market_value;
                    self.holdings_pricing = true;
                }
                AsyncMsg::HoldingsPricingDone {
                    quotes,
                    market_value,
                    change,
                    change_pct,
                } => {
                    self.holdings_quotes = quotes;
                    self.holdings_market_value = market_value;
                    self.holdings_prev_market_value = market_value;
                    self.holdings_change = change;
                    self.holdings_change_pct = change_pct;
                    self.holdings_pricing = false;
                    self.holdings_priced = self.holdings_items.len();
                    self.holdings_price_total = self.holdings_items.len();
                    self.persist_settings();
                }
                AsyncMsg::PlatformTrades { more, result } => {
                    self.pt_loading = false;
                    self.pt_loading_more = false;
                    match result {
                        Ok(page) => {
                            if !page.message.is_empty() && page.items.is_empty() {
                                if !more {
                                    self.pt_error = page.message;
                                    self.pt_items.clear();
                                    self.pt_has_more = false;
                                }
                            } else {
                                if more {
                                    let mut seen: HashSet<String> = self
                                        .pt_items
                                        .iter()
                                        .map(platform_row_key)
                                        .collect();
                                    for row in page.items {
                                        let k = platform_row_key(&row);
                                        if seen.insert(k) {
                                            self.pt_items.push(row);
                                        }
                                    }
                                } else {
                                    self.pt_items = page.items;
                                    self.pt_error.clear();
                                }
                                self.pt_page = page.page.max(if more {
                                    self.pt_page + 1
                                } else {
                                    1
                                });
                                self.pt_has_more = page.has_more;
                            }
                            self.pt_loaded_once = true;
                        }
                        Err(e) => {
                            if !more {
                                self.pt_error = e;
                                self.pt_items.clear();
                            }
                            self.pt_loaded_once = true;
                        }
                    }
                }
                AsyncMsg::AlbumTrades { more, result } => {
                    self.pt_album_loading = false;
                    self.pt_album_loading_more = false;
                    match result {
                        Ok(page) => {
                            if !page.message.is_empty() && page.records.is_empty() {
                                if !more {
                                    self.pt_album_error = page.message;
                                    self.pt_album_records.clear();
                                    self.pt_album_has_more = false;
                                }
                            } else {
                                if !page.name.is_empty() {
                                    self.pt_album_name = page.name;
                                }
                                if !page.cover.is_empty() {
                                    self.pt_album_cover = page.cover;
                                }
                                if more {
                                    let mut seen: HashSet<String> = self
                                        .pt_album_records
                                        .iter()
                                        .map(album_record_key)
                                        .collect();
                                    for row in page.records {
                                        let k = album_record_key(&row);
                                        if seen.insert(k) {
                                            self.pt_album_records.push(row);
                                        }
                                    }
                                } else {
                                    self.pt_album_records = page.records;
                                    self.pt_album_error.clear();
                                }
                                self.pt_album_page = page.page.max(if more {
                                    self.pt_album_page + 1
                                } else {
                                    1
                                });
                                self.pt_album_has_more = page.has_more;
                            }
                        }
                        Err(e) => {
                            if !more {
                                self.pt_album_error = e;
                                self.pt_album_records.clear();
                            }
                        }
                    }
                }
                AsyncMsg::ActivityMarket {
                    more,
                    result,
                    segments,
                } => {
                    self.am_loading = false;
                    self.am_loading_more = false;
                    if let Some(sr) = segments {
                        match sr {
                            Ok(list) => {
                                self.am_segments = list
                                    .into_iter()
                                    .filter(|s| {
                                        s.name.trim() != "全部" && s.id != -1 && s.id != 0
                                    })
                                    .collect();
                            }
                            Err(e) => {
                                if self.am_segments.is_empty() {
                                    self.am_error = e;
                                }
                            }
                        }
                    }
                    match result {
                        Ok((items, has_more)) => {
                            if more {
                                let mut seen: HashSet<i64> =
                                    self.am_items.iter().map(|x| x.id).collect();
                                for it in items {
                                    if seen.insert(it.id) {
                                        self.am_items.push(it);
                                    }
                                }
                            } else {
                                self.am_items = items;
                                self.am_error.clear();
                            }
                            self.am_page = if more { self.am_page + 1 } else { 1 };
                            self.am_has_more = has_more;
                            self.am_loaded_once = true;
                        }
                        Err(e) => {
                            if !more {
                                self.am_error = e;
                                self.am_items.clear();
                            }
                            self.am_loaded_once = true;
                        }
                    }
                }
                AsyncMsg::PaperWallet(r) => {
                    self.paper_loading = false;
                    match r {
                        Ok(w) => {
                            if !w.message.is_empty() && !w.opened {
                                self.paper_tip = w.message.clone();
                            } else {
                                self.paper_tip.clear();
                            }
                            if w.opened && self.paper_name_draft.is_empty() {
                                self.paper_name_draft = w.display_name.clone();
                            }
                            self.paper_wallet = Some(w);
                        }
                        Err(e) => {
                            self.paper_tip = e;
                            self.paper_wallet = None;
                        }
                    }
                }
                AsyncMsg::PaperTrades(r) => {
                    if let Ok(list) = r {
                        self.paper_trades = list;
                    }
                }
                AsyncMsg::PaperBoard(r) => {
                    if let Ok(list) = r {
                        self.paper_board = list;
                    }
                }
                AsyncMsg::PaperAction(r) => {
                    self.paper_busy = false;
                    match r {
                        Ok(msg) => {
                            self.paper_tip = msg;
                            self.spawn_paper_refresh();
                        }
                        Err(e) => self.paper_tip = e,
                    }
                }
                AsyncMsg::PaperBuyHits(r) => {
                    self.paper_busy = false;
                    match r {
                        Ok(hits) => {
                            self.paper_buy_hits = hits;
                            if self.paper_buy_hits.is_empty() {
                                self.paper_tip = "未搜到藏品".into();
                            } else {
                                self.paper_tip =
                                    format!("搜到 {} 个，点选后买入/卖出", self.paper_buy_hits.len());
                            }
                        }
                        Err(e) => self.paper_tip = e,
                    }
                }
                AsyncMsg::NbLogin(r) => {
                    self.nb_login_busy = false;
                    match r {
                        Ok(u) => {
                            self.nb_token = u.token.clone();
                            self.nb_token_input = u.token;
                            self.nb_nick = u.nickname;
                            self.nb_logged_in = true;
                            self.nb_login_err.clear();
                            self.nb_pass_input.clear();
                            self.persist_settings();
                            self.push_log_for("nb_presale", format!("NewBee 登录成功 uid={}", u.user_id));
                        }
                        Err(e) => self.nb_login_err = e,
                    }
                }
                AsyncMsg::NbPresaleList(r) => match r {
                    Ok(list) => {
                        self.nb_presale_items = list;
                        self.push_log_for(
                            "nb_presale",
                            format!("日历 {} 条", self.nb_presale_items.len()),
                        );
                    }
                    Err(e) => self.push_log_for("nb_presale", format!("日历失败: {e}")),
                },
                AsyncMsg::NbMergeList(r) => match r {
                    Ok(list) => {
                        self.nb_synth_items = list;
                        self.push_log_for(
                            "nb_synth",
                            format!("合成活动 {} 条", self.nb_synth_items.len()),
                        );
                    }
                    Err(e) => self.push_log_for("nb_synth", format!("活动列表失败: {e}")),
                },
                AsyncMsg::NbMergeMaterials(r) => match r {
                    Ok((mid, mats)) => {
                        if self.nb_synth_selected.as_ref().map(|s| s.id) == Some(mid) {
                            self.nb_synth_materials = mats;
                            self.push_log_for(
                                "nb_synth",
                                format!("材料 {} 组 · 开火时自动选取", self.nb_synth_materials.len()),
                            );
                        }
                    }
                    Err(e) => self.push_log_for("nb_synth", format!("材料失败: {e}")),
                },
                AsyncMsg::NbSynthEngReady(eng) => {
                    self.nb_synth_eng = Some(eng);
                }
                AsyncMsg::NbSynthDone(r) => {
                    self.set_running("nb_synth", false);
                    match r {
                        Ok(n) => {
                            self.push_log_for("nb_synth", format!("NB抢合结束，成功 {n} 次"));
                            success_notify::on_done("nb_synth", n);
                        }
                        Err(e) => self.push_log_for("nb_synth", format!("NB抢合失败: {e}")),
                    }
                },
                AsyncMsg::NbSnipeHits(r) => match r {
                    Ok(hits) => {
                        self.nb_snipe_hits = hits;
                        self.push_log_for(
                            "nb_snipe",
                            format!("搜到 {} 个", self.nb_snipe_hits.len()),
                        );
                    }
                    Err(e) => self.push_log_for("nb_snipe", format!("搜索失败: {e}")),
                },
                AsyncMsg::NbTaskStarted { kind, result } => match result {
                    Ok(tid) => {
                        if kind == "nb_presale" {
                            self.nb_presale_task = tid.clone();
                        } else {
                            self.nb_snipe_task = tid.clone();
                        }
                        self.set_running(kind, true);
                        self.push_log_for(kind, format!("任务已启动 · {tid}"));
                        self.spawn_nb_task_poll(kind, tid);
                    }
                    Err(e) => {
                        self.set_running(kind, false);
                        self.push_log_for(kind, format!("启动失败: {e}"));
                    }
                },
                AsyncMsg::NbTaskPoll {
                    kind,
                    task_id,
                    status,
                } => {
                    let active = if kind == "nb_presale" {
                        &self.nb_presale_task
                    } else {
                        &self.nb_snipe_task
                    };
                    if *active != task_id {
                        continue;
                    }
                    match status {
                        Ok(st) => {
                            if let Some(line) = st.logs.last() {
                                let cur = self.logs_ref(kind);
                                if cur.first().map(|s| !s.contains(line.as_str())).unwrap_or(true)
                                {
                                    self.push_log_for(kind, line.clone());
                                }
                            }
                            if !st.running
                                || st.status == "stopped"
                                || st.status == "not_found"
                            {
                                self.set_running(kind, false);
                                if kind == "nb_presale" {
                                    self.nb_presale_task.clear();
                                } else {
                                    self.nb_snipe_task.clear();
                                }
                                self.push_log_for(kind, "任务已结束");
                            } else {
                                self.spawn_nb_task_poll(kind, task_id);
                            }
                        }
                        Err(e) => {
                            self.push_log_for(kind, format!("轮询失败: {e}"));
                            self.spawn_nb_task_poll(kind, task_id);
                        }
                    }
                }
                AsyncMsg::IbLogin(r) => {
                    self.ib_login_busy = false;
                    match r {
                        Ok(u) => {
                            self.ib_token = u.token.clone();
                            self.ib_token_input = u.token;
                            self.ib_nick = u.nickname;
                            self.ib_logged_in = true;
                            self.ib_login_err.clear();
                            self.ib_pass_input.clear();
                            self.persist_settings();
                            self.push_log_for("ib_presale", format!("ibPro 登录成功 uid={}", u.user_id));
                        }
                        Err(e) => self.ib_login_err = e,
                    }
                }
                AsyncMsg::IbSaleList(r) => match r {
                    Ok(list) => {
                        self.ib_sale_items = list;
                        self.push_log_for(
                            "ib_presale",
                            format!("公售 {} 条", self.ib_sale_items.len()),
                        );
                    }
                    Err(e) => self.push_log_for("ib_presale", format!("公售失败: {e}")),
                },
                AsyncMsg::IbMarketList(r) => match r {
                    Ok(list) => {
                        self.ib_market_items = list;
                        self.ib_snipe_tip =
                            format!("市场 {} 个（本机捡漏请用网站/APK；此处可浏览）", self.ib_market_items.len());
                    }
                    Err(e) => self.ib_snipe_tip = e,
                },
                AsyncMsg::IbTaskStarted { kind, result } => match result {
                    Ok(tid) => {
                        self.ib_presale_task = tid.clone();
                        self.set_running(kind, true);
                        self.push_log_for(kind, format!("任务已启动 · {tid}"));
                        self.spawn_ib_task_poll(kind, tid);
                    }
                    Err(e) => {
                        self.set_running(kind, false);
                        self.push_log_for(kind, format!("启动失败: {e}"));
                    }
                },
                AsyncMsg::IbTaskPoll {
                    kind,
                    task_id,
                    status,
                } => {
                    if self.ib_presale_task != task_id {
                        continue;
                    }
                    match status {
                        Ok(st) => {
                            if let Some(line) = st.logs.last() {
                                let cur = self.logs_ref(kind);
                                if cur.first().map(|s| !s.contains(line.as_str())).unwrap_or(true)
                                {
                                    self.push_log_for(kind, line.clone());
                                }
                            }
                            if !st.running
                                || st.status == "stopped"
                                || st.status == "not_found"
                            {
                                self.set_running(kind, false);
                                self.ib_presale_task.clear();
                                self.push_log_for(kind, "任务已结束");
                            } else {
                                self.spawn_ib_task_poll(kind, task_id);
                            }
                        }
                        Err(e) => {
                            self.push_log_for(kind, format!("轮询失败: {e}"));
                            self.spawn_ib_task_poll(kind, task_id);
                        }
                    }
                }
                AsyncMsg::AppUpdate(r) => match r {
                    Ok(Some((code, name, url, notes, force))) => {
                        let skipped = load_settings().skipped_update_code;
                        if code > APP_VERSION_CODE && (force || code > skipped) {
                            self.app_update_available =
                                Some((code, name.clone(), url, notes.clone()));
                            self.app_update_force = force;
                            self.app_update_dialog = true;
                            self.app_update_msg =
                                format!("发现新版本 {name} ({code})");
                        } else if code > APP_VERSION_CODE {
                            self.app_update_msg = format!(
                                "有更新 {name} ({code})，已跳过提醒 · 当前 {APP_VERSION_NAME}"
                            );
                        } else {
                            self.app_update_msg =
                                format!("已是最新 · {APP_VERSION_NAME} ({APP_VERSION_CODE})");
                        }
                    }
                    Ok(None) => {
                        self.app_update_msg =
                            format!("已是最新 · {APP_VERSION_NAME} ({APP_VERSION_CODE})");
                    }
                    Err(e) => {
                        self.app_update_msg = format!("检查更新失败: {e}");
                    }
                },
            }
        }

        // 仅在抢合进行中同步引擎日志；清空后不会被旧快照回填
        if self.is_running("synth") {
            if let Some(eng) = &self.fire_eng {
                for line in eng.logs_snapshot() {
                    let s = format!("[{}] {}", line.time, line.msg);
                    if self.fire_log_seen.insert(s.clone()) {
                        let list = self.logs_by_kind.entry("synth").or_default();
                        list.insert(0, s);
                        if list.len() > 400 {
                            list.truncate(400);
                        }
                    }
                }
            }
        }
        if self.is_running("seg_snipe") {
            if let Some(eng) = &self.seg_eng {
                for line in eng.logs_snapshot() {
                    if self.seg_log_seen.insert(line.clone()) {
                        let list = self.logs_by_kind.entry("seg_snipe").or_default();
                        list.insert(0, line);
                        if list.len() > 400 {
                            list.truncate(400);
                        }
                    }
                }
            }
        }
        if self.is_running("recommend_lock") {
            if let Some(eng) = &self.rec_eng {
                for line in eng.logs_snapshot() {
                    if self.rec_log_seen.insert(line.clone()) {
                        let list = self.logs_by_kind.entry("recommend_lock").or_default();
                        list.insert(0, line);
                        if list.len() > 400 {
                            list.truncate(400);
                        }
                    }
                }
            }
        }
    }

    // ── spawns ──

    fn spawn_site_login(&mut self) {
        let user = self.site_user_input.trim().to_string();
        let pass = self.site_pass_input.clone();
        if user.is_empty() || pass.is_empty() {
            self.site_login_err = "请填写用户名和密码".into();
            return;
        }
        self.site_login_loading = true;
        self.site_login_err.clear();
        let site = self.site.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site.login(&user, &pass).await.map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::SiteLogin(r));
        });
    }

    fn spawn_site_me(&mut self) {
        let token = self.site_token.clone();
        if token.is_empty() {
            return;
        }
        self.site_login_loading = true;
        let site = self.site.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site.me(&token).await.map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::SiteMe(r));
        });
    }

    fn spawn_refresh_quotas(&mut self) {
        let token = self.site_token.clone();
        if token.is_empty() {
            return;
        }
        let site = self.site.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let synth = site.synth_quota(&token).await.map_err(|e| e.to_string());
            let presale = site.presale_quota(&token).await.map_err(|e| e.to_string());
            let announce = site.announce_quota(&token).await.map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::Quotas {
                synth,
                presale,
                announce,
            });
        });
    }

    fn spawn_user_proxy(&mut self) {
        let token = self.site_token.clone();
        if token.is_empty() {
            return;
        }
        let site = self.site.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            if let Ok(url) = site.user_proxy(&token).await {
                if !url.trim().is_empty() {
                    let _ = tx.send(AsyncMsg::ProxySynced(url));
                }
            }
        });
    }

    fn spawn_sms(&mut self) {
        let ph: String = self.phone.chars().filter(|c| !c.is_whitespace()).collect();
        if ph.len() < 11 {
            self.login_err = "请输入手机号".into();
            return;
        }
        if self.sms_captcha_mode != "auto" {
            self.login_err = "PC 端请使用自动发送验证".into();
            return;
        }
        self.sms_loading = true;
        self.login_err.clear();
        self.sms_sent = false;
        let api = self.api.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = api.send_sms_auto(&ph, "").await.map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::Sms(r));
        });
    }

    fn spawn_ibox_login(&mut self) {
        let ph: String = self.phone.chars().filter(|c| !c.is_whitespace()).collect();
        if ph.len() < 11 || self.code.trim().is_empty() {
            self.login_err = "请填写手机号和验证码".into();
            return;
        }
        self.login_loading = true;
        self.login_err.clear();
        let api = self.api.clone();
        let tx = self.async_tx.clone();
        let code = self.code.clone();
        self.rt.spawn(async move {
            let r = api
                .login_sms(&ph, &code, "")
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::IboxLogin(r));
        });
    }

    fn spawn_token_login(&mut self) {
        let t = self.token_input.trim();
        if t.is_empty() {
            self.login_err = "请粘贴 Token".into();
            return;
        }
        self.login_loading = true;
        self.login_err.clear();
        let api = self.api.clone();
        let tx = self.async_tx.clone();
        let token = t.to_string();
        self.rt.spawn(async move {
            let r = api.verify_token(&token).await.map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::TokenOk(r));
        });
    }

    fn spawn_fetch_activities(&mut self, q: &str) {
        let api = self.api.clone();
        let tx = self.async_tx.clone();
        let token = self.ibox_token.clone();
        let q = q.to_string();
        self.rt.spawn(async move {
            let r = api
                .fetch_activities(&q, &token)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::Activities(r));
        });
    }

    fn spawn_activity_detail(&mut self, id: i64) {
        let api = self.api.clone();
        let tx = self.async_tx.clone();
        let token = self.ibox_token.clone();
        self.rt.spawn(async move {
            let r = api
                .fetch_activity_detail(id, &token)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::Detail(r));
        });
    }

    fn spawn_channel_materials(&mut self, center_id: i64) {
        self.push_log(format!("加载通道 {center_id} 材料..."));
        let api = self.api.clone();
        let tx = self.async_tx.clone();
        let token = self.ibox_token.clone();
        self.rt.spawn(async move {
            let r = api
                .fetch_channel_materials(center_id, &token)
                .await
                .map(|mats| (center_id, mats))
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::Materials(r));
        });
    }

    fn spawn_presale_list(&mut self) {
        if !self.ibox_logged_in {
            self.push_log("抢购需先登录 iBox");
            return;
        }
        let site = self.site.clone();
        let tx = self.async_tx.clone();
        let token = self.ibox_token.clone();
        self.rt.spawn(async move {
            let r = site
                .presale_list(&token, "")
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::PresaleList(r));
        });
    }

    fn spawn_coll_search(&mut self) {
        let q = self.coll_search.trim().to_string();
        if q.is_empty() {
            self.coll_hits.clear();
            return;
        }
        let site = self.site.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site.search_collections(&q).await.map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::SearchHits(r));
        });
    }

    fn require_vip(&mut self) -> bool {
        if self.is_vip || self.is_admin {
            true
        } else {
            self.push_log("需要 VIP");
            false
        }
    }

    fn require_ibox(&mut self) -> bool {
        if self.ibox_logged_in && !self.ibox_token.is_empty() {
            true
        } else {
            self.push_log("请先登录 iBox");
            false
        }
    }

    // ── start jobs ──

    fn start_market_push(&mut self) {
        if !self.require_ibox() {
            return;
        }
        if self.site_token.trim().is_empty() {
            self.push_log("请先登录网站会员（同步关注列表）");
            return;
        }
        self.push_market_want = true;
        self.set_running("market_push", true);
        self.resync_alert_watch();
        self.push_log("全图异动监视已开启");
    }

    fn start_price_alert(&mut self) {
        if !self.require_ibox() {
            return;
        }
        if self.site_token.trim().is_empty() {
            self.push_log("请先登录网站会员（同步预警列表）");
            return;
        }
        self.push_price_want = true;
        self.set_running("price_alert", true);
        self.resync_alert_watch();
        self.push_log("单图价格预警监视已开启");
    }

    /// 按当前开关重启/停止异动引擎（两路独立，共用一轮 30s 扫描）
    fn resync_alert_watch(&mut self) {
        if let Some(e) = &self.alert_eng {
            e.request_stop();
        }
        self.alert_eng = None;
        self.alert_session = self.alert_session.saturating_add(1);
        let session = self.alert_session;
        let market = self.push_market_want;
        let price = self.push_price_want;
        if !market && !price {
            return;
        }
        let cfg = AlertWatchConfig {
            ibox_token: self.ibox_token.clone(),
            platform_token: self.site_token.clone(),
            wxpusher_uid: self.wxpusher_uid.clone(),
            market_enabled: market,
            price_enabled: price,
        };
        let site = self.site.clone();
        let on_log = {
            let tx = self.async_tx.clone();
            Arc::new(move |m: String| {
                if market {
                    let _ = tx.send(AsyncMsg::Log {
                        kind: "market_push",
                        msg: m.clone(),
                        session: 0,
                    });
                }
                if price {
                    let _ = tx.send(AsyncMsg::Log {
                        kind: "price_alert",
                        msg: m,
                        session: 0,
                    });
                }
            }) as Arc<dyn Fn(String) + Send + Sync>
        };
        let eng = Arc::new(AlertWatchEngine::new(cfg, site, on_log));
        self.alert_eng = Some(eng.clone());
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = eng.run().await;
            let (ok, msg) = match r {
                Ok(()) => (true, "监视结束".into()),
                Err(e) => (false, e.to_string()),
            };
            let _ = tx.send(AsyncMsg::JobDone {
                kind: "alert_watch",
                ok,
                msg,
                session,
            });
        });
    }

    fn start_announce(&mut self) {
        if !(self.is_year_vip || self.is_month_vip || self.is_admin) {
            self.push_log("公告锁定需要月卡或年卡");
            return;
        }
        if !self.require_ibox() {
            return;
        }
        // 时段限制已取消；open_now 仅兼容字段，不再拦截
        if !self.announce_quota.unlimited && self.announce_quota.remaining <= 0 {
            self.push_log("今日公告锁定次数已用完");
            return;
        }
        if self.announce_order_mode == "batch" {
            if self.announce_max_price.parse::<f64>().unwrap_or(0.0) <= 0.0 {
                self.push_log("批量模式请填写钱包余额");
                return;
            }
            if self.announce_max_count.parse::<i32>().unwrap_or(0) < 1 {
                self.push_log("批量模式请填写数量");
                return;
            }
        }
        self.persist_settings();
        if let Some(e) = &self.announce_eng {
            e.request_stop();
        }
        self.announce_session += 1;
        let session = self.announce_session;
        self.set_running("announce", true);
        self.push_log("公告锁扣次中…");

        let site = self.site.clone();
        let site_tok = self.site_token.clone();
        let cfg = AnnounceConfig {
            token: self.ibox_token.clone(),
            order_mode: self.announce_order_mode.clone(),
            max_single_price: self.announce_max_price.parse().unwrap_or(0.0),
            max_count: self.announce_max_count.parse().unwrap_or(1),
            // 不限时：旧版默认 3600s，用户反馈跑 1～2 小时自动停
            duration_s: 0.0,
            discover_proxy: String::new(),
            s1_search_base: self.site.base_url().to_string(),
            platform_token: self.site_token.clone(),
            site_base: self.site.base_url().to_string(),
            discover_mode: "local".into(),
            poll_ms: 300, // 对齐 APK / 正式版；429 由引擎冷/软限流消化
            ..Default::default()
        };
        let on_log = self.make_log_fn_session("announce", session);
        let eng = Arc::new(AnnounceEngine::new(cfg, on_log.clone()));
        self.announce_eng = Some(eng.clone());
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            match site.local_consume(&site_tok, "announce_lock").await {
                Ok(q) => {
                    let _ = tx.send(AsyncMsg::QuotaAfterConsume {
                        kind: "announce",
                        q,
                        session,
                    });
                }
                Err(e) => {
                    let _ = tx.send(AsyncMsg::ConsumeFail {
                        kind: "announce",
                        err: e.to_string(),
                        session,
                    });
                    return;
                }
            }
            let _ = tx.send(AsyncMsg::Log {
                kind: "announce",
                msg: "公告发现本机直连（不走代理）".into(),
                session,
            });
            let r = eng.run().await;
            let _ = tx.send(AsyncMsg::JobDone {
                kind: "announce",
                ok: r.is_ok(),
                msg: match &r {
                    Ok(n) => format!("成功 {n}"),
                    Err(e) => e.to_string(),
                },
                session,
            });
        });
    }

    fn start_synth(&mut self, ctx: &egui::Context) {
        if !self.require_vip() || !self.require_ibox() {
            return;
        }
        let activity_id = self.synth_selected.as_ref().map(|s| s.id).unwrap_or(0);
        let sid = if self.synth_channel_id > 0 {
            self.synth_channel_id
        } else {
            activity_id
        };
        if sid <= 0 {
            self.push_log("请先选择活动");
            return;
        }
        if !self.synth_quota.unlimited && self.synth_quota.remaining <= 0 {
            self.push_log("今日抢合次数已用完");
            return;
        }
        let fire_str = self.fire_time_str();
        let fire_at = match parse_fire_time_hms(&fire_str) {
            Some(t) => t,
            None => {
                self.push_log("开火时间无效");
                return;
            }
        };
        let late = chrono::Utc::now().timestamp() as f64 - fire_at;
        if late > 3600.0 {
            self.push_log(format!("开火时间已过 {late:.0}s（>1小时），请改时间"));
            return;
        }
        if late > 1.0 {
            self.push_log(format!("已过开火点 {late:.0}s · 将立即连打（北京时间）"));
        }
        let use_proxy = self.synth_route == "proxy";
        let proxy_api = if use_proxy {
            effective_extract_url(&self.proxy_api)
        } else {
            String::new()
        };
        self.persist_settings();
        self.set_running("synth", true);
        self.fire_eng = None;
        let num: u32 = self.synth_qty.parse().unwrap_or(1);
        let batch_chunk = self.synth_batch_chunk;
        let allow_batch = batch_chunk == 0 && self.synth_allow_batch;
        let cfg = FireConfig {
            token: self.ibox_token.clone(),
            synthetic_id: sid,
            synthetic_num: num,
            album_ids: self.synth_checked.clone(),
            fire_at,
            workers: 1,
            early_s: 0.8,
            duration_s: 0.0,
            allow_batch,
            batch_chunk,
            ..Default::default()
        };
        let site = self.site.clone();
        let site_tok = self.site_token.clone();
        let ctx2 = ctx.clone();
        let tx = self.async_tx.clone();
        let batch_hint = if batch_chunk == 10 {
            "每次10"
        } else if allow_batch {
            "可批量"
        } else {
            "每次1"
        };
        self.push_log(format!(
            "启动抢合 ID={sid} (活动={activity_id}) 开火={fire_str} · {batch_hint} · 不限时"
        ));
        self.rt.spawn(async move {
            match site.local_consume(&site_tok, "synth").await {
                Ok(q) => {
                    let _ = tx.send(AsyncMsg::QuotaAfterConsume {
                        kind: "synth",
                        q,
                        session: 0,
                    });
                }
                Err(e) => {
                    let _ = tx.send(AsyncMsg::ConsumeFail {
                        kind: "synth",
                        err: e.to_string(),
                        session: 0,
                    });
                    ctx2.request_repaint();
                    return;
                }
            }
            let mut cfg = cfg;
            if use_proxy {
                let _ = tx.send(AsyncMsg::FirePrep(format!(
                    "易代理抽取 {SYNTH_EXTRACT_N} 条…"
                )));
                let alive = extract_alive_for_synth(&proxy_api).await;
                let _ = tx.send(AsyncMsg::FirePrep(format!(
                    "代理就绪 {} | {}",
                    alive.proxies.len(),
                    alive.detail
                )));
                if alive.proxies.is_empty() {
                    let _ = tx.send(AsyncMsg::FirePrep(
                        "无存活代理，改纯本机继续".into(),
                    ));
                }
                cfg.proxies = alive.proxies;
            } else {
                let _ = tx.send(AsyncMsg::FirePrep("未填易代理，纯本机直连".into()));
            }
            cfg.workers = (1 + cfg.proxies.len()).max(1);
            let mode = if cfg.proxies.is_empty() {
                "纯本地"
            } else {
                "本机+易代理"
            };
            let _ = tx.send(AsyncMsg::FirePrep(format!(
                "{mode} · 路数={} · 提前0.8s · 不限时",
                cfg.workers
            )));
            let eng = Arc::new(FireEngine::new(cfg));
            let _ = tx.send(AsyncMsg::EngineReady(eng.clone()));
            ctx2.request_repaint();
            let r = eng.run().await.map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::FireDone(r));
            ctx2.request_repaint();
        });
    }

    fn start_presale(&mut self) {
        if !self.require_vip() || !self.require_ibox() {
            return;
        }
        let Some(item) = self.presale_selected.clone() else {
            self.push_log("请选择发售");
            return;
        };
        if !self.presale_quota.unlimited && self.presale_quota.remaining <= 0 {
            self.push_log("今日抢购次数已用完");
            return;
        }
        let fire_str = self.fire_time_str();
        let fire_at = match parse_fire_time_hms(&fire_str) {
            Some(t) => t as i64,
            None => {
                self.push_log("开火时间无效");
                return;
            }
        };
        let late = chrono::Local::now().timestamp() - fire_at;
        // 对齐 APK：仅极晚（>1h）拒；过点由引擎立即连打
        if late > 3600 {
            self.push_log(format!("开火时间已过 {late}s（>1小时），请改时间"));
            return;
        }
        if late > 1 {
            self.push_log(format!("已过开火点 {late}s · 将立即连打"));
        }
        if self.presale_auto_pay && self.presale_pay_pwd.trim().is_empty() {
            self.push_log("开启自动支付需填写支付密码");
            return;
        }
        let proxy_api = effective_extract_url(&self.proxy_api);
        self.persist_settings();
        self.set_running("presale", true);
        let qty = self.presale_qty.parse().unwrap_or(1);
        let workers = self.presale_workers.clamp(1, 8);
        let auto_pay = self.presale_auto_pay;
        let pay_pwd = if auto_pay {
            self.presale_pay_pwd.clone()
        } else {
            String::new()
        };
        let ibox_token = self.ibox_token.clone();
        let site = self.site.clone();
        let site_tok = self.site_token.clone();
        let on_log = self.make_log_fn("presale");
        let tx = self.async_tx.clone();
        // store eng later after build — use placeholder stop via Option set in prep
        self.presale_eng = None;
        self.push_log("抢购扣次中…");
        self.rt.spawn(async move {
            match site.local_consume(&site_tok, "presale").await {
                Ok(q) => {
                    let _ = tx.send(AsyncMsg::QuotaAfterConsume {
                        kind: "presale",
                        q,
                        session: 0,
                    });
                }
                Err(e) => {
                    let _ = tx.send(AsyncMsg::ConsumeFail {
                        kind: "presale",
                        err: e.to_string(),
                        session: 0,
                    });
                    return;
                }
            }
            let now_sec = chrono::Local::now().timestamp() as f64;
            let prestore_lead = 160.0;
            if fire_at as f64 - now_sec > prestore_lead {
                let wait_sec = ((fire_at as f64 - prestore_lead - now_sec) as u64).max(1);
                let _ = tx.send(AsyncMsg::Log {
                    kind: "presale",
                    msg: format!("等待至预存窗口 {wait_sec}s (极验~3min有效)"),
                    session: 0,
                });
                tokio::time::sleep(std::time::Duration::from_secs(wait_sec)).await;
            }
            let _ = tx.send(AsyncMsg::Log {
                kind: "presale",
                msg: "提取代理…".into(),
                session: 0,
            });
            let alive = match extract_alive_pool(&proxy_api, 50).await {
                Ok(a) => a,
                Err(e) => {
                    let _ = tx.send(AsyncMsg::JobDone {
                        kind: "presale",
                        ok: false,
                        msg: format!("代理失败: {e}"),
                        session: 0,
                    });
                    return;
                }
            };
            let _ = tx.send(AsyncMsg::Log {
                kind: "presale",
                msg: format!("代理 {} 活 | {}", alive.proxies.len(), alive.detail),
                session: 0,
            });
            if alive.proxies.len() < MIN_ALIVE {
                let _ = tx.send(AsyncMsg::JobDone {
                    kind: "presale",
                    ok: false,
                    msg: format!("存活过少({}<{})", alive.proxies.len(), MIN_ALIVE),
                    session: 0,
                });
                return;
            }
            let _ = tx.send(AsyncMsg::Log {
                kind: "presale",
                msg: "预存极验…".into(),
                session: 0,
            });
            let caps = prestored_captchas(&site, &ibox_token, &alive.proxies, on_log.clone()).await;
            if caps.is_empty() {
                let _ = tx.send(AsyncMsg::JobDone {
                    kind: "presale",
                    ok: false,
                    msg: "极验码为 0，放弃".into(),
                    session: 0,
                });
                return;
            }
            let pay_proxy = alive.proxies.first().cloned().unwrap_or_default();
            let cfg = PresaleConfig {
                token: ibox_token,
                sale_id: item.sale_id,
                sale_name: item.name,
                quantity: qty,
                fire_at_epoch_sec: fire_at,
                proxies: alive.proxies.into_iter().take(50).collect(),
                captchas: caps,
                workers,
                auto_pay,
                pay_password: pay_pwd,
                pay_proxy,
                ..Default::default()
            };
            let eng = Arc::new(PresaleEngine::new(cfg, on_log));
            let _ = tx.send(AsyncMsg::PresaleEngReady(eng.clone()));
            let r = eng.run().await;
            let _ = tx.send(AsyncMsg::JobDone {
                kind: "presale",
                ok: r.is_ok(),
                msg: match &r {
                    Ok(n) => format!("成功 {n}"),
                    Err(e) => e.to_string(),
                },
                session: 0,
            });
        });
    }

    fn start_buy(&mut self) {
        if !self.require_vip() || !self.require_ibox() {
            return;
        }
        if self.buy_gid <= 0 {
            self.push_log("请搜索并选择藏品");
            return;
        }
        let price = self.buy_price.parse::<f64>().unwrap_or(0.0);
        if price <= 0.0 {
            self.push_log("请填写目标价");
            return;
        }
        let qty = self.buy_qty.parse::<i32>().unwrap_or(0);
        if qty < 1 {
            self.push_log("请填写数量");
            return;
        }
        if self.buy_auto_pay && self.buy_pay_pwd.trim().is_empty() {
            self.push_log("开启自动支付需填写支付密码");
            return;
        }
        self.persist_settings();
        self.set_running("buy", true);
        let cfg = BuyConfig {
            token: self.ibox_token.clone(),
            group_id: self.buy_gid,
            collection_name: self.buy_cname.clone(),
            target_price: price,
            quantity: qty,
            buy_mode: self.buy_mode.clone(),
            batch_interval_s: self
                .buy_batch_interval
                .parse::<f64>()
                .unwrap_or(6.0)
                .max(1.0),
            proxy: String::new(),
            auto_pay: self.buy_auto_pay,
            pay_password: self.buy_pay_pwd.clone(),
            ..Default::default()
        };
        let on_log = self.make_log_fn("buy");
        let eng = Arc::new(BuyEngine::new(cfg, on_log));
        self.buy_eng = Some(eng.clone());
        let tx = self.async_tx.clone();
        self.push_log("本地捡漏启动（直连）");
        self.rt.spawn(async move {
            let r = eng.run().await;
            let _ = tx.send(AsyncMsg::JobDone {
                kind: "buy",
                ok: r.is_ok(),
                msg: match &r {
                    Ok(n) => format!("成功 {n} 件"),
                    Err(e) => e.to_string(),
                },
                session: 0,
            });
        });
    }

    fn start_sell(&mut self) {
        if !self.require_vip() || !self.require_ibox() {
            return;
        }
        if self.sell_gid <= 0 {
            self.push_log("请选择藏品");
            return;
        }
        let price = self.sell_price.parse::<f64>().unwrap_or(0.0);
        if price <= 0.0 {
            self.push_log("请填写最低接受价");
            return;
        }
        if self.consign_pwd.trim().is_empty() {
            self.push_log("请填写寄售密码");
            return;
        }
        let qty = self.sell_qty.parse::<i32>().unwrap_or(0);
        if qty < 1 {
            self.push_log("请填写数量");
            return;
        }
        let mut fire_at_epoch_sec: i64 = 0;
        if self.sell_timed {
            let fire_str = format!(
                "{:02}:{:02}:{:02}",
                self.sell_fire_h, self.sell_fire_m, self.sell_fire_s
            );
            let fire_at = match parse_fire_time_hms(&fire_str) {
                Some(t) => t,
                None => {
                    self.push_log("开火时间无效");
                    return;
                }
            };
            let late = chrono::Local::now().timestamp() as f64 - fire_at;
            if late > 3600.0 {
                self.push_log(format!("开火时间已过 {late:.0}s（>1小时），请改时间"));
                return;
            }
            if late > 1.0 {
                self.push_log(format!("已过开火点 {late:.0}s · 将立即连打"));
            }
            fire_at_epoch_sec = fire_at as i64;
        }
        self.persist_settings();
        self.set_running("sell", true);
        let cfg = SellConfig {
            token: self.ibox_token.clone(),
            group_id: self.sell_gid,
            collection_name: self.sell_cname.clone(),
            target_price: price,
            quantity: qty,
            consign_password: self.consign_pwd.clone(),
            proxy: String::new(),
            fire_at_epoch_sec,
            ..Default::default()
        };
        let on_log = self.make_log_fn("sell");
        let eng = Arc::new(SellEngine::new(cfg, on_log));
        self.sell_eng = Some(eng.clone());
        let tx = self.async_tx.clone();
        self.push_log("本地卖求购启动（直连）");
        self.rt.spawn(async move {
            let r = eng.run().await;
            let _ = tx.send(AsyncMsg::JobDone {
                kind: "sell",
                ok: r.is_ok(),
                msg: match &r {
                    Ok(n) => format!("成功 {n}"),
                    Err(e) => e.to_string(),
                },
                session: 0,
            });
        });
    }

    fn start_batch(&mut self) {
        if !self.require_vip() || !self.require_ibox() {
            return;
        }
        if self.batch_gid <= 0 {
            self.push_log("请选择藏品");
            return;
        }
        if self.batch_action == "list" {
            if self.batch_price.parse::<f64>().unwrap_or(0.0) <= 0.0 {
                self.push_log("请填写上架价");
                return;
            }
            if self.consign_pwd.trim().is_empty() {
                self.push_log("请填写寄售密码");
                return;
            }
        }
        self.persist_settings();
        self.set_running("batch", true);
        let cfg = BatchConfig {
            token: self.ibox_token.clone(),
            group_id: self.batch_gid,
            collection_name: self.batch_cname.clone(),
            action: self.batch_action.clone(),
            price: self.batch_price.parse().unwrap_or(0.0),
            consign_password: self.consign_pwd.clone(),
            quantity: self.batch_qty.parse().unwrap_or(0),
            safe_mode: self.batch_safe,
            proxy: String::new(),
            ..Default::default()
        };
        let on_log = self.make_log_fn("batch");
        let eng = Arc::new(BatchEngine::new(cfg, on_log));
        self.batch_eng = Some(eng.clone());
        let tx = self.async_tx.clone();
        self.push_log(if self.batch_action == "unlist" {
            "本地下架启动（直连）"
        } else {
            "本地上架启动（直连）"
        });
        self.rt.spawn(async move {
            let r = eng.run().await;
            let _ = tx.send(AsyncMsg::JobDone {
                kind: "batch",
                ok: r.is_ok(),
                msg: match &r {
                    Ok(n) => format!("成功 {n}"),
                    Err(e) => e.to_string(),
                },
                session: 0,
            });
        });
    }

    fn spawn_prec_orders(&mut self, page: i32) {
        if !self.require_ibox() || self.prec_gid <= 0 {
            return;
        }
        self.prec_busy = true;
        let token = self.ibox_token.clone();
        let gid = self.prec_gid;
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = PrecisionBrowse::purchase_orders(&token, gid, page)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::PrecOrders(r));
        });
    }

    fn spawn_prec_uuid(&mut self) {
        if !self.require_ibox() || self.prec_gid <= 0 {
            return;
        }
        let uuid = self.prec_uuid.trim().to_string();
        if uuid.is_empty() {
            self.push_log_for("precision", "请填写 orderUuid");
            return;
        }
        self.prec_busy = true;
        let token = self.ibox_token.clone();
        let gid = self.prec_gid;
        let tx = self.async_tx.clone();
        self.push_log_for("precision", "按 UUID 搜索中…");
        self.rt.spawn(async move {
            let r = PrecisionBrowse::find_by_uuid(&token, gid, &uuid)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::PrecUuid(r));
        });
    }

    fn spawn_prec_holdings(&mut self) {
        if !self.require_ibox() || self.prec_gid <= 0 {
            return;
        }
        self.prec_busy = true;
        let token = self.ibox_token.clone();
        let gid = self.prec_gid;
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = PrecisionBrowse::holdings(&token, gid)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::PrecHoldings(r));
        });
    }

    fn start_precision_sell(&mut self) {
        if !self.require_vip() || !self.require_ibox() {
            return;
        }
        let Some(order) = self.prec_selected.clone() else {
            self.push_log_for("precision", "请选择求购单");
            return;
        };
        if self.prec_holding_id <= 0 {
            self.push_log_for("precision", "请选择持仓");
            return;
        }
        if self.consign_pwd.trim().is_empty() {
            self.push_log_for("precision", "请填写寄售密码");
            return;
        }
        self.set_running("precision", true);
        self.prec_busy = true;
        let token = self.ibox_token.clone();
        let holding_id = self.prec_holding_id;
        let pwd = self.consign_pwd.clone();
        let tx = self.async_tx.clone();
        self.push_log_for("precision", "精准卖出中…");
        self.rt.spawn(async move {
            let r = PrecisionBrowse::sell(
                &token,
                order.id,
                order.order_relation_id,
                holding_id,
                &pwd,
            )
            .await
            .map_err(|e| e.to_string());
            let mapped = match r {
                Ok((true, msg)) => Ok(msg),
                Ok((false, msg)) => Err(msg),
                Err(e) => Err(e),
            };
            let _ = tx.send(AsyncMsg::PrecSold(mapped));
        });
    }

    fn spawn_sweep_markers(&mut self, reset: bool) {
        if !self.require_ibox() || self.sweep_marker_gid <= 0 {
            return;
        }
        if reset {
            self.sweep_marker_orders.clear();
            self.sweep_sort_values.clear();
            self.sweep_marker_has_more = false;
        }
        let token = self.ibox_token.clone();
        let gid = self.sweep_marker_gid;
        let sv = self.sweep_sort_values.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = SweepBrowse::marker_orders(&token, gid, &sv, 20, "")
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::SweepMarkers(r));
        });
    }

    fn spawn_resolve_sweep_seller(&mut self, dc_id: i64, order: &SweepMarkerOrder) {
        if !self.require_ibox() {
            return;
        }
        let token = self.ibox_token.clone();
        let marker_gid = self.sweep_marker_gid;
        let order_id = order.order_id.clone();
        let tx = self.async_tx.clone();
        self.push_log_for("sweep", "解析卖家…");
        self.rt.spawn(async move {
            let r = SweepBrowse::resolve_seller(&token, dc_id, "")
                .await
                .map(|mut s| {
                    s.marker_order_id = order_id;
                    s.marker_gid = marker_gid;
                    s.digital_collection_id = dc_id;
                    s
                })
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::SweepSellerResolved(r));
        });
    }

    fn confirm_sweep_seller(&mut self) {
        let Some(seller) = self.sweep_seller_pending.take() else {
            return;
        };
        self.sweep_seller = Some(seller.clone());
        self.sweep_wh_groups.clear();
        self.sweep_wh_items.clear();
        self.sweep_wh_gid = 0;
        self.sweep_wh_cname.clear();
        self.sweep_selected.clear();
        self.spawn_sweep_groups(&seller.sso);
    }

    fn cancel_sweep_seller_pending(&mut self) {
        self.sweep_seller_pending = None;
    }

    fn spawn_sweep_groups(&mut self, seller_sso: &str) {
        let token = self.ibox_token.clone();
        let sso = seller_sso.to_string();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = SweepBrowse::warehouse_groups(&token, &sso, "")
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::SweepGroups(r));
        });
    }

    fn spawn_sweep_items(&mut self) {
        let Some(seller) = self.sweep_seller.clone() else {
            return;
        };
        if self.sweep_wh_gid <= 0 {
            return;
        }
        let token = self.ibox_token.clone();
        let gid = self.sweep_wh_gid;
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = SweepBrowse::warehouse_items(&token, &seller.sso, gid, 1, 50, "")
                .await
                .map(|(items, _)| items)
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::SweepItems(r));
        });
    }

    fn auto_select_sweep_items(&mut self) {
        let max_p = self.sweep_max_price.parse::<f64>().unwrap_or(0.0);
        let qty = self.sweep_qty.parse::<i32>().unwrap_or(1).max(1) as usize;
        self.sweep_selected.clear();
        if max_p <= 0.0 {
            return;
        }
        for it in &self.sweep_wh_items {
            if self.sweep_selected.len() >= qty {
                break;
            }
            if it.has_price() && it.price <= max_p {
                self.sweep_selected.insert(it.digital_collection_id);
            }
        }
    }

    fn start_sweep(&mut self) {
        if !self.require_vip() || !self.require_ibox() {
            return;
        }
        let Some(seller) = self.sweep_seller.clone() else {
            self.push_log_for("sweep", "请先锁定卖家");
            return;
        };
        let max_price = self.sweep_max_price.parse::<f64>().unwrap_or(0.0);
        if max_price <= 0.0 {
            self.push_log_for("sweep", "请填写最高接受价");
            return;
        }
        let qty = self.sweep_qty.parse::<i32>().unwrap_or(0);
        if qty < 1 {
            self.push_log_for("sweep", "请填写数量");
            return;
        }
        if self.sweep_selected.is_empty() {
            self.push_log_for("sweep", "请勾选目标藏品");
            return;
        }
        if self.sweep_auto_pay && self.sweep_pay_pwd.trim().is_empty() {
            self.push_log_for("sweep", "开启自动支付需填写支付密码");
            return;
        }
        let selected: Vec<SweepSelectedItem> = self
            .sweep_wh_items
            .iter()
            .filter(|it| self.sweep_selected.contains(&it.digital_collection_id))
            .take(qty as usize)
            .map(|it| SweepSelectedItem {
                digital_collection_id: it.digital_collection_id,
                token_id: it.token_id.clone(),
                price: it.price,
                group_id: it.group_id,
            })
            .collect();
        if selected.is_empty() {
            self.push_log_for("sweep", "勾选项无效");
            return;
        }
        self.set_running("sweep", true);
        let cfg = SweepConfig {
            token: self.ibox_token.clone(),
            seller_sso: seller.sso,
            seller_name: seller.name,
            marker_gid: self.sweep_marker_gid,
            group_id: self.sweep_wh_gid,
            collection_name: self.sweep_wh_cname.clone(),
            max_price,
            quantity: qty,
            selected,
            auto_pay: self.sweep_auto_pay,
            pay_password: self.sweep_pay_pwd.clone(),
            proxy: String::new(),
        };
        let on_log = self.make_log_fn("sweep");
        let eng = Arc::new(SweepEngine::new(cfg, on_log));
        self.sweep_eng = Some(eng.clone());
        let tx = self.async_tx.clone();
        self.push_log_for("sweep", "本地点对点启动（直连）");
        self.rt.spawn(async move {
            let r = eng.run().await;
            let _ = tx.send(AsyncMsg::JobDone {
                kind: "sweep",
                ok: r.is_ok(),
                msg: match &r {
                    Ok(n) => format!("成功 {n} 件"),
                    Err(e) => e.to_string(),
                },
                session: 0,
            });
        });
    }

    fn start_query(&mut self) {
        if !self.require_vip() || !self.require_ibox() {
            return;
        }
        if self.query_gid <= 0 {
            self.push_log_for("query", "请选择藏品");
            return;
        }
        let depth = self.query_depth.parse::<i32>().unwrap_or(100).clamp(20, 20_000);
        self.query_busy = true;
        self.query_result = None;
        self.set_running("query", true);
        let cfg = QueryConfig {
            token: self.ibox_token.clone(),
            group_id: self.query_gid,
            collection_name: self.query_cname.clone(),
            kind: self.query_kind.clone(),
            depth,
        };
        let on_log = self.make_log_fn("query");
        let eng = Arc::new(QueryEngine::new(cfg, on_log));
        self.query_eng = Some(eng.clone());
        let tx = self.async_tx.clone();
        self.push_log_for("query", "开始查询…");
        self.rt.spawn(async move {
            let r = eng.run().await.map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::QueryDone(r));
        });
    }

    fn ensure_holdings_loaded(&mut self) {
        if !self.ibox_logged_in {
            return;
        }
        if self.holdings_loaded_once || self.holdings_loading {
            return;
        }
        self.spawn_holdings(true, false);
    }

    fn ensure_pacang_sub_loaded(&mut self) {
        match self.pacang_sub {
            PacangSub::Platform => {
                if !self.pt_view_album {
                    self.spawn_platform_trades(false, false);
                }
            }
            PacangSub::Activity => self.spawn_activity_market(false, false),
            PacangSub::Paper => self.spawn_paper_refresh(),
            PacangSub::Holdings => self.ensure_holdings_loaded(),
        }
    }

    fn spawn_activity_market(&mut self, force: bool, more: bool) {
        if !self.ibox_logged_in {
            self.am_error = "请先登录 iBox".into();
            return;
        }
        if more {
            if !self.am_has_more || self.am_loading || self.am_loading_more {
                return;
            }
        } else if !force && (self.am_loaded_once || self.am_loading) {
            return;
        }
        let page_no = if more { self.am_page + 1 } else { 1 };
        self.am_loading = !more;
        self.am_loading_more = more;
        if !more {
            self.am_error.clear();
        }
        let need_segs = self.am_segments.is_empty();
        let site = self.site.clone();
        let token = self.ibox_token.clone();
        let seg = self.am_seg_id;
        let kw = self.am_keyword.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let segments = if need_segs {
                let client = match ibox_fire::ibox_client::IboxClient::new(
                    &token,
                    None,
                    8_000,
                    20_000,
                    ibox_fire::ibox_client::DeviceIdMode::StableMd5,
                ) {
                    Ok(c) => c,
                    Err(e) => {
                        let _ = tx.send(AsyncMsg::ActivityMarket {
                            more,
                            result: Err(e.to_string()),
                            segments: None,
                        });
                        return;
                    }
                };
                Some(load_segments(&client).await.map_err(|e| e.to_string()))
            } else {
                None
            };
            let result = site
                .ibox_market(&token, page_no, 20, seg, &kw)
                .await
                .map(|p| {
                    if !p.message.is_empty() && p.items.is_empty() {
                        Err(p.message)
                    } else {
                        Ok((p.items, p.has_more))
                    }
                })
                .unwrap_or_else(|e| Err(e.to_string()));
            let _ = tx.send(AsyncMsg::ActivityMarket {
                more,
                result,
                segments,
            });
        });
    }

    fn spawn_paper_refresh(&mut self) {
        if self.site_token.trim().is_empty() {
            self.paper_tip = "请先登录网站会员".into();
            self.paper_wallet = None;
            return;
        }
        self.paper_loading = true;
        let site = self.site.clone();
        let tok = self.site_token.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let w = site
                .paper_wallet(&tok, "")
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::PaperWallet(w));
            let trades = site
                .paper_trades(&tok, 1, 40)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::PaperTrades(trades));
            let board = site
                .paper_leaderboard(&tok, "", 30)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::PaperBoard(board));
        });
    }

    fn spawn_paper_open(&mut self) {
        if self.paper_busy {
            return;
        }
        let name = if self.paper_name_draft.trim().is_empty() {
            self.site_user.clone()
        } else {
            self.paper_name_draft.trim().to_string()
        };
        self.paper_busy = true;
        let site = self.site.clone();
        let tok = self.site_token.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site
                .paper_open(&tok, &name)
                .await
                .map(|_| "模拟仓已开启".to_string())
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::PaperAction(r));
        });
    }

    fn spawn_paper_trade(&mut self, side: &'static str) {
        if self.paper_busy {
            return;
        }
        let Some(sel) = self.paper_selected.clone() else {
            self.paper_tip = "请先选中要交易的藏品".into();
            return;
        };
        let qty = self.paper_buy_qty.parse::<i32>().unwrap_or(0);
        if qty < 1 {
            self.paper_tip = "数量至少为 1".into();
            return;
        }
        self.paper_busy = true;
        let site = self.site.clone();
        let tok = self.site_token.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site
                .paper_trade(
                    &tok,
                    side,
                    sel.id,
                    qty,
                    &sel.name,
                    &sel.cover,
                    sel.floor_price,
                )
                .await
                .map(|_| {
                    format!(
                        "{}成功 · {} ×{}",
                        if side == "sell" { "卖出" } else { "买入" },
                        sel.name,
                        qty
                    )
                })
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::PaperAction(r));
        });
    }

    fn spawn_paper_search(&mut self) {
        let kw = self.paper_buy_kw.trim().to_string();
        if kw.is_empty() || !self.ibox_logged_in {
            self.paper_tip = if !self.ibox_logged_in {
                "买入选品需登录 iBox".into()
            } else {
                "输入藏品名搜索".into()
            };
            return;
        }
        self.paper_busy = true;
        let site = self.site.clone();
        let token = self.ibox_token.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site
                .ibox_market(&token, 1, 20, -1, &kw)
                .await
                .map(|p| {
                    if !p.message.is_empty() && p.items.is_empty() {
                        Err(p.message)
                    } else {
                        Ok(p.items)
                    }
                })
                .unwrap_or_else(|e| Err(e.to_string()));
            let _ = tx.send(AsyncMsg::PaperBuyHits(r));
        });
    }

    fn spawn_platform_trades(&mut self, force: bool, more: bool) {
        if more {
            if !self.pt_has_more || self.pt_loading || self.pt_loading_more {
                return;
            }
        } else if !force && (self.pt_loaded_once || self.pt_loading) {
            return;
        }
        let page_no = if more { self.pt_page + 1 } else { 1 };
        self.pt_loading = !more;
        self.pt_loading_more = more;
        if !more {
            self.pt_error.clear();
        }
        let site = self.site.clone();
        let tok = self.site_token.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let result = site
                .platform_trades(&tok, page_no, 20)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::PlatformTrades { more, result });
        });
    }

    fn open_album_trades(&mut self, row: &PlatformTradeRow) {
        if row.album_id.trim().is_empty() {
            return;
        }
        self.pt_view_album = true;
        self.pt_album_id = row.album_id.clone();
        self.pt_album_name = row.album_name.clone();
        self.pt_album_cover = row.image_url.clone();
        self.pt_album_records.clear();
        self.pt_album_page = 0;
        self.pt_album_has_more = false;
        self.pt_album_error.clear();
        self.spawn_album_trades(false);
    }

    fn spawn_album_trades(&mut self, more: bool) {
        if self.pt_album_id.trim().is_empty() {
            return;
        }
        if more {
            if !self.pt_album_has_more || self.pt_album_loading || self.pt_album_loading_more {
                return;
            }
        } else if self.pt_album_loading {
            return;
        }
        let page_no = if more { self.pt_album_page + 1 } else { 1 };
        self.pt_album_loading = !more;
        self.pt_album_loading_more = more;
        if !more {
            self.pt_album_error.clear();
        }
        let site = self.site.clone();
        let tok = self.site_token.clone();
        let album_id = self.pt_album_id.clone();
        let name = self.pt_album_name.clone();
        let cover = self.pt_album_cover.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let result = site
                .album_trades(&tok, &album_id, page_no, 20, &name, &cover)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::AlbumTrades { more, result });
        });
    }

    fn spawn_holdings(&mut self, force: bool, more: bool) {
        if !self.ibox_logged_in {
            self.holdings_error = "请先登录 iBox".into();
            return;
        }
        if more {
            if !self.holdings_has_more || self.holdings_loading || self.holdings_loading_more {
                return;
            }
        } else if !force && (self.holdings_loaded_once || self.holdings_loading) {
            return;
        }
        let page_no = if more { self.holdings_page + 1 } else { 1 };
        let token = self.ibox_token.clone();
        let keyword = self.holdings_keyword.clone();
        self.holdings_loading = !more;
        self.holdings_loading_more = more;
        if !more {
            self.holdings_error.clear();
        }
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let result = HoldingsBrowse::page(&token, page_no, &keyword)
                .await
                .map_err(|e| e.to_string());
            let _ = tx.send(AsyncMsg::HoldingsPage { more, result });
        });
    }

    fn spawn_holdings_pricing(&mut self, only_missing: bool) {
        if !self.ibox_logged_in || self.holdings_items.is_empty() {
            return;
        }
        self.holdings_price_stop
            .store(true, std::sync::atomic::Ordering::SeqCst);
        let stop = Arc::new(std::sync::atomic::AtomicBool::new(false));
        self.holdings_price_stop = stop.clone();
        let token = self.ibox_token.clone();
        let prev = if self.holdings_prev_market_value > 0.0 {
            self.holdings_prev_market_value
        } else {
            0.0
        };
        let groups: Vec<HoldingGroup> = if only_missing {
            self.holdings_items
                .iter()
                .filter(|g| {
                    self.holdings_quotes
                        .get(&g.id)
                        .and_then(|q| q.unit)
                        .is_none()
                })
                .cloned()
                .collect()
        } else {
            self.holdings_items.clone()
        };
        if groups.is_empty() {
            return;
        }
        if !only_missing {
            self.holdings_quotes.clear();
        }
        self.holdings_pricing = true;
        self.holdings_priced = if only_missing {
            self.holdings_quotes.len()
        } else {
            0
        };
        self.holdings_price_total = self.holdings_items.len();
        let items_snapshot = self.holdings_items.clone();
        let mut base_quotes = self.holdings_quotes.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let priced = HoldingsBrowse::price_groups(&token, groups, 5, stop, |done, total, q| {
                base_quotes.insert(q.gid, q.clone());
                let mv: f64 = items_snapshot
                    .iter()
                    .map(|g| {
                        base_quotes
                            .get(&g.id)
                            .and_then(|x| x.unit)
                            .unwrap_or(0.0)
                            * g.hold_num as f64
                    })
                    .sum();
                let _ = tx.send(AsyncMsg::HoldingsQuote {
                    done,
                    total,
                    quote: q,
                    market_value: mv,
                });
            })
            .await;
            for (k, v) in priced {
                base_quotes.insert(k, v);
            }
            let mv: f64 = items_snapshot
                .iter()
                .map(|g| {
                    base_quotes
                        .get(&g.id)
                        .and_then(|x| x.unit)
                        .unwrap_or(0.0)
                        * g.hold_num as f64
                })
                .sum();
            let change = if prev > 0.0 { Some(mv - prev) } else { None };
            let change_pct = change.map(|c| c / prev * 100.0);
            let _ = tx.send(AsyncMsg::HoldingsPricingDone {
                quotes: base_quotes,
                market_value: mv,
                change,
                change_pct,
            });
        });
    }

    fn spawn_check_app_update(&mut self, silent: bool) {
        if !silent {
            self.app_update_msg = "正在检查更新…".into();
        }
        let site = self.site.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = site
                .fetch_windows_version()
                .await
                .map(|opt| {
                    opt.map(|v| {
                        (
                            v.version_code,
                            v.version_name,
                            v.exe_url,
                            v.notes,
                            v.force,
                        )
                    })
                })
                .map_err(|e| e.to_string());
            // silent failures: still deliver; UI only opens dialog when newer
            let _ = tx.send(AsyncMsg::AppUpdate(r));
        });
    }

    // ── UI pieces ──

    fn ui_site_login(&mut self, ui: &mut egui::Ui) {
        let full = ui.available_size();
        ui.allocate_ui_with_layout(full, egui::Layout::top_down(egui::Align::Center), |ui| {
            ui.add_space((full.y * 0.12).clamp(32.0, 96.0));
            ui.label(
                egui::RichText::new("iBox科技")
                    .size(30.0)
                    .strong()
                    .color(theme::TEXT),
            );
            ui.add_space(6.0);
            ui.label(
                egui::RichText::new("本地科技客户端")
                    .size(14.0)
                    .color(theme::MUTED),
            );
            ui.add_space(28.0);

            let card_w = (full.x - 48.0).clamp(320.0, 420.0);
            ui.set_max_width(card_w);
            theme::soft_card().show(ui, |ui| {
                ui.set_width(card_w - 56.0);
                ui.label(
                    egui::RichText::new("登录网站会员")
                        .size(18.0)
                        .strong()
                        .color(theme::TEXT),
                );
                ui.add_space(4.0);
                ui.label(
                    egui::RichText::new("额度与网页共用 · 支持 Ctrl+V 粘贴")
                        .size(12.5)
                        .color(theme::MUTED),
                );
                ui.add_space(20.0);

                theme::field_label(ui, "账号");
                let user_r =
                    theme::text_input(ui, &mut self.site_user_input, "用户名 / 手机号", false);
                if !self.site_login_focus_done {
                    user_r.request_focus();
                    self.site_login_focus_done = true;
                }
                ui.add_space(14.0);
                theme::field_label(ui, "密码");
                let pass_r = theme::text_input(ui, &mut self.site_pass_input, "请输入密码", true);

                if !self.site_login_err.is_empty() {
                    ui.add_space(10.0);
                    ui.label(
                        egui::RichText::new(&self.site_login_err)
                            .color(theme::RED)
                            .size(13.0),
                    );
                }
                ui.add_space(20.0);
                let enter = ui.input(|i| i.key_pressed(egui::Key::Enter))
                    && (user_r.has_focus() || pass_r.has_focus() || user_r.lost_focus() || pass_r.lost_focus());
                if theme::primary_button(
                    ui,
                    if self.site_login_loading {
                        "登录中…"
                    } else {
                        "登 录"
                    },
                    !self.site_login_loading,
                )
                .clicked()
                    || (enter && !self.site_login_loading)
                {
                    self.spawn_site_login();
                }
            });
        });
    }

    fn ui_ibox_login_card(&mut self, ui: &mut egui::Ui) {
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "登录 iBox（开火账号）");
            ui.add_space(6.0);
            theme::hint(ui, "先选验证方式再获取短信；请用本页发出的验证码登录。");
            ui.add_space(6.0);
            ui.horizontal(|ui| {
                if theme::mode_chip(ui, "本地验证", self.sms_captcha_mode == "local").clicked() {
                    self.sms_captcha_mode = "local".into();
                    self.sms_sent = false;
                    self.persist_settings();
                }
                if theme::mode_chip(ui, "自动发送验证", self.sms_captcha_mode == "auto").clicked() {
                    self.sms_captcha_mode = "auto".into();
                    self.sms_sent = false;
                    self.persist_settings();
                }
            });
            ui.add_space(4.0);
            theme::hint(
                ui,
                if self.sms_captcha_mode == "auto" {
                    "收不到短信时用：服务端自动过验证后发码"
                } else {
                    "本机弹出极验，通过后再发短信（PC 请用自动发送）"
                },
            );
            ui.add_space(8.0);
            theme::field_label(ui, "手机号");
            theme::text_input(ui, &mut self.phone, "11 位手机号", false);
            ui.add_space(10.0);
            theme::field_label(ui, "验证码");
            theme::text_input(ui, &mut self.code, "短信验证码", false);
            ui.add_space(12.0);
            if theme::secondary_button(
                ui,
                if self.sms_loading {
                    if self.sms_captcha_mode == "auto" {
                        "自动发送中…"
                    } else {
                        "请完成本地验证…"
                    }
                } else {
                    "获取验证码"
                },
                !self.sms_loading,
            )
            .clicked()
            {
                self.spawn_sms();
            }
            if self.sms_sent {
                ui.add_space(4.0);
                ui.label(
                    egui::RichText::new(if self.sms_captcha_mode == "auto" {
                        "验证码已发送（自动）"
                    } else {
                        "验证码已发送"
                    })
                    .color(theme::GREEN)
                    .size(12.5),
                );
            }
            if !self.login_err.is_empty() {
                ui.label(
                    egui::RichText::new(&self.login_err)
                        .color(theme::RED)
                        .size(12.5),
                );
            }
            ui.add_space(10.0);
            if theme::primary_button(
                ui,
                if self.login_loading {
                    "登录中…"
                } else {
                    "登录 iBox"
                },
                !self.login_loading,
            )
            .clicked()
            {
                self.spawn_ibox_login();
            }
            ui.add_space(8.0);
            if theme::secondary_button(
                ui,
                if self.show_token_login {
                    "收起 Token"
                } else {
                    "Token 登录"
                },
                true,
            )
            .clicked()
            {
                self.show_token_login = !self.show_token_login;
            }
            if self.show_token_login {
                ui.add_space(10.0);
                theme::field_label(ui, "JWT Token");
                theme::text_input(ui, &mut self.token_input, "粘贴 JWT", false);
                ui.add_space(8.0);
                if theme::secondary_button(ui, "验证 Token", !self.login_loading).clicked() {
                    self.spawn_token_login();
                }
            }
        });
    }

    fn select_tab(&mut self, t: ModeTab) {
        self.tab = t;
        if t == ModeTab::Holdings {
            self.ensure_pacang_sub_loaded();
        }
        if t == ModeTab::QueryPurchase {
            self.query_kind = "purchase".into();
            self.query_result = None;
        }
        if t == ModeTab::QueryConsignment {
            self.query_kind = "consignment".into();
            self.query_result = None;
        }
        if t == ModeTab::SegSnipe {
            self.ensure_seg_segments_loaded();
        }
    }

    fn stop_all_engines(&mut self) {
        let kinds: Vec<&'static str> = self.running_kinds.iter().copied().collect();
        for k in kinds {
            self.stop_kind(k);
        }
    }

    fn engine_status_label(&self) -> (&'static str, theme::ChipKind) {
        if self.running_kinds.is_empty() {
            ("空闲", theme::ChipKind::Idle)
        } else {
            ("运行中", theme::ChipKind::Ok)
        }
    }

    fn ui_status_bar(&mut self, ui: &mut egui::Ui) {
        ui.horizontal_centered(|ui| {
            ui.label(
                egui::RichText::new("iBox科技")
                    .size(14.0)
                    .strong()
                    .color(theme::TEXT),
            );
            ui.add_space(12.0);
            let acct = if self.ibox_logged_in {
                format!("UID {}", self.uid)
            } else {
                "未登录 iBox".into()
            };
            ui.label(
                egui::RichText::new(acct)
                    .size(12.0)
                    .color(theme::TEXT_SECONDARY),
            );
            ui.label(egui::RichText::new("·").color(theme::MUTED));
            let vip = if self.is_admin || self.is_vip {
                if self.is_year_vip || self.is_admin {
                    "VIP·年卡"
                } else if self.is_month_vip {
                    "VIP·月卡"
                } else {
                    "VIP"
                }
            } else {
                "非VIP"
            };
            ui.label(
                egui::RichText::new(vip)
                    .size(12.0)
                    .color(theme::TEXT_SECONDARY),
            );
            ui.label(egui::RichText::new("·").color(theme::MUTED));
            ui.label(
                egui::RichText::new(self.tab.label())
                    .size(12.0)
                    .color(theme::MUTED),
            );
            ui.add_space(8.0);
            let (st, kind) = self.engine_status_label();
            theme::state_chip(ui, st, kind);
            if !self.running_kinds.is_empty() {
                ui.label(
                    egui::RichText::new(format!("{} 路", self.running_kinds.len()))
                        .size(11.5)
                        .color(theme::MUTED),
                );
            }

            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                let stop = ui.add(
                    egui::Button::new(
                        egui::RichText::new("急停")
                            .size(12.5)
                            .strong()
                            .color(egui::Color32::WHITE),
                    )
                    .fill(theme::RED)
                    .rounding(egui::Rounding::same(8.0))
                    .min_size(egui::vec2(64.0, 28.0)),
                );
                if stop.clicked() {
                    self.stop_all_engines();
                }
                ui.add_space(6.0);
                let log_lbl = if self.show_log { "收起日志" } else { "日志" };
                if theme::secondary_button(ui, log_lbl, true).clicked() {
                    self.show_log = !self.show_log;
                }
                ui.add_space(4.0);
                let nav_lbl = if self.nav_collapsed { "展开" } else { "收起" };
                if theme::secondary_button(ui, nav_lbl, true).clicked() {
                    self.nav_collapsed = !self.nav_collapsed;
                }
            });
        });
    }

    fn ui_nav(&mut self, ui: &mut egui::Ui) {
        let collapsed = self.nav_collapsed;
        ui.vertical(|ui| {
            if !collapsed {
                ui.label(
                    egui::RichText::new(format!("v{APP_VERSION_NAME}"))
                        .size(11.0)
                        .color(theme::MUTED),
                );
                ui.add_space(4.0);
            }
            egui::ScrollArea::vertical()
                .id_salt("nav_scroll")
                .auto_shrink([false; 2])
                .show(ui, |ui| {
                    for g in NavGroup::all() {
                        if !collapsed {
                            ui.add_space(8.0);
                            ui.label(
                                egui::RichText::new(g.label())
                                    .size(11.0)
                                    .strong()
                                    .color(theme::MUTED),
                            );
                            ui.add_space(2.0);
                        } else {
                            ui.add_space(6.0);
                        }
                        for t in ModeTab::group_tabs(*g) {
                            let selected = self.tab == *t;
                            if theme::nav_item(ui, t.label(), selected, collapsed).clicked() {
                                self.select_tab(*t);
                            }
                        }
                    }
                });
        });
    }

    fn ui_running_banner(&mut self, ui: &mut egui::Ui) {
        let kind = self.tab.kind();
        let Some(k) = kind else { return };
        if !self.is_running(k) {
            return;
        }
        egui::Frame::none()
            .fill(egui::Color32::from_rgb(254, 226, 226))
            .inner_margin(egui::Margin::symmetric(12.0, 8.0))
            .show(ui, |ui| {
                ui.horizontal(|ui| {
                    ui.label(
                        egui::RichText::new(format!("{}进行中（本地）", self.tab.label()))
                            .color(theme::RED)
                            .strong()
                            .size(13.0),
                    );
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if ui
                            .button(egui::RichText::new("停止").color(theme::RED))
                            .clicked()
                        {
                            self.stop_kind(k);
                        }
                    });
                });
            });
    }

    fn ui_logs_panel(&mut self, ui: &mut egui::Ui) {
        let kind = self.current_log_kind();
        let title = self.tab.label();
        let n = self.logs_ref(kind).len();
        theme::card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.label(
                    egui::RichText::new(format!("{title} · 运行日志（{n}）"))
                        .size(14.0)
                        .strong(),
                );
                ui.label(
                    egui::RichText::new("各模块独立，不串台")
                        .size(11.0)
                        .color(theme::MUTED),
                );
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if ui
                        .add(egui::Button::new("清空").min_size(egui::vec2(56.0, 28.0)))
                        .clicked()
                    {
                        self.clear_logs();
                    }
                    if ui
                        .add(egui::Button::new("复制").min_size(egui::vec2(56.0, 28.0)))
                        .clicked()
                    {
                        let text: String = self
                            .logs_ref(kind)
                            .iter()
                            .rev()
                            .cloned()
                            .collect::<Vec<_>>()
                            .join("\n");
                        ui.ctx().copy_text(text);
                        self.push_log("日志已复制");
                    }
                });
            });
            ui.add_space(4.0);
            egui::ScrollArea::vertical()
                .id_salt(format!("mode_logs_{kind}"))
                .max_height(168.0)
                .auto_shrink([false; 2])
                .stick_to_bottom(false)
                .show(ui, |ui| {
                    ui.set_min_width(ui.available_width());
                    let lines = self.logs_ref(kind);
                    if lines.is_empty() {
                        ui.label(
                            egui::RichText::new(format!(
                                "暂无{title}日志 · 点击开始后这里会显示进度"
                            ))
                            .size(12.0)
                            .color(theme::MUTED),
                        );
                    }
                    for line in lines.iter().take(200) {
                        let color = if line.contains("失败")
                            || line.contains("错误")
                            || line.contains("放弃")
                            || line.contains("限流")
                        {
                            theme::RED
                        } else if line.contains("成功") || line.contains("扣次成功") {
                            theme::GREEN
                        } else if line.contains("繁忙") || line.contains("等待") {
                            theme::WARN
                        } else {
                            theme::TEXT
                        };
                        ui.add(
                            egui::Label::new(
                                egui::RichText::new(line)
                                    .size(12.0)
                                    .color(color)
                                    .family(egui::FontFamily::Monospace),
                            )
                            .selectable(true)
                            .wrap(),
                        );
                    }
                });
        });
    }

    fn ui_fire_time(&mut self, ui: &mut egui::Ui) {
        ui.label(
            egui::RichText::new("开火时间")
                .size(12.0)
                .color(theme::MUTED),
        );
        ui.horizontal(|ui| {
            ui.add(
                egui::DragValue::new(&mut self.fire_h)
                    .range(0..=23)
                    .prefix("时 ")
                    .custom_formatter(|n, _| format!("{:02}", n as u32)),
            );
            ui.add(
                egui::DragValue::new(&mut self.fire_m)
                    .range(0..=59)
                    .prefix("分 ")
                    .custom_formatter(|n, _| format!("{:02}", n as u32)),
            );
            ui.add(
                egui::DragValue::new(&mut self.fire_s)
                    .range(0..=59)
                    .prefix("秒 ")
                    .custom_formatter(|n, _| format!("{:02}", n as u32)),
            );
            ui.label(
                egui::RichText::new(self.fire_time_str())
                    .size(18.0)
                    .strong()
                    .color(theme::BLUE)
                    .family(egui::FontFamily::Monospace),
            );
        });
    }

    fn ui_coll_search(&mut self, ui: &mut egui::Ui, target: &'static str) {
        self.coll_target = target;
        ui.horizontal(|ui| {
            let w = ui.available_width();
            ui.allocate_ui_with_layout(
                egui::vec2(w - 80.0, theme::input_height()),
                egui::Layout::left_to_right(egui::Align::Center),
                |ui| {
                    theme::text_input(ui, &mut self.coll_search, "搜索藏品名称", false);
                },
            );
            if theme::blue_button(ui, "搜索").clicked() {
                self.spawn_coll_search();
            }
        });
        if !self.coll_hits.is_empty() {
            egui::ScrollArea::vertical()
                .id_salt(format!("coll_{target}"))
                .max_height(220.0)
                .show(ui, |ui| {
                    let hits = self.coll_hits.clone();
                    for h in hits {
                        if ui
                            .selectable_label(false, format!("{}  ·  GID {}", h.name, h.id))
                            .clicked()
                        {
                            match target {
                                "buy" => {
                                    self.buy_gid = h.id;
                                    self.buy_cname = h.name.clone();
                                }
                                "sell" => {
                                    self.sell_gid = h.id;
                                    self.sell_cname = h.name.clone();
                                }
                                "precision" => {
                                    self.prec_gid = h.id;
                                    self.prec_cname = h.name.clone();
                                    self.prec_orders.clear();
                                    self.prec_selected = None;
                                    self.prec_holdings.clear();
                                    self.prec_holding_id = 0;
                                    self.prec_page = 1;
                                    self.prec_total = 0;
                                    self.spawn_prec_orders(1);
                                }
                                "batch" => {
                                    self.batch_gid = h.id;
                                    self.batch_cname = h.name.clone();
                                }
                                "sweep" | "sweepMarker" => {
                                    self.sweep_marker_gid = h.id;
                                    self.sweep_marker_cname = h.name.clone();
                                    self.sweep_seller = None;
                                    self.sweep_seller_pending = None;
                                    self.spawn_sweep_markers(true);
                                }
                                "query" => {
                                    self.query_gid = h.id;
                                    self.query_cname = h.name.clone();
                                    self.query_result = None;
                                }
                                _ => {}
                            }
                            self.coll_search = h.name;
                            self.coll_hits.clear();
                        }
                    }
                });
        } else if self.coll_search.len() >= 2 {
            ui.label(
                egui::RichText::new("无匹配 · 点搜索或换关键词")
                    .size(11.0)
                    .color(theme::MUTED),
            );
        }
    }

    fn ui_nb_mine(&mut self, ui: &mut egui::Ui) {
        theme::hint(ui, "NewBee 账号 · 密码登录走站点（含验证码）· 也可粘贴 Token");
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "账号密码登录");
            theme::field_label(ui, "手机号");
            theme::text_input(ui, &mut self.nb_mobile_input, "11 位手机号", false);
            theme::field_label(ui, "密码");
            theme::text_input(ui, &mut self.nb_pass_input, "密码", true);
            if !self.nb_login_err.is_empty() {
                ui.label(
                    egui::RichText::new(&self.nb_login_err)
                        .size(12.0)
                        .color(theme::WARN),
                );
            }
            if theme::primary_button(ui, "登录 NewBee", !self.nb_login_busy).clicked() {
                self.spawn_nb_login();
            }
        });
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "Token 粘贴");
            theme::text_input(ui, &mut self.nb_token_input, "粘贴 NewBee Token", false);
            if theme::secondary_button(ui, "保存 Token", true).clicked() {
                self.save_nb_token_paste();
            }
            if self.nb_logged_in {
                ui.label(
                    egui::RichText::new(format!(
                        "已登录 · {}",
                        if self.nb_nick.is_empty() {
                            "Token"
                        } else {
                            self.nb_nick.as_str()
                        }
                    ))
                    .size(12.0)
                    .color(theme::ACCENT),
                );
                ui.add_space(6.0);
                ui.horizontal(|ui| {
                    if theme::primary_button(ui, "打开官方 H5", true).clicked() {
                        match open_nb_official_h5_browser(&self.nb_token) {
                            Ok(()) => self.push_log("已打开 NewBee 官方 H5（外置浏览器 · 市场页）"),
                            Err(e) => self.push_log(format!("NewBee H5: {e}")),
                        }
                    }
                    ui.add_space(8.0);
                    if theme::danger_button(ui, "退出 NewBee").clicked() {
                        self.nb_token.clear();
                        self.nb_token_input.clear();
                        self.nb_logged_in = false;
                        self.nb_nick.clear();
                        self.persist_settings();
                    }
                });
                ui.label(
                    egui::RichText::new("官方 H5：浏览器打开 h5.newbee.net.cn，URL 带 token，默认市场")
                        .size(11.0)
                        .color(theme::MUTED),
                );
            }
        });
    }


    fn ui_nb_synth(&mut self, ui: &mut egui::Ui) {
        theme::hint(ui, "本机+易代理抽10 · 提前0.8s · 材料自动选取（对齐 HAR newmerge）");
        if !self.nb_logged_in {
            self.ui_nb_mine(ui);
            return;
        }
        ui.horizontal(|ui| {
            if theme::mode_chip(ui, "限时", self.nb_synth_bf_type == 0).clicked() {
                self.nb_synth_bf_type = 0;
                self.spawn_nb_synth_list();
            }
            if theme::mode_chip(ui, "常驻", self.nb_synth_bf_type == 1).clicked() {
                self.nb_synth_bf_type = 1;
                self.spawn_nb_synth_list();
            }
            theme::text_input(ui, &mut self.nb_synth_search, "搜索", false);
            if theme::secondary_button(ui, "获取活动", true).clicked() {
                self.spawn_nb_synth_list();
            }
        });
        theme::section_gap(ui);
        for it in self.nb_synth_items.clone() {
            let sel = self
                .nb_synth_selected
                .as_ref()
                .map(|s| s.id == it.id)
                .unwrap_or(false);
            if theme::mode_chip(
                ui,
                &format!("{} · ID {} {}", it.name, it.id, it.start_time),
                sel,
            )
            .clicked()
            {
                self.nb_synth_selected = Some(it.clone());
                self.nb_synth_materials.clear();
                if let Some(t) = it.start_time.split(' ').nth(1) {
                    let parts: Vec<&str> = t.split(':').collect();
                    if parts.len() >= 3 {
                        if let (Ok(h), Ok(m), Ok(s)) = (
                            parts[0].parse::<u32>(),
                            parts[1].parse::<u32>(),
                            parts[2].chars().take(2).collect::<String>().parse::<u32>(),
                        ) {
                            self.fire_h = h;
                            self.fire_m = m;
                            self.fire_s = s;
                        }
                    }
                }
                self.spawn_nb_synth_materials(it.id);
            }
        }
        if let Some(sel) = self.nb_synth_selected.clone() {
            theme::section_gap(ui);
            theme::card_frame().show(ui, |ui| {
                ui.label(format!("已选 {} · ID {}", sel.name, sel.id));
                if !self.nb_synth_materials.is_empty() {
                    ui.label("材料（开火时自动选取）:");
                    for m in &self.nb_synth_materials {
                        ui.label(format!("{} · 需{} · 持有{}", m.name, m.need, m.owned));
                    }
                }
                theme::field_label(ui, "数量 / 开火时间");
                ui.horizontal(|ui| {
                    theme::text_input(ui, &mut self.nb_synth_qty, "数量", false);
                });
                self.ui_fire_time(ui);
            });
            theme::section_gap(ui);
            if self.is_running("nb_synth") {
                if theme::danger_button(ui, "停止 NB 抢合").clicked() {
                    self.stop_kind("nb_synth");
                }
            } else {
                if theme::primary_button(ui, "定时抢合（提前0.8s · 本机+易代理）", true).clicked()
                {
                    self.start_nb_synth(false);
                }
                if theme::secondary_button(ui, "立即开火", true).clicked() {
                    self.start_nb_synth(true);
                }
            }
        }
    }

    fn ui_nb_presale(&mut self, ui: &mut egui::Ui) {
        theme::hint(ui, "站点代发抢购任务 · 对齐网站 NewBee 科技抢购");
        if !self.nb_logged_in {
            self.ui_nb_mine(ui);
            return;
        }
        ui.horizontal(|ui| {
            if theme::secondary_button(ui, "刷新日历", true).clicked() {
                self.spawn_nb_presale_list();
            }
        });
        theme::section_gap(ui);
        for it in self.nb_presale_items.clone() {
            let sel = self
                .nb_presale_selected
                .as_ref()
                .map(|s| s.pid == it.pid)
                .unwrap_or(false);
            if theme::mode_chip(
                ui,
                &format!("{} ¥{:.0} · {}", it.name, it.price, it.start_time),
                sel,
            )
            .clicked()
            {
                self.nb_presale_selected = Some(it.clone());
                if self.nb_presale_fire.is_empty() {
                    if let Some(t) = it.start_time.split(' ').nth(1) {
                        self.nb_presale_fire = t.chars().take(8).collect();
                    }
                }
                if it.limit > 0 {
                    self.nb_presale_qty = it.limit.to_string();
                }
            }
        }
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            theme::field_label(ui, "数量 / 线程 / 开火 HH:MM:SS");
            ui.horizontal(|ui| {
                theme::text_input(ui, &mut self.nb_presale_qty, "数量", false);
                theme::text_input(ui, &mut self.nb_presale_threads, "线程", false);
                theme::text_input(ui, &mut self.nb_presale_fire, "12:00:00", false);
            });
            ui.checkbox(&mut self.nb_presale_auto_pay, "自动支付");
            if self.nb_presale_auto_pay {
                theme::text_input(ui, &mut self.nb_presale_pay_pwd, "支付密码", true);
            }
        });
        theme::section_gap(ui);
        if self.is_running("nb_presale") {
            if theme::danger_button(ui, "停止 NB 抢购").clicked() {
                self.stop_kind("nb_presale");
            }
        } else if theme::primary_button(ui, "启动 NB 抢购", true).clicked() {
            self.spawn_nb_presale_start();
        }
    }

    fn ui_nb_snipe(&mut self, ui: &mut egui::Ui) {
        theme::hint(ui, "站点代发捡漏 · 搜索 PID / 藏品名");
        if !self.nb_logged_in {
            self.ui_nb_mine(ui);
            return;
        }
        ui.horizontal(|ui| {
            let w = ui.available_width();
            ui.allocate_ui_with_layout(
                egui::vec2(w - 96.0, theme::input_height()),
                egui::Layout::left_to_right(egui::Align::Center),
                |ui| {
                    theme::text_input(ui, &mut self.nb_snipe_kw, "藏品名或 PID", false);
                },
            );
            if theme::blue_button(ui, "搜索").clicked() {
                self.spawn_nb_snipe_search();
            }
        });
        for hit in self.nb_snipe_hits.clone() {
            let sel = self
                .nb_snipe_selected
                .as_ref()
                .map(|s| s.id == hit.id)
                .unwrap_or(false);
            if theme::mode_chip(
                ui,
                &format!(
                    "{} · {}",
                    hit.name,
                    if hit.floor.is_empty() {
                        format!("PID {}", hit.id)
                    } else {
                        format!("¥{}", hit.floor)
                    }
                ),
                sel,
            )
            .clicked()
            {
                self.nb_snipe_selected = Some(hit);
            }
        }
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            theme::field_label(ui, "最高价 / 数量 / 模式");
            ui.horizontal(|ui| {
                theme::text_input(ui, &mut self.nb_snipe_max, "最高价", false);
                theme::text_input(ui, &mut self.nb_snipe_qty, "数量", false);
            });
            ui.horizontal(|ui| {
                for (k, l) in [("fast", "快捷"), ("batch", "批量"), ("cross", "交叉")] {
                    if theme::mode_chip(ui, l, self.nb_snipe_mode == k).clicked() {
                        self.nb_snipe_mode = k.into();
                    }
                }
            });
            ui.checkbox(&mut self.nb_snipe_auto_pay, "自动支付");
            if self.nb_snipe_auto_pay {
                theme::text_input(ui, &mut self.nb_snipe_pay_pwd, "支付密码", true);
            }
        });
        theme::section_gap(ui);
        if self.is_running("nb_snipe") {
            if theme::danger_button(ui, "停止 NB 捡漏").clicked() {
                self.stop_kind("nb_snipe");
            }
        } else if theme::primary_button(ui, "启动 NB 捡漏", true).clicked() {
            self.spawn_nb_snipe_start();
        }
    }

    fn ui_ib_mine(&mut self, ui: &mut egui::Ui) {
        theme::hint(ui, "ibPro 账号 · 密码登录走站点 · 也可粘贴 Token");
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "账号密码登录");
            theme::field_label(ui, "账号");
            theme::text_input(ui, &mut self.ib_account_input, "手机号/账号", false);
            theme::field_label(ui, "密码");
            theme::text_input(ui, &mut self.ib_pass_input, "密码", true);
            if !self.ib_login_err.is_empty() {
                ui.label(
                    egui::RichText::new(&self.ib_login_err)
                        .size(12.0)
                        .color(theme::WARN),
                );
            }
            if theme::primary_button(ui, "登录 ibPro", !self.ib_login_busy).clicked() {
                self.spawn_ib_login();
            }
        });
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "Token 粘贴");
            theme::text_input(ui, &mut self.ib_token_input, "粘贴 ibPro Token", false);
            if theme::secondary_button(ui, "保存 Token", true).clicked() {
                self.save_ib_token_paste();
            }
            if self.ib_logged_in {
                ui.label(
                    egui::RichText::new(format!(
                        "已登录 · {}",
                        if self.ib_nick.is_empty() {
                            "Token"
                        } else {
                            self.ib_nick.as_str()
                        }
                    ))
                    .size(12.0)
                    .color(theme::ACCENT),
                );
                if theme::danger_button(ui, "退出 ibPro").clicked() {
                    self.ib_token.clear();
                    self.ib_token_input.clear();
                    self.ib_logged_in = false;
                    self.ib_nick.clear();
                    self.persist_settings();
                }
            }
        });
    }

    fn ui_ib_presale(&mut self, ui: &mut egui::Ui) {
        theme::hint(ui, "站点代发公售抢购 · 对齐网站 ibPro 科技");
        if !self.ib_logged_in {
            self.ui_ib_mine(ui);
            return;
        }
        ui.horizontal(|ui| {
            if theme::secondary_button(ui, "刷新公售", true).clicked() {
                self.spawn_ib_sale_list();
            }
        });
        theme::section_gap(ui);
        for it in self.ib_sale_items.clone() {
            let sel = self
                .ib_sale_selected
                .as_ref()
                .map(|s| s.id == it.id)
                .unwrap_or(false);
            if theme::mode_chip(
                ui,
                &format!("{} ¥{} · {}", it.name, it.price, it.start_time),
                sel,
            )
            .clicked()
            {
                self.ib_sale_selected = Some(it.clone());
                if self.ib_presale_fire.is_empty() {
                    if let Some(t) = it.start_time.split(' ').nth(1) {
                        self.ib_presale_fire = t.chars().take(8).collect();
                    }
                }
            }
        }
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                theme::text_input(ui, &mut self.ib_presale_qty, "数量", false);
                theme::text_input(ui, &mut self.ib_presale_threads, "线程", false);
                theme::text_input(ui, &mut self.ib_presale_fire, "开火 HH:MM:SS", false);
            });
            ui.checkbox(&mut self.ib_presale_auto_pay, "自动支付");
            if self.ib_presale_auto_pay {
                theme::text_input(ui, &mut self.ib_presale_pay_pwd, "支付密码", true);
            }
        });
        theme::section_gap(ui);
        if self.is_running("ib_presale") {
            if theme::danger_button(ui, "停止 ib 抢购").clicked() {
                self.stop_kind("ib_presale");
            }
        } else if theme::primary_button(ui, "启动 ib 抢购", true).clicked() {
            self.spawn_ib_presale_start();
        }
    }

    fn ui_ib_snipe(&mut self, ui: &mut egui::Ui) {
        theme::hint(
            ui,
            "市场浏览（站点代拉）· 本机二级市场开火请暂用网站/APK；公售请用「ib抢购」",
        );
        if !self.ib_logged_in {
            self.ui_ib_mine(ui);
            return;
        }
        ui.horizontal(|ui| {
            for (k, l) in [("hot", "热门"), ("new", "最新")] {
                if theme::mode_chip(ui, l, self.ib_market_tab == k).clicked() {
                    self.ib_market_tab = k.into();
                    self.spawn_ib_market_list();
                }
            }
            if theme::secondary_button(ui, "刷新", true).clicked() {
                self.spawn_ib_market_list();
            }
        });
        if !self.ib_snipe_tip.is_empty() {
            ui.label(
                egui::RichText::new(&self.ib_snipe_tip)
                    .size(12.0)
                    .color(theme::MUTED),
            );
        }
        theme::section_gap(ui);
        for it in &self.ib_market_items {
            theme::card_frame().show(ui, |ui| {
                ui.horizontal(|ui| {
                    ui.label(
                        egui::RichText::new(&it.name)
                            .size(13.0)
                            .strong()
                            .color(theme::TEXT),
                    );
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        ui.label(
                            egui::RichText::new(format!("¥{}", it.floor))
                                .size(13.0)
                                .strong()
                                .color(egui::Color32::from_rgb(220, 38, 38)),
                        );
                    });
                });
            });
            ui.add_space(4.0);
        }
    }

    fn ui_market_push(&mut self, ui: &mut egui::Ui) {
        theme::info_banner().show(ui, |ui| {
            ui.label(
                egui::RichText::new("全图异动 · 关注列表成交/1h涨跌推送")
                    .size(12.5)
                    .color(theme::TEXT),
            );
            ui.label(
                egui::RichText::new(
                    "与单图预警开关独立 · 本机 30s 扫大盘 · 需网站会员+登录 iBox · 关注/拉黑在网站维护",
                )
                .size(11.0)
                .color(theme::MUTED),
            );
        });
        theme::section_gap(ui);
        if !self.ibox_logged_in {
            self.ui_ibox_login_card(ui);
            return;
        }
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "监视状态");
            ui.label(
                egui::RichText::new(if self.is_running("market_push") {
                    "全图异动：监视中"
                } else {
                    "全图异动：未开"
                })
                .size(13.0)
                .color(theme::TEXT),
            );
            ui.label(
                egui::RichText::new(if self.wxpusher_uid.is_empty() {
                    "微信：未绑定 UID（仍会写日志；绑定后可推送到手机）"
                } else {
                    "微信：已同步 UID，触发时推送 WxPusher"
                })
                .size(11.0)
                .color(theme::MUTED),
            );
        });
        theme::section_gap(ui);
        if self.is_running("market_push") {
            if theme::danger_button(ui, "停止全图异动").clicked() {
                self.stop_kind("market_push");
            }
        } else if theme::primary_button(ui, "开启全图异动", true).clicked() {
            self.start_market_push();
        }
    }

    fn ui_price_alert(&mut self, ui: &mut egui::Ui) {
        theme::info_banner().show(ui, |ui| {
            ui.label(
                egui::RichText::new("单图预警 · 涨跌破线推送")
                    .size(12.5)
                    .color(theme::TEXT),
            );
            ui.label(
                egui::RichText::new(
                    "与全图异动开关独立 · 本机 30s 扫价 · 预警线在网站「价格预警」维护",
                )
                .size(11.0)
                .color(theme::MUTED),
            );
        });
        theme::section_gap(ui);
        if !self.ibox_logged_in {
            self.ui_ibox_login_card(ui);
            return;
        }
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "监视状态");
            ui.label(
                egui::RichText::new(if self.is_running("price_alert") {
                    "单图预警：监视中"
                } else {
                    "单图预警：未开"
                })
                .size(13.0)
                .color(theme::TEXT),
            );
            ui.label(
                egui::RichText::new(if self.wxpusher_uid.is_empty() {
                    "微信：未绑定 UID（仍会写日志；绑定后可推送到手机）"
                } else {
                    "微信：已同步 UID，触发时推送 WxPusher"
                })
                .size(11.0)
                .color(theme::MUTED),
            );
        });
        theme::section_gap(ui);
        if self.is_running("price_alert") {
            if theme::danger_button(ui, "停止单图预警").clicked() {
                self.stop_kind("price_alert");
            }
        } else if theme::primary_button(ui, "开启单图预警", true).clicked() {
            self.start_price_alert();
        }
    }

    fn ui_announce(&mut self, ui: &mut egui::Ui) {
        theme::info_banner().show(ui, |ui| {
            let tip = if self.is_year_vip || self.is_admin {
                "年卡 · 公告锁不限次 · 本机直连发现/锁定 · 支付直达"
            } else if self.is_month_vip {
                "月卡 · 公告锁每日 3 次 · 本机直连发现/锁定 · 支付直达"
            } else {
                "月卡/年卡可用 · 本机直连发现/锁定 · 支付直达"
            };
            ui.label(egui::RichText::new(tip).size(12.5).color(theme::TEXT));
            ui.label(
                egui::RichText::new("全天可用 · 本地轮询约 300ms")
                    .size(11.0)
                    .color(theme::MUTED),
            );
        });
        theme::section_gap(ui);
        self.ui_quota_banner(ui, &self.announce_quota, "公告锁定");
        if !self.ibox_logged_in {
            theme::section_gap(ui);
            self.ui_ibox_login_card(ui);
            return;
        }
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            ui.label(
                egui::RichText::new("下单模式")
                    .size(12.0)
                    .color(theme::MUTED),
            );
            ui.add_space(6.0);
            ui.horizontal(|ui| {
                if theme::mode_chip(ui, "普通下单", self.announce_order_mode == "single").clicked() {
                    self.announce_order_mode = "single".into();
                }
                if theme::mode_chip(ui, "批量下单", self.announce_order_mode == "batch").clicked() {
                    self.announce_order_mode = "batch".into();
                }
            });
            if self.announce_order_mode == "batch" {
                ui.add_space(10.0);
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.set_width(ui.available_width() * 0.48);
                        theme::field_label(ui, "钱包余额 ¥");
                        theme::text_input(ui, &mut self.announce_max_price, "余额", false);
                    });
                    ui.add_space(8.0);
                    ui.vertical(|ui| {
                        theme::field_label(ui, "数量");
                        theme::text_input(ui, &mut self.announce_max_count, "1", false);
                    });
                });
            }
        });
        theme::section_gap(ui);
        if self.is_running("announce") {
            if theme::danger_button(ui, "停止公告锁定").clicked() {
                self.stop_kind("announce");
            }
        } else if theme::primary_button(ui, "开始公告锁定（本地）", true).clicked() {
            self.start_announce();
        }
    }

    fn ui_synth(&mut self, ui: &mut egui::Ui, ctx: &egui::Context) {
        self.ui_quota_banner(ui, &self.synth_quota, "抢合");
        theme::hint(
            ui,
            "对齐 APK 3.0.13 · submit→task→confirm · 纯本机 / 本机+易代理(抽20全活上) · 不限时手动停",
        );
        if !self.ibox_logged_in {
            theme::section_gap(ui);
            self.ui_ibox_login_card(ui);
            return;
        }
        theme::section_gap(ui);
        ui.horizontal(|ui| {
            let w = ui.available_width();
            ui.allocate_ui_with_layout(
                egui::vec2(w - 96.0, theme::input_height()),
                egui::Layout::left_to_right(egui::Align::Center),
                |ui| {
                    theme::text_input(ui, &mut self.synth_search, "搜索活动名称", false);
                },
            );
            if theme::blue_button(ui, "获取活动").clicked() {
                let q = self.synth_search.clone();
                self.spawn_fetch_activities(&q);
            }
        });
        if !self.synth_results.is_empty() {
            let mut pick: Option<SynthActivity> = None;
            let label = self
                .synth_selected
                .as_ref()
                .map(|s| s.name.clone())
                .unwrap_or_else(|| format!("共 {} 个，点此选择", self.synth_results.len()));
            egui::ComboBox::from_id_salt("act_pick")
                .width(ui.available_width())
                .selected_text(label)
                .show_ui(ui, |ui| {
                    for a in &self.synth_results {
                        if ui
                            .selectable_label(
                                self.synth_selected.as_ref().map(|s| s.id) == Some(a.id),
                                format!("{} · {}", a.name, a.start_label()),
                            )
                            .clicked()
                        {
                            pick = Some(a.clone());
                        }
                    }
                });
            if let Some(a) = pick {
                self.select_activity(a);
            }
        }
        if let Some(sel) = &self.synth_selected {
            theme::card_frame().show(ui, |ui| {
                ui.label(egui::RichText::new(&sel.name).strong().size(15.0));
                ui.label(
                    egui::RichText::new(format!(
                        "{} · ID {} · 限量 {}",
                        sel.start_label(),
                        sel.id,
                        if sel.max_num() > 0 {
                            sel.max_num().to_string()
                        } else {
                            "-".into()
                        }
                    ))
                    .size(12.0)
                    .color(theme::MUTED),
                );
            });
        }
        if !self.synth_channels.is_empty() {
            theme::card_frame().show(ui, |ui| {
                ui.label(egui::RichText::new("通道").size(12.0).color(theme::MUTED));
                let mut pick_ch: Option<i64> = None;
                for ch in &self.synth_channels {
                    if ui
                        .selectable_label(self.synth_channel_id == ch.id, &ch.name)
                        .clicked()
                    {
                        pick_ch = Some(ch.id);
                    }
                }
                if let Some(cid) = pick_ch {
                    if cid != self.synth_channel_id {
                        self.synth_channel_id = cid;
                        self.synth_materials.clear();
                        self.synth_checked.clear();
                        self.spawn_channel_materials(cid);
                    }
                }
            });
        }
        if !self.synth_materials.is_empty() {
            theme::card_frame().show(ui, |ui| {
                ui.label(egui::RichText::new("材料").size(12.0).color(theme::MUTED));
                for m in &self.synth_materials.clone() {
                    let aid = m.album_id();
                    let mut checked = self.synth_checked.contains(&aid);
                    if ui.checkbox(&mut checked, &m.name).changed() {
                        if checked {
                            if !self.synth_checked.contains(&aid) {
                                self.synth_checked.push(aid);
                            }
                        } else {
                            self.synth_checked.retain(|x| *x != aid);
                        }
                    }
                }
            });
        }
        theme::card_frame().show(ui, |ui| {
            self.ui_fire_time(ui);
            ui.add_space(6.0);
            ui.horizontal(|ui| {
                if theme::mode_chip(ui, "纯本地", self.synth_route == "local").clicked() {
                    self.synth_route = "local".into();
                    self.persist_settings();
                }
                if theme::mode_chip(ui, "本机+易代理", self.synth_route == "proxy").clicked() {
                    self.synth_route = "proxy".into();
                    self.persist_settings();
                }
                if theme::mode_chip(
                    ui,
                    "可批量",
                    self.synth_batch_chunk == 0 && self.synth_allow_batch,
                )
                .clicked()
                {
                    self.synth_allow_batch = true;
                    self.synth_batch_chunk = 0;
                    self.persist_settings();
                }
                if theme::mode_chip(ui, "每次10", self.synth_batch_chunk == 10).clicked() {
                    self.synth_allow_batch = true;
                    self.synth_batch_chunk = 10;
                    self.persist_settings();
                }
                if theme::mode_chip(
                    ui,
                    "每次1次",
                    self.synth_batch_chunk == 1
                        || (self.synth_batch_chunk == 0 && !self.synth_allow_batch),
                )
                .clicked()
                {
                    self.synth_allow_batch = false;
                    self.synth_batch_chunk = 1;
                    self.persist_settings();
                }
            });
            ui.add_space(6.0);
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.set_width(100.0);
                    ui.label(egui::RichText::new("数量").size(11.0).color(theme::MUTED));
                    theme::text_input(ui, &mut self.synth_qty, "1", false);
                });
            });
            if self.synth_route == "proxy" {
                ui.add_space(6.0);
                ui.label(
                    egui::RichText::new("易代理（空则用内置默认订单，抽20全活上）")
                        .size(11.0)
                        .color(theme::MUTED),
                );
                let resp = ui.add(
                    egui::TextEdit::singleline(&mut self.proxy_api)
                        .hint_text("易代理提取链接（可空=默认）")
                        .desired_width(ui.available_width()),
                );
                if resp.changed() || resp.lost_focus() {
                    self.persist_settings();
                }
            }
        });
        ui.add_space(8.0);
        if self.is_running("synth") {
            if theme::danger_button(ui, "停止抢合").clicked() {
                self.stop_kind("synth");
            }
        } else {
            let can = self.synth_selected.is_some() && parse_fire_time_hms(&self.fire_time_str()).is_some();
            if theme::primary_button(
                ui,
                &format!("开始抢合（×{} · 不限时）", self.synth_qty),
                can,
            )
            .clicked()
            {
                self.start_synth(ctx);
            }
        }
    }

    fn ui_quota_banner(&self, ui: &mut egui::Ui, q: &QuotaInfo, label: &str) {
        theme::quota_banner().show(ui, |ui| {
            ui.label(
                egui::RichText::new(fmt_quota(q, label))
                    .size(12.0)
                    .color(theme::WARN),
            );
        });
    }

    fn presale_filtered(&self) -> Vec<PresaleItem> {
        let q = self.presale_search.trim().to_lowercase();
        if q.is_empty() {
            return self.presale_items.clone();
        }
        self.presale_items
            .iter()
            .filter(|p| p.name.to_lowercase().contains(&q))
            .cloned()
            .collect()
    }

    fn ui_presale(&mut self, ui: &mut egui::Ui) {
        self.ui_quota_banner(ui, &self.presale_quota, "抢购");
        theme::hint(ui, "本地开火 · 需易代理 · 极验走网站预存");
        if !self.ibox_logged_in {
            theme::section_gap(ui);
            self.ui_ibox_login_card(ui);
            return;
        }
        theme::section_gap(ui);
        ui.horizontal(|ui| {
            let w = ui.available_width();
            ui.allocate_ui_with_layout(
                egui::vec2(w - 96.0, theme::input_height()),
                egui::Layout::left_to_right(egui::Align::Center),
                |ui| {
                    theme::text_input(ui, &mut self.presale_search, "搜索发售名称", false);
                },
            );
            if theme::blue_button(ui, "获取活动").clicked() {
                self.push_log("正在拉取发售列表…");
                self.spawn_presale_list();
            }
        });
        let filtered = self.presale_filtered();
        theme::hint(
            ui,
            &if self.presale_selected.is_none() {
                format!("选择发售后列表自动收起 · {} 条", filtered.len())
            } else {
                format!("点选更换 · {} 条", filtered.len())
            },
        );
        if !filtered.is_empty() {
            theme::compact_list_frame().show(ui, |ui| {
                egui::ScrollArea::vertical()
                    .id_salt("presale_list")
                    .max_height(220.0)
                    .show(ui, |ui| {
                        let mut pick: Option<PresaleItem> = None;
                        for p in &filtered {
                            let tip = if p.start_time.is_empty() {
                                format!("#{} · ¥{}", p.sale_id, p.price)
                            } else {
                                format!("#{} · ¥{} · {}", p.sale_id, p.price, p.start_time)
                            };
                            if ui
                                .selectable_label(
                                    self.presale_selected
                                        .as_ref()
                                        .map(|x| x.sale_id)
                                        == Some(p.sale_id),
                                    format!("{}\n{tip}", p.name),
                                )
                                .clicked()
                            {
                                pick = Some(p.clone());
                            }
                            ui.separator();
                        }
                        if let Some(p) = pick {
                            self.apply_presale_start(&p.start_time);
                            self.presale_selected = Some(p);
                        }
                    });
            });
        } else if !self.presale_items.is_empty() {
            theme::hint(ui, "无匹配发售，请换关键词或重新获取");
        }
        if let Some(sel) = self.presale_selected.clone() {
            theme::section_gap(ui);
            theme::card_frame().show(ui, |ui| {
                ui.label(egui::RichText::new(&sel.name).strong().size(14.0));
                ui.label(
                    egui::RichText::new(format!(
                        "¥{} · #{} · {}",
                        sel.price,
                        sel.sale_id,
                        sel.start_time
                    ))
                    .size(11.0)
                    .color(theme::MUTED),
                );
                if ui.small_button("清除选择").clicked() && !self.is_running("presale") {
                    self.presale_selected = None;
                }
            });
        }
        if self.presale_selected.is_some() {
            theme::section_gap(ui);
            theme::card_frame().show(ui, |ui| {
                theme::section_title(ui, "开火时间");
                self.ui_fire_time(ui);
                ui.add_space(8.0);
                theme::section_title(ui, "参数");
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.set_width(100.0);
                        theme::field_label(ui, "数量");
                        theme::text_input(ui, &mut self.presale_qty, "1", false);
                    });
                    ui.add_space(8.0);
                    ui.vertical(|ui| {
                        theme::field_label(ui, "并发");
                        egui::ComboBox::from_id_salt("pw")
                            .selected_text(format!("{} 线程", self.presale_workers))
                            .show_ui(ui, |ui| {
                                for n in [1usize, 3, 4, 6, 8] {
                                    ui.selectable_value(
                                        &mut self.presale_workers,
                                        n,
                                        format!("{n} 线程"),
                                    );
                                }
                            });
                    });
                });
                ui.add_space(8.0);
                ui.checkbox(&mut self.presale_auto_pay, "自动支付（汇付钱包）");
                if self.presale_auto_pay {
                    theme::field_label(ui, "支付密码");
                    theme::text_input(ui, &mut self.presale_pay_pwd, "支付密码", true);
                }
                theme::field_label(ui, "易代理 API");
                let resp = theme::text_input(ui, &mut self.proxy_api, "易代理提取链接", false);
                if resp.changed() || resp.lost_focus() {
                    self.persist_settings();
                }
            });
            theme::section_gap(ui);
            if self.is_running("presale") {
                if theme::danger_button(ui, "停止抢购").clicked() {
                    self.stop_kind("presale");
                }
            } else if theme::primary_button(ui, "开始抢购（本地）", true).clicked() {
                self.start_presale();
            }
        }
    }

    fn ui_buy(&mut self, ui: &mut egui::Ui) {
        theme::hint(
            ui,
            if self.buy_auto_pay {
                "本地开火 · 自动支付已开启 · 本机直连"
            } else {
                "本地开火 · 下单后请自行支付 · 本机直连"
            },
        );
        if !self.ibox_logged_in {
            theme::section_gap(ui);
            self.ui_ibox_login_card(ui);
            return;
        }
        if self.buy_gid <= 0 {
            theme::section_gap(ui);
            self.ui_coll_search(ui, "buy");
            return;
        }
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.label(egui::RichText::new(&self.buy_cname).strong().size(14.0));
                    ui.label(
                        egui::RichText::new(format!("GID {}", self.buy_gid))
                            .size(11.0)
                            .color(theme::MUTED),
                    );
                });
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if theme::secondary_button(ui, "重选", true).clicked() {
                        self.buy_gid = 0;
                        self.buy_cname.clear();
                    }
                });
            });
            ui.add_space(10.0);
            theme::field_label(ui, "目标价 ≤¥");
            theme::text_input(ui, &mut self.buy_price, "价格", false);
            theme::field_label(ui, "数量");
            theme::text_input(ui, &mut self.buy_qty, "1", false);
            ui.horizontal(|ui| {
                if theme::mode_chip(ui, "批量+普通", self.buy_mode == "cross").clicked() {
                    self.buy_mode = "cross".into();
                }
                if theme::mode_chip(ui, "普通", self.buy_mode == "normal").clicked() {
                    self.buy_mode = "normal".into();
                }
                if theme::mode_chip(ui, "纯批量", self.buy_mode == "batch").clicked() {
                    self.buy_mode = "batch".into();
                }
            });
            if self.buy_mode == "batch" {
                theme::field_label(ui, "批购间隔(秒)");
                theme::text_input(ui, &mut self.buy_batch_interval, "6", false);
            }
            ui.checkbox(&mut self.buy_auto_pay, "自动支付（汇付钱包）");
            if self.buy_auto_pay {
                theme::field_label(ui, "支付密码");
                theme::text_input(ui, &mut self.buy_pay_pwd, "支付密码", true);
            }
        });
        theme::section_gap(ui);
        if self.is_running("buy") {
            if theme::danger_button(ui, "停止捡漏").clicked() {
                self.stop_kind("buy");
            }
        } else if theme::primary_button(ui, "开始捡漏（本地）", true).clicked() {
            self.start_buy();
        }
    }

    fn ui_sell(&mut self, ui: &mut egui::Ui) {
        theme::hint(ui, "本地开火 · 需寄售密码 · 本机直连");
        if !self.ibox_logged_in {
            theme::section_gap(ui);
            self.ui_ibox_login_card(ui);
            return;
        }
        if self.sell_gid <= 0 {
            theme::section_gap(ui);
            self.ui_coll_search(ui, "sell");
            return;
        }
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.label(egui::RichText::new(&self.sell_cname).strong().size(14.0));
                    ui.label(
                        egui::RichText::new(format!("GID {}", self.sell_gid))
                            .size(11.0)
                            .color(theme::MUTED),
                    );
                });
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if theme::secondary_button(ui, "重选", true).clicked() {
                        self.sell_gid = 0;
                        self.sell_cname.clear();
                    }
                });
            });
            ui.add_space(10.0);
            theme::field_label(ui, "最低接受价 ≥¥");
            theme::text_input(ui, &mut self.sell_price, "价格", false);
            theme::field_label(ui, "数量");
            theme::text_input(ui, &mut self.sell_qty, "1", false);
            theme::field_label(ui, "寄售密码");
            theme::text_input(ui, &mut self.consign_pwd, "寄售密码", true);
            ui.add_space(8.0);
            ui.checkbox(&mut self.sell_timed, "定时卖求购（到点立即执行）");
            if self.sell_timed {
                ui.add_space(6.0);
                ui.label(
                    egui::RichText::new("开火时间")
                        .size(12.0)
                        .color(theme::MUTED),
                );
                ui.horizontal(|ui| {
                    ui.add(
                        egui::DragValue::new(&mut self.sell_fire_h)
                            .range(0..=23)
                            .prefix("时 ")
                            .custom_formatter(|n, _| format!("{:02}", n as u32)),
                    );
                    ui.add(
                        egui::DragValue::new(&mut self.sell_fire_m)
                            .range(0..=59)
                            .prefix("分 ")
                            .custom_formatter(|n, _| format!("{:02}", n as u32)),
                    );
                    ui.add(
                        egui::DragValue::new(&mut self.sell_fire_s)
                            .range(0..=59)
                            .prefix("秒 ")
                            .custom_formatter(|n, _| format!("{:02}", n as u32)),
                    );
                    ui.label(
                        egui::RichText::new(format!(
                            "{:02}:{:02}:{:02}",
                            self.sell_fire_h, self.sell_fire_m, self.sell_fire_s
                        ))
                        .size(18.0)
                        .strong()
                        .color(theme::BLUE)
                        .family(egui::FontFamily::Monospace),
                    );
                });
            }
        });
        theme::section_gap(ui);
        if self.is_running("sell") {
            if theme::danger_button(ui, "停止卖求购").clicked() {
                self.stop_kind("sell");
            }
        } else if theme::primary_button(ui, "开始卖求购（本地）", true).clicked() {
            self.start_sell();
        }
    }

    fn ui_batch(&mut self, ui: &mut egui::Ui) {
        ui.label(
            egui::RichText::new("本地开火 · 上架固定3.5s · 边拉边上 · 编号顺序 · 直连")
                .size(11.0)
                .color(theme::MUTED),
        );
        if !self.ibox_logged_in {
            self.ui_ibox_login_card(ui);
            return;
        }
        if self.batch_gid <= 0 {
            self.ui_coll_search(ui, "batch");
            return;
        }
        ui.horizontal(|ui| {
            ui.vertical(|ui| {
                ui.label(egui::RichText::new(&self.batch_cname).strong().size(13.0));
                ui.label(
                    egui::RichText::new(format!("GID {}", self.batch_gid))
                        .size(11.0)
                        .color(theme::MUTED),
                );
            });
            if ui.button("重选").clicked() {
                self.batch_gid = 0;
                self.batch_cname.clear();
            }
        });
        ui.horizontal(|ui| {
            if theme::mode_chip(ui, "上架", self.batch_action == "list").clicked() {
                self.batch_action = "list".into();
            }
            if theme::mode_chip(ui, "下架", self.batch_action == "unlist").clicked() {
                self.batch_action = "unlist".into();
            }
        });
        if self.batch_action == "list" {
            ui.label(egui::RichText::new("上架价 ¥").size(11.0).color(theme::MUTED));
            theme::text_input(ui, &mut self.batch_price, "价格", false);
            ui.label(egui::RichText::new("寄售密码").size(11.0).color(theme::MUTED));
            theme::text_input(ui, &mut self.consign_pwd, "寄售密码", true);
        }
        ui.label(egui::RichText::new("数量(0=尽量全)").size(11.0).color(theme::MUTED));
        theme::text_input(ui, &mut self.batch_qty, "0", false);
        let safe_label = if self.batch_safe {
            "安全模式 固定3.5s(编号顺序)"
        } else {
            "快速模式 固定3.5s(编号顺序)"
        };
        ui.checkbox(&mut self.batch_safe, safe_label);
        ui.add_space(8.0);
        if self.is_running("batch") {
            if theme::danger_button(ui, "停止").clicked() {
                self.stop_kind("batch");
            }
        } else {
            let label = if self.batch_action == "unlist" {
                "开始下架（本地）"
            } else {
                "开始上架（本地）"
            };
            if theme::primary_button(ui, label, true).clicked() {
                self.start_batch();
            }
        }
    }

    fn ui_precision(&mut self, ui: &mut egui::Ui) {
        theme::hint(ui, "本地直连 · 搜藏品 → UUID/翻页选求购单 → 选持仓 → 精准卖出");
        if !self.ibox_logged_in {
            theme::section_gap(ui);
            self.ui_ibox_login_card(ui);
            return;
        }
        if self.prec_gid <= 0 {
            theme::section_gap(ui);
            self.ui_coll_search(ui, "precision");
            return;
        }
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.label(egui::RichText::new(&self.prec_cname).strong().size(14.0));
                    ui.label(
                        egui::RichText::new(format!("GID {}", self.prec_gid))
                            .size(11.0)
                            .color(theme::MUTED),
                    );
                });
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if theme::secondary_button(ui, "重选", true).clicked() {
                        self.prec_gid = 0;
                        self.prec_cname.clear();
                        self.prec_orders.clear();
                        self.prec_selected = None;
                        self.prec_holdings.clear();
                        self.prec_holding_id = 0;
                    }
                });
            });
            ui.add_space(10.0);
            ui.horizontal(|ui| {
                let w = ui.available_width();
                ui.allocate_ui_with_layout(
                    egui::vec2(w - 80.0, theme::input_height()),
                    egui::Layout::left_to_right(egui::Align::Center),
                    |ui| {
                        theme::text_input(ui, &mut self.prec_uuid, "求购订单号 orderUuid", false);
                    },
                );
                if theme::blue_button(ui, if self.prec_busy { "…" } else { "定位" }).clicked()
                    && !self.prec_busy
                {
                    self.spawn_prec_uuid();
                }
            });
            if let Some(o) = &self.prec_selected {
                ui.add_space(8.0);
                ui.label(
                    egui::RichText::new(format!(
                        "已匹配  ¥{}  ·  {}",
                        o.price,
                        if o.order_uuid.is_empty() {
                            "-"
                        } else {
                            &o.order_uuid
                        }
                    ))
                    .size(12.5)
                    .color(theme::GREEN)
                    .strong(),
                );
            }
            ui.add_space(8.0);
            ui.horizontal(|ui| {
                ui.label(
                    egui::RichText::new(format!(
                        "求购列表 第{}页 · 共{}",
                        self.prec_page, self.prec_total
                    ))
                    .size(11.0)
                    .color(theme::MUTED),
                );
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if theme::secondary_button(ui, "刷新", !self.prec_busy).clicked() {
                        self.spawn_prec_orders(self.prec_page);
                    }
                    if theme::secondary_button(
                        ui,
                        "下一页",
                        !self.prec_busy && self.prec_page * 20 < self.prec_total.max(1),
                    )
                    .clicked()
                    {
                        self.spawn_prec_orders(self.prec_page + 1);
                    }
                    if theme::secondary_button(ui, "上一页", !self.prec_busy && self.prec_page > 1)
                        .clicked()
                    {
                        self.spawn_prec_orders(self.prec_page - 1);
                    }
                });
            });
            egui::ScrollArea::vertical()
                .id_salt("prec_orders")
                .max_height(180.0)
                .show(ui, |ui| {
                    let orders = self.prec_orders.clone();
                    if orders.is_empty() {
                        ui.label(
                            egui::RichText::new(if self.prec_busy {
                                "加载中…"
                            } else {
                                "暂无求购单"
                            })
                            .size(11.0)
                            .color(theme::MUTED),
                        );
                    }
                    for o in orders {
                        let sel = self.prec_selected.as_ref().map(|x| x.id) == Some(o.id);
                        if ui
                            .selectable_label(
                                sel,
                                format!(
                                    "¥{}  ·  {}  ·  {}",
                                    o.price,
                                    if o.order_uuid.is_empty() {
                                        format!("id={}", o.id)
                                    } else {
                                        o.order_uuid.clone()
                                    },
                                    o.created_at
                                ),
                            )
                            .clicked()
                        {
                            self.prec_selected = Some(o);
                        }
                    }
                });
            if self.prec_selected.is_some() {
                ui.add_space(8.0);
                ui.horizontal(|ui| {
                    ui.label(egui::RichText::new("持仓").size(12.0).color(theme::MUTED));
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        let label = if self.prec_busy {
                            "加载中…"
                        } else if !self.prec_holdings.is_empty() {
                            "刷新持仓"
                        } else {
                            "加载持仓"
                        };
                        if theme::secondary_button(ui, label, !self.prec_busy).clicked() {
                            self.spawn_prec_holdings();
                        }
                    });
                });
                if !self.prec_holdings.is_empty() {
                    egui::ScrollArea::vertical()
                        .id_salt("prec_holdings")
                        .max_height(120.0)
                        .show(ui, |ui| {
                            let holdings = self.prec_holdings.clone();
                            for h in holdings {
                                let sel = h.id == self.prec_holding_id;
                                let name = if h.name.is_empty() {
                                    format!("#{}", h.token_id)
                                } else {
                                    h.name.clone()
                                };
                                if ui
                                    .selectable_label(sel, format!("{name} (#{})", h.id))
                                    .clicked()
                                {
                                    self.prec_holding_id = h.id;
                                }
                            }
                        });
                }
                ui.add_space(8.0);
                theme::field_label(ui, "寄售密码");
                theme::text_input(ui, &mut self.consign_pwd, "寄售密码", true);
            }
        });
        if self.prec_selected.is_some() {
            theme::section_gap(ui);
            let can = !self.prec_busy
                && !self.is_running("precision")
                && self.prec_holding_id > 0;
            if self.is_running("precision") {
                if theme::danger_button(ui, "停止").clicked() {
                    self.set_running("precision", false);
                    self.prec_busy = false;
                }
            } else if theme::primary_button(ui, "精准卖出（本地）", can).clicked() {
                self.start_precision_sell();
            }
        }
    }

    fn ui_sweep(&mut self, ui: &mut egui::Ui) {
        theme::hint(ui, "本地开火 · 点选暗号挂单定位卖家");
        if !self.ibox_logged_in {
            theme::section_gap(ui);
            self.ui_ibox_login_card(ui);
            return;
        }
        if !self.sweep_hint.is_empty() {
            ui.label(
                egui::RichText::new(&self.sweep_hint)
                    .size(12.0)
                    .color(theme::RED),
            );
        }
        if let Some(pending) = self.sweep_seller_pending.clone() {
            egui::Window::new("确认卖家")
                .collapsible(false)
                .resizable(false)
                .anchor(egui::Align2::CENTER_CENTER, [0.0, 0.0])
                .show(ui.ctx(), |ui| {
                    ui.label(format!(
                        "定位到卖家：{}，确认是 TA？",
                        if pending.name.is_empty() {
                            "未知"
                        } else {
                            &pending.name
                        }
                    ));
                    ui.add_space(12.0);
                    ui.horizontal(|ui| {
                        if theme::secondary_button(ui, "取消", true).clicked() {
                            self.cancel_sweep_seller_pending();
                        }
                        if theme::primary_button(ui, "确认", true).clicked() {
                            self.confirm_sweep_seller();
                        }
                    });
                });
        }
        if self.sweep_seller.is_none() {
            if self.sweep_marker_gid <= 0 {
                theme::section_gap(ui);
                self.ui_coll_search(ui, "sweep");
                return;
            }
            theme::section_gap(ui);
            theme::card_frame().show(ui, |ui| {
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.label(
                            egui::RichText::new(&self.sweep_marker_cname)
                                .strong()
                                .size(14.0),
                        );
                        ui.label(
                            egui::RichText::new(format!("GID {}", self.sweep_marker_gid))
                                .size(11.0)
                                .color(theme::MUTED),
                        );
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if theme::secondary_button(ui, "重选", true).clicked() {
                            self.sweep_marker_gid = 0;
                            self.sweep_marker_cname.clear();
                            self.sweep_marker_orders.clear();
                            self.sweep_sort_values.clear();
                        }
                    });
                });
                ui.add_space(6.0);
                ui.label(
                    egui::RichText::new("市场挂单（点选定位卖家）")
                        .size(11.0)
                        .color(theme::MUTED),
                );
                egui::ScrollArea::vertical()
                    .id_salt("sweep_markers")
                    .max_height(220.0)
                    .show(ui, |ui| {
                        let orders = self.sweep_marker_orders.clone();
                        if orders.is_empty() {
                            ui.label(
                                egui::RichText::new("暂无挂单 · 可点刷新")
                                    .size(11.0)
                                    .color(theme::MUTED),
                            );
                        }
                        for o in orders {
                            if ui
                                .selectable_label(
                                    false,
                                    format!(
                                        "¥{}  #{}  ·  {}",
                                        o.price,
                                        if o.token_id.is_empty() {
                                            "-"
                                        } else {
                                            &o.token_id
                                        },
                                        if o.seller_name.is_empty() {
                                            "卖家待解析"
                                        } else {
                                            &o.seller_name
                                        }
                                    ),
                                )
                                .clicked()
                            {
                                self.spawn_resolve_sweep_seller(o.digital_collection_id, &o);
                            }
                        }
                    });
                ui.add_space(6.0);
                ui.horizontal(|ui| {
                    if theme::secondary_button(ui, "刷新挂单", true).clicked() {
                        self.spawn_sweep_markers(true);
                    }
                    if self.sweep_marker_has_more
                        && theme::secondary_button(ui, "加载更多", true).clicked()
                    {
                        self.spawn_sweep_markers(false);
                    }
                });
            });
            return;
        }
        // seller locked
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            let seller_name = self
                .sweep_seller
                .as_ref()
                .map(|s| {
                    if s.name.is_empty() {
                        "未知".into()
                    } else {
                        s.name.clone()
                    }
                })
                .unwrap_or_default();
            ui.horizontal(|ui| {
                ui.label(
                    egui::RichText::new(format!("已锁定卖家：{seller_name}"))
                        .size(13.0)
                        .strong()
                        .color(theme::GREEN),
                );
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if theme::secondary_button(ui, "重选卖家", true).clicked() {
                        self.sweep_seller = None;
                        self.sweep_wh_groups.clear();
                        self.sweep_wh_items.clear();
                        self.sweep_selected.clear();
                        self.sweep_wh_gid = 0;
                    }
                });
            });
            ui.add_space(8.0);
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.set_width(ui.available_width() * 0.55);
                    theme::field_label(ui, "最高接受价 ¥");
                    let resp = theme::text_input(ui, &mut self.sweep_max_price, "价格", false);
                    if resp.changed() {
                        self.auto_select_sweep_items();
                    }
                });
                ui.vertical(|ui| {
                    theme::field_label(ui, "数量 N");
                    let resp = theme::text_input(ui, &mut self.sweep_qty, "1", false);
                    if resp.changed() {
                        self.auto_select_sweep_items();
                    }
                });
            });
            let qty_n = self.sweep_qty.parse::<i32>().unwrap_or(1).max(1);
            ui.label(
                egui::RichText::new(format!(
                    "已选 {} / {}",
                    self.sweep_selected.len(),
                    qty_n
                ))
                .size(11.0)
                .color(theme::MUTED),
            );
            if !self.sweep_wh_groups.is_empty() {
                ui.add_space(6.0);
                egui::ScrollArea::vertical()
                    .id_salt("sweep_groups")
                    .max_height(120.0)
                    .show(ui, |ui| {
                        let groups = self.sweep_wh_groups.clone();
                        for g in groups {
                            let sel = self.sweep_wh_gid == g.group_id;
                            let name = if g.name.is_empty() {
                                format!("GID {}", g.group_id)
                            } else {
                                g.name.clone()
                            };
                            if ui
                                .selectable_label(
                                    sel,
                                    format!("{name} · GID {} · {} 件", g.group_id, g.count),
                                )
                                .clicked()
                            {
                                self.sweep_wh_gid = g.group_id;
                                self.sweep_wh_cname = g.name;
                                self.sweep_selected.clear();
                                self.spawn_sweep_items();
                            }
                        }
                    });
            }
            if self.sweep_wh_gid > 0 {
                ui.add_space(6.0);
                if !self.sweep_wh_cname.is_empty() {
                    ui.label(
                        egui::RichText::new(format!(
                            "{}  GID {}",
                            self.sweep_wh_cname, self.sweep_wh_gid
                        ))
                        .size(12.5)
                        .strong(),
                    );
                }
                let max_p = self.sweep_max_price.parse::<f64>().unwrap_or(0.0);
                egui::ScrollArea::vertical()
                    .id_salt("sweep_items")
                    .max_height(180.0)
                    .show(ui, |ui| {
                        let items = self.sweep_wh_items.clone();
                        if items.is_empty() {
                            ui.label(
                                egui::RichText::new("该分组暂无持仓")
                                    .size(11.0)
                                    .color(theme::MUTED),
                            );
                        }
                        for it in items {
                            let selected = self.sweep_selected.contains(&it.digital_collection_id);
                            let over = it.has_price() && max_p > 0.0 && it.price > max_p;
                            let can_toggle = selected
                                || (!over && self.sweep_selected.len() < qty_n as usize);
                            let mut checked = selected;
                            let label = format!(
                                "#{}{}",
                                if it.token_id.is_empty() {
                                    "-"
                                } else {
                                    &it.token_id
                                },
                                if it.has_price() {
                                    format!("  ¥{}", it.price)
                                } else {
                                    String::new()
                                }
                            );
                            ui.add_enabled_ui(can_toggle, |ui| {
                                if ui.checkbox(&mut checked, label).changed() {
                                    if checked {
                                        self.sweep_selected.insert(it.digital_collection_id);
                                    } else {
                                        self.sweep_selected.remove(&it.digital_collection_id);
                                    }
                                }
                            });
                            if !it.has_price() {
                                ui.label(
                                    egui::RichText::new("无标价，按上限约束")
                                        .size(10.0)
                                        .color(theme::WARN),
                                );
                            } else if over && !selected {
                                ui.label(
                                    egui::RichText::new("高于最高接受价")
                                        .size(10.0)
                                        .color(theme::MUTED),
                                );
                            }
                        }
                    });
            }
            ui.add_space(8.0);
            ui.checkbox(&mut self.sweep_auto_pay, "自动支付（汇付钱包）");
            if self.sweep_auto_pay {
                theme::field_label(ui, "支付密码");
                theme::text_input(ui, &mut self.sweep_pay_pwd, "支付密码", true);
            }
        });
        theme::section_gap(ui);
        if self.is_running("sweep") {
            if theme::danger_button(ui, "停止").clicked() {
                self.stop_kind("sweep");
            }
        } else {
            let can = self.sweep_seller.is_some()
                && !self.sweep_selected.is_empty()
                && self.sweep_max_price.parse::<f64>().unwrap_or(0.0) > 0.0
                && self.sweep_qty.parse::<i32>().unwrap_or(0) >= 1;
            if theme::primary_button(
                ui,
                &format!("开始点对点（本地 · {}件）", self.sweep_selected.len()),
                can,
            )
            .clicked()
            {
                self.start_sweep();
            }
        }
    }

    fn ui_holdings(&mut self, ui: &mut egui::Ui) {
        self.ui_pacang(ui);
    }

    fn ui_pacang(&mut self, ui: &mut egui::Ui) {
        ui.horizontal(|ui| {
            for (sub, label) in [
                (PacangSub::Platform, "大盘成交"),
                (PacangSub::Activity, "活动市场"),
                (PacangSub::Paper, "模拟仓"),
                (PacangSub::Holdings, "持仓市值"),
            ] {
                if theme::mode_chip(ui, label, self.pacang_sub == sub).clicked() {
                    self.pacang_sub = sub;
                    if sub != PacangSub::Platform {
                        self.pt_view_album = false;
                    }
                    self.ensure_pacang_sub_loaded();
                }
            }
        });
        theme::section_gap(ui);
        match self.pacang_sub {
            PacangSub::Platform => self.ui_platform_trades(ui),
            PacangSub::Activity => self.ui_activity_market(ui),
            PacangSub::Paper => self.ui_paper_trading(ui),
            PacangSub::Holdings => self.ui_holdings_body(ui),
        }
    }

    fn ui_activity_market(&mut self, ui: &mut egui::Ui) {
        if !self.ibox_logged_in {
            self.ui_ibox_login_card(ui);
            return;
        }
        ui.horizontal(|ui| {
            if theme::mode_chip(ui, "全部", self.am_seg_id == -1).clicked() {
                self.am_seg_id = -1;
                self.am_loaded_once = false;
                self.spawn_activity_market(true, false);
            }
            for seg in self.am_segments.clone() {
                if theme::mode_chip(ui, &seg.name, self.am_seg_id == seg.id).clicked() {
                    self.am_seg_id = seg.id;
                    self.am_loaded_once = false;
                    self.spawn_activity_market(true, false);
                }
            }
        });
        ui.add_space(8.0);
        ui.horizontal(|ui| {
            let w = ui.available_width();
            ui.allocate_ui_with_layout(
                egui::vec2(w - 160.0, theme::input_height()),
                egui::Layout::left_to_right(egui::Align::Center),
                |ui| {
                    theme::text_input(ui, &mut self.am_keyword, "搜索藏品名", false);
                },
            );
            if theme::blue_button(ui, "搜索").clicked() {
                self.am_loaded_once = false;
                self.spawn_activity_market(true, false);
            }
            if theme::secondary_button(ui, "刷新", !self.am_loading).clicked() {
                self.am_loaded_once = false;
                self.spawn_activity_market(true, false);
            }
        });
        theme::section_gap(ui);
        if self.am_loading && self.am_items.is_empty() {
            ui.label(egui::RichText::new("加载中…").color(theme::MUTED));
            return;
        }
        if !self.am_error.is_empty() && self.am_items.is_empty() {
            ui.label(
                egui::RichText::new(&self.am_error)
                    .size(13.0)
                    .color(theme::WARN),
            );
            return;
        }
        for it in &self.am_items {
            theme::card_frame().show(ui, |ui| {
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.label(
                            egui::RichText::new(&it.name)
                                .size(13.0)
                                .strong()
                                .color(theme::TEXT),
                        );
                        ui.label(
                            egui::RichText::new(format!("成交量 {}", it.trade_volume))
                                .size(11.0)
                                .color(theme::MUTED),
                        );
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        ui.label(
                            egui::RichText::new(format!("¥{:.2}", it.floor_price))
                                .size(14.0)
                                .strong()
                                .color(egui::Color32::from_rgb(220, 38, 38)),
                        );
                    });
                });
            });
            ui.add_space(6.0);
        }
        if self.am_loading_more {
            ui.label(egui::RichText::new("加载更多…").size(11.0).color(theme::MUTED));
        } else if self.am_has_more {
            if theme::secondary_button(ui, "加载更多", true).clicked() {
                self.spawn_activity_market(true, true);
            }
        } else if !self.am_items.is_empty() {
            ui.label(egui::RichText::new("没有更多了").size(11.0).color(theme::MUTED));
        }
    }

    fn ui_paper_trading(&mut self, ui: &mut egui::Ui) {
        if self.site_token.trim().is_empty() {
            ui.label(
                egui::RichText::new("模拟仓绑定网站账号，请先在「我的」登录会员")
                    .size(13.0)
                    .color(theme::WARN),
            );
            return;
        }
        ui.horizontal(|ui| {
            if theme::secondary_button(ui, "刷新", !self.paper_loading && !self.paper_busy)
                .clicked()
            {
                self.spawn_paper_refresh();
            }
        });
        if !self.paper_tip.is_empty() {
            ui.label(
                egui::RichText::new(&self.paper_tip)
                    .size(12.0)
                    .color(theme::ACCENT),
            );
        }
        theme::section_gap(ui);
        if self.paper_loading && self.paper_wallet.is_none() {
            ui.label(egui::RichText::new("加载中…").color(theme::MUTED));
            return;
        }
        let opened = self
            .paper_wallet
            .as_ref()
            .map(|w| w.opened)
            .unwrap_or(false);
        if !opened {
            theme::card_frame().show(ui, |ui| {
                theme::section_title(ui, "开启模拟仓");
                theme::hint(ui, "初始资金约 ¥100,000 · 卖出手续费约 4.5%");
                theme::field_label(ui, "显示名");
                theme::text_input(ui, &mut self.paper_name_draft, "昵称", false);
                ui.add_space(8.0);
                if theme::primary_button(ui, "开启模拟仓", !self.paper_busy).clicked() {
                    self.spawn_paper_open();
                }
            });
            return;
        }
        if let Some(w) = self.paper_wallet.clone() {
            if let Some(sm) = &w.summary {
                egui::Frame::none()
                    .fill(egui::Color32::from_rgb(26, 26, 46))
                    .rounding(egui::Rounding::same(14.0))
                    .inner_margin(egui::Margin::symmetric(14.0, 12.0))
                    .show(ui, |ui| {
                        ui.label(
                            egui::RichText::new(format!("模拟仓 · {}", w.display_name))
                                .size(12.0)
                                .color(egui::Color32::from_rgba_unmultiplied(255, 255, 255, 140)),
                        );
                        ui.label(
                            egui::RichText::new(format!("权益 ¥{:.2}", sm.equity))
                                .size(24.0)
                                .strong()
                                .color(egui::Color32::WHITE),
                        );
                        ui.horizontal(|ui| {
                            ui.label(
                                egui::RichText::new(format!(
                                    "现金 ¥{:.0} · 市值 ¥{:.0}",
                                    sm.cash, sm.market_value
                                ))
                                .size(12.0)
                                .color(egui::Color32::from_rgba_unmultiplied(255, 255, 255, 120)),
                            );
                            let up = sm.pnl >= 0.0;
                            let color = if up {
                                egui::Color32::from_rgb(248, 113, 113)
                            } else {
                                egui::Color32::from_rgb(52, 211, 153)
                            };
                            ui.label(
                                egui::RichText::new(format!(
                                    "{}¥{:.0} ({:.1}%)",
                                    if up { "+" } else { "" },
                                    sm.pnl,
                                    sm.pnl_rate * 100.0
                                ))
                                .size(12.0)
                                .strong()
                                .color(color),
                            );
                        });
                    });
            }
            theme::section_gap(ui);
            theme::card_frame().show(ui, |ui| {
                theme::section_title(ui, "交易");
                ui.horizontal(|ui| {
                    let wavail = ui.available_width();
                    ui.allocate_ui_with_layout(
                        egui::vec2(wavail - 200.0, theme::input_height()),
                        egui::Layout::left_to_right(egui::Align::Center),
                        |ui| {
                            theme::text_input(ui, &mut self.paper_buy_kw, "搜索藏品买入", false);
                        },
                    );
                    if theme::blue_button(ui, "搜索").clicked() {
                        self.spawn_paper_search();
                    }
                    theme::text_input(ui, &mut self.paper_buy_qty, "数量", false);
                });
                if let Some(sel) = &self.paper_selected {
                    ui.label(
                        egui::RichText::new(format!(
                            "已选 {} · 地板 ¥{:.2}",
                            sel.name, sel.floor_price
                        ))
                        .size(12.0)
                        .color(theme::TEXT),
                    );
                }
                ui.horizontal(|ui| {
                    if theme::primary_button(ui, "买入", !self.paper_busy).clicked() {
                        self.spawn_paper_trade("buy");
                    }
                    if theme::danger_button(ui, "卖出").clicked() {
                        self.spawn_paper_trade("sell");
                    }
                });
                for hit in self.paper_buy_hits.clone() {
                    let selected = self
                        .paper_selected
                        .as_ref()
                        .map(|s| s.id == hit.id)
                        .unwrap_or(false);
                    if theme::mode_chip(
                        ui,
                        &format!("{} ¥{:.0}", hit.name, hit.floor_price),
                        selected,
                    )
                    .clicked()
                    {
                        self.paper_selected = Some(hit);
                    }
                }
            });
            if !w.positions.is_empty() {
                theme::section_gap(ui);
                theme::section_title(ui, "持仓");
                for p in &w.positions {
                    theme::card_frame().show(ui, |ui| {
                        ui.horizontal(|ui| {
                            ui.vertical(|ui| {
                                ui.label(
                                    egui::RichText::new(&p.name)
                                        .size(13.0)
                                        .strong()
                                        .color(theme::TEXT),
                                );
                                ui.label(
                                    egui::RichText::new(format!(
                                        "{} 件 · 成本 ¥{:.2}",
                                        p.qty, p.avg_cost
                                    ))
                                    .size(11.0)
                                    .color(theme::MUTED),
                                );
                            });
                            ui.with_layout(
                                egui::Layout::right_to_left(egui::Align::Center),
                                |ui| {
                                    ui.label(
                                        egui::RichText::new(format!("¥{:.2}", p.market_value))
                                            .size(13.0)
                                            .strong()
                                            .color(theme::TEXT),
                                    );
                                    if ui
                                        .add(
                                            egui::Button::new(
                                                egui::RichText::new("选")
                                                    .size(11.0)
                                                    .color(egui::Color32::from_rgb(37, 99, 235)),
                                            )
                                            .frame(false),
                                        )
                                        .clicked()
                                    {
                                        self.paper_selected = Some(IboxMarketItem {
                                            id: p.gid,
                                            name: p.name.clone(),
                                            cover: p.cover.clone(),
                                            floor_price: p.floor_price,
                                            trade_volume: 0,
                                        });
                                    }
                                },
                            );
                        });
                    });
                    ui.add_space(4.0);
                }
            }
        }
        if !self.paper_trades.is_empty() {
            theme::section_gap(ui);
            theme::section_title(ui, "最近流水");
            for t in self.paper_trades.iter().take(12) {
                ui.label(
                    egui::RichText::new(format!(
                        "{} {} ×{} @¥{:.2} · {}",
                        if t.side == "sell" { "卖" } else { "买" },
                        t.name,
                        t.qty,
                        t.price,
                        fmt_trade_time(&t.created_at)
                    ))
                    .size(11.5)
                    .color(theme::MUTED),
                );
            }
        }
        if !self.paper_board.is_empty() {
            theme::section_gap(ui);
            theme::section_title(ui, "排行榜");
            for b in self.paper_board.iter().take(10) {
                ui.label(
                    egui::RichText::new(format!(
                        "#{} {} · 权益 ¥{:.0} · {:+.1}%",
                        b.rank,
                        b.display_name,
                        b.equity,
                        b.pnl_rate * 100.0
                    ))
                    .size(11.5)
                    .color(theme::TEXT_SECONDARY),
                );
            }
        }
    }

    fn ui_platform_trades(&mut self, ui: &mut egui::Ui) {
        if self.pt_view_album {
            self.ui_album_trades(ui);
            return;
        }
        ui.horizontal(|ui| {
            ui.label(
                egui::RichText::new("盯盒 · iBox 大盘实时成交")
                    .size(12.0)
                    .color(theme::MUTED),
            );
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                if theme::secondary_button(ui, "刷新", !self.pt_loading).clicked() {
                    self.pt_loaded_once = false;
                    self.spawn_platform_trades(true, false);
                }
            });
        });
        theme::section_gap(ui);
        if self.pt_loading && self.pt_items.is_empty() {
            ui.label(egui::RichText::new("加载中…").color(theme::MUTED));
            return;
        }
        if !self.pt_error.is_empty() && self.pt_items.is_empty() {
            ui.label(
                egui::RichText::new(&self.pt_error)
                    .size(13.0)
                    .color(theme::WARN),
            );
            ui.add_space(8.0);
            if theme::secondary_button(ui, "重试", true).clicked() {
                self.pt_loaded_once = false;
                self.spawn_platform_trades(true, false);
            }
            return;
        }
        let mut open_row: Option<PlatformTradeRow> = None;
        for row in self.pt_items.clone() {
            theme::card_frame().show(ui, |ui| {
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.label(
                            egui::RichText::new(if row.album_name.is_empty() {
                                "未命名专辑"
                            } else {
                                row.album_name.as_str()
                            })
                            .size(13.0)
                            .strong()
                            .color(theme::TEXT),
                        );
                        let meta = format!(
                            "#{} · {}",
                            if row.token_id.is_empty() {
                                "--"
                            } else {
                                row.token_id.as_str()
                            },
                            fmt_trade_time(&row.trade_time)
                        );
                        ui.label(
                            egui::RichText::new(meta)
                                .size(11.0)
                                .color(theme::MUTED),
                        );
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        ui.label(
                            egui::RichText::new(format!("¥{}", fmt_price(&row.price)))
                                .size(14.0)
                                .strong()
                                .color(egui::Color32::from_rgb(220, 38, 38)),
                        );
                        if !row.album_id.is_empty()
                            && ui
                                .add(
                                    egui::Button::new(
                                        egui::RichText::new("历史成交")
                                            .size(11.0)
                                            .color(egui::Color32::from_rgb(37, 99, 235)),
                                    )
                                    .frame(false),
                                )
                                .clicked()
                        {
                            open_row = Some(row.clone());
                        }
                    });
                });
            });
            ui.add_space(6.0);
        }
        if let Some(row) = open_row {
            self.open_album_trades(&row);
        }
        ui.add_space(4.0);
        if self.pt_loading_more {
            ui.label(egui::RichText::new("加载更多…").size(11.0).color(theme::MUTED));
        } else if self.pt_has_more {
            if theme::secondary_button(ui, "加载更多", true).clicked() {
                self.spawn_platform_trades(true, true);
            }
        } else if !self.pt_items.is_empty() {
            ui.label(egui::RichText::new("没有更多了").size(11.0).color(theme::MUTED));
        }
    }

    fn ui_album_trades(&mut self, ui: &mut egui::Ui) {
        ui.horizontal(|ui| {
            if theme::secondary_button(ui, "← 返回大盘", true).clicked() {
                self.pt_view_album = false;
            }
            ui.label(
                egui::RichText::new(if self.pt_album_name.is_empty() {
                    "历史成交"
                } else {
                    self.pt_album_name.as_str()
                })
                .size(13.0)
                .strong()
                .color(theme::TEXT),
            );
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                if theme::secondary_button(ui, "刷新", !self.pt_album_loading).clicked() {
                    self.spawn_album_trades(false);
                }
            });
        });
        theme::section_gap(ui);
        if self.pt_album_loading && self.pt_album_records.is_empty() {
            ui.label(egui::RichText::new("加载中…").color(theme::MUTED));
            return;
        }
        if !self.pt_album_error.is_empty() && self.pt_album_records.is_empty() {
            ui.label(
                egui::RichText::new(&self.pt_album_error)
                    .size(13.0)
                    .color(theme::WARN),
            );
            ui.add_space(8.0);
            if theme::secondary_button(ui, "重试", true).clicked() {
                self.spawn_album_trades(false);
            }
            return;
        }
        for row in &self.pt_album_records {
            theme::card_frame().show(ui, |ui| {
                ui.horizontal(|ui| {
                    let meta = format!(
                        "#{} · {}",
                        if row.token_id.is_empty() {
                            "--"
                        } else {
                            row.token_id.as_str()
                        },
                        fmt_album_time(row)
                    );
                    ui.label(
                        egui::RichText::new(meta)
                            .size(12.0)
                            .color(theme::TEXT),
                    );
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        ui.label(
                            egui::RichText::new(format!("¥{}", fmt_price(&row.price)))
                                .size(13.0)
                                .strong()
                                .color(egui::Color32::from_rgb(220, 38, 38)),
                        );
                    });
                });
            });
            ui.add_space(4.0);
        }
        if self.pt_album_loading_more {
            ui.label(egui::RichText::new("加载更多…").size(11.0).color(theme::MUTED));
        } else if self.pt_album_has_more {
            if theme::secondary_button(ui, "加载更多", true).clicked() {
                self.spawn_album_trades(true);
            }
        } else if !self.pt_album_records.is_empty() {
            ui.label(egui::RichText::new("没有更多了").size(11.0).color(theme::MUTED));
        }
    }

    fn ui_holdings_body(&mut self, ui: &mut egui::Ui) {
        theme::hint(ui, "本地直连 · 市值=max(地板,求购最高)×数量 · 无代理");
        if !self.ibox_logged_in {
            theme::section_gap(ui);
            self.ui_ibox_login_card(ui);
            return;
        }
        theme::section_gap(ui);

        let hold_sum: i32 = self.holdings_items.iter().map(|g| g.hold_num).sum();
        let kinds = if self.holdings_api_total > 0 {
            self.holdings_api_total
        } else {
            self.holdings_items.len() as i32
        };
        egui::Frame::none()
            .fill(egui::Color32::from_rgb(26, 26, 46))
            .rounding(egui::Rounding::same(14.0))
            .inner_margin(egui::Margin::symmetric(14.0, 12.0))
            .show(ui, |ui| {
                ui.horizontal(|ui| {
                    ui.label(
                        egui::RichText::new("总持仓市值")
                            .size(12.0)
                            .color(egui::Color32::from_rgba_unmultiplied(255, 255, 255, 140)),
                    );
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if theme::secondary_button(
                            ui,
                            if self.holdings_pricing { "计价中" } else { "刷新" },
                            !self.holdings_loading && !self.holdings_pricing,
                        )
                        .clicked()
                        {
                            self.spawn_holdings(true, false);
                        }
                    });
                });
                let mv_text = if self.holdings_market_value > 0.0 || self.holdings_priced > 0 {
                    format!("¥{:.2}", self.holdings_market_value)
                } else if self.holdings_pricing {
                    "计算中…".into()
                } else {
                    "--".into()
                };
                ui.label(
                    egui::RichText::new(mv_text)
                        .size(26.0)
                        .strong()
                        .color(egui::Color32::WHITE),
                );
                if self.holdings_pricing && self.holdings_price_total > 0 {
                    ui.label(
                        egui::RichText::new(format!(
                            "估价 {} / {}",
                            self.holdings_priced, self.holdings_price_total
                        ))
                        .size(11.0)
                        .color(egui::Color32::from_rgba_unmultiplied(255, 255, 255, 120)),
                    );
                    let prog = self.holdings_priced as f32 / self.holdings_price_total as f32;
                    let (_, rect) = ui.allocate_space(egui::vec2(ui.available_width(), 3.0));
                    ui.painter().rect_filled(
                        rect,
                        2.0,
                        egui::Color32::from_rgba_unmultiplied(255, 255, 255, 30),
                    );
                    let mut fill = rect;
                    fill.set_width(rect.width() * prog.clamp(0.0, 1.0));
                    ui.painter()
                        .rect_filled(fill, 2.0, egui::Color32::from_rgb(251, 191, 36));
                }
                ui.horizontal(|ui| {
                    ui.label(
                        egui::RichText::new(format!("{kinds} 种 · {hold_sum} 件"))
                            .size(12.0)
                            .color(egui::Color32::from_rgba_unmultiplied(255, 255, 255, 120)),
                    );
                    if let (Some(ch), Some(pct)) = (self.holdings_change, self.holdings_change_pct) {
                        let up = ch >= 0.0;
                        let color = if up {
                            egui::Color32::from_rgb(248, 113, 113)
                        } else {
                            egui::Color32::from_rgb(52, 211, 153)
                        };
                        let sign = if up { "+" } else { "" };
                        ui.label(
                            egui::RichText::new(format!(
                                "{sign}¥{:.2} ({sign}{:.2}%)",
                                ch.abs(),
                                pct
                            ))
                            .size(12.0)
                            .strong()
                            .color(color),
                        );
                    }
                });
            });

        ui.add_space(6.0);
        ui.horizontal(|ui| {
            let avail = ui.available_width();
            ui.allocate_ui_with_layout(
                egui::vec2((avail - 88.0).max(120.0), 0.0),
                egui::Layout::left_to_right(egui::Align::Center),
                |ui| {
                    let resp =
                        theme::text_input(ui, &mut self.holdings_keyword, "搜索藏品", false);
                    if resp.lost_focus() && ui.input(|i| i.key_pressed(egui::Key::Enter)) {
                        self.spawn_holdings(true, false);
                    }
                },
            );
            if theme::secondary_button(ui, "搜索", !self.holdings_loading).clicked() {
                self.spawn_holdings(true, false);
            }
        });

        if !self.holdings_error.is_empty() {
            ui.add_space(4.0);
            ui.horizontal(|ui| {
                ui.label(
                    egui::RichText::new(&self.holdings_error)
                        .size(12.0)
                        .color(theme::RED),
                );
                if theme::secondary_button(ui, "重试", true).clicked() {
                    self.spawn_holdings(true, false);
                }
            });
        }

        ui.add_space(6.0);
        if self.holdings_loading && self.holdings_items.is_empty() {
            ui.vertical_centered(|ui| {
                ui.add_space(24.0);
                ui.label(
                    egui::RichText::new("加载中…")
                        .size(13.0)
                        .color(theme::MUTED),
                );
            });
            return;
        }
        if !self.holdings_loading && self.holdings_items.is_empty() {
            ui.vertical_centered(|ui| {
                ui.add_space(24.0);
                let tip = if self.holdings_keyword.trim().is_empty() {
                    "暂无持仓"
                } else {
                    "无匹配结果，试试改关键词"
                };
                ui.label(egui::RichText::new(tip).size(13.0).color(theme::MUTED));
            });
            return;
        }

        let items = self.holdings_items.clone();
        let quotes = self.holdings_quotes.clone();
        egui::ScrollArea::vertical()
            .id_salt("holdings_list")
            .auto_shrink([false; 2])
            .show(ui, |ui| {
                for g in &items {
                    let q = quotes.get(&g.id);
                    let unit = q.and_then(|x| x.unit);
                    let sub = unit.map(|u| u * g.hold_num as f64);
                    ui.horizontal(|ui| {
                        let letter = g
                            .name
                            .chars()
                            .next()
                            .map(|c| c.to_string())
                            .unwrap_or_else(|| "#".into());
                        egui::Frame::none()
                            .fill(theme::SURFACE_MUTED)
                            .rounding(egui::Rounding::same(6.0))
                            .inner_margin(egui::Margin::symmetric(8.0, 6.0))
                            .show(ui, |ui| {
                                ui.label(
                                    egui::RichText::new(letter)
                                        .size(13.0)
                                        .strong()
                                        .color(theme::MUTED),
                                );
                            });
                        ui.add_space(8.0);
                        ui.vertical(|ui| {
                            ui.label(
                                egui::RichText::new(if g.name.is_empty() {
                                    "未命名"
                                } else {
                                    &g.name
                                })
                                .size(13.0)
                                .strong()
                                .color(theme::TEXT),
                            );
                            let mut meta = format!("持有 {}", g.hold_num);
                            if g.consign_num > 0 {
                                meta.push_str(&format!(" · 寄售 {}", g.consign_num));
                            }
                            if g.lock_count > 0 {
                                meta.push_str(&format!(" · 锁 {}", g.lock_count));
                            }
                            ui.label(egui::RichText::new(meta).size(11.0).color(theme::MUTED));
                        });
                        ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                            ui.vertical(|ui| {
                                ui.with_layout(
                                    egui::Layout::right_to_left(egui::Align::Min),
                                    |ui| {
                                        ui.label(
                                            egui::RichText::new(match sub {
                                                Some(v) => format!("¥{v:.2}"),
                                                None => "--".into(),
                                            })
                                            .size(12.0)
                                            .strong()
                                            .color(theme::TEXT),
                                        );
                                    },
                                );
                                ui.with_layout(
                                    egui::Layout::right_to_left(egui::Align::Min),
                                    |ui| {
                                        let gid_resp = ui.add(
                                            egui::Label::new(
                                                egui::RichText::new(match unit {
                                                    Some(u) => format!("¥{u:.2}"),
                                                    None => format!("GID {}", g.id),
                                                })
                                                .size(10.0)
                                                .color(theme::MUTED),
                                            )
                                            .sense(egui::Sense::click()),
                                        );
                                        if gid_resp.clicked() {
                                            ui.ctx().copy_text(g.id.to_string());
                                        }
                                    },
                                );
                            });
                        });
                    });
                    ui.add(egui::Separator::default().spacing(4.0));
                }
                if self.holdings_has_more {
                    if theme::secondary_button(
                        ui,
                        if self.holdings_loading_more {
                            "加载中…"
                        } else {
                            "加载更多"
                        },
                        !self.holdings_loading_more,
                    )
                    .clicked()
                    {
                        self.spawn_holdings(false, true);
                    }
                } else if !items.is_empty() {
                    ui.label(
                        egui::RichText::new(format!("共 {} 种", items.len()))
                            .size(11.0)
                            .color(theme::MUTED),
                    );
                }
            });
    }

    fn ensure_seg_segments_loaded(&mut self) {
        if self.seg_segments_loading || !self.seg_segments.is_empty() || !self.ibox_logged_in {
            return;
        }
        self.seg_segments_loading = true;
        let token = self.ibox_token.clone();
        let tx = self.async_tx.clone();
        self.rt.spawn(async move {
            let r = async {
                let client =
                    ibox_fire::ibox_client::IboxClient::with_defaults(
                        &token,
                        None,
                        ibox_fire::ibox_client::DeviceIdMode::StableMd5,
                    )
                    .map_err(|e| e.to_string())?;
                load_segments(&client).await.map_err(|e| e.to_string())
            }
            .await;
            let _ = tx.send(AsyncMsg::SegSegments(r));
        });
    }

    fn start_seg_snipe(&mut self) {
        if !self.require_vip() || !self.require_ibox() {
            return;
        }
        if self.seg_segment_name.trim().is_empty() {
            self.push_log_for("seg_snipe", "请先选择板块");
            return;
        }
        if self.seg_auto_pay && self.seg_pay_pwd.trim().is_empty() {
            self.push_log_for("seg_snipe", "开启自动支付需填写支付密码");
            return;
        }
        let max_price = self.seg_max_price.trim().parse::<f64>().ok().filter(|v| *v > 0.0);
        let cfg = SegmentSnipeConfig {
            token: self.ibox_token.clone(),
            segment_id: self.seg_segment_id,
            segment_name: self.seg_segment_name.clone(),
            interval_ms: (self.seg_interval_sec.parse::<u64>().unwrap_or(3) * 1000).clamp(1000, 60_000),
            drop_percent: self.seg_drop_pct.parse().unwrap_or(10.0),
            max_buy_price: max_price,
            quantity: self.seg_qty.parse().unwrap_or(1),
            max_success: self.seg_max_success.parse().unwrap_or(1),
            cooldown_ms: 300_000,
            auto_pay: self.seg_auto_pay,
            pay_password: if self.seg_auto_pay {
                self.seg_pay_pwd.clone()
            } else {
                String::new()
            },
            proxy: String::new(),
            duration_s: 0.0,
        };
        self.set_running("seg_snipe", true);
        self.seg_eng = None;
        self.seg_log_seen.clear();
        let tx = self.async_tx.clone();
        self.push_log_for(
            "seg_snipe",
            format!(
                "启动全盘捡漏 · {} · 跌≥{}% · 间隔{}s",
                self.seg_segment_name, cfg.drop_percent, cfg.interval_ms / 1000
            ),
        );
        self.rt.spawn(async move {
            let eng = Arc::new(SegmentSnipeEngine::new(cfg));
            let _ = tx.send(AsyncMsg::SegEngReady(eng.clone()));
            let r = eng.run().await;
            let (ok, msg) = match r {
                Ok(n) => (true, format!("全盘捡漏结束 · 成功 {n}")),
                Err(e) => (false, format!("全盘捡漏失败: {e}")),
            };
            let _ = tx.send(AsyncMsg::JobDone {
                kind: "seg_snipe",
                ok,
                msg,
                session: 0,
            });
        });
    }

    fn start_recommend_lock(&mut self) {
        if !self.require_vip() || !self.require_ibox() {
            return;
        }
        let cfg = RecommendLockConfig {
            token: self.ibox_token.clone(),
            quantity: self.rec_qty.parse().unwrap_or(1),
            max_single_price: self.rec_max_price.trim().parse().unwrap_or(0.0),
            poll_ms: 300,
            duration_s: 3600.0 * 8.0,
        };
        self.set_running("recommend_lock", true);
        self.rec_eng = None;
        self.rec_log_seen.clear();
        let tx = self.async_tx.clone();
        self.push_log_for(
            "recommend_lock",
            format!("启动推荐锁定 · 批量x{}", cfg.quantity),
        );
        self.rt.spawn(async move {
            let eng = Arc::new(RecommendLockEngine::new(cfg));
            let _ = tx.send(AsyncMsg::RecEngReady(eng.clone()));
            let r = eng.run().await;
            let (ok, msg) = match r {
                Ok(n) => (true, format!("推荐锁定结束 · 成功 {n}")),
                Err(e) => (false, format!("推荐锁定失败: {e}")),
            };
            let _ = tx.send(AsyncMsg::JobDone {
                kind: "recommend_lock",
                ok,
                msg,
                session: 0,
            });
        });
    }

    fn ui_seg_snipe(&mut self, ui: &mut egui::Ui) {
        theme::hint(
            ui,
            "扫板块地板 · 相对启动基线跌幅达标后下单 · 成功自动停 · 支付链接可点",
        );
        if !self.ibox_logged_in {
            theme::section_gap(ui);
            self.ui_ibox_login_card(ui);
            return;
        }
        self.ensure_seg_segments_loaded();
        theme::section_gap(ui);

        // 板块选择
        theme::card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.label(
                    egui::RichText::new("选择板块")
                        .size(13.0)
                        .strong()
                        .color(theme::TEXT),
                );
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    let can = !self.seg_segments_loading && !self.is_running("seg_snipe");
                    if theme::secondary_button(
                        ui,
                        if self.seg_segments_loading {
                            "加载中…"
                        } else {
                            "刷新"
                        },
                        can,
                    )
                    .clicked()
                    {
                        self.seg_segments.clear();
                        self.ensure_seg_segments_loaded();
                    }
                });
            });
            ui.add_space(8.0);
            if self.seg_segments.is_empty() {
                ui.label(
                    egui::RichText::new("暂无板块，点右上角刷新")
                        .size(12.0)
                        .color(theme::MUTED),
                );
            } else {
                // 每行最多 4 个，避免一排挤扁
                let segs = self.seg_segments.clone();
                let cols = 4usize;
                let rows = segs.chunks(cols);
                for row in rows {
                    ui.horizontal(|ui| {
                        ui.spacing_mut().item_spacing.x = 6.0;
                        let cell_w = ((ui.available_width() - 18.0) / cols as f32).max(64.0);
                        for seg in row {
                            let selected = self.seg_segment_id == seg.id
                                && self.seg_segment_name == seg.name;
                            ui.allocate_ui_with_layout(
                                egui::vec2(cell_w, 32.0),
                                egui::Layout::left_to_right(egui::Align::Center),
                                |ui| {
                                    ui.set_min_width(cell_w - 2.0);
                                    if theme::mode_chip(ui, &seg.name, selected).clicked()
                                        && !self.is_running("seg_snipe")
                                    {
                                        self.seg_segment_id = seg.id;
                                        self.seg_segment_name = seg.name.clone();
                                    }
                                },
                            );
                        }
                    });
                    ui.add_space(4.0);
                }
            }
        });

        // 参数 2×2
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "盯盘参数");
            let gap = 10.0;
            let half = ((ui.available_width() - gap) * 0.5).max(120.0);
            ui.horizontal(|ui| {
                ui.spacing_mut().item_spacing.x = gap;
                ui.vertical(|ui| {
                    ui.set_width(half);
                    theme::field_label(ui, "快照间隔（秒）");
                    theme::text_input(ui, &mut self.seg_interval_sec, "3", false);
                });
                ui.vertical(|ui| {
                    ui.set_width(half);
                    theme::field_label(ui, "跌幅阈值（%）");
                    theme::text_input(ui, &mut self.seg_drop_pct, "10", false);
                });
            });
            ui.add_space(8.0);
            ui.horizontal(|ui| {
                ui.spacing_mut().item_spacing.x = gap;
                ui.vertical(|ui| {
                    ui.set_width(half);
                    theme::field_label(ui, "单次数量");
                    theme::text_input(ui, &mut self.seg_qty, "1", false);
                });
                ui.vertical(|ui| {
                    ui.set_width(half);
                    theme::field_label(ui, "成功上限");
                    theme::text_input(ui, &mut self.seg_max_success, "1", false);
                });
            });
            ui.add_space(8.0);
            theme::field_label(ui, "最高买入价（可选，空=不限）");
            theme::text_input(ui, &mut self.seg_max_price, "例如 88", false);
            ui.add_space(8.0);
            ui.checkbox(&mut self.seg_auto_pay, "自动支付（汇付钱包）");
            if self.seg_auto_pay {
                ui.add_space(4.0);
                theme::field_label(ui, "支付密码");
                theme::text_input(ui, &mut self.seg_pay_pwd, "支付密码", true);
            }
        });

        theme::section_gap(ui);
        // 「全部」板块 id 常为 -1，不能用 >0 判断
        let can_start = !self.seg_segment_name.trim().is_empty();
        if self.is_running("seg_snipe") {
            if theme::danger_button(ui, "停止全盘捡漏").clicked() {
                self.stop_kind("seg_snipe");
            }
        } else if theme::primary_button(ui, "开始全盘捡漏", can_start).clicked() {
            self.start_seg_snipe();
        }
    }

    fn ui_recommend_lock(&mut self, ui: &mut egui::Ui) {
        theme::hint(
            ui,
            "监视发现趋势 activity-areas · 新 GID 批量下单 · 支付直达",
        );
        if !self.ibox_logged_in {
            theme::section_gap(ui);
            self.ui_ibox_login_card(ui);
            return;
        }
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.set_width(120.0);
                    theme::field_label(ui, "批量数量");
                    theme::text_input(ui, &mut self.rec_qty, "1", false);
                });
                ui.vertical(|ui| {
                    theme::field_label(ui, "最高单价（空=用地板≥11）");
                    theme::text_input(ui, &mut self.rec_max_price, "可选", false);
                });
            });
        });
        theme::section_gap(ui);
        if self.is_running("recommend_lock") {
            if theme::danger_button(ui, "停止推荐锁定").clicked() {
                self.stop_kind("recommend_lock");
            }
        } else if theme::primary_button(ui, "开始推荐锁定", true).clicked() {
            self.start_recommend_lock();
        }
    }

    fn ui_query(&mut self, ui: &mut egui::Ui) {
        theme::hint(ui, "本地直连 · 查求购数 / 挂单数 · 深度翻页 + 价格分布");
        if !self.ibox_logged_in {
            theme::section_gap(ui);
            self.ui_ibox_login_card(ui);
            return;
        }
        if self.query_gid <= 0 {
            theme::section_gap(ui);
            self.ui_coll_search(ui, "query");
            return;
        }
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.label(egui::RichText::new(&self.query_cname).strong().size(14.0));
                    ui.label(
                        egui::RichText::new(format!("GID {}", self.query_gid))
                            .size(11.0)
                            .color(theme::MUTED),
                    );
                });
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if theme::secondary_button(ui, "重选", true).clicked() {
                        self.query_gid = 0;
                        self.query_cname.clear();
                        self.query_result = None;
                    }
                });
            });
            ui.add_space(10.0);
            ui.horizontal(|ui| {
                if theme::mode_chip(ui, "求购", self.query_kind == "purchase").clicked() {
                    self.query_kind = "purchase".into();
                    self.query_result = None;
                }
                if theme::mode_chip(ui, "挂单", self.query_kind == "consignment").clicked() {
                    self.query_kind = "consignment".into();
                    self.query_result = None;
                }
            });
            ui.add_space(8.0);
            theme::field_label(ui, "查询深度");
            theme::text_input(ui, &mut self.query_depth, "100", false);
            ui.horizontal_wrapped(|ui| {
                for d in [500, 1000, 2000, 5000, 10000] {
                    if theme::mode_chip(ui, &d.to_string(), self.query_depth == d.to_string())
                        .clicked()
                    {
                        self.query_depth = d.to_string();
                    }
                }
            });
            if let Some(res) = &self.query_result {
                ui.add_space(10.0);
                ui.label(
                    egui::RichText::new(format!(
                        "扫描 {} · API总数 {} · 活跃 {} · 锁定 {} · {} 页",
                        res.scanned, res.api_total, res.active, res.locked, res.pages
                    ))
                    .size(12.0)
                    .color(theme::TEXT_SECONDARY),
                );
                egui::ScrollArea::vertical()
                    .id_salt("query_tiers")
                    .max_height(220.0)
                    .show(ui, |ui| {
                        for t in &res.tiers {
                            ui.label(
                                egui::RichText::new(format!("¥{}  × {}", t.price, t.count))
                                    .size(13.0),
                            );
                        }
                        if res.tiers.is_empty() {
                            ui.label(
                                egui::RichText::new("无价格分布")
                                    .size(11.0)
                                    .color(theme::MUTED),
                            );
                        }
                    });
            }
        });
        theme::section_gap(ui);
        if self.is_running("query") {
            if theme::danger_button(ui, "停止查询").clicked() {
                self.stop_kind("query");
                self.query_busy = false;
            }
        } else if theme::primary_button(ui, "开始查询（本地）", !self.query_busy).clicked() {
            self.start_query();
        }
    }

    fn ui_profile(&mut self, ui: &mut egui::Ui) {
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "网站会员");
            ui.label(egui::RichText::new(&self.site_user).size(13.0).strong());
            ui.label(
                egui::RichText::new(format!(
                    "{}{}{}",
                    if self.is_vip || self.is_admin {
                        "VIP"
                    } else {
                        "非 VIP"
                    },
                    if self.is_year_vip || self.is_admin {
                        " · 年卡"
                    } else if self.is_month_vip {
                        " · 月卡"
                    } else {
                        ""
                    },
                    if self.vip_expires_at.is_empty() {
                        String::new()
                    } else {
                        format!(
                            " · 到期 {}",
                            self.vip_expires_at.chars().take(10).collect::<String>()
                        )
                    }
                ))
                .size(11.0)
                .color(theme::MUTED),
            );
            if !self.quotas_text.is_empty() {
                ui.label(
                    egui::RichText::new(&self.quotas_text)
                        .size(11.0)
                        .color(theme::MUTED),
                );
            }
            ui.add_space(8.0);
            ui.horizontal(|ui| {
                if theme::secondary_button(ui, "刷新额度", true).clicked() {
                    self.spawn_refresh_quotas();
                }
                ui.add_space(8.0);
                if theme::secondary_button(ui, "退出网站账号", true).clicked() {
                    self.site_logged_in = false;
                    self.site_token.clear();
                    self.site_pass_input.clear();
                    self.persist_settings();
                    self.push_log("已退出网站账号");
                }
            });
        });
        theme::section_gap(ui);
        if self.ibox_logged_in {
            theme::card_frame().show(ui, |ui| {
                theme::section_title(ui, "iBox 账号");
                ui.label(
                    egui::RichText::new(format!("UID {}", self.uid))
                        .size(13.0)
                        .color(theme::TEXT),
                );
                let preview: String = self.ibox_token.chars().take(28).collect();
                ui.label(
                    egui::RichText::new(format!(
                        "{preview}{}",
                        if self.ibox_token.len() > 28 { "…" } else { "" }
                    ))
                    .size(11.0)
                    .family(egui::FontFamily::Monospace)
                    .color(theme::MUTED),
                );
                ui.add_space(8.0);
                ui.horizontal(|ui| {
                    if theme::secondary_button(ui, "复制 Token", true).clicked() {
                        ui.ctx().copy_text(self.ibox_token.clone());
                        self.push_log("Token 已复制");
                    }
                    ui.add_space(8.0);
                    if theme::primary_button(ui, "打开官方 H5", true).clicked() {
                        let did = load_settings().login_device_id;
                        match open_official_h5_browser(&self.ibox_token, self.uid, &did) {
                            Ok(()) => self.push_log("已打开官方 H5（外置浏览器注入）"),
                            Err(e) => self.push_log(format!("官方 H5: {e}")),
                        }
                    }
                    ui.add_space(8.0);
                    if theme::secondary_button(ui, "退出 iBox", true).clicked() {
                        self.ibox_logged_in = false;
                        self.ibox_token.clear();
                        self.uid = 0;
                        self.persist_settings();
                    }
                });
                ui.label(
                    egui::RichText::new("官方 H5：本机浏览器打开 /oh5，注入当前 Token（不做内嵌 WebView）")
                        .size(11.0)
                        .color(theme::MUTED),
                );
            });
        } else {
            self.ui_ibox_login_card(ui);
        }
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "易代理 API");
            theme::hint(ui, "抢合可选易代理(抽20全活上)；抢购仍需≥12活；其它本机直连");
            theme::field_label(ui, "提取链接");
            let resp = theme::text_input(ui, &mut self.proxy_api, "易代理提取 URL", false);
            if resp.changed() || resp.lost_focus() {
                self.persist_settings();
            }
            ui.add_space(8.0);
            if theme::secondary_button(ui, "保存", true).clicked() {
                self.persist_settings();
                self.push_log("易代理链接已保存");
            }
        });
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "成功通知");
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.label(
                        egui::RichText::new("Windows 系统 Toast 提醒")
                            .size(13.0)
                            .color(theme::TEXT),
                    );
                    ui.label(
                        egui::RichText::new("公告锁/捡漏/抢合抢购/卖求购成功时弹出（窗口内横幅+系统通知）")
                            .size(11.0)
                            .color(theme::MUTED),
                    );
                });
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    let mut on = self.success_notify_enabled;
                    if ui.checkbox(&mut on, "").changed() {
                        self.success_notify_enabled = on;
                        success_notify::set_enabled(on);
                        self.persist_settings();
                    }
                });
            });
            ui.add_space(8.0);
            ui.label(
                egui::RichText::new(if self.wxpusher_uid.is_empty() {
                    "微信推送：未绑定（请网站账号绑定 WxPusher，登录后自动同步）"
                } else {
                    "微信推送：已同步 UID，下单/支付成功将推送到微信"
                })
                .size(11.0)
                .color(theme::MUTED),
            );
        });
        theme::section_gap(ui);
        theme::card_frame().show(ui, |ui| {
            theme::section_title(ui, "应用更新");
            ui.label(
                egui::RichText::new(format!(
                    "当前版本 {APP_VERSION_NAME} ({APP_VERSION_CODE})"
                ))
                .size(12.0)
                .color(theme::MUTED),
            );
            if !self.app_update_msg.is_empty() {
                ui.label(
                    egui::RichText::new(&self.app_update_msg)
                        .size(12.0)
                        .color(theme::ACCENT),
                );
            }
            ui.add_space(8.0);
            if theme::secondary_button(ui, "检查更新", true).clicked() {
                self.spawn_check_app_update(false);
            }
        });
    }

    fn ui_main_body(&mut self, ui: &mut egui::Ui, ctx: &egui::Context) {
        self.ui_running_banner(ui);
        if !self.is_vip && !self.is_admin && self.tab != ModeTab::Profile {
            egui::Frame::none()
                .fill(theme::WARN_BG)
                .inner_margin(egui::Margin::symmetric(12.0, 8.0))
                .show(ui, |ui| {
                    ui.label(
                        egui::RichText::new("预览模式 · 开通 VIP 后才能操作")
                            .size(12.0)
                            .color(theme::WARN),
                    );
                });
        }
        egui::ScrollArea::vertical()
            .id_salt(format!("main_scroll_{:?}", self.tab))
            .auto_shrink([false; 2])
            .show(ui, |ui| {
                egui::Frame::none()
                    .inner_margin(egui::Margin::same(16.0))
                    .show(ui, |ui| {
                        // 宽屏限制表单列宽，避免输入框被拉成细长条
                        let max_w = 720.0_f32;
                        let avail = ui.available_width();
                        if avail > max_w {
                            ui.set_max_width(max_w);
                        }
                        match self.tab {
                            ModeTab::Announce => self.ui_announce(ui),
                            ModeTab::Synth => self.ui_synth(ui, ctx),
                            ModeTab::Presale => self.ui_presale(ui),
                            ModeTab::Buy => self.ui_buy(ui),
                            ModeTab::Sell => self.ui_sell(ui),
                            ModeTab::Precision => self.ui_precision(ui),
                            ModeTab::Batch => self.ui_batch(ui),
                            ModeTab::Sweep => self.ui_sweep(ui),
                            ModeTab::Holdings => self.ui_holdings(ui),
                            ModeTab::QueryPurchase | ModeTab::QueryConsignment => self.ui_query(ui),
                            ModeTab::SegSnipe => self.ui_seg_snipe(ui),
                            ModeTab::RecommendLock => self.ui_recommend_lock(ui),
                            ModeTab::MarketPush => self.ui_market_push(ui),
                            ModeTab::PriceAlert => self.ui_price_alert(ui),
                            ModeTab::NbPresale => self.ui_nb_presale(ui),
                            ModeTab::NbSynth => self.ui_nb_synth(ui),
                            ModeTab::NbSnipe => self.ui_nb_snipe(ui),
                            ModeTab::NbMine => self.ui_nb_mine(ui),
                            ModeTab::IbPresale => self.ui_ib_presale(ui),
                            ModeTab::IbSnipe => self.ui_ib_snipe(ui),
                            ModeTab::IbMine => self.ui_ib_mine(ui),
                            ModeTab::Profile => self.ui_profile(ui),
                        }
                        ui.add_space(12.0);
                    });
            });
    }
}

impl eframe::App for FireApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        self.poll_async();

        if let Some((title, body)) = success_notify::take_ui_toast() {
            let until = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_millis() as u64)
                .unwrap_or(0)
                .saturating_add(6_000);
            self.ui_toast = Some((title, body, until));
        }
        if let Some((_, _, until)) = &self.ui_toast {
            let now = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_millis() as u64)
                .unwrap_or(0);
            if now >= *until {
                self.ui_toast = None;
            } else {
                ctx.request_repaint_after(std::time::Duration::from_millis(200));
            }
        }

        if let Some((title, body, _)) = self.ui_toast.clone() {
            egui::Area::new(egui::Id::new("success_toast_banner"))
                .anchor(egui::Align2::CENTER_TOP, egui::vec2(0.0, 10.0))
                .order(egui::Order::Foreground)
                .show(ctx, |ui| {
                    egui::Frame::none()
                        .fill(egui::Color32::from_rgba_unmultiplied(20, 28, 40, 240))
                        .stroke(egui::Stroke::new(1.0, theme::ACCENT))
                        .rounding(8.0)
                        .inner_margin(egui::Margin::symmetric(16.0, 12.0))
                        .show(ui, |ui| {
                            ui.set_max_width(420.0);
                            ui.label(
                                egui::RichText::new(title)
                                    .size(15.0)
                                    .strong()
                                    .color(theme::ACCENT),
                            );
                            ui.label(
                                egui::RichText::new(body)
                                    .size(12.0)
                                    .color(theme::TEXT),
                            );
                        });
                });
        }

        if !self.site_logged_in {
            egui::CentralPanel::default()
                .frame(egui::Frame::none().fill(theme::BG).inner_margin(0.0))
                .show(ctx, |ui| self.ui_site_login(ui));
        } else {
            egui::TopBottomPanel::top("status_bar")
                .exact_height(40.0)
                .frame(
                    egui::Frame::none()
                        .fill(theme::SURFACE)
                        .stroke(egui::Stroke::new(1.0_f32, theme::BORDER))
                        .inner_margin(egui::Margin::symmetric(16.0, 0.0)),
                )
                .show(ctx, |ui| {
                    self.ui_status_bar(ui);
                });

            let show_logs = self.show_log
                && self.tab != ModeTab::Profile
                && self.tab != ModeTab::Holdings;
            if show_logs {
                egui::TopBottomPanel::bottom("logs_bottom")
                    .resizable(true)
                    .default_height(160.0)
                    .min_height(72.0)
                    .max_height(420.0)
                    .frame(
                        egui::Frame::none()
                            .fill(theme::LOG_BG)
                            .stroke(egui::Stroke::new(1.0_f32, theme::BORDER))
                            .inner_margin(egui::Margin::symmetric(12.0, 8.0)),
                    )
                    .show(ctx, |ui| {
                        self.ui_logs_panel(ui);
                    });
            }

            egui::SidePanel::left("nav")
                .resizable(false)
                .exact_width(if self.nav_collapsed { 52.0 } else { 176.0 })
                .frame(
                    egui::Frame::none()
                        .fill(theme::SURFACE)
                        .stroke(egui::Stroke::new(1.0_f32, theme::BORDER))
                        .inner_margin(egui::Margin::same(8.0)),
                )
                .show(ctx, |ui| {
                    self.ui_nav(ui);
                });

            egui::CentralPanel::default()
                .frame(
                    egui::Frame::none()
                        .fill(theme::BG)
                        .inner_margin(egui::Margin::ZERO),
                )
                .show(ctx, |ui| {
                    self.ui_main_body(ui, ctx);
                });
        }

        if self.app_update_dialog {
            if let Some((code, name, url, notes)) = self.app_update_available.clone() {
                egui::Window::new("发现新版本")
                    .collapsible(false)
                    .resizable(false)
                    .anchor(egui::Align2::CENTER_CENTER, [0.0, 0.0])
                    .show(ctx, |ui| {
                        ui.label(
                            egui::RichText::new(format!("{APP_VERSION_NAME} → {name}"))
                                .size(15.0)
                                .strong()
                                .color(theme::ACCENT),
                        );
                        ui.label(
                            egui::RichText::new(format!(
                                "当前 {APP_VERSION_CODE} · 线上 {code}"
                            ))
                            .size(12.0)
                            .color(theme::MUTED),
                        );
                        if !notes.is_empty() {
                            ui.add_space(6.0);
                            ui.label(egui::RichText::new(&notes).size(13.0));
                        }
                        ui.add_space(12.0);
                        ui.horizontal(|ui| {
                            if !self.app_update_force
                                && theme::secondary_button(ui, "稍后", true).clicked()
                            {
                                self.skip_app_update(code);
                            }
                            if theme::primary_button(ui, "去更新", true).clicked() {
                                open_url(&url);
                                if !self.app_update_force {
                                    self.skip_app_update(code);
                                }
                            }
                        });
                    });
            }
        }

        if !self.running_kinds.is_empty()
            || self.sms_loading
            || self.login_loading
            || self.site_login_loading
            || self.site_logged_in
            || self.prec_busy
            || self.query_busy
            || self.holdings_loading
            || self.holdings_loading_more
            || self.holdings_pricing
            || self.pt_loading
            || self.pt_loading_more
            || self.pt_album_loading
            || self.pt_album_loading_more
            || self.am_loading
            || self.am_loading_more
            || self.paper_loading
            || self.paper_busy
            || self.app_update_dialog
        {
            ctx.request_repaint_after(std::time::Duration::from_millis(100));
        }
    }
}
