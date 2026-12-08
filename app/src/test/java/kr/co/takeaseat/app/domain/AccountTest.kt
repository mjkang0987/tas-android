package kr.co.takeaseat.app.domain

import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import kr.co.takeaseat.app.data.ApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountTest {
    @Test fun `연결 비밀값 — verifier 는 43자 base64url, challenge 는 그 SHA-256 base64url(서버 linkChallengeMatches 와 같다)`() {
        val s = AccountLinkSecret.make()
        assertEquals(43, s.verifier.length)
        assertTrue(s.verifier.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        val expected = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(s.verifier.toByteArray()))
        assertEquals(expected, s.challenge)
        assertEquals(43, s.challenge.length)
        assertTrue(s.verifier != AccountLinkSecret.make().verifier)
        // RFC 7636 부록 B 예시
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", AccountLinkSecret("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk").challenge)
    }

    @Test fun `마지막 하나는 해제 못 하고 콜백 오류 문구는 웹·iOS 와 같다`() {
        assertFalse(canUnlink(listOf(LinkedAccount("kakao"))))
        assertFalse(canUnlink(emptyList()))
        assertTrue(canUnlink(listOf(LinkedAccount("kakao"), LinkedAccount("google"))))
        assertEquals("연결 시간이 지났습니다. 다시 시도해 주세요.", linkErrorMessage("link_expired"))
        assertEquals("연동 중 오류가 발생했습니다.", linkErrorMessage("link_failed"))
        assertEquals(listOf("google", "kakao", "naver"), SnsProvider.entries.map { it.id }) // 웹 PROVIDERS 차례
        assertNull(SnsProvider.of("apple"))
    }

    @Test fun `별명 — 2자 미만 막고, 20자(UTF-16)에서 자르며 이모지 반쪽은 남기지 않는다`() {
        assertEquals("닉네임은 2자 이상 입력해 주세요.", nicknameInputError(" 가 "))
        assertNull(nicknameInputError("가나"))
        assertEquals("가".repeat(20), clampNickname("가".repeat(25)))
        assertEquals("가".repeat(19), clampNickname("가".repeat(19) + "😀")) // 😀 는 2칸 — 반쪽이면 뺀다
        assertEquals("가".repeat(18) + "😀", clampNickname("가".repeat(18) + "😀가"))
        assertEquals("abc", clampNickname("abc"))
    }

    @Test fun `별명 409 응답의 추천 목록을 읽는다`() {
        val r = ApiClient.json.decodeFromString(NicknameResponse.serializer(), """{"error":"duplicate","suggestions":["지수001","빠른고래123"]}""")
        assertEquals(listOf("지수001", "빠른고래123"), r.suggestions)
        assertEquals("지수", ApiClient.json.decodeFromString(NicknameResponse.serializer(), """{"nickname":"지수"}""").nickname)
    }

    @Test fun `초대코드 — 쓸 수 있는지·남은 시간·링크는 웹과 같다`() {
        val now = Instant.parse("2026-12-08T03:00:00Z")
        val inv = ApiClient.json.decodeFromString(StoreInvite.serializer(),
            """{"id":"i1","code":"AB12CD","role":"staff","expiresAt":"2026-12-08T06:12:30.000Z","usedAt":null,"createdAt":"x","usedByUser":null}""")
        assertTrue(inv.isActive(now))
        assertEquals("3시간 12분 남음", inviteExpiryLabel(inv.expiresInstant(), now))
        assertEquals("45분 남음", inviteExpiryLabel(Instant.parse("2026-12-08T03:45:59Z"), now))
        assertEquals("만료됨", inviteExpiryLabel(now, now))
        assertEquals("만료됨", inviteExpiryLabel(null, now))
        assertFalse(inv.copy(expiresAt = "2026-12-08T02:59:59Z").isActive(now))
        assertFalse(inv.copy(expiresAt = "깨짐").isActive(now))
        val used = inv.copy(usedAt = "2026-12-08T01:00:00Z", usedByUser = StoreInvite.UsedBy("민수"))
        assertFalse(used.isActive(now))
        assertEquals("사용됨 (민수)", used.usedLabel())
        assertEquals("사용됨", used.copy(usedByUser = null).usedLabel())
        assertEquals("만료됨", inv.usedLabel())
        assertEquals("https://takeaseat.co.kr/login?invite=AB12CD", inviteLink("https://takeaseat.co.kr/", "AB12CD"))
    }

    @Test fun `멤버 목록 — 이메일 없는 계정도 읽는다`() {
        val m = ApiClient.json.decodeFromString(StoreMember.serializer(), """{"id":"m1","role":"manager","user":{"id":"u2","nickname":"민수","email":null}}""")
        assertEquals("manager", m.role)
        assertNull(m.user.email)
        assertEquals(listOf("owner", "manager", "staff"), MEMBER_ROLE_OPTIONS.map { it.first })
    }

    @Test fun `화면 문구 — 서버 한국어 사유는 그대로, 영어 코드·네트워크는 정한 문구`() {
        assertEquals("마지막으로 연결된 계정은 해제할 수 없습니다.", ApiClient.userMessage(kr.co.takeaseat.app.data.ApiError.Server(400, "마지막으로 연결된 계정은 해제할 수 없습니다."), "x"))
        assertEquals("연결에 실패했습니다.", ApiClient.userMessage(kr.co.takeaseat.app.data.ApiError.Server(400, "Invalid provider"), "연결에 실패했습니다."))
        assertEquals("네트워크 오류가 발생했습니다.", ApiClient.userMessage(kr.co.takeaseat.app.data.ApiError.Transport(java.io.IOException()), "x"))
        assertEquals("x", ApiClient.userMessage(kr.co.takeaseat.app.data.ApiError.Forbidden, "x"))
    }
}
