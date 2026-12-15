package kr.co.takeaseat.app.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kr.co.takeaseat.app.BuildConfig
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.MessageKind
import kr.co.takeaseat.app.domain.markNoticeLocally

/**
 * 화면이 읽고 쓰는 매장 데이터 — 게스트는 기기 파일([GuestStore]), 계정은 서버([ServerStore]).
 * 웹 calendarStore 처럼 화면은 같은 스냅샷 모양만 보고, 어디에 저장되는지는 모른다.
 */
interface TasStore {
    val snapshot: StateFlow<LocalDbSnapshot>

    /** 바꾼 스냅샷을 바로 화면에 보이고 저장한다. 서버면 뒤에서 보낸다. */
    fun update(transform: (LocalDbSnapshot) -> LocalDbSnapshot)

    /**
     * 새 예약을 넣는 [update]. 저장이 확정되면 그 예약 번호로 [onSaved] — 웹 addReservation 끝의 안내 제안.
     * 게스트는 바로, 서버는 POST 가 성공한 뒤 서버 번호로 부른다(실패한 예약은 권하지 않는다).
     */
    fun addReservation(transform: (LocalDbSnapshot) -> LocalDbSnapshot, onSaved: (Int) -> Unit) {
        val before = snapshot.value.reservations.mapTo(HashSet()) { it.id }
        update(transform)
        snapshot.value.reservations.firstOrNull { it.id !in before }?.let { onSaved(it.id) }
    }

    /**
     * 안내 보냄 표시 — [via](sms·kakao·copy)로 그 종류를 기록하거나, null 이면 지운다. 저장됐으면 true.
     * 게스트는 기기 시각으로 바로, 서버는 `/api/reservations/notice` 응답값으로 바꾼다(실패 문구는 [errors]).
     */
    suspend fun setNoticeSent(reservationId: Int, kind: MessageKind, via: String?): Boolean {
        update { markNoticeLocally(it, reservationId, kind, via) }
        return true
    }

    /** 저장 실패 문구 — 화면이 토스트로 띄운다. 게스트는 없다. */
    val errors: Flow<String> get() = emptyFlow()

    /** 스냅샷의 예약이 받은 달만인가(서버). 게스트는 기기 파일 전체라 false. */
    val partial: Boolean get() = false

    /** 그 날짜들의 달 예약이 스냅샷에 있게 한다(겹침 검사 직전). 못 받으면 false. 게스트는 늘 있다. */
    suspend fun ensureDates(dates: List<String>): Boolean = true

    companion object {
        /** 지금 쓰는 매장 — 알림 수신기처럼 화면 밖에서 부를 때. 토큰이 있으면 계정 매장(마지막으로 받은 캐시). */
        fun active(context: Context): TasStore =
            if (BuildConfig.LOGIN_ENABLED && TokenStore(context.applicationContext).token != null) ServerStore.forApp(context)
            else GuestStore.forApp(context)
    }
}
