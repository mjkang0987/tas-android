package kr.co.takeaseat.app.domain

import java.time.LocalDate
import java.time.format.DateTimeParseException

// 웹 `features/messages/template.ts` 이식 — 손님에게 보낼 예약 안내(사장님이 복사·문자·카카오톡으로 보낸다. 서버는 보내지 않는다).
// 기본 문구·규칙은 웹과 같아야 한다(게스트 스냅샷 `messageTemplates` 도 같은 모양).

enum class MessageKind(val key: String, val label: String) {
    CONFIRM("confirm", "예약 확정"),
    CHANGE("change", "예약 변경"),
    CANCEL("cancel", "예약 취소"),
    REMIND("remind", "전날 안내"),
}

const val MESSAGE_TEMPLATE_MAX_LENGTH = 1000

val DEFAULT_MESSAGE_TEMPLATES: Map<MessageKind, String> = mapOf(
    MessageKind.CONFIRM to "[{매장명}] {고객명}님, 예약이 확정되었어요.\n일시: {날짜} {시간}\n서비스: {서비스}\n담당: {담당자}\n예약 조회: {예약 조회 링크}\n방문을 기다릴게요. 감사합니다.",
    MessageKind.CHANGE to "[{매장명}] {고객명}님, 예약이 변경되었어요.\n바뀐 일시: {날짜} {시간}\n서비스: {서비스}\n담당: {담당자}\n예약 조회: {예약 조회 링크}\n확인 부탁드려요. 감사합니다.",
    MessageKind.CANCEL to "[{매장명}] {고객명}님, {날짜} {시간} 예약이 취소되었어요.\n다음에 또 찾아 주세요. 감사합니다.",
    MessageKind.REMIND to "[{매장명}] {고객명}님, 내일 예약을 알려 드려요.\n일시: {날짜} {시간}\n서비스: {서비스}\n담당: {담당자}\n예약 조회: {예약 조회 링크}\n일정이 바뀌면 미리 알려 주세요. 내일 뵐게요.",
)

val MESSAGE_VARIABLES = listOf("고객명", "날짜", "시간", "서비스", "담당자", "매장명", "예약 조회 링크")

private val VARIABLE_PATTERN = Regex("\\{(" + MESSAGE_VARIABLES.joinToString("|") { Regex.escape(it) } + ")\\}")

/** 사장님이 고친 종류만 담긴다(키는 웹과 같은 confirm·change·cancel·remind). 없으면 기본 문구 */
fun templateFor(templates: Map<String, String>, kind: MessageKind): String =
    templates[kind.key] ?: DEFAULT_MESSAGE_TEMPLATES.getValue(kind)

/** 값을 채운다. 값이 다 빈 변수만 있는 줄(담당자 없는 "담당: {담당자}")은 통째로 뺀다. 모르는 중괄호는 그대로 둔다 */
fun fillMessageTemplate(template: String, values: Map<String, String>): String =
    template.split("\n")
        .filter { line ->
            val vars = VARIABLE_PATTERN.findAll(line).map { it.groupValues[1] }.toList()
            vars.isEmpty() || vars.any { values[it].orEmpty().isNotBlank() }
        }
        .joinToString("\n") { line -> VARIABLE_PATTERN.replace(line) { values[it.groupValues[1]].orEmpty().trim() } }
        .trim()

/** 저장 전 정리: 아는 종류·비지 않은 글만, 글자(코드포인트) 단위 길이 상한, 기본 문구와 같으면 뺀다 */
fun parseMessageTemplates(raw: Map<String, String>): Map<String, String> = buildMap {
    for (kind in MessageKind.entries) {
        val value = raw[kind.key] ?: continue
        if (value.isBlank()) continue
        val text = if (value.codePointCount(0, value.length) > MESSAGE_TEMPLATE_MAX_LENGTH) {
            value.substring(0, value.offsetByCodePoints(0, MESSAGE_TEMPLATE_MAX_LENGTH))
        } else {
            value
        }
        if (text != DEFAULT_MESSAGE_TEMPLATES.getValue(kind)) put(kind.key, text)
    }
}

/** '2026-12-05' → '12월 5일(토)' */
fun formatMessageDate(dateKey: String): String = try {
    val d = LocalDate.parse(dateKey)
    "${d.monthValue}월 ${d.dayOfMonth}일(${WEEKDAYS[d.dayOfWeek.value - 1]})"
} catch (_: DateTimeParseException) {
    dateKey
}

/**
 * 웹 shouldOfferConfirmOnCreate — 새 예약을 저장한 직후 확정 안내를 권할지.
 * 전화번호 없음(보낼 곳 없음), 지난 날짜(기록용 입력), 네이버 예약(네이버가 알린다), 확정 전 상태, 지운 고객은 권하지 않는다.
 */
fun shouldOfferConfirmOnCreate(reservation: Reservation, customer: Customer?, today: String): Boolean =
    (reservation.status ?: ReservationStatus.ACTIVE) == ReservationStatus.ACTIVE &&
        reservation.naverBookingId.isNullOrEmpty() &&
        reservation.date >= today &&
        customer?.deleted != true &&
        customer?.tel.orEmpty().any { it in '0'..'9' }

/** 상태 변경 → 손님에게 보낼 안내 종류. 해당 없으면 null(노쇼·완료·결제·메모, 확정대기인 채로 옮긴 것) */
fun messageKindForStatusChange(before: Reservation, after: Reservation): MessageKind? {
    val prev = before.status ?: ReservationStatus.ACTIVE
    val next = after.status ?: ReservationStatus.ACTIVE
    if (prev != ReservationStatus.CANCELLED && next == ReservationStatus.CANCELLED) return MessageKind.CANCEL
    if (prev == ReservationStatus.REQUESTED && next == ReservationStatus.ACTIVE) return MessageKind.CONFIRM
    if (next != ReservationStatus.ACTIVE) return null
    val changed = before.date != after.date ||
        before.startTime != after.startTime ||
        (before.assigneeId ?: 0) != (after.assigneeId ?: 0) ||
        before.service != after.service
    return if (changed) MessageKind.CHANGE else null
}

/** 시트에 채울 값. 앱은 게스트라 고객 예약 페이지(예약 조회 링크)가 없다 — 그 줄은 빠진다 */
fun messageValues(reservation: Reservation, customer: Customer?, assigneeName: String?, storeName: String?): Map<String, String> = mapOf<String, String>(
    "고객명" to (if (customer?.deleted == true) "" else customer?.name.orEmpty()),
    "날짜" to formatMessageDate(reservation.date),
    "시간" to reservation.startTime,
    "서비스" to reservation.service,
    "담당자" to assigneeName.orEmpty(),
    "매장명" to storeName.orEmpty(),
    "예약 조회 링크" to "",
)

/**
 * 한 종류의 문구 틀을 저장한다. 기본 문구와 같으면 빼서(웹과 같다) 기본으로 돌아간다.
 * 앱이 모르는 종류(웹에 새로 생긴 키)는 손대지 않고 그대로 둔다. 서버 PATCH 가 통째로 덮어써서 빼면 웹 문구가 지워진다.
 */
fun saveMessageTemplate(snapshot: LocalDbSnapshot, kind: MessageKind, text: String): LocalDbSnapshot {
    val merged = snapshot.messageTemplates + (kind.key to text)
    val known = MessageKind.entries.map { it.key }.toSet()
    return snapshot.copy(messageTemplates = merged.filterKeys { it !in known } + parseMessageTemplates(merged))
}
