import SwiftUI

/// 对齐 Android / 网站 PlatformTradesPane：时段榜 Top30 + 大盘实时成交。
struct PlatformTradesPane: View {
    @EnvironmentObject var vm: AppViewModel
    var onOpenDetail: (IboxMarketItem) -> Void = { _ in }

    @State private var items: [PlatformTradeRow] = []
    @State private var page = 1
    @State private var hasMore = false
    @State private var loading = false
    @State private var loadingMore = false
    @State private var err = ""
    @State private var album: AlbumRef?

    @State private var rankOpen = false
    @State private var rankGrain = "hour"
    @State private var rankDate = bjTodayYmd()
    @State private var rankHour = bjNowHour()
    @State private var rankTab = "amount"
    @State private var rankLoading = false
    @State private var rankErr = ""
    @State private var rankData: TradeRankPage?
    @State private var rankPollToken = 0

    private let cream = Color(red: 1, green: 0.988, blue: 0.969)
    private let creamLine = Color(red: 0.906, green: 0.878, blue: 0.831)

    private struct AlbumRef: Identifiable, Equatable {
        var id: String
        var name: String
        var cover: String
    }

    private var rankRows: [TradeRankRow] {
        guard let d = rankData else { return [] }
        return rankTab == "count" ? d.topCount : d.topAmount
    }

    var body: some View {
        Group {
            if let album {
                albumBody(album)
            } else {
                listBody
            }
        }
    }

