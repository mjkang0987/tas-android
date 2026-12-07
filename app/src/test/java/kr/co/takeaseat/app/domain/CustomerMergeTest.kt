package kr.co.takeaseat.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 웹 merge-suggestion.test.ts · similar.test.ts 를 옮긴 것
class CustomerMergeTest {
    private fun c(id: Int, name: String, tel: String = "") = Customer(id = id, name = name, tel = tel)
    private fun r(id: Int, customerId: Int, date: String, start: String = "10:00") =
        Reservation(id = id, customerId = customerId, date = date, startTime = start, endTime = "11:00", service = "펌")

    @Test fun maskedName() {
        assertTrue(isMaskedName("김*수")); assertTrue(isMaskedName("김민*")); assertFalse(isMaskedName("김민수"))
    }

    @Test fun maskedMatch() {
        assertTrue(isMaskedNameMatch("김*수", "김민수")); assertTrue(isMaskedNameMatch("김민*", "김민수"))
        assertFalse(isMaskedNameMatch("김*수", "남궁민수")) // 길이가 다르면 다른 사람
        assertFalse(isMaskedNameMatch("김*수", "박민수"))
    }

    @Test fun onePair() {
        assertEquals(listOf(CustomerMergePair(2, 1)), detectMergeGroups(listOf(c(1, "김민수"), c(2, "김*수"))))
    }

    @Test fun manyCandidatesSplitOneToOneInIdOrder() {
        val g = detectMergeGroups(listOf(c(388, "이유민"), c(204, "이상민"), c(329, "이승민"), c(389, "이*민")))
        assertEquals(listOf(204, 329, 388), g.map { it.candidateId })
        assertTrue(g.all { it.maskedId == 389 })
    }

    @Test fun maskedNeverGroupedTogetherAndNoTransitiveMerge() {
        val g = detectMergeGroups(listOf(c(1, "김민수"), c(2, "김민*"), c(3, "김*수")))
        assertEquals(listOf(2, 3), g.map { it.maskedId }.sorted())
        assertTrue(g.all { it.candidateId == 1 })
        assertEquals(emptyList<CustomerMergePair>(), detectMergeGroups(listOf(c(1, "김민*"), c(2, "김*수"))))
        assertEquals(emptyList<CustomerMergePair>(), detectMergeGroups(listOf(c(1, "박지훈"), c(2, "김*수"))))
    }

    @Test fun deletedCustomersAreLeftOut() {
        assertEquals(emptyList<CustomerMergePair>(), detectMergeGroups(listOf(c(1, "김민수").copy(deleted = true), c(2, "김*수"))))
    }

    @Test fun key() {
        assertEquals("1-3", CustomerMergePair(1, 3).key); assertEquals(CustomerMergePair(2, 1).key, CustomerMergePair(1, 2).key)
    }

    @Test fun summary() {
        val s = summarizeCustomerReservations(listOf(1, 2), listOf(r(1, 1, "2026-01-10", "09:00"), r(2, 1, "2026-01-10", "15:00"), r(3, 1, "2026-01-09", "20:00"), r(4, 3, "2026-01-11")))
        assertEquals(setOf(1, 2), s.keys)
        assertEquals(3, s[1]!!.count); assertEquals(2, s[1]!!.last?.id)
        assertEquals(CustomerReservationSummary(0, null), s[2])
    }

    private val customers = listOf(c(1, "김민수", "010-1111-2222"), c(2, "김민지", "010-3333-4444"), c(3, "박서준", "010-1111-9999"), c(4, "김*수", "01011112222"))
    private fun ids(name: String, tel: String, exclude: Int? = null, list: List<Customer> = customers, limit: Int = 5) =
        findSimilarCustomers(list, exclude, name, tel, limit).map { it.customer.id }

    @Test fun similarNeedsEnoughInput() {
        assertEquals(emptyList<Int>(), ids("", "010")); assertEquals(emptyList<Int>(), ids("김", "")); assertEquals(emptyList<Int>(), ids("  ", " "))
    }

    @Test fun similarByTelAndName() {
        assertEquals(listOf(1, 4), ids("", "01011112"))
        assertEquals(listOf(1, 4), ids("", "010-1111-2222"))
        assertEquals(listOf(1, 2), ids("김민", ""))
        assertTrue(1 in ids("ㄱㅁㅅ", ""))
        assertFalse(1 in ids("김민수", "010-1111-2222", exclude = 1))
        assertFalse(2 in ids("김민수", "", exclude = 1))
    }

    @Test fun similarRanksTelOverName() {
        val list = listOf(c(1, "김민수", "01011112222"), c(2, "김민수영", "01099998888"), c(3, "박서준", "010111122229"))
        val found = findSimilarCustomers(list, null, "김민수", "01011112222")
        assertEquals(listOf(1, 3, 2), found.map { it.customer.id })
        assertEquals(listOf(true to true, true to false, false to true), found.map { it.byTel to it.byName })
    }

    @Test fun similarLimitAndNoTel() {
        assertEquals(3, ids("김테스트", "", list = (0 until 20).map { c(100 + it, "김테스트$it") }, limit = 3).size)
        assertEquals(emptyList<Int>(), ids("", "01011112222", list = listOf(c(9, "무번호"))))
    }
}
