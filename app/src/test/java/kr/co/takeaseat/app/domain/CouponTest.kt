package kr.co.takeaseat.app.domain

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CouponTest {
    @Test fun `할인 설명`() {
        assertEquals("5,000원 할인", describeCouponDiscount("amount", 5000, null))
        assertEquals("10% 할인 (최대 3,000원)", describeCouponDiscount("rate", 10, 3000))
        assertEquals("10% 할인", describeCouponDiscount("rate", 10, null))
    }

    @Test fun `지난 미사용은 만료로 보인다`() {
        val now = Instant.parse("2026-12-07T00:00:00Z")
        val c = CustomerCoupon("c1", 1, name = "x", expiresAt = "2026-12-06T14:59:59.000Z")
        assertEquals("expired", couponDisplayStatus(c, now))
        assertEquals("used", couponDisplayStatus(c.copy(status = "used"), now))
        assertEquals("active", couponDisplayStatus(c.copy(expiresAt = null), now))
    }

    @Test fun `상품 항목`() {
        val p = CouponProduct("p", "x", discountType = "rate", discountValue = 10, maxDiscount = 3000, oncePerCustomer = true)
        assertEquals(
            listOf("중복 발권" to "고객당 1장", "할인 방식" to "정률(%)", "할인율(%)" to "10% (최대 3,000원)", "최소 결제금액" to "제한없음", "유효기간" to "무기한"),
            couponProductSpecs(p),
        )
    }

    @Test fun `상품 저장 검사`() {
        assertEquals("쿠폰 이름을 입력해 주세요.", couponDraftError(" ", "amount", "1"))
        assertEquals("할인값을 입력해 주세요.", couponDraftError("a", "amount", ""))
        assertEquals("할인율은 0~100 사이여야 합니다.", couponDraftError("a", "rate", "101"))
        assertNull(couponDraftError("a", "rate", "100"))
    }
}
