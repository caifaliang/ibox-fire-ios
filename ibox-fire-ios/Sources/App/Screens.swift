import SwiftUI
import UIKit

struct RootView: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        Group {
            if !vm.siteLoggedIn { SiteLoginScreen() }
            else { MainShell() }
        }
    }
}

struct SiteLoginScreen: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        VStack(spacing: Space.l) {
            Spacer(minLength: Space.xl)
            VStack(spacing: Space.s) {
                Text("iBox科技")
                    .font(.system(size: 28, weight: .heavy))
                    .foregroundStyle(Palette.textPrimary)
                Text("登录网站会员 · 额度与网页共用")
                    .font(Typo.caption)
                    .foregroundStyle(Palette.textMuted)
            }
            VStack(alignment: .leading, spacing: Space.m) {
                Text("网站会员")
                    .font(Typo.title)
                    .foregroundStyle(Palette.textPrimary)
                Text("开火在本机发起，登录仅同步会员与额度")
                    .font(Typo.caption2)
                    .foregroundStyle(Palette.textMuted)
                AppTextField(label: "网站用户名", text: $vm.siteUserName)
                AppTextField(label: "密码", text: $vm.sitePassword, isSecure: true, error: vm.siteError)
                Button(vm.loginLoading ? "登录中…" : "登录网站会员") {
                    Haptics.commit()
                    Task { await vm.siteLogin() }
                }
                .buttonStyle(PrimaryButtonStyle())
                .disabled(vm.loginLoading)
            }
            .padding(Space.l)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Palette.surface, in: RoundedRectangle(cornerRadius: Radius.l, style: .continuous))
            Spacer()
        }
        .padding(.horizontal, Space.l)
        .appScreenBackground()
        .scrollDismissesKeyboard(.interactively)
        .dismissKeyboardOnTap()
    }
}

struct MainShell: View {
    var body: some View {
        ShellHost()
    }
}

// MARK: - Shared chrome

extension View {
    /// 兼容旧调用；新代码优先用 `appFieldStyle()` / `AppTextField`
    func fieldStyle() -> some View { appFieldStyle() }
}

struct QuotaBanner: View {
    let q: QuotaInfo
    let label: String
    var body: some View {
        KeyValueRow(
            key: label,
            value: q.unlimited ? "不限次" : "剩 \(q.remaining)/\(q.limit)",
            valueColor: (q.unlimited || q.remaining > 0) ? Palette.success : Palette.danger,
            mono: true
        )
        .padding(Space.m)
        .background(
            Palette.surfaceMuted,
            in: RoundedRectangle(cornerRadius: Radius.s, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: Radius.s, style: .continuous)
                .strokeBorder(Palette.hairline, lineWidth: 0.5)
        )
    }
}

struct TimeFields: View {
    @Binding var h: Int
    @Binding var m: Int
    @Binding var s: Int
    var body: some View {
        VStack(alignment: .leading, spacing: Space.s) {
            SectionHeader(title: "开火时间（北京）")
            HStack(spacing: Space.s) {
                stepper("时", $h, 0...23)
                stepper("分", $m, 0...59)
                stepper("秒", $s, 0...59)
            }
        }
    }
    private func stepper(_ title: String, _ v: Binding<Int>, _ range: ClosedRange<Int>) -> some View {
        VStack(spacing: Space.xs) {
            Text(title).font(Typo.caption2).foregroundStyle(Palette.textSecondary)
            HStack(spacing: Space.xs) {
                Button("−") { v.wrappedValue = max(range.lowerBound, v.wrappedValue - 1) }
                    .foregroundStyle(Palette.textPrimary)
                Text(String(format: "%02d", v.wrappedValue))
                    .font(Typo.body.monospacedDigit())
                    .foregroundStyle(Palette.textPrimary)
                    .frame(width: 28)
                Button("+") { v.wrappedValue = min(range.upperBound, v.wrappedValue + 1) }
                    .foregroundStyle(Palette.textPrimary)
            }
            .padding(Space.s)
            .background(
                Palette.surfaceMuted,
                in: RoundedRectangle(cornerRadius: Radius.s, style: .continuous)
            )
        }
        .frame(maxWidth: .infinity)
    }
}

struct WorkerPicker: View {
    @Binding var workers: Int
    let onPick: (Int) -> Void
    var body: some View {
        Menu {
            ForEach(AppViewModel.workerOptions, id: \.self) { n in
                Button("\(n) 线程") { workers = n; onPick(n) }
            }
        } label: {
            HStack {
                Text("并发 \(workers) 线程").font(Typo.label).foregroundStyle(Palette.textPrimary)
                Spacer()
                Image(systemName: "chevron.up.chevron.down").font(Typo.caption).foregroundStyle(Palette.textMuted)
            }
            .appFieldStyle()
        }
    }
}

struct ModeChip: View {
    let title: String
    let selected: Bool
    let action: () -> Void
    var body: some View {
        Button {
            Haptics.selection()
            action()
        } label: {
            Text(title)
                .font(Typo.caption.weight(.semibold))
                .frame(maxWidth: .infinity)
                .padding(.vertical, Space.s)
                .foregroundStyle(selected ? Palette.onBrand : Palette.textPrimary)
                .background(
                    selected ? Palette.brand : Palette.surfaceMuted,
                    in: RoundedRectangle(cornerRadius: Radius.s, style: .continuous)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: Radius.s, style: .continuous)
                        .strokeBorder(selected ? Color.clear : Palette.hairline, lineWidth: 0.5)
                )
        }
        .buttonStyle(.plain)
    }
}

struct PickedBar: View {
    let title: String
    let subtitle: String
    let onClear: () -> Void
    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(Typo.label).foregroundStyle(Palette.textPrimary).lineLimit(1)
                Text(subtitle).font(Typo.caption2).foregroundStyle(Palette.textSecondary)
            }
            Spacer()
            Button("重选", action: onClear)
                .font(Typo.caption)
                .foregroundStyle(Palette.accent)
        }
        .padding(Space.m)
        .background(
            Palette.surfaceMuted,
            in: RoundedRectangle(cornerRadius: Radius.m, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: Radius.m, style: .continuous)
                .strokeBorder(Palette.hairline, lineWidth: 0.5)
        )
    }
}

struct StopStartButton: View {
    let running: Bool
    let startTitle: String
    let stopTitle: String
    let enabled: Bool
    let onStart: () -> Void
    let onStop: () -> Void
    var body: some View {
        if running {
            Button(stopTitle, action: onStop)
                .buttonStyle(DangerButtonStyle())
        } else {
            Button(startTitle) {
                Haptics.commit()
                onStart()
            }
            .buttonStyle(PrimaryButtonStyle())
            .disabled(!enabled)
        }
    }
}

struct CollSearchBox: View {
    @Binding var query: String
    let hits: [CollHit]
    let label: String
    let onPick: (CollHit) -> Void
    var onFetchRecent: (() -> Void)? = nil
    var onLoadMoreRecent: (() -> Void)? = nil
    var recentLoading: Bool = false
    var recentHasMore: Bool = false
    var searchMode: String = "query"

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                TextField(label, text: $query).fieldStyle()
                if let onFetchRecent {
                    Button(recentLoading ? "获取中…" : "获取藏品") { onFetchRecent() }
                        .buttonStyle(SecondaryButtonStyle())
                        .disabled(recentLoading)
                        .fixedSize()
                }
            }
            if hits.isEmpty {
                Text(
                    recentLoading ? "加载中…"
                    : (query.count >= 2 ? "无匹配 · 换个关键词" : "输入藏品名称，或点「获取藏品」")
                )
                .font(.caption).foregroundStyle(.secondary)
            } else {
                ForEach(hits.prefix(40)) { h in
                    Button {
                        onPick(h)
                    } label: {
                        HStack(spacing: 8) {
                            if let u = URL(string: h.coverUrl), !h.coverUrl.isEmpty {
                                AsyncImage(url: u) { phase in
                                    switch phase {
                                    case .success(let img):
                                        img.resizable().scaledToFill()
                                    default:
                                        Color(white: 0.93)
                                    }
                                }
                                .frame(width: 36, height: 36)
                                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                            } else {
                                Text("无图")
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                                    .frame(width: 36, height: 36)
                                    .background(Color(white: 0.93), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                Text(h.name).font(.subheadline).foregroundStyle(.primary).lineLimit(2)
                                Text(
                                    "GID \(h.id)"
                                    + (h.floorPrice > 0 ? " · 地板 ¥\(Int(h.floorPrice))" : "")
                                    + (h.consignmentStatus == 1 ? " · 已开寄售" : "")
                                )
                                .font(.caption2).foregroundStyle(.secondary)
                            }
                            Spacer(minLength: 0)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, 6)
                    }
                    Divider()
                }
                if searchMode == "recent", recentHasMore, let onLoadMoreRecent {
                    Button(recentLoading ? "加载中…" : "再加载") { onLoadMoreRecent() }
                        .font(.caption)
                        .frame(maxWidth: .infinity)
                        .disabled(recentLoading)
                }
            }
        }
    }
}

struct ModeLogPanel: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner

    private var filteredLogs: [LogLine] {
        let all = vm.currentLogs
        guard vm.techMode == .ring, !vm.ringLogFilter.isEmpty else { return all }
        return all.filter { $0.msg.contains(vm.ringLogFilter) }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation { vm.logExpanded.toggle() }
            } label: {
                HStack {
                    Text("日志").font(.caption.bold())
                    Text("\(filteredLogs.count)").font(.caption2).foregroundStyle(.secondary)
                    if vm.isCurrentModeLive {
                        Text("LIVE").font(.caption2.bold()).foregroundStyle(.red)
                    }
                    Spacer()
                    if vm.logExpanded {
                        Button("复制") {
                            UIPasteboard.general.string = vm.logsText()
                        }.font(.caption2)
                        Button("清空") { vm.clearLogs() }.font(.caption2).foregroundStyle(.red)
                    }
                    Image(systemName: vm.logExpanded ? "chevron.down" : "chevron.up").font(.caption)
                }
                .padding(.horizontal).padding(.vertical, 8)
            }
            .buttonStyle(.plain)

            if vm.logExpanded {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 4) {
                        ForEach(filteredLogs) { l in
                            HStack(alignment: .top, spacing: 6) {
                                Text(l.time).font(.caption2.monospaced()).foregroundStyle(.secondary)
                                Text(l.msg).font(.caption)
                                    .foregroundStyle(l.type == "error" ? .red : (l.type == "buy" ? .green : .primary))
                            }
                        }
                    }.padding(.horizontal).padding(.bottom, 8)
                }
                .frame(maxHeight: 160)
            } else if let latest = filteredLogs.first {
                Text(latest.msg).font(.caption).lineLimit(1)
                    .foregroundStyle(.secondary)
                    .padding(.horizontal).padding(.bottom, 8)
                    .onTapGesture { withAnimation { vm.logExpanded = true } }
            } else {
                Text("暂无日志 · 点此展开").font(.caption).foregroundStyle(.secondary)
                    .padding(.horizontal).padding(.bottom, 8)
                    .onTapGesture { withAnimation { vm.logExpanded = true } }
            }
        }
        .background(Palette.surfaceMuted.opacity(0.85))
    }
}

// MARK: - Login / Profile

struct IboxLoginCard: View {
    @EnvironmentObject var vm: AppViewModel
    @State private var showToken = false
    var body: some View {
        Card {
            VStack(alignment: .leading, spacing: Space.m) {
                SectionHeader(title: "登录 iBox", subtitle: "开火账号")
                Text("先选验证方式再获取短信；请用本页发出的验证码登录。")
                    .font(Typo.caption)
                    .foregroundStyle(Palette.textSecondary)
                HStack(spacing: 8) {
                    Button("本地验证") { vm.setSmsCaptchaMode("local") }
                        .buttonStyle(SecondaryButtonStyle())
                        .opacity(vm.smsCaptchaMode == "local" ? 1 : 0.55)
                    Button("自动发送验证") { vm.setSmsCaptchaMode("auto") }
                        .buttonStyle(SecondaryButtonStyle())
                        .opacity(vm.smsCaptchaMode == "auto" ? 1 : 0.55)
                }
                Text(vm.smsCaptchaMode == "auto"
                     ? "收不到短信时用：服务端自动过验证后发码"
                     : "本机弹出极验，通过后再发短信")
                    .font(Typo.caption)
                    .foregroundStyle(Palette.textSecondary)
                AppTextField(label: "手机号", text: $vm.iboxPhone, keyboard: .phonePad)
                AppTextField(label: "验证码", text: $vm.iboxCode, keyboard: .numberPad, error: vm.iboxLoginError)
                Button(
                    vm.smsLoading
                        ? (vm.smsCaptchaMode == "auto" ? "自动发送中…" : "请完成本地验证…")
                        : "获取验证码"
                ) { vm.requestSendSms() }
                    .buttonStyle(SecondaryButtonStyle())
                    .disabled(vm.smsLoading)
                if vm.smsSent {
                    Text(vm.smsCaptchaMode == "auto" ? "验证码已发送（自动）" : "验证码已发送")
                        .font(Typo.caption)
                        .foregroundStyle(Palette.success)
                }
                Button(vm.loginLoading ? "登录中…" : "登录 iBox") { vm.loginSms() }
                    .buttonStyle(PrimaryButtonStyle())
                    .disabled(vm.loginLoading)
                Button(showToken ? "收起 Token" : "Token 登录") { showToken.toggle() }
                    .font(Typo.caption)
                    .foregroundStyle(Palette.accent)
                if showToken {
                    TextEditor(text: $vm.iboxTokenInput)
                        .frame(minHeight: 80)
                        .padding(Space.s)
                        .background(
                            Palette.surfaceMuted,
                            in: RoundedRectangle(cornerRadius: Radius.m, style: .continuous)
                        )
                    Button("验证 Token") { vm.loginToken() }
                        .buttonStyle(SecondaryButtonStyle())
                }
            }
        }
        .sheet(isPresented: $vm.showGeetestSheet) {
            Geetest4Sheet { outcome in
                vm.sendSmsAfterGeetest(outcome)
            }
        }
    }
}

