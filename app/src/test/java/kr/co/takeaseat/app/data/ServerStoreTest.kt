package kr.co.takeaseat.app.data

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kr.co.takeaseat.app.domain.Assignee
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.MessageKind
import kr.co.takeaseat.app.domain.PaymentEntry
import kr.co.takeaseat.app.domain.PointHistoryEntry
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.ReservationStatus
import kr.co.takeaseat.app.domain.ServiceItem
import kr.co.takeaseat.app.domain.addCustomer
import kr.co.takeaseat.app.domain.changeReservationStatus
import kr.co.takeaseat.app.domain.deleteAssignee
import kr.co.takeaseat.app.domain.restoreReservation
import kr.co.takeaseat.app.domain.saveMessageTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 바뀌기 전·뒤 비교가 웹이 동작마다 부르는 API 와 같은지 — 서버 대신 부른 줄을 적는다. */
class ServerStoreTest {
    private val paid = Reservation(
        id = 1, date = "2026-12-03", startTime = "10:00", endTime = "11:00", service = "커트", customerId = 1, assigneeId = 2,
        status = ReservationStatus.ACTIVE, price = 20000, paymentCompleted = true,
        paymentEntries = listOf(PaymentEntry("적립금", 5000), PaymentEntry("카드", 15000)), pointEarned = 0,
    )
    private val base = LocalDbSnapshot(
        customers = listOf(Customer(1, "김손님", "01012345678", points = 0, firstVisitDate = "2026-12-03")),
        reservations = listOf(paid),
        services = listOf(ServiceItem("커트", 60, "커트", 20000)),
        categoryBaseColors = mapOf("커트" to "#000000"),
        assignees = listOf(Assignee(2, "원장")),
    )

    private val calls = mutableListOf<Triple<String, String, String?>>()
    private val replies = mutableMapOf<String, String>()
    private val store = ServerStore(
        call = { path, method, body -> calls += Triple(path, method, body); replies["$method $path"] ?: "{}" },
        cacheFile = File.createTempFile("account", ".json").apply { deleteOnExit(); writeText(GuestStore.json.encodeToString(LocalDbSnapshot.serializer(), base)) }, // 화면 스냅샷 = base
        dispatcher = Dispatchers.Unconfined,
    )

    @Test fun `오프라인이면 실패를 알리고 바꾼 것을 되돌린다`() {
        val offline = ServerStore(
            call = { _, _, _ -> throw ApiError.Transport(java.io.IOException("offline")) },
            cacheFile = File.createTempFile("account", ".json").apply { deleteOnExit(); writeText(GuestStore.json.encodeToString(LocalDbSnapshot.serializer(), base)) },
            dispatcher = Dispatchers.Unconfined,
        )
        offline.update { changeReservationStatus(it, 1, ReservationStatus.NOSHOW) }
        assertEquals(base, offline.snapshot.value)
        assertEquals("네트워크 오류가 발생했습니다.", runBlocking { offline.errors.first() })
    }

    private fun push(prev: LocalDbSnapshot, next: LocalDbSnapshot) = runBlocking { store.push(prev, next) }
    private fun sent() = calls.map { "${it.second} ${it.first}" }

    @Test fun `취소는 PATCH — 서버가 돌려준 환급 줄로 바꾸고 앱이 만든 환급 줄은 올리지 않는다`() {
        replies["PATCH api/reservations"] = """{"pointRefund":{"customerId":1,"balance":5000,"history":{"id":"srv","type":"payment_adjust","delta":5000,"balance":5000,"description":"예약 취소","createdAt":"2026-12-03T00:00:00Z","relatedReservationId":1}}}"""
        val next = changeReservationStatus(base, 1, ReservationStatus.CANCELLED)
        push(base, next)
        assertEquals(listOf("PATCH api/reservations", "PUT api/customers"), sent()) // 뒤는 첫 방문일(남은 예약 없음)
        assertTrue(calls[0].third!!.contains("\"status\":\"cancelled\""))
        assertTrue(calls[1].third!!.contains("\"pointHistories\":[]") && calls[1].third!!.contains("\"points\":5000"))
        val histories = store.snapshot.value.customers[0].pointHistories.orEmpty()
        assertEquals(listOf("srv"), histories.map { it.id })
    }

