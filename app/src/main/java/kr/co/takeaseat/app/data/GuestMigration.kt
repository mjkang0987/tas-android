package kr.co.takeaseat.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kr.co.takeaseat.app.domain.Assignee
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.ServiceItem

/** 웹 `GuestMigrationLayer` 단계. */
sealed interface MigrationPhase {
    data object Idle : MigrationPhase
    /** 이미 데이터가 있는 매장 — 게스트 데이터를 병합할지 삭제할지. */
    data class Confirm(val storeName: String, val assignees: Int, val customers: Int, val reservations: Int) : MigrationPhase
    data object Merging : MigrationPhase
    /** 이관한 담당자 중 기존과 이름이 같은 쌍 — 쌍마다 병합(true)/따로 유지(false). */
    data class AssigneeMerge(val pairs: List<MergePair>, val merge: Map<Int, Boolean>, val processing: Boolean = false) : MigrationPhase
    /** [migrated] 면 이관은 끝났고 담당자 병합만 실패 — 다시 시도는 병합 확인으로, 게스트 데이터는 이미 없다. */
    data class Error(val message: String, val migrated: Boolean) : MigrationPhase
}

data class MergePair(val newAssignee: Assignee, val existing: Assignee)

/**
 * 게스트 → 계정 이관 — 웹 `_app` 의 로그인 직후 `/api/migrate-local` 과 `GuestMigrationLayer`.
 * 웹과 다른 점(iOS 와 같음): 이관이 성공하면 담당자 병합을 묻기 전에 게스트 데이터를 지운다 — 묻는 사이 앱이 꺼지거나
 * 담당자 목록을 못 받아도 다음에 같은 데이터를 또 올리지 않게(데이터는 이미 서버에 있다).
 */