struct NbLoginScreen: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("NewBee 登录").font(.title2.bold())
                TextField("手机号", text: $vm.nbMobile).keyboardType(.phonePad).fieldStyle()
                SecureField("密码", text: $vm.nbPassword).fieldStyle()
                Button("OCR 登录") { Task { await vm.nbOcrLogin() } }.buttonStyle(.borderedProminent)
                Text("或粘贴 Token").font(.caption)
                TextEditor(text: $vm.nbTokenInput).frame(minHeight: 80)
                    .padding(8).background(Color(.systemGray6)).clipShape(RoundedRectangle(cornerRadius: 10))
                Button("保存 Token") { vm.saveNbToken() }
                if !vm.nbError.isEmpty { Text(vm.nbError).foregroundStyle(.red).font(.caption) }
            }.padding()
        }
        .dismissKeyboardOnTap()
    }
}

struct TsLoginScreen: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("矩星登录").font(.title2.bold())
                Text("直连 api.topstar.art · 账号密码登录").font(.caption).foregroundStyle(.secondary)
                TextField("账号/手机号", text: $vm.tsAccount).keyboardType(.phonePad).fieldStyle()
                SecureField("密码", text: $vm.tsPassword).fieldStyle()
                Button(vm.tsLoginLoading ? "登录中…" : "登录") { vm.tsPasswordLogin() }
                    .buttonStyle(.borderedProminent)
                    .disabled(vm.tsLoginLoading)
                Text("或粘贴 Token").font(.caption)
                TextEditor(text: $vm.tsTokenInput).frame(minHeight: 80)
                    .padding(8).background(Color(.systemGray6)).clipShape(RoundedRectangle(cornerRadius: 10))
                Button("保存 Token") { vm.saveTsToken() }
                if !vm.tsError.isEmpty { Text(vm.tsError).foregroundStyle(.red).font(.caption) }
            }.padding()
        }
        .dismissKeyboardOnTap()
    }
}

struct IbLoginScreen: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("ibPro 登录").font(.title2.bold())
                Text("直连 api.iboxart.cn · 账号密码 / Token").font(.caption).foregroundStyle(.secondary)
                TextField("账号/手机号", text: $vm.ibAccount).keyboardType(.default).fieldStyle()
                SecureField("密码", text: $vm.ibPassword).fieldStyle()
                Button(vm.ibLoginLoading ? "登录中…" : "登录") { vm.ibPasswordLogin() }
                    .buttonStyle(.borderedProminent)
                    .disabled(vm.ibLoginLoading)
                Text("或粘贴 Token").font(.caption)
                TextEditor(text: $vm.ibTokenInput).frame(minHeight: 80)
                    .padding(8).background(Color(.systemGray6)).clipShape(RoundedRectangle(cornerRadius: 10))
                Button("保存 Token") { vm.saveIbToken() }
                if !vm.ibError.isEmpty { Text(vm.ibError).foregroundStyle(.red).font(.caption) }
            }.padding()
        }
        .dismissKeyboardOnTap()
    }
}

private struct KeepAliveStatusBlock: View {
    @ObservedObject private var ka = BackgroundKeepAlive.shared
    var body: some View {
        Text(ka.isActive ? ka.statusText : "未运行任务时不保活")
            .font(.caption)
            .foregroundStyle(ka.isActive ? .green : .secondary)
        Text("本地长任务启动后会循环极低音量静音音频，锁屏/切后台可继续跑。系统极端省电时仍可能杀进程。勿开低电量模式。")
            .font(.caption2).foregroundStyle(.secondary)
    }
}

private struct AccountH5Launch: Identifiable {
    let id = UUID()
    let token: String
    let deviceId: String
    let uid: Int64
    let refreshToken: String
}

/// 底栏「上号」：iBox 号池 + NewBee（对齐 APK AccountsPane）
struct AccountsScreen: View {
    @EnvironmentObject var vm: AppViewModel
    @State private var addExpanded = false
    @State private var settingsAcc: IboxAccount?
    @State private var h5Launch: AccountH5Launch?
    @State private var editNote = ""
    @State private var editPay = ""
    @State private var editConsign = ""

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Text("iBox 号池与 NewBee 登录集中管理 · 科技页直接开火")
                        .font(.caption)
                        .foregroundStyle(Palette.textMuted)
                }
                Section {
                    Text("本机多号切换 · 互刷/捡漏共用号池")
                        .font(.caption)
                        .foregroundStyle(Palette.textMuted)
                    if !vm.iboxAccountMsg.isEmpty {
                        Text(vm.iboxAccountMsg)
                            .font(.caption)
                            .foregroundStyle(
                                vm.iboxAccountMsg.contains("成功") || vm.iboxAccountMsg.hasPrefix("已")
                                ? Palette.success : Palette.textPrimary
                            )
                    }
                    HStack(spacing: 8) {
                        Button(addExpanded ? "收起加号" : "加号") { addExpanded.toggle() }
                            .buttonStyle(.bordered)
                        Button(vm.iboxAccountsBusy ? "验活中…" : "一键验活") {
                            vm.verifyAllIboxAccounts()
                        }
                        .buttonStyle(.bordered)
                        .disabled(vm.iboxAccountsBusy || vm.iboxAccounts.isEmpty)
                    }
                    Toggle("进 H5 时同时设为当前", isOn: Binding(
                        get: { vm.iboxH5BindSession },
                        set: { vm.setIboxH5BindSession($0) }
                    ))
                    .font(.caption)
                    if addExpanded || (!vm.iboxLoggedIn && vm.iboxAccounts.isEmpty) {
                        IboxLoginCard()
                            .listRowInsets(EdgeInsets(top: 8, leading: 0, bottom: 8, trailing: 0))
                    }
                    if vm.iboxAccounts.isEmpty {
                        Text("暂无账号 · 点「加号」短信登录或粘贴 Token")
                            .font(.caption)
                            .foregroundStyle(Palette.textMuted)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 20)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12)
                                    .stroke(Palette.hairline, lineWidth: 1)
                            )
                    }
                    ForEach(vm.iboxAccounts) { a in
                        IboxAccountTileView(
                            account: a,
                            busy: vm.iboxAccountsBusy,
                            onSetCurrent: { vm.switchIboxAccount(a.id) },
                            onOpenH5: {
                                if vm.iboxH5BindSession { vm.switchIboxAccount(a.id) }
                                h5Launch = AccountH5Launch(
                                    token: a.token,
                                    deviceId: a.deviceId.isEmpty ? vm.currentLoginDeviceId() : a.deviceId,
                                    uid: a.uid,
                                    refreshToken: a.refreshToken.isEmpty ? vm.currentRefreshToken() : a.refreshToken
                                )
                            },
                            onSettings: {
                                settingsAcc = a
                                editNote = a.note
                                editPay = a.payPassword
                                editConsign = a.consignPassword
                            },
                            onVerify: { vm.verifyIboxAccount(a.id) },
                            onClearIssue: { vm.clearIboxAccountIssue(a.id) },
                            onExit: { vm.deleteIboxAccount(a.id) }
                        )
                        .listRowInsets(EdgeInsets(top: 4, leading: 12, bottom: 4, trailing: 12))
                        .listRowSeparator(.hidden)
                        .listRowBackground(Color.clear)
                    }
                    if vm.iboxLoggedIn {
                        Button("复制当前 Token") { UIPasteboard.general.string = vm.iboxToken }
                        Button("退出当前号", role: .destructive) { vm.clearIbox() }
                    }
                } header: {
                    Text("iBox 账号池")
                }
                Section("NewBee 账号") {
                    if vm.nbLoggedIn {
                        Text(vm.nbMobile.isEmpty ? "已登录" : vm.nbMobile)
                        Button("复制 Token") { UIPasteboard.general.string = vm.nbToken }
                        Button("退出 NewBee", role: .destructive) { vm.clearNb() }
                    } else {
                        NavigationLink("登录 NewBee") { NbLoginScreen() }
                    }
                }
            }
            .navigationTitle("上号")
            .navigationBarTitleDisplayMode(.large)
            .onAppear { vm.refreshIboxAccounts() }
            .sheet(item: $settingsAcc) { acc in
                NavigationStack {
                    Form {
                        TextField("备注名", text: $editNote)
                        SecureField("支付密码（捡漏等）", text: $editPay)
                        SecureField("寄售密码", text: $editConsign)
                    }
                    .navigationTitle("设置寄售支付密码")
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("取消") { settingsAcc = nil }
                        }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("保存") {
                                vm.patchIboxAccount(
                                    id: acc.id,
                                    note: editNote,
                                    payPassword: editPay,
                                    consignPassword: editConsign
                                )
                                settingsAcc = nil
                            }
                        }
                    }
                }
            }
            .fullScreenCover(item: $h5Launch) { launch in
                OfficialH5View(
                    onBackToTech: { h5Launch = nil },
                    token: launch.token,
                    refreshToken: launch.refreshToken,
                    deviceId: launch.deviceId.isEmpty ? IboxClient.makeDeviceId(launch.token) : launch.deviceId,
                    uid: launch.uid > 0 ? launch.uid : (JwtUtil.uid(launch.token) ?? 0)
                )
                .environmentObject(vm)
                .environmentObject(TaskRunner.shared)
            }
        }
    }
}

struct ProfileScreen: View {
    @EnvironmentObject var vm: AppViewModel

    var body: some View {
        NavigationStack {
        List {
            Section {
                VStack(alignment: .leading, spacing: 6) {
                    Text(vm.siteUser?.username ?? "未登录")
                        .font(.system(size: 20, weight: .bold))
                        .foregroundStyle(Palette.onBrand)
                    Text(vipLabel)
                        .font(Typo.caption)
                        .foregroundStyle(Palette.onBrand.opacity(0.7))
                    if let e = vm.siteUser?.vipExpiresAt, !e.isEmpty {
                        Text("到期 \(e.prefix(10))").font(Typo.caption2).foregroundStyle(Palette.onBrand.opacity(0.55))
                    }
                    HStack(spacing: 12) {
                        Button("刷新额度") {
                            Haptics.selection()
                            Task { await vm.refreshAllQuotas(force: true) }
                        }
                        .foregroundStyle(Palette.onBrand)
                        Button("退出网站", role: .destructive) {
                            Haptics.warn()
                            vm.siteLogout()
                        }
                        .foregroundStyle(Palette.onBrand.opacity(0.85))
                    }
                    .padding(.top, 4)
                }
                .padding(.vertical, 6)
                .listRowBackground(Palette.brand)
            }
            Section("额度") {
                Text("抢合 \(vm.synthQuota.unlimited ? "不限" : "\(vm.synthQuota.remaining)/\(vm.synthQuota.limit)")")
                Text("抢购 \(vm.presaleQuota.unlimited ? "不限" : "\(vm.presaleQuota.remaining)/\(vm.presaleQuota.limit)")")
                Text("公告 \(vm.announceQuota.unlimited ? "不限" : "\(vm.announceQuota.remaining)/\(vm.announceQuota.limit)")")
            }
            Section("账号") {
                Text("iBox / NewBee 登录与号池请到底部「上号」")
                    .font(.caption)
                    .foregroundStyle(Palette.textMuted)
                Text(iboxStatusHint)
                    .font(.subheadline)
                Text(nbStatusHint)
                    .font(.subheadline)
            }
            Section("ibPro 账号") {
                if vm.ibLoggedIn {
                    Text(vm.ibNickname.isEmpty ? "已登录" : vm.ibNickname)
                    Button("复制 Token") { UIPasteboard.general.string = vm.ibToken }
                    Button("退出 ibPro", role: .destructive) { vm.clearIb() }
                } else {
                    NavigationLink("登录 ibPro") { IbLoginScreen() }
                }
            }
            Section("矩星（隐藏平台）") {
                if vm.tsLoggedIn {
                    Text(vm.tsNickname.isEmpty ? (vm.tsAccount.isEmpty ? "已登录" : vm.tsAccount) : vm.tsNickname)
                    Button("复制 Token") { UIPasteboard.general.string = vm.tsToken }
                    Button("退出矩星", role: .destructive) { vm.clearTs() }
                } else {
                    NavigationLink("登录矩星") { TsLoginScreen() }
                }
            }
            Section("易代理 API") {
                Text("已内置默认提取链接；登录会员后会同步网页保存的链接")
                    .font(.caption).foregroundStyle(.secondary)
                TextField("提取链接", text: $vm.proxyExtractUrl)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .font(.caption)
                Button("保存代理链接") { vm.saveProxyExtractUrl() }
            }
            Section("成功通知") {
                Toggle(isOn: Binding(
                    get: { vm.successNotifyEnabled },
                    set: { vm.successNotifyEnabled = $0 }
                )) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("系统通知栏提醒")
                        Text("公告锁/捡漏/抢合抢购/卖求购成功时弹出")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            Section("后台保活（自签）") {
                KeepAliveStatusBlock()
            }
        }
        .navigationTitle("我的")
        .navigationBarTitleDisplayMode(.inline)
        }
    }

    private var vipLabel: String {
        if vm.siteUser?.isAdmin == true { return "管理员" }
        if vm.isYearVip { return "年卡 VIP" }
        if vm.isMonthVip { return "月卡 VIP" }
        if vm.isVip { return "VIP" }
        return "免费用户"
    }

    private var iboxStatusHint: String {
        if vm.iboxLoggedIn {
            let uid = JwtUtil.uid(vm.iboxToken).map { "UID \($0)" } ?? "已登"
            return vm.iboxPhone.isEmpty ? "iBox 已登 \(uid)" : "iBox 已登 \(uid) · \(vm.iboxPhone)"
        }
        return "iBox 未登录"
    }

    private var nbStatusHint: String {
        if vm.nbLoggedIn {
            return "NB 已登 " + (vm.nbMobile.isEmpty ? "OK" : vm.nbMobile)
        }
        return "NB 未登录"
    }
}

// MARK: - Account tile（对齐 APK 号池描边卡）

private struct IboxAccountTileView: View {
    let account: IboxAccount
    let busy: Bool
    let onSetCurrent: () -> Void
    let onOpenH5: () -> Void
    let onSettings: () -> Void
    let onVerify: () -> Void
    let onClearIssue: () -> Void
    let onExit: () -> Void

