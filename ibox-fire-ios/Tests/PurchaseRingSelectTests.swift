import XCTest
@testable import ibox_fire

final class PurchaseRingSelectTests: XCTestCase {
    private func s(_ phone: String, hold: Int, buy: Int) -> PurchaseRingSelect.Slot {
        .init(phone: phone, holdCount: hold, buyCount: buy)
    }

    func testPickHolderSellsToNextUnderTarget() {
        let slots = [s("111", hold: 1, buy: 0), s("222", hold: 0, buy: 0), s("333", hold: 0, buy: 0)]
        let p = PurchaseRingSelect.pickPair(slots: slots, targetBuys: 2)!
        XCTAssertEqual(p.sellerPhone, "111")
        XCTAssertEqual(p.buyerPhone, "222")
    }

    func testSkipFullBuyer() {
        let slots = [s("111", hold: 1, buy: 0), s("222", hold: 0, buy: 2), s("333", hold: 0, buy: 0)]
        let p = PurchaseRingSelect.pickPair(slots: slots, targetBuys: 2)!
        XCTAssertEqual(p.sellerPhone, "111")
        XCTAssertEqual(p.buyerPhone, "333")
    }

    func testAccountBlockerDetectsPayPwd() {
        XCTAssertTrue(PurchaseRingSelect.isAccountBlocker("自动支付失败: C00003 交易密码过期"))
        XCTAssertTrue(PurchaseRingSelect.isAccountBlocker("支付密码错误"))
        XCTAssertTrue(PurchaseRingSelect.isAccountBlocker("寄售密码不正确"))
        XCTAssertFalse(PurchaseRingSelect.isAccountBlocker("网络超时"))
        XCTAssertFalse(PurchaseRingSelect.isAccountBlocker(nil))
        XCTAssertEqual(
            PurchaseRingSelect.issuePhone(message: "C00003 交易密码过期", sellerPhone: "1325", buyerPhone: "7494"),
            "7494"
        )
        XCTAssertEqual(
            PurchaseRingSelect.issuePhone(message: "寄售密码错误", sellerPhone: "1325", buyerPhone: "7494"),
            "1325"
        )
    }

    func testValidateReadyRequiresPasswords() {
        let ok = IboxAccount(
            id: "1", token: "t", uid: 1, phone: "13800001111",
            payPassword: "111111", consignPassword: "222222"
        )
        let bad = ok.withPhonePay(id: "2", uid: 2, phone: "13900002222", pay: "")
        XCTAssertNil(PurchaseRingSelect.validateReady(
            accounts: [ok, ok.withPhonePay(id: "3", uid: 3, phone: "137")],
            gid: 1, price: 1, targetBuys: 2
        ))
        let err = PurchaseRingSelect.validateReady(accounts: [ok, bad], gid: 1, price: 1, targetBuys: 2)
        XCTAssertTrue(err?.contains("13900002222") == true || err?.contains("支付密码") == true)
    }
}

private extension IboxAccount {
    func withPhonePay(id: String, uid: Int64, phone: String, pay: String = "111111") -> IboxAccount {
        IboxAccount(
            id: id,
            token: token,
            uid: uid,
            phone: phone,
            note: note,
            deviceId: deviceId,
            payPassword: pay,
            consignPassword: consignPassword.isEmpty ? "222222" : consignPassword,
            loginVia: loginVia,
            alive: alive,
            issueHint: issueHint,
            updatedAt: updatedAt,
            active: false
        )
    }
}