    private var listBody: some View {
        ScrollView {
            LazyVStack(spacing: 8) {
                tradeRankSection

                HStack {
                    Text("官方实时成交")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(Palette.textPrimary)
                    Spacer()
                    Button("刷新") { Task { await load(append: false) } }
                        .font(.system(size: 12))
                        .disabled(loading)
                }
                .padding(.top, 4)

                if loading && items.isEmpty {
                    ProgressView().frame(maxWidth: .infinity).padding(.vertical, 24)
                } else if !err.isEmpty && items.isEmpty {
                    VStack(spacing: 8) {
                        Text(err).font(.system(size: 13)).foregroundStyle(Palette.textPrimary)
                        Button("重试") { Task { await load(append: false) } }
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 24)
                } else {
                    ForEach(items) { row in
                        Button {
                            openPlatformRow(row)
                        } label: {
                            platformRowLabel(row)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .buttonStyle(.plain)
                        .onAppear {
                            if row.id == items.last?.id, hasMore, !loadingMore, !loading {
                                Task { await load(append: true) }
                            }
                        }
                    }
                    Text(
                        loadingMore ? "加载更多…"
                            : (!hasMore && !items.isEmpty ? "没有更多了" : "")
                    )
                    .font(.system(size: 11))
                    .foregroundStyle(Palette.textMuted)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                }
            }
        }
        .task { await load(append: false) }
        .onChange(of: rankOpen) { open in
            if open {
                Task { await loadRank() }
                startRankPollIfNeeded()
            }
        }
        .onChange(of: rankGrain) { _ in
            if rankOpen { Task { await loadRank() } }
        }
        .onChange(of: rankDate) { _ in
            if rankOpen { Task { await loadRank() } }
        }
        .onChange(of: rankHour) { _ in
            if rankOpen { Task { await loadRank() } }
        }
        .onChange(of: rankData?.inProgress) { _ in
            startRankPollIfNeeded()
        }
    }

    private var tradeRankSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) {
                    rankOpen.toggle()
                    if rankOpen {
                        rankDate = bjTodayYmd()
                        rankHour = bjNowHour()
                    }
                }
            } label: {
                HStack(spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("时段榜 Top30")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(Palette.textPrimary)
                        Text(rankOpen ? "收起" : "点开查看小时 / 日 / 周")
                            .font(.system(size: 11))
                            .foregroundStyle(Palette.textMuted)
                    }
                    Spacer(minLength: 8)
                    Text(rankOpen ? "▴" : "▾")
                        .font(.system(size: 14))
                        .foregroundStyle(Palette.textMuted)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.vertical, 10)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            if rankOpen {
                HStack {
                    Text("时段榜")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(Palette.textMuted)
                    Spacer()
                    Button("刷新") { Task { await loadRank() } }
                        .font(.system(size: 12))
                        .disabled(rankLoading)
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        rankChip("小时", on: rankGrain == "hour") { rankGrain = "hour" }
                        rankChip("日", on: rankGrain == "day") { rankGrain = "day" }
                        rankChip("周", on: rankGrain == "week") { rankGrain = "week" }
                    }
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        Text(rankDate)
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(Palette.textMuted)
                        rankChip("今天", on: false) { rankDate = bjTodayYmd() }
                        rankChip("昨天", on: false) { rankDate = bjShiftYmd(-1) }
                        if rankGrain == "week" {
                            rankChip("本周", on: false) { rankDate = bjTodayYmd() }
                            rankChip("上周", on: false) { rankDate = bjShiftYmd(-7) }
                        }
                    }
                }

                if rankGrain == "hour" {
                    ScrollViewReader { proxy in
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 4) {
                                ForEach(0..<24, id: \.self) { h in
                                    rankChip(
                                        String(format: "%02d:00", h),
                                        on: rankHour == h,
                                        compact: true
                                    ) { rankHour = h }
                                    .id(h)
                                }
                            }
                        }
                        .onAppear {
                            DispatchQueue.main.async {
                                withAnimation {
                                    proxy.scrollTo(rankHour, anchor: .center)
                                }
                            }
                        }
                        .onChange(of: rankHour) { h in
                            withAnimation {
                                proxy.scrollTo(h, anchor: .center)
                            }
                        }
                    }
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        rankChip("成交额 Top30", on: rankTab == "amount") { rankTab = "amount" }
                        rankChip("成交数 Top30", on: rankTab == "count") { rankTab = "count" }
                    }
                }

                if let d = rankData {
                    HStack(spacing: 8) {
                        if !d.label.isEmpty {
                            Text(d.label)
                                .font(.system(size: 11))
                                .foregroundStyle(Palette.textMuted)
                        }
                        if d.inProgress {
                            rankBadge("进行中", warn: false)
                        }
                        if !d.hoursMissing.isEmpty {
                            rankBadge("缺 \(d.hoursMissing.count) 个小时", warn: true)
                        }
                    }
                }

                if rankLoading && rankData == nil {
                    Text("加载中…")
                        .font(.system(size: 12))
                        .foregroundStyle(Palette.textMuted)
                } else if !rankErr.isEmpty && rankData == nil {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(rankErr).font(.system(size: 12))
                        Button("重试") { Task { await loadRank() } }
                    }
                } else if !rankLoading && rankRows.isEmpty {
                    Text("该时段暂无落盘数据")
                        .font(.system(size: 12))
                        .foregroundStyle(Palette.textMuted)
                } else {
                    ForEach(rankRows) { row in
                        Button {
                            openRankRow(row)
                        } label: {
                            rankRowLabel(row)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(cream)
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }

    private func rankChip(_ title: String, on: Bool, compact: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: compact ? 11 : 12, weight: on ? .semibold : .medium))
                .foregroundStyle(on ? Color(red: 0.969, green: 0.957, blue: 0.933) : Palette.textPrimary)
                .padding(.horizontal, compact ? 8 : 12)
                .padding(.vertical, compact ? 5 : 7)
                .background(on ? Color(red: 0.247, green: 0.247, blue: 0.275) : Color(red: 0.957, green: 0.941, blue: 0.910))
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    private func rankBadge(_ text: String, warn: Bool) -> some View {
        Text(text)
            .font(.system(size: 10, weight: .medium))
            .foregroundStyle(warn ? Color(red: 0.761, green: 0.255, blue: 0.047) : Color(red: 0.114, green: 0.306, blue: 0.847))
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(warn ? Color(red: 1, green: 0.929, blue: 0.835) : Color(red: 0.859, green: 0.918, blue: 0.996))
            .clipShape(RoundedRectangle(cornerRadius: 6))
    }

    private func rankRowLabel(_ row: TradeRankRow) -> some View {
        let byAmount = rankTab == "amount"
        return HStack(spacing: 8) {
            Text("\(row.rank)")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(Palette.textMuted)
                .frame(width: 22, alignment: .leading)
            AsyncImage(url: URL(string: iboxThumb(row.imageUrl, size: 72))) { img in
                img.resizable().scaledToFill()
            } placeholder: { creamLine }
            .frame(width: 36, height: 36)
            .clipShape(RoundedRectangle(cornerRadius: 6))
            VStack(alignment: .leading, spacing: 2) {
                Text(row.albumName.isEmpty ? "—" : row.albumName)
                    .font(.system(size: 12, weight: .semibold))
                    .lineLimit(1)
                Text("额 ¥\(fmtAmount(row.amount)) · 笔 \(row.count)")
                    .font(.system(size: 10))
                    .foregroundStyle(Palette.textMuted)
            }
            Spacer(minLength: 4)
            VStack(alignment: .trailing, spacing: 2) {
                if byAmount {
                    Text("¥\(fmtAmount(row.amount))")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(Color(red: 0.863, green: 0.149, blue: 0.149))
                    Text("\(row.count) 笔")
                        .font(.system(size: 10))
                        .foregroundStyle(Palette.textMuted)
                } else {
                    Text("\(row.count)")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(Color(red: 0.863, green: 0.149, blue: 0.149))
                    Text("¥\(fmtAmount(row.amount))")
                        .font(.system(size: 10))
                        .foregroundStyle(Palette.textMuted)
                }
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 8)
        .background(Color(red: 1, green: 0.988, blue: 0.969))
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .contentShape(Rectangle())
    }

    private func albumBody(_ album: AlbumRef) -> some View {
        AlbumTradesPane(
            albumId: album.id,
            albumName: album.name,
            albumCover: album.cover,
            onBack: { self.album = nil }
        )
    }

    private func openRankRow(_ row: TradeRankRow) {
        guard !row.albumId.isEmpty else { return }
        openPlatformRow(PlatformTradeRow(
            albumId: row.albumId,
            albumName: row.albumName,
            imageUrl: row.imageUrl
        ))
    }

    private func openPlatformRow(_ row: PlatformTradeRow) {
        guard !row.albumId.isEmpty else { return }
        if let gid = Int64(row.albumId), gid > 0 {
            onOpenDetail(IboxMarketItem(
                id: gid,
                name: row.albumName,
                coverPicUrl: row.imageUrl,
                floorPrice: Double(row.price) ?? 0
            ))
        } else {
            album = AlbumRef(id: row.albumId, name: row.albumName, cover: row.imageUrl)
        }
    }

    private func platformRowLabel(_ row: PlatformTradeRow) -> some View {
        HStack(spacing: 10) {
            AsyncImage(url: URL(string: iboxThumb(row.imageUrl, size: 88))) { img in
                img.resizable().scaledToFill()
            } placeholder: { creamLine }
            .frame(width: 44, height: 44)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            VStack(alignment: .leading, spacing: 2) {
                Text(row.albumName.isEmpty ? "—" : row.albumName)
                    .font(.system(size: 13, weight: .semibold))
                    .lineLimit(1)
                Text(row.tradeTime)
                    .font(.system(size: 11))
                    .foregroundStyle(Palette.textMuted)
            }
            Spacer()
            Text(row.price.isEmpty ? "—" : "¥\(row.price)")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(Color(red: 0.863, green: 0.149, blue: 0.149))
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(cream)
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .contentShape(Rectangle())
    }

    private func loadRank() async {
        guard !rankDate.isEmpty else { return }
        rankLoading = true
        rankErr = ""
        defer { rankLoading = false }
        let key = rankKeyOf(grain: rankGrain, date: rankDate, hour: rankHour)
        do {
            let pageData = try await vm.api.fetchTradeRank(grain: rankGrain, key: key)
            if !pageData.message.isEmpty && pageData.topAmount.isEmpty && pageData.topCount.isEmpty {
                rankErr = pageData.message
                rankData = nil
            } else {
                rankData = pageData
                rankErr = ""
            }
        } catch {
            rankErr = error.localizedDescription
            rankData = nil
        }
    }

    private func startRankPollIfNeeded() {
        rankPollToken += 1
        let token = rankPollToken
        guard rankOpen, rankData?.inProgress == true else { return }
        Task {
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 15_000_000_000)
                guard token == rankPollToken, rankOpen, rankData?.inProgress == true else { return }
                await loadRank()
            }
        }
    }

    private func load(append: Bool) async {
        if append {
            guard hasMore, !loadingMore, !loading else { return }
            loadingMore = true
        } else {
            loading = true
            err = ""
        }
        defer {
            loading = false
            loadingMore = false
        }
        let next = append ? page + 1 : 1
        do {
            let pageData = try await vm.api.fetchPlatformTrades(page: next, pageSize: 20)
            if !pageData.message.isEmpty && pageData.items.isEmpty {
                if !append {
                    err = pageData.message
                    items = []
                    hasMore = false
                }
                return
            }
            if append {
                var seen = Set(items.map(\.id))
                items.append(contentsOf: pageData.items.filter { seen.insert($0.id).inserted })
            } else {
                items = pageData.items
            }
            page = max(pageData.page, next)
            hasMore = pageData.hasMore
            if !append { err = "" }
        } catch {
            if !append {
                err = error.localizedDescription
                items = []
            }
        }
    }
}