    private var hasIssue: Bool { !account.issueHint.isEmpty }
    private var title: String {
        account.note.isEmpty ? account.displayLabel() : account.note
    }
    private var aliveColor: Color {
        if hasIssue { return Palette.danger }
        if account.alive == true { return Palette.success }
        if account.alive == false { return Palette.danger }
        return Palette.textMuted
    }
    private var aliveLabel: String {
        if hasIssue { return "异常" }
        if account.alive == true { return "存活" }
        if account.alive == false { return "失效" }
        return "未验"
    }
    private var borderColor: Color {
        if hasIssue { return Palette.danger }
        if account.active { return Palette.brand }
        return Palette.hairline
    }
    private var bg: Color {
        if hasIssue { return Palette.dangerSoft }
        if account.active { return Palette.surface }
        return Palette.bg
    }

    var body: some View {
        HStack(spacing: 0) {
            Rectangle()
                .fill(hasIssue ? Palette.danger : (account.active ? Palette.brand : Palette.hairline))
                .frame(width: 3)
            VStack(alignment: .leading, spacing: 6) {
                Button {
                    if !account.active && !busy { onSetCurrent() }
                } label: {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack(spacing: 6) {
                            Circle().fill(aliveColor).frame(width: 7, height: 7)
                            Text(title)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(Palette.textPrimary)
                                .lineLimit(1)
                            if account.active {
                                chip("当前", fg: Palette.onBrand, bg: Palette.brand)
                            }
                            if account.isTokenLogin() {
                                chip("Token", fg: Palette.warning, bg: Palette.warningSoft)
                            }
                            Spacer(minLength: 4)
                            chip(aliveLabel, fg: aliveColor, bg: aliveColor.opacity(0.12))
                        }
                        HStack(spacing: 6) {
                            Text(subline)
                                .font(.caption2)
                                .foregroundStyle(Palette.textSecondary)
                                .lineLimit(1)
                            Spacer(minLength: 4)
                            metaChip(account.payPassword.isEmpty ? "支付✗" : "支付✓", ok: !account.payPassword.isEmpty)
                            metaChip(account.consignPassword.isEmpty ? "寄售✗" : "寄售✓", ok: !account.consignPassword.isEmpty)
                        }
                        if hasIssue {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(account.issueHint)
                                    .font(.caption2)
                                    .foregroundStyle(Palette.danger)
                                    .fontWeight(.medium)
                                Text("到「设置寄售支付密码」改密后点「已修复」")
                                    .font(.caption2)
                                    .foregroundStyle(Palette.danger)
                            }
                            .padding(.horizontal, 8)
                            .padding(.vertical, 6)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(Color.white.opacity(0.55))
                            .overlay(
                                RoundedRectangle(cornerRadius: 8)
                                    .stroke(Palette.danger.opacity(0.35), lineWidth: 1)
                            )
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                HStack(spacing: 6) {
                    action("进 H5", enabled: true, onOpenH5)
                    action("设置寄售支付密码", enabled: true, onSettings)
                    action("验活", enabled: !busy, onVerify)
                    if hasIssue {
                        action("已修复", enabled: true, onClearIssue)
                    }
                    action("退出", enabled: !busy, onExit, danger: true)
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
        }
        .background(bg)
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .overlay(
            RoundedRectangle(cornerRadius: 10)
                .stroke(borderColor, lineWidth: (account.active || hasIssue) ? 1.5 : 1)
        )
    }

    private var subline: String {
        if account.isTokenLogin() {
            return account.uid > 0 ? "UID \(account.uid)" : account.displayLabel()
        }
        var parts: [String] = []
        if !account.phone.isEmpty { parts.append(account.phone) }
        if account.uid > 0 { parts.append("UID \(account.uid)") }
        return parts.isEmpty ? account.displayLabel() : parts.joined(separator: " · ")
    }

    private func chip(_ text: String, fg: Color, bg: Color) -> some View {
        Text(text)
            .font(.caption2.weight(.semibold))
            .foregroundStyle(fg)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(bg)
            .clipShape(Capsule())
    }

    private func metaChip(_ text: String, ok: Bool) -> some View {
        Text(text)
            .font(.caption2.weight(.medium))
            .foregroundStyle(ok ? Palette.success : Palette.danger)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(ok ? Palette.successSoft : Palette.dangerSoft)
            .overlay(
                RoundedRectangle(cornerRadius: 8)
                    .stroke((ok ? Palette.success : Palette.danger).opacity(0.35), lineWidth: 1)
            )
            .clipShape(RoundedRectangle(cornerRadius: 8))
    }

    private func action(
        _ title: String,
        enabled: Bool,
        _ handler: @escaping () -> Void,
        danger: Bool = false
    ) -> some View {
        Button(title, action: handler)
            .font(.caption.weight(.medium))
            .foregroundStyle(danger ? Palette.danger : Palette.textPrimary)
            .disabled(!enabled)
            .buttonStyle(.bordered)
            .tint(danger ? Palette.danger : Palette.brand)
            .controlSize(.small)
    }
}

// MARK: - Mode panes

struct ModePane: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                Group {
                    switch vm.techMode {
                    case .seg_snipe: SegSnipePane()
                    case .ring: RingPane()
                    case .recommend_lock: RecommendLockPane()
                    case .announce: AnnouncePane()
                    case .synth: SynthPane()
                    case .presale: PresalePane()
                    case .buy: BuyPane()
                    case .sell: SellPane()
                    case .precision: PrecisionPane()
                    case .batch: BatchPane()
                    case .sweep: SweepPane()
                    case .place: PlacePane()
                    case .query, .query_purchase, .query_consignment: QueryPane()
                    case .holdings: HoldingsPane(scrollsSelf: false)
                    case .market_push: MarketPushPane()
                    case .price_alert: PriceAlertPane()
                    case .announce_push: AnnouncePushPane()
                    case .discover_push: DiscoverPushPane()
                    case .nb_presale: NbPresalePane()
                    case .nb_synth: NbSynthPane()
                    case .nb_snipe: NbSnipePane()
                    case .ts_market: TsMarketPane()
                    case .ts_snipe: TsSnipePane()
                    case .ib_presale: IbPresalePane()
                    case .ib_snipe: IbSnipePane()
                    case .ib_sell: IbSellPane()
                    case .ib_query: IbQueryPane()
                    default: EmptyView()
                    }
                }
                .padding(.horizontal, Space.l)
                .padding(.vertical, Space.m)
                .padding(.bottom, Space.xl)
            }
            .scrollDismissesKeyboard(.interactively)
            .background(Palette.bg)
            ModeLogPanel()
        }
        .dismissKeyboardOnTap()
    }
}

struct AnnouncePane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(vm.isYearVip ? "年卡 · 公告锁不限次 · 本机直连" : (vm.isMonthVip ? "月卡 · 公告锁每日限次 · 本机直连" : "月卡/年卡可用 · 本机直连"))
                .font(.caption)
            Text("开放：北京时间 09:00–23:59 · 音频保活可锁屏").font(.caption2).foregroundStyle(.secondary)
            QuotaBanner(q: vm.announceQuota, label: "公告锁定")
            if !vm.announceQuota.openNow {
                Text("当前时段已关闭（\(vm.announceQuota.openHours)）").font(.caption).foregroundStyle(.orange)
            }
            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else {
            HStack(spacing: 8) {
                ModeChip(title: "普通下单", selected: vm.announceOrderMode == "single") { vm.announceOrderMode = "single" }
                ModeChip(title: "批量下单", selected: vm.announceOrderMode == "batch") { vm.announceOrderMode = "batch" }
            }
            if vm.announceOrderMode == "batch" {
                HStack(spacing: 8) {
                    TextField("钱包余额 ¥", text: $vm.announceMaxPrice).keyboardType(.decimalPad).fieldStyle()
                    TextField("数量", text: $vm.announceMaxCount).keyboardType(.numberPad).fieldStyle()
                }
            }
            StopStartButton(
                running: runner.isRunning(.announce),
                startTitle: "开始公告锁定（本地）",
                stopTitle: "停止公告锁定",
                enabled: vm.canAnnounce && (vm.announceQuota.unlimited || vm.announceQuota.remaining > 0) && vm.announceQuota.openNow,
                onStart: { vm.startAnnounce() },
                onStop: { runner.stop(.announce) }
            )
            }
        }
    }
}

struct SynthPane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    @State private var listExpanded = true
    var body: some View {
        VStack(alignment: .leading, spacing: Space.m) {
            QuotaBanner(q: vm.synthQuota, label: "抢合")
            Text("本地开火 · 抢合/抢购已内置易代理")
                .font(Typo.caption)
                .foregroundStyle(Palette.textSecondary)

            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else {
                Card(padding: Space.m) {
                    VStack(alignment: .leading, spacing: Space.m) {
                        if let sel = vm.selectedActivity, !listExpanded {
                            PickedBar(title: sel.name, subtitle: "#\(sel.id) · \(sel.startTime)", onClear: {
                                vm.clearSynthSelection(); listExpanded = true
                            })
                        } else {
                            SectionHeader(title: "选择活动", subtitle: "\(vm.activities.count) 条 · 点选后收起")
                            HStack(spacing: Space.s) {
                                TextField("搜索活动", text: $vm.activitySearch)
                                    .appFieldStyle()
                                Button {
                                    Task { await vm.refreshActivities(vm.activitySearch) }
                                } label: {
                                    Image(systemName: "arrow.clockwise")
                                        .foregroundStyle(Palette.accent)
                                        .frame(width: 44, height: 44)
                                        .background(
                                            Palette.accentSoft,
                                            in: RoundedRectangle(cornerRadius: Radius.m, style: .continuous)
                                        )
                                }
                                .buttonStyle(.plain)
                            }
                            if vm.activities.isEmpty {
                                EmptyState(title: "暂无活动", detail: "下拉刷新或换个关键词", systemImage: "calendar")
                            } else {
                                ForEach(vm.activities) { a in
                                    Button {
                                        vm.selectActivity(a); listExpanded = false
                                    } label: {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(a.name).font(Typo.label).foregroundStyle(Palette.textPrimary)
                                            Text("#\(a.id) · \(a.startTime)")
                                                .font(Typo.caption2)
                                                .foregroundStyle(Palette.textSecondary)
                                        }
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .padding(.vertical, Space.s)
                                    }
                                    .buttonStyle(.plain)
                                    if a.id != vm.activities.last?.id {
                                        Rectangle().fill(Palette.hairline).frame(height: 0.5)
                                    }
                                }
                            }
                        }
                    }
                }

                if vm.selectedActivity != nil {
                    Card(padding: Space.m) {
                        VStack(alignment: .leading, spacing: Space.m) {
                            if !vm.busyMsg.isEmpty {
                                Text(vm.busyMsg)
                                    .font(Typo.caption)
                                    .foregroundStyle(Palette.accent)
                            }
                            if !vm.channels.isEmpty {
                                SectionHeader(title: "通道")
                                ForEach(vm.channels) { ch in
                                    Button {
                                        vm.selectChannel(ch.id)
                                    } label: {
                                        HStack {
                                            Text(ch.name.isEmpty ? "通道 \(ch.id)" : ch.name)
                                                .font(Typo.caption)
                                                .foregroundStyle(Palette.textPrimary)
                                            Spacer()
                                            if vm.channelId == ch.id {
                                                Image(systemName: "checkmark.circle.fill")
                                                    .foregroundStyle(Palette.accent)
                                            }
                                        }
                                        .padding(Space.s)
                                        .background(
                                            vm.channelId == ch.id ? Palette.accentSoft : Palette.surfaceMuted,
                                            in: RoundedRectangle(cornerRadius: Radius.s, style: .continuous)
                                        )
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            if !vm.materials.isEmpty {
                                SectionHeader(title: "材料")
                                ForEach(vm.materials, id: \.albumId) { m in
                                    Toggle("\(m.name) (\(m.albumId))", isOn: Binding(
                                        get: { vm.checkedAlbums.contains(m.albumId) },
                                        set: { on in
                                            if on { vm.checkedAlbums.insert(m.albumId) }
                                            else { vm.checkedAlbums.remove(m.albumId) }
                                        }
                                    ))
                                    .font(Typo.caption)
                                    .tint(Palette.accent)
                                }
                            }
                            TimeFields(h: $vm.fireH, m: $vm.fireM, s: $vm.fireS)
                            SectionHeader(title: "模式")
                            HStack(spacing: Space.s) {
                                ModeChip(title: "纯本地", selected: vm.synthRoute == "direct") {
                                    vm.setSynthRoute("direct")
                                }
                                ModeChip(title: "本地+易代理", selected: vm.synthRoute == "proxy") {
                                    vm.setSynthRoute("proxy")
                                }
                            }
                            if vm.synthRoute == "proxy" {
                                Text("先抽\(ProxyPool.synthExtractN)条易代理，存活全上+本机并发；到点只开火不抽")
                                    .font(Typo.caption2)
                                    .foregroundStyle(Palette.textSecondary)
                            }
                            HStack(spacing: Space.s) {
                                ModeChip(title: "可批量", selected: vm.synthBatchChunk == 0 && vm.synthAllowBatch) {
                                    vm.setSynthBatchChunk(0)
                                }
                                ModeChip(title: "每次10", selected: vm.synthBatchChunk == 10) {
                                    vm.setSynthBatchChunk(10)
                                }
                                ModeChip(title: "每次1次", selected: vm.synthBatchChunk == 1 || (!vm.synthAllowBatch && vm.synthBatchChunk != 10)) {
                                    vm.setSynthBatchChunk(1)
                                }
                            }
                            AppTextField(
                                label: "数量",
                                text: $vm.synthQty,
                                keyboard: .numberPad
                            )
                            Text(
                                vm.synthRoute == "proxy"
                                    ? "提前 0.8s · 不限时(手动停) · 本机+易代理并发"
                                    : "提前 0.8s · 不限时(手动停) · 本机直连 sail-api"
                            )
                            .font(Typo.caption2)
                            .foregroundStyle(Palette.textSecondary)
                        }
                    }

                    StopStartButton(
                        running: runner.isRunning(.synth),
                        startTitle: {
                            let batch: String = {
                                if vm.synthBatchChunk == 10 { return "每次10" }
                                if vm.synthAllowBatch && vm.synthBatchChunk == 0 { return "批量" }
                                return "每次1"
                            }()
                            let route = vm.synthRoute == "proxy" ? "本机+易代理" : "纯本地"
                            return "开始抢合（\(route) · 数量\(vm.synthQty) · \(batch)）"
                        }(),
                        stopTitle: "停止抢合",
                        enabled: vm.synthQuota.unlimited || vm.synthQuota.remaining > 0,
                        onStart: { vm.startSynth() },
                        onStop: { runner.stop(.synth) }
                    )
                }
            }
        }
        .onAppear { if vm.activities.isEmpty { Task { await vm.refreshActivities("") } } }
    }
}

struct PresalePane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            QuotaBanner(q: vm.presaleQuota, label: "抢购")
            Text("本地开火 · T-160预存极验 · sales下单\(vm.presaleAutoPay ? " · 自动支付" : "")").font(.caption).foregroundStyle(.secondary)
            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else if let item = vm.presaleSelected {
                PickedBar(title: item.name, subtitle: "¥\(item.price) · #\(item.saleId)", onClear: { vm.clearPresaleSelection() })
                TimeFields(h: $vm.fireH, m: $vm.fireM, s: $vm.fireS)
                TextField("数量", text: $vm.presaleQty).keyboardType(.numberPad).fieldStyle()
                Toggle("自动支付（汇付钱包）", isOn: $vm.presaleAutoPay)
                if vm.presaleAutoPay { SecureField("支付密码", text: $vm.consignPwd).fieldStyle() }
                StopStartButton(
                    running: runner.isRunning(.presale),
                    startTitle: "开始抢购（本地）",
                    stopTitle: "停止抢购",
                    enabled: vm.presaleQuota.unlimited || vm.presaleQuota.remaining > 0,
                    onStart: { vm.startPresale() },
                    onStop: { runner.stop(.presale) }
                )
            } else {
                HStack {
                    Text("\(vm.presaleItems.count) 条发售").font(.caption)
                    Spacer()
                    Button { Task { await vm.refreshPresaleList() } } label: { Image(systemName: "arrow.clockwise") }
                }
                ForEach(vm.presaleItems) { p in
                    Button { vm.selectPresale(p) } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(p.name).font(.subheadline)
                                Text("#\(p.saleId) · \(p.startTime)").font(.caption2).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Text(String(format: "¥%.0f", p.price)).font(.caption.bold())
                        }
                    }
                    Divider()
                }
            }
        }
        .onAppear { if vm.presaleItems.isEmpty { Task { await vm.refreshPresaleList(silent: true) } } }
    }
}

