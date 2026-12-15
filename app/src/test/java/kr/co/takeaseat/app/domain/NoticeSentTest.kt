package kr.co.takeaseat.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.builtins.ListSerializer
import kr.co.takeaseat.app.data.GuestStore
import org.junit.Assert.assertEquals
import org.junit.Test

/** 웹 `features/messages/noticeSent.test.ts` 와 같은 규칙 */
class NoticeSentTest {
    private val today = "2026-12-15"
    private val r = Reservation(id = 1, date = "2026-12-16", startTime = "10:00", endTime = "11:00", service = "커트", customerId = 1)
    private val sent = NoticeSentEntry("2026-12-15T05:02:00.000Z", "sms")

    private fun kinds(x: Reservation) = noticeLines(x, today).map { it.kind.key to (it.sent != null) }

    @Test fun `다가오는 활성 예약은 기록이 없어도 확정·전날 안내를 아직 안 보냄으로`() {
        assertEquals(listOf("confirm" to false, "remind" to false), kinds(r))
        assertEquals(listOf("confirm" to false, "remind" to false), kinds(r.copy(date = today)))
    }

    @Test fun `기록된 종류는 모두, 차례는 종류 순서`() {
        val x = r.copy(noticeSent = mapOf("cancel" to sent, "confirm" to sent))
        assertEquals(listOf("confirm" to true, "cancel" to true, "remind" to false), kinds(x))
    }

    @Test fun `지난 예약·취소·노쇼·완료·네이버 예약엔 빈 줄이 없다`() {
        listOf(
            r.copy(date = "2026-12-14"),
            r.copy(status = ReservationStatus.CANCELLED),
            r.copy(status = ReservationStatus.NOSHOW),
            r.copy(status = ReservationStatus.COMPLETED),
            r.copy(naverBookingId = "123"),
        ).forEach { assertEquals(emptyList<Pair<String, Boolean>>(), kinds(it)) }
        assertEquals(listOf("cancel" to true), kinds(r.copy(status = ReservationStatus.CANCELLED, noticeSent = mapOf("cancel" to sent))))
    }

    @Test fun `앱이 모르는 종류는 줄로 보이지 않지만 기록·지우기에서 남는다`() {
        val x = r.copy(noticeSent = mapOf("thanks" to sent))
        assertEquals(listOf("confirm" to false, "remind" to false), kinds(x))
        val snap = LocalDbSnapshot(reservations = listOf(x))
        val marked = markNoticeLocally(snap, 1, MessageKind.REMIND, "copy", Instant.parse("2026-12-15T05:02:03.456789Z"))
        assertEquals(mapOf("thanks" to sent, "remind" to NoticeSentEntry("2026-12-15T05:02:03.456Z", "copy")), marked.reservations.single().noticeSent)
        val undone = markNoticeLocally(marked, 1, MessageKind.REMIND, null)
        assertEquals(mapOf("thanks" to sent), undone.reservations.single().noticeSent)
        assertEquals(null, markNoticeLocally(undone.copy(reservations = listOf(r.copy(noticeSent = mapOf("remind" to sent)))), 1, MessageKind.REMIND, null).reservations.single().noticeSent)
        assertEquals(undone.history, snap.history) // 예약 수정이 아니라 이력이 없다
    }

    @Test fun `시각 표시는 기기 시간대, 올해가 아니면 연도`() {
        val seoul = ZoneId.of("Asia/Seoul")
        assertEquals("12/15 14:02", formatNoticeTime(sent.at, seoul, LocalDate.of(2026, 12, 20)))
        assertEquals("2026/12/15 14:02", formatNoticeTime(sent.at, seoul, LocalDate.of(2027, 1, 2)))
        assertEquals("2027/1/1 08:05", formatNoticeTime("2026-12-31T23:05:00Z", seoul, LocalDate.of(2026, 12, 31)))
        assertEquals("엉뚱한 값", formatNoticeTime("엉뚱한 값", seoul))
    }

    @Test fun `저장 모양은 웹과 같다 - 없으면 키가 빠진다`() {
        val json = GuestStore.json
        val list = ListSerializer(Reservation.serializer())
        assertEquals(false, json.encodeToString(list, listOf(r)).contains("noticeSent"))
        val withNotice = json.encodeToString(list, listOf(r.copy(noticeSent = mapOf("confirm" to sent))))
        assertEquals(true, withNotice.contains(""""noticeSent":{"confirm":{"at":"2026-12-15T05:02:00.000Z","via":"sms"}}"""))
        assertEquals(r.copy(noticeSent = mapOf("confirm" to sent)), json.decodeFromString(list, withNotice).single())
    }
}
