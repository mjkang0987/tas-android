package kr.co.takeaseat.app.ui.calendar

import kr.co.takeaseat.app.ui.nav.LocalAsideToggle
import kr.co.takeaseat.app.ui.nav.AsideToggleButton
import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kr.co.takeaseat.app.domain.Assignee
import kr.co.takeaseat.app.domain.BellIndicator
import kr.co.takeaseat.app.domain.UNASSIGNED_COLOR
import kr.co.takeaseat.app.domain.UNASSIGNED_FILTER
import kr.co.takeaseat.app.domain.assigneeColor
import kr.co.takeaseat.app.domain.splitAssigneesByStatus
import kr.co.takeaseat.app.ui.components.TasSelect
import kr.co.takeaseat.app.ui.components.hexColor
import kr.co.takeaseat.app.domain.CalendarView
import kr.co.takeaseat.app.domain.calendarHeading
import kr.co.takeaseat.app.domain.moveDate
import kr.co.takeaseat.app.ui.components.AddPill
import kr.co.takeaseat.app.ui.components.ButtonLine
import kr.co.takeaseat.app.ui.components.ChevronDownIcon
import kr.co.takeaseat.app.ui.components.SystemDialogEffect
import kr.co.takeaseat.app.ui.components.lineBox
import kr.co.takeaseat.app.ui.components.svgLineIcon
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasShapes
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 헤더 — 1줄(`CalendarDirection` + `CalendarHeading` + 모바일 '+ 예약') · 2줄(StyledToolRow: 담당자 고르기 …… 알림 종).
 * 넓은 화면(641 이상)은 웹처럼 한 줄에 이어 붙는다 — 헤더가 [ONE_ROW_MIN] 보다 좁으면 두 줄(안드로이드 보완). 날짜를 누르면 시스템 날짜 선택이 뜬다(웹도 네이티브 `<input type="date">`).
 */