struct BuyPane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(vm.buyAutoPay
                 ? "⚡ 本地开火 · 自动支付 · 音频保活可锁屏"
                 : "⚡ 本地开火 · 音频保活可锁屏")
                .font(.caption).foregroundStyle(.secondary)
            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else if vm.buyGid <= 0 {
                CollSearchBox(
                    query: Binding(get: { vm.collSearch }, set: { vm.searchColl($0) }),
                    hits: vm.collHits,
                    label: "搜索藏品",
                    onPick: { vm.pickColl($0, target: "buy") },
                    onFetchRecent: { vm.fetchRecentCollections(reset: true) },
                    onLoadMoreRecent: { vm.fetchRecentCollections(reset: false) },
                    recentLoading: vm.collRecentLoading,
                    recentHasMore: vm.collRecentHasMore,
                    searchMode: vm.collSearchMode
                )
            } else {
                PickedBar(title: vm.buyCname, subtitle: "GID \(vm.buyGid)", onClear: { vm.buyGid = 0; vm.buyCname = "" })
                TextField("目标价 ≤¥", text: $vm.buyPrice).keyboardType(.decimalPad).fieldStyle()
                TextField("数量", text: $vm.buyQty).keyboardType(.numberPad).fieldStyle()
                HStack {
                    ModeChip(title: "批量+普通", selected: vm.buyMode == "cross") { vm.buyMode = "cross" }
                    ModeChip(title: "普通", selected: vm.buyMode == "normal") { vm.buyMode = "normal" }
                    ModeChip(title: "纯批量", selected: vm.buyMode == "batch") { vm.buyMode = "batch" }
                }
                if vm.buyMode == "batch" {
                    HStack {
                        TextField("批购间隔", text: $vm.buyBatchInterval).keyboardType(.decimalPad).fieldStyle()
                        Text("秒（默认6）").font(.caption).foregroundStyle(.secondary)
                    }
                }
                Toggle("自动支付（汇付钱包）", isOn: $vm.buyAutoPay)
                if vm.buyAutoPay { SecureField("支付密码", text: $vm.buyPayPwd).fieldStyle() }
                StopStartButton(
                    running: runner.isRunning(.buy),
                    startTitle: "开始捡漏（本地）",
                    stopTitle: "停止捡漏",
                    enabled: vm.isVip,
                    onStart: { vm.startBuy() },
                    onStop: { runner.stop(.buy) }
                )
            }
        }
    }
}

struct RingPane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    @State private var showGuide = true
    private var pool: [IboxAccount] { vm.iboxAccounts.isEmpty ? [] : vm.iboxAccounts }
    private var targetN: Int { max(1, Int(vm.ringTargetBuys) ?? 1) }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("账号池全员(≤20) · 固定价×1 · 买家计次 · 进 H5 不杀任务")
                    .font(.caption2)
                    .foregroundStyle(Palette.textMuted)
                Spacer()
                Button("操作说明") { showGuide = true }
                    .font(.caption)
            }
            if vm.ringGid <= 0 {
                CollSearchBox(
                    query: Binding(get: { vm.collSearch }, set: { vm.searchColl($0) }),
                    hits: vm.collHits,
                    label: "搜索藏品",
                    onPick: { vm.pickColl($0, target: "ring") },
                    onFetchRecent: { vm.fetchRecentCollections(reset: true) },
                    onLoadMoreRecent: { vm.fetchRecentCollections(reset: false) },
                    recentLoading: vm.collRecentLoading,
                    recentHasMore: vm.collRecentHasMore,
                    searchMode: vm.collSearchMode
                )
            } else {
                PickedBar(title: vm.ringCname, subtitle: "GID \(vm.ringGid)", onClear: { vm.clearRingSelection() })
                TextField("求购价 ¥（固定）", text: $vm.ringPrice)
                    .keyboardType(.decimalPad)
                    .fieldStyle()
                    .disabled(runner.isRunning(.ring))
                TextField("每号买入次数 N", text: $vm.ringTargetBuys)
                    .keyboardType(.numberPad)
                    .fieldStyle()
                    .disabled(runner.isRunning(.ring))
                Text("数量 ×1（固定）").font(.caption).foregroundStyle(Palette.textMuted)
                if LocalLiveHoldGate.canUse(siteUsername: vm.siteUser?.username) {
                    Toggle("匹配求购：从低价往上翻页", isOn: $vm.ringScanFromLow)
                        .disabled(runner.isRunning(.ring))
                    if vm.ringScanFromLow {
                        Text("勾选后卖家匹配单从列表末页（低价）往首页翻，适合挂低价求购")
                            .font(.caption2)
                            .foregroundStyle(Palette.textMuted)
                    }
                }

                Text("账号就绪").font(.subheadline.weight(.semibold))
                if pool.isEmpty {
                    Text("暂无账号池，请到「上号」加号并填支付/寄售密码")
                        .font(.caption)
                        .foregroundStyle(Palette.danger)
                } else {
                    ForEach(pool.prefix(20)) { a in
                        let key = a.slotKey()
                        let hold = vm.ringHoldCounts[key]
                        let bought = vm.ringBuyCounts[key] ?? 0
                        let payOk = !a.payPassword.isEmpty
                        let consignOk = !a.consignPassword.isEmpty
                        VStack(alignment: .leading, spacing: 2) {
                            Text(a.displayLabel() + (a.isTokenLogin() ? " · Token" : ""))
                                .font(.caption.weight(.medium))
                            Text(
                                "支付密码\(payOk ? "✓" : "✗")  寄售密码\(consignOk ? "✓" : "✗")  持仓\(hold.map(String.init) ?? "-")  已买\(bought)/\(targetN)"
                            )
                            .font(.caption2)
                            .foregroundStyle(payOk && consignOk ? Palette.textSecondary : Palette.danger)
                        }
                        .padding(8)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .overlay(
                            RoundedRectangle(cornerRadius: 10)
                                .stroke(Palette.hairline, lineWidth: 1)
                        )
                    }
                    if pool.count > 20 {
                        Text("已截断：本功能最多 20 号").font(.caption2).foregroundStyle(Palette.danger)
                    }
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        filterChip("全部日志", selected: vm.ringLogFilter.isEmpty) {
                            vm.ringLogFilter = ""
                        }
                        ForEach(pool.prefix(20)) { a in
                            let label = a.displayLabel()
                            filterChip(label, selected: vm.ringLogFilter == label) {
                                vm.ringLogFilter = label
                            }
                        }
                    }
                }

                Button {
                    vm.probeRingHoldings()
                } label: {
                    Text(vm.ringProbing ? "探测中…" : "一键检测持仓")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                .disabled(runner.isRunning(.ring) || vm.ringProbing || vm.ringGid <= 0)

                StopStartButton(
                    running: runner.isRunning(.ring),
                    startTitle: "开始求购互刷",
                    stopTitle: "停止求购互刷",
                    enabled: vm.isVip,
                    onStart: { vm.startRing() },
                    onStop: { runner.stop(.ring) }
                )
                if runner.isRunning(.ring) {
                    Button {
                        Haptics.warn()
                        vm.stopAllTasks()
                    } label: {
                        Text("全部停止（含其它任务）")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                    }
                    .buttonStyle(.bordered)
                }
            }
        }
        .onAppear { vm.refreshIboxAccounts() }
        .sheet(isPresented: $showGuide) {
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        ringGuideStep("1. 准备账号", "到「上号」加好 2～20 个号，每个号都要填支付密码 + 寄售密码。")
                        ringGuideStep("2. 选藏品与参数", "搜索并选中藏品 → 填固定求购价 → 填每号买入次数 N。数量固定 ×1。")
                        ringGuideStep("3. 先检测持仓", "点「一键检测持仓」。至少要有一个号手里有货，才能开刷。")
                        ringGuideStep("4. 开始互刷", "有货号顶求购(价×1) → 买家自动付 → 持仓卖给这笔求购。")
                        ringGuideStep("5. 异常会立刻停", "支付/寄售密码错或交易原生报错时，会标红该号并马上停任务。")
                        ringGuideStep("6. 看过程", "下方日志可看过程；改完密码点「已修复」后再重跑。")
                        if LocalLiveHoldGate.canUse(siteUsername: vm.siteUser?.username) {
                            ringGuideStep("7. 低价匹配（可选）", "勾选「从低价往上翻页」后，卖家从求购列表末页往上找单，适合挂低价求购。")
                        }
                    }
                    .padding()
                }
                .navigationTitle("求购互刷 · 怎么用")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("知道了") { showGuide = false }
                    }
                }
            }
            .presentationDetents([.medium, .large])
        }
    }

    private func filterChip(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.caption2)
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(selected ? Palette.brand : Palette.surfaceMuted)
                .foregroundStyle(selected ? Palette.onBrand : Palette.textSecondary)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    private func ringGuideStep(_ title: String, _ body: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.textPrimary)
            Text(body).font(.caption).foregroundStyle(Palette.textMuted)
        }
    }
}

struct SellPane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("本地开火 · 需寄售密码").font(.caption).foregroundStyle(.secondary)
            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else if vm.sellGid <= 0 {
                CollSearchBox(
                    query: Binding(get: { vm.collSearch }, set: { vm.searchColl($0) }),
                    hits: vm.collHits,
                    label: "搜索藏品",
                    onPick: { vm.pickColl($0, target: "sell") },
                    onFetchRecent: { vm.fetchRecentCollections(reset: true) },
                    onLoadMoreRecent: { vm.fetchRecentCollections(reset: false) },
                    recentLoading: vm.collRecentLoading,
                    recentHasMore: vm.collRecentHasMore,
                    searchMode: vm.collSearchMode
                )
            } else {
                PickedBar(title: vm.sellCname, subtitle: "GID \(vm.sellGid)", onClear: { vm.sellGid = 0; vm.sellCname = "" })
                TextField("最低接受价 ≥¥", text: $vm.sellPrice).keyboardType(.decimalPad).fieldStyle()
                TextField("数量", text: $vm.sellQty).keyboardType(.numberPad).fieldStyle()
                SecureField("寄售密码", text: $vm.consignPwd).fieldStyle()
                Toggle("定时卖求购（到点立即执行）", isOn: $vm.sellTimed)
                if vm.sellTimed {
                    TimeFields(h: $vm.sellFireH, m: $vm.sellFireM, s: $vm.sellFireS)
                }
                StopStartButton(running: runner.isRunning(.sell), startTitle: "开始卖求购（本地）", stopTitle: "停止卖求购", enabled: vm.isVip, onStart: { vm.startSell() }, onStop: { runner.stop(.sell) })
            }
        }
    }
}

struct PlacePane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("本机直连 · 向市场挂求购单（advance-orders）").font(.caption).foregroundStyle(.secondary)
            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else if vm.placeGid <= 0 {
                CollSearchBox(
                    query: Binding(get: { vm.collSearch }, set: { vm.searchColl($0) }),
                    hits: vm.collHits,
                    label: "搜索藏品",
                    onPick: { vm.pickColl($0, target: "place") },
                    onFetchRecent: { vm.fetchRecentCollections(reset: true) },
                    onLoadMoreRecent: { vm.fetchRecentCollections(reset: false) },
                    recentLoading: vm.collRecentLoading,
                    recentHasMore: vm.collRecentHasMore,
                    searchMode: vm.collSearchMode
                )
            } else {
                PickedBar(title: vm.placeCname, subtitle: "GID \(vm.placeGid)", onClear: { vm.clearPlace() })
                TextField("求购单价 ¥", text: $vm.placePrice).keyboardType(.decimalPad).fieldStyle()
                TextField("数量", text: $vm.placeQty).keyboardType(.numberPad).fieldStyle()
                Toggle("下单后自动支付", isOn: $vm.placeAutoPay)
                if vm.placeAutoPay {
                    SecureField("支付密码", text: $vm.placePayPwd).fieldStyle()
                }
                Text("向市场挂求购单 · 填单价与数量")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity)
                Button {
                    vm.startPlace()
                } label: {
                    Text(vm.placeRunning || runner.isRunning(.place) ? "提交中…" : "确认顶求购")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .disabled(!vm.isVip || vm.placeRunning || runner.isRunning(.place))
            }
        }
    }
}

