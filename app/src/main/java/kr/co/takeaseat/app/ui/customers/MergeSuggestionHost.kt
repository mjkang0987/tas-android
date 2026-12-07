package kr.co.takeaseat.app.ui.customers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.domain.MergePair
import kr.co.takeaseat.app.domain.detectMergeGroups
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.components.ToastType

/**
 * 웹 `useCustomerMergeSuggestion` + Header — 계정 매장에 네이버 예약 마스킹 고객(`김*수`)과 이름이 맞는 실명 고객이 있으면
 * '같은 고객인가요?' 창을 한 건씩 띄운다. 건너뛰기는 서버에 남아 다시 안 뜬다. 게스트는 부르지 않는다.
 * 고객 id·이름·번호가 바뀔 때만 다시 찾는다. 건너뛴 기록을 못 받으면 찾지 않는다(이미 판단한 것이 다시 뜨지 않게, 웹과 같음).
 */
@Composable
fun MergeSuggestionHost(server: ServerStore) {
    val snapshot by server.snapshot.collectAsState()
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var skipped by remember { mutableStateOf<Set<String>?>(null) }
    var queue by remember { mutableStateOf<List<MergePair>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var merging by remember { mutableStateOf(false) }
    val signature = remember(snapshot.customers) { snapshot.customers.joinToString("|") { "${it.id}:${it.name}:${it.tel}:${it.deleted}" } }

    LaunchedEffect(signature) {
        if (snapshot.customers.isEmpty()) return@LaunchedEffect
        val skips = skipped ?: server.mergeSkips() ?: return@LaunchedEffect
        skipped = skips
        queue = detectMergeGroups(snapshot.customers).filterNot { "${it.maskedId}-${it.candidateId}" in skips }
        index = 0
    }

    val pair = queue.getOrNull(index) ?: return
    fun advance() { if (index + 1 >= queue.size) { queue = emptyList(); index = 0 } else index++ }
    val masked = snapshot.customers.firstOrNull { it.id == pair.maskedId && it.deleted != true }
    val candidate = snapshot.customers.firstOrNull { it.id == pair.candidateId && it.deleted != true }
    // 앞 병합·삭제로 사라졌으면 이 건은 무효 — 다음으로
    if (masked == null || candidate == null) { LaunchedEffect(pair) { advance() }; return }

    CustomerMergeSheet(
        store = server, source = masked, target = candidate, merging = merging, skipLabel = "건너뛰기",
        onDismiss = { queue = emptyList(); index = 0 }, // 닫기 — 이번엔 그만(다음 변경 때 다시 찾는다)
        onSkip = {
            val key = "${pair.maskedId}-${pair.candidateId}"
            advance()
            skipped = skipped.orEmpty() + key
            scope.launch {
                if (!server.skipMerge(pair.maskedId, pair.candidateId)) {
                    skipped = skipped.orEmpty() - key
                    toast.show("건너뛰기가 저장되지 않았습니다. 다음에 다시 표시됩니다.", ToastType.Error)
                }
            }
        },
        onMerge = {
            merging = true
            scope.launch {
                val failed = try { server.mergeCustomers(listOf(pair.maskedId), pair.candidateId) } finally { merging = false }
                if (failed != null) toast.show(failed, ToastType.Error) else { toast.show("병합 완료"); advance() }
            }
        },
    )
}
