package kr.co.takeaseat.app.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** 웹 `/api/gmail/status` 응답. */
@Serializable
data class GmailStatus(val connected: Boolean = false, val email: String? = null)

/** 웹 `NaverSyncResult`(server/api/naver-booking-sync.ts). 항목 내용은 쓰지 않고 건수만 본다. */
@Serializable
data class NaverSyncResult(
    val error: String? = null,
    val synced: List<JsonElement> = emptyList(),
    val cancelled: List<JsonElement> = emptyList(),
    val errors: List<String> = emptyList(),
)

/** 동기화 결과 토스트. [error] 면 실패 모양, [disconnected] 면 연동이 끊겨 버튼을 숨긴다, [changed] 면 매장 데이터를 다시 받는다. */
data class NaverSyncOutcome(val message: String, val error: Boolean = false, val changed: Boolean = false, val disconnected: Boolean = false)

const val NAVER_SYNC_FAILED = "네이버 예약 동기화에 실패했어요. 잠시 후 다시 시도해 주세요."

/** 버튼은 계정 매장의 오너가 Gmail 을 연동했을 때만. 서버 두 API 가 오너 전용이다. */
fun showNaverSyncButton(isAccount: Boolean, role: String?, connected: Boolean): Boolean = isAccount && role == "owner" && connected

fun naverSyncOutcome(result: NaverSyncResult): NaverSyncOutcome {
    when (result.error) {
        null -> Unit
        "gmail_token_expired" -> return NaverSyncOutcome("Gmail 연동이 만료됐어요. 웹 설정에서 다시 연결해 주세요.", error = true)
        "gmail_not_connected" -> return NaverSyncOutcome("Gmail 연동이 끊겼어요. 웹 설정에서 다시 연결해 주세요.", error = true, disconnected = true)
        else -> return NaverSyncOutcome(NAVER_SYNC_FAILED, error = true)
    }
    val got = listOfNotNull(
        result.synced.size.takeIf { it > 0 }?.let { "새 예약 ${it}건" },
        result.cancelled.size.takeIf { it > 0 }?.let { "취소 ${it}건" },
    )
    val failed = result.errors.size
    return when {
        got.isNotEmpty() -> NaverSyncOutcome(
            got.joinToString("·") + " 받았어요." + if (failed > 0) " 메일 ${failed}건은 읽지 못했어요." else "",
            changed = true,
        )
        failed > 0 -> NaverSyncOutcome("네이버 예약 메일 ${failed}건을 읽지 못했어요. 잠시 후 다시 시도해 주세요.", error = true)
        else -> NaverSyncOutcome("새 예약이 없어요.")
    }
}
