import SwiftUI

/// 本机持仓活扫 UI：固定 2s、暂停/继续/停止；仅白名单网站账号可见。
struct LocalLiveHoldPane: View {
    @EnvironmentObject var vm: AppViewModel
    let gid: Int64
    let name: String

    @State private var engine = LocalLiveHoldEngine()
    @State private var prog = LocalLiveHoldProgress()
    @State private var maxSso = 500
    @State private var msg = ""
    @State private var busy = false

    private let cream = Color(red: 1, green: 0.988, blue: 0.969)
    private let creamLine = Color(red: 0.906, green: 0.878, blue: 0.831)

    private var state: LocalLiveHoldRunState { engine.currentState() }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("本机持仓活扫")
                    .font(.system(size: 15, weight: .semibold))
                Text("本机出口 other 扇出约 20 次触顶（锁仓也计）。每批 ≤\(LocalLiveHoldGate.sessionBizCap)，间隔 3.5～5.5s；触顶后被动冷却 ≥\(LocalLiveHoldGate.coolHintSec / 60) 分钟再续扫。同出口多票不加配额。")
                    .font(.system(size: 11))
                    .foregroundStyle(Palette.textMuted)

                HStack {
                    Text("扫描地址数").font(.system(size: 12)).foregroundStyle(Palette.textMuted)
                    TextField("", value: $maxSso, format: .number)
                        .keyboardType(.numberPad)
                        .textFieldStyle(.roundedBorder)
                        .frame(width: 90)
                        .disabled(busy)
                    Spacer()
                    Text("GID \(gid)")
                        .font(.system(size: 11))
                        .foregroundStyle(Palette.textMuted)
                }

                HStack(spacing: 8) {
                    Button(busy ? "扫描中…" : "开始") { Task { await start() } }
                        .buttonStyle(LiveHoldPrimaryButton())
                        .disabled(busy || vm.iboxToken.isEmpty || (vm.siteUser?.token ?? "").isEmpty)

                    if state == .running {
                        Button("暂停") { engine.pause(); msg = "已暂停" }
                            .buttonStyle(LiveHoldSecondaryButton(tint: .orange))
                    }
                    if state == .paused {
                        Button("继续") { engine.resume(); msg = "继续扫描…" }
                            .buttonStyle(LiveHoldSecondaryButton(tint: .green))
                    }
                    if busy || state == .rateCool {
                        Button("停止") { engine.stop(); msg = "正在停止…" }
                            .buttonStyle(LiveHoldSecondaryButton(tint: .red))
                    }
                }

                if vm.iboxToken.isEmpty {
                    Text("请先在科技页登录 iBox").font(.system(size: 12)).foregroundStyle(.orange)
                }
                if (vm.siteUser?.token ?? "").isEmpty {
                    Text("请先登录网站账号").font(.system(size: 12)).foregroundStyle(.orange)
                }
                if !msg.isEmpty {
                    Text(msg).font(.system(size: 11)).foregroundStyle(Palette.textMuted)
                }

                if prog.total > 0 {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("\(prog.done)/\(prog.total) · \(String(format: "%.1f", prog.pct))%")
                            Spacer()
                            Text("开仓\(prog.ok) · 关仓\(prog.locked) · 频控\(prog.rate) · 失败\(prog.errors)")
                        }
                        .font(.system(size: 11))
                        .foregroundStyle(Palette.textMuted)

                        GeometryReader { geo in
                            ZStack(alignment: .leading) {
                                Capsule().fill(creamLine)
                                Capsule()
                                    .fill(Color.green.opacity(0.85))
                                    .frame(width: max(4, geo.size.width * prog.pct / 100))
                            }
                        }
                        .frame(height: 8)

