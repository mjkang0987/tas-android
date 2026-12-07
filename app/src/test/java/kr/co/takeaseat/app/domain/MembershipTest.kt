package kr.co.takeaseat.app.domain

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MembershipTest {
    private val ten = MembershipProduct("p1", "10회권", totalCount = 10, validDays = 30, price = 100000)
    private val period = MembershipProduct("p2", "한달권", totalCount = null, validDays = null, price = 50000)

    @Test fun `상품 설명`() {
        assertEquals("10회 · 30일", describeMembershipProduct(ten))
        assertEquals("무제한 · 무기한", describeMembershipProduct(period))
    }

    @Test fun `발급 줄 설명 - 서울 날짜로`() {
        val m = CustomerMembership("m1", 1, name = "10회권", totalCount = 5, remainingCount = 3, expiresAt = "2026-12-31T15:00:00.000Z", salePrice = 50000, salePaymentMethod = "카드")
        assertEquals("2027-01-01", isoToDateKey(m.expiresAt!!, ZoneId.of("Asia/Seoul")))
        val carry = m.copy(totalCount = null, expiresAt = null, salePrice = null, status = "used_up")
        assertEquals("무제한 · 무기한 · 소진 · 기존 등록", describeIssuedMembership(carry))
    }

    @Test fun `사용·복원·취소 버튼`() {
        val m = CustomerMembership("m1", 1, name = "x", totalCount = 5, remainingCount = 5)
        assertTrue(canUseMembership(m)); assertFalse(canRestoreMembership(m)); assertTrue(canCancelMembership(m))
        val used = m.copy(remainingCount = 0, status = "used_up")
        assertFalse(canUseMembership(used)); assertTrue(canRestoreMembership(used)); assertFalse(canCancelMembership(used))
        assertFalse(canRestoreMembership(used.copy(status = "cancelled")))
        assertFalse(canUseMembership(m.copy(totalCount = null)))
    }

    @Test fun `발급 검사 - 웹 순서`() {
        assertEquals("고객을 선택해 주세요.", membershipIssueError(0, ten, IssueMode.Sale, "1", "", ""))
        assertEquals("회원권을 선택해 주세요.", membershipIssueError(1, null, IssueMode.Sale, "1", "", ""))
        assertEquals("판매 금액을 입력해 주세요.", membershipIssueError(1, ten, IssueMode.Sale, "", "", ""))
        assertNull(membershipIssueError(1, ten, IssueMode.Sale, "0", "", ""))
        assertEquals("남은 횟수를 1~10회로 입력해 주세요.", membershipIssueError(1, ten, IssueMode.Carryover, "", "11", ""))
        assertEquals("남은 횟수를 1~10회로 입력해 주세요.", membershipIssueError(1, ten, IssueMode.Carryover, "", "", ""))
        assertNull(membershipIssueError(1, ten, IssueMode.Carryover, "", "3", ""))
        assertEquals("기간권은 만료일을 입력해 주세요.", membershipIssueError(1, period, IssueMode.Carryover, "", "", ""))
        assertNull(membershipIssueError(1, period, IssueMode.Carryover, "", "", "2027-01-01"))
    }
}
