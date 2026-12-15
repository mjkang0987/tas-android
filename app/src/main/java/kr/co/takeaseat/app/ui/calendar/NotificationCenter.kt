package kr.co.takeaseat.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kr.co.takeaseat.app.domain.Assignee
import kr.co.takeaseat.app.domain.BookingDecision
import kr.co.takeaseat.app.domain.BookingRequest
import kr.co.takeaseat.app.domain.formatMonthDay
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.components.ToastType
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import kr.co.takeaseat.app.domain.UNASSIGNED_COLOR
import kr.co.takeaseat.app.domain.UPCOMING_MAX_SHOWN
import kr.co.takeaseat.app.domain.Upcoming
import kr.co.takeaseat.app.domain.UpcomingReservation
import kr.co.takeaseat.app.domain.untilLabel
import kr.co.takeaseat.app.ui.components.AssigneeLabel
import kr.co.takeaseat.app.ui.components.DetailSheet
import kr.co.takeaseat.app.ui.components.LabelBadge
import kr.co.takeaseat.app.ui.components.LabelTone
import kr.co.takeaseat.app.ui.components.hexColor
import kr.co.takeaseat.app.ui.components.svgLineIcon
import kr.co.takeaseat.app.ui.settings.ConfirmSheet
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.components.lineBox
import kr.co.takeaseat.app.ui.theme.TasShapes
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 헤더 알림 종(`NotificationCenter` 버튼) — 32 투명 버튼, 진회색 종.
 * 처리할 일은 빨간 숫자 배지(9 넘으면 9+), 곧 시작하는 예약만 있으면 보라 점.
 */
@Composable
fun NotificationBell(count: Int, dot: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = when {
        count > 0 -> "알림, 처리할 일 ${count}건"
        dot -> "알림, 곧 시작하는 예약 있음"
        else -> "알림"
    }
    HeaderIconButton(label, onClick, modifier) {
        Icon(bellIcon, contentDescription = null, tint = TasColors.DarkGray, modifier = Modifier.size(TasSizes.HeaderIcon))
        if (count > 0) {
            // 24 종에 맞춘 배지(사용자 2026-12-14): 원 18, 글자 11 굵게. '9+'처럼 넓어지면 알약으로 늘어난다(웹 상한 9+ 그대로)
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .heightIn(min = 18.dp)
                    .widthIn(min = 18.dp)
                    .background(TasColors.DangerFill, TasShapes.Chip)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (count > 9) "9+" else "$count",
                    color = TasColors.White,
                    fontSize = TasSizes.XSmallFont,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.lineBox(TasSizes.XSmallFont * 1.2f, TasSizes.XSmallFont),
                )
            }
        } else if (dot) {
            // 웹은 --brand-fill. 어두운 화면에선 진한 보라가 바탕에 묻혀 '곧 시작' 태그 글자색(밝아짐)을 쓴다. iOS 와 같다.
            Box(Modifier.align(Alignment.TopEnd).offset(x = (-3).dp, y = 3.dp).size(10.dp).background(TasColors.Brand, CircleShape))
        }
    }
}

/**
 * 웹 `NotificationCenter` 레이어. 칸은 '고객 예약 요청'(온라인 예약을 켠 계정 매장, [requests] 가 null 이 아닐 때)과 '곧 시작하는 예약'.
 * 칸이 둘 이상이면 종류 탭(웹 `tabs.length > 2` — 전체 + 칸). 네이버·쿠폰/회원권 만료는 아직 없다.
 * [decide] — 요청 수락·거절. 실패 문구를 돌려준다(성공은 null).
 */