                        Text("持仓分布（有效开仓样本）")
                            .font(.system(size: 12, weight: .semibold))
                        ForEach(prog.distribution, id: \.key) { row in
                            VStack(alignment: .leading, spacing: 2) {
                                HStack {
                                    Text(row.key)
                                    Spacer()
                                    Text("\(row.count) (\(String(format: "%.1f", row.pct))%)")
                                }
                                .font(.system(size: 11))
                                .foregroundStyle(Palette.textMuted)
                                GeometryReader { geo in
                                    ZStack(alignment: .leading) {
                                        Capsule().fill(creamLine)
                                        Capsule()
                                            .fill(Palette.brand)
                                            .frame(width: max(2, geo.size.width * min(100, row.pct) / 100))
                                    }
                                }
                                .frame(height: 6)
                            }
                        }
                    }
                    .padding(12)
                    .background(cream)
                    .clipShape(RoundedRectangle(cornerRadius: 14))
                }
            }
            .padding(.vertical, 4)
        }
    }

    @MainActor
    private func start() async {
        guard LocalLiveHoldGate.canUse(siteUsername: vm.siteUser?.username) else {
            msg = "无本机活扫权限"
            return
        }
        guard !vm.iboxToken.isEmpty else {
            msg = "请先登录 iBox"
            return
        }
        guard let pt = vm.siteUser?.token, !pt.isEmpty else {
            msg = "请先登录网站账号"
            return
        }
        busy = true
        msg = "正在拉取 SSO 地址库…"
        prog = LocalLiveHoldProgress()
        do {
            let limit = max(50, min(5000, maxSso))
            let ssos = try await vm.api.fetchWarehouseSsoPool(platformToken: pt, limit: limit)
            let slice = Array(ssos.prefix(limit))
            guard !slice.isEmpty else {
                msg = "地址库为空"
                busy = false
                return
            }
            msg = "拉取日活车道票…"
            var lanes: [String] = []
            do {
                lanes = try await vm.api.fetchLocalLiveLaneTokens(platformToken: pt, limit: 24)
            } catch {
                lanes = []
            }
            if lanes.isEmpty {
                lanes = [vm.iboxToken]
                msg = "单票模式 · 本批≤\(LocalLiveHoldGate.sessionBizCap) · \(slice.count) 地址"
            } else {
                msg = "本批≤\(LocalLiveHoldGate.sessionBizCap)（同出口多票不加配额）· \(slice.count) 地址"
            }
            // 断点：从上次 cursor 续扫
            let cursorKey = "localLiveCursor.\(gid)"
            let cursor = max(0, UserDefaults.standard.integer(forKey: cursorKey))
            let work = cursor < slice.count ? Array(slice[cursor...]) : slice
            if work.isEmpty {
                msg = "地址已扫完，已重置游标"
                UserDefaults.standard.set(0, forKey: cursorKey)
                busy = false
                return
            }
            let summary = await engine.run(
                tokens: lanes,
                gid: gid,
                ssos: work
            ) { p in
                DispatchQueue.main.async {
                    prog = p
                    if p.status == .rateCool {
                        msg = p.message
                    } else if !p.message.isEmpty {
                        msg = p.message
                    }
                }
            }
            let nextCursor = (cursor + summary.done) % max(1, slice.count)
            if summary.finishedAll || (cursor + summary.done) >= slice.count {
                UserDefaults.standard.set(0, forKey: cursorKey)
            } else {
                UserDefaults.standard.set(nextCursor, forKey: cursorKey)
            }
            do {
                try await vm.api.finalizeLocalLiveHold(
                    platformToken: pt,
                    gid: gid,
                    name: name,
                    summary: summary
                )
            } catch {
                msg = "结果已汇总，保存失败：\(error.localizedDescription)"
            }
            if summary.rateHit {
                msg = "出口配额触顶，进度已存；请被动冷却 ≥\(LocalLiveHoldGate.coolHintSec / 60) 分钟后再续扫"
            } else if !summary.finishedAll {
                msg = "本批结束 \(summary.done) 条（安全上限/停止）· 开仓 \(summary.holds.count) · 下次从断点续"
            } else {
                msg = "完成 · \(summary.done)/\(summary.total) · 开仓命中 \(summary.holds.count)"
            }
        } catch {
            msg = error.localizedDescription
            engine.setState(.idle)
        }
        busy = false
    }
}

private struct LiveHoldPrimaryButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(.white)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(Color.green.opacity(configuration.isPressed ? 0.7 : 1))
            .clipShape(RoundedRectangle(cornerRadius: 12))
    }
}

private struct LiveHoldSecondaryButton: ButtonStyle {
    var tint: Color
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(tint)
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(tint.opacity(configuration.isPressed ? 0.12 : 0.08))
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(tint.opacity(0.35)))
            .clipShape(RoundedRectangle(cornerRadius: 12))
    }
}
