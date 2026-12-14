package kr.co.takeaseat.app.domain

import kotlinx.serialization.json.JsonObject
import kr.co.takeaseat.app.data.ApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NaverSyncTest {
    private val item = JsonObject(emptyMap())
    private fun result(synced: Int = 0, cancelled: Int = 0, errors: Int = 0, error: String? = null) =
        NaverSyncResult(error, List(synced) { item }, List(cancelled) { item }, List(errors) { "e" })

    @Test fun `버튼은 계정 매장 오너가 연동했을 때만`() {
        assertTrue(showNaverSyncButton(isAccount = true, role = "owner", connected = true))
        assertFalse(showNaverSyncButton(isAccount = false, role = null, connected = false)) // 게스트
        assertFalse(showNaverSyncButton(isAccount = true, role = "manager", connected = true))
        assertFalse(showNaverSyncButton(isAccount = true, role = "staff", connected = true))
        assertFalse(showNaverSyncButton(isAccount = true, role = "owner", connected = false))
    }

    @Test fun `받은 건수 문구`() {
        assertEquals(NaverSyncOutcome("새 예약 2건·취소 1건 받았어요.", changed = true), naverSyncOutcome(result(synced = 2, cancelled = 1)))
        assertEquals("새 예약 3건 받았어요.", naverSyncOutcome(result(synced = 3)).message)
        assertEquals("취소 1건 받았어요.", naverSyncOutcome(result(cancelled = 1)).message)
        assertEquals("새 예약 1건 받았어요. 메일 2건은 읽지 못했어요.", naverSyncOutcome(result(synced = 1, errors = 2)).message)
    }

    @Test fun `없으면 새 예약이 없어요, 다시 받지 않는다`() {
        assertEquals(NaverSyncOutcome("새 예약이 없어요."), naverSyncOutcome(result()))
    }

    @Test fun `실패 문구`() {
        assertEquals(NaverSyncOutcome("네이버 예약 메일 2건을 읽지 못했어요. 잠시 후 다시 시도해 주세요.", error = true), naverSyncOutcome(result(errors = 2)))
        assertEquals(NaverSyncOutcome("Gmail 연동이 만료됐어요. 웹 설정에서 다시 연결해 주세요.", error = true), naverSyncOutcome(result(error = "gmail_token_expired")))
        val gone = naverSyncOutcome(result(error = "gmail_not_connected"))
        assertTrue(gone.error && gone.disconnected)
        assertEquals(NaverSyncOutcome(NAVER_SYNC_FAILED, error = true), naverSyncOutcome(result(error = "weird")))
    }

    @Test fun `서버 응답 모양을 읽는다`() {
        val body = """{"synced":[{"bookingId":"1","customerName":"김","assigneeName":"원장","appointmentDate":"2026-12-15","appointmentTime":"10:00","reservationId":5}],"cancelled":[],"skipped":["x"],"errors":[]}"""
        assertEquals("새 예약 1건 받았어요.", naverSyncOutcome(ApiClient.json.decodeFromString(NaverSyncResult.serializer(), body)).message)
    }
}