struct PrecisionPane: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("本地直连 · 搜藏品 → UUID/翻页选求购单 → 选持仓 → 精准卖出")
                .font(.caption).foregroundStyle(.secondary)
            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else if vm.precisionGid <= 0 {
                CollSearchBox(
                    query: Binding(get: { vm.collSearch }, set: { vm.searchColl($0) }),
                    hits: vm.collHits,
                    label: "搜索藏品",
                    onPick: { vm.pickColl($0, target: "precision") },
                    onFetchRecent: { vm.fetchRecentCollections(reset: true) },
                    onLoadMoreRecent: { vm.fetchRecentCollections(reset: false) },
                    recentLoading: vm.collRecentLoading,
                    recentHasMore: vm.collRecentHasMore,
                    searchMode: vm.collSearchMode
                )
            } else {
                PickedBar(title: vm.precisionCname, subtitle: "GID \(vm.precisionGid)", onClear: { vm.clearPrecision() })
                HStack(spacing: 8) {
                    TextField("求购订单号 orderUuid", text: $vm.precisionUuid).fieldStyle()
                    Button(vm.precisionUuidLoading ? "…" : "匹配") {
                        vm.searchPrecisionUuid()
                    }
                    .disabled(vm.precisionUuidLoading || vm.precisionUuid.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                if let o = vm.precisionSelectedOrder {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text("已匹配").font(.caption2).foregroundStyle(.green)
                            Text("¥\(o.price)").font(.headline)
                        }
                        Text(o.orderUuid.isEmpty ? "-" : o.orderUuid).font(.caption2).lineLimit(1)
                        Text("\(o.createdAt) · \(o.id)/\(o.orderRelationId)").font(.caption2).foregroundStyle(.secondary)
                    }
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.green.opacity(0.08))
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                }
                HStack {
                    Text("求购列表 第\(vm.precisionOrdersPage)页 · 共\(vm.precisionOrdersTotal)")
                        .font(.caption2).foregroundStyle(.secondary)
                    Spacer()
                    Button("上一页") { vm.loadPrecisionOrders(page: vm.precisionOrdersPage - 1) }
                        .disabled(vm.precisionOrdersPage <= 1 || vm.precisionOrdersLoading)
                        .font(.caption)
                    Button("下一页") { vm.loadPrecisionOrders(page: vm.precisionOrdersPage + 1) }
                        .disabled(vm.precisionOrdersPage * 20 >= vm.precisionOrdersTotal || vm.precisionOrdersLoading)
                        .font(.caption)
                    Button(vm.precisionOrdersLoading ? "…" : "刷新") { vm.loadPrecisionOrders(page: vm.precisionOrdersPage) }
                        .disabled(vm.precisionOrdersLoading)
                        .font(.caption)
                }
                if vm.precisionOrders.isEmpty && !vm.precisionOrdersLoading {
                    Text("暂无求购单").font(.caption).foregroundStyle(.secondary)
                } else {
                    ForEach(vm.precisionOrders) { o in
                        let sel = vm.precisionSelectedOrder?.id == o.id
                        Button { vm.selectPrecisionOrder(o) } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("¥\(o.price)").font(.subheadline.weight(.medium))
                                    Text(o.orderUuid.isEmpty ? "id=\(o.id)" : o.orderUuid)
                                        .font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                                    Text(o.createdAt).font(.caption2).foregroundStyle(.secondary)
                                }
                                Spacer()
                                Text(sel ? "已选" : "选择").font(.caption).foregroundStyle(.blue)
                            }
                        }
                        Divider()
                    }
                }
                if vm.precisionSelectedOrder != nil {
                    HStack {
                        Text("持仓").font(.caption).foregroundStyle(.secondary)
                        Spacer()
                        Button(
                            vm.precisionHoldingsLoading ? "加载中…" :
                                (vm.precisionHoldings.isEmpty ? "加载持仓" : "\(vm.precisionHoldings.count)件")
                        ) { vm.loadPrecisionHoldings() }
                        .disabled(vm.precisionHoldingsLoading)
                        .font(.caption)
                    }
                    ForEach(vm.precisionHoldings) { h in
                        let sel = h.id == vm.precisionSelectedHoldingId
                        Button { vm.precisionSelectedHoldingId = h.id } label: {
                            Text("\(h.name.isEmpty ? "#\(h.tokenId)" : h.name) (#\(h.id))")
                                .font(.subheadline.weight(sel ? .semibold : .regular))
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        Divider()
                    }
                    SecureField("寄售密码", text: $vm.consignPwd).fieldStyle()
                    if !vm.precisionResult.isEmpty {
                        let ok = vm.precisionResult.contains("成功") || vm.precisionResult.contains("已匹配")
                        let bad = vm.precisionResult.contains("失败") || vm.precisionResult.contains("错误") || vm.precisionResult.contains("未找到")
                        Text(vm.precisionResult)
                            .font(.caption)
                            .foregroundStyle(ok ? Color.green : (bad ? Color.red : Color.secondary))
                    }
                    let canPrecision = !vm.precisionRunning && vm.isVip
                        && vm.precisionSelectedOrder != nil
                        && vm.precisionSelectedHoldingId > 0
                    Button {
                        vm.doPrecisionSell()
                    } label: {
                        Text(vm.precisionRunning ? "执行中…" : "精准卖出（本地）")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(!canPrecision)
                    if !canPrecision && !vm.precisionRunning {
                        Text(
                            !vm.isVip ? "需 VIP 才能精准卖出"
                                : vm.precisionSelectedOrder == nil ? "请先匹配/选择求购单"
                                : vm.precisionSelectedHoldingId <= 0 ? "请先加载并点选一件持仓"
                                : ""
                        )
                        .font(.caption)
                        .foregroundStyle(Palette.textMuted)
                    }
                }
            }
        }
    }
}

struct BatchPane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("上架固定3.5s · 编号顺序").font(.caption).foregroundStyle(.secondary)
            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else if vm.batchGid <= 0 {
                CollSearchBox(
                    query: Binding(get: { vm.collSearch }, set: { vm.searchColl($0) }),
                    hits: vm.collHits,
                    label: "搜索藏品",
                    onPick: { vm.pickColl($0, target: "batch") },
                    onFetchRecent: { vm.fetchRecentCollections(reset: true) },
                    onLoadMoreRecent: { vm.fetchRecentCollections(reset: false) },
                    recentLoading: vm.collRecentLoading,
                    recentHasMore: vm.collRecentHasMore,
                    searchMode: vm.collSearchMode
                )
            } else {
                PickedBar(title: vm.batchCname, subtitle: "GID \(vm.batchGid)", onClear: { vm.batchGid = 0; vm.batchCname = "" })
                HStack {
                    ModeChip(title: "上架", selected: vm.batchAction == "list") { vm.batchAction = "list" }
                    ModeChip(title: "下架", selected: vm.batchAction == "unlist") { vm.batchAction = "unlist" }
                }
                if vm.batchAction == "list" {
                    TextField("上架价 ¥", text: $vm.batchPrice).keyboardType(.decimalPad).fieldStyle()
                    SecureField("寄售密码", text: $vm.consignPwd).fieldStyle()
                }
                TextField("数量(0=尽量全)", text: $vm.batchQty).keyboardType(.numberPad).fieldStyle()
                Toggle("安全模式 固定3.5s(编号顺序)", isOn: $vm.batchSafe)
                StopStartButton(
                    running: runner.isRunning(.batch),
                    startTitle: vm.batchAction == "unlist" ? "开始下架（本地）" : "开始上架（本地）",
                    stopTitle: "停止",
                    enabled: vm.isVip,
                    onStart: { vm.startBatch() },
                    onStop: { runner.stop(.batch) }
                )
            }
        }
    }
}

struct SweepPane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    private var maxP: Double { Double(vm.sweepMaxPrice) ?? 0 }
    private var qtyN: Int { Int(vm.sweepQty) ?? 1 }
    private var canStart: Bool {
        vm.sweepSeller != nil && !vm.sweepSelected.isEmpty && maxP > 0 && qtyN >= 1
    }
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("本地开火 · 点选暗号挂单定位卖家").font(.caption).foregroundStyle(.secondary)
                Spacer()
                Button(vm.sweepHelp ? "收起 ▲" : "怎么用？") { vm.sweepHelp.toggle() }.font(.caption)
            }
            if vm.sweepHelp {
                Text("1. 卖家在市场挂一个暗号藏品（可高价），并开放个人持仓\n2. 买家搜索暗号藏品 → 点选挂单 → 确认卖家昵称锁定\n3. 进入卖家仓库选分组；填最高接受价与数量后会自动勾选「有标价且≤最高价」的件\n4. 确认勾选后点「开始点对点」；只买已勾选件数")
                    .font(.caption2).foregroundStyle(.secondary)
            }
            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else if vm.sweepSeller == nil {
                if vm.sweepMarkerGid <= 0 {
                    CollSearchBox(
                        query: Binding(get: { vm.sweepMarkerSearch }, set: { vm.searchMarkerColl($0) }),
                        hits: vm.sweepMarkerHits,
                        label: "搜索暗号藏品",
                        onPick: { vm.pickColl($0, target: "sweepMarker") }
                    )
                } else {
                    PickedBar(title: vm.sweepMarkerCname, subtitle: "GID \(vm.sweepMarkerGid)") {
                        vm.clearSweepSeller()
                        vm.sweepMarkerGid = 0
                        vm.sweepMarkerCname = ""
                        vm.sweepMarkerOrders = []
                        vm.sweepMarkerSearch = ""
                    }
                    Text("市场挂单（价格降序，点选定位）").font(.caption).foregroundStyle(.secondary)
                    ForEach(Array(vm.sweepMarkerOrders.enumerated()), id: \.element.id) { idx, o in
                        Button { vm.pickMarkerOrder(o) } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("¥\(fmtPrice(o.price))  #\(o.tokenId.isEmpty ? "-" : o.tokenId)").font(.subheadline)
                                    Text(o.sellerName.isEmpty ? "卖家待解析" : o.sellerName).font(.caption2).foregroundStyle(.secondary)
                                }
                                Spacer()
                                Text("选择").font(.caption).foregroundStyle(.blue)
                            }
                        }
                        .buttonStyle(.plain)
                        Divider()
                        if idx == vm.sweepMarkerOrders.count - 1 {
                            Color.clear.frame(height: 1).onAppear { vm.loadMarkerOrders(reset: false) }
                        }
                    }
                    if vm.sweepMarkerLoading {
                        Text("加载中…").font(.caption).foregroundStyle(.secondary)
                    } else if vm.sweepMarkerOrders.isEmpty {
                        Text("暂无挂单").font(.caption).foregroundStyle(.secondary)
                    } else if !vm.sweepMarkerHasMore {
                        Text("没有更多").font(.caption).foregroundStyle(.secondary)
                    }
                }
            } else {
                HStack {
                    Text("已锁定卖家：\(vm.sweepSeller?.name ?? "未知")").font(.subheadline.bold()).foregroundStyle(.green)
                    Spacer()
                    Button("重选卖家") { vm.reselectSweepSeller() }.font(.caption)
                }
                HStack {
                    TextField("最高接受价 ¥", text: Binding(get: { vm.sweepMaxPrice }, set: { vm.setSweepPriceQty(maxPrice: $0) }))
                        .keyboardType(.decimalPad).fieldStyle()
                    TextField("数量 N", text: Binding(get: { vm.sweepQty }, set: { vm.setSweepPriceQty(qty: $0) }))
                        .keyboardType(.numberPad).fieldStyle().frame(width: 88)
                }
                Text("已选 \(vm.sweepSelected.count) / \(qtyN)" + (vm.sweepAutoSelectMsg.isEmpty ? "" : "  \(vm.sweepAutoSelectMsg)"))
                    .font(.caption).foregroundStyle(.secondary)
                if !vm.sweepWhGroups.isEmpty {
                    ForEach(vm.sweepWhGroups) { g in
                        Button { vm.selectWhGroup(g) } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(g.name.isEmpty ? "GID \(g.groupId)" : g.name).font(.subheadline)
                                Text("GID \(g.groupId) · \(g.count) 件").font(.caption2).foregroundStyle(.secondary)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(8)
                            .background(vm.sweepGid == g.groupId ? Color.primary.opacity(0.12) : Color(.systemGray6))
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                        }
                        .buttonStyle(.plain)
                    }
                } else if vm.sweepWhLoading && vm.sweepGid <= 0 {
                    Text("加载仓库分组…").font(.caption).foregroundStyle(.secondary)
                }
                if !vm.sweepCname.isEmpty {
                    Text("\(vm.sweepCname)  GID \(vm.sweepGid)").font(.subheadline.bold())
                }
                if vm.sweepGid > 0 {
                    ForEach(Array(vm.sweepWhItems.enumerated()), id: \.element.id) { idx, it in
                        SweepWhRow(
                            item: it,
                            selected: vm.sweepSelected.contains { $0.digitalCollectionId == it.digitalCollectionId },
                            maxP: maxP,
                            canToggle: {
                                let selected = vm.sweepSelected.contains { $0.digitalCollectionId == it.digitalCollectionId }
                                let over = it.hasPrice && maxP > 0 && it.price > maxP
                                return selected || (!over && vm.sweepSelected.count < qtyN)
                            }(),
                            autoSelecting: vm.sweepAutoSelecting,
                            onToggle: { vm.toggleWhItem(it) }
                        )
                        if idx == vm.sweepWhItems.count - 1 {
                            Color.clear.frame(height: 1).onAppear { vm.loadWarehouseItems(reset: false) }
                        }
                    }
                    if vm.sweepWhLoading {
                        Text("加载中…").font(.caption).foregroundStyle(.secondary)
                    } else if vm.sweepWhItems.isEmpty {
                        Text("该分组暂无持仓").font(.caption).foregroundStyle(.secondary)
                    } else if !vm.sweepWhHasMore {
                        Text("没有更多").font(.caption).foregroundStyle(.secondary)
                    }
                }
                Toggle("自动支付（汇付钱包）", isOn: $vm.sweepAutoPay)
                if vm.sweepAutoPay { SecureField("支付密码", text: $vm.sweepPayPwd).fieldStyle() }
                StopStartButton(
                    running: runner.isRunning(.sweep),
                    startTitle: "开始点对点（本地 · \(vm.sweepSelected.count)件）",
                    stopTitle: "停止",
                    enabled: vm.isVip && canStart,
                    onStart: { vm.startSweep() },
                    onStop: { runner.stop(.sweep) }
                )
            }
            if !vm.sweepHint.isEmpty {
                Text(vm.sweepHint).font(.caption).foregroundStyle(.red)
            }
        }
        .alert("确认卖家", isPresented: Binding(
            get: { vm.sweepSellerConfirm != nil },
            set: { if !$0 { vm.cancelSweepSellerConfirm() } }
        )) {
            Button("取消", role: .cancel) { vm.cancelSweepSellerConfirm() }
            Button("确认") { vm.confirmSweepSeller() }
        } message: {
            Text("定位到卖家：\(vm.sweepSellerConfirm?.name ?? "未知")，确认是 TA？")
        }
    }
    private func fmtPrice(_ p: Double) -> String {
        p.truncatingRemainder(dividingBy: 1) == 0 ? String(format: "%.0f", p) : String(format: "%.2f", p)
    }
}

