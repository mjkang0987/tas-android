package kr.co.takeaseat.app.data

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 401 이면 로그아웃 — 공용 [ApiClient] 가 실은 토큰을 넘기고, [SessionStore.shouldExpire] 가 한 번만 고른다. */
class UnauthorizedTest {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex -> ex.sendResponseHeaders(401, -1); ex.close() } // 모든 요청 401(내보낸 직원·탈퇴)
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val user = SessionState.SignedIn(SessionUser("u1", "s1", "staff"), "가게")

    @After fun stop() = server.stop(0)

    private fun call(api: ApiClient, path: String) = runCatching { runBlocking { api.send(path) } }.exceptionOrNull()

    @Test fun `401이면 여러 요청이 한꺼번에 받아도 로그아웃은 한 번`() = runBlocking {
        var state: SessionState = user
        var token: String? = "T1"
        var signOuts = 0
        val api = ApiClient({ token }, base)
        api.onUnauthorized = { sent ->
            synchronized(this@UnauthorizedTest) {
                if (SessionStore.shouldExpire(state, token, sent)) { signOuts++; token = null; state = SessionState.SignedOut }
            }
        }
        val errors = (1..5).map { async { runCatching { api.send("api/reservations?m=$it") }.exceptionOrNull() } }.awaitAll()
        assertTrue(errors.all { it === ApiError.Unauthorized })
        assertEquals(1, signOuts)
        assertEquals(SessionState.SignedOut, state)
        call(api, "api/store") // 로그아웃 뒤 늦게 온 요청도 다시 로그아웃하지 않는다
        assertEquals(1, signOuts)
    }

    @Test fun `로그인 요청의 401은 로그아웃하지 않는다`() {
        val sent = mutableListOf<String>()
        // 코드 교환: 토큰 없이 보낸다 — 콜백 자체를 부르지 않는다
        val noToken = ApiClient({ null }, base).apply { onUnauthorized = { sent += it } }
        assertTrue(call(noToken, "api/mobile-auth/exchange") === ApiError.Unauthorized)
        assertEquals(emptyList<String>(), sent)
        // 지난 실패로 남은 토큰을 실은 교환·시작 확인(로그인 화면·불러오는 중)은 세션이 거른다
        assertFalse(SessionStore.shouldExpire(SessionState.SignedOut, "OLD", "OLD"))
        assertFalse(SessionStore.shouldExpire(SessionState.Loading, "OLD", "OLD"))
        assertFalse(SessionStore.shouldExpire(SessionState.Guest, null, "OLD"))
    }

    @Test fun `다른 계정으로 바꾼 뒤 늦게 온 옛 토큰의 401은 지금 계정을 내보내지 않는다`() {
        assertFalse(SessionStore.shouldExpire(user, "NEW", "OLD"))
        assertTrue(SessionStore.shouldExpire(user, "NEW", "NEW"))
    }

    @Test fun `만료 문구는 iOS 와 같다`() {
        assertEquals("로그인이 만료됐어요. 다시 로그인해 주세요.", SessionStore.EXPIRED_MESSAGE)
    }
}
