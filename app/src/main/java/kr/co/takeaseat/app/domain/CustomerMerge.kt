package kr.co.takeaseat.app.domain

// 웹 `features/customers/merge-suggestion.ts`(자동 병합 추천) · `features/customers/similar.ts`(수정 중 비슷한 고객) 이식.
// 병합은 서버 API 라 계정 매장만 쓴다(게스트는 없음, 웹과 같음).

/** 이름에 마스킹(`*`)이 있는지 — 네이버 예약으로 들어온 고객(`김*수`). */
fun isMaskedName(name: String): Boolean = '*' in name

/** 마스킹 자리를 빼고 이름이 같은지. 길이가 다르면 다른 이름. */
fun isMaskedNameMatch(a: String, b: String): Boolean {
    if (a == b) return true
    if (a.length != b.length) return false
    return a.indices.all { a[it] == '*' || b[it] == '*' || a[it] == b[it] }
}

/** 병합 추천 한 건 — 늘 마스킹 1명(사라질 쪽) : 실명 1명(남을 쪽). */
data class CustomerMergePair(val maskedId: Int, val candidateId: Int) {
    /** 웹 buildMergeGroupKey — 번호를 오름차순으로 이어 붙인다. */
    val key: String get() = listOf(maskedId, candidateId).sorted().joinToString("-")
}

/**
 * 웹 detectMergeGroups — 마스킹끼리는 묶지 않고, 후보가 여럿이면 후보 수만큼 따로(전이 병합 없음).
 * 지운(익명) 고객은 넣지 않는다(서버도 거부). 후보 순서는 번호 오름차순.
 */
fun detectMergeGroups(customers: List<Customer>): List<CustomerMergePair> {
    val live = customers.filter { it.deleted != true }
    return live.filter { isMaskedName(it.name) }.flatMap { masked ->
        live.filter { it.id != masked.id && !isMaskedName(it.name) && isMaskedNameMatch(masked.name, it.name) }
            .sortedBy { it.id }
            .map { CustomerMergePair(masked.id, it.id) }
    }
}

data class CustomerReservationSummary(val count: Int, val last: Reservation?)

/** 웹 summarizeCustomerReservations — 예약을 한 번만 훑어 고객별 건수·가장 최근 예약(날짜, 같으면 시작 시각). */
fun summarizeCustomerReservations(customerIds: List<Int>, reservations: List<Reservation>): Map<Int, CustomerReservationSummary> {
    val out = customerIds.associateWith { CustomerReservationSummary(0, null) }.toMutableMap()
    for (r in reservations) {
        val e = out[r.customerId] ?: continue
        val last = e.last
        val newer = last == null || r.date > last.date || (r.date == last.date && r.startTime > last.startTime)
        out[r.customerId] = CustomerReservationSummary(e.count + 1, if (newer) r else last)
    }
    return out
}

data class SimilarCustomer(val customer: Customer, val byTel: Boolean, val byName: Boolean)

/**
 * 웹 findSimilarCustomers — 수정 중 이름·번호로 같은 사람일 수 있는 고객. 번호 4자리·이름 2글자부터,
 * 번호는 양쪽 부분 일치, 이름은 부분 일치 또는 초성. 둘 다 걸린 것 → 번호 → 이름 순, 같으면 번호 오름차순.
 */
fun findSimilarCustomers(customers: List<Customer>, excludeId: Int?, name: String, tel: String, limit: Int = 5): List<SimilarCustomer> {
    val nameTerm = name.trim().lowercase()
    val telTerm = normalizeTel(tel)
    val useName = nameTerm.length >= 2
    val useTel = telTerm.length >= 4
    if (!useName && !useTel) return emptyList()
    return customers.asSequence()
        .filter { it.id != excludeId && it.deleted != true }
        .mapNotNull { c ->
            val ct = normalizeTel(c.tel)
            val byTel = useTel && ct.isNotEmpty() && (telTerm in ct || ct in telTerm)
            val byName = useName && (nameTerm in c.name.lowercase() || matchesChosung(c.name, nameTerm))
            if (byTel || byName) SimilarCustomer(c, byTel, byName) else null
        }
        .sortedWith(compareByDescending<SimilarCustomer> { (if (it.byTel) 2 else 0) + (if (it.byName) 1 else 0) }.thenBy { it.customer.id })
        .take(limit)
        .toList()
}
