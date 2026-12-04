import Foundation

struct OpsLogEntry: Equatable, Identifiable {
    let mode: String
    let line: String
    let at: Int64

    var id: String { "\(at)_\(mode)_\(line.prefix(40))" }
}

/// 全功能操作日志落盘（含运行中）。行格式：`epochMillis|mode|text`
enum OpsLogStore {
    static let maxLines = 8000
    private static let fileName = "ops_all_logs.txt"
    private static let lock = NSLock()

    static func load(limit: Int = maxLines) -> [OpsLogEntry] {
        let f = fileURL()
        guard FileManager.default.fileExists(atPath: f.path) else { return [] }
        return lock.withLock {
            guard let raw = try? String(contentsOf: f, encoding: .utf8) else { return [] }
            return raw
                .split(separator: "\n", omittingEmptySubsequences: false)
                .reversed()
                .compactMap { parse(String($0)) }
                .prefix(limit)
                .map { $0 }
        }
    }

    static func append(mode: String, line: String) {
        let m = mode.trimmingCharacters(in: .whitespacesAndNewlines)
        let modeKey = m.isEmpty ? "app" : m
        let t = line
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "\n", with: " ")
            .replacingOccurrences(of: "\r", with: " ")
        guard !t.isEmpty else { return }
        let row = "\(Int64(Date().timeIntervalSince1970 * 1000))|\(modeKey)|\(t)\n"
        lock.withLock {
            let f = fileURL()
            try? FileManager.default.createDirectory(
                at: f.deletingLastPathComponent(),
                withIntermediateDirectories: true
            )
            if let data = row.data(using: .utf8) {
                if FileManager.default.fileExists(atPath: f.path) {
                    if let handle = try? FileHandle(forWritingTo: f) {
                        defer { try? handle.close() }
                        _ = try? handle.seekToEnd()
                        try? handle.write(contentsOf: data)
                    }
                } else {
                    try? data.write(to: f, options: .atomic)
                }
            }
            trimIfNeeded(f)
        }
    }

    static func clear() {
        lock.withLock {
            try? "".write(to: fileURL(), atomically: true, encoding: .utf8)
        }
    }

    static func clearMode(_ mode: String) {
        let m = mode.trimmingCharacters(in: .whitespacesAndNewlines)
        if m.isEmpty {
            clear()
            return
        }
        lock.withLock {
            let f = fileURL()
            guard FileManager.default.fileExists(atPath: f.path),
                  let raw = try? String(contentsOf: f, encoding: .utf8)
            else { return }
            let kept = raw.split(separator: "\n", omittingEmptySubsequences: false).compactMap { line -> String? in
                let s = String(line)
                guard let e = parse(s) else { return s.isEmpty ? nil : s }
                return e.mode == m ? nil : s
            }
            let out = kept.isEmpty ? "" : kept.joined(separator: "\n") + "\n"
            try? out.write(to: f, atomically: true, encoding: .utf8)
        }
    }

    private static func parse(_ raw: String) -> OpsLogEntry? {
        let s = raw.trimmingCharacters(in: CharacterSet.newlines)
        if s.isEmpty { return nil }
        guard let i1 = s.firstIndex(of: "|") else {
            return OpsLogEntry(mode: "app", line: s, at: Int64(Date().timeIntervalSince1970 * 1000))
        }
        let after1 = s.index(after: i1)
        guard let i2 = s[after1...].firstIndex(of: "|") else {
            return OpsLogEntry(mode: "app", line: s, at: Int64(Date().timeIntervalSince1970 * 1000))
        }
        let atStr = String(s[..<i1])
        let mode = String(s[after1..<i2])
        let text = String(s[s.index(after: i2)...])
        if text.isEmpty { return nil }
        let at = Int64(atStr) ?? Int64(Date().timeIntervalSince1970 * 1000)
        return OpsLogEntry(mode: mode.isEmpty ? "app" : mode, line: text, at: at)
    }

    private static func fileURL() -> URL {
        let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        return dir.appendingPathComponent(fileName)
    }

    private static func trimIfNeeded(_ f: URL) {
        guard let raw = try? String(contentsOf: f, encoding: .utf8) else { return }
        let lines = raw.split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
        guard lines.count > maxLines * 2 else { return }
        let kept = lines.suffix(maxLines).joined(separator: "\n") + "\n"
        try? kept.write(to: f, atomically: true, encoding: .utf8)
    }
}

private extension NSLock {
    func withLock<T>(_ body: () -> T) -> T {
        lock()
        defer { unlock() }
        return body()
    }
}
