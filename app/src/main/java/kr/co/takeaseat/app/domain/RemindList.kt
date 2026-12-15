package kr.co.takeaseat.app.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

// 웹 `features/messages/remindList.ts` 이식 — 전날(이후 당일 아침) 안내 목록: 누구에게 보낼지, 언제 알릴지.

/** [time]: 'HH:mm'(기기 시각) */
@Serializable
data class NoticeAlert(val enabled: Boolean, val time: String)

/** 매장 설정 `Store.noticeAlertsJson`. eve = 전날 저녁(내일 예약), morning = 당일 아침(오늘 예약) */
@Serializable
data class NoticeAlerts(val eve: NoticeAlert, val morning: NoticeAlert)

/** 처음 값: 둘 다 켜짐(기획 결정 3·4) */
val DEFAULT_NOTICE_ALERTS = NoticeAlerts(eve = NoticeAlert(true, "18:00"), morning = NoticeAlert(true, "09:00"))

private val ALERT_TIME = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

/** 'HH:mm'(00:00~23:59) */
fun isAlertTime(value: String?): Boolean = value != null && ALERT_TIME.matches(value)

/** 스냅샷의 설정 읽기: 없거나 칸마다 올바르지 않으면 처음 값 */
fun noticeAlertsOf(snapshot: LocalDbSnapshot): NoticeAlerts = parseNoticeAlerts(snapshot.noticeAlerts)

/** 스냅샷에 설정 쓰기(두 칸 통째) */
fun withNoticeAlerts(snapshot: LocalDbSnapshot, alerts: NoticeAlerts): LocalDbSnapshot =
    snapshot.copy(noticeAlerts = Json.encodeToJsonElement(NoticeAlerts.serializer(), alerts))

/** 웹 parseNoticeAlerts: 모양이 틀린 칸은 처음 값. 서버 응답·게스트 파일 모두 JSON 그대로 받아 이걸로 읽는다 */
fun parseNoticeAlerts(raw: JsonElement?): NoticeAlerts {
    fun alert(key: String): NoticeAlert? {
        val obj = (raw as? JsonObject)?.get(key) as? JsonObject ?: return null
        val enabled = (obj["enabled"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: return null
        val time = (obj["time"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        return NoticeAlert(enabled, time).takeIf { isAlertTime(time) }
    }
    return NoticeAlerts(alert("eve") ?: DEFAULT_NOTICE_ALERTS.eve, alert("morning") ?: DEFAULT_NOTICE_ALERTS.morning)
}

/**
 * 그 날 안내 대상(시간순). 진행 중(`active`)인 예약 중 전화번호가 있고, 네이버 예약이 아니고(네이버가 알린다),
 * 지운 고객이 아닌 것. 이미 보낸 것도 목록에 남는다(보냄 표시·취소를 그 줄에서 한다).
 */
fun remindTargets(reservations: List<Reservation>, customers: Map<Int, Customer>, date: String): List<Reservation> =
    reservations
        .filter { r ->
            val customer = customers[r.customerId]
            r.date == date &&
                (r.status ?: ReservationStatus.ACTIVE) == ReservationStatus.ACTIVE &&
                r.naverBookingId.isNullOrEmpty() &&
                customer != null && customer.deleted != true &&
                customer.tel.any { it in '0'..'9' }
        }
        .sortedWith(compareBy<Reservation> { it.startTime }.thenBy { it.id })

data class RemindProgress(val total: Int, val sent: Int)

/** "N건 중 M건 보냄" */
fun remindProgress(targets: List<Reservation>): RemindProgress =
    RemindProgress(targets.size, targets.count { it.noticeSent?.get(MessageKind.REMIND.key) != null })

/** 배너·알림 종 한 줄: "내일 예약 3건 (1건 보냄), 안내 보내기 ›" */
fun remindAlertLabel(progress: RemindProgress): String =
    "내일 예약 ${progress.total}건${if (progress.sent > 0) " (${progress.sent}건 보냄)" else ""}, 안내 보내기 ›"

/** 알림을 띄울지: 켜져 있고, 지금이 설정 시각 이후이고, 아직 안 보낸 대상이 있을 때 */
fun shouldAlertRemind(alert: NoticeAlert, now: LocalDateTime, progress: RemindProgress): Boolean {
    if (!alert.enabled || progress.sent >= progress.total) return false
    return hhmm(now) >= alert.time
}

/** 다음 알람 시각: 오늘 그 시각이 아직 안 왔으면 오늘, 지났으면(바로 그 시각 포함) 내일 */
fun nextAlertAt(time: String, now: LocalDateTime): LocalDateTime {
    val today = LocalDate.from(now).atTime(LocalTime.parse(time))
    return if (today.isAfter(now)) today else today.plusDays(1)
}

/** 목록 제목(웹 listTitle) */
fun noticeListTitle(date: String, today: LocalDate): String = when (date) {
    today.plusDays(1).toString() -> "내일 예약 안내"
    today.toString() -> "오늘 예약 안내"
    else -> "예약 안내"
}

/** 안내 알림 두 가지(앱 기기 알림): 전날 저녁은 내일 예약, 당일 아침은 오늘 예약 */
enum class NoticeAlertSlot(val daysAhead: Long) { EVE(1), MORNING(0) }

fun NoticeAlerts.of(slot: NoticeAlertSlot): NoticeAlert = if (slot == NoticeAlertSlot.EVE) eve else morning

/** 지금 'HH:MM'(기기 로컬, 초 버림) */
private fun hhmm(now: LocalDateTime): String = "%02d:%02d".format(Locale.ROOT, now.hour, now.minute)

/**
 * 당일 아침 안내 대상(웹 morningTargets): 오늘 [remindTargets] 중 아직 시작 전인 것(시작 시각 > 지금, 분 단위).
 * 10:00 예약은 09:59 까지 대상이고 10:00 부터 빠진다. 보낸 것도 남는다(안 보낸 수는 [remindProgress]).
 */
fun morningTargets(targets: List<Reservation>, now: LocalDateTime): List<Reservation> {
    val current = hhmm(now)
    return targets.filter { it.startTime > current }
}

/** 아침 배너·알림 종 한 줄: "오늘 예약 중 안내 안 한 2건, 안내 보내기 ›" */
fun morningAlertLabel(progress: RemindProgress): String =
    "오늘 예약 중 안내 안 한 ${progress.total - progress.sent}건, 안내 보내기 ›"

/** 전날 안내 틀을 당일에 보낼 때(웹 remindTextForDay): 예약 날짜가 오늘이면 '내일'을 '오늘'로. 값을 채우기 전 틀에 건다 */
fun remindTextForDay(text: String, date: String, today: String): String =
    if (date == today) text.replace("내일", "오늘") else text

/** 알림이 울릴 때 띄울 제목. 꺼져 있거나 시각 전이거나 보낼 것이 없으면 null(안 띄움) */
fun noticeAlertTitle(slot: NoticeAlertSlot, alert: NoticeAlert, targets: List<Reservation>, now: LocalDateTime): String? = when (slot) {
    NoticeAlertSlot.EVE -> remindProgress(targets).takeIf { shouldAlertRemind(alert, now, it) }?.let { remindAlertLabel(it).removeSuffix(" ›") }
    NoticeAlertSlot.MORNING -> remindProgress(morningTargets(targets, now)).takeIf { shouldAlertRemind(alert, now, it) }
        ?.let { morningAlertLabel(it).removeSuffix(" ›") }
}
