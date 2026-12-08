package kr.co.takeaseat.app.domain

import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import kotlinx.serialization.Serializable

// 계정·매장 멤버 — 웹 `SNSLinkingSection`·`MemberSection`·`mypage` 의 타입·판정 이식(iOS `Account.swift` 와 같다).

/** GET /api/account/linked 한 줄. */
@Serializable
data class LinkedAccount(val provider: String = "", val createdAt: String = "")

/** 웹 `PROVIDERS` — 차례·이름·점 색(채움·테두리). */
enum class SnsProvider(val id: String, val label: String, val dotFill: String, val dotBorder: String) {
    Google("google", "Google", "#FFFFFF", "#DDDDDD"),
    Kakao("kakao", "Kakao", "#FEE500", "#FEE500"),
    Naver("naver", "Naver", "#03C75A", "#03C75A"),
    ;

    companion object {
        fun of(id: String?): SnsProvider? = entries.firstOrNull { it.id == id }
    }
}

/** 웹 '연결 해제' — 마지막 하나는 창도 띄우지 않고 막는다(로그인 수단이 없어지지 않게). */
fun canUnlink(linked: List<LinkedAccount>): Boolean = linked.size > 1

const val LAST_ACCOUNT_UNLINK_MESSAGE = "로그인 수단 유지를 위해 마지막 계정은 해제할 수 없습니다."

/** SNS 연결 콜백 오류 사유 문구 — 시작 표가 지난 경우만 따로, 나머지는 웹 기본 문구(iOS 와 같다). */
fun linkErrorMessage(reason: String): String =
    if (reason == "link_expired") "연결 시간이 지났습니다. 다시 시도해 주세요." else "연동 중 오류가 발생했습니다."

const val ALREADY_LINKED_MESSAGE = "이미 다른 계정에 연결된 SNS입니다." // 웹 AUTH_ERROR_MESSAGES.OAuthAccountNotLinked

/**
 * SNS 연결을 이 앱에 묶는 비밀값 — PKCE S256. 서버엔 [challenge] 만 보내고, 웹 로그인 창이 돌려준 결과를 붙일 때
 * [verifier] 를 보낸다(`/api/account/link-confirm`). 연결 주소가 남의 브라우저에서 열려도 verifier 가 없으면 붙지 않는다.
 */
data class AccountLinkSecret(val verifier: String) {
    val challenge: String
        get() = base64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    companion object {
        /** 32바이트 암호용 난수 → base64url 43자. */
        fun make() = AccountLinkSecret(base64url(ByteArray(32).also(SecureRandom()::nextBytes)))
        private fun base64url(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}

// ── 별명 ──

const val NICKNAME_MAX = 20

/** 웹 input maxLength=20 — 앞에서부터 20(UTF-16 단위, 서버 길이와 같다)이 넘지 않게. 이모지 반쪽은 남기지 않는다. */
fun clampNickname(value: String): String {
    if (value.length <= NICKNAME_MAX) return value
    val cut = if (Character.isHighSurrogate(value[NICKNAME_MAX - 1])) NICKNAME_MAX - 1 else NICKNAME_MAX
    return value.substring(0, cut)
}

/** 웹 handleSaveNickname 앞 검사 — 다듬어 2자 미만이면 문구, 통과면 null. 20자 넘는 것은 입력에서 막는다(서버도 막는다). */
fun nicknameInputError(input: String): String? = if (input.trim().length < 2) "닉네임은 2자 이상 입력해 주세요." else null

/** PATCH /api/user/nickname 응답 본문(성공 `{nickname}`·409 `{error, suggestions}`). */
@Serializable
data class NicknameResponse(val nickname: String? = null, val error: String? = null, val suggestions: List<String> = emptyList())

/** 별명 저장 결과 — 웹 handleSaveNickname 의 세 갈래. */
sealed interface NicknameResult {
    data class Saved(val nickname: String) : NicknameResult
    data class Duplicate(val suggestions: List<String>) : NicknameResult
    data class Failed(val message: String) : NicknameResult
}

// ── 멤버·초대코드 ──

/** 웹 MemberSection ROLE_OPTIONS — 고르는 칸 차례. */
val MEMBER_ROLE_OPTIONS = listOf("owner" to "오너", "manager" to "매니저", "staff" to "멤버")

@Serializable
data class StoreMember(val id: String = "", val role: String = "", val user: MemberUser = MemberUser()) {
    @Serializable
    data class MemberUser(val id: String = "", val nickname: String = "", val email: String? = null)
}

@Serializable
data class StoreInvite(
    val id: String = "",
    val code: String = "",
    val role: String = "",
    val expiresAt: String = "",
    val usedAt: String? = null,
    val createdAt: String = "",
    val usedByUser: UsedBy? = null,
) {
    @Serializable
    data class UsedBy(val nickname: String = "")

    /** 웹 activeInvites — 안 쓰였고 아직 안 끝난 코드. 날짜를 못 읽으면 끝난 것으로. */
    fun isActive(now: Instant = Instant.now()): Boolean = usedAt == null && expiresInstant()?.isAfter(now) == true

    fun expiresInstant(): Instant? = runCatching { Instant.parse(expiresAt) }.getOrNull()

    /** 사용/만료 카드 오른쪽 — 웹 '사용됨 (별명)' · '만료됨'. */
    fun usedLabel(): String = if (usedAt != null) "사용됨" + (usedByUser?.let { " (${it.nickname})" } ?: "") else "만료됨"
}

/** 웹 formatExpiry — "3시간 12분 남음" · "45분 남음" · "만료됨". */
fun inviteExpiryLabel(expires: Instant?, now: Instant = Instant.now()): String {
    val diff = expires?.let { it.epochSecond - now.epochSecond } ?: return "만료됨"
    if (diff <= 0) return "만료됨"
    val hours = diff / 3600
    val minutes = (diff % 3600) / 60
    return if (hours > 0) "${hours}시간 ${minutes}분 남음" else "${minutes}분 남음"
}

/** 웹 buildInviteLink — 받는 사람이 코드를 입력하지 않아도 매장에 합류하는 로그인 주소. */
fun inviteLink(origin: String, code: String): String = "${origin.trimEnd('/')}/login?invite=$code"
