package kr.co.takeaseat.app.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class FillRowHeightsTest {
    @Test
    fun `남는 높이를 같은 높이로 나누고 앞 고정 줄은 그대로`() {
        // 요일 줄 20 + 5주(40·52 섞임), 가용 520 → 주마다 100
        assertEquals(listOf(20, 100, 100, 100, 100, 100), fillRowHeights(listOf(20, 40, 52, 40, 52, 40), fixed = 1, available = 520))
    }

    @Test
    fun `내용이 더 큰 줄은 제 높이, 나머지가 나눠 갖는다`() {
        assertEquals(listOf(150, 75, 75), fillRowHeights(listOf(150, 40, 40), fixed = 0, available = 300))
    }

    @Test
    fun `나눗셈 나머지는 마지막 같은 높이 줄에`() {
        assertEquals(listOf(33, 33, 34), fillRowHeights(listOf(10, 10, 10), fixed = 0, available = 100))
    }

    @Test
    fun `모자라면 줄이지 않고 제 높이`() {
        assertEquals(listOf(20, 40, 52), fillRowHeights(listOf(20, 40, 52), fixed = 1, available = 60))
    }
}
