package kr.co.takeaseat.app.data

import java.net.URI
import java.net.URLDecoder
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTest {
    @Test fun `콜백 code·error 를 읽고 다른 주소는 버린다`() {
        assertEquals(AuthDeepLink.Code("a.b-c_d"), AuthDeepLink.parse("tasandroid://auth/callback?code=a.b-c_d"))
        assertEquals(AuthDeepLink.Code("x y"), AuthDeepLink.parse("tasandroid://auth/callback?code=x%20y"))
        assertEquals(AuthDeepLink.Error("no_store"), AuthDeepLink.parse("tasandroid://auth/callback?error=no_store"))
        assertNull(AuthDeepLink.parse("tasios://auth/callback?code=abc")) // iOS 스킴은 우리 것이 아니다
        assertNull(AuthDeepLink.parse("tasandroid://auth/other?code=abc"))
        assertNull(AuthDeepLink.parse("tasandroid://auth/callback?code="))
        assertNull(AuthDeepLink.parse("tasandroid://auth/callback"))
        assertNull(AuthDeepLink.parse("not a uri"))
        assertNull(AuthDeepLink.parse("tasandroid://auth/callback?error=%zz")) // 깨진 인코딩에도 죽지 않는다
        // SNS 계정 추가 연결 결과
        assertEquals(AuthDeepLink.LinkResult("abc.def"), AuthDeepLink.parse("tasandroid://auth/callback?link_result=abc.def"))
        assertNull(AuthDeepLink.parse("tasandroid://auth/callback?link_result="))
        assertEquals(AuthDeepLink.Error("link_expired"), AuthDeepLink.parse("tasandroid://auth/callback?error=link_expired"))
    }

    @Test fun `로그인 주소는 iOS 와 같은 모양에 app=android 를 싣는다`() {
        val url = URI(AppConfig.mobileLoginUrl("N0nce_-", "kakao", "AB12CD"))
        assertEquals("/login", url.path)
        val q = url.rawQuery.split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        assertEquals("/api/mobile-auth/complete?nonce=N0nce_-&app=android", q["callbackUrl"])
        assertEquals("1", q["mobile"])
        assertEquals("kakao", q["provider"])
        assertEquals("AB12CD", q["invite"])
        // 초대코드 없으면 키도 없다
        assertTrue("invite" !in AppConfig.mobileLoginUrl("n", "google", null))
    }

    @Test fun `토큰 가운데 조각에서 계정을 읽는다`() {
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"typ":"access","userId":"u1","storeId":"s1","role":"owner","iat":1,"exp":2}""".toByteArray())
        assertEquals(SessionUser("u1", "s1", "owner"), SessionStore.decodeClaims("h.$payload.sig"))
        assertNull(SessionStore.decodeClaims("garbage"))
    }

    @Test fun `nonce 는 16바이트 base64url 이고 매번 다르다`() {
        val a = SessionStore.makeNonce()
        assertEquals(22, a.length)
        assertTrue(a.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertTrue(a != SessionStore.makeNonce())
    }

    @Test fun `서버 오류 사유 문구와 본문 메시지`() {
        assertEquals("매장이 없습니다. 웹에서 온보딩을 먼저 완료해주세요.", SessionStore.message("no_store"))
        assertEquals("로그인에 실패했습니다. 다시 시도해주세요.", SessionStore.message("010-0000-0000 으로 전화")) // 다른 앱이 보낸 글은 띄우지 않는다
        assertEquals("Nonce mismatch", ApiClient.errorMessage("""{"error":"Nonce mismatch"}"""))
        assertNull(ApiClient.errorMessage("<html>"))
        // 403·404 는 한국어 사유만 살린다
        assertEquals("회원권을 찾을 수 없습니다.", ApiClient.koreanMessage("""{"error":"회원권을 찾을 수 없습니다."}"""))
        assertNull(ApiClient.koreanMessage("""{"error":"Not found"}"""))
    }

    @Test fun `초대코드는 영문·숫자 대문자 6자만`() {
        assertEquals("AB12CD", kr.co.takeaseat.app.ui.login.inviteInput("ab 12cd뮤ㅊ9"))
        assertEquals("", kr.co.takeaseat.app.ui.login.inviteInput("ㅁㄴㅇ"))
    }

    @Test fun `회원탈퇴 오류 문구는 웹과 같다`() {
        assertEquals("오너는 탈퇴할 수 없습니다.", SessionStore.deleteErrorMessage(ApiError.Server(400, "오너는 탈퇴할 수 없습니다.")))
        assertEquals("탈퇴 처리에 실패했습니다.", SessionStore.deleteErrorMessage(ApiError.Server(500, null)))
        assertEquals("탈퇴 처리에 실패했습니다.", SessionStore.deleteErrorMessage(ApiError.Forbidden))
        assertEquals("네트워크 오류가 발생했습니다.", SessionStore.deleteErrorMessage(ApiError.Transport(java.io.IOException())))
        assertNull(SessionStore.deleteErrorMessage(ApiError.Unauthorized))
        assertEquals(listOf(false, true, false, false), listOf("owner", "staff", null, "").map(::isStaff)) // 게스트(null)·권한 못 읽음("")은 멤버가 아니다
    }

    @Test fun `계정 정보 — 이메일 없는 SNS 계정도 읽고 권한은 웹 이름으로`() {
        val me = ApiClient.json.decodeFromString(AccountProfile.serializer(), """{"id":"u1","nickname":"지수","email":null,"role":"owner","storeId":"s"}""")
        assertEquals(AccountProfile("지수", null, "owner"), me)
        assertEquals(listOf("오너", "매니저", "멤버", "없음"), listOf("owner", "manager", "staff", null).map { kr.co.takeaseat.app.ui.settings.roleLabel(it) })
    }
}
