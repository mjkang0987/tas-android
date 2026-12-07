package kr.co.takeaseat.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookingSettingsTest {
    @Test fun `슬러그 형식`() {
        assertTrue(isValidBookingSlug("my-store1"))
        assertFalse(isValidBookingSlug("ab"))
        assertFalse(isValidBookingSlug("-abc"))
        assertFalse(isValidBookingSlug("abc-"))
        assertFalse(isValidBookingSlug("MyStore"))
        assertTrue(isValidBookingSlug("a".repeat(32)))
        assertFalse(isValidBookingSlug("a".repeat(33)))
    }

    @Test fun `저장 검사 - 웹 순서`() {
        assertEquals("영문 매장명은 필수입니다.", bookingSettingsSaveError(" ", ""))
        assertEquals("영문 매장명 형식이 올바르지 않습니다.", bookingSettingsSaveError("a_b", ""))
        assertEquals("매장 연락처는 필수입니다.", bookingSettingsSaveError("MyStore", " "))
        assertEquals("매장 연락처 형식이 올바르지 않습니다.", bookingSettingsSaveError("mystore", "0212"))
        assertNull(bookingSettingsSaveError("mystore", "02-1234-5678"))
    }

    @Test fun `노출 서비스 - 전부면 null`() {
        val all = listOf("커트", "펌", "염색")
        val off = toggleBookableService(null, all, "펌")
        assertEquals(listOf("커트", "염색"), off)
        assertNull(toggleBookableService(off, all, "펌"))
        assertEquals(emptyList<String>(), toggleBookableService(listOf("커트"), all, "커트"))
    }

    @Test fun `공지 노출 상한은 편집 중인 것을 뺀다`() {
        val list = (1..3).map { StoreNotice("n$it", visible = true) }
        assertTrue(noticeVisibleLimitReached(list, null))
        assertFalse(noticeVisibleLimitReached(list, "n1"))
        assertEquals("내용을 입력해 주세요.", noticeDraftError("제목", " "))
        assertEquals("공지", noticeCategoryLabel("x"))
    }
}
