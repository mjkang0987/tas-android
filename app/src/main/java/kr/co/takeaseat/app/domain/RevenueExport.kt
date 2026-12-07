package kr.co.takeaseat.app.domain

import java.time.LocalDate

// 웹 `utils/revenue-export.ts` exportRevenueToExcel 과 같은 칸·같은 행. iOS `RevenueExport` 와 같다.
// shortcut: 웹은 xlsx, 앱은 CSV(엑셀이 그대로 연다). xlsx 가 꼭 필요해지면 그때 라이브러리를 붙인다.

private val EXPORT_STATUS_LABELS = mapOf(
    ReservationStatus.ACTIVE to "예약", ReservationStatus.COMPLETED to "완료", ReservationStatus.CANCELLED to "취소",
    ReservationStatus.NOSHOW to "노쇼", ReservationStatus.REQUESTED to "신청",
)
private val EXPORT_WEEKDAYS = listOf("일", "월", "화", "수", "목", "금", "토")

fun revenueExportFileName(range: RevenueRange) = "매출_${range.from}_${range.to}.csv"

/** 지금 거르기(기간·담당자·기준)대로. 날짜 내림차순(웹), 같은 날은 시작 시각 차례(iOS). 금액은 매출 화면과 같은 기준(할인·적립금 뺌). */
fun revenueCsv(snapshot: LocalDbSnapshot, range: RevenueRange, assigneeId: Int?, mode: RevenueFilterMode): String {
    val labels = storeLabels(snapshot.shopType)
    val customers = snapshot.customers.associateBy { it.id }
    val assignees = snapshot.assignees.associateBy { it.id }
    val rows = snapshot.reservations
        .filter { r -> LocalDate.parse(r.date).let { it >= range.from && it <= range.to } && isRevenueTarget(r, assigneeId, mode) }
        .sortedWith(compareByDescending<Reservation> { it.date }.thenBy { it.startTime })
        .map { r ->
            listOf(
                r.date,
                EXPORT_WEEKDAYS[LocalDate.parse(r.date).dayOfWeek.value % 7],
                "${r.startTime}~${r.endTime}",
                plainCell(customers[r.customerId]?.name.orEmpty()),
                plainCell(r.service),
                plainCell(r.assigneeId?.let { assignees[it]?.name }.orEmpty()),
                reservationRevenue(r, snapshot.services).toString(),
                plainCell(exportPayment(r)),
                EXPORT_STATUS_LABELS[r.status ?: ReservationStatus.ACTIVE] ?: r.status.orEmpty(),
                r.channel.orEmpty(),
            )
        }
    val header = listOf("날짜", "요일", "시간", "고객명", labels.service, labels.assignee, "금액", "결제수단", "상태", "예약경로")
    return (listOf(header) + rows).joinToString("\r\n") { line -> line.joinToString(",", transform = ::csvField) }
}

/** 웹 formatPayment — 나눠 낸 내역이 있으면 '카드 30,000원, 현금 10,000원'. */
private fun exportPayment(r: Reservation): String =
    r.paymentEntries?.takeIf { it.isNotEmpty() }?.joinToString(", ") { "${it.method} ${formatPrice(it.amount)}" } ?: r.paymentMethod.orEmpty()

/** CSV 수식 주입 막기(OWASP) — 사람이 적은 글이 `= + - @`·탭·CR 로 시작하면 앞에 ' 를 붙여 엑셀이 글로 읽게. */
internal fun plainCell(text: String): String = if (text.isNotEmpty() && text[0] in "=+-@\t\r") "'$text" else text

private fun csvField(field: String): String =
    if (field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + field.replace("\"", "\"\"") + "\"" else field
