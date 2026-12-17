package kr.co.takeaseat.app.data

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import java.net.URI
import java.net.URLDecoder
import java.util.Base64
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kr.co.takeaseat.app.BuildConfig
import kr.co.takeaseat.app.notify.ReminderScheduler
import kr.co.takeaseat.app.domain.ALREADY_LINKED_MESSAGE
import kr.co.takeaseat.app.domain.AccountLinkSecret
import kr.co.takeaseat.app.domain.CURRENT_TERMS_VERSION
import kr.co.takeaseat.app.domain.NicknameResponse
import kr.co.takeaseat.app.domain.NicknameResult
import kr.co.takeaseat.app.domain.SnsProvider
import kr.co.takeaseat.app.domain.linkErrorMessage

/** 토큰 안의 계정 — iOS `SessionUser`. */
@Serializable
data class SessionUser(val userId: String = "", val storeId: String = "", val role: String = "")

/** GET /api/account/me 의 화면 표시용 — 웹 session.user.name·email. 이메일 없는 SNS 계정도 있다. */
@Serializable
data class AccountProfile(val nickname: String? = null, val email: String? = null, val role: String? = null)

/**
 * SNS 계정 추가 연결 진행 — 브라우저에 다녀오는 동안 화면이 다시 만들어져도 이어지게 세션이 든다.
 * [provider] 연결 중인 SNS(버튼 '처리 중...'), [openUrl] 화면이 열 웹 로그인 창 주소(연 뒤 지운다 — 회전해도 지금 화면이 연다),
 * [linked] 방금 붙은 SNS(화면이 토스트 뒤 지운다), [error] 실패 문구.
 */
data class AccountLinking(val provider: SnsProvider? = null, val openUrl: String? = null, val linked: SnsProvider? = null, val error: String? = null)

/** 회원탈퇴 진행 — 화면이 아니라 세션이 들고 있어 회전·접기로 화면이 다시 만들어져도 이어진다. */
data class AccountDeletion(val loading: Boolean = false, val error: String? = null)

/** 웹 isLoggedInStaff — 오너가 아닌 로그인 계정. 계정이 없으면(게스트) false. */
fun isStaff(role: String?): Boolean = !role.isNullOrEmpty() && role != "owner" // 권한을 못 읽은 토큰으로 오너 화면을 막지 않는다

/** 지금 계정의 권한 — 토큰의 권한, 못 읽었으면 서버(account/me)가 준 권한. 게스트는 null. */
@Composable
fun currentRole(session: SessionStore?): String? {
    val signedIn = session?.state?.collectAsState()?.value as? SessionState.SignedIn
    val profile = session?.profile?.collectAsState()?.value
    return signedIn?.user?.role?.takeIf { it.isNotEmpty() } ?: profile?.role
}

/** 지금 계정의 사용자 id(토큰) — 멤버 목록의 '나'. 게스트·못 읽었으면 null. */
@Composable
fun currentUserId(session: SessionStore?): String? =
    (session?.state?.collectAsState()?.value as? SessionState.SignedIn)?.user?.userId?.takeIf { it.isNotEmpty() }

/** 화면이 매장만 들고 있을 때 — 계정 매장이면 앱 세션의 권한. */
@Composable
fun currentRole(store: TasStore): String? = currentRole(if (store is ServerStore) SessionStore.forApp(LocalContext.current) else null)

sealed interface SessionState {
    data object Loading : SessionState
    data object SignedOut : SessionState
    data object Guest : SessionState
    data class SignedIn(val user: SessionUser, val storeName: String) : SessionState
}

/**
 * 인증 상태 — iOS `SessionStore`. 웹 `/login` 을 Custom Tabs 로 열어 로그인 →
 * `tasandroid://auth/callback?code=` 를 받아 `/api/mobile-auth/exchange` 로 Bearer 토큰 교환 → [TokenStore] 보관.
 */
