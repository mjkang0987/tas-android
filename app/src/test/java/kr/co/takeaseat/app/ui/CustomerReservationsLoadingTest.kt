package kr.co.takeaseat.app.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kr.co.takeaseat.app.domain.Reservation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 고객별 예약을 받기 전 — 받아 둔 달로 세지 않기, 받는 중 표시는 0.3초 뒤에. */
@OptIn(ExperimentalCoroutinesApi::class)
class CustomerReservationsLoadingTest {
    private fun r(id: Int, customerId: Int, date: String) =
        Reservation(id = id, customerId = customerId, date = date, startTime = "10:00", endTime = "11:00", service = "커트")

    // 받아 둔 달(12월)에 그 고객 예약 1건, 서버엔 1년 치 3건
    private val loaded = listOf(r(1, 7, "2026-12-15"), r(2, 8, "2026-12-15"))
    private val months = setOf("2026-12")
    private val server = listOf(r(1, 7, "2026-12-15"), r(3, 7, "2026-09-15"), r(4, 7, "2026-06-16"))

    @Test fun 서버모드_받기전엔_받아둔달로_세지않고_null() {
        assertNull(customerReservationsFor(7, isServer = true, fetched = null, snapshotReservations = loaded, loadedMonths = months))
    }

    @Test fun 서버모드_받은뒤엔_전기간() {
        val list = customerReservationsFor(7, isServer = true, fetched = 0 to server, snapshotReservations = loaded, loadedMonths = months)
        assertEquals(listOf(1, 3, 4), list!!.map { it.id }.sorted())
    }

    @Test fun 서버모드_처음받기_실패면_받아둔달로() {
        val list = customerReservationsFor(7, isServer = true, fetched = 0 to null, snapshotReservations = loaded, loadedMonths = months)
        assertEquals(listOf(1), list!!.map { it.id })
    }

    @Test fun 게스트는_스냅샷에서_바로() {
        val list = customerReservationsFor(7, isServer = false, fetched = null, snapshotReservations = loaded, loadedMonths = emptySet())
        assertEquals(listOf(1), list!!.map { it.id })
    }

    @Test fun 로딩_0점3초_전에_받으면_표시안함() = runTest {
        val loading = MutableStateFlow(true)
        val seen = mutableListOf<Boolean>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { loading.delayedLoading().toList(seen) }
        advanceTimeBy(LOADING_DELAY_MS - 1)
        loading.value = false
        advanceTimeBy(LOADING_DELAY_MS * 2)
        assertEquals(listOf(false), seen)
        job.cancel()
    }

    @Test fun 로딩_0점3초_지나도_못받으면_표시() = runTest {
        val loading = MutableStateFlow(true)
        val seen = mutableListOf<Boolean>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { loading.delayedLoading().toList(seen) }
        advanceTimeBy(LOADING_DELAY_MS - 1)
        assertEquals(listOf(false), seen)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(false, true), seen)
        job.cancel()
    }

    @Test fun 로딩_받으면_바로_숨김() = runTest {
        val loading = MutableStateFlow(true)
        val seen = mutableListOf<Boolean>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { loading.delayedLoading().toList(seen) }
        advanceTimeBy(LOADING_DELAY_MS + 1)
        loading.value = false
        runCurrent() // 시간을 더 흘리지 않아도
        assertEquals(listOf(false, true, false), seen)
        job.cancel()
    }
}
