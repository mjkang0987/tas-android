package kr.co.takeaseat.app.domain

import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.serialization.json.Json
import kr.co.takeaseat.app.data.GuestStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 웹 `features/messages/remindList.test.ts` 와 같은 규칙 */
class RemindListTest {
    private val day = "2026-12-16"
    private fun r(id: Int, start: String = "10:00", customerId: Int = 1) =
        Reservation(id = id, date = day, startTime = start, endTime = "11:00", service = "커트", customerId = customerId)
    private val customers = mapOf(
        1 to Customer(id = 1, name = "김", tel = "010-1234-5678"),
        2 to Customer(id = 2, name = "이", tel = ""),
        3 to Customer(id = 3, name = "박", tel = "010-0000-0000", deleted = true),
        4 to Customer(id = 4, name = "최", tel = "--"),
    )
    private val sent = NoticeSentEntry("2026-12-15T09:00:00.000Z", "sms")

    @Test fun `parseNoticeAlerts - 없거나 틀린 칸은 처음 값`() {
        assertEquals(DEFAULT_NOTICE_ALERTS, parseNoticeAlerts(null))
        assertEquals(DEFAULT_NOTICE_ALERTS, parseNoticeAlerts(Json.parseToJsonElement("[]")))
        assertEquals(
            NoticeAlerts(NoticeAlert(false, "19:30"), DEFAULT_NOTICE_ALERTS.morning),
            parseNoticeAlerts(Json.parseToJsonElement("""{"eve":{"enabled":false,"time":"19:30"},"morning":{"enabled":"yes","time":"09:00"}}""")),
        )
        assertEquals(
            NoticeAlerts(NoticeAlert(true, "17:00"), DEFAULT_NOTICE_ALERTS.morning),
            parseNoticeAlerts(Json.parseToJsonElement("""{"eve":{"enabled":true,"time":"17:00","x":1}}""")),
        )
        listOf("24:00", "9:00", "09:60", "", "0900").forEach { t ->
            assertEquals(DEFAULT_NOTICE_ALERTS.eve, parseNoticeAlerts(Json.parseToJsonElement("""{"eve":{"enabled":false,"time":"$t"}}""")).eve)
        }
    }

    @Test fun `noticeAlertsOf - 스냅샷에 없으면 처음 값, 틀린 시각 칸만 처음 값`() {
        assertEquals(DEFAULT_NOTICE_ALERTS, noticeAlertsOf(LocalDbSnapshot()))
        val s = LocalDbSnapshot(noticeAlerts = Json.parseToJsonElement("""{"eve":{"enabled":false,"time":"25:00"},"morning":{"enabled":false,"time":"08:30"}}"""))
        assertEquals(NoticeAlerts(DEFAULT_NOTICE_ALERTS.eve, NoticeAlert(false, "08:30")), noticeAlertsOf(s))
        val written = withNoticeAlerts(LocalDbSnapshot(), NoticeAlerts(NoticeAlert(false, "19:00"), DEFAULT_NOTICE_ALERTS.morning))
        assertEquals(NoticeAlert(false, "19:00"), noticeAlertsOf(written).eve)
    }

    @Test fun `게스트 파일에 웹과 같은 모양으로 남고 없으면 키도 없다`() {
        val s = withNoticeAlerts(LocalDbSnapshot(), NoticeAlerts(NoticeAlert(false, "19:00"), NoticeAlert(true, "09:00")))
        val text = GuestStore.json.encodeToString(LocalDbSnapshot.serializer(), s)
        assertTrue(text.contains(""""noticeAlerts":{"eve":{"enabled":false,"time":"19:00"},"morning":{"enabled":true,"time":"09:00"}}"""))
        assertEquals(s, GuestStore.json.decodeFromString(LocalDbSnapshot.serializer(), text))
        assertFalse(GuestStore.json.encodeToString(LocalDbSnapshot.serializer(), LocalDbSnapshot()).contains("noticeAlerts"))
        // 틀린 모양이어도 파일 전체는 읽힌다(그 칸만 처음 값)
        val broken = GuestStore.json.decodeFromString(LocalDbSnapshot.serializer(), """{"noticeAlerts":{"eve":{"time":null}},"storeName":"가게"}""")
        assertEquals("가게", broken.storeName)
        assertEquals(DEFAULT_NOTICE_ALERTS, noticeAlertsOf(broken))
    }

    @Test fun `remindTargets - 그 날 활성·전화번호·네이버 아님·지운 고객 아님, 시간순`() {
        val list = listOf(
            r(1, "14:00"),
            r(2, "10:00"),
            r(3, "10:00", customerId = 2), // 전화번호 없음
            r(4, "11:00", customerId = 3), // 지운 고객
            r(5, "11:00", customerId = 4), // 숫자 없는 번호
            r(6, "12:00").copy(status = ReservationStatus.CANCELLED),
            r(7, "12:00").copy(status = ReservationStatus.REQUESTED),
            r(8, "12:00").copy(naverBookingId = "N1"),
            r(9, "12:00").copy(date = "2026-12-17"),
            r(10, "09:00", customerId = 99), // 모르는 고객
            r(11, "10:00").copy(status = ReservationStatus.ACTIVE, noticeSent = mapOf("remind" to sent)),
        )
        assertEquals(listOf(2, 11, 1), remindTargets(list, customers, day).map { it.id })
    }

