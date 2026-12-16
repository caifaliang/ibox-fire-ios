import Foundation

/// 本机持仓活扫：单票、直连、固定 2s、可暂停。不对代理。
enum LocalLiveHoldRunState: String {
    case idle
    case running
    case paused
    case stopped
    case rateCool
    case done
}

struct LocalLiveHoldProgress: Equatable {
    var done: Int = 0
    var total: Int = 0
    var ok: Int = 0
    var locked: Int = 0
    var rate: Int = 0
    var errors: Int = 0
    var holds: [Int] = []
    var lockedSsos: [String] = []
    var message: String = ""
    var status: LocalLiveHoldRunState = .idle

    var pct: Double {
        guard total > 0 else { return 0 }
        return min(100, Double(done) * 1000 / Double(total) / 10)
    }

    var distribution: [(key: String, count: Int, pct: Double)] {
        Self.buckets(holds)
    }

    static func buckets(_ holds: [Int]) -> [(key: String, count: Int, pct: Double)] {
        var c15 = 0, c610 = 0, c1120 = 0, c2150 = 0, c50 = 0
        let pos = holds.filter { $0 > 0 }
        for v in pos {
            if v <= 5 { c15 += 1 }
            else if v <= 10 { c610 += 1 }
            else if v <= 20 { c1120 += 1 }
            else if v <= 50 { c2150 += 1 }
            else { c50 += 1 }
        }
        let n = max(1, pos.count)
        func row(_ k: String, _ c: Int) -> (String, Int, Double) {
            (k, c, (Double(c) * 1000 / Double(n)).rounded() / 10)
        }
        return [
            row("1-5", c15),
            row("6-10", c610),
            row("11-20", c1120),
            row("21-50", c2150),
            row("50+", c50),
        ]
    }
}

struct LocalLiveHoldSummary: Equatable {
    var finishedAll: Bool
    var stopped: Bool
    var rateHit: Bool
    var done: Int
    var total: Int
    var okCount: Int
    var locked: Int
    var rate: Int
    var errors: Int
    var holds: [Int]
    var lockedSsos: [String]
}

enum LocalLiveHoldGate {
    static let allowPhones: Set<String> = ["15363301325"]
    static let gapMs: UInt64 = 2_000

    static func canUse(siteUsername: String?) -> Bool {
        let u = (siteUsername ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return allowPhones.contains(u)
    }
}

final class LocalLiveHoldEngine: @unchecked Sendable {
    private let lock = NSLock()
    private var state: LocalLiveHoldRunState = .idle

    func currentState() -> LocalLiveHoldRunState {
        lock.lock(); defer { lock.unlock() }
        return state
    }

    func setState(_ s: LocalLiveHoldRunState) {
        lock.lock(); defer { lock.unlock() }
        state = s
    }

    func pause() {
        lock.lock(); defer { lock.unlock() }
        if state == .running { state = .paused }
    }

    func resume() {
        lock.lock(); defer { lock.unlock() }
        if state == .paused { state = .running }
    }

    func stop() {
        lock.lock(); defer { lock.unlock() }
        if state == .running || state == .paused || state == .rateCool {
            state = .stopped
        }
    }

