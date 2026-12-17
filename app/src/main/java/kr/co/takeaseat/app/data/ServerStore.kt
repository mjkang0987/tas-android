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
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kr.co.takeaseat.app.domain.NoticeAlerts
import kr.co.takeaseat.app.domain.noticeAlertsOf
import kr.co.takeaseat.app.domain.parseNoticeAlerts
import kr.co.takeaseat.app.domain.withNoticeAlerts
import kr.co.takeaseat.app.domain.Assignee
import kr.co.takeaseat.app.domain.BookingRequest
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.GmailStatus
import kr.co.takeaseat.app.domain.NAVER_SYNC_FAILED
import kr.co.takeaseat.app.domain.NaverSyncOutcome
import kr.co.takeaseat.app.domain.NaverSyncResult
import kr.co.takeaseat.app.domain.naverSyncOutcome
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.MessageKind
import kr.co.takeaseat.app.domain.NoticeSentEntry
import kr.co.takeaseat.app.domain.withReservationNotice
import kr.co.takeaseat.app.domain.PointHistoryEntry
import kr.co.takeaseat.app.domain.PointSettings
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.ReservationHistoryEntry
import kr.co.takeaseat.app.domain.ReservationStatus
import kr.co.takeaseat.app.domain.ServiceItem
import kr.co.takeaseat.app.domain.StoreBusinessHours
import kr.co.takeaseat.app.domain.StoreSettings
import kr.co.takeaseat.app.domain.CustomerAggregate
import kr.co.takeaseat.app.domain.RevenueFilterMode
import kr.co.takeaseat.app.domain.YearMonthSummary
import kr.co.takeaseat.app.domain.emptyLocalDbSnapshot
import kr.co.takeaseat.app.domain.monthOf
import kr.co.takeaseat.app.domain.monthRunQuery
import kr.co.takeaseat.app.domain.monthRuns
import kr.co.takeaseat.app.domain.monthsToLoad
import kr.co.takeaseat.app.domain.replaceMonths
import kr.co.takeaseat.app.domain.toDateKey
import kr.co.takeaseat.app.domain.updateService
import java.time.LocalDate

/**
 * 계정 매장 데이터 — 웹 calendarStore 의 로그인 경로. 화면 변경을 바로 보이고(낙관적) 바뀌기 전·뒤를 비교해 서버 API 로 보낸다.
 * 서버는 적립금·이력을 다시 계산하지 않고 받은 값을 저장한다(웹 클라이언트가 계산) — 그 계산은 게스트 변환 함수가 이미 웹과 같다.
 * 보내기는 한 줄로 차례대로. 실패하면 서버에서 다시 받아 덮고 [errors] 로 알린다(웹은 되돌리고 토스트).
 * 마지막 스냅샷은 [cacheFile] 에 둬 다음 실행 첫 화면과 예약 알림(화면 밖)에 쓴다.
 * 예약은 받은 달만 든다(웹 '달 단위 불러오기', tas #355) — 보이는 달 ±1 + 오늘 달 + 예약 알림 7일 창. 이력은 상세를 열 때 따로 받는다.
 */
