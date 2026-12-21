import Foundation

/// 本机持仓活扫：单票、直连、人工节奏（随机间隔/抖动/间歇休息）、可暂停。不对代理。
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
    /// 根因：2800001 按「本机出口 × other 扇出次数」计（ok+locked 都算）；约 20 次触顶。
    /// 同出口换票 / 换 device-id 无效；自己仓不受影响。多票不能加配额。
    static let gapMinMs: UInt64 = 3_500
    static let gapMaxMs: UInt64 = 5_500
    static let jitterMaxMs: UInt64 = 1_200
    static let restEveryMin: Int = 10
    static let restEveryMax: Int = 16
    static let restMinMs: UInt64 = 12_000
    static let restMaxMs: UInt64 = 28_000
    static let gapMs: UInt64 = 4_500
    /// 保留字段：同出口下多票无额外配额，仅作兼容；真实上限看 sessionBizCap
    static let perLaneBizCap: Int = 12
    /// 同出口单会话安全帽（实测 first_rate≈20；ok+locked 合计；预留余量）
    static let sessionBizCap: Int = 15
    /// 触顶后被动冷却（秒）。实测：纯被动 600s 仍热，约 900s 后新票可通。
    static let coolHintSec: Int = 900

    static func canUse(siteUsername: String?) -> Bool {
        let u = (siteUsername ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return allowPhones.contains(u)
    }

    static func randMs(min: UInt64, max: UInt64) -> UInt64 {
        guard max > min else { return min }
        return min + UInt64.random(in: 0...(max - min))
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
    ///   - tokens: 日活车道票；多张时轮询，单张则退化为单票
    ///   - onProgress: 主线程外回调；UI 侧自行派发主线程
    func run(
        tokens: [String],
        gid: Int64,
        ssos: [String],
        onProgress: @escaping (LocalLiveHoldProgress) -> Void
    ) async -> LocalLiveHoldSummary {
        setState(.running)
        let lanes = tokens.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
        guard !lanes.isEmpty else {
            setState(.stopped)
            return LocalLiveHoldSummary(
                finishedAll: false, stopped: true, rateHit: false,
                done: 0, total: ssos.count, okCount: 0, locked: 0, rate: 0, errors: 0,
                holds: [], lockedSsos: []
            )
        }
        var clients: [(tok: String, client: IboxClient, biz: Int)] = lanes.map { tok in
            (
                tok,
                IboxClient(
                    token: tok,
                    proxyLine: nil,
                    connectMs: 8_000,
                    readMs: 18_000,
                    deviceIdMode: .stableMD5,
                    liveHoldHeaders: true
                ),
                0
            )
        }
        var alive = Array(clients.indices)
        var holds: [Int] = []
        var lockedSsos: [String] = []
        var ok = 0, locked = 0, rate = 0, errors = 0, done = 0
        var stoppedEarly = false
        var rateHit = false
        let total = ssos.count
        var sinceRest = 0
        var nextRestAt = Int.random(in: LocalLiveHoldGate.restEveryMin...LocalLiveHoldGate.restEveryMax)
        var rr = 0

        func emit(_ status: LocalLiveHoldRunState, _ msg: String) {
            onProgress(LocalLiveHoldProgress(
                done: done, total: total, ok: ok, locked: locked, rate: rate, errors: errors,
                holds: holds, lockedSsos: lockedSsos, message: msg, status: status
            ))
        }

        func waitMs(_ ms: UInt64) async -> Bool {
            var left = ms
            while left > 0 {
                if currentState() == .stopped { return false }
                while currentState() == .paused {
                    try? await Task.sleep(nanoseconds: 200_000_000)
                    if currentState() == .stopped { return false }
                }
                if currentState() == .stopped { return false }
                let slice = min(left, 50)
                try? await Task.sleep(nanoseconds: slice * 1_000_000)
                left -= slice
            }
            return currentState() != .stopped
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
            if alive.isEmpty {
                rateHit = true
                setState(.rateCool)
                emit(.rateCool, "车道票均已频控，请稍后继续")
                stoppedEarly = true
                break
            }

            let preJitter = LocalLiveHoldGate.randMs(min: 80, max: 600)
            if !(await waitMs(preJitter)) {
                stoppedEarly = true
                break
            }

            let ai = rr % alive.count
            let idx = alive[ai]
            rr += 1
            let path =
                "/personal-center-service/users/other/\(sso)/digital-collection-groups" +
                "?pageNo=1&pageSize=50&groupType=0"
            let data = await clients[idx].client.get(path)
            done += 1

            if Self.isRate(data) {
                // 出口共享：一枪 2800001 后同出口其它票也会热，立刻整批收束，勿换票续扫
                rate += 1
                rateHit = true
                setState(.rateCool)
                let hint = LocalLiveHoldGate.coolHintSec / 60
                emit(
                    .rateCool,
                    "出口 other 配额触顶 · 请被动冷却 ≥\(hint) 分钟后再续扫（中途勿探）"
                )
                stoppedEarly = true
                break
            }
            if Self.isLocked(data) {
                locked += 1
                lockedSsos.append(sso)
                clients[idx].biz += 1
                sinceRest += 1
            } else if JSONX.code(data) == 0 {
                ok += 1
                clients[idx].biz += 1
                sinceRest += 1
                let h = Self.holdNum(data, gid: gid)
                if h > 0 { holds.append(h) }
            } else {
                errors += 1
            }

            if clients[idx].biz >= LocalLiveHoldGate.perLaneBizCap {
                alive.removeAll { $0 == idx }
                emit(.running, "车道达上限，剩余 \(alive.count) 票 · \(done)/\(total)")
            }

            // 同出口会话安全帽：主动收束，避免逼近 ~20 业务频控
            if (ok + locked) >= LocalLiveHoldGate.sessionBizCap, done < total {
                emit(.running, "本批安全上限 \(LocalLiveHoldGate.sessionBizCap)，请冷却后继续")
                stoppedEarly = true
                break
            }

            let st = currentState()
            emit(
                st == .paused ? .paused : .running,
                "扫描中 \(done)/\(total) · 车道 \(alive.count)/\(lanes.count)"
            )

            guard done < total else { break }
            if alive.isEmpty {
                rateHit = true
                setState(.rateCool)
                emit(.rateCool, "车道票用尽，请稍后继续")
                stoppedEarly = true
                break
            }

            if sinceRest >= nextRestAt {
                let rest = LocalLiveHoldGate.randMs(
                    min: LocalLiveHoldGate.restMinMs,
                    max: LocalLiveHoldGate.restMaxMs
                )
                emit(.running, String(format: "间歇休息 %.0fs · 已扫 %d/%d", Double(rest) / 1000, done, total))
                if !(await waitMs(rest)) {
                    stoppedEarly = true
                    break
                }
                sinceRest = 0
                nextRestAt = Int.random(in: LocalLiveHoldGate.restEveryMin...LocalLiveHoldGate.restEveryMax)
                continue
            }

            let gap = LocalLiveHoldGate.randMs(
                min: LocalLiveHoldGate.gapMinMs,
                max: LocalLiveHoldGate.gapMaxMs
            )
            let jitter = LocalLiveHoldGate.randMs(min: 0, max: LocalLiveHoldGate.jitterMaxMs)
            if !(await waitMs(gap + jitter)) {
                stoppedEarly = true
                break
            }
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
