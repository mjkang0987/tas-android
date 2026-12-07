package kr.co.takeaseat.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class BookingRequestTest {
    @Test fun `결정 뒤 권할 안내 - 웹 messageKindForRequestDecision`() {
        assertEquals(MessageKind.CONFIRM, messageKindForRequestDecision("new", BookingDecision.APPROVE))
        assertEquals(MessageKind.CANCEL, messageKindForRequestDecision("new", BookingDecision.REJECT))
        assertEquals(MessageKind.CHANGE, messageKindForRequestDecision("change", BookingDecision.APPROVE))
        assertEquals(MessageKind.CANCEL, messageKindForRequestDecision("cancel", BookingDecision.APPROVE))
        assertEquals(null, messageKindForRequestDecision("change", BookingDecision.REJECT)) // 예약 그대로
        assertEquals(null, messageKindForRequestDecision("cancel", BookingDecision.REJECT))
    }

    @Test fun `월일 - 앞 0 빼기, 모양이 다르면 그대로`() {
        assertEquals("12/7", formatMonthDay("2026-12-07"))
        assertEquals("-", formatMonthDay(""))
        assertEquals("내일", formatMonthDay("내일"))
    }

    @Test fun `확정대기 상세 버튼 - 계정 매장만 예약확정·거절`() {
        val r = Reservation(1, "2026-12-07", "10:00", "11:00", "커트", 1, status = ReservationStatus.REQUESTED)
        assertEquals(listOf(DetailAction.Approve, DetailAction.Reject), detailActions(r, canDecideBooking = true))
        assertEquals(emptyList<DetailAction>(), detailActions(r))
        assertEquals(listOf(DetailAction.Approve, DetailAction.Reject), detailActions(r, canDelete = true, canDecideBooking = true)) // 웹: 신청 예약엔 삭제 없음
    }
}
