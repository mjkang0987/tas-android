package kr.co.takeaseat.app.domain

import kotlinx.serialization.Serializable

// 웹 `features/store-settings/model.ts`(예약 규칙·안내문구·슬러그) · `features/notices/model.ts` 이식. 계정 매장 전용.

/** 웹 DEFAULT_BOOKING_TEXTS — 비어 있으면 이 문구로 채워 보여준다(그대로 저장하면 고객에게 나간다). */
object DefaultBookingTexts {
    const val NOTICE = "예약 신청 후 매장 확인을 거쳐 확정됩니다. 확정 결과는 예약 조회 페이지에서 확인하실 수 있습니다."
    const val DONE = "예약 신청이 접수되었습니다. 매장 확인 후 확정되며, 결과는 예약 조회 페이지에서 확인하실 수 있습니다."
    const val CONFIRM = "예약이 확정되었습니다. 예약 시간에 맞춰 방문해 주세요. 변경이나 취소가 필요하시면 이 페이지에서 요청해 주세요."
    const val CANCEL = "예약이 취소되었습니다. 다시 예약을 원하시면 예약 페이지에서 새로 신청해 주세요."
}

/** 웹 SLOT_OPTIONS — 예약 시간 간격(분) */
val BOOKING_SLOT_OPTIONS = listOf(10, 15, 20, 30, 60)

/** 웹 BOOKING_HOST(운영) — 공개 예약 페이지 주소 */
const val BOOKING_HOST = "book.takeaseat.co.kr"

private val BOOKING_SLUG_PATTERN = Regex("^[a-z0-9](?:[a-z0-9-]{1,30}[a-z0-9])$")
private val CONTACT_TEL_PATTERN = Regex("^[0-9+\\-()\\s]{8,20}$")

/** 웹 isValidBookingSlug — 영문 소문자·숫자·하이픈 3~32자, 하이픈으로 시작·끝 불가. */
fun isValidBookingSlug(slug: String) = BOOKING_SLUG_PATTERN.matches(slug)

/** 웹 contactFormatInvalid 의 반대 — 숫자·하이픈 등 8~20자(입력 그대로 저장). */
fun isValidContactTel(tel: String) = CONTACT_TEL_PATTERN.matches(tel.trim())

/** 웹 handleSave 검사 차례(토스트 문구). 통과면 null. */
fun bookingSettingsSaveError(slug: String, contactTel: String): String? {
    val s = slug.trim().lowercase()
    val tel = contactTel.trim()
    return when {
        s.isEmpty() -> "영문 매장명은 필수입니다."
        !isValidBookingSlug(s) -> "영문 매장명 형식이 올바르지 않습니다."
        tel.isEmpty() -> "매장 연락처는 필수입니다."
        !isValidContactTel(tel) -> "매장 연락처 형식이 올바르지 않습니다."
        else -> null
    }
}

/**
 * 웹 toggleServiceExposure — null = 전체 노출. 하나를 켜고 끈 뒤 전부 켜져 있으면 null 로 돌린다.
 * 순서는 서비스 목록 차례.
 */
fun toggleBookableService(current: List<String>?, all: List<String>, name: String): List<String>? {
    val set = (current ?: all).toMutableSet()
    if (!set.add(name)) set.remove(name)
    val next = all.filter { it in set }
    return if (next.size == all.size) null else next
}

// ---- 공지사항 ----

@Serializable
data class StoreNotice(
    val id: String,
    val category: String = "notice", // notice | event | info
    val title: String = "",
    val body: String = "",
    val visible: Boolean = true,
    val createdAt: String = "",
)

@Serializable
data class NoticesResponse(val notices: List<StoreNotice> = emptyList())

/** 웹 NOTICE_CATEGORIES */
val NOTICE_CATEGORIES = listOf("notice" to "공지", "event" to "이벤트", "info" to "안내")

/** 웹 MAX_VISIBLE_NOTICES — 고객 예약 페이지에 보이는 공지 수 상한 */
const val MAX_VISIBLE_NOTICES = 3

fun noticeCategoryLabel(category: String) = NOTICE_CATEGORIES.firstOrNull { it.first == category }?.second ?: "공지"

/** 웹 visibleLimitReached — 편집 중인 것을 빼고 이미 상한만큼 노출 중이면 새로 노출할 수 없다. */
fun noticeVisibleLimitReached(notices: List<StoreNotice>, editingId: String?) =
    notices.count { it.visible && it.id != editingId } >= MAX_VISIBLE_NOTICES

/** 웹 handleSave 검사 */
fun noticeDraftError(title: String, body: String): String? = when {
    title.isBlank() -> "제목을 입력해 주세요."
    body.isBlank() -> "내용을 입력해 주세요."
    else -> null
}

/** 웹 formatDate — "2026.12.07"(이 기기 날짜) */
fun formatNoticeDate(iso: String): String = isoToDateKey(iso).replace('-', '.').takeIf { it.length == 10 } ?: ""
