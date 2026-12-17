package kr.co.takeaseat.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kr.co.takeaseat.app.domain.Assignee
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.ServiceItem

/** 웹 `GuestMigrationLayer` 단계. */
sealed interface MigrationPhase {
    data object Idle : MigrationPhase
    /** 웹 `ConsentDpaLayer` — 계정에 처리위탁 동의(최신 약관 버전)가 없으면 손님 데이터를 올리기 전에 받는다. */
    data class Consent(val submitting: Boolean = false, val error: String? = null) : MigrationPhase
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
    private val onDone: () -> Unit, // 계정 매장을 다시 받는다
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    // 화면이 아니라 앱 범위에서 돈다 — 화면 회전·로그아웃으로 보내던 요청이 끊기면 서버엔 들어갔는데 게스트 데이터가 남아 두 번 올라간다
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val json = GuestStore.json
    private val _phase = MutableStateFlow<MigrationPhase>(MigrationPhase.Idle)
    val phase: StateFlow<MigrationPhase> = _phase.asStateFlow()

    private var job: Job? = null
    private var generation = 0 // 로그아웃마다 +1 — 그 전 계정의 결과는 화면에 띄우지 않는다
    private var storeName = ""
    private var lastMerge: MigrationPhase.AssigneeMerge? = null
    private var dismissed = false // 병합 확인을 닫았다 — 화면 회전으로 다시 묻지 않고 다음 실행에

    /** 담당자 호칭(업종별) — 화면이 넣는다. */
    var assigneeLabel = "담당자"

    /** 로그인 직후 — 웹: 사장님이고 게스트가 온보딩을 마쳤거나 건너뛰었으면(onboarded) 데이터가 비어도 보낸다. 처리위탁 동의가 먼저. */
    fun start(role: String, accountStoreName: String) {
        val snapshot = guest()
        if (dismissed || role != "owner" || !snapshot.onboarded || _phase.value != MigrationPhase.Idle || job?.isActive == true) return
        storeName = accountStoreName
        val at = generation
        job = scope.launch {
            try {
                val me = json.decodeFromString(Me.serializer(), call("api/account/me", "GET", null))
                if (at != generation) return@launch
                // 웹 _app: termsVersion 이 최신이 아니면 이관하지 않고 동의부터(손님 개인정보를 서버에 올리기 전에)
                if (me.agreedTermsVersion == null || me.agreedTermsVersion != me.currentTermsVersion) _phase.value = MigrationPhase.Consent()
                else migrate(snapshot, at)
            } catch (e: Exception) { // ApiError 만이 아니라 응답 해석 실패(공용 와이파이 로그인 페이지)도 — 앱 범위라 놓치면 앱이 죽는다
                // 403(직원)·네트워크 — 게스트 데이터는 그대로, 다음 실행에 다시(웹·iOS 와 같음)
            }
        }
    }

    /** '동의하고 계속' — 동의를 서버에 적은 뒤에야 이관한다. */
    fun agree() {
        val p = _phase.value as? MigrationPhase.Consent ?: return
        if (p.submitting) return
        _phase.value = MigrationPhase.Consent(submitting = true)
        val at = generation
        job = scope.launch {
            try {
                call("api/consent", "POST", null)
            } catch (e: Exception) {
                if (at == generation) _phase.value = MigrationPhase.Consent(error = "동의 처리 중 오류가 발생했습니다. 다시 시도해 주세요.")
                return@launch
            }
            if (at != generation) return@launch
            _phase.value = MigrationPhase.Idle
            try { migrate(guest(), at) } catch (e: Exception) { /* 조용히 — 다음 실행에 다시(동의는 끝났다) */ }
        }
    }

    /** '동의 안 함' — 이관하지 않고 게스트 데이터를 그대로 둔다. 웹처럼 로그아웃은 부르는 쪽이. */
    fun decline() {
        if (_phase.value !is MigrationPhase.Consent) return
        dismissed = true
        _phase.value = MigrationPhase.Idle
    }