@Composable
fun NotificationCenterSheet(
    upcoming: Upcoming,
    customerNames: Map<Int, String>,
    assignees: Map<Int, Assignee>,
    assigneeColors: Map<Int, String>,
    onOpenReservation: (Int) -> Unit,
    onDismiss: () -> Unit,
    requests: List<BookingRequest>? = null,
    decide: suspend (BookingRequest, String) -> String? = { _, _ -> null },
    notices: List<NoticeAlertItem> = emptyList(),
) {
    val shown = if (upcoming.soon.isEmpty()) listOfNotNull(upcoming.next) else upcoming.soon.take(UPCOMING_MAX_SHOWN)
    // 웹 tabs — 전체 · 요청 · 곧 시작. 요청 칸 수만 숫자를 붙인다
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = if (requests == null) emptyList() else listOf("전체", if (requests.isEmpty()) "요청" else "요청 ${requests.size}", "곧 시작")
    val showRequests = requests != null && tab != 2
    val showUpcoming = requests == null || tab != 1
    DetailSheet(title = "알림", onDismiss = onDismiss) {
        if (tabs.isNotEmpty()) {
            SegmentedTabs(tabs, tab, { tab = it }, Modifier.padding(bottom = 10.dp), role = Role.RadioButton, groupLabel = "알림 종류")
        }
        // 웹 '당일 아침 안내'·'전날 안내' 칸: 전체 탭에서만, 설정 시각 이후 안 보낸 예약이 있을 때. 숫자·점엔 넣지 않는다
        if (tabs.isEmpty() || tab == 0) notices.forEach { notice ->
            SectionHead(notice.title)
            Text(
                notice.label,
                color = TasColors.Black,
                fontSize = TasSizes.SmallFont,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(top = 6.dp, bottom = 14.dp)
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(TasShapes.RadiusMd)
                    .background(TasColors.NotificationUnreadBg)
                    .clickable(role = Role.Button) { onDismiss(); notice.onOpen() }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .wrapContentHeight(Alignment.CenterVertically),
            )
        }
        if (showRequests && requests != null) {
            SectionHead(if (requests.isEmpty()) "고객 예약 요청" else "고객 예약 요청 ${requests.size}")
            BookingRequestList(requests, decide) {
                onDismiss()
                onOpenReservation(it)
            }
        }
        if (showUpcoming) UpcomingSection(upcoming, shown, customerNames, assignees, assigneeColors, onOpenReservation, onDismiss, top = if (showRequests) 14.dp else 0.dp)
    }
}

// 웹 StyledSectionHead — 회색 띠 + 진한 글씨
@Composable
private fun SectionHead(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = TasColors.Black,
        fontSize = TasSizes.SmallFont,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .fillMaxWidth()
            .clip(TasShapes.RadiusMd)
            .background(TasColors.Gray2)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun SectionEmpty(text: String) {
    Text(text, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp))
}

@Composable
private fun UpcomingSection(
    upcoming: Upcoming,
    shown: List<UpcomingReservation>,
    customerNames: Map<Int, String>,
    assignees: Map<Int, Assignee>,
    assigneeColors: Map<Int, String>,
    onOpenReservation: (Int) -> Unit,
    onDismiss: () -> Unit,
    top: Dp,
) {
    Column(Modifier.padding(top = top)) {
        SectionHead(if (upcoming.soon.isEmpty() && upcoming.next != null) "다음 예약" else "곧 시작하는 예약")
        if (shown.isEmpty()) {
            SectionEmpty("오늘 남은 예약이 없습니다")
        } else {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                shown.forEach { item ->
                    UpcomingRow(item, customerNames, assignees, assigneeColors) {
                        onDismiss()
                        onOpenReservation(item.reservation.id)
                    }
                }
            }
        }
    }
}

