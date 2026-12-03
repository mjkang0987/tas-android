package kr.co.takeaseat.app.data

import android.content.Context
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kr.co.takeaseat.app.domain.Assignee
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.PointHistoryEntry
import kr.co.takeaseat.app.domain.PointSettings
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.ReservationHistoryEntry
import kr.co.takeaseat.app.domain.ReservationStatus
import kr.co.takeaseat.app.domain.ServiceItem
import kr.co.takeaseat.app.domain.StoreBusinessHours
import kr.co.takeaseat.app.domain.StoreSettings
import kr.co.takeaseat.app.domain.emptyLocalDbSnapshot
import kr.co.takeaseat.app.domain.firstVisitDates

/**
 * 계정 매장 데이터 — 웹 calendarStore 의 로그인 경로. 화면 변경을 바로 보이고(낙관적) 바뀌기 전·뒤를 비교해 서버 API 로 보낸다.
 * 서버는 적립금·이력을 다시 계산하지 않고 받은 값을 저장한다(웹 클라이언트가 계산) — 그 계산은 게스트 변환 함수가 이미 웹과 같다.
 * 보내기는 한 줄로 차례대로. 실패하면 서버에서 다시 받아 덮고 [errors] 로 알린다(웹은 되돌리고 토스트).
 * 마지막 스냅샷은 [cacheFile] 에 둬 다음 실행 첫 화면과 예약 알림(화면 밖)에 쓴다.
 */