@Composable
fun CalendarHeader(
    view: CalendarView,
    date: LocalDate,
    onDateChange: (LocalDate) -> Unit,
    onCreate: () -> Unit,
    bell: BellIndicator,
    onBell: () -> Unit,
    onSearch: () -> Unit,
    assignees: List<Assignee>,
    assigneeFilter: Int?,
    /** 고른 칸에 보일 이름(미지정·담당자) — 목록 제목 ' · 이름'과 같은 값. null 이면 전체보기. */
    assigneeFilterName: String?,
    onAssigneeFilter: (Int?) -> Unit,
    assigneeLabel: String,
    modifier: Modifier = Modifier,
    /** 네이버 예약 동기화 버튼. null 이면 없다(게스트·멤버·연동 안 한 매장), true 면 도는 중. */
    naverSyncing: Boolean? = null,
    onNaverSync: () -> Unit = {},
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) {
        SystemDialogEffect(onDismissed = { picking = false }) {
            DatePickerDialog(it, { _, y, m, d -> onDateChange(LocalDate.of(y, m + 1, d)) }, date.year, date.monthValue - 1, date.dayOfMonth)
        }
    }
    val aside = LocalAsideToggle.current
    // 펼침은 여기서 기억 — 한 줄↔두 줄로 바뀌어 고르는 칸 자리가 옮겨가도(폴드 접고 펴기) 펼친 채로
    var filterOpen by rememberSaveable { mutableStateOf(false) }
    val filter = @Composable {
        AssigneeFilter(assignees, assigneeFilter, assigneeFilterName ?: "전체보기", assigneeLabel, narrow = aside == null, open = filterOpen, onOpenChange = { filterOpen = it }, onSelect = onAssigneeFilter)
    }
    // 웹 헤더의 알림 종(곧 시작하는 예약)
    // 웹은 종 오른쪽에 고객검색 돋보기
    // 안드로이드 보완: 앱엔 자동 동기화가 없어 종 왼쪽에 '지금 동기화'(웹은 설정 화면에 있다)
    val notificationBell = @Composable {
        naverSyncing?.let { NaverSyncButton(syncing = it, onClick = onNaverSync) }
        NotificationBell(count = bell.count, dot = bell.dot, onClick = onBell)
        CustomerSearchButton(onClick = onSearch)
    }
    // 웹 641px 이상은 한 줄(날짜 칸이 좁아진다). 안드로이드는 폴드에 왼쪽 메뉴를 편 폭(약 470dp)에서 날짜가 잘려,
    // 헤더가 [ONE_ROW_MIN] 보다 좁으면 담당자·종 줄을 모바일처럼 다음 줄로 내린다(안드로이드 보완)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // 글자를 키운 기기는 날짜·담당자 글자도 커져 기준 폭도 그만큼(줄이기만 하지는 않는다)
        val stacked = aside == null || maxWidth < ONE_ROW_MIN * maxOf(LocalDensity.current.fontScale, 1f)
        // 웹: header padding 4 10 2 + 1줄 padding 3 0 5 · 2줄(모바일) padding 4 0
        Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = if (stacked) 2.dp else 7.dp)) {
            HeadingRow(
                Modifier.fillMaxWidth().padding(bottom = if (stacked) 5.dp else 0.dp),
                lead = {
                    aside?.let { AsideToggleButton(it.open, it.toggle) }
                    PillButton(onClick = { onDateChange(LocalDate.now()) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                        Text("오늘", color = TasColors.Black, fontSize = TasSizes.SmallFont, maxLines = 1, modifier = Modifier.lineBox(ButtonLine, TasSizes.SmallFont))
                    }
                    PillButton(onClick = { onDateChange(moveDate(date, view, forward = false)) }, description = "이전${view.a11y}") {
                        Icon(arrowLeft, contentDescription = null, tint = TasColors.Icon, modifier = Modifier.size(TasSizes.HeaderIcon))
                    }
                    PillButton(onClick = { onDateChange(moveDate(date, view, forward = true)) }, description = "다음${view.a11y}") {
                        Icon(arrowRight, contentDescription = null, tint = TasColors.Icon, modifier = Modifier.size(TasSizes.HeaderIcon))
                    }
                },
                heading = {
                    Box(contentAlignment = Alignment.Center) {
                        Row(
                            Modifier
                                .heightIn(min = 32.dp)
                                .clip(TasShapes.Chip)
                                .background(TasColors.Gray2)
                                // 웹 aria-label "날짜 선택" + 값. 보이는 "2026 / 10 / 17" 은 읽지 않는다(아래 clearAndSetSemantics).
                                .semantics { contentDescription = "날짜 선택, ${date.year}년 ${date.monthValue}월 ${date.dayOfMonth}일" }
                                .clickable(role = Role.Button) { picking = true }
                                .padding(start = 10.dp, end = 6.dp), // 웹 모바일 padding 0 6 0 10
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                // " / " 는 붙여 두고 " - " 에서만 줄을 바꾼다("2025 / 12 -" · "2026 / 1"). 글자는 줄이지 않는다
                                calendarHeading(date, view).replace(" / ", "\u00A0/\u00A0"),
                                color = TasColors.Black,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics {},
                            )
                            Icon(ChevronDownIcon, contentDescription = null, tint = TasColors.DarkGray2, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                trail = {
                    if (!stacked) {
                        // 넓은 화면 — 웹 StyledToolRow 가 같은 줄에 붙는다
                        filter()
                        notificationBell()
                    }
                    // 넓은 화면은 왼쪽 메뉴의 '예약추가'를 쓴다(웹 StyledMobileAddPill 은 641px 이상 숨김)
                    if (aside == null) AddPill("예약", description = "예약 추가", onClick = onCreate)
                },
            )
            if (stacked) {
                // 웹 StyledToolRow(모바일) — 담당자 고르기가 왼쪽(margin-right auto), 종은 오른쪽 끝
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    filter()
                    Spacer(Modifier.weight(1f))
                    notificationBell()
                }
            }
        }
    }
}

/**
 * 머리 1줄 — 날짜가 한 줄로 들어가면 [lead] · 날짜(남은 폭 가운데) · [trail], 모자라면(큰 글씨·좁은 폭) [lead] …… [trail] 아래 줄에 날짜를 온 폭으로.
 * 글자를 줄이거나 자르지 않으려고 배치를 바꾼다(안드로이드 보완 — 웹은 날짜 칸 안에서 두 줄로 접힌다).
 */
@Composable
private fun HeadingRow(
    modifier: Modifier,
    lead: @Composable () -> Unit,
    heading: @Composable () -> Unit,
    trail: @Composable () -> Unit,
) {
    val row = @Composable { content: @Composable () -> Unit ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
    Layout(contents = listOf({ row(lead) }, heading, { row(trail) }), modifier = modifier) { (l, h, t), constraints ->
        val gap = 4.dp.roundToPx()
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val leadP = l.first().measure(loose)
        val trailP = t.first().measure(loose)
        // 빈 칸(넓은 화면 두 줄일 때 trail)엔 간격도 없다 — 날짜가 가운데서 밀리지 않게
        val side = leadP.width + trailP.width + (if (leadP.width > 0) gap else 0) + (if (trailP.width > 0) gap else 0)
        val oneLine = side + h.first().maxIntrinsicWidth(Constraints.Infinity) <= width
        val headP = h.first().measure(Constraints(minWidth = 0, maxWidth = if (oneLine) width - side else width))
        if (oneLine) {
            val height = maxOf(leadP.height, headP.height, trailP.height)
            layout(width, height) {
                leadP.placeRelative(0, (height - leadP.height) / 2)
                headP.placeRelative(leadP.width + (if (leadP.width > 0) gap else 0) + (width - side - headP.width) / 2, (height - headP.height) / 2)
                trailP.placeRelative(width - trailP.width, (height - trailP.height) / 2)
            }
        } else {
            val top = maxOf(leadP.height, trailP.height)
            layout(width, top + gap + headP.height) {
                leadP.placeRelative(0, (top - leadP.height) / 2)
                trailP.placeRelative(width - trailP.width, (top - trailP.height) / 2)
                headP.placeRelative((width - headP.width) / 2, top + gap)
            }
        }
    }
}

/** 한 줄에 '메뉴 · 오늘 · ‹ › · 날짜(최소 약 150) · 담당자(128~200) · 동기화 · 종 · 돋보기'가 들어가는 헤더 폭. 모자라면 두 줄. */
private val ONE_ROW_MIN = 640.dp

/**
 * 웹 StyledAssigneeFilter — 알약 select. 전체보기 · 미지정(회색 점) · 재직(색 점) · '휴직자' · '퇴직자' 묶음.
 * 고른 줄은 연보라 바탕 + 굵게(웹 option:checked). [selected] 는 지운 담당자를 걸러 낸 값(effectiveCalendarAssignee).
 */
@Composable
private fun AssigneeFilter(
    assignees: List<Assignee>,
    selected: Int?,
    valueText: String,
    label: String,
    narrow: Boolean,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    onSelect: (Int?) -> Unit,
) {
    val (active, onLeave, resigned) = remember(assignees) { splitAssigneesByStatus(assignees) }
    TasSelect(
        label = "달력 $label 필터",
        valueText = valueText,
        onClick = { onOpenChange(true) },
        // 웹 min-width 128(모바일 96), 넓어도 글자만큼만 — 긴 이름·큰 글자에 날짜 칸이 밀리지 않게 상한(넘치면 말줄임)
        modifier = Modifier.widthIn(min = if (narrow) 96.dp else 128.dp, max = 200.dp).width(IntrinsicSize.Max),
        showLabel = false,
        pill = true,
    ) {
        DropdownMenu(expanded = open, onDismissRequest = { onOpenChange(false) }) {
            @Composable
            fun option(text: String, value: Int?, color: String?) {
                val checked = value == selected
                DropdownMenuItem(
                    // 웹 option::before — 8 점, 글자와 6 간격(머티리얼 leadingIcon 은 간격이 넓어 글자 줄 안에 둔다)
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (color != null) Box(Modifier.size(8.dp).clip(CircleShape).background(hexColor(color)))
                            Text(text, fontSize = TasSizes.SmallFont, color = TasColors.Black, fontWeight = if (checked) FontWeight.SemiBold else null)
                        }
                    },
                    onClick = {
                        onOpenChange(false)
                        onSelect(value)
                    },
                    modifier = Modifier
                        .then(if (checked) Modifier.background(TasColors.BrandBg) else Modifier)
                        .semantics { this.selected = checked },
                )
            }
            @Composable
            fun group(text: String) {
                Text(text, color = TasColors.DarkGray2, fontSize = TasSizes.TinyFont, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp).semantics { heading() })
            }
            option("전체보기", null, null)
            option("미지정", UNASSIGNED_FILTER, UNASSIGNED_COLOR)
            active.forEach { option(it.name, it.id, assigneeColor(it)) }
            if (onLeave.isNotEmpty()) {
                group("휴직자")
                onLeave.forEach { option(it.name, it.id, assigneeColor(it)) }
            }
            if (resigned.isNotEmpty()) {
                group("퇴직자")
                resigned.forEach { option(it.name, it.id, assigneeColor(it)) }
            }
        }
    }
}

