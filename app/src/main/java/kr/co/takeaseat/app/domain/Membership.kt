package kr.co.takeaseat.app.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeParseException
import kotlinx.serialization.Serializable

// 웹 `features/memberships/model.ts` · `settings/MembershipManageSection.tsx` 이식. 회원권은 계정 매장 전용(서버 /api/memberships).

@Serializable
data class MembershipProduct(
    val id: String,
    val name: String,
    val totalCount: Int? = null, // null = 무제한(기간권)
    val validDays: Int? = null, // null = 무기한
    val price: Int = 0,
    val status: String = "active", // active | archived
)

@Serializable
data class CustomerMembership(
    val id: String,
    val customerId: Int, // 고객 legacyId
    val productId: String? = null,
    val name: String,
    val totalCount: Int? = null,
    val remainingCount: Int? = null,
    val issuedAt: String = "",
    val expiresAt: String? = null,
    val status: String = "active", // active | expired | used_up | cancelled
    val salePrice: Int? = null, // 판매분이면 금액, 기존 등록이면 null
    val salePaymentMethod: String? = null,
)

@Serializable
data class MembershipsResponse(val products: List<MembershipProduct> = emptyList(), val memberships: List<CustomerMembership> = emptyList())

/** 웹 MEMBERSHIP_STATUS_LABEL */
fun membershipStatusLabel(status: String): String = when (status) {
    "active" -> "사용중"
    "expired" -> "만료"
    "used_up" -> "소진"
    "cancelled" -> "취소"
    else -> status
}

/** 웹 describeProduct — "10회 · 30일" / "무제한 · 무기한" */
fun describeMembershipProduct(p: MembershipProduct): String =
    "${p.totalCount?.let { "${it}회" } ?: "무제한"} · ${p.validDays?.let { "${it}일" } ?: "무기한"}"

/** 서버 ISO 시각 → 이 기기 날짜(웹 toLocalDateKey). 못 읽으면 앞 10자. */
fun isoToDateKey(iso: String, zone: ZoneId = ZoneId.systemDefault()): String =
    try { Instant.parse(iso).atZone(zone).toLocalDate().toString() } catch (_: DateTimeParseException) { iso.take(10) }

/** 웹 expiryText — "~2026-12-31" / "무기한" */
fun expiryText(expiresAt: String?): String = expiresAt?.let { "~${isoToDateKey(it)}" } ?: "무기한"

/** 웹 describeBenefitMembership + 발급 목록 줄 — "남은 3/5회 · ~2026-12-31 · 사용중 · 판매 50,000원 (카드)" */
fun describeIssuedMembership(m: CustomerMembership): String {
    val count = m.totalCount?.let { "남은 ${m.remainingCount ?: 0}/${it}회" } ?: "무제한"
    val sale = m.salePrice?.let { "판매 ${formatPrice(it)}${m.salePaymentMethod?.let { pm -> " ($pm)" } ?: ""}" } ?: "기존 등록"
    return "$count · ${expiryText(m.expiresAt)} · ${membershipStatusLabel(m.status)} · $sale"
}

/** 웹 목록 버튼 — 횟수권이 남았으면 '사용', 쓴 적 있으면 '복원'. 취소한 것은 버튼 없음. */
fun canUseMembership(m: CustomerMembership) = m.status != "cancelled" && m.totalCount != null && (m.remainingCount ?: 0) > 0
fun canRestoreMembership(m: CustomerMembership) = m.status != "cancelled" && m.totalCount != null && (m.remainingCount ?: 0) < m.totalCount
fun canCancelMembership(m: CustomerMembership) = m.status == "active"

/** 회원권·쿠폰 발급 방식 — 판매(그날 매출) / 기존 등록(매출 없음). */
enum class IssueMode { Sale, Carryover }

/** 웹 handleIssue 의 검사 차례 그대로. 통과면 null. */
fun membershipIssueError(
    customerId: Int, product: MembershipProduct?, mode: IssueMode, price: String, remaining: String, expiresAt: String,
): String? {
    if (customerId == 0) return "고객을 선택해 주세요."
    if (product == null) return "회원권을 선택해 주세요."
    if (mode == IssueMode.Sale && price.isBlank()) return "판매 금액을 입력해 주세요."
    if (mode == IssueMode.Carryover) {
        val total = product.totalCount
        val left = remaining.filter { it.isDigit() }.toIntOrNull() ?: 0
        if (total != null && (left == 0 || left > total)) return "남은 횟수를 1~${total}회로 입력해 주세요."
        if (total == null && expiresAt.isBlank()) return "기간권은 만료일을 입력해 주세요."
    }
    return null
}

/** 웹 상품 폼 저장 값 — 빈 칸은 null(무제한·무기한), 가격은 0. 이름이 비면 오류 문구. */
fun membershipProductDraftError(name: String): String? = if (name.isBlank()) "회원권 이름을 입력해 주세요." else null
