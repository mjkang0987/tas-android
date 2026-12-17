package kr.co.takeaseat.app.ui.customers

import kr.co.takeaseat.app.ui.Load
import kr.co.takeaseat.app.ui.components.LoadError
import kr.co.takeaseat.app.ui.rememberCustomerReservations
import kr.co.takeaseat.app.ui.valueOrNull
import kr.co.takeaseat.app.ui.rememberDelayedLoading
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.takeaseat.app.data.TasStore
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.UNASSIGNED_COLOR
import kr.co.takeaseat.app.domain.buildAssigneeColorMap
import kr.co.takeaseat.app.domain.buildServiceColorMap
import kr.co.takeaseat.app.domain.formatPrice
import kr.co.takeaseat.app.domain.formatTel
import kr.co.takeaseat.app.domain.servicePriceTotal
import kr.co.takeaseat.app.domain.summarizeCustomerReservations
import kr.co.takeaseat.app.ui.calendar.ReservationInfoCard
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.DetailSheet
import kr.co.takeaseat.app.ui.components.hexColor
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasShapes
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 `CustomerMergeSuggestionModal`(자동 추천·고객 수정 '비슷한 고객'이 같이 쓴다) — "같은 고객인가요?".
 * 위 [source](사라질 고객) → 아래 [target](남길 기준 고객). 늘 1:1 이라 기준 고르기(라디오)는 없다.
 * [skipLabel]: 자동 추천은 '건너뛰기'(다시 안 뜸), 수정 중엔 '취소'. [onReservationClick] 이 없으면 예약 카드는 누를 수 없다.
 */
@Composable
internal fun CustomerMergeSheet(
    store: TasStore,
    source: Customer,
    target: Customer,
    merging: Boolean,
    skipLabel: String,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
    onMerge: () -> Unit,
    onReservationClick: ((Reservation) -> Unit)? = null,
) {
    val snapshot by store.snapshot.collectAsState()
    val query = rememberCustomerReservations(store, snapshot, listOf(source.id, target.id))
    val both = query.state
    val showLoading = rememberDelayedLoading(both.values.any { it == Load.Loading })
    val summary = remember(both, source.id, target.id) { summarizeCustomerReservations(listOf(source.id, target.id), both.values.mapNotNull { it.valueOrNull }.flatten()) }
    val serviceColorMap = remember(snapshot.services, snapshot.categoryBaseColors) { buildServiceColorMap(snapshot.services, snapshot.categoryBaseColors) }
    val assigneeColors = remember(snapshot.assignees) { buildAssigneeColorMap(snapshot.assignees) }
    val assigneeNames = remember(snapshot.assignees) { snapshot.assignees.associate { it.id to it.name } }

    @Composable
    fun Item(c: Customer, isTarget: Boolean) {
        val shape = TasShapes.RadiusMd
        val (count, last) = summary[c.id] ?: return
        // 서버에서 이 고객 예약을 받기 전·실패 — 받은 달 것만 센 수를 보이지 않는다
        val loading = both[c.id] !is Load.Ready
        val failed = both[c.id] == Load.Failed
        Column(
            Modifier.fillMaxWidth()
                .background(if (isTarget) TasColors.Blue.copy(alpha = 0.10f) else TasColors.Gray2, shape)
                .border(1.dp, if (isTarget) TasColors.Blue.copy(alpha = 0.45f) else TasColors.LightGray, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(c.name, color = TasColors.Black, fontSize = TasSizes.Font, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(if (c.tel.isNotBlank()) formatTel(c.tel) else "연락처 없음", color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont)
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = TasColors.Black.copy(alpha = 0.06f))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    val meta = buildList {
                        add("예약" to if (!loading) "${count}건" else if (showLoading && !failed) "불러오는 중..." else "")
                        add("적립금" to formatPrice(c.points ?: 0))
                        c.firstVisitDate?.let { add("첫방문" to it.replace('-', '.')) }
                    }
                    meta.forEachIndexed { i, (label, value) ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (i > 0) Text("·", color = TasColors.Gray, fontSize = TasSizes.XSmallFont)
                            Text(label, color = TasColors.DarkGray2, fontSize = TasSizes.XSmallFont)
                            Text(value, color = TasColors.Black, fontSize = TasSizes.XSmallFont, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    c.memoTags.orEmpty().forEach { MemoChip(it, small = true) }
                }
                if (failed) LoadError("예약 내역을 불러오지 못했어요", query.retry, small = true)
                last?.takeIf { !loading }?.let { r ->
                    val id = r.assigneeId?.takeIf { it != 0 }
                    ReservationInfoCard(
                        reservation = r,
                        serviceColorMap = serviceColorMap,
                        assigneeName = id?.let { assigneeNames[it] } ?: "미지정",
                        assigneeColor = hexColor(id?.let { assigneeColors[it] } ?: UNASSIGNED_COLOR),
                        displayPrice = r.price ?: servicePriceTotal(r.service, snapshot.services),
                        onClick = onReservationClick?.let { go -> { go(r) } },
                    )
                }
            }
        }
    }

    DetailSheet(
        title = "같은 고객인가요?",
        subtitle = "${source.name} 님과 ${target.name} 님이 같은 분이면 합칩니다.",
        onDismiss = { if (!merging) onDismiss() },
        centered = true,
        footer = {
            ActionButton(skipLabel, onClick = onSkip, enabled = !merging)
            ActionButton(if (merging) "병합 중..." else "병합", tone = ActionTone.Primary, onClick = onMerge, enabled = !merging)
        },
    ) {
        Item(source, isTarget = false)
        // 웹 StyledMergeArrow — 회색 원 안 아래 화살표(사라질 고객 → 남길 고객)
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
            val ink = TasColors.DarkGray2
            Box(Modifier.size(34.dp).background(TasColors.Gray2, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(20.dp)) {
                    val u = size.width / 20f
                    val stroke = Stroke(2 * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawPath(Path().apply { moveTo(10 * u, 3.5f * u); lineTo(10 * u, 16.5f * u); moveTo(4.5f * u, 11 * u); lineTo(10 * u, 16.5f * u); lineTo(15.5f * u, 11 * u) }, ink, style = stroke)
                }
            }
        }
        Text("병합 기준 고객", color = TasColors.DarkGray2, fontSize = TasSizes.XSmallFont, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 6.dp).semantics { heading() })
        Item(target, isTarget = true)
        Text(
            "병합 기준 고객의 이름·연락처가 유지되고, 위 고객의 예약·적립금이 옮겨집니다.",
            color = TasColors.Info, fontSize = TasSizes.SmallFont, lineHeight = 18.sp,
            modifier = Modifier.padding(top = 12.dp).fillMaxWidth().background(TasColors.Blue.copy(alpha = 0.06f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 9.dp),
        )
    }
}
