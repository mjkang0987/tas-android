package kr.co.takeaseat.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.data.TasStore
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.RevenueFilterMode
import kr.co.takeaseat.app.domain.overlayLoaded
import kr.co.takeaseat.app.domain.toDateKey
import java.time.LocalDate

// 서버 모드 화면이 스냅샷(받은 달만) 밖의 데이터를 서버에서 받아 쓰는 자리 — 웹 useCustomerReservations·useRevenueReservations·useServerJson.
// 그림 부품이 아니라 받아 오는 함수다. 게스트는 받지 않고 스냅샷으로 센다.

private val NO_VERSION = MutableStateFlow(0)
private val NO_MONTHS = MutableStateFlow<Set<String>>(emptySet())

/**
 * 서버에서 받아야 맞는 값의 화면 상태(웹 ServerValue). 받기 전 [Loading], 받은 값 없이 실패 [Failed], 받으면 [Ready].
 * 서버 모드는 받아 둔 달로 센 일부 숫자를 맞는 숫자처럼 보이지 않게 이 상태로 그린다. 게스트는 늘 [Ready].
 */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data object Failed : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
}

/** 받은 값, 아직 없으면(받기 전·실패) null. 계산에만 쓴다. */
val <T> Load<T>.valueOrNull: T? get() = (this as? Load.Ready)?.value

fun <T, R> Load<T>.map(f: (T) -> R): Load<R> = when (this) {
    is Load.Ready -> Load.Ready(f(value))
    Load.Loading -> Load.Loading
    Load.Failed -> Load.Failed
}

/** 다시 받다 실패하면 전에 받은 값을 둔다(그때는 전부를 센 값). 받은 적 없으면 [Load.Failed]. */
internal fun <T> Load<T>.afterFailure(): Load<T> = if (this is Load.Ready) this else Load.Failed

/** 받은 상태와 '다시 시도'(실패했을 때만 받는 중으로 돌리고 다시 받는다). */
class ServerQuery<S>(val state: S, val retry: () -> Unit)

/**
 * 서버 조회 하나: [keys] 나 서버 데이터 차례([ServerStore.version])가 바뀌거나 다시 시도하면 다시 받는다.
 * 게스트([server] null)는 받지 않고 늘 [Load.Loading]. 부르는 쪽이 게스트 값을 따로 쓴다.
 */
@Composable
fun <T> rememberServerQuery(server: ServerStore?, vararg keys: Any?, fetch: suspend ServerStore.() -> T): ServerQuery<Load<T>> {
    val version by (server?.version ?: NO_VERSION).collectAsState()
    var state by remember(server, *keys) { mutableStateOf<Load<T>>(Load.Loading) }
    var attempt by remember(server, *keys) { mutableIntStateOf(0) }
    LaunchedEffect(server, version, attempt, *keys) {
        if (server == null) return@LaunchedEffect
        state = try {
            Load.Ready(server.fetch())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            state.afterFailure()
        }
    }
    // 실패한 것만 다시(매출처럼 둘을 함께 다시 시도해도 받은 쪽은 다시 받지 않는다)
    return ServerQuery(state) { if (state == Load.Failed) { state = Load.Loading; attempt++ } }
}

/**
 * 고객별 예약(전 기간). 서버 모드는 `?customerId=` 로 고객마다 받아 받은 달 값으로 덮는다.
 * 서버 모드에서 받기 전이면 [Load.Loading], 처음 받기가 실패하면 [Load.Failed]: 받은 달 것만으로 세면 수가 모자란다(웹 #369).
 * 다시 시도는 실패한 고객만 다시 받는다. 게스트는 스냅샷에서 거른다.
 */
@Composable
fun rememberCustomerReservations(store: TasStore, snapshot: LocalDbSnapshot, customerIds: List<Int>): ServerQuery<Map<Int, Load<List<Reservation>>>> {
    val server = store as? ServerStore
    val version by (server?.version ?: NO_VERSION).collectAsState()
    val loadedMonths by (server?.loadedMonths ?: NO_MONTHS).collectAsState()
    val ids = customerIds.distinct().sorted()
    // 고객 번호 → (받은 차례, 목록 · 처음부터 실패면 null). 입력 중 바뀌는 후보(비슷한 고객)를 다시 받지 않게 고객 단위로 둔다
    val cache = remember(server) { mutableStateMapOf<Int, Pair<Int, List<Reservation>?>>() }
    var attempt by remember(server) { mutableIntStateOf(0) }
    LaunchedEffect(server, ids, version, attempt) {
        if (server == null) return@LaunchedEffect
        val v = version // 시작한 차례 — 받는 사이 차례가 바뀌면 옛 목록을 새 차례로 적지 않게
        ids.filter { (cache[it]?.first ?: -1) < v }.forEach { id ->
            launch {
                try {
                    val rows = server.reservationList("customerId=$id")
                    if ((cache[id]?.first ?: -1) <= v) cache[id] = v to rows
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 받은 적 없을 때만 '실패' 표시(다음 차례·다시 시도에 다시), 받아 둔 목록은 지우지 않는다
                    if (id !in cache) cache[id] = v to null
                }
            }
        }
    }
    val fetched = ids.associateWith { cache[it] }
    val byId = remember(snapshot.reservations, loadedMonths, fetched, server) {
        ids.associateWith { id -> customerReservationsFor(id, server != null, fetched[id], snapshot.reservations, loadedMonths) }
    }
    return ServerQuery(byId) {
        ids.filter { cache[it]?.second == null }.forEach { cache.remove(it) } // 실패한 고객만 받는 중으로
        attempt++
    }
}