class GuestMigration(
    private val call: suspend (path: String, method: String, body: String?) -> String,
    private val guest: () -> LocalDbSnapshot,
    private val clearGuest: () -> Unit,
    private val storeName: () -> String,
    private val onDone: () -> Unit, // 계정 매장을 다시 받는다
) {
    private val json = GuestStore.json
    private val _phase = MutableStateFlow<MigrationPhase>(MigrationPhase.Idle)
    val phase: StateFlow<MigrationPhase> = _phase.asStateFlow()

    /** 로그인 직후 — 웹: 사장님이고 게스트가 온보딩을 마쳤거나 건너뛰었으면(onboarded) 데이터가 비어도 보낸다. */
    suspend fun start(role: String) {
        val snapshot = guest()
        if (role != "owner" || !snapshot.onboarded || _phase.value != MigrationPhase.Idle) return
        try {
            send(snapshot, confirm = false)
            finish()
        } catch (e: ApiError.Server) {
            if (e.status != 409) return // 웹처럼 조용히 — 다음 실행에 다시
            // 병합할 실제 레코드가 없으면(매장 이름만·건너뛴 온보딩) 묻지 않고 정리
            if (snapshot.customers.isEmpty() && snapshot.reservations.isEmpty() && snapshot.services.isEmpty() && snapshot.assignees.isEmpty()) finish()
            else _phase.value = confirmOf(snapshot)
        } catch (e: ApiError) {
            // 403(직원)·네트워크 — 게스트 데이터는 그대로, 다음 실행에 다시(웹·iOS 와 같음)
        }
    }

    /** '병합' — confirm:true 로 다시 보내고, 같은 이름 담당자 쌍이 있으면 묻는다. */
    suspend fun merge() {
        val snapshot = guest()
        _phase.value = MigrationPhase.Merging
        val newIds = try {
            send(snapshot, confirm = true).newAssigneeLegacyIds
        } catch (e: ApiError) {
            _phase.value = MigrationPhase.Error("병합에 실패했습니다. 잠시 후 다시 시도해 주세요.", migrated = false)
            return
        }
        clearGuest()
        // 목록을 못 받으면 묻지 않는다 — 이관은 끝났다(iOS 와 같음)
        val assignees = runCatching { json.decodeFromString(AssigneeList.serializer(), call("api/assignees", "GET", null)).assignees }.getOrNull()
        val pairs = assignees?.let { mergePairs(it, newIds.toSet()) }.orEmpty()
        if (pairs.isEmpty()) done() else _phase.value = MigrationPhase.AssigneeMerge(pairs, pairs.associate { it.newAssignee.id to true })
    }

    /** '삭제'·'게스트 데이터 삭제' — 게스트 데이터를 버리고 계정 매장으로. */
    fun discard() {
        clearGuest()
        done()
    }

    /** 오류창 '다시 시도' — 이관 전 실패면 병합 확인으로(웹), 담당자 병합 실패면 남은 쌍으로. */
    fun retry() {
        val p = _phase.value as? MigrationPhase.Error ?: return
        _phase.value = if (p.migrated) lastMerge ?: return done() else confirmOf(guest())
    }

    private fun confirmOf(s: LocalDbSnapshot) = MigrationPhase.Confirm(storeName(), s.assignees.size, s.customers.size, s.reservations.size)

    /** 병합 확인창을 닫음(뒤로) — 확인 전이면 게스트 데이터는 그대로 두고 다음 실행에 다시 묻는다. */
    fun dismiss() {
        val migrated = _phase.value.let { it is MigrationPhase.AssigneeMerge || (it is MigrationPhase.Error && it.migrated) }
        _phase.value = MigrationPhase.Idle
        if (migrated) onDone()
    }

    fun toggle(newAssigneeId: Int) {
        val p = _phase.value as? MigrationPhase.AssigneeMerge ?: return
        _phase.value = p.copy(merge = p.merge + (newAssigneeId to !(p.merge[newAssigneeId] ?: true)))
    }

    private var lastMerge: MigrationPhase.AssigneeMerge? = null

    /** '완료' — 병합으로 고른 쌍마다 새 담당자의 예약을 기존 담당자로 옮기고 새 담당자를 지운다. */
    suspend fun completeAssigneeMerge() {
        var p = _phase.value as? MigrationPhase.AssigneeMerge ?: return
        if (p.processing) return
        _phase.value = p.copy(processing = true)
        for (pair in p.pairs) {
            if (p.merge[pair.newAssignee.id] == true) {
                try {
                    call("api/assignees/merge", "POST", json.encodeToString(MergeBody.serializer(), MergeBody(pair.newAssignee.id, pair.existing.id)))
                } catch (e: ApiError) {
                    lastMerge = p.copy(processing = false) // 다시 시도는 남은 쌍만 — 이미 병합한 쌍을 두 번 보내지 않게
                    _phase.value = MigrationPhase.Error("${assigneeLabel} 병합에 실패했습니다. 잠시 후 다시 시도해 주세요.", migrated = true)
                    return
                }
            }
            p = p.copy(pairs = p.pairs - pair)
        }
        done()
    }

    /** 담당자 호칭(업종별) — 화면이 넣는다. */
    var assigneeLabel = "담당자"

    private fun finish() {
        clearGuest()
        done()
    }

    private fun done() {
        _phase.value = MigrationPhase.Idle
        lastMerge = null
        onDone()
    }

    private suspend fun send(s: LocalDbSnapshot, confirm: Boolean): MigrateResult {
        val body = MigrateBody(
            shopName = s.storeName.orEmpty(), shopType = s.shopType, services = s.services,
            assignees = s.assignees.map { MigrateAssignee(it.id, it.name, it.color) },
            customers = s.customers, reservations = s.reservations, confirm = confirm,
        )
        return json.decodeFromString(MigrateResult.serializer(), call("api/migrate-local", "POST", json.encodeToString(MigrateBody.serializer(), body)))
    }

    companion object {
        /** 웹 — 새로 생긴 담당자마다 기존 담당자 중 이름이 같은 첫 사람. */
        internal fun mergePairs(all: List<Assignee>, newIds: Set<Int>): List<MergePair> {
            val existing = all.filterNot { it.id in newIds }
            return all.filter { it.id in newIds }.mapNotNull { n -> existing.firstOrNull { it.name == n.name }?.let { MergePair(n, it) } }
        }
    }

    @Serializable private data class MigrateAssignee(val id: Int, val name: String, val color: String?)
    @Serializable private data class MigrateBody(
        val shopName: String, val shopType: String?, val services: List<ServiceItem>, val assignees: List<MigrateAssignee>,
        val customers: List<Customer>, val reservations: List<Reservation>, val confirm: Boolean,
    )
    @Serializable private data class MigrateResult(val newAssigneeLegacyIds: List<Int> = emptyList())
    @Serializable private data class AssigneeList(val assignees: List<Assignee> = emptyList())
    @Serializable private data class MergeBody(val sourceId: Int, val targetId: Int)
}