    @Test fun `remindProgress·remindAlertLabel`() {
        val p = remindProgress(listOf(r(1), r(2).copy(noticeSent = mapOf("remind" to sent)), r(3).copy(noticeSent = mapOf("confirm" to sent))))
        assertEquals(RemindProgress(3, 1), p)
        assertEquals("내일 예약 3건, 안내 보내기 ›", remindAlertLabel(RemindProgress(3, 0)))
        assertEquals("내일 예약 3건 (1건 보냄), 안내 보내기 ›", remindAlertLabel(p))
    }

    @Test fun `shouldAlertRemind - 켜짐·설정 시각 이후·안 보낸 것 있음`() {
        val eve = NoticeAlert(true, "18:00")
        fun at(h: Int, m: Int) = LocalDateTime.of(2026, 12, 15, h, m)
        assertFalse(shouldAlertRemind(eve, at(17, 59), RemindProgress(2, 0)))
        assertTrue(shouldAlertRemind(eve, at(18, 0), RemindProgress(2, 0)))
        assertTrue(shouldAlertRemind(eve, at(23, 30), RemindProgress(2, 1)))
        assertFalse(shouldAlertRemind(eve.copy(enabled = false), at(19, 0), RemindProgress(2, 0)))
        assertFalse(shouldAlertRemind(eve, at(19, 0), RemindProgress(0, 0)))
        assertFalse(shouldAlertRemind(eve, at(19, 0), RemindProgress(2, 2)))
    }

    @Test fun `nextAlertAt - 아직이면 오늘, 지났거나 바로 그 시각이면 내일`() {
        assertEquals(LocalDateTime.of(2026, 12, 15, 18, 0), nextAlertAt("18:00", LocalDateTime.of(2026, 12, 15, 17, 59, 59)))
        assertEquals(LocalDateTime.of(2026, 12, 16, 18, 0), nextAlertAt("18:00", LocalDateTime.of(2026, 12, 15, 18, 0)))
        assertEquals(LocalDateTime.of(2027, 1, 1, 0, 0), nextAlertAt("00:00", LocalDateTime.of(2026, 12, 31, 0, 0, 1)))
    }

    @Test fun `noticeListTitle`() {
        val today = LocalDate.of(2026, 12, 31)
        assertEquals("내일 예약 안내", noticeListTitle("2027-01-01", today))
        assertEquals("오늘 예약 안내", noticeListTitle("2026-12-31", today))
        assertEquals("예약 안내", noticeListTitle("2027-01-02", today))
    }

    @Test fun `morningTargets - 시작 전만, 분 단위(10시 예약은 9시 59분까지), 보낸 것도 남는다`() {
        val list = listOf(r(1, "09:00"), r(2, "10:00"), r(3, "11:00").copy(noticeSent = mapOf("remind" to sent)))
        assertEquals(listOf(2, 3), morningTargets(list, LocalDateTime.of(2026, 12, 16, 9, 59, 59)).map { it.id })
        assertEquals(listOf(3), morningTargets(list, LocalDateTime.of(2026, 12, 16, 10, 0)).map { it.id })
        assertEquals("오늘 예약 중 안내 안 한 1건, 안내 보내기 ›", morningAlertLabel(remindProgress(listOf(list[1], list[2]))))
    }

    @Test fun `remindTextForDay - 오늘 예약이면 내일을 오늘로, 아니면 그대로`() {
        val t = "{고객명}님, 내일 예약을 알려 드려요. 내일 뵐게요."
        assertEquals("{고객명}님, 오늘 예약을 알려 드려요. 오늘 뵐게요.", remindTextForDay(t, "2026-12-16", "2026-12-16"))
        assertEquals(t, remindTextForDay(t, "2026-12-17", "2026-12-16"))
    }

    @Test fun `noticeAlertTitle - 전날은 안 보낸 것이 있을 때, 아침은 전날 안내 안 보낸 시작 전 예약만`() {
        val list = listOf(r(1, "09:00"), r(2, "10:30"), r(3, "11:00").copy(noticeSent = mapOf("remind" to sent)), r(4, "12:00"))
        val now = LocalDateTime.of(2026, 12, 16, 10, 0) // day = 오늘
        val morning = NoticeAlert(true, "09:00")
        assertEquals("오늘 예약 중 안내 안 한 2건, 안내 보내기", noticeAlertTitle(NoticeAlertSlot.MORNING, morning, list, now))
        assertEquals(null, noticeAlertTitle(NoticeAlertSlot.MORNING, morning, list, LocalDateTime.of(2026, 12, 16, 12, 0)))
        assertEquals(null, noticeAlertTitle(NoticeAlertSlot.MORNING, morning.copy(enabled = false), list, now))
        assertEquals(null, noticeAlertTitle(NoticeAlertSlot.MORNING, morning, list, LocalDateTime.of(2026, 12, 16, 8, 59)))
        val eveNow = LocalDateTime.of(2026, 12, 15, 18, 0)
        assertEquals("내일 예약 4건 (1건 보냄), 안내 보내기", noticeAlertTitle(NoticeAlertSlot.EVE, NoticeAlert(true, "18:00"), list, eveNow))
        val allSent = list.map { it.copy(noticeSent = mapOf("remind" to sent)) }
        assertEquals(null, noticeAlertTitle(NoticeAlertSlot.EVE, NoticeAlert(true, "18:00"), allSent, eveNow))
        assertEquals(NoticeAlert(true, "09:00"), DEFAULT_NOTICE_ALERTS.of(NoticeAlertSlot.MORNING))
    }
}