private struct SweepWhRow: View {
    let item: SweepWhItem
    let selected: Bool
    let maxP: Double
    let canToggle: Bool
    let autoSelecting: Bool
    let onToggle: () -> Void
    private var over: Bool { item.hasPrice && maxP > 0 && item.price > maxP }
    var body: some View {
        Button {
            if canToggle && !autoSelecting { onToggle() }
        } label: {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: selected ? "checkmark.square.fill" : "square")
                    .foregroundStyle(selected ? Color.primary : .secondary)
                VStack(alignment: .leading, spacing: 2) {
                    Text("#\(item.tokenId.isEmpty ? "-" : item.tokenId)" + (item.hasPrice ? "  ¥\(fmtPrice(item.price))" : ""))
                        .font(.subheadline)
                        .opacity(over && !selected ? 0.4 : 1)
                    if !item.hasPrice {
                        Text("无标价，按上限约束").font(.caption2).foregroundStyle(.orange)
                    } else if over {
                        Text("高于最高接受价").font(.caption2).foregroundStyle(.secondary)
                    }
                }
                Spacer()
            }
        }
        .buttonStyle(.plain)
        .disabled(!canToggle || autoSelecting)
        Divider()
    }
    private func fmtPrice(_ p: Double) -> String {
        p.truncatingRemainder(dividingBy: 1) == 0 ? String(format: "%.0f", p) : String(format: "%.2f", p)
    }
}

struct QueryPane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(vm.techMode == .query_consignment || vm.queryKind == "consignment"
                 ? "查挂单数 · 深度翻页 + 价格分布"
                 : "查求购数 · 深度翻页 + 价格分布")
                .font(.caption).foregroundStyle(.secondary)
            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else if vm.queryGid <= 0 {
                CollSearchBox(
                    query: Binding(get: { vm.collSearch }, set: { vm.searchColl($0) }),
                    hits: vm.collHits,
                    label: "搜索藏品",
                    onPick: { vm.pickColl($0, target: "query") },
                    onFetchRecent: { vm.fetchRecentCollections(reset: true) },
                    onLoadMoreRecent: { vm.fetchRecentCollections(reset: false) },
                    recentLoading: vm.collRecentLoading,
                    recentHasMore: vm.collRecentHasMore,
                    searchMode: vm.collSearchMode
                )
            } else {
                PickedBar(title: vm.queryCname, subtitle: "GID \(vm.queryGid)", onClear: {
                    vm.queryGid = 0; vm.queryCname = ""
                    vm.queryTiers = []; vm.queryScanned = 0; vm.queryApiTotal = 0
                    vm.queryPages = 0; vm.queryActive = 0; vm.queryLocked = 0
                })
                if vm.techMode == .query {
                HStack {
                    ModeChip(title: "查求购数", selected: vm.queryKind == "purchase") { vm.queryKind = "purchase" }
                    ModeChip(title: "查挂单数", selected: vm.queryKind == "consignment") { vm.queryKind = "consignment" }
                }
                }
                Text("查询深度").font(.caption)
                LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 4), spacing: 6) {
                    ForEach(AppViewModel.queryDepths, id: \.self) { d in
                        ModeChip(title: "\(d)", selected: vm.queryDepth == d) { vm.queryDepth = d }
                    }
                }
                StopStartButton(
                    running: runner.isRunning(.query),
                    startTitle: "开始查询（本地）",
                    stopTitle: "停止查询",
                    enabled: vm.isVip,
                    onStart: { vm.startQuery() },
                    onStop: { vm.stopTask(.query) }
                )
                if runner.isRunning(.query) || vm.queryScanned > 0 || !vm.queryTiers.isEmpty {
                    LadderResultView(
                        kindLabel: vm.queryKind == "purchase" ? "求购" : "挂单",
                        running: runner.isRunning(.query),
                        scanned: vm.queryScanned,
                        apiTotal: vm.queryApiTotal,
                        pages: vm.queryPages,
                        tiers: vm.queryTiers,
                        active: vm.queryActive,
                        locked: vm.queryLocked,
                        progressMsg: vm.queryProgressMsg
                    )
                }
            }
        }
        .onAppear {
            if vm.techMode == .query_purchase { vm.queryKind = "purchase" }
            if vm.techMode == .query_consignment { vm.queryKind = "consignment" }
        }
    }
}


struct NbSynthPane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("提前0.8s · 本机+易代理抽10 · 材料自动选取（对齐 HAR newmerge）")
                .font(.caption).foregroundStyle(.secondary)
            if !vm.nbLoggedIn {
                Text("请先在账号页登录 NewBee").font(.caption).foregroundStyle(.secondary)
            } else if let item = vm.nbSynthSelected {
                PickedBar(
                    title: item.name,
                    subtitle: "ID \(item.id)" + (item.code.isEmpty ? "" : " · \(item.code)"),
                    onClear: { vm.clearNbSynthSelection() }
                )
                if !vm.nbSynthMaterials.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("材料（开火时自动选取）").font(.caption2).foregroundStyle(.secondary)
                        ForEach(Array(vm.nbSynthMaterials.enumerated()), id: \.offset) { _, m in
                            Text("\(m.name) · 需\(m.need) · 持有\(m.owned)")
                                .font(.caption2).foregroundStyle(.secondary)
                        }
                    }
                }
                TimeFields(h: $vm.fireH, m: $vm.fireM, s: $vm.fireS)
                TextField("数量", text: $vm.nbSynthQty).keyboardType(.numberPad).fieldStyle()
                if runner.isRunning(.nbSynth) {
                    Button(role: .destructive) { runner.stop(.nbSynth) } label: {
                        Text("停止 NB 抢合").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                } else {
                    Button { vm.startNbSynth(immediate: false) } label: {
                        Text("定时抢合（提前0.8s · 本机+易代理）").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(!vm.isVip)
                    Button { vm.startNbSynth(immediate: true) } label: {
                        Text("立即开火").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                    .disabled(!vm.isVip)
                }
            } else {
                HStack {
                    ModeChip(title: "限时", selected: vm.nbSynthBfType == 0) {
                        vm.nbSynthBfType = 0
                        Task { await vm.refreshNbSynthList() }
                    }
                    ModeChip(title: "常驻", selected: vm.nbSynthBfType == 1) {
                        vm.nbSynthBfType = 1
                        Task { await vm.refreshNbSynthList() }
                    }
                }
                HStack {
                    TextField("搜索", text: $vm.nbSynthSearch).fieldStyle()
                    Button { Task { await vm.refreshNbSynthList() } } label: {
                        Image(systemName: "arrow.clockwise")
                    }
                }
                Text("\(vm.nbSynthItems.count) 条活动").font(.caption)
                ForEach(vm.nbSynthItems) { p in
                    Button { vm.selectNbSynth(p) } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(p.name).font(.subheadline)
                                Text("ID \(p.id) · \(p.startTime)").font(.caption2).foregroundStyle(.secondary)
                            }
                            Spacer()
                        }
                    }
                    Divider()
                }
            }
        }
        .onAppear {
            if vm.nbLoggedIn && vm.nbSynthItems.isEmpty {
                Task { await vm.refreshNbSynthList(silent: true) }
            }
        }
    }
}

struct NbPresalePane: View {

    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("高峰1分钟高并发 → 单线程300ms拖尾 → 代理耗尽补抽 → 最长20min\(vm.nbPresaleAutoPay ? " · 自动支付" : "")").font(.caption).foregroundStyle(.secondary)
            if let item = vm.nbPresaleSelected {
                PickedBar(title: item.name, subtitle: "¥\(item.price) · pid \(item.pid)", onClear: { vm.clearNbPresaleSelection() })
                TimeFields(h: $vm.fireH, m: $vm.fireM, s: $vm.fireS)
                HStack {
                    TextField("数量", text: $vm.nbPresaleQty).keyboardType(.numberPad).fieldStyle()
                    WorkerPicker(workers: $vm.workers) { vm.setWorkers($0) }
                }
                if let lim = item.limit, lim > 0 {
                    Text("限购 \(lim) · 高峰\(vm.workers)线程").font(.caption2).foregroundStyle(.secondary)
                }
                Toggle("自动支付（汇付）", isOn: $vm.nbPresaleAutoPay)
                if vm.nbPresaleAutoPay { SecureField("支付密码", text: $vm.nbPresalePayPwd).fieldStyle() }
                StopStartButton(
                    running: runner.isRunning(.nbPresale),
                    startTitle: "开始 NB 抢购（高峰\(vm.workers)线程）",
                    stopTitle: "停止 NB 抢购",
                    enabled: vm.isVip,
                    onStart: { vm.startNbPresale() },
                    onStop: { runner.stop(.nbPresale) }
                )
            } else {
                HStack {
                    Text("\(vm.nbPresaleItems.count) 条首发").font(.caption)
                    Spacer()
                    Button { Task { await vm.refreshNbPresaleList() } } label: { Image(systemName: "arrow.clockwise") }
                }
                ForEach(vm.nbPresaleItems) { p in
                    Button { vm.selectNbPresale(p) } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(p.name).font(.subheadline)
                                Text("pid \(p.pid) · \(p.startTime)").font(.caption2).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Text(String(format: "¥%.0f", p.price)).font(.caption.bold())
                        }
                    }
                    Divider()
                }
            }
        }
        .onAppear { if vm.nbPresaleItems.isEmpty { Task { await vm.refreshNbPresaleList(silent: true) } } }
    }
}

struct NbSnipePane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("本地开火 · 盯盘地板 → fast/batch/cross").font(.caption).foregroundStyle(.secondary)
            if vm.nbSnipePid <= 0 {
                TextField("搜索商品", text: Binding(get: { vm.nbSnipeSearch }, set: { vm.searchNbSnipe($0) })).fieldStyle()
                if vm.nbSnipeHits.isEmpty {
                    Text(vm.nbSnipeSearch.isEmpty ? "输入关键词搜索" : "无匹配").font(.caption).foregroundStyle(.secondary)
                } else {
                    ForEach(vm.nbSnipeHits) { h in
                        Button { vm.pickNbSnipe(h) } label: {
                            VStack(alignment: .leading) {
                                Text(h.name).font(.subheadline)
                                Text("PID \(h.id)" + (h.floor.isEmpty ? "" : " · 地板 \(h.floor)")).font(.caption2).foregroundStyle(.secondary)
                            }.frame(maxWidth: .infinity, alignment: .leading)
                        }
                        Divider()
                    }
                }
            } else {
                PickedBar(title: vm.nbSnipeName, subtitle: "PID \(vm.nbSnipePid)", onClear: { vm.clearNbSnipeSelection() })
                HStack {
                    ModeChip(title: "快捷", selected: vm.nbSnipeMode == "fast") { vm.nbSnipeMode = "fast" }
                    ModeChip(title: "批量", selected: vm.nbSnipeMode == "batch") { vm.nbSnipeMode = "batch" }
                    ModeChip(title: "交叉", selected: vm.nbSnipeMode == "cross") { vm.nbSnipeMode = "cross" }
                }
                Text(nbModeTip).font(.caption2).foregroundStyle(.secondary)
                HStack {
                    TextField("目标价 ≤¥", text: $vm.nbSnipePrice).keyboardType(.decimalPad).fieldStyle()
                    TextField("数量", text: $vm.nbSnipeQty).keyboardType(.numberPad).frame(width: 88).fieldStyle()
                }
                Toggle("自动支付（汇付）", isOn: $vm.nbSnipeAutoPay)
                if vm.nbSnipeAutoPay { SecureField("支付密码", text: $vm.nbSnipePayPwd).fieldStyle() }
                StopStartButton(running: runner.isRunning(.nbSnipe), startTitle: "开始捡漏（本地）", stopTitle: "停止 NB 捡漏", enabled: vm.isVip, onStart: { vm.startNbSnipe() }, onStop: { runner.stop(.nbSnipe) })
            }
        }
    }
    private var nbModeTip: String {
        switch vm.nbSnipeMode {
        case "fast": return "快捷：地板达标后 fastBuy，间隔 1s"
        case "batch": return "批量：batchBuy（汇付140），间隔 2s"
        default: return "交叉：批量→快捷→快捷→批量…，间隔 1s"
        }
    }
}