class ServerStore(
    private val call: suspend (path: String, method: String, body: String?) -> String,
    private val cacheFile: File,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : TasStore {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val json = GuestStore.json // 웹 JSON.stringify 모양(없는 선택 값은 키 없음)

    private val _snapshot = MutableStateFlow(loadCache() ?: emptyAccount())
    override val snapshot: StateFlow<LocalDbSnapshot> = _snapshot.asStateFlow()

    /** 한 번이라도 서버에서 받았거나 캐시가 있으면 true — 처음 로그인한 직후 빈 매장을 잠깐 보이지 않게. */
    private val _ready = MutableStateFlow(cacheFile.exists())
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _errors = Channel<String>(Channel.BUFFERED) // 화면이 받기 전에 난 실패도 남는다
    override val errors: Flow<String> = _errors.receiveAsFlow()

    private val jobs = Channel<Pair<LocalDbSnapshot, LocalDbSnapshot>>(Channel.UNLIMITED)
    private val lock = Mutex() // 보내기와 다시 받기가 겹치지 않게
    private var pending = 0

    init {
        scope.launch {
            for ((prev, next) in jobs) {
                lock.withLock {
                    val ok = runCatching { push(prev, next) }.onFailure { report(it) }.isSuccess
                    pending--
                    if (!ok || remapped) {
                        remapped = false
                        // 서버 데이터로 다시 맞춘다. 그것도 안 되면(오프라인) 이 변경을 되돌린다 — 웹처럼, 저장 안 된 걸 저장된 듯 보이지 않게
                        if (pending == 0 && runCatching { load() }.isFailure && !ok) set(remap(prev))
                    }
                }
            }
        }
    }

    override fun update(transform: (LocalDbSnapshot) -> LocalDbSnapshot) {
        val prev = _snapshot.value
        val next = transform(prev)
        if (next == prev) return
        set(next)
        pending++
        jobs.trySend(prev to next)
    }

    /** 서버에서 다시 받는다 — 로그인·앱으로 돌아올 때. 보내는 중이면 건너뛴다(보낸 뒤 결과와 어긋나지 않게). */
    fun refresh() {
        // 로그인 직후 화면과 onResume 이 같이 부른다 — 방금 받았으면 한 번만
        if (pending > 0 || System.currentTimeMillis() - loadedAt < 5_000) return
        loadedAt = System.currentTimeMillis()
        scope.launch {
            lock.withLock { if (pending == 0) runCatching { load() }.onFailure { loadedAt = 0; report(it) } }
            _ready.value = true
        }
    }

    private var loadedAt = 0L

    /** 로그아웃 — 계정 데이터를 기기에 남기지 않는다. */
    fun clear() {
        cacheFile.delete()
        _snapshot.value = emptyAccount()
        _ready.value = false
        loadedAt = 0
    }

    // ---- 읽기 ----

    private suspend fun load() {
        customerIds.clear() // 다시 받은 데이터는 서버 번호다. 쌓인 작업이 없을 때만 부른다
        reservationIds.clear()
        val services = get("api/services", ServicesBody.serializer())
        val assignees = get("api/assignees", AssigneesBody.serializer())
        val store = get("api/store", StoreBody.serializer())
        val reservations = get("api/reservations", ReservationsBody.serializer())
        val customers = get("api/customers", CustomersBody.serializer())
        set(
            LocalDbSnapshot(
                customers = customers.customers,
                reservations = reservations.reservations,
                history = reservations.history,
                services = services.services,
                categoryBaseColors = services.categoryBaseColors,
                assignees = assignees.assignees,
                storeSettings = StoreSettings(
                    businessHours = store.businessHours,
                    closedDates = store.closedDates,
                    closedWeekdays = store.closedWeekdays,
                    pointSettings = store.pointSettings,
                    lateAlertMinutes = _snapshot.value.storeSettings.lateAlertMinutes, // 서버에 없는 앱 설정 — 기기(캐시)에만
                ),
                onboarded = true,
                storeName = store.storeName,
                shopType = store.shopType,
                usePointSystem = store.usePointSystem,
                useMembershipSystem = store.useMembershipSystem,
                useCouponSystem = store.useCouponSystem,
                useOnlineBooking = store.useOnlineBooking,
                messageTemplates = store.messageTemplates.orEmpty(),
            ),
        )
    }

    // ---- 보내기: 바뀌기 전(prev)·뒤(next) 비교 → 웹이 동작마다 부르는 API ----

    private var remapped = false
    private val customerIds = mutableMapOf<Int, Int>() // 서버가 바꾼 번호(로컬 → 서버)
    private val reservationIds = mutableMapOf<Int, Int>()

    internal suspend fun push(prev0: LocalDbSnapshot, next0: LocalDbSnapshot) {
        // 앞 작업에서 서버가 번호를 바꿨으면 뒤 작업도 새 번호로
        val prev = remap(prev0)
        var next = remap(next0)

        if (next.services != prev.services || next.categoryBaseColors != prev.categoryBaseColors) {
            send("api/services", "PUT", ServicesBody(next.services, next.categoryBaseColors), ServicesBody.serializer())
        }

        val removedAssignees = prev.assignees.map { it.id }.toSet() - next.assignees.map { it.id }.toSet()
        removedAssignees.forEach { send("api/assignees", "DELETE", IdBody(it), IdBody.serializer()) }
        if (next.assignees.toSet() != prev.assignees.filterNot { it.id in removedAssignees }.toSet()) {
            send("api/assignees", "PUT", AssigneesBody(next.assignees), AssigneesBody.serializer())
        }

        // 웹 syncCustomerFirstVisitDates — 예약이 바뀌면 첫 방문일이 달라진 고객도 서버에 적는다(앱은 그릴 때 계산하지만 웹은 저장값을 쓴다)
        if (next.reservations != prev.reservations) {
            val dates = firstVisitDates(next.reservations)
            val fix = { c: Customer -> if (c.deleted == true || dates[c.id] == c.firstVisitDate) c else c.copy(firstVisitDate = dates[c.id]) }
            next = next.copy(customers = next.customers.map(fix))
            set(_snapshot.value.let { it.copy(customers = it.customers.map(fix)) })
        }
        val prevCustomers = prev.customers.associateBy { it.id }
        for (c in next.customers.filter { it.id !in prevCustomers }) {
            val id = call("api/customers", "POST", json.encodeToString(CustomerBody.serializer(), CustomerBody(c)))
                .let { json.decodeFromString(CreatedCustomer.serializer(), it).id }
            if (id != c.id) { customerIds[c.id] = id; next = renumber(next) }
        }

        val prevReservations = prev.reservations.associateBy { it.id }
        for (r in next.reservations.filter { it.id !in prevReservations }) {
            val id = call("api/reservations", "POST", json.encodeToString(Reservation.serializer(), r))
                .let { json.decodeFromString(ReservationBody.serializer(), it).reservation.id }
            if (id != r.id) { reservationIds[r.id] = id; next = renumber(next) }
        }

        val changed = next.reservations.mapNotNull { r -> prevReservations[r.id]?.takeIf { it != r }?.let { it to r } }
            // 담당자 삭제로 미지정된 예약은 서버 DELETE 가 이미 바꿨다
            .filterNot { (a, b) -> a.assigneeId in removedAssignees && a.copy(assigneeId = null) == b }
        val refunded = mutableSetOf<Int>()
        if (changed.size > 1 && changed.all { (a, b) -> a.copy(service = b.service, price = b.price, endTime = b.endTime) == b }) {
            // 서비스 이름·가격 바꾸기가 앞으로 예약에 퍼진 것 — 웹처럼 한 번에(알림도 한 번)
            send("api/reservations", "PUT", Updates(changed.map { (a, b) -> Update(a, b) }), Updates.serializer())
        } else {
            for ((a, b) in changed) {
                if (isStatusChange(a, b)) {
                    val res = call("api/reservations", "PATCH", json.encodeToString(StatusBody.serializer(), StatusBody(b.id, b.status!!)))
                    json.decodeFromString(PatchResult.serializer(), res).pointRefund?.let { refund ->
                        refunded += refund.customerId
                        applyRefund(b.id, refund)
                    }
                } else {
                    send("api/reservations", "PUT", Update(a, b), Update.serializer())
                }
            }
        }

        // 고객 — 이력은 새 줄만(서버는 없는 id 만 넣고 지우지 않는다). 취소 환급은 서버가 이미 적었으니 그 고객은 첫 방문일만.
        val live = _snapshot.value.customers.associateBy { it.id }
        val customers = next.customers.mapNotNull { c ->
            val before = prevCustomers[c.id] ?: return@mapNotNull c.takeIf { !it.memoTags.isNullOrEmpty() || !it.pointHistories.isNullOrEmpty() }
            if (c == before || c.deleted == true) return@mapNotNull null
            if (c.id in refunded) {
                return@mapNotNull live[c.id]?.takeIf { it.firstVisitDate != before.firstVisitDate }?.copy(pointHistories = emptyList())
            }
            val known = before.pointHistories.orEmpty().map { it.id }.toSet()
            c.copy(pointHistories = c.pointHistories.orEmpty().filterNot { it.id in known })
        }
        if (customers.isNotEmpty()) send("api/customers", "PUT", CustomersBody(customers), CustomersBody.serializer())

        val patch = StorePatch(
            storeName = next.storeName.takeIf { it != prev.storeName },
            shopType = next.shopType.takeIf { it != prev.shopType },
            usePointSystem = next.usePointSystem.takeIf { it != prev.usePointSystem },
            messageTemplates = next.messageTemplates.takeIf { it != prev.messageTemplates },
        )
        if (patch != StorePatch()) send("api/store", "PATCH", patch, StorePatch.serializer())
        val settings = next.storeSettings.copy(lateAlertMinutes = null)
        if (settings != prev.storeSettings.copy(lateAlertMinutes = null)) {
            send("api/store", "PUT", settings, StoreSettings.serializer())
        }
    }

    /** 취소·노쇼·되돌리기 — 상태만 바뀐 것(취소는 결제도 비운다). 웹은 PATCH, 서버가 취소 환급을 한다. */
    private fun isStatusChange(a: Reservation, b: Reservation): Boolean {
        val stopped = setOf(ReservationStatus.CANCELLED, ReservationStatus.NOSHOW)
        val restoring = a.status in stopped && (b.status ?: ReservationStatus.ACTIVE) == ReservationStatus.ACTIVE
        if (b.status !in stopped && !restoring) return false
        val strip = { r: Reservation -> r.copy(status = null, paymentEntries = null, paymentCompleted = null, paymentMethod = null, pointEarned = null) }
        return strip(a) == strip(b)
    }

    // 서버가 적은 환급 줄로 바꾼다 — 같은 환급을 앱이 만든 줄(다른 id)로 또 올리지 않게
    private fun applyRefund(reservationId: Int, refund: PointRefund) {
        val s = _snapshot.value
        set(s.copy(customers = s.customers.map { c ->
            if (c.id != refund.customerId) c
            else c.copy(
                points = refund.balance,
                pointHistories = c.pointHistories.orEmpty().filterNot { it.type == "payment_adjust" && it.relatedReservationId == reservationId && it.id != refund.history.id } +
                    listOfNotNull(refund.history.takeIf { h -> c.pointHistories.orEmpty().none { it.id == h.id } }),
            )
        }))
    }

    // 서버가 새 번호를 줬다 — 화면 스냅샷도 바로 고친다. 다 보낸 뒤 서버에서 다시 받는다(remapped).
    private fun renumber(next: LocalDbSnapshot): LocalDbSnapshot {
        remapped = true
        set(remap(_snapshot.value))
        return remap(next)
    }

    private fun remap(s: LocalDbSnapshot): LocalDbSnapshot {
        if (customerIds.isEmpty() && reservationIds.isEmpty()) return s
        fun cid(id: Int) = customerIds[id] ?: id
        fun rid(id: Int) = reservationIds[id] ?: id
        fun r(x: Reservation) = x.copy(id = rid(x.id), customerId = cid(x.customerId))
        val out = s.copy(
            customers = s.customers.map { c ->
                c.copy(id = cid(c.id), pointHistories = c.pointHistories?.map { h -> h.copy(relatedReservationId = h.relatedReservationId?.let(::rid)) })
            },
            reservations = s.reservations.map(::r),
            history = s.history.map { h -> h.copy(reservationId = rid(h.reservationId), before = r(h.before), after = r(h.after)) },
        )
        return out
    }

    // ---- 바탕 ----

    private fun set(s: LocalDbSnapshot) {
        _snapshot.value = s
        runCatching { cacheFile.writeText(json.encodeToString(LocalDbSnapshot.serializer(), s)) }
    }

    private fun loadCache(): LocalDbSnapshot? = runCatching {
        json.decodeFromString(LocalDbSnapshot.serializer(), cacheFile.readText())
    }.getOrNull()

    private fun emptyAccount() = emptyLocalDbSnapshot().copy(onboarded = true)

    private fun report(e: Throwable) {
        _errors.trySend((e as? ApiError)?.message ?: "저장하지 못했습니다. 다시 시도해주세요.")
    }

    private suspend fun <T> get(path: String, serializer: KSerializer<T>): T = json.decodeFromString(serializer, call(path, "GET", null))

    private suspend fun <T> send(path: String, method: String, body: T, serializer: KSerializer<T>) {
        call(path, method, json.encodeToString(serializer, body))
    }

    @Serializable private data class ServicesBody(val services: List<ServiceItem> = emptyList(), val categoryBaseColors: Map<String, String> = emptyMap())
    @Serializable private data class AssigneesBody(val assignees: List<Assignee> = emptyList())
    @Serializable private data class CustomersBody(val customers: List<Customer> = emptyList())
    @Serializable private data class ReservationsBody(val reservations: List<Reservation> = emptyList(), val history: List<ReservationHistoryEntry> = emptyList())
    @Serializable private data class StoreBody(
        val businessHours: StoreBusinessHours = StoreBusinessHours(),
        val closedDates: List<String> = emptyList(),
        val closedWeekdays: List<Int> = emptyList(),
        val pointSettings: PointSettings = PointSettings(),
        val storeName: String? = null,
        val shopType: String? = null,
        val usePointSystem: Boolean? = null,
        val useMembershipSystem: Boolean? = null,
        val useCouponSystem: Boolean? = null,
        val useOnlineBooking: Boolean? = null,
        val messageTemplates: Map<String, String>? = null,
    )
    @Serializable private data class StorePatch(
        val storeName: String? = null,
        val shopType: String? = null,
        val usePointSystem: Boolean? = null,
        val messageTemplates: Map<String, String>? = null,
    )
    @Serializable private data class IdBody(val id: Int)
    @Serializable private data class CustomerBody(val customer: Customer)
    @Serializable private data class CreatedCustomer(val id: Int)
    @Serializable private data class ReservationBody(val reservation: Reservation)
    @Serializable private data class Update(val prev: Reservation, val updated: Reservation)
    @Serializable private data class Updates(val updates: List<Update>)
    @Serializable private data class StatusBody(val id: Int, val status: String)
    @Serializable private data class PointRefund(val customerId: Int, val balance: Int, val history: PointHistoryEntry)
    @Serializable private data class PatchResult(val pointRefund: PointRefund? = null)

    companion object {
        const val CACHE_FILE = "account-db.json"

        @Volatile private var instance: ServerStore? = null

        fun forApp(context: Context): ServerStore = instance ?: synchronized(this) {
            instance ?: run {
                val app = context.applicationContext
                val api = SessionStore.forApp(app).api
                ServerStore(api::send, File(app.filesDir, CACHE_FILE)).also { instance = it }
            }
        }
    }
}