/**
 * 웹 `BookingRequestSection` — 왼쪽 고객·종류·일정(변경이면 아래 '→ 바뀔 일정'), 오른쪽 거절·수락.
 * 누르면 그 예약 상세. 처리하는 동안 모든 버튼을 막는다(웹 busyId).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookingRequestList(requests: List<BookingRequest>, decide: suspend (BookingRequest, String) -> String?, onOpen: (Int) -> Unit) {
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var busyId by remember { mutableStateOf<String?>(null) }
    // 거절은 되돌릴 수 없어 확인 창을 한 번 거친다(수락은 바로, 웹과 같다)
    var rejectTarget by remember { mutableStateOf<BookingRequest?>(null) }
    fun run(req: BookingRequest, decision: String) {
        busyId = req.id
        scope.launch {
            val error = decide(req, decision)
            busyId = null
            if (error != null) toast.show(error, ToastType.Error)
        }
    }
    rejectTarget?.let { req ->
        val name = req.customerName.ifBlank { "고객" }
        ConfirmSheet(
            title = "예약 요청을 거절할까요?",
            message = if (req.kind == "new") "${name}님의 예약 신청을 거절하면 예약이 취소됩니다." else "${name}님의 요청을 거절하면 예약은 지금 그대로 남습니다.",
            confirm = "거절",
            onDismiss = { rejectTarget = null },
        ) {
            rejectTarget = null
            run(req, BookingDecision.REJECT)
        }
    }
    if (requests.isEmpty()) {
        SectionEmpty("대기 중인 요청이 없습니다")
        return
    }
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        requests.forEach { req ->
            val name = req.customerName.ifBlank { "고객" }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .clip(TasShapes.RadiusMd)
                        .then(if (req.legacyId != null) Modifier.clickable(enabled = busyId == null, role = Role.Button, onClickLabel = "예약 상세 보기") { onOpen(req.legacyId) } else Modifier),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(name, color = TasColors.Black, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.Bold)
                        when (req.kind) {
                            "new" -> LabelBadge("신규 신청", LabelTone.Warning, fontSize = TasSizes.TinyFont)
                            "change" -> LabelBadge("변경 요청", LabelTone.Purple, fontSize = TasSizes.TinyFont)
                            "cancel" -> LabelBadge("취소 요청", LabelTone.Danger, fontSize = TasSizes.TinyFont)
                        }
                    }
                    val c = req.current
                    Text("${formatMonthDay(c.date)} ${c.startTime}~${c.endTime} · ${c.serviceSummary}", color = TasColors.DarkGray, fontSize = TasSizes.SmallFont)
                    req.requestedChange?.takeIf { req.kind == "change" }?.let { n ->
                        Text("→ ${formatMonthDay(n.date)} ${n.startTime}~${n.endTime} · ${n.serviceSummary}", color = TasColors.Brand, fontSize = TasSizes.TinyFont, fontWeight = FontWeight.SemiBold)
                    }
                }
                listOf(BookingDecision.REJECT, BookingDecision.APPROVE).forEach { decision ->
                    val approve = decision == BookingDecision.APPROVE
                    DecisionButton(
                        text = if (approve) "수락" else "거절",
                        description = "$name 요청 ${if (approve) "수락" else "거절"}",
                        primary = approve,
                        enabled = busyId == null,
                    ) {
                        if (approve) run(req, decision) else rejectTarget = req
                    }
                }
            }
        }
    }
}

/** 웹 StyledRejectBtn·StyledApproveBtn — 높이 32(누르는 자리는 48), 좌우 10, 6 둥글게, 아주 작은 굵은 글씨. 막히면 45% */
@Composable
private fun DecisionButton(text: String, description: String, primary: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (primary) TasColors.White else TasColors.DarkGray,
            fontSize = TasSizes.TinyFont,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .alpha(if (enabled) 1f else 0.45f)
                .heightIn(min = 32.dp)
                .clip(TasShapes.RadiusMd)
                .background(if (primary) TasColors.BrandFill else TasColors.Surface)
                .border(1.dp, if (primary) TasColors.BrandFill else TasColors.Gray2, TasShapes.RadiusMd)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

/** 웹 renderUpcoming(StyledItem) — 연한 파랑 줄, 위에 '20분 후'·시각·고객·서비스, 아래 담당자. 누르면 그 예약 상세. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpcomingRow(
    item: UpcomingReservation,
    customerNames: Map<Int, String>,
    assignees: Map<Int, Assignee>,
    assigneeColors: Map<Int, String>,
    onClick: () -> Unit,
) {
    val r = item.reservation
    val name = customerNames[r.customerId]?.takeIf { it.isNotBlank() } ?: "고객 #${r.customerId}"
    val assignee = r.assigneeId?.let { assignees[it] }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(TasShapes.RadiusMd)
            .background(TasColors.NotificationUnreadBg)
            .clickable(role = Role.Button, onClickLabel = "예약 상세 열기", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            LabelBadge(untilLabel(item.minutesUntil), LabelTone.Purple, fontSize = TasSizes.TinyFont)
            Text(r.startTime, color = TasColors.Black, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.Bold)
            Text(name, color = TasColors.Black, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
            if (r.service.isNotBlank()) Text(r.service, color = TasColors.DarkGray, fontSize = TasSizes.SmallFont)
        }
        if (assignee != null) AssigneeLabel(assignee.name, hexColor(assigneeColors[assignee.id] ?: UNASSIGNED_COLOR))
    }
}

// 웹 NotificationCenter 종 svg(viewBox 24, 선 2) 경로 그대로.
private val bellIcon = svgLineIcon(24f, listOf("M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9", "M13.73 21a2 2 0 0 1-3.46 0"), strokeWidth = 2f)

/** 알림 종의 안내 칸 하나(웹 noticeAlerts): 칸 제목, 한 줄, 누르면 그 날 목록 */
class NoticeAlertItem(val title: String, val label: String, val onOpen: () -> Unit)