/// 专辑历史成交（非数字 albumId 时用）
private struct AlbumTradesPane: View {
    @EnvironmentObject var vm: AppViewModel
    let albumId: String
    let albumName: String
    let albumCover: String
    var onBack: () -> Void

    @State private var records: [TradeRecordRow] = []
    @State private var page = 1
    @State private var hasMore = false
    @State private var loading = false
    @State private var title = ""
    @State private var cover = ""
    @State private var err = ""

    private let cream = Color(red: 1, green: 0.988, blue: 0.969)

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Button("← 返回", action: onBack)
                    .font(.system(size: 13, weight: .medium))
                Text(title.isEmpty ? albumName : title)
                    .font(.system(size: 13, weight: .semibold))
                    .lineLimit(1)
                Spacer()
                Button("刷新") { Task { await load(append: false) } }
                    .font(.system(size: 12))
            }
            if loading && records.isEmpty {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if !err.isEmpty && records.isEmpty {
                Text(err).font(.system(size: 13))
            } else {
                ScrollView {
                    LazyVStack(spacing: 6) {
                        ForEach(Array(records.enumerated()), id: \.offset) { _, r in
                            HStack {
                                Text(r.price.isEmpty ? "—" : "¥\(r.price)")
                                    .font(.system(size: 13, weight: .semibold))
                                Spacer()
                                Text([r.date, r.time].filter { !$0.isEmpty }.joined(separator: " "))
                                    .font(.system(size: 11))
                                    .foregroundStyle(Palette.textMuted)
                            }
                            .padding(10)
                            .background(cream)
                            .clipShape(RoundedRectangle(cornerRadius: 10))
                        }
                    }
                }
            }
        }
        .task(id: albumId) {
            title = albumName
            cover = albumCover
            await load(append: false)
        }
    }

    private func load(append: Bool) async {
        if !append { loading = true; err = "" }
        defer { loading = false }
        let next = append ? page + 1 : 1
        do {
            let pageData = try await vm.api.fetchAlbumTrades(
                albumId: albumId, page: next, pageSize: 20, name: title, cover: cover
            )
            if !pageData.name.isEmpty { title = pageData.name }
            if !pageData.cover.isEmpty { cover = pageData.cover }
            if !pageData.message.isEmpty && pageData.records.isEmpty {
                if !append { err = pageData.message; records = [] }
                return
            }
            records = append ? records + pageData.records : pageData.records
            page = max(pageData.page, next)
            hasMore = pageData.hasMore
        } catch {
            if !append { err = error.localizedDescription; records = [] }
        }
    }
}