class ServerStore(
    private val transport: suspend (path: String, method: String, body: String?) -> String,
    private val cacheFile: File,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    confirmed: LocalDbSnapshot? = null, // 테스트용 — 서버에서 이미 받은 상태로 시작
    loadedMonths: Set<String> = emptySet(), // 테스트용 — confirmed 가 이미 든 달
    private val today: () -> LocalDate = LocalDate::now,
) : TasStore {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val json = GuestStore.json // 웹 JSON.stringify 모양(없는 선택 값은 키 없음)
    private val cacheWriter = BackgroundWriter<LocalDbSnapshot>({ s -> runCatching { cacheFile.writeText(json.encodeToString(LocalDbSnapshot.serializer(), s)) } })

    /** 서버가 가진 것으로 확인된 스냅샷. 이 프로세스에서 아직 못 받았으면 null — 그동안은 보내지 않는다(옛 캐시로 서버를 덮지 않게). */
    private var base: LocalDbSnapshot? = confirmed

    /** 아직 서버에 못 보낸 화면 변경 — 서버 데이터를 다시 받으면 그 위에 다시 적용한다(웹의 낙관적 변경과 같은 결과). */
    private val ops = mutableListOf<(LocalDbSnapshot) -> LocalDbSnapshot>()

    /** 새 예약을 넣는 변경 → 서버가 받은 뒤 부를 곳([addReservation]). 보내면(성공·실패) 뺀다. */
    private val onCreated = HashMap<(LocalDbSnapshot) -> LocalDbSnapshot, (Int) -> Unit>()

    /**
     * 저장된 새 예약 (임시 번호 → 서버 번호), 저장된 차례대로. 보냄 표시가 저장 전에 연 예약을 가리킬 때 쓴다(웹 serverReservationId).
     * 임시 번호는 저장된 뒤 다음 새 예약이 다시 받으니 맵이 아니라 차례로 — 누른 뒤 처음 저장된 그 번호가 누른 예약이다.
     */
    private val savedLog = mutableListOf<Pair<Int, Int>>()

    private val _snapshot = MutableStateFlow(confirmed ?: loadCache() ?: emptyAccount())
    override val snapshot: StateFlow<LocalDbSnapshot> = _snapshot.asStateFlow()

    /** 캐시가 있거나 서버에서 받았으면 true — 처음 로그인한 직후 빈 매장을 진짜처럼 보이지 않게. */
    private val _ready = MutableStateFlow(confirmed != null || cacheFile.exists())
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** 캐시도 없이 처음 받기가 실패했을 때 문구 — 로그인 화면이 띄운다. */
    private val _firstLoadError = MutableStateFlow<String?>(null)
    val firstLoadError: StateFlow<String?> = _firstLoadError.asStateFlow()

    /** 온라인 예약 요청(신청·변경·취소) — 웹 useBookingRequests. 온라인 예약을 켠 매장만, 받을 때마다 같이 받는다. */
    private val _requests = MutableStateFlow<List<BookingRequest>>(emptyList())
    val requests: StateFlow<List<BookingRequest>> = _requests.asStateFlow()

    /** 매장이 네이버 예약 메일(Gmail)을 연동했는지. 웹 fetchGmailStatus. 오너만 부를 수 있어 [loadNaverStatus] 로 한 번 받는다. */
    private val _naverConnected = MutableStateFlow(false)
    val naverConnected: StateFlow<Boolean> = _naverConnected.asStateFlow()
    private var naverStatusAsked = false

    private val _errors = Channel<String>(Channel.BUFFERED) // 화면이 받기 전에 난 실패도 남는다
    override val errors: Flow<String> = _errors.receiveAsFlow()

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val lock = Mutex() // 보내기와 다시 받기가 겹치지 않게
    private var epoch = 0 // 로그아웃마다 +1 — 그 전에 시작한 보내기·받기는 결과를 버린다
    private var loadedAt = 0L

    private class Abandoned : Exception()

    override val partial: Boolean get() = true

    /** 받은 달("YYYY-MM") — 스냅샷 예약은 이 달들만 맞다. 화면이 서버에서 따로 받은 목록을 덮을 때 쓴다(overlayLoaded). */
    private val _loadedMonths = MutableStateFlow(loadedMonths)
    val loadedMonths: StateFlow<Set<String>> = _loadedMonths.asStateFlow()

    /** 화면이 보는 달 — 캘린더가 [showMonths] 로 알린다. 재조회는 이 달들(±1 등)만 다시 받는다. */
    private var visible: List<String> = listOf(monthOf(today().toDateKey()))

    /**
     * 서버 데이터가 바뀐 차례 — 다시 받기(재조회)와 쓰기가 서버에 들어갈 때마다 +1. 달 받기는 세지 않는다.
     * 고객별·매출 같은 서버 조회가 이 값이 바뀌면 다시 받는다(웹 reservationEditSeq).
     */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    init {
        scope.launch {
            for (unit in wake) lock.withLock { runCatching { drain() } }
        }
    }

    override fun update(transform: (LocalDbSnapshot) -> LocalDbSnapshot) {
        val next = transform(_snapshot.value)
        if (next == _snapshot.value) return
        ops += transform
        set(next)
        wake.trySend(Unit)
    }

    override fun addReservation(transform: (LocalDbSnapshot) -> LocalDbSnapshot, onSaved: (Int) -> Unit) {
        // 아직 서버에서 못 받았으면(오프라인 시작) 언제 보낼지 모른다 — 웹은 그 자리 POST 가 실패해 권하지 않는다
        if (base != null) onCreated[transform] = onSaved
        update(transform)
        if (transform !in ops) onCreated.remove(transform) // 바뀐 게 없어 보내지 않는다
    }

    /** 서버에서 다시 받는다 — 로그인·앱으로 돌아올 때. 방금 받았으면 건너뛴다(로그인 직후 화면과 onResume 이 같이 부른다). [force]: 게스트 이관 직후처럼 꼭 다시. */
    fun refresh(force: Boolean = false) {
        if (!force && System.currentTimeMillis() - loadedAt < 5_000) return
        loadedAt = System.currentTimeMillis()
        val at = epoch
        scope.launch {
            lock.withLock {
                runCatching { load() }.onFailure { e ->
                    if (e is Abandoned || e is ApiError.Unauthorized || at != epoch) return@withLock // 401 은 세션이 로그인 화면으로
                    loadedAt = 0
                    if (_ready.value) report(e) else _firstLoadError.value = message(e)
                }
                if (ops.isNotEmpty()) drain() // 받는 동안 생긴 변경을 새 데이터 위에서 보낸다
            }
        }
    }

    /**
     * 스냅샷에 없는 계정 전용 화면(회원권·쿠폰·공지 등)이 서버를 바로 부른다. 화면이 닫혀도 보낸 요청은 끝까지 간다(매장 범위).
     * 기다리는 사이 로그아웃하면 CancellationException — 지난 계정 결과를 화면에 쓰지 않게. 실패는 [ApiError].
     */
    suspend fun request(path: String, method: String, body: String? = null): String =
        scope.async {
            try { call(path, method, body) } catch (_: Abandoned) { throw CancellationException("로그아웃") }
        }.await()

    /**
     * 보냄 표시는 예약 수정이 아니라 따로 보낸다(웹과 같은 API). 보내기 잠금 안에서 — 서버 확인 상태(base)와 화면에 응답값을 같이 넣는다.
     * 서버가 종류 하나만 바꾸고 남은 기록 전체를 돌려주니, 다른 직원·기기의 기록도 같이 들어온다.
     */
    override suspend fun setNoticeSent(reservationId: Int, kind: MessageKind, via: String?): Boolean = scope.async {
        val at = epoch
        val from = savedLog.size // 누른 때 — 그 뒤 처음 저장된 같은 임시 번호가 누른 예약이다
        fun savedId() = savedLog.drop(from).firstOrNull { it.first == reservationId }?.second
        try {
            lock.withLock {
                if (at != epoch) throw Abandoned() // 기다리는 사이 로그아웃 — 다른 계정으로 보내지 않는다
                // 아직 서버에 못 보낸 새 예약이면 먼저 보내 서버 번호를 받는다(못 받으면 실패로 알린다)
                if (reservationId < 0 && savedId() == null) {
                    drain()
                    if (at != epoch) throw Abandoned()
                }
                val id = if (reservationId < 0) savedId() ?: error("새 예약이 아직 저장되지 않았다") else reservationId
                val body = json.encodeToString(NoticeBody.serializer(), NoticeBody(id, kind.key, via))
                val noticeSent = json.decodeFromString(NoticeResult.serializer(), call("api/reservations/notice", if (via != null) "POST" else "DELETE", body)).noticeSent
                base = base?.let { withReservationNotice(it, id, noticeSent) }
                set(withReservationNotice(_snapshot.value, id, noticeSent))
            }
            true
        } catch (_: Abandoned) {
            false // 로그아웃 — 지난 계정 일이라 알리지 않는다
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _errors.trySend("보냄 표시를 저장하지 못했어요. 다시 시도해 주세요.")
            false
        }
    }.await()

    /** 로그아웃 — 계정 데이터를 기기에 남기지 않는다. 보내는 중이던 것도 결과를 버린다. */
    fun clear() {
        epoch++
        base = null
        ops.clear()
        onCreated.clear()
        savedLog.clear()
        cacheWriter.discardThen { cacheFile.delete() }
        _snapshot.value = emptyAccount()
        _ready.value = false
        _firstLoadError.value = null
        _requests.value = emptyList()
        _naverConnected.value = false
        _naverSyncing.value = false
        naverStatusAsked = false
        loadedAt = 0
        _loadedMonths.value = emptySet()
        visible = listOf(monthOf(today().toDateKey()))
        _version.value++ // 화면이 들고 있던 서버 조회를 버리게
        while (_errors.tryReceive().isSuccess) Unit // 지난 계정의 실패 문구를 다음 로그인에 띄우지 않게
        while (_notices.tryReceive().isSuccess) Unit
    }

    // ---- 고객 병합(웹 자동 추천·고객 수정의 '같은 고객인가요?') ----

    /** 병합 중 — 버튼을 막는다. 매장 쪽에 둬 화면을 다시 만들어도(회전) 두 번 보내지 않는다. */
    private val _merging = MutableStateFlow(false)
    val merging: StateFlow<Boolean> = _merging.asStateFlow()

    /** 성공 알림 — 화면이 토스트로 띄운다(실패는 [errors]). 화면이 다시 만들어져도 남는다. */
    private val _notices = Channel<String>(Channel.BUFFERED)
    val notices: Flow<String> = _notices.receiveAsFlow()

    /**
     * 웹 `/api/customers/merge` — [sourceIds] 고객을 [targetId] 로 합친다(예약·적립금이 옮겨지고 source 는 지워진다).
     * 매장 범위에서 끝까지 가고 결과는 [notices]('병합 완료')·[errors](웹과 같은 실패 문구)로. 이미 병합 중이면 무시한다.
     * 아직 못 보낸 변경을 먼저 보낸다 — 사라질 고객 앞으로 쌓인 변경이 병합 뒤 거부돼 버려지지 않게.
     */
    fun mergeCustomers(sourceIds: List<Int>, targetId: Int) {
        if (_merging.value) return
        _merging.value = true
        val at = epoch
        scope.launch {
            try {
                lock.withLock {
                    if (ops.isNotEmpty()) drain()
                    if (at != epoch) return@launch
                    try {
                        call("api/customers/merge", "POST", json.encodeToString(MergeBody.serializer(), MergeBody(sourceIds, targetId)))
                    } catch (e: Abandoned) {
                        return@launch
                    } catch (e: Exception) {
                        _errors.trySend(mergeFailure(e))
                        return@launch
                    }
                    // 다시 받기가 실패해도 지워진 고객이 화면·보낼 기준에 남지 않게 — 그 고객 예약은 남는 고객으로
                    runCatching { load(); loadedAt = System.currentTimeMillis() }.onFailure {
                        if (it is Abandoned || at != epoch) return@launch // 로그아웃 — 지운 캐시를 다시 쓰지 않는다
                        loadedAt = 0
                        base = base?.let { b -> mergeLocally(b, sourceIds, targetId) }
                        set(mergeLocally(_snapshot.value, sourceIds, targetId))
                    }
                    if (ops.isNotEmpty()) drain()
                    _notices.trySend("병합 완료")
                }
            } finally {
                _merging.value = false
            }
        }
    }

    private fun mergeFailure(e: Exception) = when (e) {
        is ApiError.Transport -> "병합 중 네트워크 오류가 발생했습니다."
        is ApiError.Server -> e.serverMessage?.let { "병합 실패: $it" } ?: "병합 실패 (오류 ${e.status})"
        is ApiError.Forbidden -> "병합 실패 (오류 403)"
        is ApiError.NotFound -> "병합 실패 (오류 404)" // shortcut: 404 본문(서버 문구)은 ApiClient 가 버린다 — 필요하면 NotFound 에 본문을 싣는다
        else -> "병합 실패"
    }

    private fun mergeLocally(s: LocalDbSnapshot, sourceIds: List<Int>, targetId: Int) = s.copy(
        customers = s.customers.filterNot { it.id in sourceIds },
        reservations = s.reservations.map { if (it.customerId in sourceIds) it.copy(customerId = targetId) else it },
    )

    /** 웹 `/api/customer-merge-skip` GET — 건너뛴 쌍 "마스킹-후보". 못 받으면 null(웹: 그때는 추천을 띄우지 않는다). */
    suspend fun mergeSkips(): Set<String>? = try {
        get("api/customer-merge-skip", SkipsBody.serializer()).skips.map { "${it.maskedId}-${it.candidateId}" }.toSet()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** 건너뛰기 = 매장이 "다른 사람"이라고 판단한 것 — 서버에 남긴다. 성공 여부를 돌려준다. */
    suspend fun skipMerge(maskedId: Int, candidateId: Int): Boolean = try {
        call("api/customer-merge-skip", "POST", json.encodeToString(Skip.serializer(), Skip(maskedId, candidateId))); true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    // ---- 보내기 ----

    // 쌓인 변경을 한 번에: 서버 상태(base)와 그 위에 변경을 적용한 것의 차이를 보낸다
    private suspend fun drain() {
        while (ops.isNotEmpty()) {
            val confirmed = base ?: return // 아직 서버에서 못 받았다 — 받으면 refresh 가 이어서 부른다
            val sending = upToDeletion(confirmed, ops.toList())
            // 새 예약을 넣은 변경은 그 화면 번호를 적어 둔다 — 서버 번호(saved)로 바꿔 알린다
            val created = HashMap<Int, (Int) -> Unit>()
            val target = sending.fold(confirmed) { s, op ->
                op(s).also { n ->
                    onCreated.remove(op)?.let { cb ->
                        val ids = s.reservations.mapTo(HashSet()) { it.id }
                        n.reservations.firstOrNull { it.id !in ids }?.let { created[it.id] = cb }
                    }
                }
            }
            val saved = HashMap<Int, Int>()
            val result = runCatching { push(confirmed, target, saved) }
            if (result.exceptionOrNull() is Abandoned) return
            saved.forEach { (local, id) -> if (local < 0) savedLog += local to id } // POST 가 성공한 것만(뒤 단계가 실패해도 서버엔 있다)
            ops.subList(0, minOf(sending.size, ops.size)).clear() // 보냈거나 실패한 것 — 실패는 웹처럼 버린다(되돌림)
            var reloaded = false
            result.onSuccess { base = it; _version.value++; remapPending(saved) }.onFailure { e ->
                report(e)
                reloaded = runCatching { load() }.isSuccess // 서버 데이터로 다시 맞춘다. 오프라인이면 마지막 확인 상태로(= 실패한 변경 되돌림)
            }
            set(ops.fold(base ?: confirmed) { s, op -> op(s) })
            // 웹처럼 POST 가 성공한 예약만 — 뒤 단계가 실패해도 서버엔 들어갔다(다시 받은 스냅샷에 있다).
            // 다시 받기도 실패하면 그 번호는 화면에 없고, 남은 새 예약이 같은 번호를 받았을 수 있어 권하지 않는다
            if (result.isSuccess || reloaded) created.forEach { (local, cb) -> saved[local]?.let(cb) }
        }
    }

    /**
     * 남은 변경은 새 예약을 임시 번호(음수)로 가리킨다 — 서버 번호로 바뀐 바탕에서도 닿게, 번호를 임시로 되돌려 적용한 뒤 다시 서버 번호로.
     * (저장 응답을 기다리는 사이 그 예약을 고치거나 취소한 것이 소리 없이 버려지지 않게)
     */
    private fun remapPending(saved: Map<Int, Int>) {
        val moved = saved.filter { (local, id) -> local < 0 && local != id }.entries
        if (moved.isEmpty() || ops.isEmpty()) return
        ops.replaceAll { op ->
            val wrapped: (LocalDbSnapshot) -> LocalDbSnapshot = { s ->
                // 되돌린 번호만 다시 — 그 예약이 이미 지워졌으면 같은 임시 번호를 받은 다른 새 예약을 서버 번호로 바꾸지 않는다
                val present = moved.filter { (_, id) -> s.reservations.any { it.id == id } }
                val back = present.fold(s) { a, (local, id) -> renameReservation(a, id, local) }
                present.fold(op(back)) { a, (local, id) -> renameReservation(a, local, id) }
            }
            onCreated.remove(op)?.let { onCreated[wrapped] = it }
            wrapped
        }
    }

    /**
     * 예약을 지운 변경까지만 한 번에 보낸다. 새 예약 번호는 화면의 가장 큰 번호 + 1 이라, 지운 번호를 같은 묶음의 새 예약이 다시 받으면
     * 비교로는 '바뀐 예약'으로 보여 지운 예약을 새 내용으로 덮어쓴다(DELETE·환급 없이). 끊어 보내면 새 예약은 POST 로 간다.
     */
    private fun upToDeletion(start: LocalDbSnapshot, all: List<(LocalDbSnapshot) -> LocalDbSnapshot>): List<(LocalDbSnapshot) -> LocalDbSnapshot> {
        var s = start
        all.forEachIndexed { i, op ->
            val next = op(s)
            if (s.reservations.any { r -> next.reservations.none { it.id == r.id } }) return all.take(i + 1)
            s = next
        }
        return all
    }

    // ---- 읽기 ----

    private suspend fun load() {
        val services = get("api/services", ServicesBody.serializer())
        val assignees = get("api/assignees", AssigneesBody.serializer())
        val store = get("api/store", StoreBody.serializer())
        // 받은 달을 비우고 보이는 달(±1·오늘·알림 창)만 — 무파라미터 전체 조회는 쓰지 않는다(서버가 곧 없앤다)
        // 아직 못 보낸 변경이 건드린 예약의 달도 — 빠지면 그 변경이 기댈 예약이 없어 소리 없이 버려진다
        val months = (monthsToLoad(visible, today()) + pendingMonths()).distinct().sorted()
        val reservations = monthRuns(months).flatMap { get("api/reservations?${monthRunQuery(it)}", ReservationsBody.serializer()).reservations }
        val customers = get("api/customers", CustomersBody.serializer())
        val server = LocalDbSnapshot(
            customers = customers.customers,
            reservations = reservations,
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
            noticeAlerts = withNoticeAlerts(LocalDbSnapshot(), parseNoticeAlerts(store.noticeAlerts)).noticeAlerts,
        )
        base = server
        _loadedMonths.value = months.toSet()
        set(ops.fold(server) { s, op -> op(s) }) // 받는 동안 생긴 변경은 새 데이터 위에 다시
        _version.value++
        _ready.value = true
        _firstLoadError.value = null
        _requests.value = if (store.useOnlineBooking == true) loadRequests() else emptyList()
    }

    // 요청 목록은 곁가지 — 못 받아도 매장 데이터 받기는 성공으로 둔다(웹도 실패하면 빈 목록)
    private suspend fun loadRequests(): List<BookingRequest> = try {
        get("api/book-requests", RequestsBody.serializer()).requests
    } catch (e: Abandoned) {
        throw e
    } catch (e: Exception) {
        _requests.value
    }

    /** 알림 종을 열 때 — 웹도 열 때마다 요청을 새로 받는다(앱을 켜 둔 사이 들어온 요청). */
    fun refreshRequests() {
        if (_snapshot.value.useOnlineBooking != true) return
        scope.launch { runCatching { _requests.value = loadRequests() } }
    }

    /**
     * 웹 book-requests POST — 요청 확정·거절. 요청 목록은 [id], 예약 상세는 [legacyId](예약 번호)로 가리킨다.
     * 서버가 예약 상태를 바꾸니 성공하면 다시 받아 화면을 맞춘다. 실패하면 문구를 돌려준다(부르는 쪽이 띄운다).
     * 매장 범위에서 돌린다 — 창을 닫아 부른 쪽이 끝나도 보낸 결정과 다시 받기는 끝까지 간다(취소를 실패로 띄우지 않게).
     * 로그아웃으로 버려지면 취소(CancellationException)로 끝난다.
     */
    suspend fun decideBooking(id: String?, legacyId: Int?, decision: String, reason: String?): String? = scope.async {
        val body = json.encodeToString(DecideBody.serializer(), DecideBody(id, legacyId, decision, reason?.trim()?.takeIf { it.isNotEmpty() }))
        val at = epoch
        try {
            call("api/book-requests", "POST", body)
        } catch (e: Abandoned) {
            throw CancellationException("로그아웃")
        } catch (e: Exception) {
            return@async "처리에 실패했습니다. 잠시 후 다시 시도해 주세요." // 웹 문구
        }
        // 다시 받기가 실패해도 처리한 요청을 또 누르지 않게 먼저 뺀다(누르면 409)
        _requests.value = _requests.value.filterNot { (id != null && it.id == id) || (legacyId != null && it.legacyId == legacyId) }
        lock.withLock {
            if (at != epoch) throw CancellationException("로그아웃")
            runCatching { load() }
            loadedAt = System.currentTimeMillis()
            if (ops.isNotEmpty()) drain()
        }
        null
    }.await()

    /** 캘린더에 들어올 때(오너만). 한 번 받으면 로그아웃까지 다시 묻지 않는다. 못 받으면 다음에 들어올 때 다시. */
    fun loadNaverStatus() {
        if (naverStatusAsked) return
        naverStatusAsked = true
        val at = epoch
        scope.launch {
            try {
                _naverConnected.value = get("api/gmail/status", GmailStatus.serializer()).connected
            } catch (_: Abandoned) {
            } catch (_: Exception) {
                if (at == epoch) naverStatusAsked = false // 지난 계정의 실패가 새 계정 상태를 건드리지 않게
            }
        }
    }

    /** 동기화 중. 매장 쪽에 둬 화면을 다시 만들어도(회전·탭 이동) 두 번 보내지 않는다(서버는 겹쳐 돌면 번호가 부딪친다). */
    private val _naverSyncing = MutableStateFlow(false)
    val naverSyncing: StateFlow<Boolean> = _naverSyncing.asStateFlow()

    /**
     * 웹 '지금 동기화'(useNaverBookingSync.sync). 서버가 Gmail 의 네이버 예약·취소 메일을 읽어 예약에 넣는다.
     * 바뀐 게 있으면 다시 받은 뒤 결과를 [notices](실패는 [errors])로 알린다. 화면이 다시 만들어져도 토스트가 남는다.
     */
    fun syncNaver() {
        if (_naverSyncing.value) return
        _naverSyncing.value = true
        val at = epoch
        scope.launch {
            try {
                val outcome = try {
                    naverSyncOutcome(ApiClient.json.decodeFromString(NaverSyncResult.serializer(), call("api/naver-booking-sync", "POST", null)))
                } catch (_: Abandoned) {
                    return@launch
                } catch (e: Exception) {
                    NaverSyncOutcome(ApiClient.userMessage(e, NAVER_SYNC_FAILED), error = true)
                }
                if (outcome.disconnected) _naverConnected.value = false
                if (outcome.changed) lock.withLock {
                    if (at != epoch) return@launch
                    // 못 받으면 다음 다시 받기(앱으로 돌아올 때)에 맞춰진다
                    if (runCatching { load() }.isSuccess) loadedAt = System.currentTimeMillis()
                    if (ops.isNotEmpty()) drain()
                }
                if (at != epoch) return@launch
                if (outcome.error) _errors.trySend(outcome.message) else _notices.trySend(outcome.message)
            } finally {
                if (at == epoch) _naverSyncing.value = false
            }
        }
    }

    /** 못 보낸 변경이 바꾼·넣은·지운 예약의 달(기준과 화면을 비교). */
    private fun pendingMonths(): List<String> {
        val confirmed = base ?: return emptyList()
        if (ops.isEmpty()) return emptyList()
        val before = confirmed.reservations.associateBy { it.id }
        val now = _snapshot.value.reservations
        val nowIds = now.mapTo(HashSet()) { it.id }
        return (now.filter { before[it.id] != it } + confirmed.reservations.filter { it.id !in nowIds } +
            now.mapNotNull { r -> before[r.id]?.takeIf { it != r } })
            .map { monthOf(it.date) }.distinct()
    }

    // ---- 달 단위 불러오기(웹 calendarStore ensureMonths·ensureDateMonths·reloadVisibleMonths) ----

    /**
     * 캘린더가 보는 달이 바뀔 때. 안 받은 달(보이는 달 ±1·오늘 달·알림 창)만 받는다 — 받은 달은 다시 안 받는다.
     * 아직 서버에서 못 받았으면 기억만 해 둔다(처음 받기가 이 달들로 받는다). 실패하면 알리고 그 달은 안 받은 채로 — 다음에 보일 때 다시.
     */
    fun showMonths(months: List<String>) {
        if (months.isEmpty() || months == visible) return
        visible = months
        val at = epoch
        scope.launch {
            lock.withLock {
                runCatching { loadMonths(monthsToLoad(months, today())) }.onFailure { if (it !is Abandoned && at == epoch) report(it) }
            }
        }
    }

    override suspend fun ensureDates(dates: List<String>): Boolean = scope.async {
        val months = dates.map(::monthOf).distinct()
        try {
            lock.withLock { loadMonths(months) }
        } catch (_: Abandoned) {
            throw CancellationException("로그아웃")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@async false
        }
        months.all { it in _loadedMonths.value }
    }.await()

    // 잠금 안에서 — 보내기와 겹치지 않게(웹: 저장이 끝난 뒤 받는다). 받은 묶음마다 기준을 갈아끼우고 못 보낸 변경을 그 위에 다시.
    private suspend fun loadMonths(months: Collection<String>) {
        if (base == null) return // 처음 받기 전 — refresh 가 보이는 달로 받는다
        for (run in monthRuns(months.filterNot { it in _loadedMonths.value })) {
            val rows = get("api/reservations?${monthRunQuery(run)}", ReservationsBody.serializer()).reservations
            val confirmed = base ?: return
            base = confirmed.copy(reservations = replaceMonths(confirmed.reservations, run.toSet(), rows))
            _loadedMonths.value = _loadedMonths.value + run
            set(ops.fold(base!!) { s, op -> op(s) })
        }
    }

    /**
     * 예약 하나가 스냅샷에 있게 한다 — 알림·적립금 이력·요청에서 받은 달 밖 예약을 열 때. `?id=` 로 날짜를 알아 그 달을 받는다.
     * 서버에 없으면(지워짐) false. 못 받으면 알리고 false.
     */
    suspend fun findReservation(id: Int): Boolean {
        if (_snapshot.value.reservations.any { it.id == id }) return true
        if (id <= 0) return false // 임시 번호 — 서버엔 없다(저장되며 번호가 바뀌었거나 실패해 사라짐)
        val found = try {
            request("api/reservations?id=$id", "GET").let { json.decodeFromString(OneReservationBody.serializer(), it).reservation }
        } catch (_: ApiError.NotFound) {
            return false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            report(e)
            return false
        }
        if (!ensureDates(listOf(found.date))) return false
        // 그 달을 이미 받았는데 없다 — 받은 뒤 다른 기기·온라인 예약·네이버 동기화가 넣은 것. 기준에 바로 넣는다
        if (_snapshot.value.reservations.none { it.id == id }) scope.async {
            lock.withLock {
                val confirmed = base ?: return@withLock
                if (confirmed.reservations.none { it.id == id } && monthOf(found.date) in _loadedMonths.value) {
                    base = confirmed.copy(reservations = confirmed.reservations + found)
                    set(ops.fold(base!!) { s, op -> op(s) })
                }
            }
        }.await()
        return _snapshot.value.reservations.any { it.id == id }
    }

    /** 예약 상세의 변경 이력 — 열 때 그 예약 것만(웹 useReservationLookup). 못 받으면 예외. */
    suspend fun reservationHistory(id: Int): List<ReservationHistoryEntry> =
        json.decodeFromString(OneReservationBody.serializer(), request("api/reservations?id=$id", "GET")).history

    /** `GET /api/reservations?<query>` — 고객별(`customerId=`)·기간(`from=&to=`) 조회. 화면 안에서만 든다(스냅샷에 섞지 않는다). */
    suspend fun reservationList(query: String): List<Reservation> =
        json.decodeFromString(ReservationsBody.serializer(), request("api/reservations?$query", "GET")).reservations

    /** 연 보기 달별 건수·매출(12칸). [assigneeId] 0 = 미지정. */
    suspend fun yearSummary(year: Int, assigneeId: Int?): List<YearMonthSummary> =
        json.decodeFromString(YearBody.serializer(), request("api/reservations/summary?year=$year${assigneeId?.let { "&assigneeId=$it" } ?: ""}", "GET")).months

    /** 매출 신규/재방문 — 기간에 예약이 있는 고객의 기간 전 마지막 매출 대상 방문일. */
    suspend fun priorVisits(from: String, to: String, mode: RevenueFilterMode, assigneeId: Int?): Map<Int, String> {
        val m = if (mode == RevenueFilterMode.Completed) "completed" else "booked"
        val path = "api/reservations/summary?priorVisitsBefore=$from&to=$to&mode=$m${assigneeId?.let { "&assigneeId=$it" } ?: ""}"
        return json.decodeFromString(PriorBody.serializer(), request(path, "GET")).priorVisits.mapKeys { it.key.toInt() }
    }

    /** 담당자 삭제 확인창의 예약 수(상태 무관 전 기간). */
    suspend fun assigneeReservationCount(id: Int): Int =
        json.decodeFromString(CountBody.serializer(), request("api/reservations/summary?assigneeReservationCount=$id", "GET")).count

    /** 고객 목록 건수·최근 시술(고객 번호 → 집계). */
    suspend fun customerSummaries(): Map<Int, CustomerAggregate> =
        json.decodeFromString(CustomerSummaryBody.serializer(), request("api/customers/summary", "GET")).customers.associateBy { it.customerId }

    /**
     * 웹 updateService 서버 모드 — 서비스를 바꾸고, 오늘 이후 진행·미결제 예약 반영은 받은 달이 아니라 `from=오늘` 로 받아
     * 같은 함수로 계산해 일괄 PUT 한 번. 못 보낸 변경(서비스 PUT 포함)을 먼저 보낸 뒤. 반영한 건수로 [onDone].
     */
    fun updateServiceEverywhere(originalName: String, updated: ServiceItem, onDone: (Int) -> Unit) {
        val prevCatalog = _snapshot.value.services
        update { s -> s.copy(services = s.services.map { if (it.name == originalName) updated else it }) }
        val at = epoch
        scope.launch {
            lock.withLock {
                if (ops.isNotEmpty()) drain()
                if (at != epoch) return@launch
                // 서비스 저장이 실패했으면(drain 이 알리고 되돌렸다) 예약에 퍼뜨리지 않는다 — 카탈로그에 없는 이름이 남는다
                if (base?.services?.contains(updated) != true) { onDone(0); return@launch }
                try {
                    val todayKey = today().toDateKey()
                    val rows = get("api/reservations?from=$todayKey", ReservationsBody.serializer()).reservations
                    val after = updateService(emptyLocalDbSnapshot().copy(services = prevCatalog, reservations = rows), originalName, updated, todayKey).snapshot.reservations
                    val changed = rows.zip(after).filter { (a, b) -> a != b }
                    if (changed.isNotEmpty()) {
                        send("api/reservations", "PUT", Updates(changed.map { (a, b) -> Update(a, b) }), Updates.serializer())
                        val byId = changed.associate { (_, b) -> b.id to b }
                        base = base?.let { b -> b.copy(reservations = b.reservations.map { byId[it.id] ?: it }) }
                        base?.let { b -> set(ops.fold(b) { s, op -> op(s) }) }
                        _version.value++
                    }
                    onDone(changed.size)
                } catch (_: Abandoned) {
                } catch (_: Exception) {
                    _errors.trySend("서비스 변경을 예약에 반영하지 못했습니다. 새로고침 후 다시 확인해 주세요.") // 웹 문구
                    onDone(0)
                }
            }
        }
    }

    // ---- 비교: 서버 상태(prev)와 화면 상태(next) → 웹이 동작마다 부르는 API. 서버 번호로 고친 next 를 돌려준다 ----

    /** [saved]: 새 예약의 [next0] 번호 → 서버가 준 번호(POST 성공한 것만). */
    internal suspend fun push(prev: LocalDbSnapshot, next0: LocalDbSnapshot, saved: MutableMap<Int, Int>? = null): LocalDbSnapshot {
        var next = next0

        if (next.services != prev.services || next.categoryBaseColors != prev.categoryBaseColors) {
            send("api/services", "PUT", ServicesBody(next.services, next.categoryBaseColors), ServicesBody.serializer())
        }

        val removedAssignees = prev.assignees.map { it.id }.toSet() - next.assignees.map { it.id }.toSet()
        removedAssignees.forEach { send("api/assignees", "DELETE", IdBody(it), IdBody.serializer()) }
        if (next.assignees.toSet() != prev.assignees.filterNot { it.id in removedAssignees }.toSet()) {
            send("api/assignees", "PUT", AssigneesBody(next.assignees), AssigneesBody.serializer())
        }

        // 첫 방문일은 서버가 예약으로 계산한다(GET /api/customers) — 받은 달만으로 세어 써 넣으면 틀린 값이 남는다

        // 새 고객·예약 — 서버가 다른 번호를 주면 그 번호로. 그 번호를 아직 안 보낸 다른 새 항목이 쓰고 있으면 그것부터 비켜 둔다
        val prevCustomers = prev.customers.associateBy { it.id }
        val newCustomers = next.customers.map { it.id }.filter { it !in prevCustomers }.toMutableList()
        while (newCustomers.isNotEmpty()) {
            val local = newCustomers.removeAt(0)
            val c = next.customers.first { it.id == local }
            val id = call("api/customers", "POST", json.encodeToString(CustomerBody.serializer(), CustomerBody(c)))
                .let { json.decodeFromString(CreatedCustomer.serializer(), it).id }
            if (id == local) continue
            if (id in newCustomers) {
                val free = freeId(next.customers.map { it.id } + prev.customers.map { it.id } + id)
                next = renameCustomer(next, id, free)
                newCustomers[newCustomers.indexOf(id)] = free
            }
            next = renameCustomer(next, local, id)
        }
        val prevReservations = prev.reservations.associateBy { it.id }
        val newReservations = next.reservations.map { it.id }.filter { it !in prevReservations }.toMutableList()
        val origin = HashMap<Int, Int>() // 비켜 둔 새 예약 → next0 번호
        while (newReservations.isNotEmpty()) {
            val local = newReservations.removeAt(0)
            val r = next.reservations.first { it.id == local }
            val id = call("api/reservations", "POST", json.encodeToString(Reservation.serializer(), r))
                .let { json.decodeFromString(ReservationBody.serializer(), it).reservation.id }
            saved?.put(origin[local] ?: local, id)
            if (id == local) continue
            if (id in newReservations) {
                val free = freeId(next.reservations.map { it.id } + prev.reservations.map { it.id } + id)
                next = renameReservation(next, id, free)
                newReservations[newReservations.indexOf(id)] = free
                origin[free] = origin.remove(id) ?: id
            }
            next = renameReservation(next, local, id)
        }

        // 지운 예약 — 웹 DELETE. 서버가 결제에 쓴 적립금을 돌려주고 그 줄을 준다
        val serverWritten = mutableSetOf<String>() // 서버가 이미 적은 이력 줄(취소·삭제 환급)
        val nextIds = next.reservations.map { it.id }.toSet()
        for (gone in prev.reservations.filter { it.id !in nextIds }) {
            val res = call("api/reservations", "DELETE", json.encodeToString(IdBody.serializer(), IdBody(gone.id)))
            json.decodeFromString(PatchResult.serializer(), res).pointRefund?.let { next = withRefund(next, prev, gone.id, it); serverWritten += it.history.id }
        }

        // 보냄 표시는 setNoticeSent 가 따로 보낸다 — 그것만 다르면 예약 PUT(이력·알림)을 보내지 않는다
        val changed = next.reservations.mapNotNull { r -> prevReservations[r.id]?.takeIf { it.copy(noticeSent = null) != r.copy(noticeSent = null) }?.let { it to r } }
            // 담당자 삭제로 미지정된 예약은 서버 DELETE 가 이미 바꿨다
            .filterNot { (a, b) -> a.assigneeId in removedAssignees && a.copy(assigneeId = null) == b }
        if (next.services != prev.services && changed.isNotEmpty() && changed.all { (a, b) -> a.copy(service = b.service, price = b.price, endTime = b.endTime) == b }) {
            // 서비스 이름·가격 바꾸기가 앞으로 예약에 퍼진 것 — 웹처럼 한 번에(이력·알림 없이)
            send("api/reservations", "PUT", Updates(changed.map { (a, b) -> Update(a, b) }), Updates.serializer())
        } else {
            for ((a, b) in changed) {
                if (isStatusChange(a, b)) {
                    val res = call("api/reservations", "PATCH", json.encodeToString(StatusBody.serializer(), StatusBody(b.id, b.status!!)))
                    // 취소 환급은 서버가 적었다 — 앱이 만든 같은 환급 줄(다른 id)을 서버 줄로 바꿔, 아래 고객 저장에 두 번 올라가지 않게
                    json.decodeFromString(PatchResult.serializer(), res).pointRefund?.let { next = withRefund(next, prev, b.id, it); serverWritten += it.history.id }
                } else {
                    send("api/reservations", "PUT", Update(a, b), Update.serializer())
                }
            }
        }

        // 고객 — 이력은 새 줄만(서버는 없는 id 만 넣고 지우지 않는다)
        val customers = next.customers.mapNotNull { c ->
            val before = prevCustomers[c.id] ?: return@mapNotNull c.takeIf { !it.memoTags.isNullOrEmpty() || !it.pointHistories.isNullOrEmpty() }
            if (c == before || c.deleted == true) return@mapNotNull null
            val known = before.pointHistories.orEmpty().map { it.id }.toSet()
            c.copy(pointHistories = c.pointHistories.orEmpty().filterNot { it.id in known || it.id in serverWritten })
        }
        if (customers.isNotEmpty()) send("api/customers", "PUT", CustomersBody(customers), CustomersBody.serializer())

        // shortcut: 값을 비우는(null) 변경은 보내지 않는다 — 지금 화면엔 매장 이름·업종을 비우는 길이 없다. 생기면 키를 명시적으로 보낸다
        val patch = StorePatch(
            storeName = next.storeName.takeIf { it != prev.storeName },
            shopType = next.shopType.takeIf { it != prev.shopType },
            usePointSystem = next.usePointSystem.takeIf { it != prev.usePointSystem },
            useMembershipSystem = next.useMembershipSystem.takeIf { it != prev.useMembershipSystem },
            useCouponSystem = next.useCouponSystem.takeIf { it != prev.useCouponSystem },
            useOnlineBooking = next.useOnlineBooking.takeIf { it != prev.useOnlineBooking },
            messageTemplates = next.messageTemplates.takeIf { it != prev.messageTemplates },
            noticeAlerts = noticeAlertsOf(next).takeIf { it != noticeAlertsOf(prev) }, // 두 칸 통째(서버가 둘 다 요구한다)
        )
        if (patch != StorePatch()) send("api/store", "PATCH", patch, StorePatch.serializer())
        val settings = next.storeSettings.copy(lateAlertMinutes = null)
        if (settings != prev.storeSettings.copy(lateAlertMinutes = null)) {
            send("api/store", "PUT", settings, StoreSettings.serializer())
        }
        return next
    }

    /** 취소·노쇼·되돌리기 — 상태만 바뀐 것(취소는 결제도 비운다). 웹은 PATCH, 서버가 취소 환급을 한다. */
    private fun isStatusChange(a: Reservation, b: Reservation): Boolean {
        val stopped = setOf(ReservationStatus.CANCELLED, ReservationStatus.NOSHOW)
        val restoring = a.status in stopped && (b.status ?: ReservationStatus.ACTIVE) == ReservationStatus.ACTIVE
        if (b.status !in stopped && !restoring) return false
        val strip = { r: Reservation -> r.copy(status = null, paymentEntries = null, paymentCompleted = null, paymentMethod = null, pointEarned = null) }
        return strip(a) == strip(b)
    }

    // 앱이 이번에 만든 환급 줄만 서버 줄로 바꾼다 — 서버에 이미 있던 지난 취소의 환급 줄([prev])은 남긴다
    private fun withRefund(s: LocalDbSnapshot, prev: LocalDbSnapshot, reservationId: Int, refund: PointRefund) = s.copy(customers = s.customers.map { c ->
        if (c.id != refund.customerId) c
        else c.copy(
            points = refund.balance,
            pointHistories = c.pointHistories.orEmpty().filterNot { h ->
                h.type == "payment_adjust" && h.relatedReservationId == reservationId && h.id != refund.history.id &&
                    prev.customers.firstOrNull { it.id == c.id }?.pointHistories.orEmpty().none { it.id == h.id }
            } +
                listOfNotNull(refund.history.takeIf { h -> c.pointHistories.orEmpty().none { it.id == h.id } }),
        )
    })

    // shortcut: 서버가 번호를 바꾸면 그 번호를 들고 열려 있는 상세 창·아직 못 보낸 다음 변경은 옛 번호라 닿지 않는다.
    // 온라인 예약·다른 기기가 같은 틈에 번호를 쓴 드문 경우 — 자주 나면 화면이 번호 대신 바뀌지 않는 키를 들게 한다
    private fun renameCustomer(s: LocalDbSnapshot, from: Int, to: Int) = s.copy(
        customers = s.customers.map { if (it.id == from) it.copy(id = to) else it },
        reservations = s.reservations.map { if (it.customerId == from) it.copy(customerId = to) else it },
        history = s.history.map { h ->
            h.copy(
                before = if (h.before.customerId == from) h.before.copy(customerId = to) else h.before,
                after = if (h.after.customerId == from) h.after.copy(customerId = to) else h.after,
            )
        },
    )

    private fun renameReservation(s: LocalDbSnapshot, from: Int, to: Int): LocalDbSnapshot {
        fun r(x: Reservation) = if (x.id == from) x.copy(id = to) else x
        return s.copy(
            reservations = s.reservations.map(::r),
            history = s.history.map { h -> if (h.reservationId == from) h.copy(reservationId = to, before = r(h.before), after = r(h.after)) else h },
            customers = s.customers.map { c ->
                c.copy(pointHistories = c.pointHistories?.map { h -> if (h.relatedReservationId == from) h.copy(relatedReservationId = to) else h })
            },
        )
    }

    private fun freeId(used: List<Int>) = (used.maxOrNull() ?: 0) + 1

    // ---- 바탕 ----

    private fun set(s: LocalDbSnapshot) {
        _snapshot.value = s
        cacheWriter.post(s)
    }

    /** 밀린 캐시 쓰기를 마칠 때까지 기다린다 — 앱이 뒤로 갈 때(MainActivity.onStop). */
    fun flush() = cacheWriter.flush()

    private fun loadCache(): LocalDbSnapshot? = runCatching {
        json.decodeFromString(LocalDbSnapshot.serializer(), cacheFile.readText())
    }.getOrNull()

    private fun emptyAccount() = emptyLocalDbSnapshot().copy(onboarded = true)

    private fun message(e: Throwable) = (e as? ApiError)?.message ?: "저장하지 못했습니다. 다시 시도해주세요."

    private fun report(e: Throwable) {
        if (e !is ApiError.Unauthorized) _errors.trySend(message(e)) // 401 은 세션이 이유와 함께 로그인 화면으로
    }

    private suspend fun <T> get(path: String, serializer: KSerializer<T>): T = json.decodeFromString(serializer, call(path, "GET", null))

    private suspend fun <T> send(path: String, method: String, body: T, serializer: KSerializer<T>) {
        call(path, method, json.encodeToString(serializer, body))
    }

    // 모든 서버 호출 — 기다리는 사이 로그아웃했으면 결과를 버린다(지난 계정 데이터를 다시 쓰지 않게)
    private suspend fun call(path: String, method: String, body: String?): String {
        val at = epoch
        val out = try {
            transport(path, method, body)
        } catch (e: Exception) {
            if (at != epoch) throw Abandoned() // 실패도 같다: 401 로 먼저 로그아웃(clear)됐으면 지난 계정 스냅샷·캐시를 다시 쓰지 않게
            throw e
        }
        if (at != epoch) throw Abandoned()
        return out
    }

    @Serializable private data class ServicesBody(val services: List<ServiceItem> = emptyList(), val categoryBaseColors: Map<String, String> = emptyMap())
    @Serializable private data class AssigneesBody(val assignees: List<Assignee> = emptyList())
    @Serializable private data class CustomersBody(val customers: List<Customer> = emptyList())
    @Serializable private data class ReservationsBody(val reservations: List<Reservation> = emptyList())
    @Serializable private data class OneReservationBody(val reservation: Reservation, val history: List<ReservationHistoryEntry> = emptyList())
    @Serializable private data class YearBody(val months: List<YearMonthSummary> = emptyList())
    @Serializable private data class PriorBody(val priorVisits: Map<String, String> = emptyMap())
    @Serializable private data class CountBody(val count: Int = 0)
    @Serializable private data class CustomerSummaryBody(val customers: List<CustomerAggregate> = emptyList())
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
        val noticeAlerts: JsonElement? = null,
    )
    @Serializable private data class StorePatch(
        val storeName: String? = null,
        val shopType: String? = null,
        val usePointSystem: Boolean? = null,
        val useMembershipSystem: Boolean? = null,
        val useCouponSystem: Boolean? = null,
        val useOnlineBooking: Boolean? = null,
        val messageTemplates: Map<String, String>? = null,
        val noticeAlerts: NoticeAlerts? = null,
    )
    @Serializable private data class IdBody(val id: Int)
    @Serializable private data class NoticeBody(val id: Int, val kind: String, val via: String? = null)
    @Serializable private data class NoticeResult(val noticeSent: Map<String, NoticeSentEntry>? = null)
    @Serializable private data class RequestsBody(val requests: List<BookingRequest> = emptyList())
    @Serializable private data class DecideBody(val id: String? = null, val legacyId: Int? = null, val decision: String, val reason: String? = null)
    @Serializable private data class CustomerBody(val customer: Customer)
    @Serializable private data class CreatedCustomer(val id: Int)
    @Serializable private data class ReservationBody(val reservation: Reservation)
    @Serializable private data class Update(val prev: Reservation, val updated: Reservation)
    @Serializable private data class Updates(val updates: List<Update>)
    @Serializable private data class StatusBody(val id: Int, val status: String)
    @Serializable private data class PointRefund(val customerId: Int, val balance: Int, val history: PointHistoryEntry)
    @Serializable private data class MergeBody(val sourceIds: List<Int>, val targetId: Int)
    @Serializable private data class Skip(val maskedId: Int, val candidateId: Int)
    @Serializable private data class SkipsBody(val skips: List<Skip> = emptyList())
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
