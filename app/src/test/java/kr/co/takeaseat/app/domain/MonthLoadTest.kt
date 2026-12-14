package kr.co.takeaseat.app.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class MonthLoadTest {
    private fun r(id: Int, date: String, customerId: Int = 1, status: String? = ReservationStatus.ACTIVE) =
        Reservation(id = id, date = date, startTime = "10:00", endTime = "11:00", service = "커트", customerId = customerId, status = status, price = 10000)

    @Test fun `받을 달은 보이는 달 ±1 + 오늘 달 + 알림 7일 창`() {
        assertEquals(listOf("2026-11", "2026-12", "2027-01"), monthsToLoad(listOf("2026-12"), LocalDate.parse("2026-12-14")))
        // 멀리 본 달 + 오늘 달 / 월말엔 7일 뒤 달까지
        assertEquals(listOf("2026-12", "2027-01", "2027-05", "2027-06", "2027-07"), monthsToLoad(listOf("2027-06"), LocalDate.parse("2026-12-28")))
    }

    @Test fun `이어진 달은 한 요청`() {
        assertEquals(listOf(listOf("2026-11", "2026-12", "2027-01"), listOf("2027-05")), monthRuns(listOf("2027-05", "2026-12", "2026-11", "2027-01")))
        assertEquals("from=2026-11-01&to=2027-02-28", monthRunQuery(listOf("2026-11", "2027-02")))
    }

    @Test fun `주·3일은 걸친 달 모두, 월·연은 아래 목록의 달도`() {
        assertEquals(listOf("2026-12", "2027-01"), calendarVisibleMonths(CalendarView.Week, LocalDate.parse("2026-12-27"), LocalDate.parse("2026-12-27"), 12))
        assertEquals(listOf("2026-12"), calendarVisibleMonths(CalendarView.Day, LocalDate.parse("2026-12-31"), LocalDate.parse("2026-12-31"), 12))
        assertEquals(listOf("2026-01", "2026-07"), calendarVisibleMonths(CalendarView.Year, LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-01"), 7))
    }

    @Test fun `서버 목록은 받은 달 값으로 덮는다 — 지운·옮긴·못 보낸 예약`() {
        val fetched = listOf(r(1, "2026-12-01"), r(2, "2026-12-02"), r(3, "2025-03-01"), r(4, "2025-04-01"))
        // 12월은 받았다: 2번은 화면에서 지웠고 1번은 고쳤다. 4번은 받은 달(12월)로 옮겼다. 5번은 아직 못 보낸 새 예약
        val loaded = listOf(r(1, "2026-12-01").copy(memo = "고침"), r(4, "2026-12-09"), r(5, "2026-12-10"), r(6, "2026-12-11", customerId = 2))
        val result = overlayLoaded(fetched, loaded, setOf("2026-12")) { it.customerId == 1 }
        assertEquals(listOf(3, 1, 4, 5), result.map { it.id })
        assertEquals("고침", result.first { it.id == 1 }.memo)
    }

    @Test fun `서버 모드 첫 방문일은 서버 값과 받은 달 중 이른 것`() {
        val s = emptyLocalDbSnapshot().copy(
            customers = listOf(Customer(1, "가", "", firstVisitDate = "2025-01-01"), Customer(2, "나", "", firstVisitDate = "2026-12-20"), Customer(3, "다", "")),
            reservations = listOf(r(1, "2026-12-03", 1), r(2, "2026-12-05", 2), r(3, "2026-12-07", 3)),
        )
        assertEquals(mapOf(1 to "2025-01-01", 2 to "2026-12-05", 3 to "2026-12-07"), knownFirstVisitDates(s, partial = true))
        assertEquals(mapOf(1 to "2026-12-03", 2 to "2026-12-05", 3 to "2026-12-07"), knownFirstVisitDates(s, partial = false)) // 게스트는 스냅샷이 전부
    }

    @Test fun `고객 집계는 목록 행 모양으로`() {
        val stats = CustomerAggregate(1, count = 4, booked = 1, cancelled = 1, completed = 2, recentService = "펌", lastVisitDate = "2026-12-01").stats()
        assertEquals("펌", stats.recentService)
        assertEquals(2, stats.count(CustomerReservationGroup.Completed))
        assertEquals(null, CustomerAggregate(2, count = 1, cancelled = 1).stats().recentService) // 방문 없음
    }

    @Test fun `매출 신규·재방문 — 기간 예약 + 서버 이전 방문일이 전체 계산과 같다`() {
        val all = listOf(
            r(1, "2026-10-01", 1), // 1번 고객 이전 방문
            r(2, "2026-12-03", 1), r(3, "2026-12-05", 2), r(4, "2026-12-06", 3),
            r(5, "2026-11-20", 3, ReservationStatus.CANCELLED), // 취소는 매출 대상 아님 → 3번은 신규
        )
        val full = emptyLocalDbSnapshot().copy(customers = (1..3).map { Customer(it, "c$it", "") }, reservations = all)
        val range = RevenueRange(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"))
        val inRange = full.copy(reservations = all.filter { it.date >= "2026-12-01" })
        val prior = mapOf(1 to "2026-10-01") // 서버(summary?priorVisitsBefore)가 주는 값
        for (mode in RevenueFilterMode.entries) {
            val expected = revenueSummary(full, range, null, mode)
            val got = revenueSummary(inRange, range, null, mode, priorVisits = prior)
            assertEquals(expected.newCustomerCount to expected.returningCustomerCount, got.newCustomerCount to got.returningCustomerCount)
        }
        val mode = RevenueFilterMode.Booked
        val summary = revenueSummary(inRange, range, null, mode, priorVisits = prior)
        val returning = revenueMetricDetail(inRange, range, null, mode, RevenueMetric.Returning, summary, prior)
        assertEquals(listOf("2026-10-01"), returning.customers.map { it.prevVisitDate })
        assertEquals(
            revenueMetricDetail(full, range, null, mode, RevenueMetric.New, revenueSummary(full, range, null, mode)).customers.map { it.customer.id },
            revenueMetricDetail(inRange, range, null, mode, RevenueMetric.New, summary, prior).customers.map { it.customer.id },
        )
    }
}
