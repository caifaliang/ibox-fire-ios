import XCTest
@testable import ibox_fire

final class IboxAccountStoreTests: XCTestCase {
    private var defaults: UserDefaults!
    private var store: IboxAccountStore!
    private let suite = "ibox.account.store.tests.\(UUID().uuidString)"

    override func setUp() {
        super.setUp()
        defaults = UserDefaults(suiteName: suite)
        defaults.removePersistentDomain(forName: suite)
        store = IboxAccountStore(defaults: defaults, key: "accounts_json")
    }

    override func tearDown() {
        defaults.removePersistentDomain(forName: suite)
        store = nil
        defaults = nil
        super.tearDown()
    }

    func testUpsertSameUidUpdatesNotDuplicates() {
        store.upsert(IboxAccount(id: "a", token: "t1", uid: 1, note: "一号"))
        store.upsert(IboxAccount(id: "b", token: "t2", uid: 1, note: "一号改", active: true))
        let list = store.load()
        XCTAssertEqual(list.count, 1)
        XCTAssertEqual(list[0].token, "t2")
        XCTAssertEqual(list[0].note, "一号改")
        XCTAssertTrue(list[0].active)
        XCTAssertEqual(list[0].id, "a")
    }

    func testSetActiveClearsOthers() {
        store.upsert(IboxAccount(id: "a", token: "t1", uid: 1, active: true))
        store.upsert(IboxAccount(id: "b", token: "t2", uid: 2, active: false))
        store.setActive("b")
        let list = store.load()
        XCTAssertTrue(list.first { $0.id == "b" }?.active == true)
        XCTAssertTrue(list.first { $0.id == "a" }?.active == false)
    }

    func testUpsertPreservesPasswordsWhenBlank() {
        store.upsert(
            IboxAccount(id: "a", token: "t1", uid: 1, payPassword: "111111", consignPassword: "222222")
        )
        store.upsert(IboxAccount(id: "a", token: "t1", uid: 1, payPassword: "", consignPassword: ""))
        let a = store.load()[0]
        XCTAssertEqual(a.payPassword, "111111")
        XCTAssertEqual(a.consignPassword, "222222")
    }
}