/**
 * 한 고객의 예약 — 게스트([isServer] false)는 스냅샷에서, 서버 모드는 받은 값([fetched]: 차례 to 목록, 실패면 목록 null)을 받은 달 값으로 덮어서.
 * 서버 모드에서 아직 받은 적 없으면 [Load.Loading], 처음 받기가 실패했으면 [Load.Failed]: 받아 둔 달 예약만으로 세지 않는다.
 */
internal fun customerReservationsFor(
    id: Int,
    isServer: Boolean,
    fetched: Pair<Int, List<Reservation>?>?,
    snapshotReservations: List<Reservation>,
    loadedMonths: Set<String>,
): Load<List<Reservation>> = when {
    !isServer -> Load.Ready(snapshotReservations.filter { it.customerId == id })
    fetched == null -> Load.Loading
    fetched.second == null -> Load.Failed
    else -> Load.Ready(overlayLoaded(fetched.second.orEmpty(), snapshotReservations, loadedMonths) { it.customerId == id })
}

/**
 * 서버 모드에서 [month]("YYYY-MM") 예약을 받았는지(웹 loadedMonths). 받기 전 [Load.Loading], 못 받으면 [Load.Failed](다시 시도는 그 달만 다시).
 * 안 받은 달을 '예약이 없습니다'로 보이지 않게. 게스트는 늘 받은 것. [month] null 이면(목록이 없는 보기) 받지 않는다.
 */
@Composable
fun rememberMonthLoad(store: TasStore, month: String?): ServerQuery<Load<Unit>> {
    val server = store as? ServerStore
    val loadedMonths by (server?.loadedMonths ?: NO_MONTHS).collectAsState()
    // 달 받기는 저장소가 맡는다(보이는 달 받기와 같은 잠금이라 겹쳐 보내지 않는다)
    val query = rememberServerQuery(server.takeIf { month != null }, month) { check(ensureDates(listOf("$month-01"))) }
    // 처음 받기가 실패했으면(캐시로 켠 오프라인, 차례 0) 달만 받을 수 없다: 그때만 다시 시도가 전체 다시 받기도 부른다
    return ServerQuery(monthLoadState(server != null, month in loadedMonths, query.state)) {
        if (server?.version?.value == 0) server.refresh()
        query.retry()
    }
}

/** [rememberMonthLoad] 의 판정. 받은 달이면 바로 받은 것, 아니면 조회가 실패했을 때만 실패, 그 밖엔 받는 중. */
internal fun monthLoadState(isServer: Boolean, loaded: Boolean, query: Load<Unit>): Load<Unit> = when {
    !isServer || loaded -> Load.Ready(Unit)
    query == Load.Failed -> Load.Failed
    else -> Load.Loading
}

/** 받는 중 표시를 늦추는 시간 — 빨리 오는 응답(0.1~0.3초)에 '불러오는 중'이 번쩍이지 않게(웹·iOS 와 같다). */
const val LOADING_DELAY_MS = 300L

/** 받는 중([loading] true)이 [delayMs] 넘게 이어질 때만 true. 받으면(false) 바로 false. */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<Boolean>.delayedLoading(delayMs: Long = LOADING_DELAY_MS): Flow<Boolean> = transformLatest { loading ->
    emit(false)
    if (loading) {
        delay(delayMs)
        emit(true)
    }
}.distinctUntilChanged()

/** [delayedLoading] 의 화면 쪽 — 받는 중 표시를 보일지. */
@Composable
fun rememberDelayedLoading(loading: Boolean): Boolean {
    val current = rememberUpdatedState(loading)
    val flow = remember { snapshotFlow { current.value }.delayedLoading() }
    return flow.collectAsState(initial = false).value
}

/**
 * 매출 화면 예약 — [snapshot] 은 계산에 넘길 스냅샷(서버 모드는 기간 예약만), [priorVisits] 는 고객별 기간 전 마지막 방문일(신규/재방문).
 * [loading]: 서버 모드에서 아직 받는 중 — 모자란 숫자 대신 불러오는 중. [failed]: 받지 못함 — 오류와 [retry](웹과 같다).
 */
class RevenueData(
    val snapshot: LocalDbSnapshot,
    val priorVisits: Map<Int, String>,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val retry: () -> Unit = {},
)

/**
 * 웹 useRevenueReservations — 서버 모드는 `?from=&to=` 와 `summary?priorVisitsBefore=` 로 받아 화면 안에서만 든다(스냅샷에 섞지 않는다).
 * 게스트는 스냅샷 전체(이전 방문도 스냅샷에서 센다).
 */
@Composable
fun rememberRevenueData(store: TasStore, snapshot: LocalDbSnapshot, from: LocalDate, to: LocalDate, assigneeId: Int?, mode: RevenueFilterMode): RevenueData {
    val server = store as? ServerStore
    val loadedMonths by (server?.loadedMonths ?: NO_MONTHS).collectAsState()
    val fromKey = from.toDateKey()
    val toKey = to.toDateKey()
    val rows = rememberServerQuery(server, fromKey, toKey) { reservationList("from=$fromKey&to=$toKey") }
    val prior = rememberServerQuery(server, fromKey, toKey, assigneeId, mode) { priorVisits(fromKey, toKey, mode, assigneeId) }
    return remember(snapshot, server, rows.state, prior.state, loadedMonths, fromKey, toKey) {
        if (server == null) RevenueData(snapshot, emptyMap())
        else {
            val failed = rows.state == Load.Failed || prior.state == Load.Failed
            RevenueData(
                snapshot.copy(reservations = overlayLoaded(rows.state.valueOrNull.orEmpty(), snapshot.reservations, loadedMonths) { it.date in fromKey..toKey }),
                prior.state.valueOrNull.orEmpty(),
                loading = !failed && (rows.state !is Load.Ready || prior.state !is Load.Ready),
                failed = failed,
                retry = { rows.retry(); prior.retry() },
            )
        }
    }
}