struct TsMarketPane: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("搜索市场 · 点选可带入捡漏").font(.caption).foregroundStyle(.secondary)
            TextField("搜索商品 / GID", text: Binding(
                get: { vm.tsMarketSearch },
                set: { vm.searchTsMarket($0, forSnipe: false) }
            )).fieldStyle()
            if vm.tsMarketHits.isEmpty {
                Text(vm.tsMarketSearch.isEmpty ? "输入关键词搜索" : "无匹配").font(.caption).foregroundStyle(.secondary)
            } else {
                ForEach(vm.tsMarketHits) { h in
                    HStack {
                        Button {
                            vm.pickTsSnipe(h)
                            vm.techMode = .ts_snipe
                        } label: {
                            VStack(alignment: .leading) {
                                Text(h.name).font(.subheadline)
                                Text("GID \(h.id)" + (h.floor.isEmpty ? "" : " · 地板 \(h.floor)"))
                                    .font(.caption2).foregroundStyle(.secondary)
                            }.frame(maxWidth: .infinity, alignment: .leading)
                        }
                        Button("地板") { vm.refreshTsMarketFloor(h) }
                            .font(.caption2)
                    }
                    Divider()
                }
            }
        }
    }
}

struct TsSnipePane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("本地开火 · 盯盘地板 → 批量(有则) / 快捷 → 汇付支付").font(.caption).foregroundStyle(.secondary)
            if vm.tsSnipeGid <= 0 {
                TextField("搜索商品 / GID", text: Binding(
                    get: { vm.tsSnipeSearch },
                    set: { vm.searchTsMarket($0, forSnipe: true) }
                )).fieldStyle()
                if vm.tsSnipeHits.isEmpty {
                    Text(vm.tsSnipeSearch.isEmpty ? "输入关键词搜索" : "无匹配").font(.caption).foregroundStyle(.secondary)
                } else {
                    ForEach(vm.tsSnipeHits) { h in
                        Button { vm.pickTsSnipe(h) } label: {
                            VStack(alignment: .leading) {
                                Text(h.name).font(.subheadline)
                                Text("GID \(h.id)" + (h.floor.isEmpty ? "" : " · 地板 \(h.floor)"))
                                    .font(.caption2).foregroundStyle(.secondary)
                            }.frame(maxWidth: .infinity, alignment: .leading)
                        }
                        Divider()
                    }
                }
            } else {
                PickedBar(
                    title: vm.tsSnipeName,
                    subtitle: "GID \(vm.tsSnipeGid)" + (vm.tsSnipeBatchPay ? " · 批量开x\(vm.tsSnipeBatchNum)" : " · 仅快捷"),
                    onClear: { vm.clearTsSnipeSelection() }
                )
                HStack {
                    ModeChip(title: "自动", selected: vm.tsSnipeMode == "auto") { vm.tsSnipeMode = "auto" }
                    ModeChip(title: "快捷", selected: vm.tsSnipeMode == "fast") { vm.tsSnipeMode = "fast" }
                    ModeChip(title: "批量", selected: vm.tsSnipeMode == "batch") { vm.tsSnipeMode = "batch" }
                }
                Text(tsModeTip).font(.caption2).foregroundStyle(.secondary)
                HStack {
                    TextField("目标价 ≤¥", text: $vm.tsSnipePrice).keyboardType(.decimalPad).fieldStyle()
                    TextField("数量", text: $vm.tsSnipeQty).keyboardType(.numberPad).frame(width: 88).fieldStyle()
                }
                Toggle("自动支付（汇付）", isOn: $vm.tsSnipeAutoPay)
                if vm.tsSnipeAutoPay { SecureField("支付密码", text: $vm.tsSnipePayPwd).fieldStyle() }
                StopStartButton(
                    running: runner.isRunning(.tsSnipe),
                    startTitle: "开始捡漏（本地）",
                    stopTitle: "停止矩星捡漏",
                    enabled: vm.isVip,
                    onStart: { vm.startTsSnipe() },
                    onStop: { runner.stop(.tsSnipe) }
                )
            }
        }
    }
    private var tsModeTip: String {
        switch vm.tsSnipeMode {
        case "fast": return "快捷：fastOrderNew，间隔 1s"
        case "batch": return "批量：batchBuy，未开启则回落快捷，间隔 2s"
        default: return "自动：商品开批量则 batch，否则 fast；批量失败回落快捷"
        }
    }
}

struct IbPresalePane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("提前0.8s · CreateOrder · \(vm.ibRoute == "proxy" ? "本机+易代理" : "纯本机")\(vm.ibPresaleAutoPay ? " · 自动支付" : "")")
                .font(.caption).foregroundStyle(Palette.textMuted)
            HStack {
                ModeChip(title: "纯本机", selected: vm.ibRoute == "direct") { vm.setIbRoute("direct") }
                ModeChip(title: "本机+易代理", selected: vm.ibRoute == "proxy") { vm.setIbRoute("proxy") }
            }
            if let item = vm.ibPresaleSelected {
                PickedBar(
                    title: item.name,
                    subtitle: "¥\(item.price) · id \(item.id)" + (item.batchId > 0 ? " · batch \(item.batchId)" : " · 无batch"),
                    onClear: { vm.clearIbPresaleSelection() }
                )
                TimeFields(h: $vm.fireH, m: $vm.fireM, s: $vm.fireS)
                TextField("数量", text: $vm.ibPresaleQty).keyboardType(.numberPad).fieldStyle()
                Toggle("自动支付（汇付）", isOn: $vm.ibPresaleAutoPay)
                if vm.ibPresaleAutoPay { SecureField("支付密码", text: $vm.ibPresalePayPwd).fieldStyle() }
                StopStartButton(
                    running: runner.isRunning(.ibPresale),
                    startTitle: vm.ibRoute == "proxy" ? "开始抢购（本机+易代理）" : "开始抢购（纯本机）",
                    stopTitle: "停止 ibPro 抢购",
                    enabled: vm.isVip,
                    onStart: { vm.startIbPresale() },
                    onStop: { runner.stop(.ibPresale) }
                )
            } else {
                HStack {
                    Text("\(vm.ibPresaleItems.count) 条发售").font(.caption)
                    Spacer()
                    Button { Task { await vm.refreshIbPresaleList() } } label: { Image(systemName: "arrow.clockwise") }
                }
                ForEach(vm.ibPresaleItems) { p in
                    Button { vm.selectIbPresale(p) } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(p.name).font(.subheadline)
                                Text("id \(p.id)" + (p.batchId > 0 ? " · b\(p.batchId)" : " · 无batch") + " · \(p.startTime)")
                                    .font(.caption2).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Text(p.price.isEmpty ? "" : "¥\(p.price)").font(.caption.bold())
                        }
                    }
                    Divider()
                }
            }
        }
        .onAppear { if vm.ibPresaleItems.isEmpty { Task { await vm.refreshIbPresaleList(silent: true) } } }
    }
}

struct IbSnipePane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("本机批量 batchBuy · 跳过盯盘 · 间隔可调")
                .font(.caption).foregroundStyle(Palette.textMuted)
            if vm.ibSnipeGid <= 0 {
                TextField("搜索商品 / ID", text: Binding(
                    get: { vm.ibSnipeSearch },
                    set: { vm.searchIbSnipe($0) }
                )).fieldStyle()
                if vm.ibSnipeHits.isEmpty {
                    Text(vm.ibSnipeSearch.isEmpty ? "输入关键词搜索" : "无匹配").font(.caption).foregroundStyle(.secondary)
                } else {
                    ForEach(vm.ibSnipeHits) { h in
                        Button { vm.pickIbSnipe(h) } label: {
                            VStack(alignment: .leading) {
                                Text(h.name).font(.subheadline)
                                Text("ID \(h.id)" + (h.floor.isEmpty ? "" : " · 地板 \(h.floor)")).font(.caption2).foregroundStyle(.secondary)
                            }.frame(maxWidth: .infinity, alignment: .leading)
                        }
                        Divider()
                    }
                }
            } else {
                PickedBar(title: vm.ibSnipeName, subtitle: "ID \(vm.ibSnipeGid)", onClear: { vm.clearIbSnipeSelection() })
                HStack {
                    TextField("目标价 ≤¥", text: $vm.ibSnipePrice).keyboardType(.decimalPad).fieldStyle()
                    TextField("数量", text: $vm.ibSnipeQty).keyboardType(.numberPad).frame(width: 88).fieldStyle()
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text("间隔 \(Int(vm.ibSnipeIntervalMs)) ms").font(.caption).foregroundStyle(Palette.textMuted)
                    Slider(value: $vm.ibSnipeIntervalMs, in: 120...2000, step: 10)
                }
                Toggle("自动支付（汇付）", isOn: $vm.ibSnipeAutoPay)
                if vm.ibSnipeAutoPay { SecureField("支付密码", text: $vm.ibSnipePayPwd).fieldStyle() }
                StopStartButton(
                    running: runner.isRunning(.ibSnipe),
                    startTitle: "开始批量捡漏（本机）",
                    stopTitle: "停止 ibPro 捡漏",
                    enabled: vm.isVip,
                    onStart: { vm.startIbSnipe() },
                    onStop: { runner.stop(.ibSnipe) }
                )
            }
        }
    }
}

struct IbSellPane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("求购列表 → 锁仓 getSellCollectionInfo → sell · 对齐官方「以求购价售出」")
                .font(.caption).foregroundStyle(Palette.textMuted)
            if !vm.ibLoggedIn {
                Text("请先登录 ibPro").font(.caption).foregroundStyle(.secondary)
                NavigationLink("登录 ibPro") { IbLoginScreen() }
            } else if vm.ibSnipeGid <= 0 {
                Text("请先搜索并选择藏品，再回本页开卖").font(.caption).foregroundStyle(.secondary)
                TextField("搜索商品 / ID", text: Binding(
                    get: { vm.ibSnipeSearch },
                    set: { vm.searchIbSnipe($0) }
                )).fieldStyle()
                ForEach(vm.ibSnipeHits) { h in
                    Button { vm.pickIbSnipe(h) } label: {
                        Text("\(h.name) · ID \(h.id)").font(.subheadline)
                    }
                    Divider()
                }
            } else {
                PickedBar(title: vm.ibSnipeName, subtitle: "ID \(vm.ibSnipeGid)", onClear: { vm.clearIbSnipeSelection() })
                HStack {
                    TextField("最低价 ≥¥", text: $vm.ibSellMinPrice).keyboardType(.decimalPad).fieldStyle()
                    TextField("数量", text: $vm.ibSellQty).keyboardType(.numberPad).frame(width: 88).fieldStyle()
                }
                SecureField("支付密码（必填）", text: $vm.ibSellPayPwd).fieldStyle()
                Toggle("定时卖求购", isOn: $vm.ibSellTimed)
                if vm.ibSellTimed {
                    TimeFields(h: $vm.ibSellFireH, m: $vm.ibSellFireM, s: $vm.ibSellFireS)
                }
                StopStartButton(
                    running: runner.isRunning(.ibSell),
                    startTitle: "开始卖求购（本地）",
                    stopTitle: "停止卖求购",
                    enabled: vm.isVip,
                    onStart: { vm.startIbSell() },
                    onStop: { runner.stop(.ibSell) }
                )
            }
        }
    }
}

struct IbQueryPane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("查挂单 · 翻页汇总价位分布")
                .font(.caption).foregroundStyle(Palette.textMuted)
            if vm.ibSnipeGid <= 0 {
                TextField("搜索商品 / ID", text: Binding(
                    get: { vm.ibSnipeSearch },
                    set: { vm.searchIbSnipe($0) }
                )).fieldStyle()
                ForEach(vm.ibSnipeHits) { h in
                    Button { vm.pickIbSnipe(h) } label: {
                        Text("\(h.name) · ID \(h.id)").font(.subheadline)
                    }
                    Divider()
                }
            } else {
                PickedBar(title: vm.ibSnipeName, subtitle: "ID \(vm.ibSnipeGid)", onClear: { vm.clearIbSnipeSelection() })
                Stepper("扫描深度 \(vm.ibQueryDepth)", value: $vm.ibQueryDepth, in: 20...2000, step: 20)
                StopStartButton(
                    running: runner.isRunning(.ibQuery),
                    startTitle: "开始查挂单",
                    stopTitle: "停止查询",
                    enabled: vm.isVip,
                    onStart: { vm.startIbQuery() },
                    onStop: { runner.stop(.ibQuery) }
                )
            }
        }
    }
}

// MARK: - 全盘捡漏 / 推荐锁定 / 推送 / 持仓

struct SegSnipePane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("扫板块地板 · 相对启动基线跌幅达标后下单 · 成功自动停 · 音频保活可锁屏")
                .font(.caption).foregroundStyle(.secondary)
            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else {
            Group {
            HStack {
                Text("选择板块").font(.subheadline.bold())
                Spacer()
                Button(vm.segSnipeSegmentsLoading ? "加载中…" : "刷新板块") {
                    Task { await vm.loadSegSnipeSegments(silent: false) }
                }.font(.caption).disabled(vm.segSnipeSegmentsLoading || runner.isRunning(.segSnipe))
            }
            if vm.segSnipeSegments.isEmpty {
                Text("暂无板块，点「刷新板块」").font(.caption).foregroundStyle(.secondary)
            } else {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 3), spacing: 6) {
                    ForEach(vm.segSnipeSegments) { seg in
                        ModeChip(title: seg.name, selected: vm.segSnipeSegmentId == seg.id) {
                            if !runner.isRunning(.segSnipe) { vm.selectSegSnipe(seg) }
                        }
                    }
                }
            }
            if !vm.segSnipeSegmentName.isEmpty {
                Text("当前：\(vm.segSnipeSegmentName)").font(.caption2).foregroundStyle(.secondary)
            }
            HStack {
                TextField("间隔秒", text: $vm.segSnipeIntervalSec).keyboardType(.decimalPad).fieldStyle()
                TextField("跌幅%", text: $vm.segSnipeDropPct).keyboardType(.decimalPad).fieldStyle()
            }
            HStack {
                TextField("数量", text: $vm.segSnipeQty).keyboardType(.numberPad).fieldStyle()
                TextField("成功上限", text: $vm.segSnipeMaxSuccess).keyboardType(.numberPad).fieldStyle()
            }
            TextField("最高买入价（可选）", text: $vm.segSnipeMaxPrice).keyboardType(.decimalPad).fieldStyle()
            Toggle("自动支付（汇付）", isOn: $vm.segSnipeAutoPay)
                .disabled(runner.isRunning(.segSnipe))
            if vm.segSnipeAutoPay {
                SecureField("支付密码", text: $vm.segSnipePayPwd).fieldStyle()
                    .disabled(runner.isRunning(.segSnipe))
            }
            StopStartButton(
                running: runner.isRunning(.segSnipe),
                startTitle: "开始全盘捡漏",
                stopTitle: "停止全盘捡漏",
                enabled: vm.isVip && vm.segSnipeSegmentId >= 0,
                onStart: { vm.startSegSnipe() },
                onStop: { vm.stopTask(.segSnipe) }
            )
            }
            }
        }
        .onAppear { if vm.segSnipeSegments.isEmpty { Task { await vm.loadSegSnipeSegments(silent: true) } } }
    }
}

