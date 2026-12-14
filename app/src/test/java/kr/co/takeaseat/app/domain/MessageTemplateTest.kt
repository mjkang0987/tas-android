package kr.co.takeaseat.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// 웹 `features/messages/template.test.ts` 와 같은 경우를 본다.
class MessageTemplateTest {
    @Test fun `값을 채우고 빈 값만 있는 줄은 뺀다`() {
        assertEquals("김민지님 12월 5일(토) 14:00", fillMessageTemplate("{고객명}님 {날짜} {시간}", mapOf("고객명" to "김민지", "날짜" to "12월 5일(토)", "시간" to "14:00")))
        val text = fillMessageTemplate(
            DEFAULT_MESSAGE_TEMPLATES.getValue(MessageKind.CONFIRM),
            mapOf("매장명" to "피카헤어", "고객명" to "김민지", "날짜" to "12월 5일(토)", "시간" to "14:00", "서비스" to "커트"),
        )
        assertFalse(text.contains("담당"))
        assertFalse(text.contains("예약 조회"))
        assertTrue(text.contains("서비스: 커트"))
        assertTrue(text.startsWith("[피카헤어] 김민지님"))
    }

    @Test fun `줄에 값이 하나라도 있으면 남기고 모르는 중괄호는 그대로`() {
        assertEquals("12월 5일(토)  예약", fillMessageTemplate("{날짜} {시간} 예약", mapOf("날짜" to "12월 5일(토)")))
        assertEquals("{쿠폰} 안내", fillMessageTemplate("{쿠폰} 안내", emptyMap()))
    }

    @Test fun `정리 - 아는 종류·비지 않은 글만, 기본 문구와 같으면 뺀다`() {
        val raw = mapOf("confirm" to "확정!", "change" to "", "cancel" to DEFAULT_MESSAGE_TEMPLATES.getValue(MessageKind.CANCEL), "extra" to "x")
        assertEquals(mapOf("confirm" to "확정!"), parseMessageTemplates(raw))
        assertEquals("x", templateFor(mapOf("confirm" to "x"), MessageKind.CONFIRM))
        assertEquals(DEFAULT_MESSAGE_TEMPLATES.getValue(MessageKind.CANCEL), templateFor(emptyMap(), MessageKind.CANCEL))
    }

    @Test fun `길이는 글자 단위로 자르고 이모지를 반으로 자르지 않는다`() {
        assertEquals(MESSAGE_TEMPLATE_MAX_LENGTH, parseMessageTemplates(mapOf("confirm" to "a".repeat(MESSAGE_TEMPLATE_MAX_LENGTH + 5))).getValue("confirm").length)
        val cut = parseMessageTemplates(mapOf("confirm" to "a".repeat(MESSAGE_TEMPLATE_MAX_LENGTH - 1) + "😀😀")).getValue("confirm")
        assertTrue(cut.endsWith("😀"))
        assertEquals(MESSAGE_TEMPLATE_MAX_LENGTH, cut.codePointCount(0, cut.length))
    }

    @Test fun `날짜 표기`() {
        assertEquals("12월 5일(토)", formatMessageDate("2026-12-05"))
        assertEquals("bad", formatMessageDate("bad"))
    }

    private val base = Reservation(id = 1, date = "2026-12-05", startTime = "14:00", endTime = "15:00", service = "커트", customerId = 1, assigneeId = 1, status = ReservationStatus.ACTIVE)

    @Test fun `상태 변경에서 안내 종류`() {
        assertEquals(MessageKind.CANCEL, messageKindForStatusChange(base, base.copy(status = ReservationStatus.CANCELLED)))
        assertEquals(MessageKind.CONFIRM, messageKindForStatusChange(base.copy(status = ReservationStatus.REQUESTED), base))
        assertEquals(MessageKind.CHANGE, messageKindForStatusChange(base, base.copy(date = "2026-12-06")))
        assertEquals(MessageKind.CHANGE, messageKindForStatusChange(base, base.copy(startTime = "15:00")))
        assertEquals(MessageKind.CHANGE, messageKindForStatusChange(base, base.copy(assigneeId = 2)))
        assertEquals(MessageKind.CHANGE, messageKindForStatusChange(base, base.copy(service = "펌")))
        assertNull(messageKindForStatusChange(base, base.copy(memo = "x")))
        assertNull(messageKindForStatusChange(base, base.copy(status = ReservationStatus.COMPLETED)))
        assertNull(messageKindForStatusChange(base, base.copy(status = ReservationStatus.NOSHOW, date = "2026-12-06")))
        assertNull(messageKindForStatusChange(base.copy(status = ReservationStatus.REQUESTED), base.copy(status = ReservationStatus.REQUESTED, date = "2026-12-06")))
        // 옛 데이터(status 없음) = 진행
        assertEquals(MessageKind.CHANGE, messageKindForStatusChange(base.copy(status = null), base.copy(status = null, date = "2026-12-06")))
    }

