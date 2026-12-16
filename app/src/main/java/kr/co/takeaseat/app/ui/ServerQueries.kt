package kr.co.takeaseat.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
 * 서버 조회 하나 — [keys] 나 서버 데이터 차례([ServerStore.version])가 바뀌면 다시 받는다.
 * 받기 전·실패면 null(실패하면 지난 값을 둔다). 게스트([server] null)는 늘 null.
 */
@Composable
fun <T> rememberServerQuery(server: ServerStore?, vararg keys: Any?, fetch: suspend ServerStore.() -> T): T? {
    val version by (server?.version ?: NO_VERSION).collectAsState()
    var result by remember(server, *keys) { mutableStateOf<T?>(null) }
    LaunchedEffect(server, version, *keys) {
        if (server == null) return@LaunchedEffect
        try {
            result = server.fetch()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
    return result
}

/**
 * 고객별 예약(전 기간). 서버 모드는 `?customerId=` 로 고객마다 받아 받은 달 값으로 덮는다.
 * 서버 모드에서 처음 받기 전이면 그 고객은 null — 받은 달 것만으로 그리면 '(1)'이 보였다가 실제 수로 바뀐다(iOS #106).
 * 처음 받기가 실패하면 받은 달 것만 돌려준다(돌기만 하지 않게). 게스트는 스냅샷에서 거른다.
 */
@Composable
fun rememberCustomerReservations(store: TasStore, snapshot: LocalDbSnapshot, customerIds: List<Int>): Map<Int, List<Reservation>?> {
    val server = store as? ServerStore
    val version by (server?.version ?: NO_VERSION).collectAsState()
    val loadedMonths by (server?.loadedMonths ?: NO_MONTHS).collectAsState()
    val ids = customerIds.distinct().sorted()
    // 고객 번호 → (받은 차례, 목록 · 처음부터 실패면 null). 입력 중 바뀌는 후보(비슷한 고객)를 다시 받지 않게 고객 단위로 둔다
    val cache = remember(server) { mutableStateMapOf<Int, Pair<Int, List<Reservation>?>>() }
    LaunchedEffect(server, ids, version) {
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
                    // 받은 적 없을 때만 '실패' 표시(다음 차례에 다시) — 받아 둔 목록은 지우지 않는다
                    if (id !in cache) cache[id] = v to null
                }
            }
        }
    }
    val fetched = ids.associateWith { cache[it] }
    return remember(snapshot.reservations, loadedMonths, fetched, server) {
        ids.associateWith { id -> customerReservationsFor(id, server != null, fetched[id], snapshot.reservations, loadedMonths) }
    }
}

/**
 * 한 고객의 예약 — 게스트([isServer] false)는 스냅샷에서, 서버 모드는 받은 값([fetched]: 차례 to 목록, 실패면 목록 null)을 받은 달 값으로 덮어서.
 * 서버 모드에서 아직 받은 적 없으면([fetched] null) null — 받아 둔 달 예약만으로 세지 않는다.
 */
internal fun customerReservationsFor(
    id: Int,
    isServer: Boolean,
    fetched: Pair<Int, List<Reservation>?>?,
    snapshotReservations: List<Reservation>,
    loadedMonths: Set<String>,
): List<Reservation>? =
    if (!isServer) snapshotReservations.filter { it.customerId == id }
    else fetched?.let { (_, rows) -> overlayLoaded(rows.orEmpty(), snapshotReservations, loadedMonths) { it.customerId == id } }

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
 * [loading]: 서버 모드에서 아직 못 받았다(받는 중·실패) — 모자란 숫자 대신 불러오는 중으로 보인다(웹과 같다).
 */
class RevenueData(val snapshot: LocalDbSnapshot, val priorVisits: Map<Int, String>, val loading: Boolean = false)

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
    return remember(snapshot, server, rows, prior, loadedMonths, fromKey, toKey) {
        if (server == null) RevenueData(snapshot, emptyMap())
        else RevenueData(
            snapshot.copy(reservations = overlayLoaded(rows.orEmpty(), snapshot.reservations, loadedMonths) { it.date in fromKey..toKey }),
            prior.orEmpty(),
            loading = rows == null || prior == null,
        )
    }
}