class SessionStore(
    private val tokens: TokenStore,
    internal val api: ApiClient,
    private val prefs: android.content.SharedPreferences,
    private val hasGuestData: () -> Boolean,
    private val onSignedOut: () -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /** 로그인 중인 provider(버튼에 진행 표시) — 브라우저에 가 있거나 코드를 바꾸는 동안. */
    private val _authenticating = MutableStateFlow<String?>(null)
    val authenticating: StateFlow<String?> = _authenticating.asStateFlow()

    /** 마지막 로그인 실패 문구(사용자 취소는 빼고). 로그인 화면이 띄운다. */
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    /** 로그인한 계정의 별명·이메일 — 로그인 직후와 계정 관리 화면을 열 때 받는다. 받기 전·실패면 null(화면은 '-'). */
    private val _profile = MutableStateFlow<AccountProfile?>(null)
    val profile: StateFlow<AccountProfile?> = _profile.asStateFlow()

    private val _deletion = MutableStateFlow(AccountDeletion())
    val deletion: StateFlow<AccountDeletion> = _deletion.asStateFlow()

    private var exchanging = false

    private val _linking = MutableStateFlow(AccountLinking())
    val linking: StateFlow<AccountLinking> = _linking.asStateFlow()

    // shortcut: 메모리에만 둔다 — 브라우저에 가 있는 사이 프로세스가 죽으면 돌아온 결과를 버린다(다시 누르면 된다). 잦으면 pendingNonce 처럼 저장
    private var linkVerifier: String? = null
    private var confirmingLink = false

    /**
     * 게스트 약관 동의 — 웹 `/consent`. 영구 기록(prefs)은 웹처럼 온보딩을 마칠 때 남기고, 동의만 하고 온보딩을 안 마쳤으면
     * 이번 실행 동안만 유효하다(웹 sessionStorage ack). 다음 실행에 온보딩 전이면 다시 묻는다.
     */
    private val _guestConsented = MutableStateFlow(prefs.getString(KEY_GUEST_TERMS, null) == CURRENT_TERMS_VERSION)
    val guestConsented: StateFlow<Boolean> = _guestConsented.asStateFlow()

    /** 동의하고 시작하기 — [permanent] 면(이미 온보딩을 마친 게스트) 바로 영구 기록. */
    fun agreeGuestTerms(permanent: Boolean) {
        if (permanent) recordGuestTerms()
        _guestConsented.value = true
    }

    /** 웹 clearGuestTermsAgreed — 게스트 데이터를 계정으로 옮기거나 버린 뒤. */
    fun clearGuestTerms() {
        prefs.edit().remove(KEY_GUEST_TERMS).apply()
        _guestConsented.value = false
    }

    /** 웹 setGuestTermsAgreed — 온보딩 완료(서비스 개시) 때. */
    fun recordGuestTerms() {
        prefs.edit().putString(KEY_GUEST_TERMS, CURRENT_TERMS_VERSION).apply()
        _guestConsented.value = true
    }

    init {
        // 쓰는 중 토큰이 만료·폐기되면(401: 내보낸 직원·탈퇴) 이유를 띄우고 로그인 화면으로 — 다시 켤 때까지 기다리지 않는다
        // 토큰은 받은 그 스레드에서 바로 지운다 — 알림 수신기가 이어서 계정 매장으로 알림을 띄우지 않게, 뒤따르는 401 은 한 번만 통과
        api.onUnauthorized = { sent ->
            val state = _state.value
            // 문구는 쓰는 중(로그인 상태)일 때만: 시작 확인·화면 없는 알림 수신기는 말없이 로그인 화면(iOS 와 같다), 정리는 똑같이
            if (claimExpiry(state, { tokens.token }, sent, tokens::clear)) scope.launch { expire(notify = state is SessionState.SignedIn) }
        }
    }

    /** 앱 시작: 토큰이 있으면 매장 조회로 확인, 없으면 게스트를 쓰던 기기는 게스트로, 아니면 로그인 화면. */
    fun bootstrap() {
        if (_state.value != SessionState.Loading) return
        when {
            !BuildConfig.LOGIN_ENABLED -> _state.value = SessionState.Guest
            tokens.token != null -> scope.launch { loadSession() }
            prefs.getBoolean(KEY_GUEST, false) || hasGuestData() -> _state.value = SessionState.Guest
            else -> _state.value = SessionState.SignedOut
        }
    }

    /** 웹 '게스트로 사용하기' — 기기 저장으로 시작. 다음 실행에도 게스트로 연다. */
    fun enterGuest() {
        prefs.edit().putBoolean(KEY_GUEST, true).apply()
        _state.value = SessionState.Guest
    }

    /** 게스트 로그아웃(데이터를 지운 뒤) — 웹처럼 로그인 화면으로. 로그인을 숨긴 빌드에서는 빈 게스트 그대로. */
    fun leaveGuest() {
        // 웹 게스트 로그아웃·동의 안 함 — clearGuestTermsAgreed·clearGuestConsentAck: 다시 게스트로 오면 동의부터
        prefs.edit().remove(KEY_GUEST).apply()
        clearGuestTerms()
        if (BuildConfig.LOGIN_ENABLED) _state.value = SessionState.SignedOut
    }

    /** 게스트 'SNS 계정 연동하기' — 데이터를 두고 로그인 화면으로. 로그인하면 이관, '게스트로 사용하기'면 그대로 돌아온다. */
    fun linkAccount() {
        if (BuildConfig.LOGIN_ENABLED) _state.value = SessionState.SignedOut
    }

    /** 로그인 시작 주소를 만든다 — 부르는 쪽이 Custom Tabs 로 연다. nonce 는 돌아왔을 때 교환에 쓴다. */
    fun beginSignIn(provider: String, invite: String?): String {
        _lastError.value = null
        _authenticating.value = provider
        val nonce = makeNonce().also { tokens.pendingNonce = it }
        return AppConfig.mobileLoginUrl(nonce, provider, invite)
    }

    /** 브라우저에서 앱으로 돌아왔는데 콜백이 없으면(닫기·뒤로) 취소 — iOS canceledLogin 과 같이 오류 없이. */
    fun browserClosed() {
        if (!exchanging) _authenticating.value = null
        // SNS 연결도 콜백 없이 돌아왔으면 취소 — 문구 없이(iOS 사용자 취소와 같다)
        if (linkVerifier != null && !confirmingLink) {
            linkVerifier = null
            _linking.value = AccountLinking()
        }
    }

    /**
     * 웹 SNSLinkingSection 연결하기(앱) — `POST /api/account/link`(Bearer)로 받은 웹 로그인 창 주소를 [linking] openUrl 로 넘긴다(화면이 연다).
     * 돌아온 `link_result` 는 [handleCallback] 이 비밀값과 함께 `link-confirm` 으로 붙인다. 앱 범위에서 돌아 화면이 사라져도 끝난다.
     */
    fun startLink(provider: SnsProvider) {
        if (_linking.value.provider != null || _state.value !is SessionState.SignedIn) return
        val secret = AccountLinkSecret.make()
        _linking.value = AccountLinking(provider = provider)
        val token = tokens.token
        scope.launch {
            try {
                val body = buildJsonObject { put("provider", provider.id); put("app", "android"); put("challenge", secret.challenge) }.toString()
                val path = ApiClient.json.decodeFromString(LinkStart.serializer(), api.send("api/account/link", "POST", body)).url
                if (tokens.token != token || _linking.value.provider != provider) return@launch // 그사이 로그아웃·화면 떠남
                linkVerifier = secret.verifier
                _linking.value = AccountLinking(provider = provider, openUrl = AppConfig.apiBaseUrl + path)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (tokens.token == token && _linking.value.provider == provider) _linking.value = AccountLinking(error = ApiClient.userMessage(e, "연결에 실패했습니다."))
            }
        }
    }

    /** 화면이 웹 로그인 창을 열었다 — 다시 열지 않게. 못 열었으면([opened] false) 취소. */
    fun linkOpened(opened: Boolean) {
        if (opened) _linking.value = _linking.value.copy(openUrl = null) else { browserClosed(); _linking.value = AccountLinking(error = "연결에 실패했습니다.") }
    }

    /** SNS 화면을 떠날 때 — 브라우저를 열기 전(주소 받는 중·아직 안 엶)이면 시작을 거두고, 아니면 지난 결과만 지운다. */
    fun leaveLinkScreen() {
        val l = _linking.value
        if (l.provider != null && !confirmingLink && (linkVerifier == null || l.openUrl != null)) {
            linkVerifier = null
            _linking.value = AccountLinking()
        } else clearLinkResult()
    }

    /** 화면이 성공 토스트를 띄웠거나 새로 시작할 때 지난 결과·문구를 지운다. 진행 중이면 그대로. */
    fun clearLinkResult() {
        if (_linking.value.provider == null) _linking.value = AccountLinking()
    }

    /** `link_result`·`error=link_*` 콜백 — 이 앱이 시작한 연결일 때만 비밀값과 함께 붙인다. */
    private fun handleLinkCallback(link: AuthDeepLink) {
        val verifier = linkVerifier ?: run {
            // 브라우저에 가 있는 사이 앱이 다시 시작돼 비밀값을 잃었거나 시작하지 않은 콜백 — 붙이지 않고 다시 하라고만(고정 문구)
            // 진행 중(확인 중·주소 받는 중)이면 덮어쓰지 않는다 — 겹친 콜백이나 다른 앱이 보낸 주소
            if (link is AuthDeepLink.LinkResult && _linking.value.provider == null && !confirmingLink) _linking.value = AccountLinking(error = LINK_LOST_MESSAGE)
            return
        }
        linkVerifier = null
        val provider = _linking.value.provider
        if (link is AuthDeepLink.Error) {
            _linking.value = AccountLinking(error = linkErrorMessage(link.reason))
            return
        }
        val result = (link as? AuthDeepLink.LinkResult)?.result ?: return
        confirmingLink = true
        val token = tokens.token
        scope.launch {
            try {
                val body = buildJsonObject { put("result", result); put("verifier", verifier) }.toString()
                api.send("api/account/link-confirm", "POST", body)
                if (tokens.token == token) _linking.value = AccountLinking(linked = provider)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // 409 — 다른 사용자에게 이미 붙은 SNS(웹은 병합 창, 앱은 안내만)
                val msg = if ((e as? ApiError.Server)?.status == 409) ALREADY_LINKED_MESSAGE else ApiClient.userMessage(e, "연결에 실패했습니다.")
                if (tokens.token == token) _linking.value = AccountLinking(error = msg)
            } finally {
                confirmingLink = false
            }
        }
    }

    /**
     * 웹 mypage handleSaveNickname — `PATCH /api/user/nickname`. 저장되면 [profile] 을 바로 바꿔 설정 머리·왼쪽 메뉴 이름도 바뀐다.
     * 409 면 서버가 고른 추천 별명.
     */
    suspend fun updateNickname(nickname: String): NicknameResult {
        val token = tokens.token
        return try {
            val body = buildJsonObject { put("nickname", nickname) }.toString()
            val saved = ApiClient.json.decodeFromString(NicknameResponse.serializer(), api.send("api/user/nickname", "PATCH", body)).nickname ?: nickname
            if (tokens.token == token) _profile.value = (_profile.value ?: AccountProfile()).copy(nickname = saved)
            NicknameResult.Saved(saved)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val server = e as? ApiError.Server
            if (server?.status == 409) {
                val suggestions = runCatching { ApiClient.json.decodeFromString(NicknameResponse.serializer(), server.body.orEmpty()).suggestions }.getOrDefault(emptyList())
                NicknameResult.Duplicate(suggestions)
            } else {
                NicknameResult.Failed(ApiClient.userMessage(e, "오류가 발생했습니다."))
            }
        }
    }

    /** `tasandroid://auth/callback?code=…|error=…` 처리. 우리 콜백이 아니면 false. */
    fun handleCallback(uri: String): Boolean {
        val link = AuthDeepLink.parse(uri) ?: return false
        // SNS 계정 추가 연결의 결과 — 로그인한 채로 온다(로그인 콜백과 같은 주소)
        if (link is AuthDeepLink.LinkResult || (link is AuthDeepLink.Error && link.reason.startsWith("link_"))) {
            // 앱이 다시 시작된 직후(Loading)도 받는다 — 비밀값이 없어 안내만 남는다
            if (_state.value !is SessionState.SignedOut) handleLinkCallback(link)
            return true
        }
        // 로그인 화면에서 시작한 로그인이 없으면(오래된·다른 앱이 보낸 콜백) 버린다. 스킴은 어느 앱이든 부를 수 있다
        if (_state.value != SessionState.SignedOut) return true
        val nonce = tokens.pendingNonce ?: return true
        tokens.pendingNonce = null // 한 번만 — 같은 콜백이 다시 와도 두 번 바꾸지 않는다
        when (link) {
            is AuthDeepLink.Error -> { _authenticating.value = null; _lastError.value = message(link.reason) }
            is AuthDeepLink.LinkResult -> Unit // 위에서 걸렀다
            is AuthDeepLink.Code -> {
                exchanging = true
                // 브라우저에 가 있는 사이 프로세스가 죽었다 돌아오면 진행 표시가 없다 — 버튼을 막아 두 번 시작하지 않게
                if (_authenticating.value == null) _authenticating.value = ""
                scope.launch {
                    try {
                        val body = ApiClient.json.encodeToString(ExchangeBody.serializer(), ExchangeBody(link.code, nonce))
                        val resp = ApiClient.json.decodeFromString(ExchangeResponse.serializer(), api.send("api/mobile-auth/exchange", "POST", body))
                        tokens.save(resp.accessToken)
                        loadSession(fromSignIn = true)
                    } catch (e: Exception) { // 해석 실패·Keystore 오류도 — 잡지 않으면 앱이 죽는다(iOS 는 모든 오류를 받는다)
                        _lastError.value = if (e is ApiError && e !is ApiError.Unauthorized) e.message else "로그인에 실패했습니다. 다시 시도해주세요."
                    } finally {
                        exchanging = false
                        _authenticating.value = null
                    }
                }
            }
        }
        return true
    }

    fun signOut() {
        tokens.clear()
        _profile.value = null
        _deletion.value = AccountDeletion()
        linkVerifier = null
        _linking.value = AccountLinking()
        onSignedOut() // 계정 매장 캐시를 기기에 남기지 않는다
        _state.value = SessionState.SignedOut
    }

    /** 토큰이 서버에서 거부됐다 — 로그아웃과 같이 정리(계정 캐시·알람)하고, [notify] 면 로그인 화면에 이유. 게스트 데이터는 건드리지 않는다. */
    private fun expire(notify: Boolean) {
        signOut()
        if (notify) _lastError.value = EXPIRED_MESSAGE
    }

    /** 별명·이메일 다시 받기 — 웹 mypage 는 세션에서 읽는다. 실패하면 받아 둔 값을 그대로(화면엔 '-'). */
    fun refreshProfile() {
        if (_state.value !is SessionState.SignedIn) return
        val token = tokens.token
        scope.launch {
            try {
                val me = ApiClient.json.decodeFromString(AccountProfile.serializer(), api.send("api/account/me"))
                if (tokens.token == token) _profile.value = me // 받는 사이 로그아웃·다른 계정이면 버린다
            } catch (_: Exception) {}
        }
    }

    /**
     * 웹 AccountDeleteModal — DELETE /api/account/delete 뒤 로그아웃(오너면 서버가 매장 데이터까지 지운다).
     * 실패하면 [deletion] 에 문구 — 서버가 준 문구, 없으면 웹 기본 문구. 앱 범위에서 돌려 화면이 사라져도 끝까지 간다.
     */
    fun deleteAccount() {
        if (_deletion.value.loading) return
        _deletion.value = AccountDeletion(loading = true)
        val token = tokens.token
        scope.launch {
            try {
                api.send("api/account/delete", "DELETE")
                if (tokens.token == token) signOut() // 그사이 로그아웃·다른 계정 로그인이면 그 세션을 건드리지 않는다
            } catch (e: Exception) { // 401 이면 문구 없이 — onUnauthorized 가 로그인 화면으로
                if (tokens.token == token) _deletion.value = AccountDeletion(error = if (e is ApiError) deleteErrorMessage(e) else DELETE_FAILED)
            }
        }
    }

    /** 탈퇴 확인창을 닫거나 다시 입력하면 지난 오류를 지운다. */
    fun clearDeletionError() {
        if (!_deletion.value.loading) _deletion.value = AccountDeletion()
    }

    /** 계정 매장을 처음 받지 못했다(네트워크 등) — loadSession 실패와 같이 이유를 띄우고 로그인 화면, 토큰은 남긴다. */
    fun loadFailed(message: String) {
        if (_state.value !is SessionState.SignedIn) return // 401 로 이미 로그아웃했다 — 이유 문구를 덮지 않게
        _profile.value = null
        _deletion.value = AccountDeletion()
        onSignedOut() // 계정 캐시·이관 창을 다음 로그인(다른 계정일 수 있다)에 남기지 않는다
        _lastError.value = message
        _state.value = SessionState.SignedOut
    }

    /** 토큰으로 매장을 조회해 세션 확정 — iOS `loadSession`. 401 이면 토큰을 버리고, 그 밖의 오류도 로그인 화면(토큰은 남겨 다음에 다시). */
    private suspend fun loadSession(fromSignIn: Boolean = false) {
        try {
            val store = ApiClient.json.decodeFromString(StoreName.serializer(), api.send("api/store"))
            val token = tokens.token ?: return // 받는 사이 다른 요청(알림 수신기)의 401 로 토큰이 지워졌다: 그쪽이 로그인 화면으로
            val user = decodeClaims(token) ?: SessionUser()
            prefs.edit().remove(KEY_GUEST).apply() // 웹 clearGuestEntryResolved — 로그아웃하면 게스트가 아니라 로그인 화면으로(게스트 데이터가 남았으면 게스트로)
            _state.value = SessionState.SignedIn(user, store.storeName)
        } catch (e: Exception) { // 공용 와이파이 로그인 페이지처럼 200 인데 JSON 이 아니어도 죽지 않고 로그인 화면으로
            // 저장된 토큰이 거부됐다(꺼 둔 사이 내보냄·탈퇴) — onUnauthorized 가 계정 캐시·알람까지 정리한다(문구 없이, iOS 와 같다)
            if (e is ApiError.Unauthorized && !fromSignIn && tokens.token == null) return
            if (e is ApiError.Unauthorized) tokens.clear()
            // 그 밖(네트워크 등)도 왜 로그인 화면인지 알린다. 토큰은 남겨 다음 실행에 다시 확인
            _lastError.value = (e as? ApiError)?.message ?: "서버 응답을 확인하지 못했습니다. 잠시 뒤 다시 시도해주세요."
            _state.value = SessionState.SignedOut
        }
    }

    @Serializable private data class ExchangeBody(val code: String, val nonce: String)
    @Serializable private data class ExchangeResponse(val accessToken: String)
    @Serializable private data class LinkStart(val url: String) // POST /api/account/link 응답 — 서버 기준 경로
    @Serializable private data class StoreName(val storeName: String = "") // GET /api/store 응답의 매장 이름 키

    companion object {
        private const val KEY_GUEST = "guest"
        private const val KEY_GUEST_TERMS = "guestTermsVersion"
        internal const val DELETE_FAILED = "탈퇴 처리에 실패했습니다."
        /** 쓰는 중 토큰이 401 — iOS 와 같은 문구. */
        internal const val EXPIRED_MESSAGE = "로그인이 만료됐어요. 다시 로그인해 주세요."

        /**
         * 401 을 받은 Bearer 요청이 지금 저장된 그 토큰일 때만 로그아웃을 맡는다(토큰을 지우고 true) — 여러 요청이 한꺼번에 401 이어도 하나만.
         * 로그인 화면(SignedOut: 코드 교환·로그인 직후 확인)·이미 로그아웃함·그사이 다른 계정으로 바꾼 뒤 늦게 온 응답은 뺀다.
         * 시작 확인(Loading)과 화면 없는 알림 수신기(Loading)는 맡는다.
         */
        internal fun claimExpiry(state: SessionState, current: () -> String?, sent: String, clear: () -> Unit): Boolean = synchronized(this) {
            if (state is SessionState.SignedOut || state is SessionState.Guest || current() != sent) return false
            clear()
            true
        }
        internal const val LINK_LOST_MESSAGE = "연결이 끝나지 않았습니다. 다시 시도해 주세요."

        /** 웹 AccountDeleteModal 오류 문구 — 서버 `{error}`, 없으면 기본 문구, 연결 실패는 네트워크 문구. 401 은 null(로그인 화면으로 간다). */
        internal fun deleteErrorMessage(e: ApiError): String? = when (e) {
            is ApiError.Unauthorized -> null
            is ApiError.Transport -> e.message
            is ApiError.Server -> e.serverMessage ?: DELETE_FAILED
            else -> DELETE_FAILED
        }

        @Volatile private var instance: SessionStore? = null

        fun forApp(context: Context): SessionStore = instance ?: synchronized(this) {
            instance ?: run {
                val app = context.applicationContext
                val tokens = TokenStore(app)
                val guest = GuestStore.forApp(app)
                SessionStore(
                    tokens, ApiClient({ tokens.token }), app.getSharedPreferences("session", Context.MODE_PRIVATE),
                    hasGuestData = { guest.snapshot.value.let { it.onboarded || it.reservations.isNotEmpty() || it.customers.isNotEmpty() } },
                    onSignedOut = {
                        ServerStore.forApp(app).clear()
                        GuestMigration.forApp(app).reset()
                        ReminderScheduler.sync(app, force = true) // 알람(예약·전날 안내)을 지금 매장(게스트) 기준으로 다시: 지난 계정 설정으로 울리지 않게
                        ReminderScheduler.cancelNoticeNotifications(app) // 떠 있는 지난 계정 안내 알림도 거둔다
                    },
                ).also { instance = it }
            }
        }

        /** 16바이트 무작위, base64url(패딩 없음) — iOS `makeNonce`. */
        internal fun makeNonce(): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also(SecureRandom()::nextBytes))

        /** 토큰 가운데 조각(JWT payload)의 userId·storeId·role. 서명 확인은 서버 몫이고 여기선 화면 표시용. */
        internal fun decodeClaims(token: String): SessionUser? = runCatching {
            val payload = token.split('.')[1]
            ApiClient.json.decodeFromString(SessionUser.serializer(), String(Base64.getUrlDecoder().decode(payload), Charsets.UTF_8))
        }.getOrNull()

        /** 서버 콜백 오류 사유 문구 — iOS `message(for:)`. */
        internal fun message(reason: String): String = when (reason) {
            "no_store" -> "매장이 없습니다. 웹에서 온보딩을 먼저 완료해주세요."
            // 그 밖의 사유는 서버가 보내지 않는다 — 다른 앱이 보낸 글을 그대로 띄우지 않게 고정 문구
            else -> "로그인에 실패했습니다. 다시 시도해주세요."
        }
    }
}

