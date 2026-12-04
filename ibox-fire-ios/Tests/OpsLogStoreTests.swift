import XCTest
@testable import ibox_fire

final class OpsLogStoreTests: XCTestCase {
    override func setUp() {
        super.setUp()
        OpsLogStore.clear()
    }

    override func tearDown() {
        OpsLogStore.clear()
        super.tearDown()
    }

    func testAppendLoadAndClearMode() {
        OpsLogStore.append(mode: "ring", line: "[12:00:00] 互刷开始")
        OpsLogStore.append(mode: "buy", line: "[12:00:01] 捡漏一轮")
        let all = OpsLogStore.load()
        XCTAssertEqual(all.count, 2)
        XCTAssertEqual(all[0].mode, "buy") // 最新在前
        XCTAssertTrue(all[0].line.contains("捡漏"))

        OpsLogStore.clearMode("ring")
        let left = OpsLogStore.load()
        XCTAssertEqual(left.count, 1)
        XCTAssertEqual(left[0].mode, "buy")
    }

    func testShellLogKeysNormalize() {
        XCTAssertEqual(ShellLogKeys.normalize("price_alert"), "push_watch")
        XCTAssertEqual(ShellLogKeys.normalize("query_purchase"), "query")
        XCTAssertEqual(ShellLogKeys.normalize("ring"), "ring")
    }
}
