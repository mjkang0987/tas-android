package kr.co.takeaseat.app.data

import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.ReservationStatus
import kr.co.takeaseat.app.domain.ServiceItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 달 단위 불러오기(웹 tas #355) — 무파라미터 전체 조회 없이 받은 달만 든다. */
class ServerStoreMonthTest {
    private val today = LocalDate.parse("2026-12-14")
    private fun r(id: Int, date: String, service: String = "커트", price: Int = 20000) =
        Reservation(id = id, date = date, startTime = "10:00", endTime = "11:00", service = service, customerId = 1, status = ReservationStatus.ACTIVE, price = price)
    private fun body(vararg list: Reservation) =
        """{"reservations":[${list.joinToString(",") { GuestStore.json.encodeToString(Reservation.serializer(), it) }}]}"""

    private val calls = mutableListOf<String>()
    private val replies = mutableMapOf<String, String>()
    private var fail = false
    private val cache = File.createTempFile("account", ".json").apply { deleteOnExit(); delete() }
    private val store = ServerStore(
        transport = { path, method, _ ->
            calls += "$method $path"
            if (fail) throw ApiError.Transport(java.io.IOException("offline"))
            replies["$method $path"] ?: if (path.startsWith("api/reservations?id=")) throw ApiError.NotFound else "{}"
        },
        cacheFile = cache,
        dispatcher = Dispatchers.Unconfined,
        today = { today },
    )
    private fun reservationGets() = calls.filter { it.startsWith("GET api/reservations") }

    @Test fun `처음 받기는 보이는 달 ±1 과 오늘·알림 창 달만 한 번에 — 무파라미터 전체 조회는 없다`() {
        replies["GET api/reservations?from=2026-11-01&to=2027-01-31"] = body(r(1, "2026-12-03"))
        store.refresh(force = true)
        assertEquals(listOf("GET api/reservations?from=2026-11-01&to=2027-01-31"), reservationGets())
        assertEquals(setOf("2026-11", "2026-12", "2027-01"), store.loadedMonths.value)
        assertEquals(listOf(1), store.snapshot.value.reservations.map { it.id })
        assertTrue(store.snapshot.value.history.isEmpty()) // 이력은 상세를 열 때
    }

    @Test fun `달을 옮기면 안 받은 달만, 받은 달은 다시 안 받는다`() {
        store.refresh(force = true)
        calls.clear()
        store.showMonths(listOf("2027-03"))
        assertEquals(listOf("GET api/reservations?from=2027-02-01&to=2027-04-30"), reservationGets())
        calls.clear()
        store.showMonths(listOf("2027-02")) // 1~3월 다 받았다
        store.showMonths(listOf("2027-01", "2027-02")) // 주가 두 달에 걸쳐도
        assertEquals(emptyList<String>(), reservationGets())
    }

    @Test fun `재조회는 받은 달을 비우고 보이는 달만 다시`() {
        store.refresh(force = true)
        store.showMonths(listOf("2027-06"))
        calls.clear()
        store.refresh(force = true)
        // 6월 ±1 과 오늘 달(12월) — 11월·1월은 버린다
        assertEquals(listOf("GET api/reservations?from=2026-12-01&to=2026-12-31", "GET api/reservations?from=2027-05-01&to=2027-07-31"), reservationGets())
        assertEquals(setOf("2026-12", "2027-05", "2027-06", "2027-07"), store.loadedMonths.value)
    }

    @Test fun `받은 달은 그 달 예약을 서버 값으로 갈아끼운다`() {
        replies["GET api/reservations?from=2026-11-01&to=2027-01-31"] = body(r(1, "2026-12-03"), r(2, "2026-12-04"))
        store.refresh(force = true)
        replies["GET api/reservations?from=2027-02-01&to=2027-04-30"] = body(r(3, "2027-03-02"))
        store.showMonths(listOf("2027-03"))
        assertEquals(listOf(1, 2, 3), store.snapshot.value.reservations.map { it.id })
        // 다시 받은 12월에 2번이 없으면 화면에서도 빠진다
        replies["GET api/reservations?from=2026-12-01&to=2026-12-31"] = body(r(1, "2026-12-03"))
        store.refresh(force = true)
        assertEquals(listOf(1), store.snapshot.value.reservations.filter { it.date.startsWith("2026-12") }.map { it.id })
    }

    @Test fun `겹침 검사 전 그 날의 달을 받는다, 못 받으면 false`() {
        store.refresh(force = true)
        calls.clear()
        replies["GET api/reservations?from=2027-05-01&to=2027-05-31"] = body(r(9, "2027-05-20"))
        assertTrue(runBlocking { store.ensureDates(listOf("2027-05-20")) })
        assertEquals(listOf("GET api/reservations?from=2027-05-01&to=2027-05-31"), reservationGets()) // 겹침 검사는 그 달만
        assertTrue(store.snapshot.value.reservations.any { it.id == 9 })
        fail = true
        assertFalse(runBlocking { store.ensureDates(listOf("2027-08-01")) })
    }

    @Test fun `받은 달 밖 예약을 열면 단건으로 날짜를 알아 그 달을 받는다, 없으면 false`() {
        store.refresh(force = true)
        replies["GET api/reservations?id=9"] = """{"reservation":${GuestStore.json.encodeToString(Reservation.serializer(), r(9, "2027-06-10"))},"history":[]}"""
        replies["GET api/reservations?from=2027-06-01&to=2027-06-30"] = body(r(9, "2027-06-10"))
        assertTrue(runBlocking { store.findReservation(9) })
        assertFalse(runBlocking { store.findReservation(404) })
    }

    @Test fun `서버 데이터 차례는 재조회·쓰기에서만 오른다`() {
        store.refresh(force = true)
        val after = store.version.value
        store.showMonths(listOf("2027-03"))
        assertEquals(after, store.version.value) // 달 받기는 세지 않는다
        replies["POST api/customers"] = """{"ok":true,"id":5}"""
        store.update { s -> s.copy(customers = s.customers + Customer(5, "새손님", "01011112222")) }
        assertEquals(after + 1, store.version.value)
    }

    @Test fun `서비스 반영은 받은 달이 아니라 서버의 오늘 이후 전부로 계산해 일괄 PUT`() {
        replies["GET api/services"] = """{"services":[{"name":"커트","durationMinutes":60,"category":"커트","price":20000}]}"""
        store.refresh(force = true)
        // 받은 달 밖(5월) 예약도 오늘 이후라 반영 대상
        replies["GET api/reservations?from=2026-12-14"] = body(r(1, "2026-12-20"), r(2, "2027-05-01"), r(3, "2027-05-02", price = 15000))
        var applied = -1
        store.updateServiceEverywhere("커트", ServiceItem("커트", 60, "커트", 25000)) { applied = it }
        assertEquals(2, applied) // 3번은 가격을 손으로 바꿔 그대로
        val put = calls.indexOf("PUT api/reservations")
        assertTrue(calls.indexOf("PUT api/services") in 0 until put) // 서비스부터 보낸 뒤
        assertTrue(calls.contains("GET api/reservations?from=2026-12-14"))
    }

    @Test fun `서버 스냅샷은 계정 캐시에만 — 게스트 파일로 새지 않는다`() {
        val guestFile = File.createTempFile("guest", ".json").apply { deleteOnExit(); delete() }
        val guest = GuestStore(guestFile)
        guest.update { it.copy(reservations = listOf(r(100, "2025-01-01")), onboarded = true) }
        guest.flush()
        val before = guestFile.readText()
        replies["GET api/reservations?from=2026-11-01&to=2027-01-31"] = body(r(1, "2026-12-03"))
        store.refresh(force = true)
        store.showMonths(listOf("2027-03"))
        store.flush()
        assertEquals(before, guestFile.readText())
        assertEquals(listOf(100), guest.snapshot.value.reservations.map { it.id })
        val cached = GuestStore.json.decodeFromString(LocalDbSnapshot.serializer(), cache.readText())
        assertEquals(listOf(1), cached.reservations.map { it.id }) // 계정 캐시엔 받은 달만
    }

    @Test fun `재조회가 못 보낸 변경보다 먼저 잠금을 잡아도 그 변경이 기댄 달은 다시 받아 변경을 보낸다`() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var hold = false
        val far = r(9, "2027-06-10")
        val s = ServerStore(
            transport = { path, method, _ ->
                calls += "$method $path"
                if (hold && path == "api/services") gate.await()
                if (path == "api/reservations?from=2027-06-01&to=2027-06-30") body(far) else "{}"
            },
            cacheFile = File.createTempFile("account", ".json").apply { deleteOnExit(); delete() },
            dispatcher = Dispatchers.Unconfined,
            confirmed = LocalDbSnapshot(reservations = listOf(far)), loadedMonths = setOf("2027-06"), today = { today },
        )
        hold = true
        s.refresh(force = true) // 서버 읽기에서 멈춘 채 잠금을 쥐고 있다
        s.update { it.copy(reservations = it.reservations.map { x -> x.copy(memo = "고침") }) } // 보내기는 잠금 뒤에 줄 선다
        calls.clear()
        gate.complete(Unit)
        assertTrue(calls.contains("GET api/reservations?from=2027-06-01&to=2027-06-30"))
        assertTrue(calls.contains("PUT api/reservations"))
        assertEquals("고침", s.snapshot.value.reservations.single { it.id == 9 }.memo)
    }

    @Test fun `받은 달인데 스냅샷에 없는 예약(다른 기기가 넣음)은 단건 응답을 바로 넣는다`() {
        store.refresh(force = true)
        replies["GET api/reservations?id=8"] = """{"reservation":${GuestStore.json.encodeToString(Reservation.serializer(), r(8, "2026-12-20"))},"history":[]}"""
        calls.clear()
        assertTrue(runBlocking { store.findReservation(8) })
        assertEquals(listOf("GET api/reservations?id=8"), reservationGets()) // 12월은 다시 받지 않는다
    }

    @Test fun `서비스 저장이 실패하면 예약에 퍼뜨리지 않는다`() {
        store.refresh(force = true)
        fail = true
        var applied = -1
        store.updateServiceEverywhere("커트", ServiceItem("커트2", 60, "커트", 20000)) { applied = it }
        assertEquals(0, applied)
        assertFalse(calls.contains("PUT api/reservations"))
        assertFalse(calls.contains("GET api/reservations?from=2026-12-14"))
    }
    @Test fun `새 예약 저장 응답을 기다리는 사이 고친 것은 서버 번호가 와도 버려지지 않는다`() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val sent = mutableListOf<String>()
        val s = ServerStore(
            transport = { path, method, body ->
                calls += "$method $path"
                if (method == "POST" && path == "api/reservations") { gate.await(); """{"reservation":${GuestStore.json.encodeToString(Reservation.serializer(), r(123, "2026-12-20"))}}""" }
                else { if (method == "PUT" && path == "api/reservations") sent += body.orEmpty(); "{}" }
            },
            cacheFile = File.createTempFile("account", ".json").apply { deleteOnExit(); delete() },
            dispatcher = Dispatchers.Unconfined,
            confirmed = LocalDbSnapshot(customers = listOf(Customer(id = 1, name = "가", tel = "010"))), loadedMonths = setOf("2026-12"), today = { today },
        )
        var serverId = 0
        s.addReservation({ it.copy(reservations = it.reservations + r(-1, "2026-12-20")) }) { serverId = it } // POST 에서 멈춘다
        s.update { it.copy(reservations = it.reservations.map { x -> if (x.id == -1) x.copy(memo = "고침") else x }) }
        gate.complete(Unit)
        assertEquals(123, serverId)
        assertEquals("고침", s.snapshot.value.reservations.single().memo)
        assertEquals(123, s.snapshot.value.reservations.single().id)
        assertTrue(sent.single().contains("고침"))
    }

    @Test fun `임시 번호(음수)는 서버에 묻지 않는다`() {
        store.refresh(force = true)
        calls.clear()
        assertFalse(runBlocking { store.findReservation(-1) })
        assertTrue(reservationGets().isEmpty())
    }
    @Test fun `저장 응답 전에 지우고 다시 만든 예약은 지운 예약의 서버 번호를 물려받지 않는다`() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val gate2 = kotlinx.coroutines.CompletableDeferred<Unit>()
        var next = 123
        val s = ServerStore(
            transport = { path, method, _ ->
                calls += "$method $path"
                if (method == "POST" && path == "api/reservations") {
                    if (next == 123) gate.await() else gate2.await()
                    """{"reservation":${GuestStore.json.encodeToString(Reservation.serializer(), r(next++, "2026-12-20"))}}"""
                } else "{}"
            },
            cacheFile = File.createTempFile("account", ".json").apply { deleteOnExit(); delete() },
            dispatcher = Dispatchers.Unconfined,
            confirmed = LocalDbSnapshot(customers = listOf(Customer(id = 1, name = "가", tel = "010"))), loadedMonths = setOf("2026-12"), today = { today },
        )
        s.addReservation({ it.copy(reservations = it.reservations + r(-1, "2026-12-20")) }) {} // A: POST 에서 멈춘다
        s.update { it.copy(reservations = it.reservations.filterNot { x -> x.id == -1 }) } // A 지움
        s.addReservation({ it.copy(reservations = it.reservations + r(-1, "2026-12-21")) }) {} // B: 같은 임시 번호
        gate.complete(Unit)
        assertTrue(calls.contains("DELETE api/reservations"))
        assertTrue(s.snapshot.value.reservations.single().id < 0) // B 는 POST 를 기다리는 동안 지운 A 의 123 이 아니다
        gate2.complete(Unit)
        assertEquals(listOf("POST api/reservations", "POST api/reservations"), calls.filter { it == "POST api/reservations" })
        assertEquals(124, s.snapshot.value.reservations.single().id)
        assertEquals("2026-12-21", s.snapshot.value.reservations.single().date)
    }
}