/**
 * 웹 `MobileViewTabs` — 회색 캡슐 트랙 안의 보기 탭. 고른 탭은 흰 캡슐 + 브랜드색 + 그림자 sm.
 * 탭 높이 24dp(웹 padding 6 — WCAG 2.5.8 최소).
 */
@Composable
fun CalendarViewTabs(selected: CalendarView, onSelect: (CalendarView) -> Unit, modifier: Modifier = Modifier) {
    SegmentedTabs(
        labels = CalendarView.entries.map { it.label },
        selectedIndex = CalendarView.entries.indexOf(selected),
        onSelect = { onSelect(CalendarView.entries[it]) },
        modifier = modifier.padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 4.dp),
    )
}

/**
 * 회색 캡슐 트랙 안의 고르기 탭(웹 `MobileViewTabs` · `NotificationCenter` StyledTabs 같은 모양). 고른 칸은 흰 캡슐 + 브랜드색 + 그림자 sm.
 * [role] — 보기 탭은 Tab, 하나 고르기(안내 종류, 웹 라디오)는 RadioButton.
 * [wrap]: 칸이 좁으면(큰 글씨) 두 줄로 내린다. 끄면 웹 줄 높이에 맞춘 한 줄.
 */
@Composable
internal fun SegmentedTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.Tab,
    fontSize: TextUnit = TasSizes.TinyFont,
    minHeight: Dp = 0.dp,
    groupLabel: String? = null,
    wrap: Boolean = false,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (wrap) Modifier.height(IntrinsicSize.Min) else Modifier) // 한 칸만 두 줄이어도 칸 높이를 맞춘다
            .then(if (groupLabel != null) Modifier.semantics { contentDescription = groupLabel } else Modifier)
            .clip(TasShapes.Chip)
            .background(TasColors.Gray2)
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selectedIndex
            Box(
                Modifier
                    .weight(1f)
                    .then(if (wrap) Modifier.fillMaxHeight() else Modifier)
                    .then(
                        if (active) Modifier.dropShadow(TasShapes.Chip, Shadow(radius = TasSizes.ShadowSmBlur, color = TasColors.ShadowSm, offset = DpOffset(0.dp, TasSizes.ShadowSmOffsetY)))
                        else Modifier,
                    )
                    .clip(TasShapes.Chip)
                    .background(if (active) TasColors.Surface else Color.Transparent)
                    .selectable(selected = active, role = role) { onSelect(index) }
                    .heightIn(min = minHeight)
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (active) TasColors.Brand else TasColors.DarkGray,
                    fontSize = fontSize,
                    fontWeight = FontWeight.Bold,
                    maxLines = if (wrap) 2 else 1,
                    textAlign = if (wrap) TextAlign.Center else TextAlign.Unspecified,
                    lineHeight = if (wrap) fontSize * 1.2f else TextUnit.Unspecified,
                    // 내릴 땐 글자 중간 말고 띄어쓰기에서("예약/확정")
                    style = if (wrap) LocalTextStyle.current.copy(lineBreak = LineBreak.Heading.copy(wordBreak = LineBreak.WordBreak.Phrase)) else LocalTextStyle.current,
                    // 웹 line-height normal(1.2). lineBox 는 한 줄 높이로 고정해 두 줄이면 잘린다
                    modifier = if (wrap) Modifier else Modifier.lineBox(fontSize * 1.2f, fontSize),
                )
            }
        }
    }
}