/** `tasandroid://auth/callback?code=…|link_result=…|error=…` 해석 — iOS `AuthDeepLink`. */
sealed interface AuthDeepLink {
    data class Code(val code: String) : AuthDeepLink
    data class Error(val reason: String) : AuthDeepLink
    /** SNS 계정 추가 연결의 SNS 로그인 끝 — 앱이 비밀값으로 확인해야 붙는다(토큰은 그대로). */
    data class LinkResult(val result: String) : AuthDeepLink

    companion object {
        fun parse(raw: String): AuthDeepLink? = runCatching { parseOrThrow(raw) }.getOrNull() // 깨진 %인코딩도 null

        private fun parseOrThrow(raw: String): AuthDeepLink? {
            val uri = URI(raw)
            if (uri.scheme != AppConfig.CALLBACK_SCHEME || uri.host != "auth" || uri.path != "/callback") return null
            val query = uri.rawQuery.orEmpty().split('&').mapNotNull {
                val (k, v) = it.split('=', limit = 2).takeIf { p -> p.size == 2 } ?: return@mapNotNull null
                k to URLDecoder.decode(v, "UTF-8")
            }.toMap()
            query["link_result"]?.takeIf { it.isNotEmpty() }?.let { return LinkResult(it) }
            query["code"]?.takeIf { it.isNotEmpty() }?.let { return Code(it) }
            query["error"]?.takeIf { it.isNotEmpty() }?.let { return Error(it) }
            return null
        }
    }
}
