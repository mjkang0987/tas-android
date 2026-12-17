package kr.co.takeaseat.app.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kr.co.takeaseat.app.BuildConfig

/** 서버 주소 — iOS `AppConfig`. 기본 운영, 빌드 때 `-PtasApiBaseUrl=` 로 바꾼다. */
object AppConfig {
    val apiBaseUrl: String = BuildConfig.TAS_API_BASE_URL.trimEnd('/')

    /** 앱으로 돌아오는 주소 — 서버 `mobile-auth/complete` 가 `?code=`·`?error=` 를 붙여 보낸다. */
    const val CALLBACK_SCHEME = "tasandroid"

    /**
     * 모바일 로그인 시작 주소 — iOS `AppConfig.mobileLoginURL` 과 같다. 웹 `/login` 을 열고, 로그인이 끝나면
     * 모바일 브리지(`/api/mobile-auth/complete?nonce=…&app=android`)로 오게 callbackUrl 을 싣는다.
     */
    fun mobileLoginUrl(nonce: String, provider: String?, invite: String?): String {
        val q = buildList {
            add("callbackUrl" to "/api/mobile-auth/complete?nonce=$nonce&app=android")
            add("mobile" to "1")
            if (!provider.isNullOrEmpty()) add("provider" to provider)
            if (!invite.isNullOrEmpty()) add("invite" to invite)
        }.joinToString("&") { (k, v) -> "$k=${java.net.URLEncoder.encode(v, "UTF-8")}" }
        return "$apiBaseUrl/login?$q"
    }
}

/** iOS `APIError`. */
sealed class ApiError(message: String) : Exception(message) {
    object Unauthorized : ApiError("로그인이 필요합니다.")
    object Forbidden : ApiError("권한이 없습니다.")
    object NotFound : ApiError("찾을 수 없습니다.")
    /** [body] — 응답 본문 그대로(409 별명 추천처럼 오류에 실린 값을 읽을 때). */
    class Server(val status: Int, val serverMessage: String?, val body: String? = null) : ApiError(serverMessage ?: "서버 오류가 발생했습니다. ($status)")
    class Transport(cause: Throwable) : ApiError("네트워크 오류가 발생했습니다.") { init { initCause(cause) } }
}

/**
 * 서버 API 호출 — iOS `APIClient`. 토큰이 있으면 Bearer 로 싣는다(서버 `getApiSession` 이 쿠키 대신 읽는다).
 * Bearer 요청이 401 이면 [onUnauthorized] 를 실은 토큰과 함께 부른다 — 토큰이 만료·폐기됐으니(내보낸 직원·탈퇴) 세션이 로그인 화면으로 돌린다.
 * 토큰 없이 보낸 요청(로그인 코드 교환)의 401 은 부르지 않는다.
 */
class ApiClient(private val token: () -> String?, private val baseUrl: String = AppConfig.apiBaseUrl) {
    var onUnauthorized: (sentToken: String) -> Unit = {}

    /** JSON 본문을 보내고 응답 본문을 문자열로 돌려준다. 모델 디코딩은 부르는 쪽이 [json] 으로. */
    suspend fun send(path: String, method: String = "GET", body: String? = null): String = withContext(Dispatchers.IO) {
        val sent = token()
        val conn = try {
            (URL("$baseUrl/$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "application/json")
                sent?.let { setRequestProperty("Authorization", "Bearer $it") }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
        } catch (e: IOException) {
            throw ApiError.Transport(e)
        }
        try {
            val (status, text) = try {
                val code = conn.responseCode
                code to (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            } catch (e: IOException) {
                throw ApiError.Transport(e) // 본문을 읽다 끊겨도 같은 네트워크 오류로
            }
            when (status) {
                in 200..299 -> text
                401 -> { sent?.let(onUnauthorized); throw ApiError.Unauthorized }
                // 서버가 한국어 사유({error})를 주면 그 문구를 살린다(웹은 그대로 보여준다). 'Not found' 같은 영어 코드는 기본 문구로
                403 -> throw koreanMessage(text)?.let { ApiError.Server(status, it) } ?: ApiError.Forbidden
                404 -> throw koreanMessage(text)?.let { ApiError.Server(status, it) } ?: ApiError.NotFound
                else -> throw ApiError.Server(status, errorMessage(text), text)
            }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

        /** 화면에 띄울 실패 문구 — 서버가 준 한국어 사유, 네트워크 실패는 네트워크 문구, 그 밖(영어 코드 등)은 [fallback]. */
        fun userMessage(e: Throwable, fallback: String): String = when (e) {
            is ApiError.Transport -> e.message ?: fallback
            is ApiError.Server -> e.serverMessage?.takeIf { m -> m.any { it in '가'..'힣' } } ?: fallback
            else -> fallback
        }

        internal fun koreanMessage(text: String): String? = errorMessage(text)?.takeIf { m -> m.any { it in '가'..'힣' } }

        /** 서버 오류 본문 `{error}`·`{message}` 꺼내기 — iOS `extractMessage`. */
        internal fun errorMessage(text: String): String? = runCatching {
            val obj = json.parseToJsonElement(text) as JsonObject
            (obj["error"] ?: obj["message"])?.jsonPrimitive?.contentOrNull
        }.getOrNull()
    }
}
