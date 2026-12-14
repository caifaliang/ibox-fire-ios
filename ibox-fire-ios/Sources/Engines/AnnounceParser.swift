import Foundation

/// 对齐 Android / PC `AnnounceParser` — 从公告正文提取 P1/P2/P3 锁单目标。
enum AnnounceParser {
    struct LockTargets {
        var p1: [String]
        var p2: [String]
        var p3: [String]
        var all: [String]
    }

    /// P1：提/调/解除限价，以及移入/移出合集（区/板块）
    private static let p1Action =
        #"(?:移入|移出)(?:集合)?|解除(?:寄售)?限价|调整(?:寄售)?限价|提升(?:寄售)?限价|提高售限价|最高寄售限价|提高.*?限价"#

    static func stripHtml(_ html: String) -> String {
        var s = html
        s = s.replacingOccurrences(of: #"<br\s*/?>"#, with: "\n", options: [.regularExpression, .caseInsensitive])
        s = s.replacingOccurrences(of: "</p>", with: "\n", options: .caseInsensitive)
        s = s.replacingOccurrences(of: "</li>", with: "\n", options: .caseInsensitive)
        if let re = try? NSRegularExpression(pattern: "<[^>]+>", options: []) {
            s = re.stringByReplacingMatches(in: s, range: NSRange(s.startIndex..., in: s), withTemplate: "")
        }
        s = s.replacingOccurrences(of: "&nbsp;", with: " ")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&amp;", with: "&")
        while s.contains("\n\n\n") { s = s.replacingOccurrences(of: "\n\n\n", with: "\n\n") }
        return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// 标题是否已具备快锁目标（P1 移入/限价 或 P2 持有）——可不依赖正文先锁。
    static func titleFastLockable(_ title: String) -> Bool {
        let t = extractLockTargets(title: title, contentHtml: "")
        return !t.p1.isEmpty || !t.p2.isEmpty
    }

    /// 从公告 HTML 市场链接提取 name→gid（对齐 Android extractMarketGidMap）。
    static func extractMarketGidMap(contentHtml: String) -> [String: Int64] {
        var out: [String: Int64] = [:]
        let aRe = try? NSRegularExpression(
            pattern: #"href=["']([^"']*activity-market/market/(\d+)[^"']*)["'][^>]*>(.*?)</a>"#,
            options: [.caseInsensitive, .dotMatchesLineSeparators]
        )
        let nameRe = try? NSRegularExpression(pattern: "《([^》]+)》", options: [])
        let ns = contentHtml as NSString
        let full = NSRange(location: 0, length: ns.length)
        guard let aRe else { return out }
        for m in aRe.matches(in: contentHtml, range: full) {
            guard m.numberOfRanges >= 4,
                  let gidR = Range(m.range(at: 2), in: contentHtml),
                  let innerR = Range(m.range(at: 3), in: contentHtml),
                  let gid = Int64(contentHtml[gidR]), gid > 0 else { continue }
            let inner = String(contentHtml[innerR])
            var names: [String] = []
            nameRe?.matches(in: inner, range: NSRange(inner.startIndex..., in: inner)).forEach { nm in
                if let r = Range(nm.range(at: 1), in: inner) {
                    let n = String(inner[r]).trimmingCharacters(in: .whitespaces)
                    if !n.isEmpty { names.append(n) }
                }
            }
            if names.isEmpty {
                let plain = stripHtml(inner).trimmingCharacters(in: .whitespacesAndNewlines)
                nameRe?.matches(in: plain, range: NSRange(plain.startIndex..., in: plain)).forEach { nm in
                    if let r = Range(nm.range(at: 1), in: plain) {
                        let n = String(plain[r]).trimmingCharacters(in: .whitespaces)
                        if !n.isEmpty { names.append(n) }
                    }
                }
                if names.isEmpty, !plain.isEmpty, !plain.contains("《"), plain.count <= 40 {
                    names = [plain]
                }
            }
            for n in names where out[n] == nil {
                out[n] = gid
            }
        }
        return out
    }

    static func extractLockTargets(title: String, contentHtml: String) -> LockTargets {
        var plain = stripHtml(contentHtml)
        if !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            plain = title.trimmingCharacters(in: .whitespacesAndNewlines) + "\n" + plain
        }
        var skip = Set<String>()
        let skipRe = try? NSRegularExpression(pattern: "^(?:合成目标|空投目标|空投发放|奖励)[:：]", options: [])
        let nameRe = try? NSRegularExpression(pattern: "《([^》]+)》", options: [])
        for line in plain.components(separatedBy: "\n") {
            let t = line.trimmingCharacters(in: .whitespaces)
            if skipRe?.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)) != nil {
                nameRe?.matches(in: t, range: NSRange(t.startIndex..., in: t)).forEach { m in
                    if let r = Range(m.range(at: 1), in: t) { skip.insert(String(t[r])) }
                }
            }
        }
        func filt(_ xs: [String]) -> [String] { xs.filter { !skip.contains($0) } }
        let p1 = filt(extractP1(plain))
        let p2 = filt(extractP2(plain))
        let p3 = filt(extractP3(plain))
        var all: [String] = []
        var seen = Set<String>()
        for n in p1 + p2 + p3 where seen.insert(n).inserted { all.append(n) }
        return LockTargets(p1: p1, p2: p2, p3: p3, all: all)
    }

    private static func extractP1(_ plain: String) -> [String] {
        var out: [String] = []
        var seen = Set<String>()
        func push(_ n: String) {
            let t = n.trimmingCharacters(in: .whitespaces)
            if !t.isEmpty, seen.insert(t).inserted { out.append(t) }
        }
        // 近邻：名↔动作
        let near =
            "《([^》]+)》[^《]{0,40}(?:\(p1Action))|(?:\(p1Action))[^《]{0,40}《([^》]+)》"
        for n in regexNames(plain, pattern: near, groups: [1, 2]) {
            push(n)
        }
        // 同行多书名：如《A》/《B》移入集合「金月」
        let actRe = try? NSRegularExpression(pattern: p1Action, options: [])
        let nameRe = try? NSRegularExpression(pattern: "《([^》]+)》", options: [])
        for line in plain.components(separatedBy: "\n") {
            let t = line.trimmingCharacters(in: .whitespaces)
            guard !t.isEmpty,
                  actRe?.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)) != nil else { continue }
            nameRe?.matches(in: t, range: NSRange(t.startIndex..., in: t)).forEach { m in
                if let r = Range(m.range(at: 1), in: t) { push(String(t[r])) }
            }
        }
        return out
    }

    private static func extractP2(_ plain: String) -> [String] {
        let pattern = #"(?:每)?持有(?:藏品)?【?《([^》]+)》】?(?:\s*/\s*《([^》]+)》)?|持有藏品【([^】]+)】"#
        guard let re = try? NSRegularExpression(pattern: pattern, options: []) else { return [] }
        var out: [String] = []
        var seen = Set<String>()
        let nameRe = try? NSRegularExpression(pattern: "《([^》]+)》", options: [])
        for m in re.matches(in: plain, range: NSRange(plain.startIndex..., in: plain)) {
            let g1 = rangeStr(plain, m, 1)
            let g2 = rangeStr(plain, m, 2)
            let g3 = rangeStr(plain, m, 3)
            if !g3.isEmpty {
                let inner = g3
                var names: [String] = []
                if !inner.contains("《") {
                    let wrapped = "《\(inner)》"
                    nameRe?.matches(in: wrapped, range: NSRange(wrapped.startIndex..., in: wrapped)).forEach { nm in
                        if let r = Range(nm.range(at: 1), in: wrapped) {
                            names.append(String(wrapped[r]))
                        }
                    }
                } else {
                    nameRe?.matches(in: inner, range: NSRange(inner.startIndex..., in: inner)).forEach { nm in
                        if let r = Range(nm.range(at: 1), in: inner) {
                            names.append(String(inner[r]))
                        }
                    }
                }
                if names.isEmpty, !inner.isEmpty, !inner.contains("》") {
                    names = [inner]
                }
                if inner.contains("/"), let first = names.first {
                    let n = first.trimmingCharacters(in: .whitespaces)
                    if !n.isEmpty, seen.insert(n).inserted { out.append(n) }
                } else {
                    for n0 in names {
                        let n = n0.trimmingCharacters(in: .whitespaces)
                        if !n.isEmpty, seen.insert(n).inserted { out.append(n) }
                    }
                }
                continue
            }
            for g in [g1, g2] {
                let n = g.trimmingCharacters(in: .whitespaces)
                if !n.isEmpty, seen.insert(n).inserted { out.append(n) }
            }
        }
        return out
    }

    private static func extractP3(_ plain: String) -> [String] {
        guard let hdr = plain.range(of: "合成材料", options: .caseInsensitive) else { return [] }
        let tail = String(plain[hdr.upperBound...])
        var names: [String] = []
        var seen = Set<String>()
        let endRe = try? NSRegularExpression(
            pattern: "^(?:合成时间|最大合成|活动[一二三]|通道|空投目标|空投资格|合成目标|注[:：]|提示[:：])",
            options: []
        )
        let nameRe = try? NSRegularExpression(pattern: "《([^》]+)》", options: [])
        var buf: [String] = []
        func flush() {
            guard !buf.isEmpty else { return }
            for n in orFirst(buf.joined(separator: "\n")) where seen.insert(n).inserted {
                names.append(n)
            }
            buf.removeAll()
        }
        let hdrRe = try? NSRegularExpression(pattern: "合成材料[:：]?", options: [])
        var inMat = false
        for line in tail.components(separatedBy: "\n") {
            let raw = line.trimmingCharacters(in: .whitespaces)
            if let hdrRe,
               let m = hdrRe.firstMatch(in: raw, range: NSRange(raw.startIndex..., in: raw)) {
                flush()
                inMat = true
                if let r = Range(m.range, in: raw) {
                    let rest = String(raw[r.upperBound...]).trimmingCharacters(in: .whitespaces)
                    if !rest.isEmpty { buf.append(rest) }
                }
                continue
            }
            if inMat {
                if endRe?.firstMatch(in: raw, range: NSRange(raw.startIndex..., in: raw)) != nil {
                    flush()
                    inMat = false
                    continue
                }
                if !raw.isEmpty { buf.append(raw) }
            }
        }
        flush()
        return names
    }

    private static func orFirst(_ segment: String) -> [String] {
        let seg = segment.replacingOccurrences(of: "【", with: "").replacingOccurrences(of: "】", with: "")
        let splitRe = try? NSRegularExpression(pattern: #"\s*\+\s*|\n+"#, options: [])
        var parts: [String] = [seg]
        if let splitRe {
            let ns = seg as NSString
            var last = 0
            var acc: [String] = []
            for m in splitRe.matches(in: seg, range: NSRange(location: 0, length: ns.length)) {
                acc.append(ns.substring(with: NSRange(location: last, length: m.range.location - last)))
                last = m.range.location + m.range.length
            }
            acc.append(ns.substring(from: last))
            parts = acc
        }
        var out: [String] = []
        var seen = Set<String>()
        let nameRe = try? NSRegularExpression(pattern: "《([^》]+)》", options: [])
        for part in parts {
            let p = part.trimmingCharacters(in: .whitespacesAndNewlines)
            if p.isEmpty { continue }
            var names: [String] = []
            nameRe?.matches(in: p, range: NSRange(p.startIndex..., in: p)).forEach { m in
                if let r = Range(m.range(at: 1), in: p) {
                    let n = String(p[r]).trimmingCharacters(in: .whitespaces)
                    if !n.isEmpty { names.append(n) }
                }
            }
            guard !names.isEmpty else { continue }
            if p.contains("/") || p.contains("任意") {
                if seen.insert(names[0]).inserted { out.append(names[0]) }
            } else {
                for n in names where seen.insert(n).inserted { out.append(n) }
            }
        }
        return out
    }

    private static func rangeStr(_ text: String, _ m: NSTextCheckingResult, _ g: Int) -> String {
        guard g < m.numberOfRanges, let r = Range(m.range(at: g), in: text) else { return "" }
        return String(text[r])
    }

    private static func regexNames(_ text: String, pattern: String, groups: [Int]) -> [String] {
        guard let re = try? NSRegularExpression(pattern: pattern, options: []) else { return [] }
        var out: [String] = []
        var seen = Set<String>()
        for m in re.matches(in: text, range: NSRange(text.startIndex..., in: text)) {
            for g in groups where g < m.numberOfRanges {
                if let r = Range(m.range(at: g), in: text) {
                    let n = String(text[r]).trimmingCharacters(in: .whitespaces)
                    if !n.isEmpty, seen.insert(n).inserted { out.append(n) }
                }
            }
        }
        return out
    }
}