    @Test fun `취소로 첫 방문일이 바뀌면 고객은 첫 방문일만 다시 적는다`() {
        replies["PATCH api/reservations"] = """{"pointRefund":null}"""
        push(base, changeReservationStatus(base, 1, ReservationStatus.CANCELLED))
        assertEquals(listOf("PATCH api/reservations", "PUT api/customers"), sent())
        assertTrue(!calls[1].third!!.contains("firstVisitDate")) // 남은 예약이 없으니 비운다
    }

    @Test fun `되돌리기도 PATCH`() {
        val cancelled = changeReservationStatus(base, 1, ReservationStatus.NOSHOW)
        push(cancelled, restoreReservation(cancelled, 1))
        assertEquals(listOf("PATCH api/reservations"), sent())
    }

    @Test fun `새 고객 번호를 서버가 바꾸면 그 뒤 예약도 새 번호로 보낸다`() {
        replies["POST api/customers"] = """{"ok":true,"id":9}"""
        replies["POST api/reservations"] = """{"reservation":${GuestStore.json.encodeToString(Reservation.serializer(), paid.copy(id = 2, customerId = 9))}}"""
        val withCustomer = addCustomer(base, "새손님", "01099998888")
        val newId = withCustomer.customers.last().id
        val next = withCustomer.copy(reservations = withCustomer.reservations + paid.copy(id = 2, customerId = newId, status = ReservationStatus.ACTIVE))
        push(base, next)
        assertEquals(listOf("POST api/customers", "POST api/reservations"), sent())
        assertTrue(calls[0].third!!.contains("\"firstVisitDate\":\"2026-12-03\"")) // 웹처럼 첫 방문일을 실어 만든다
        assertTrue(calls[1].third!!.contains("\"customerId\":9"))
    }

    @Test fun `결제는 예약 PUT 과 새 적립 이력만 실은 고객 PUT`() {
        val old = PointHistoryEntry("old", "recharge", 5000, 5000, "충전", "2026-12-01T00:00:00Z")
        val prev = base.copy(customers = listOf(base.customers[0].copy(points = 5000, pointHistories = listOf(old))), reservations = listOf(paid.copy(paymentCompleted = false, paymentEntries = null)))
        val use = PointHistoryEntry("new", "payment_use", -5000, 0, "결제", "2026-12-03T00:00:00Z", relatedReservationId = 1)
        val next = prev.copy(customers = listOf(prev.customers[0].copy(points = 0, pointHistories = listOf(old, use))), reservations = listOf(paid))
        push(prev, next)
        assertEquals(listOf("PUT api/reservations", "PUT api/customers"), sent())
        assertTrue(calls[0].third!!.contains("\"prev\""))
        assertTrue(calls[1].third!!.contains("\"new\"") && !calls[1].third!!.contains("\"old\""))
    }

    @Test fun `담당자 삭제는 DELETE 만 — 미지정된 예약은 서버가 바꾼다`() {
        push(base, deleteAssignee(base, 2))
        assertEquals(listOf("DELETE api/assignees"), sent())
    }

    @Test fun `서비스 이름 바꾸기가 퍼진 예약은 한 번에`() {
        val prev = base.copy(reservations = listOf(paid, paid.copy(id = 2)))
        val next = prev.copy(
            services = listOf(ServiceItem("남성커트", 60, "커트", 20000)),
            reservations = prev.reservations.map { it.copy(service = "남성커트") },
        )
        push(prev, next)
        assertEquals(listOf("PUT api/services", "PUT api/reservations"), sent())
        assertTrue(calls[1].third!!.contains("\"updates\""))
    }

    @Test fun `안내 문구는 PATCH, 지각 알림 기준은 서버에 안 보낸다`() {
        push(base, saveMessageTemplate(base, MessageKind.CONFIRM, "확정됐어요"))
        assertEquals(listOf("PATCH api/store"), sent())
        assertTrue(calls[0].third!!.startsWith("{\"messageTemplates\""))
        calls.clear()
        push(base, base.copy(storeSettings = base.storeSettings.copy(lateAlertMinutes = 30)))
        assertEquals(emptyList<String>(), sent())
        calls.clear()
        push(base, base.copy(storeSettings = base.storeSettings.copy(closedWeekdays = listOf(0))))
        assertEquals(listOf("PUT api/store"), sent())
    }
}
