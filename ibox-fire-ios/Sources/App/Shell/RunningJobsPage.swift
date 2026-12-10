import SwiftUI
import UIKit

/// 底栏「日志」：全局历史操作日志（落盘）+ 运行中任务；可按功能筛选。
struct RunningJobsPage: View {
    @EnvironmentObject var vm: AppViewModel
    @EnvironmentObject var runner: TaskRunner
    var onGoTech: () -> Void
    var onOpen: (String) -> Void

    @State private var filter = Filter.all

    private enum Filter: Equatable {
        case all
        case live
        case mode(String)
    }

    private var jobs: [(mode: String, label: String)] {
        runner.runningKinds.sorted().map { k in
            (k, jobLabel(for: k))
        }
    }

    private func jobLabel(for mode: String) -> String {
        switch mode {
        case "ring": return "求购互刷进行中（本地）"
        case "seg_snipe": return "全盘捡漏进行中（本地·后台）"
        case "recommend_lock": return "推荐锁定进行中（本地）"
        case "announce": return "公告锁定进行中（本地）"
        case "buy": return "捡漏进行中（本地）"
        case "sell": return "卖求购进行中（本地）"
        case "batch": return "上下架进行中（本地）"
        case "synth": return "抢合进行中（本地）"
        case "presale": return "抢购进行中（本地）"
        case "sweep": return "点对点进行中（本地）"
        case "precision": return "精准射执行中（本地）"
        case "nb_presale": return "NB抢购进行中（本地·易代理）"
        case "nb_synth": return "NB抢合进行中（本机+易代理抽10）"
        case "nb_snipe": return "NB捡漏进行中（本地）"
        case "ib_presale": return "ibPro抢购进行中（本地）"
        case "ib_snipe": return "ibPro捡漏进行中（本机批量）"
        case "ib_sell": return "ibPro卖求购进行中（本地）"
        case "ib_query": return "ibPro查挂单进行中（本地）"
        case "market_push", "price_alert", "push_watch": return "推送监视进行中（本地·后台）"
        case "announce_push": return "公告推送进行中（本地）"
        case "discover_push": return "发现趋势推送进行中（本地）"
        case "query", "query_purchase", "query_consignment": return "查询进行中（本地）"
        default:
            let name = FeatureCatalog.labelOf(mode)
            return name.isEmpty ? "\(mode)进行中" : "\(name)进行中（本地）"
        }
    }

    private var runningModes: Set<String> {
        Set(jobs.map { ShellLogKeys.normalize($0.mode) })
    }

    private var historyModes: [String] {
        var seen = Set<String>()
        var out: [String] = []
        for e in vm.opsLogs {
            let m = ShellLogKeys.normalize(e.mode)
            guard !m.isEmpty, seen.insert(m).inserted else { continue }
            out.append(m)
        }
        return out
    }

    private var filtered: [OpsLogEntry] {
        switch filter {
        case .all:
            return vm.opsLogs
        case .live:
            return vm.opsLogs.filter { runningModes.contains(ShellLogKeys.normalize($0.mode)) }
        case .mode(let m):
            let key = ShellLogKeys.normalize(m)
            return vm.opsLogs.filter { ShellLogKeys.normalize($0.mode) == key }
        }
    }

    private var liveJob: (mode: String, label: String)? {
        switch filter {
        case .live:
            return jobs.first
        case .mode(let m):
            let key = ShellLogKeys.normalize(m)
            return jobs.first { ShellLogKeys.normalize($0.mode) == key || $0.mode == m }
        case .all:
            return nil
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            header
            filterChips
            if let job = liveJob {
                liveBar(job)
            }
            logBody
            Text(
                "共 \(filtered.count) 条"
                    + (vm.opsLogs.count != filtered.count ? " · 库内 \(vm.opsLogs.count)" : "")
            )
            .font(.caption2)
            .foregroundStyle(Palette.textMuted)
            .padding(.horizontal, 20)
        }
        .padding(.top, 4)
        .onAppear {
            vm.ensureOpsLogsLoaded()
            sanitizeFilter()
        }
        .onChange(of: runner.runningKinds) { _ in sanitizeFilter() }
        .onChange(of: vm.opsLogs.count) { _ in sanitizeFilter() }
    }

    private var header: some View {
        HStack(alignment: .firstTextBaseline) {
            Text("日志")
                .font(.system(size: 28, weight: .heavy))
                .foregroundStyle(Palette.textPrimary)
            if !jobs.isEmpty {
                Text("· \(jobs.count) 运行中")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(Palette.liveAmber)
            }
            Spacer()
            if !jobs.isEmpty {
                Button("全部停止") {
                    Haptics.warn()
                    vm.stopAllTasks()
                }
                .font(.caption.weight(.semibold))
                .foregroundStyle(Palette.danger)
            }
            Button("复制") {
                UIPasteboard.general.string = filtered.map(formatOpsLine).joined(separator: "\n")
            }
            .font(.caption)
            .disabled(filtered.isEmpty)
            Button("清空") {
                switch filter {
                case .all: vm.clearOpsLogs("__all__")
                case .live: vm.clearOpsLogs("__live__")
                case .mode(let m): vm.clearOpsLogs(m)
                }
            }
            .font(.caption)
            .foregroundStyle(Palette.textMuted)
            .disabled(filtered.isEmpty && filter != .all)
        }
        .padding(.horizontal, 20)
    }

