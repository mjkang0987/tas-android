package kr.co.takeaseat.app.ui.components

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** 넓은 화면 목록 양옆 여백 — 880 을 넘는 만큼 반씩, 좁으면 0. */
class ReadableWidthTest {
    private fun side(width: Int) = readablePadding(width.dp).calculateLeftPadding(LayoutDirection.Ltr)

    @Test fun phoneHasNoGutter() = assertEquals(0.dp, side(411))
    @Test fun exactly880HasNoGutter() = assertEquals(0.dp, side(880))
    @Test fun tabletCentersAt880() = assertEquals(100.dp, side(1080))
}
