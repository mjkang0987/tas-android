package kr.co.takeaseat.app.domain

import kotlinx.serialization.Serializable

// 웹 `hooks/useBookingRequests.ts` BookingRequestDto · `utils/messageOffer.ts` 이식. 온라인 예약(고객 예약 페이지)의 신청·변경·취소 요청.

@Serializable
data class BookingSlot(val date: String, val startTime: String, val endTime: String, val serviceSummary: String = "")

@Serializable
data class BookingRequest(
    val id: String,
    val legacyId: Int? = null,
    val kind: String, // new · change · cancel
    val customerName: String = "",
    val assigneeName: String? = null,
    val requestedAt: String? = null,
    val current: BookingSlot,
    val requestedChange: BookingSlot? = null,
)

object BookingDecision {
    const val APPROVE = "approve"
    const val REJECT = "reject"
}

/** 웹 messageKindForRequestDecision — 결정 뒤 손님에게 권할 안내. 변경·취소 요청을 거절하면 예약이 그대로라 없다. */
fun messageKindForRequestDecision(kind: String, decision: String): MessageKind? = when {
    decision == BookingDecision.REJECT -> if (kind == "new") MessageKind.CANCEL else null
    kind == "new" -> MessageKind.CONFIRM
    kind == "change" -> MessageKind.CHANGE
    kind == "cancel" -> MessageKind.CANCEL
    else -> null
}

/** 웹 BookingRequestSection formatMd — "2026-12-07" → "12/7". */
fun formatMonthDay(date: String): String {
    val parts = date.split("-")
    if (parts.size != 3) return date.ifEmpty { "-" }
    return "${parts[1].toIntOrNull() ?: parts[1]}/${parts[2].toIntOrNull() ?: parts[2]}"
}
