package kr.co.takeaseat.app.domain

import java.time.Instant
import java.time.format.DateTimeParseException
import kotlinx.serialization.Serializable

// 웹 `features/coupons/model.ts` · `settings/CouponManageSection.tsx` 이식. 쿠폰은 계정 매장 전용(서버 /api/coupons).

@Serializable
data class CouponProduct(
    val id: String,
    val name: String,
    val discountType: String = "amount", // amount(원) | rate(%)
    val discountValue: Int = 0,
    val maxDiscount: Int? = null, // 정률 상한(null = 무제한)
    val minOrderAmount: Int? = null, // null = 제한없음
    val validDays: Int? = null, // null = 무기한
    val oncePerCustomer: Boolean = false,
    val status: String = "active",
)

@Serializable
data class CustomerCoupon(
    val id: String,
    val customerId: Int, // 고객 legacyId
    val productId: String? = null,
    val name: String,
    val discountType: String = "amount",
    val discountValue: Int = 0,
    val maxDiscount: Int? = null,
    val minOrderAmount: Int? = null,
    val issuedAt: String = "",
    val expiresAt: String? = null,
    val usedAt: String? = null,
    val status: String = "active", // active | used | expired | cancelled
)

@Serializable
data class CouponsResponse(val products: List<CouponProduct> = emptyList(), val coupons: List<CustomerCoupon> = emptyList())

/** 웹 COUPON_STATUS_LABEL */
fun couponStatusLabel(status: String): String = when (status) {
    "active" -> "미사용"
    "used" -> "사용"
    "expired" -> "만료"
    "cancelled" -> "취소"
    else -> status
}

/** 웹 describeCouponDiscount — "5,000원 할인" / "10% 할인 (최대 3,000원)" */
fun describeCouponDiscount(type: String, value: Int, maxDiscount: Int?): String =
    if (type == "amount") "${formatPrice(value)} 할인"
    else "$value% 할인${maxDiscount?.let { " (최대 ${formatPrice(it)})" } ?: ""}"

/** 웹 couponDisplayStatus — 만료 처리 작업이 없어, 미사용이라도 만료일이 지났으면 만료로 본다. */
fun couponDisplayStatus(c: CustomerCoupon, now: Instant = Instant.now()): String {
    val expires = c.expiresAt?.let { try { Instant.parse(it) } catch (_: DateTimeParseException) { null } }
    return if (c.status == "active" && expires != null && !expires.isAfter(now)) "expired" else c.status
}

/** 웹 productSpecs — 쿠폰 상품 카드의 항목(폼과 같은 차례). */
fun couponProductSpecs(p: CouponProduct): List<Pair<String, String>> = listOf(
    "중복 발권" to if (p.oncePerCustomer) "고객당 1장" else "제한없음",
    "할인 방식" to if (p.discountType == "amount") "정액(원)" else "정률(%)",
    (if (p.discountType == "amount") "할인액(원)" else "할인율(%)") to
        if (p.discountType == "amount") formatPrice(p.discountValue)
        else "${p.discountValue}%${p.maxDiscount?.let { " (최대 ${formatPrice(it)})" } ?: ""}",
    "최소 결제금액" to (p.minOrderAmount?.let(::formatPrice) ?: "제한없음"),
    "유효기간" to (p.validDays?.let { "${it}일" } ?: "무기한"),
)

/** 웹 handleSaveProduct 검사 차례. 통과면 null. */
fun couponDraftError(name: String, type: String, value: String): String? {
    if (name.isBlank()) return "쿠폰 이름을 입력해 주세요."
    if (value.isBlank()) return "할인값을 입력해 주세요."
    val v = value.toIntOrNull() ?: return "할인값이 올바르지 않습니다."
    if (v < 0) return "할인값이 올바르지 않습니다."
    if (type == "rate" && v > 100) return "할인율은 0~100 사이여야 합니다."
    return null
}