    @Test fun `지운 고객은 이름을 비우고 앱엔 예약 조회 링크가 없다`() {
        val values = messageValues(base, Customer(id = 1, name = "삭제된 고객", tel = "", deleted = true), "원장", "피카헤어")
        assertEquals("", values["고객명"])
        assertEquals("", values["예약 조회 링크"])
        assertEquals("12월 5일(토)", values["날짜"])
    }

    @Test fun `저장 - 고친 종류만 남고 기본 문구로 되돌리면 빠진다`() {
        val saved = saveMessageTemplate(LocalDbSnapshot(), MessageKind.CONFIRM, "확정 {고객명}")
        assertEquals(mapOf("confirm" to "확정 {고객명}"), saved.messageTemplates)
        assertEquals(emptyMap<String, String>(), saveMessageTemplate(saved, MessageKind.CONFIRM, DEFAULT_MESSAGE_TEMPLATES.getValue(MessageKind.CONFIRM)).messageTemplates)
    }

    @Test fun `저장 - 앱이 모르는 종류는 값 그대로 남긴다`() {
        val server = LocalDbSnapshot(messageTemplates = mapOf("thanks" to "  {고객명}님 감사해요  ", "change" to "변경"))
        val saved = saveMessageTemplate(server, MessageKind.CONFIRM, "확정")
        assertEquals(mapOf("thanks" to "  {고객명}님 감사해요  ", "change" to "변경", "confirm" to "확정"), saved.messageTemplates)
        val reset = saveMessageTemplate(saved, MessageKind.CHANGE, DEFAULT_MESSAGE_TEMPLATES.getValue(MessageKind.CHANGE))
        assertEquals(mapOf("thanks" to "  {고객명}님 감사해요  ", "confirm" to "확정"), reset.messageTemplates)
    }

    @Test fun `전날 안내 - 종류 끝에 있고 고치기·되돌리기가 다른 종류와 같다`() {
        assertEquals(listOf("confirm", "change", "cancel", "remind"), MessageKind.entries.map { it.key })
        assertEquals("전날 안내", MessageKind.REMIND.label)
        val text = fillMessageTemplate(templateFor(emptyMap(), MessageKind.REMIND), mapOf("매장명" to "피카헤어", "고객명" to "김민지", "날짜" to "12월 5일(토)", "시간" to "14:00", "서비스" to "커트"))
        assertEquals("[피카헤어] 김민지님, 내일 예약을 알려 드려요.\n일시: 12월 5일(토) 14:00\n서비스: 커트\n일정이 바뀌면 미리 알려 주세요. 내일 뵐게요.", text)
        val saved = saveMessageTemplate(LocalDbSnapshot(messageTemplates = mapOf("thanks" to "t")), MessageKind.REMIND, "내일 {시간}")
        assertEquals(mapOf("thanks" to "t", "remind" to "내일 {시간}"), saved.messageTemplates)
        assertEquals(mapOf("thanks" to "t"), saveMessageTemplate(saved, MessageKind.REMIND, DEFAULT_MESSAGE_TEMPLATES.getValue(MessageKind.REMIND)).messageTemplates)
    }

    // 웹 template.test.ts `shouldOfferConfirmOnCreate`
    @Test fun `새 예약 - 오늘·앞으로의 확정 예약에 번호가 있으면 권한다`() {
        val r = base.copy(date = "2026-12-10")
        val c = Customer(id = 1, name = "김민지", tel = "010-1234-5678")
        assertTrue(shouldOfferConfirmOnCreate(r, c, "2026-12-10"))
        assertTrue(shouldOfferConfirmOnCreate(r.copy(date = "2026-12-11", status = null), c, "2026-12-10"))
    }

    @Test fun `새 예약 - 번호 없음·지난 날짜·네이버·확정 전·지운 고객은 권하지 않는다`() {
        val r = base.copy(date = "2026-12-10")
        val c = Customer(id = 1, name = "김민지", tel = "010-1234-5678")
        assertFalse(shouldOfferConfirmOnCreate(r, c.copy(tel = ""), "2026-12-10"))
        assertFalse(shouldOfferConfirmOnCreate(r, c.copy(tel = " - "), "2026-12-10"))
        assertFalse(shouldOfferConfirmOnCreate(r, null, "2026-12-10"))
        assertFalse(shouldOfferConfirmOnCreate(r, c, "2026-12-11"))
        assertFalse(shouldOfferConfirmOnCreate(r.copy(naverBookingId = "N1"), c, "2026-12-10"))
        assertFalse(shouldOfferConfirmOnCreate(r.copy(status = ReservationStatus.REQUESTED), c, "2026-12-10"))
        assertFalse(shouldOfferConfirmOnCreate(r, c.copy(deleted = true), "2026-12-10"))
    }
}