    /** confirm:false — 빈 매장이면 끝, 이미 데이터가 있으면(409) 병합 확인. 실패는 부르는 쪽이 받는다. */
    private suspend fun migrate(snapshot: LocalDbSnapshot, at: Int) {
        try {
            send(snapshot, confirm = false)
            clearGuest() // 서버에 들어갔으면 로그아웃했어도 지운다 — 다시 올리지 않게
            if (at == generation) done()
        } catch (e: ApiError.Server) {
            if (e.status != 409 || at != generation) return // 웹처럼 조용히 — 다음 실행에 다시
            // 병합할 실제 레코드가 없으면(매장 이름만·건너뛴 온보딩) 묻지 않고 정리
            if (snapshot.customers.isEmpty() && snapshot.reservations.isEmpty() && snapshot.services.isEmpty() && snapshot.assignees.isEmpty()) { clearGuest(); done() }
            else _phase.value = confirmOf(snapshot)
        }
    }

    /** '병합' — confirm:true 로 다시 보내고, 같은 이름 담당자 쌍이 있으면 묻는다. 확인창에서만(두 번 눌러도 한 번). */
    fun merge() {
        if (_phase.value !is MigrationPhase.Confirm) return
        _phase.value = MigrationPhase.Merging
        val snapshot = guest()
        val at = generation
        job = scope.launch {
            val newIds = try {
                send(snapshot, confirm = true).newAssigneeLegacyIds
            } catch (e: Exception) {
                if (at == generation) _phase.value = MigrationPhase.Error("병합에 실패했습니다. 잠시 후 다시 시도해 주세요.", migrated = false)
                return@launch
            }
            clearGuest()
            if (at != generation) return@launch
            // 목록을 못 받으면 묻지 않는다 — 이관은 끝났다(iOS 와 같음)
            val assignees = try {
                json.decodeFromString(AssigneeList.serializer(), call("api/assignees", "GET", null)).assignees
            } catch (e: Exception) { null }
            if (at != generation) return@launch
            val pairs = assignees?.let { mergePairs(it, newIds.toSet()) }.orEmpty()
            if (pairs.isEmpty()) done() else _phase.value = MigrationPhase.AssigneeMerge(pairs, pairs.associate { it.newAssignee.id to true })
        }
    }

    /** '삭제'·'게스트 데이터 삭제' — 게스트 데이터를 버리고 계정 매장으로. 병합 중에는 안 된다. */
    fun discard() {
        val p = _phase.value
        if (p !is MigrationPhase.Confirm && !(p is MigrationPhase.Error && !p.migrated)) return
        clearGuest()
        done()
    }

    /** 오류창 '다시 시도' — 이관 전 실패면 병합 확인으로(웹), 담당자 병합 실패면 남은 쌍으로. */
    fun retry() {
        val p = _phase.value as? MigrationPhase.Error ?: return
        _phase.value = if (p.migrated) lastMerge ?: return done() else confirmOf(guest())
    }

    private fun confirmOf(s: LocalDbSnapshot) = MigrationPhase.Confirm(storeName, s.assignees.size, s.customers.size, s.reservations.size)

    /** 창을 닫음(뒤로) — 확인 전이면 게스트 데이터는 그대로 두고 다음 실행에 다시 묻는다. 병합 중에는 닫지 않는다. */
    fun dismiss() {
        val p = _phase.value
        if (p == MigrationPhase.Merging || p is MigrationPhase.Consent || (p is MigrationPhase.AssigneeMerge && p.processing)) return
        val migrated = p is MigrationPhase.AssigneeMerge || (p is MigrationPhase.Error && p.migrated)
        if (migrated) done() else { dismissed = true; _phase.value = MigrationPhase.Idle }
    }

    fun toggle(newAssigneeId: Int) {
        val p = _phase.value as? MigrationPhase.AssigneeMerge ?: return
        if (!p.processing) _phase.value = p.copy(merge = p.merge + (newAssigneeId to !(p.merge[newAssigneeId] ?: true)))
    }