    private var filterChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                chip("全部", selected: filter == .all) { filter = .all }
                if !jobs.isEmpty {
                    chip("运行中", selected: filter == .live) { filter = .live }
                }
                ForEach(jobs, id: \.mode) { job in
                    let key = ShellLogKeys.normalize(job.mode)
                    chip(
                        shortName(job.mode) + "·跑",
                        selected: {
                            if case .mode(let m) = filter {
                                return ShellLogKeys.normalize(m) == key || m == job.mode
                            }
                            return false
                        }()
                    ) { filter = .mode(key) }
                }
                ForEach(historyModes.filter { !runningModes.contains($0) }, id: \.self) { m in
                    chip(
                        shortName(m),
                        selected: {
                            if case .mode(let cur) = filter { return ShellLogKeys.normalize(cur) == m }
                            return false
                        }()
                    ) { filter = .mode(m) }
                }
            }
            .padding(.horizontal, 20)
        }
    }

    private func liveBar(_ job: (mode: String, label: String)) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(job.label)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(Palette.textPrimary)
                    .lineLimit(1)
                Text("LIVE · 可停可进功能")
                    .font(.caption2)
                    .foregroundStyle(Palette.liveAmber)
            }
            Spacer()
            Button("进功能") {
                onOpen(job.mode)
            }
            .font(.caption.weight(.medium))
            .foregroundStyle(Palette.textPrimary)
            Button("停止") {
                Haptics.warn()
                let key = ShellLogKeys.normalize(job.mode)
                if let kind = TaskKind(rawValue: job.mode) ?? TaskKind(rawValue: key) {
                    vm.stopTask(kind)
                }
            }
            .font(.caption.weight(.bold))
            .foregroundStyle(Palette.danger)
            .padding(.horizontal, 10)
            .padding(.vertical, 4)
            .background(Palette.dangerSoft, in: Capsule())
        }
        .padding(.horizontal, 20)
    }

    private var logBody: some View {
        Group {
            if filtered.isEmpty {
                VStack(spacing: 10) {
                    Spacer()
                    Text(vm.opsLogs.isEmpty ? "暂无历史日志" : "当前筛选无日志")
                        .font(.headline)
                        .foregroundStyle(Palette.textPrimary)
                    Text("科技页所有操作都会记在这里，杀掉 App 也保留")
                        .font(.caption)
                        .foregroundStyle(Palette.textMuted)
                        .multilineTextAlignment(.center)
                    if vm.opsLogs.isEmpty {
                        Button("去科技") {
                            Haptics.tap()
                            onGoTech()
                        }
                        .buttonStyle(PrimaryButtonStyle())
                        .padding(.horizontal, 40)
                    }
                    Spacer()
                }
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 20)
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 2) {
                        ForEach(Array(filtered.prefix(3000).enumerated()), id: \.offset) { _, entry in
                            let showMode: Bool = {
                                switch filter {
                                case .all, .live: return true
                                case .mode: return false
                                }
                            }()
                            Text(showMode ? formatOpsLine(entry) : entry.line)
                                .font(.system(size: 11, design: .monospaced))
                                .foregroundStyle(lineColor(entry))
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .textSelection(.enabled)
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                }
                .background(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .stroke(Palette.hairline, lineWidth: 1)
                        .background(
                            Palette.surface,
                            in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                        )
                )
                .padding(.horizontal, 20)
            }
        }
    }

    private func chip(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.caption.weight(selected ? .bold : .medium))
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(selected ? Palette.brand : Palette.surface)
                .foregroundStyle(selected ? Palette.onBrand : Palette.textSecondary)
                .overlay(
                    Capsule().stroke(selected ? Palette.brand : Palette.hairline, lineWidth: 1)
                )
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    private func sanitizeFilter() {
        switch filter {
        case .live where jobs.isEmpty:
            filter = .all
        case .mode(let m):
            let key = ShellLogKeys.normalize(m)
            if !historyModes.contains(key) && !runningModes.contains(key) {
                filter = .all
            }
        default:
            break
        }
    }

    private func shortName(_ mode: String) -> String {
        let n = FeatureCatalog.labelOf(mode)
        if !n.isEmpty { return n }
        switch mode {
        case "push_watch": return "推送"
        case "query": return "查询"
        default: return mode
        }
    }

    private func formatOpsLine(_ e: OpsLogEntry) -> String {
        let name = shortName(e.mode)
        return "[\(name.isEmpty ? e.mode : name)] \(e.line)"
    }

    private func lineColor(_ e: OpsLogEntry) -> Color {
        let line = e.line
        if line.contains("失败") || line.contains("错误") || line.contains("放弃") {
            return Palette.danger
        }
        if line.contains("成功") || line.contains("锁定成功") || line.contains("扣次成功") {
            return Palette.success
        }
        if line.contains("支付直达") {
            return Color(red: 0.15, green: 0.39, blue: 0.92)
        }
        if runningModes.contains(ShellLogKeys.normalize(e.mode)) {
            return Palette.liveAmber
        }
        return Palette.textPrimary
    }
}

enum ShellLogKeys {
    static func normalize(_ mode: String) -> String {
        switch mode {
        case "market_push", "price_alert", "push_watch": return "push_watch"
        case "query_purchase", "query_consignment": return "query"
        default: return mode
        }
    }
}
