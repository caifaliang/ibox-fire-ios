import SwiftUI

/// 对齐 Android PlatformTradesPane：大盘成交列表；点行进专辑成交 / 藏品详情。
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

    private let cream = Color(red: 1, green: 0.988, blue: 0.969)
    private let creamLine = Color(red: 0.906, green: 0.878, blue: 0.831)

    private struct AlbumRef: Identifiable, Equatable {
        var id: String
        var name: String
        var cover: String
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
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("盯盒 · iBox 大盘实时成交")
                    .font(.system(size: 12))
                    .foregroundStyle(Palette.textMuted)
                Spacer()
                Button("刷新") { Task { await load(append: false) } }
                    .font(.system(size: 12))
                    .disabled(loading)
            }
            if loading && items.isEmpty {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if !err.isEmpty && items.isEmpty {
                VStack(spacing: 8) {
                    Text(err).font(.system(size: 13)).foregroundStyle(Palette.textPrimary)
                    Button("重试") { Task { await load(append: false) } }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollView {
                    LazyVStack(spacing: 8) {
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
        }
        .task { await load(append: false) }
    }

    private func albumBody(_ album: AlbumRef) -> some View {
        AlbumTradesPane(
            albumId: album.id,
            albumName: album.name,
            albumCover: album.cover,
            onBack: { self.album = nil }
        )
    }

    private func openPlatformRow(_ row: PlatformTradeRow) {
        guard !row.albumId.isEmpty else { return }
        // 数字 albumId = GID → 直接进爬仓藏品详情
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
