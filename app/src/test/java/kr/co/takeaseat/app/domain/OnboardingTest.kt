package kr.co.takeaseat.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingTest {
    @Test fun `업종 추천 서비스는 이름이 겹치지 않게 합치고 추천 없는 업종은 비어 있다`() {
        val merged = onboardingServices(listOf("hair", "hair", "cafe"))
        assertEquals(6, merged.size)
        assertEquals(emptyList<ServiceItem>(), onboardingServices(listOf("cafe")))
        assertEquals("#2D7FF9", onboardingCategoryColors(listOf("hair", "nail"))["커트"])
    }

    @Test fun `1단계 검사는 이름 먼저 그다음 업종`() {
        assertEquals("샵 이름을 입력해 주세요.", onboardingStep1Error(" ", emptyList()))
        assertEquals("업종을 선택해 주세요.", onboardingStep1Error("가게", emptyList()))
        assertNull(onboardingStep1Error("가게", listOf("etc")))
    }

    @Test fun `서비스 추가 검사`() {
        val base = onboardingServices(listOf("hair"))
        assertEquals("새 카테고리명을 입력해 주세요.", addOnboardingService(base, " ", true, "a", "", "").second)
        assertEquals("서비스명을 입력해 주세요.", addOnboardingService(base, "커트", false, "", "", "").second)
        assertEquals("\"커트\" 서비스는 이미 있습니다.", addOnboardingService(base, "커트", false, "커트", "", "").second)
        val (next, e) = addOnboardingService(base, " 기타 ", true, " 드라이 ", "20", "x")
        assertNull(e)
        assertEquals(ServiceItem("드라이", 20, "기타", 0), next.last())
    }

    @Test fun `담당자 추가는 가장 큰 번호 다음`() {
        val (next, e) = addOnboardingAssignee(onboardingDefaultAssignees(), "실장")
        assertNull(e)
        assertEquals(listOf(1, 2), next.map { it.id })
        assertEquals("\"실장\" 담당자는 이미 있습니다.", addOnboardingAssignee(next, "실장").second)
    }

    @Test fun `완료하면 기타는 업종에서 빼고 onboarded`() {
        val done = completeGuestOnboarding(emptyLocalDbSnapshot(), " 가게 ", listOf("hair", "etc"), onboardingServices(listOf("hair")), onboardingDefaultAssignees())
        assertTrue(done.onboarded)
        assertEquals("가게", done.storeName)
        assertEquals("hair", done.shopType)
        assertEquals("재직", done.assignees[0].status)
        assertNull(completeGuestOnboarding(emptyLocalDbSnapshot(), "", listOf("etc"), emptyList(), emptyList()).shopType)
    }

    @Test fun `쓰던 데이터가 있는 게스트는 온보딩을 다시 하지 않는다`() {
        assertTrue(guestNeedsOnboarding(emptyLocalDbSnapshot()))
        assertFalse(guestNeedsOnboarding(emptyLocalDbSnapshot().copy(customers = listOf(Customer(1, "가", "010")))))
        assertFalse(guestNeedsOnboarding(LocalDbSnapshot()))
    }
}
