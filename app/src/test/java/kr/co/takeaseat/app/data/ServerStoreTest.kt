package kr.co.takeaseat.app.data

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kr.co.takeaseat.app.domain.Assignee
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.MessageKind
import kr.co.takeaseat.app.domain.NoticeSentEntry
import kr.co.takeaseat.app.domain.PaymentEntry
import kr.co.takeaseat.app.domain.PointHistoryEntry
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.ReservationStatus
import kr.co.takeaseat.app.domain.ServiceItem
import kr.co.takeaseat.app.domain.addCustomer
import kr.co.takeaseat.app.domain.changeReservationStatus
import kr.co.takeaseat.app.domain.deleteAssignee
import kr.co.takeaseat.app.domain.deleteReservation
import kr.co.takeaseat.app.domain.restoreReservation
import kr.co.takeaseat.app.domain.saveMessageTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        transport = { path, method, body -> calls += Triple(path, method, body); replies["$method $path"] ?: "{}" },
        cacheFile = tempFile(),
        dispatcher = Dispatchers.Unconfined,
        confirmed = base,
    )

    private fun tempFile() = File.createTempFile("account", ".json").apply { deleteOnExit(); delete() }

    @Test fun `오프라인이면 실패를 알리고 바꾼 것을 되돌린다`() {
        val offline = ServerStore(
            transport = { _, _, _ -> throw ApiError.Transport(java.io.IOException("offline")) },
            cacheFile = tempFile(),
            dispatcher = Dispatchers.Unconfined,
            confirmed = base,
        )
        offline.update { changeReservationStatus(it, 1, ReservationStatus.NOSHOW) }
        assertEquals(base, offline.snapshot.value)
        assertEquals("네트워크 오류가 발생했습니다.", runBlocking { offline.errors.first() })
    }

    @Test fun `쓰기가 401이고 그사이 로그아웃했으면 지난 계정 스냅샷·캐시를 다시 쓰지 않는다`() {
        val cache = tempFile()
        lateinit var s: ServerStore
        s = ServerStore(
            transport = { _, _, _ -> s.clear(); throw ApiError.Unauthorized }, // 세션이 401 을 받아 먼저 로그아웃(clear)
            cacheFile = cache, dispatcher = Dispatchers.Unconfined, confirmed = base,
        )
        s.update { changeReservationStatus(it, 1, ReservationStatus.NOSHOW) }
        assertEquals(emptyList<kr.co.takeaseat.app.domain.Reservation>(), s.snapshot.value.reservations)
        Thread.sleep(300) // 캐시는 뒤에서 쓴다
        assertEquals(false, cache.exists())
        assertEquals(null, runBlocking { kotlinx.coroutines.withTimeoutOrNull(100) { s.errors.first() } }) // 지난 계정 실패 토스트도 없다
    }

    private fun push(prev: LocalDbSnapshot, next: LocalDbSnapshot) = runBlocking { store.push(prev, next) }

    @Test fun `병합은 못 보낸 변경을 먼저 보내고, 다시 받기가 실패하면 지운 고객 예약을 남는 고객으로 옮겨 둔다`() {
        val two = base.copy(customers = base.customers + Customer(2, "김*손", ""), reservations = listOf(paid.copy(customerId = 2)))
        var failLoads = false
        val s = ServerStore(
            transport = { path, method, body ->
                calls += Triple(path, method, body)
                if (method == "GET" && failLoads) throw ApiError.Transport(java.io.IOException("offline"))
                "{}"
            },
            cacheFile = tempFile(), dispatcher = Dispatchers.Unconfined, confirmed = two,
        )
        failLoads = true
        s.mergeCustomers(listOf(2), 1)
        assertEquals(listOf("POST api/customers/merge", "GET api/services"), sent())
        assertEquals(listOf(1), s.snapshot.value.customers.map { it.id })
        assertEquals(1, s.snapshot.value.reservations.single().customerId)
        assertEquals("병합 완료", runBlocking { s.notices.first() })
        assertEquals(false, s.merging.value)
    }

    @Test fun `병합 실패는 웹 문구로 errors 에`() {
        val s = ServerStore(
            transport = { _, _, _ -> throw ApiError.Server(400, "Deleted customer cannot be merged") },
            cacheFile = tempFile(), dispatcher = Dispatchers.Unconfined, confirmed = base,
        )
        s.mergeCustomers(listOf(1), 2)
        assertEquals("병합 실패: Deleted customer cannot be merged", runBlocking { s.errors.first() })
    }
    private fun sent() = calls.map { "${it.second} ${it.first}" }

    @Test fun `취소는 PATCH — 서버가 돌려준 환급 줄로 바꾸고 앱이 만든 환급 줄은 올리지 않는다`() {
        replies["PATCH api/reservations"] = """{"pointRefund":{"customerId":1,"balance":5000,"history":{"id":"srv","type":"payment_adjust","delta":5000,"balance":5000,"description":"예약 취소","createdAt":"2026-12-03T00:00:00Z","relatedReservationId":1}}}"""
        val next = changeReservationStatus(base, 1, ReservationStatus.CANCELLED)
        val result = push(base, next)
        assertEquals(listOf("PATCH api/reservations", "PUT api/customers"), sent()) // 뒤는 서버 환급 줄로 바뀐 적립금
        assertTrue(calls[0].third!!.contains("\"status\":\"cancelled\""))
        assertTrue(calls[1].third!!.contains("\"pointHistories\":[]") && calls[1].third!!.contains("\"points\":5000"))
        val histories = result.customers[0].pointHistories.orEmpty()
        assertEquals(listOf("srv"), histories.map { it.id })
    }

    @Test fun `취소로 첫 방문일이 바뀌어도 고객 PUT 으로 적지 않는다 — 서버가 예약으로 계산한다`() {
        replies["PATCH api/reservations"] = """{"pointRefund":null}"""
        val unpaid = base.copy(reservations = listOf(paid.copy(paymentCompleted = false, paymentEntries = null))) // 환급 없이
        push(unpaid, changeReservationStatus(unpaid, 1, ReservationStatus.CANCELLED))
        assertEquals(listOf("PATCH api/reservations"), sent()) // 받은 달만으로 센 첫 방문일을 써 넣으면 틀린 값이 남는다
    }

    @Test fun `요청 확정은 book-requests POST 뒤 다시 받는다, 실패는 웹 문구`() {
        replies["GET api/store"] = """{"useOnlineBooking":true}"""
        replies["GET api/book-requests"] = """{"requests":[{"id":"r1","legacyId":1,"kind":"new","customerName":"김손님","current":{"date":"2026-12-07","startTime":"10:00","endTime":"11:00","serviceSummary":"커트"}}]}"""
        val error = runBlocking { store.decideBooking(null, 1, "approve", "  ") }
        assertEquals(null, error)
        assertEquals("POST api/book-requests", sent().first())
        assertEquals("""{"legacyId":1,"decision":"approve"}""", calls[0].third) // 빈 사유는 키 없이
        assertTrue(sent().any { it.startsWith("GET api/reservations?from=") }) // 다시 받기는 보이는 달만
        assertFalse("GET api/reservations" in sent())
        assertEquals(listOf("r1"), store.requests.value.map { it.id })

        val failing = ServerStore({ _, _, _ -> throw ApiError.Server(500, null) }, tempFile(), Dispatchers.Unconfined, confirmed = base)
        assertEquals("처리에 실패했습니다. 잠시 후 다시 시도해 주세요.", runBlocking { failing.decideBooking("r1", null, "reject", null) })
    }

    @Test fun `처리한 요청은 다시 받기가 실패해도 목록에서 빠진다, 로그아웃하면 취소`() {
        var fail = false
        lateinit var s: ServerStore
        s = ServerStore({ path, method, _ ->
            when {
                method == "POST" && fail -> { s.clear(); "{}" } // 보내는 사이 로그아웃
                method == "POST" -> "{}"
                path == "api/store" -> """{"useOnlineBooking":true}"""
                path == "api/book-requests" -> """{"requests":[{"id":"r1","legacyId":1,"kind":"new","current":{"date":"2026-12-07","startTime":"10:00","endTime":"11:00"}},{"id":"r2","kind":"cancel","current":{"date":"2026-12-07","startTime":"12:00","endTime":"13:00"}}]}"""
                path == "api/customers" -> throw ApiError.Transport(java.io.IOException("끊김"))
                else -> "{}"
            }
        }, tempFile(), Dispatchers.Unconfined, confirmed = base.copy(useOnlineBooking = true))
        s.refreshRequests()
        assertEquals(listOf("r1", "r2"), s.requests.value.map { it.id })
        assertEquals(null, runBlocking { s.decideBooking(null, 1, "approve", null) })
        assertEquals(listOf("r2"), s.requests.value.map { it.id })
        fail = true
        val cancelled = runCatching { runBlocking { s.decideBooking("r2", null, "reject", null) } }.exceptionOrNull()
        assertTrue(cancelled is kotlinx.coroutines.CancellationException)
    }

    @Test fun `온라인 예약을 끈 매장은 요청을 받지 않는다`() {
        runBlocking { store.decideBooking("r1", null, "reject", "사유") }
        assertTrue("GET api/book-requests" !in sent())
        assertTrue(calls[0].third!!.contains("\"reason\":\"사유\""))
        assertEquals(emptyList<Any>(), store.requests.value)
    }

    @Test fun `삭제는 DELETE — 서버 환급 줄로 바꾸고 지난 취소의 환급 줄은 남긴다`() {
        val old = PointHistoryEntry(id = "old", type = "payment_adjust", delta = 1000, balance = 1000, description = "예약 취소", createdAt = "2026-12-01T00:00:00Z", relatedReservationId = 1)
        val start = base.copy(customers = base.customers.map { it.copy(pointHistories = listOf(old)) })
        replies["DELETE api/reservations"] = """{"ok":true,"pointRefund":{"customerId":1,"balance":5000,"history":{"id":"srv","type":"payment_adjust","delta":5000,"balance":5000,"description":"예약 삭제","createdAt":"2026-12-03T00:00:00Z","relatedReservationId":1}}}"""
        val result = push(start, deleteReservation(start, 1))
        assertEquals(listOf("DELETE api/reservations", "PUT api/customers"), sent())
        assertEquals("{\"id\":1}", calls[0].third)
        assertTrue(calls[1].third!!.contains("\"pointHistories\":[]")) // 앱이 만든 환급 줄은 올리지 않는다
        assertEquals(listOf("old", "srv"), result.customers[0].pointHistories.orEmpty().map { it.id })
        assertTrue(result.reservations.isEmpty())
    }

    @Test fun `지운 번호를 같은 묶음의 새 예약이 받아도 DELETE 뒤 POST 로 보낸다`() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val s = ServerStore({ path, method, body ->
            calls += Triple(path, method, body)
            gate.await()
            if (method == "POST") """{"reservation":{"id":7,"date":"2026-12-04","startTime":"12:00","endTime":"13:00","service":"커트","customerId":1}}""" else "{}"
        }, tempFile(), Dispatchers.Unconfined, confirmed = base)
        s.update { saveMessageTemplate(it, MessageKind.CONFIRM, "확정됐어요") } // 보내는 중 — 아래 둘이 한 묶음으로 쌓인다
        s.update { deleteReservation(it, 1) }
        val fresh = paid.copy(date = "2026-12-04", startTime = "12:00", endTime = "13:00", paymentEntries = null, paymentCompleted = null)
        s.update { it.copy(reservations = it.reservations + fresh) } // 화면의 가장 큰 번호 + 1 = 지운 1번
        gate.complete(Unit)
        assertEquals(listOf("PATCH api/store", "DELETE api/reservations", "PUT api/customers", "POST api/reservations", "PUT api/customers"), sent()) // 끝은 새 예약의 첫 방문일
        assertEquals(listOf(7), s.snapshot.value.reservations.map { it.id })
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

    @Test fun `기능 켜기는 바뀐 것만 PATCH`() {
        push(base, base.copy(useCouponSystem = true, useOnlineBooking = false))
        assertEquals(listOf("PATCH api/store"), sent())
        assertEquals("{\"useCouponSystem\":true,\"useOnlineBooking\":false}", calls[0].third)
    }

    @Test fun `안내 문구 PATCH 에 앱이 모르는 종류도 실어 보낸다`() {
        val prev = base.copy(messageTemplates = mapOf("thanks" to "감사해요"))
        push(prev, saveMessageTemplate(prev, MessageKind.CONFIRM, "확정됐어요"))
        assertEquals("{\"messageTemplates\":{\"thanks\":\"감사해요\",\"confirm\":\"확정됐어요\"}}", calls[0].third)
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

    @Test fun `서버가 준 번호를 아직 안 보낸 새 고객이 쓰고 있으면 그 고객을 비켜 둔다`() {
        val ids = ArrayDeque(listOf(3, 9)) // 첫 새 고객(2)에 3을 준다 — 두 번째 새 고객이 이미 3
        val s = ServerStore({ path, method, body ->
            calls += Triple(path, method, body)
            if (method == "POST") """{"ok":true,"id":${ids.removeFirst()}}""" else "{}"
        }, tempFile(), Dispatchers.Unconfined, base)
        val next = base.copy(customers = base.customers + Customer(2, "가", "01000000002") + Customer(3, "나", "01000000003"))
        val result = runBlocking { s.push(base, next) }
        assertEquals(mapOf("가" to 3, "나" to 9), result.customers.drop(1).associate { it.name to it.id })
        assertTrue(calls[1].third!!.contains("\"나\""))
    }

    @Test fun `로그아웃하면 보내던 결과로 지난 계정 데이터를 되살리지 않는다`() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val s = ServerStore({ _, _, _ -> gate.await(); "{}" }, tempFile(), Dispatchers.Unconfined, base)
        s.update { changeReservationStatus(it, 1, ReservationStatus.NOSHOW) }
        s.clear()
        gate.complete(Unit)
        assertEquals(emptyList<Reservation>(), s.snapshot.value.reservations)
        assertTrue(!s.ready.value)
    }

    @Test fun `받는 동안 바꾼 것은 새 서버 데이터 위에 다시 적용해 보낸다`() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val server = base.copy(customers = listOf(base.customers[0].copy(name = "서버이름")))
        val s = ServerStore({ path, method, body ->
            calls += Triple(path, method, body)
            if (method != "GET") return@ServerStore "{}"
            gate.await()
            when (path) {
                "api/services" -> """{"services":${GuestStore.json.encodeToString(kotlinx.serialization.builtins.ListSerializer(ServiceItem.serializer()), server.services)},"categoryBaseColors":{}}"""
                "api/assignees" -> """{"assignees":[{"id":2,"name":"원장"}]}"""
                "api/reservations" -> """{"reservations":[${GuestStore.json.encodeToString(Reservation.serializer(), paid)}],"history":[]}"""
                "api/customers" -> """{"customers":[${GuestStore.json.encodeToString(Customer.serializer(), server.customers[0])}]}"""
                else -> "{}"
            }
        }, tempFile(), Dispatchers.Unconfined)
        s.refresh() // 받기 시작 — gate 에서 멈춤
        s.update { saveMessageTemplate(it, MessageKind.CONFIRM, "확정됐어요") }
        gate.complete(Unit)
        assertEquals("서버이름", s.snapshot.value.customers[0].name)
        assertEquals("확정됐어요", s.snapshot.value.messageTemplates.values.first())
        assertEquals("PATCH api/store", calls.last().let { "${it.second} ${it.first}" })
    }

    @Test fun `새 예약은 POST 가 성공한 뒤 서버 번호로 알린다`() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val s = ServerStore({ path, method, body ->
            calls += Triple(path, method, body)
            gate.await()
            if (method == "POST") """{"reservation":${GuestStore.json.encodeToString(Reservation.serializer(), paid.copy(id = 7))}}""" else "{}"
        }, tempFile(), Dispatchers.Unconfined, confirmed = base)
        val saved = mutableListOf<Int>()
        s.addReservation({ it.copy(reservations = it.reservations + paid.copy(id = 2)) }) { saved += it }
        assertEquals(emptyList<Int>(), saved) // 서버 응답 전엔 권하지 않는다
        gate.complete(Unit)
        assertEquals(listOf(7), saved)
        assertEquals(listOf(1, 7), s.snapshot.value.reservations.map { it.id })
    }

    @Test fun `새 예약 POST 가 실패하면 알리지 않는다`() {
        val s = ServerStore({ _, method, _ ->
            if (method == "POST") throw ApiError.Server(500, "fail") else "{}"
        }, tempFile(), Dispatchers.Unconfined, confirmed = base)
        val saved = mutableListOf<Int>()
        s.addReservation({ it.copy(reservations = it.reservations + paid.copy(id = 2)) }) { saved += it }
        assertEquals(emptyList<Int>(), saved)
    }

    @Test fun `게스트는 새 예약을 바로 알린다`() {
        val s = GuestStore(tempFile())
        val saved = mutableListOf<Int>()
        s.addReservation({ it.copy(reservations = it.reservations + paid.copy(id = 5)) }) { saved += it }
        assertEquals(listOf(5), saved)
    }

    @Test fun `한 묶음의 새 예약 둘 - 서버 번호가 겹쳐 비켜 둔 예약도 제 서버 번호로 알린다`() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val posted = ArrayDeque(listOf(3, 8))
        val s = ServerStore({ _, method, _ ->
            gate.await()
            if (method == "POST") """{"reservation":${GuestStore.json.encodeToString(Reservation.serializer(), paid.copy(id = posted.removeFirst()))}}""" else "{}"
        }, tempFile(), Dispatchers.Unconfined, confirmed = base)
        s.update { saveMessageTemplate(it, MessageKind.CONFIRM, "확정됐어요") } // 보내는 중 — 아래 둘이 한 묶음으로
        val saved = mutableMapOf<String, Int>()
        s.addReservation({ it.copy(reservations = it.reservations + paid.copy(id = 2, memo = "A")) }) { saved["A"] = it }
        s.addReservation({ it.copy(reservations = it.reservations + paid.copy(id = 3, memo = "B")) }) { saved["B"] = it }
        gate.complete(Unit)
        assertEquals(mapOf("A" to 3, "B" to 8), saved) // A 가 3을 받아 B(화면 3)는 4로 비켜 보냈다
        assertEquals(setOf(1, 3, 8), s.snapshot.value.reservations.map { it.id }.toSet())
    }

    @Test fun `서버에서 아직 못 받았을 때 만든 예약은 나중에 보내져도 권하지 않는다`() {
        val s = ServerStore({ path, method, _ ->
            when {
                method == "POST" -> """{"reservation":${GuestStore.json.encodeToString(Reservation.serializer(), paid.copy(id = 7))}}"""
                path == "api/reservations" -> """{"reservations":[${GuestStore.json.encodeToString(Reservation.serializer(), paid)}],"history":[]}"""
                path == "api/customers" -> """{"customers":[${GuestStore.json.encodeToString(Customer.serializer(), base.customers[0])}]}"""
                path == "api/assignees" -> """{"assignees":[{"id":2,"name":"원장"}]}"""
                else -> "{}"
            }
        }, tempFile(), Dispatchers.Unconfined)
        val saved = mutableListOf<Int>()
        s.addReservation({ it.copy(reservations = it.reservations + paid.copy(id = 2)) }) { saved += it }
        s.refresh(force = true) // 받은 뒤에야 보낸다
        assertTrue(s.snapshot.value.reservations.any { it.id == 7 }) // 보내지기는 했다
        assertEquals(emptyList<Int>(), saved)
    }

    @Test fun `POST 뒤 단계가 실패해도 다시 받으면 권하고, 다시 받기도 실패하면 권하지 않는다`() {
        fun run(loadFails: Boolean): List<Int> {
            val s = ServerStore({ _, method, _ ->
                when (method) {
                    "POST" -> """{"reservation":${GuestStore.json.encodeToString(Reservation.serializer(), paid.copy(id = 7, date = "2026-12-01"))}}"""
                    "PUT" -> throw ApiError.Transport(java.io.IOException("offline"))
                    else -> if (loadFails) throw ApiError.Transport(java.io.IOException("offline")) else "{}"
                }
            }, tempFile(), Dispatchers.Unconfined, confirmed = base)
            val saved = mutableListOf<Int>()
            // 같은 묶음에서 고객 이름도 바꿔 고객 PUT 이 뒤따른다 — 그것이 실패
            s.addReservation({ s0 -> s0.copy(reservations = s0.reservations + paid.copy(id = 2, date = "2026-12-01"), customers = s0.customers.map { it.copy(name = "새이름") }) }) { saved += it }
            return saved
        }
        assertEquals(listOf(7), run(loadFails = false))
        assertEquals(emptyList<Int>(), run(loadFails = true))
    }

    @Test fun `네이버 연동 상태는 한 번만 묻고, 받은 게 있으면 다시 받은 뒤 알리고, 끊겼으면 숨긴다`() {
        replies["GET api/gmail/status"] = """{"connected":true,"email":"a@b.c"}"""
        store.loadNaverStatus()
        store.loadNaverStatus()
        assertEquals(listOf("GET api/gmail/status"), sent())
        assertTrue(store.naverConnected.value)

        calls.clear()
        replies["POST api/naver-booking-sync"] = """{"synced":[],"cancelled":[],"skipped":[],"errors":[]}"""
        store.syncNaver()
        assertEquals("새 예약이 없어요.", runBlocking { store.notices.first() })
        assertEquals(listOf("POST api/naver-booking-sync"), sent()) // 바뀐 게 없으면 다시 받지 않는다
        assertFalse(store.naverSyncing.value)

        calls.clear()
        replies["POST api/naver-booking-sync"] = """{"synced":[{"bookingId":"1"}],"cancelled":[],"skipped":[],"errors":[]}"""
        store.syncNaver()
        assertEquals("새 예약 1건 받았어요.", runBlocking { store.notices.first() })
        assertEquals("POST api/naver-booking-sync", sent().first())
        assertTrue(sent().toString(), sent().any { it.startsWith("GET api/reservations") })

        replies["POST api/naver-booking-sync"] = """{"error":"gmail_not_connected","synced":[],"cancelled":[],"skipped":[],"errors":[]}"""
        store.syncNaver()
        assertEquals("Gmail 연동이 끊겼어요. 웹 설정에서 다시 연결해 주세요.", runBlocking { store.errors.first() })
        assertFalse(store.naverConnected.value)

        store.clear()
        calls.clear()
        store.loadNaverStatus()
        assertEquals(listOf("GET api/gmail/status"), sent()) // 로그아웃 뒤엔 다시 묻는다
    }

    @Test fun `동기화 중에는 다시 보내지 않고, 로그아웃하면 결과를 버린다`() {
        val gate = kotlinx.coroutines.CompletableDeferred<String>()
        val s = ServerStore(
            transport = { path, method, body -> calls += Triple(path, method, body); if (path == "api/naver-booking-sync") gate.await() else "{}" },
            cacheFile = tempFile(), dispatcher = Dispatchers.Unconfined, confirmed = base,
        )
        s.syncNaver()
        s.syncNaver()
        assertEquals(listOf("POST api/naver-booking-sync"), sent())
        assertTrue(s.naverSyncing.value)
        s.clear()
        assertFalse(s.naverSyncing.value)
        gate.complete("""{"synced":[{"bookingId":"1"}],"cancelled":[],"skipped":[],"errors":[]}""")
        assertEquals(listOf("POST api/naver-booking-sync"), sent()) // 지난 계정 결과로 다시 받지 않는다
        assertTrue(s.notices.let { ch -> runBlocking { kotlinx.coroutines.withTimeoutOrNull(100) { ch.first() } } } == null)
    }

    @Test fun `동기화 네트워크 실패는 실패 문구로, 상태 받기 실패는 다음에 다시 묻는다`() {
        val offline = ServerStore(
            transport = { path, method, body -> calls += Triple(path, method, body); throw ApiError.Transport(java.io.IOException("offline")) },
            cacheFile = tempFile(), dispatcher = Dispatchers.Unconfined, confirmed = base,
        )
        offline.syncNaver()
        assertEquals("네트워크 오류가 발생했습니다.", runBlocking { offline.errors.first() })
        assertFalse(offline.naverSyncing.value)
        calls.clear()
        offline.loadNaverStatus()
        offline.loadNaverStatus()
        assertEquals(listOf("GET api/gmail/status", "GET api/gmail/status"), sent())
        assertFalse(offline.naverConnected.value)
    }

    // ---- 보냄 표시(8단계) ----

    @Test fun `보냄 표시는 notice API 로 보내고 응답값으로 바꾼다 - 예약 PUT 은 나가지 않는다`() {
        replies["POST api/reservations/notice"] = """{"noticeSent":{"confirm":{"at":"2026-12-15T05:02:00.000Z","via":"sms"},"thanks":{"at":"2026-12-01T00:00:00.000Z","via":"fax"}}}"""
        assertTrue(runBlocking { store.setNoticeSent(1, MessageKind.CONFIRM, "sms") })
        assertEquals(listOf("POST api/reservations/notice"), sent())
        assertEquals("""{"id":1,"kind":"confirm","via":"sms"}""", calls.single().third)
        val after = store.snapshot.value.reservations.single().noticeSent!!
        assertEquals("sms", after.getValue("confirm").via)
        assertEquals("fax", after.getValue("thanks").via) // 앱이 모르는 종류·길도 남는다

        // 그 뒤 다른 변경을 보내도 보냄 표시 때문에 예약 PUT 이 생기지 않는다(확인 상태에도 들어갔다)
        calls.clear()
        store.update { saveMessageTemplate(it, MessageKind.CONFIRM, "안녕") }
        assertEquals(listOf("PATCH api/store"), sent())
    }

    @Test fun `되돌리기는 DELETE, 다 지워지면 noticeSent 가 빠진다`() {
        replies["DELETE api/reservations/notice"] = """{"noticeSent":null}"""
        val sentStore = ServerStore(
            transport = { path, method, body -> calls += Triple(path, method, body); replies["$method $path"] ?: "{}" },
            cacheFile = tempFile(), dispatcher = Dispatchers.Unconfined,
            confirmed = base.copy(reservations = listOf(paid.copy(noticeSent = mapOf("confirm" to NoticeSentEntry("2026-12-15T05:02:00.000Z", "sms"))))),
        )
        assertTrue(runBlocking { sentStore.setNoticeSent(1, MessageKind.CONFIRM, null) })
        assertEquals("""{"id":1,"kind":"confirm"}""", calls.single().third)
        assertEquals(null, sentStore.snapshot.value.reservations.single().noticeSent)
    }

    @Test fun `보냄 표시 저장이 실패하면 알리고 그대로 둔다`() {
        val offline = ServerStore(
            transport = { _, _, _ -> throw ApiError.NotFound },
            cacheFile = tempFile(), dispatcher = Dispatchers.Unconfined, confirmed = base,
        )
        assertFalse(runBlocking { offline.setNoticeSent(1, MessageKind.REMIND, "kakao") })
        assertEquals(base, offline.snapshot.value)
        assertEquals("보냄 표시를 저장하지 못했어요. 다시 시도해 주세요.", runBlocking { offline.errors.first() })
    }

    @Test fun `보냄 표시만 다르면 예약 PUT 을 보내지 않고, 날짜를 바꾸면 표시를 지우지 않고 PUT 한다`() {
        val marked = paid.copy(noticeSent = mapOf("confirm" to NoticeSentEntry("2026-12-15T05:02:00.000Z", "copy")))
        push(base, base.copy(reservations = listOf(marked)))
        assertEquals(emptyList<String>(), sent())
        val moved = push(base.copy(reservations = listOf(marked)), base.copy(reservations = listOf(marked.copy(date = "2026-12-04"))))
        assertEquals(listOf("PUT api/reservations"), sent())
        assertEquals(marked.noticeSent, moved.reservations.single().noticeSent)
    }

    @Test fun `이미 저장돼 화면에서 사라진 임시 번호는 짐작해 보내지 않는다`() {
        replies["POST api/reservations"] = """{"reservation":${GuestStore.json.encodeToString(Reservation.serializer(), paid.copy(id = 501))}}"""
        store.update { it.copy(reservations = it.reservations + paid.copy(id = -1)) } // 바로 501 로 저장된다
        calls.clear()
        assertFalse(runBlocking { store.setNoticeSent(-1, MessageKind.CONFIRM, "copy") })
        assertTrue(sent().none { it.endsWith("notice") })
    }

    @Test fun `저장 못 한 임시 번호는 notice 를 보내지 않고 실패로 알린다`() {
        val failing = ServerStore(
            transport = { path, method, body -> calls += Triple(path, method, body); throw ApiError.Transport(java.io.IOException("offline")) },
            cacheFile = tempFile(), dispatcher = Dispatchers.Unconfined, confirmed = base,
        )
        failing.update { it.copy(reservations = it.reservations + paid.copy(id = -1)) }
        calls.clear()
        assertFalse(runBlocking { failing.setNoticeSent(-1, MessageKind.CONFIRM, "copy") })
        assertTrue(sent().none { it.endsWith("notice") })
    }

    @Test fun `다시 쓰인 임시 번호는 누른 뒤 저장된 예약으로 보낸다 - 앞서 저장된 같은 번호 예약이 아니라`() = runBlocking {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var created = 500
        val s = ServerStore(
            transport = { path, method, body ->
                calls += Triple(path, method, body)
                when ("$method $path") {
                    "POST api/reservations" -> {
                        created++
                        if (created == 502) gate.await() // B 는 저장 응답을 기다리는 중
                        """{"reservation":${GuestStore.json.encodeToString(Reservation.serializer(), paid.copy(id = created))}}"""
                    }
                    "POST api/reservations/notice" -> """{"noticeSent":{"confirm":{"at":"2026-12-15T05:02:00.000Z","via":"copy"}}}"""
                    else -> "{}"
                }
            },
            cacheFile = tempFile(), dispatcher = Dispatchers.Unconfined, confirmed = base,
        )
        s.update { it.copy(reservations = it.reservations + paid.copy(id = -1, date = "2026-12-04")) } // A → 501
        s.update { it.copy(reservations = it.reservations + paid.copy(id = -1, date = "2026-12-05")) } // B 도 -1, 저장 중
        val result = async(Dispatchers.Unconfined) { s.setNoticeSent(-1, MessageKind.CONFIRM, "copy") }
        gate.complete(Unit)
        assertTrue(result.await())
        assertEquals("""{"id":502,"kind":"confirm","via":"copy"}""", calls.last().third)
        assertEquals(null, s.snapshot.value.reservations.single { it.id == 501 }.noticeSent)
    }
}
