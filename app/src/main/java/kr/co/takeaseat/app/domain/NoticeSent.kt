package kr.co.takeaseat.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

// 웹 `features/messages/noticeSent.ts` 이식 — 손님 안내 "보냄 표시". 실제 전송 확인이 아니라 보내기 창의 복사·문자·카카오톡 버튼을 누른 기록이다.
// 서버(`POST·DELETE /api/reservations/notice`)·게스트 스냅샷이 같은 모양을 쓴다.

/** [at]: 누른 시각(ISO, 서버 모드는 서버 시각). [via]: sms·kakao·copy — 앱이 모르는 값도 그대로 남게 문자열로 둔다 */
@Serializable
data class NoticeSentEntry(val at: String, val via: String)

object NoticeVia {
    const val SMS = "sms"
    const val KAKAO = "kakao"
    const val COPY = "copy"
}

/** 웹 NOTICE_LABELS — 상세·토스트 표시 이름 */
val MessageKind.noticeLabel: String
    get() = when (this) {
        MessageKind.CONFIRM -> "확정 안내"
        MessageKind.CHANGE -> "변경 안내"
        MessageKind.CANCEL -> "취소 안내"
        MessageKind.REMIND -> "전날 안내"
    }

data class NoticeLine(val kind: MessageKind, val sent: NoticeSentEntry?)

/**
 * 웹 noticeLines — 예약 상세에 보일 줄. 기록된 종류는 모두, 기록이 없어도 다가오는 활성 예약(네이버 아님, 네이버가 손님에게 알린다)은
 * 확정·전날 안내를 "아직 안 보냄" 으로 보인다. 지난 예약·취소·노쇼·완료엔 빈 줄을 늘어놓지 않는다.
 */
fun noticeLines(reservation: Reservation, today: String): List<NoticeLine> {
    val upcoming = (reservation.status ?: ReservationStatus.ACTIVE) == ReservationStatus.ACTIVE &&
        reservation.date >= today && reservation.naverBookingId.isNullOrEmpty()
    return MessageKind.entries.mapNotNull { kind ->
        val sent = reservation.noticeSent?.get(kind.key)
        when {
            sent != null -> NoticeLine(kind, sent)
            upcoming && (kind == MessageKind.CONFIRM || kind == MessageKind.REMIND) -> NoticeLine(kind, null)
            else -> null
        }
    }
}

/** 웹 withNoticeSent — 종류 하나만 기록(entry)하거나 지운다(null). 다른 키(앱이 모르는 종류 포함)는 그대로. 비면 null */
fun withNoticeEntry(current: Map<String, NoticeSentEntry>?, kind: String, entry: NoticeSentEntry?): Map<String, NoticeSentEntry>? {
    val next = current.orEmpty().toMutableMap()
    if (entry != null) next[kind] = entry else next.remove(kind)
    return next.ifEmpty { null }
}

/** 그 예약의 보냄 표시를 [noticeSent] 로 바꾼다. 예약 수정이 아니라 이력은 남기지 않는다(웹 서버와 같다) */
fun withReservationNotice(snapshot: LocalDbSnapshot, reservationId: Int, noticeSent: Map<String, NoticeSentEntry>?): LocalDbSnapshot =
    snapshot.copy(reservations = snapshot.reservations.map { if (it.id == reservationId) it.copy(noticeSent = noticeSent?.ifEmpty { null }) else it })

/** 게스트 기록 — 기기 시각(밀리초까지, 웹 toISOString 과 같은 모양) */
fun markNoticeLocally(snapshot: LocalDbSnapshot, reservationId: Int, kind: MessageKind, via: String?, now: Instant = Instant.now()): LocalDbSnapshot {
    val current = snapshot.reservations.firstOrNull { it.id == reservationId } ?: return snapshot
    val entry = via?.let { NoticeSentEntry(now.truncatedTo(ChronoUnit.MILLIS).toString(), it) }
    return withReservationNotice(snapshot, reservationId, withNoticeEntry(current.noticeSent, kind.key, entry))
}

/** 웹 formatNoticeTime — "12/8 14:02"(기기 시간대). 올해가 아니면 앞에 연도. 못 읽으면 그대로 */
fun formatNoticeTime(iso: String, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): String = try {
    val t = Instant.parse(iso).atZone(zone)
    val year = if (t.year == today.year) "" else "${t.year}/"
    "$year${t.monthValue}/${t.dayOfMonth} ${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
} catch (_: DateTimeParseException) {
    iso
}
