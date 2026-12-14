package kr.co.takeaseat.app.domain

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.Serializable

// 웹 calendarStore 의 '달 단위 불러오기'(tas #355) 중 화면과 무관한 계산. 달은 "YYYY-MM".

fun monthOf(dateKey: String): String = dateKey.take(7)

fun addMonths(month: String, n: Int): String = YearMonth.parse(month).plusMonths(n.toLong()).toString()

/** 예약 알림이 고르는 창(ReminderScheduler 의 7일) — 이 날들이 걸친 달은 늘 받아 둔다. */
const val REMINDER_WINDOW_DAYS = 7L

/**
 * 받아 둘 달: 보이는 달마다 앞뒤 한 달 + 오늘 달(웹 ensureVisibleMonths) + 오늘~7일 뒤가 걸친 달(앱만 — 화면 밖 예약 알림).
 * 차례대로, 겹침 없이.
 */
fun monthsToLoad(visible: Collection<String>, today: LocalDate): List<String> {
    val around = visible.flatMap { listOf(addMonths(it, -1), it, addMonths(it, 1)) }
    val reminder = listOf(today, today.plusDays(REMINDER_WINDOW_DAYS)).map { monthOf(it.toDateKey()) }
    return (around + reminder).distinct().sorted()
}

/** 이어진 달끼리 묶는다 — 묶음마다 기간 조회 한 번(웹 monthRuns). */
fun monthRuns(months: Collection<String>): List<List<String>> {
    val runs = mutableListOf<MutableList<String>>()
    for (m in months.distinct().sorted()) {
        val last = runs.lastOrNull()
        if (last != null && addMonths(last.last(), 1) == m) last += m else runs += mutableListOf(m)
    }
    return runs
}

/** 묶음의 `?from=&to=` (첫 달 1일 ~ 끝 달 말일, 양끝 포함). */
fun monthRunQuery(run: List<String>): String =
    "from=${YearMonth.parse(run.first()).atDay(1).toDateKey()}&to=${YearMonth.parse(run.last()).atEndOfMonth().toDateKey()}"

/** 받은 달은 그 달 예약을 서버 값으로 통째로 갈아끼운다(낙관적으로 넣어 둔 것과 섞여도 서버 값이 이긴다). */
fun replaceMonths(reservations: List<Reservation>, months: Set<String>, rows: List<Reservation>): List<Reservation> =
    reservations.filterNot { monthOf(it.date) in months } + rows

/**
 * 서버에서 따로 받은 목록(고객별·기간)을 받은 달 값으로 덮는다 — 받은 달은 화면 값이 맞다(아직 못 보낸 변경·지운 예약까지).
 * 받은 달 밖의 서버 값과 [keep] 에 드는 화면 예약을 합친다(웹 overlayCustomerReservations).
 */
fun overlayLoaded(
    fetched: List<Reservation>,
    loaded: List<Reservation>,
    loadedMonths: Set<String>,
    keep: (Reservation) -> Boolean,
): List<Reservation> {
    val loadedIds = loaded.mapTo(HashSet()) { it.id }
    return fetched.filter { monthOf(it.date) !in loadedMonths && it.id !in loadedIds } + loaded.filter(keep)
}

/**
 * "신규" 배지의 첫 방문일. 게스트는 스냅샷이 전부라 예약으로 센다. 서버 모드는 받은 달만 있어
 * 서버 값(GET /api/customers 가 예약으로 계산)과 받은 달로 센 값 중 이른 것 — 방금 만든 더 이른 예약도 바로 보이게.
 */
fun knownFirstVisitDates(snapshot: LocalDbSnapshot, partial: Boolean): Map<Int, String> {
    val counted = firstVisitDates(snapshot.reservations)
    if (!partial) return counted
    val result = HashMap<Int, String>(counted)
    snapshot.customers.forEach { c ->
        val server = c.firstVisitDate ?: return@forEach
        result[c.id] = result[c.id]?.let { minOf(it, server) } ?: server
    }
    return result
}

/**
 * 캘린더가 지금 보는 달(웹 visibleMonths) — 일은 그 달, 주·3일은 걸친 달, 월은 그 달과 아래 목록의 날,
 * 연은 그 달과 아래 목록이 고른 달(연 보기 칸의 건수·매출은 서버 요약이라 그 해 전부를 받지 않는다).
 */
fun calendarVisibleMonths(view: CalendarView, date: LocalDate, listDate: LocalDate, listMonth: Int): List<String> = when (view) {
    CalendarView.Month -> listOf(date, listDate)
    CalendarView.Year -> listOf(date, LocalDate.of(date.year, listMonth, 1))
    else -> viewDates(date, view)
}.map { monthOf(it.toDateKey()) }.distinct()

/** `GET /api/reservations/summary?year=` 의 달 한 칸. */
@Serializable data class YearMonthSummary(val count: Int = 0, val revenue: Int = 0)

/** `GET /api/customers/summary` 의 고객 한 줄(웹 CustomerAggregate). 예약이 없는 고객은 오지 않는다. */
@Serializable data class CustomerAggregate(
    val customerId: Int,
    val count: Int = 0,
    val booked: Int = 0,
    val cancelled: Int = 0,
    val completed: Int = 0,
    val noshow: Int = 0,
    val recentService: String = "-",
    val lastVisitDate: String? = null,
    val firstVisitDate: String? = null,
) {
    /** 고객 목록 행 모양으로 — 웹 summarizeCustomers 와 앱 customerStats 는 같은 묶음 규칙이다. 최근 시술이 없으면 '-'. */
    fun stats() = CustomerStats(
        recentService.takeIf { lastVisitDate != null },
        mapOf(
            CustomerReservationGroup.Booked to booked, CustomerReservationGroup.Completed to completed,
            CustomerReservationGroup.Cancelled to cancelled, CustomerReservationGroup.Noshow to noshow,
        ),
    )
}

/** 겹침 검사 전에 그 날의 달을 못 받았을 때(웹 MONTH_LOAD_FAILED) — 안 받은 달을 비었다고 보고 저장하지 않는다. */
const val MONTH_LOAD_FAILED = "그 날 예약을 불러오지 못했습니다. 다시 시도해 주세요."