struct RecommendLockPane: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("约300ms 扫发现趋势（同公告锁）· 上新批量锁该图 · 出支付链接 · 月/年卡 · 日志实时")
                .font(.caption).foregroundStyle(.secondary)
            if !vm.iboxLoggedIn {
                IboxLoginCard()
            } else {
            TextField("批量数量", text: $vm.recommendLockQty).keyboardType(.numberPad).fieldStyle()
                .disabled(runner.isRunning(.recommendLock))
            TextField("最高单价（可选，空=用地板，≥11）", text: $vm.recommendLockMaxPrice).keyboardType(.decimalPad).fieldStyle()
                .disabled(runner.isRunning(.recommendLock))
            StopStartButton(
                running: runner.isRunning(.recommendLock),
                startTitle: "开始推荐锁定",
                stopTitle: "停止推荐锁定",
                enabled: vm.canAnnounce,
                onStart: { vm.startRecommendLock() },
                onStop: { vm.stopTask(.recommendLock) }
            )
            }
        }
    }
}

struct PushWatchHeader: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    let kind: String
    let subtitle: String
    private var enabled: Bool {
        switch kind {
        case "price": return vm.pushPriceEnabled
        case "announce": return vm.pushAnnounceEnabled
        case "discover": return vm.pushDiscoverEnabled
        default: return vm.pushMarketEnabled
        }
    }
    private var titleOn: String {
        switch kind {
        case "price": return "单图预警监视中"
        case "announce": return "公告推送中"
        case "discover": return "发现趋势推送中"
        default: return "全图异动监视中"
        }
    }
    private var stopKind: TaskKind {
        switch kind {
        case "price": return .priceAlert
        case "announce": return .announcePush
        case "discover": return .discoverPush
        default: return .marketPush
        }
    }
    private var isRunning: Bool {
        switch kind {
        case "announce": return runner.isRunning(.announcePush)
        case "discover": return runner.isRunning(.discoverPush)
        default: return runner.isRunning(.marketPush) && enabled
        }
    }
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(enabled ? (isRunning ? titleOn : "\(titleOn)（待启动）") : titleOn.replacingOccurrences(of: "中", with: "未开"))
                        .font(.subheadline.bold())
                    Text(subtitle).font(.caption2).foregroundStyle(.secondary)
                }
                Spacer()
                Toggle("", isOn: Binding(
                    get: { enabled },
                    set: { vm.setPushWatchEnabled($0, kind: kind) }
                )).labelsHidden().disabled(!vm.isVip)
            }
            HStack(spacing: 8) {
                Button(vm.pushWatchLoading ? "同步中…" : "同步网站配置") {
                    Task { await vm.refreshPushWatchConfig(silent: false) }
                }.buttonStyle(.bordered).font(.caption).disabled(vm.pushWatchLoading)
                if enabled && isRunning {
                    Button("停止本路") {
                        if kind == "market" || kind == "price" {
                            vm.setPushWatchEnabled(false, kind: kind)
                        } else {
                            runner.stop(stopKind)
                            vm.setPushWatchEnabled(false, kind: kind)
                        }
                    }.buttonStyle(.borderedProminent).tint(.red).font(.caption)
                }
            }
            Text("微信推送（WxPusher UID）").font(.caption.bold())
            TextField("UID（网站绑定过可自动同步）", text: $vm.pushWxUid).fieldStyle()
            Button("绑定微信 UID") { vm.bindPushWx() }
                .buttonStyle(.bordered).frame(maxWidth: .infinity).font(.caption)
        }
        .padding(10).background(Color(.systemGray6)).clipShape(RoundedRectangle(cornerRadius: 10))
    }
}

struct MarketPushPane: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("本机 30s 扫行情 · 关注藏品成交≥5 / 1h±15% · 系统通知 + 微信")
                .font(.caption).foregroundStyle(.secondary)
            if !vm.siteLoggedIn {
                Text("请先登录网站会员").font(.caption).foregroundStyle(.orange)
            } else {
            PushWatchHeader(kind: "market", subtitle: "仅控制全图异动 · 与单图预警开关独立 · 需登录 iBox")
            Text("关注列表 · \(vm.pushFollows.count)").font(.subheadline.bold())
            TextField("搜索藏品并关注", text: Binding(
                get: { vm.pushFollowSearch },
                set: { v in vm.pushFollowSearch = v; vm.searchColl(v) }
            )).fieldStyle()
            if !vm.collHits.isEmpty && !vm.pushFollowSearch.isEmpty {
                ForEach(vm.collHits.prefix(8)) { hit in
                    Button { vm.togglePushFollow(hit) } label: {
                        HStack {
                            Text(hit.name).font(.caption).lineLimit(1)
                            Spacer()
                            Text("关注/取消").font(.caption2).foregroundStyle(.blue)
                        }
                    }
                    Divider()
                }
            }
            ForEach(Array(vm.pushFollows.prefix(40))) { f in
                let blocked = vm.pushBlocks.contains { $0.groupId == f.groupId }
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(f.groupName).font(.caption).lineLimit(1)
                        Text("GID \(f.groupId)").font(.caption2).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button(blocked ? "取消屏蔽" : "屏蔽") { vm.togglePushBlock(groupId: f.groupId, groupName: f.groupName) }
                        .font(.caption2)
                    Button("取消") { vm.togglePushFollow(CollHit(id: f.groupId, name: f.groupName)) }
                        .font(.caption2).foregroundStyle(.red)
                }
                Divider()
            }
            if vm.pushFollows.isEmpty {
                Text("暂无关注 · 与网站 /follow 同步").font(.caption2).foregroundStyle(.secondary)
            }
            }
        }
        .onAppear { Task { await vm.refreshPushWatchConfig(silent: true) } }
    }
}

struct PriceAlertPane: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(vm.pushAlertDraftGid > 0
                 ? "设置该图上涨/下跌线 · 保存后由本机监视触发"
                 : "搜索选图 → 进入该图预警页 · 系统通知 + 微信")
                .font(.caption).foregroundStyle(.secondary)
            if !vm.siteLoggedIn {
                Text("请先登录网站会员").font(.caption).foregroundStyle(.orange)
            } else {
            if vm.pushAlertDraftGid > 0 {
                HStack {
                    Button { vm.clearPushAlertDraft() } label: { Image(systemName: "chevron.left") }
                    VStack(alignment: .leading) {
                        Text(vm.pushAlertDraftName).font(.subheadline.bold()).lineLimit(2)
                        Text("GID \(vm.pushAlertDraftGid)").font(.caption2).foregroundStyle(.secondary)
                    }
                    Spacer()
                }
                HStack {
                    TextField("上涨≥", text: $vm.pushAlertDraftUp).keyboardType(.decimalPad).fieldStyle()
                    TextField("下跌≤", text: $vm.pushAlertDraftDown).keyboardType(.decimalPad).fieldStyle()
                }
                Button("保存预警") { vm.savePushAlert() }
                    .buttonStyle(.borderedProminent).frame(maxWidth: .infinity)
                PushWatchHeader(kind: "price", subtitle: "仅控制单图预警 · 与全图异动开关独立")
            } else {
                PushWatchHeader(kind: "price", subtitle: "仅控制单图预警 · 与全图异动开关独立 · 需登录 iBox")
                Text("添加单图预警").font(.subheadline.bold())
                TextField("搜索藏品", text: Binding(
                    get: { vm.pushFollowSearch },
                    set: { v in vm.pushFollowSearch = v; vm.searchColl(v) }
                )).fieldStyle()
                if !vm.collHits.isEmpty && !vm.pushFollowSearch.isEmpty {
                    ForEach(vm.collHits.prefix(12)) { hit in
                        Button { vm.pickPushAlertColl(hit) } label: {
                            VStack(alignment: .leading) {
                                Text(hit.name).font(.caption)
                                Text("GID \(hit.id)").font(.caption2).foregroundStyle(.secondary)
                            }.frame(maxWidth: .infinity, alignment: .leading)
                        }
                        Divider()
                    }
                }
            }
            if !vm.pushAlerts.isEmpty {
                Text("已设预警 · \(vm.pushAlerts.count)").font(.subheadline.bold())
                ForEach(vm.pushAlerts) { a in
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(a.groupName).font(.caption).lineLimit(1)
                            Text([
                                a.alertUp.map { "涨≥\(Int($0))" },
                                a.alertDown.map { "跌≤\(Int($0))" }
                            ].compactMap { $0 }.joined(separator: " · ")).font(.caption2).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Button("删") { vm.deletePushAlert(groupId: a.groupId, name: a.groupName) }
                            .font(.caption2).foregroundStyle(.red)
                    }
                    Divider()
                }
            }
            }
        }
        .onAppear { Task { await vm.refreshPushWatchConfig(silent: true) } }
    }
}

struct AnnouncePushPane: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("约1s 扫公告列表 · 上新系统通知 + 微信 · 日志实时")
                .font(.caption).foregroundStyle(.secondary)
            if !vm.siteLoggedIn {
                Text("请先登录网站会员").font(.caption).foregroundStyle(.orange)
            } else {
                PushWatchHeader(kind: "announce", subtitle: "仅控制公告推送 · 需登录 iBox")
            }
        }
        .onAppear { Task { await vm.refreshPushWatchConfig(silent: true) } }
    }
}

struct DiscoverPushPane: View {
    @EnvironmentObject var vm: AppViewModel
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("约1s 扫发现趋势 · 上新系统通知 + 微信 · 与「推荐锁定」开关独立 · 日志实时")
                .font(.caption).foregroundStyle(.secondary)
            if !vm.siteLoggedIn {
                Text("请先登录网站会员").font(.caption).foregroundStyle(.orange)
            } else {
                PushWatchHeader(kind: "discover", subtitle: "仅控制发现趋势推送 · 需登录 iBox")
            }
        }
        .onAppear { Task { await vm.refreshPushWatchConfig(silent: true) } }
    }
}

/// 持仓封面缩略图（对齐 Android HoldingsRow AsyncImage）
private struct HoldingCoverThumb: View {
    let url: String
    let name: String
    private var letter: String {
        let t = name.trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? "#" : String(t.prefix(1))
    }
    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: Radius.s, style: .continuous)
                .fill(Palette.surfaceMuted)
            if let u = URL(string: url), !url.isEmpty {
                AsyncImage(url: u) { phase in
                    switch phase {
                    case .success(let img):
                        img.resizable().scaledToFill()
                    case .failure:
                        Text(letter).font(Typo.label).foregroundStyle(Palette.textMuted)
                    case .empty:
                        ProgressView().scaleEffect(0.7)
                    @unknown default:
                        Text(letter).font(Typo.label).foregroundStyle(Palette.textMuted)
                    }
                }
            } else {
                Text(letter).font(Typo.label).foregroundStyle(Palette.textMuted)
            }
        }
        .frame(width: 40, height: 40)
        .clipShape(RoundedRectangle(cornerRadius: Radius.s, style: .continuous))
    }
}

struct HoldingsPane: View {
    @EnvironmentObject var vm: AppViewModel
    /// 爬仓整页 true；科技 ModePane 外层已有 ScrollView 时传 false
    var scrollsSelf: Bool = true

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("个人持仓 · 本地直连计价（max地板/求购）").font(.caption).foregroundStyle(.secondary)
            if !vm.iboxLoggedIn {
                IboxLoginCard()
                Spacer(minLength: 0)
            } else {
                TextField("搜索分组名", text: $vm.holdingsKeyword).fieldStyle()
                HStack {
                    Button("刷新") { Task { await vm.loadHoldings(reset: true) } }
                        .buttonStyle(.bordered).disabled(vm.holdingsLoading)
                    if vm.holdingsHasMore {
                        Button("加载更多") { Task { await vm.loadHoldings(reset: false) } }
                            .buttonStyle(.bordered).disabled(vm.holdingsLoading)
                    }
                    Spacer()
                    if vm.holdingsLoading { ProgressView().scaleEffect(0.8) }
                }
                if !vm.holdingsError.isEmpty {
                    Text(vm.holdingsError).font(.caption).foregroundStyle(.red)
                }
                if scrollsSelf {
                    ScrollView { holdingsList }
                } else {
                    holdingsList
                }
            }
        }
        .onAppear { if vm.holdingsItems.isEmpty { Task { await vm.loadHoldings(reset: true) } } }
    }

    private var holdingsList: some View {
        LazyVStack(alignment: .leading, spacing: 0) {
            ForEach(vm.holdingsItems) { g in
                HStack(spacing: Space.m) {
                    HoldingCoverThumb(url: iboxThumb(g.coverPicUrl, size: 80), name: g.name)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(g.name.isEmpty ? "未命名" : g.name)
                            .font(Typo.label)
                            .foregroundStyle(Palette.textPrimary)
                            .lineLimit(1)
                        Text("持有\(g.holdNum) · 寄售\(g.consignNum) · 锁定\(g.lockCount)")
                            .font(Typo.caption2)
                            .foregroundStyle(Palette.textSecondary)
                    }
                    Spacer(minLength: Space.s)
                    if let u = g.unit {
                        Text(u == u.rounded() ? "¥\(Int(u))" : String(format: "¥%.2f", u))
                            .font(Typo.label.monospacedDigit())
                            .foregroundStyle(Palette.textPrimary)
                    } else {
                        Text("…")
                            .font(Typo.caption)
                            .foregroundStyle(Palette.textMuted)
                    }
                }
                .padding(.vertical, Space.xs)
                Rectangle().fill(Palette.hairline).frame(height: 0.5)
            }
            if vm.holdingsItems.isEmpty && !vm.holdingsLoading {
                Text("暂无持仓").font(.caption).foregroundStyle(.secondary).padding(.top, 12)
            }
        }
    }
}
