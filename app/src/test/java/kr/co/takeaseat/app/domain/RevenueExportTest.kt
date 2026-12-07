package kr.co.takeaseat.app.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class RevenueExportTest {
    private val snap = LocalDbSnapshot(
        customers = listOf(Customer(1, "=김손님", "010"), Customer(2, "이, \"별\"", "010")),
        reservations = listOf(
            Reservation(1, "2026-12-06", "14:00", "15:00", "커트", 1, 2, ReservationStatus.COMPLETED, 20000,
                paymentEntries = listOf(PaymentEntry("카드", 17000), PaymentEntry("적립금", 3000)), channel = "phone"),
            Reservation(2, "2026-12-07", "10:00", "11:00", "펌", 2, null, null, 50000),
            Reservation(3, "2026-12-07", "09:00", "10:00", "펌", 2, null, ReservationStatus.CANCELLED, 50000),
            Reservation(4, "2026-11-30", "09:00", "10:00", "펌", 2, null, null, 50000),
        ),
        assignees = listOf(Assignee(2, "원장")),
    )
    private val range = RevenueRange(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 1)) // 뒤집혀도 from~to

    @Test fun `웹과 같은 칸, 날짜 내림차순, 취소·기간 밖 뺌, 수식·쉼표 막기`() {
        val lines = revenueCsv(snap, range, null, RevenueFilterMode.Booked).split("\r\n")
        assertEquals("날짜,요일,시간,고객명,서비스,담당자,금액,결제수단,상태,예약경로", lines[0])
        assertEquals("2026-12-07,월,10:00~11:00,\"이, \"\"별\"\"\",펌,,50000,,예약,", lines[1])
        assertEquals("2026-12-06,일,14:00~15:00,'=김손님,커트,원장,17000,\"카드 17,000원, 적립금 3,000원\",완료,phone", lines[2])
        assertEquals(3, lines.size)
        assertEquals("매출_2026-12-01_2026-12-07.csv", revenueExportFileName(range))
    }

    @Test fun `담당자·예약완료 기준도 화면 거르기와 같다`() {
        assertEquals(2, revenueCsv(snap, range, 2, RevenueFilterMode.Booked).split("\r\n").size)
        assertEquals(2, revenueCsv(snap, range, null, RevenueFilterMode.Completed).split("\r\n").size)
    }
}