    /// - Parameters:
    ///   - onProgress: 主线程外回调；UI 侧自行派发主线程
    func run(
        token: String,
        gid: Int64,
        ssos: [String],
        gapMs: UInt64 = LocalLiveHoldGate.gapMs,
        onProgress: @escaping (LocalLiveHoldProgress) -> Void
    ) async -> LocalLiveHoldSummary {
        setState(.running)
        let client = IboxClient(token: token, proxyLine: nil, connectMs: 8_000, readMs: 18_000, deviceIdMode: .stableMD5)
        var holds: [Int] = []
        var lockedSsos: [String] = []
        var ok = 0, locked = 0, rate = 0, errors = 0, done = 0
        var lastFire: UInt64 = 0
        var stoppedEarly = false
        var rateHit = false
        let total = ssos.count

        func emit(_ status: LocalLiveHoldRunState, _ msg: String) {
            onProgress(LocalLiveHoldProgress(
                done: done, total: total, ok: ok, locked: locked, rate: rate, errors: errors,
                holds: holds, lockedSsos: lockedSsos, message: msg, status: status
            ))
        }

        for sso in ssos {
            while currentState() == .paused {
                try? await Task.sleep(nanoseconds: 200_000_000)
                if currentState() == .stopped { break }
            }
            if currentState() == .stopped {
                stoppedEarly = true
                break
            }

            let now = DispatchTime.now().uptimeNanoseconds / 1_000_000
            if lastFire > 0 {
                let elapsed = now &- lastFire
                if elapsed < gapMs {
                    let wait = gapMs - elapsed
                    var left = wait
                    while left > 0 {
                        if currentState() == .stopped {
                            stoppedEarly = true
                            break
                        }
                        while currentState() == .paused {
                            try? await Task.sleep(nanoseconds: 200_000_000)
                            if currentState() == .stopped { break }
                        }
                        if currentState() == .stopped {
                            stoppedEarly = true
                            break
                        }
                        let slice = min(left, 50)
                        try? await Task.sleep(nanoseconds: slice * 1_000_000)
                        left -= slice
                    }
                    if stoppedEarly { break }
                }
            }

            if currentState() == .stopped {
                stoppedEarly = true
                break
            }

            lastFire = DispatchTime.now().uptimeNanoseconds / 1_000_000
            let path =
                "/personal-center-service/users/other/\(sso)/digital-collection-groups" +
                "?pageNo=1&pageSize=50&groupType=0"
            let data = await client.get(path)
            done += 1

            if Self.isRate(data) {
                rate += 1
                rateHit = true
                setState(.rateCool)
                emit(.rateCool, JSONX.message(data).ifEmpty("业务频控，请稍后继续"))
                stoppedEarly = true
                break
            }
            if Self.isLocked(data) {
                locked += 1
                lockedSsos.append(sso)
            } else if JSONX.code(data) == 0 {
                ok += 1
                let h = Self.holdNum(data, gid: gid)
                if h > 0 { holds.append(h) }
            } else {
                errors += 1
            }

            let st = currentState()
            emit(st == .paused ? .paused : .running, "扫描中 \(done)/\(total)")
        }

        let finishedAll = done >= total && !rateHit && !stoppedEarly
        if currentState() != .rateCool {
            setState(finishedAll ? .done : .stopped)
        }
        return LocalLiveHoldSummary(
            finishedAll: finishedAll,
            stopped: stoppedEarly || currentState() == .stopped,
            rateHit: rateHit,
            done: done,
            total: total,
            okCount: ok,
            locked: locked,
            rate: rate,
            errors: errors,
            holds: holds,
            lockedSsos: lockedSsos
        )
    }

    private static func isRate(_ data: [String: Any]) -> Bool {
        let code = JSONX.code(data)
        if code == 2800001 || code == 429 { return true }
        let msg = JSONX.message(data)
        return ["用户行为异常", "行为异常", "5分钟", "过于频繁", "操作频繁"].contains(where: { msg.contains($0) })
    }

    private static func isLocked(_ data: [String: Any]) -> Bool {
        let code = JSONX.code(data)
        let msg = JSONX.message(data)
        if code == 200002 { return true }
        return ["上锁", "未开放", "已关闭", "关闭持仓", "无法查看", "仓库上锁"].contains(where: { msg.contains($0) })
    }

    private static func holdNum(_ data: [String: Any], gid: Int64) -> Int {
        let list = JSONX.dataList(data)
        for g in list {
            let id = JSONX.int64Val(g["id"])
                ?? JSONX.int64Val(g["groupId"])
                ?? JSONX.int64Val(g["digitalCollectionGroupId"])
                ?? 0
            let alt = JSONX.int64Val(g["albumId"]) ?? JSONX.int64Val(g["collectionId"]) ?? 0
            if id != gid && alt != gid { continue }
            let h = Int(JSONX.int64Val(g["holdNum"]) ?? JSONX.int64Val(g["quantity"]) ?? JSONX.int64Val(g["count"]) ?? 0)
            return max(0, h)
        }
        return 0
    }
}

private extension String {
    func ifEmpty(_ fallback: String) -> String { isEmpty ? fallback : self }
}