/**
 * 웹 `ButtonSquare`(오늘) · `StyledDirectionButton`(‹ ›) — 흰 알약 32, 1px 테두리, 그림자 sm, 누르면 회색.
 * 32dp 는 웹과 같은 크기다(WCAG 2.2 AA 최소 24 충족, 안드로이드 권장 48 보다는 작다).
 */
@Composable
private fun PillButton(
    onClick: () -> Unit,
    description: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        Modifier
            .height(32.dp)
            .widthIn(min = 32.dp)
            .dropShadow(TasShapes.Chip, Shadow(radius = TasSizes.ShadowSmBlur, color = TasColors.ShadowSm, offset = DpOffset(0.dp, TasSizes.ShadowSmOffsetY)))
            .clip(TasShapes.Chip)
            .background(if (pressed) TasColors.Gray2 else TasColors.Surface)
            .border(1.dp, TasColors.Border, TasShapes.Chip)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** 머리 오른쪽 아이콘 버튼(종·돋보기·네이버 동기화). 보이는 칸은 32, 누르는 자리는 48(접근성). */
@Composable
internal fun HeaderIconButton(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .size(32.dp)
            .clip(TasShapes.RadiusMd)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** 도는 동안은 도는 표시로 바꾸고 다시 누르지 못하게 한다. */
@Composable
private fun NaverSyncButton(syncing: Boolean, onClick: () -> Unit) {
    HeaderIconButton(if (syncing) "네이버 예약 동기화 중" else "네이버 예약 동기화", onClick, enabled = !syncing) {
        if (syncing) CircularProgressIndicator(color = TasColors.DarkGray, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        else Icon(syncIcon, contentDescription = null, tint = TasColors.DarkGray, modifier = Modifier.size(TasSizes.HeaderIcon))
    }
}

// 머티리얼 sync 아이콘(viewBox 24) 경로 그대로.
private val syncIcon: ImageVector = svgLineIcon(
    24f, emptyList(), strokeWidth = 0f,
    fills = listOf("M12 4V1L8 5l4 4V6c3.31 0 6 2.69 6 6 0 1.01-.25 1.97-.7 2.8l1.46 1.46C19.54 15.03 20 13.57 20 12c0-4.42-3.58-8-8-8zm0 14c-3.31 0-6-2.69-6-6 0-1.01.25-1.97.7-2.8L5.24 7.74C4.46 8.97 4 10.43 4 12c0 4.42 3.58 8 8 8v3l4-4-4-4v3z"),
    name = "sync",
)

// 웹 DirectionIcon(viewBox 32) 경로 그대로.
internal val arrowLeft: ImageVector = svgLineIcon(32f, listOf("M18.5 10.5L13 16L18.5 21.5"), strokeWidth = 2.2f)
internal val arrowRight: ImageVector = svgLineIcon(32f, listOf("M13.5 10.5L19 16L13.5 21.5"), strokeWidth = 2.2f)