    /** '완료' — 병합으로 고른 쌍마다 새 담당자의 예약을 기존 담당자로 옮기고 새 담당자를 지운다. */
    fun completeAssigneeMerge() {
        val start = _phase.value as? MigrationPhase.AssigneeMerge ?: return
        if (start.processing) return
        _phase.value = start.copy(processing = true)
        val at = generation
        job = scope.launch {
            var p = start
            for (pair in start.pairs) {
                if (p.merge[pair.newAssignee.id] == true) {
                    try {
                        call("api/assignees/merge", "POST", json.encodeToString(MergeBody.serializer(), MergeBody(pair.newAssignee.id, pair.existing.id)))
                    } catch (e: Exception) {
                        if (at != generation) return@launch
                        lastMerge = p // 다시 시도는 남은 쌍만 — 이미 병합한 쌍을 두 번 보내지 않게
                        _phase.value = MigrationPhase.Error("$assigneeLabel 병합에 실패했습니다. 잠시 후 다시 시도해 주세요.", migrated = true)
                        return@launch
                    }
                }
                p = p.copy(pairs = p.pairs - pair)
            }
            if (at == generation) done()
        }
    }

    /** 로그아웃 — 묻던 창은 그 계정 것이라 닫는다. 보내던 이관은 끝까지 가서 게스트 데이터를 정리한다. */
    fun reset() {
        generation++
        dismissed = false
        _phase.value = MigrationPhase.Idle
        lastMerge = null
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
            customers = s.customers, reservations = s.reservations, messageTemplates = s.messageTemplates,
            noticeAlerts = s.noticeAlerts, // 웹 #366: 매장 설정이 비었을(NULL) 때만 서버가 채운다. 게스트가 안 고쳤으면 키 없음
            confirm = confirm,
        )
        return json.decodeFromString(MigrateResult.serializer(), call("api/migrate-local", "POST", json.encodeToString(MigrateBody.serializer(), body)))
    }

    companion object {
        @Volatile private var instance: GuestMigration? = null

        // shortcut: 프로세스가 보내는 도중 죽으면(드묾) 서버엔 들어갔는데 게스트 데이터가 남아 다음 로그인에 409 확인창이 뜬다 — 병합을 누르면 겹친다. 생기면 보내기 전 표시를 남긴다
        fun forApp(context: Context): GuestMigration = instance ?: synchronized(this) {
            instance ?: run {
                val app = context.applicationContext
                val guest = GuestStore.forApp(app)
                GuestMigration(
                    call = SessionStore.forApp(app).api::send, guest = { guest.snapshot.value },
                    // 비운 파일은 바로 쓴다(flush) — 뒤에서 쓰다 앱이 죽으면 다음 실행에 같은 데이터를 또 올리라고 묻는다
                    clearGuest = { guest.reset(); guest.flush(); SessionStore.forApp(app).clearGuestTerms() }, // 웹 clearGuestTermsAgreed — 게스트 데이터가 계정으로 가면 다음 게스트는 동의부터
                    onDone = { ServerStore.forApp(app).refresh(force = true) },
                ).also { instance = it }
            }
        }
        /** 웹 — 새로 생긴 담당자마다 기존 담당자 중 이름이 같은 첫 사람. */
        internal fun mergePairs(all: List<Assignee>, newIds: Set<Int>): List<MergePair> {
            val existing = all.filterNot { it.id in newIds }
            return all.filter { it.id in newIds }.mapNotNull { n -> existing.firstOrNull { it.name == n.name }?.let { MergePair(n, it) } }
        }
    }

    @Serializable private data class MigrateAssignee(val id: Int, val name: String, val color: String?)
    @Serializable private data class MigrateBody(
        val shopName: String, val shopType: String?, val services: List<ServiceItem>, val assignees: List<MigrateAssignee>,
        val customers: List<Customer>, val reservations: List<Reservation>, val messageTemplates: Map<String, String>,
        val noticeAlerts: JsonElement? = null, val confirm: Boolean,
    )
    @Serializable private data class MigrateResult(val newAssigneeLegacyIds: List<Int> = emptyList())
    @Serializable private data class AssigneeList(val assignees: List<Assignee> = emptyList())
    @Serializable private data class Me(val agreedTermsVersion: String? = null, val currentTermsVersion: String? = null)
    @Serializable private data class MergeBody(val sourceId: Int, val targetId: Int)
}