// MARK: - BJ helpers

private let bjTz = TimeZone(identifier: "Asia/Shanghai")!

private func bjNow() -> Date {
    Date()
}

private func bjTodayYmd() -> String {
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = bjTz
    let c = cal.dateComponents(in: bjTz, from: bjNow())
    return String(format: "%04d-%02d-%02d", c.year ?? 2026, c.month ?? 1, c.day ?? 1)
}

private func bjNowHour() -> Int {
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = bjTz
    return cal.component(.hour, from: bjNow())
}

private func bjShiftYmd(_ deltaDays: Int) -> String {
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = bjTz
    guard let d = cal.date(byAdding: .day, value: deltaDays, to: bjNow()) else { return bjTodayYmd() }
    let c = cal.dateComponents(in: bjTz, from: d)
    return String(format: "%04d-%02d-%02d", c.year ?? 2026, c.month ?? 1, c.day ?? 1)
}

private func rankKeyOf(grain: String, date: String, hour: Int) -> String {
    if grain == "hour" {
        return String(format: "%@T%02d", date, min(23, max(0, hour)))
    }
    return date
}

private func fmtAmount(_ a: Double) -> String {
    guard a.isFinite else { return "--" }
    if a >= 10_000 { return String(format: "%.2f万", a / 10_000) }
    return String(format: "%.2f", a)
}
