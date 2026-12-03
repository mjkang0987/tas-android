package kr.co.takeaseat.app.data

import android.content.Context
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
import kotlinx.serialization.Serializable
import kr.co.takeaseat.app.BuildConfig

/** 토큰 안의 계정 — iOS `SessionUser`. */
@Serializable
data class SessionUser(val userId: String = "", val storeId: String = "", val role: String = "staff")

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
    private val api: ApiClient,
    private val prefs: android.content.SharedPreferences,
    private val hasGuestData: () -> Boolean,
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

    private var exchanging = false

    init {
        // 쓰는 중 토큰이 만료·폐기되면(401) 로그인 화면으로 — iOS 는 다음 실행 때 알아채지만 기다릴 이유가 없다
        api.onUnauthorized = { scope.launch { if (tokens.token != null) signOut() } }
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
    }

    /** `tasandroid://auth/callback?code=…|error=…` 처리. 우리 콜백이 아니면 false. */
    fun handleCallback(uri: String): Boolean {
        val link = AuthDeepLink.parse(uri) ?: return false
        if (_state.value != SessionState.SignedOut) return true // 로그인 화면이 아닐 때 온 오래된 콜백은 버린다
        val nonce = tokens.pendingNonce
        tokens.pendingNonce = null // 한 번만 — 같은 콜백이 다시 와도 두 번 바꾸지 않는다
        when (link) {
            is AuthDeepLink.Error -> { _authenticating.value = null; _lastError.value = message(link.reason) }
            is AuthDeepLink.Code -> {
                if (nonce == null) { _authenticating.value = null; _lastError.value = "로그인을 다시 시도해주세요."; return true }
                exchanging = true
                scope.launch {
                    try {
                        val body = ApiClient.json.encodeToString(ExchangeBody.serializer(), ExchangeBody(link.code, nonce))
                        val resp = ApiClient.json.decodeFromString(ExchangeResponse.serializer(), api.send("api/mobile-auth/exchange", "POST", body))
                        tokens.save(resp.accessToken)
                        loadSession(fromSignIn = true)
                    } catch (e: ApiError) {
                        _lastError.value = if (e is ApiError.Unauthorized) "로그인에 실패했습니다. 다시 시도해주세요." else e.message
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
        _state.value = SessionState.SignedOut
    }

    /** 토큰으로 매장을 조회해 세션 확정 — iOS `loadSession`. 401 이면 토큰을 버리고, 그 밖의 오류도 로그인 화면(토큰은 남겨 다음에 다시). */
    private suspend fun loadSession(fromSignIn: Boolean = false) {
        try {
            val store = ApiClient.json.decodeFromString(StoreName.serializer(), api.send("api/store"))
            val user = tokens.token?.let(::decodeClaims) ?: SessionUser()
            _state.value = SessionState.SignedIn(user, store.storeName)
        } catch (e: ApiError) {
            if (e is ApiError.Unauthorized) tokens.clear()
            if (fromSignIn) _lastError.value = e.message
            _state.value = SessionState.SignedOut
        }
    }

    @Serializable private data class ExchangeBody(val code: String, val nonce: String)
    @Serializable private data class ExchangeResponse(val accessToken: String)
    @Serializable private data class StoreName(val storeName: String = "") // GET /api/store 응답의 매장 이름 키

    companion object {
        private const val KEY_GUEST = "guest"

        @Volatile private var instance: SessionStore? = null

        fun forApp(context: Context): SessionStore = instance ?: synchronized(this) {
            instance ?: run {
                val app = context.applicationContext
                val tokens = TokenStore(app)
                val guest = GuestStore.forApp(app)
                SessionStore(tokens, ApiClient(tokens), app.getSharedPreferences("session", Context.MODE_PRIVATE)) {
                    guest.snapshot.value.let { it.onboarded || it.reservations.isNotEmpty() || it.customers.isNotEmpty() }
                }.also { instance = it }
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
            "no_session" -> "로그인에 실패했습니다. 다시 시도해주세요."
            else -> "로그인 오류: $reason"
        }
    }
}

/** `tasandroid://auth/callback` 해석 — iOS `AuthDeepLink`. */
sealed interface AuthDeepLink {
    data class Code(val code: String) : AuthDeepLink
    data class Error(val reason: String) : AuthDeepLink

    companion object {
        fun parse(raw: String): AuthDeepLink? {
            val uri = runCatching { URI(raw) }.getOrNull() ?: return null
            if (uri.scheme != AppConfig.CALLBACK_SCHEME || uri.host != "auth" || uri.path != "/callback") return null
            val query = uri.rawQuery.orEmpty().split('&').mapNotNull {
                val (k, v) = it.split('=', limit = 2).takeIf { p -> p.size == 2 } ?: return@mapNotNull null
                k to URLDecoder.decode(v, "UTF-8")
            }.toMap()
            query["code"]?.takeIf { it.isNotEmpty() }?.let { return Code(it) }
            query["error"]?.takeIf { it.isNotEmpty() }?.let { return Error(it) }
            return null
        }
    }
}
