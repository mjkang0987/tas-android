package kr.co.takeaseat.app.ui.customers

import kr.co.takeaseat.app.ui.Load
import kr.co.takeaseat.app.ui.components.LoadError
import kr.co.takeaseat.app.ui.rememberCustomerReservations
import kr.co.takeaseat.app.ui.valueOrNull
import kr.co.takeaseat.app.ui.rememberServerQuery
import androidx.compose.foundation.layout.BoxWithConstraints
import kr.co.takeaseat.app.ui.components.readablePadding
import kr.co.takeaseat.app.ui.nav.LocalAsideToggle
import kr.co.takeaseat.app.ui.DetailSheets
import kr.co.takeaseat.app.ui.rememberDetailStack
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import kr.co.takeaseat.app.domain.MEMO_TAG_COLORS
import kr.co.takeaseat.app.ui.components.PageHero
import kr.co.takeaseat.app.ui.components.ScreenHeader
import androidx.compose.foundation.layout.PaddingValues
import kr.co.takeaseat.app.domain.addMemoTag
import kr.co.takeaseat.app.domain.findMatchRange
import kr.co.takeaseat.app.domain.rechargePoints
import kr.co.takeaseat.app.domain.removeMemoTag
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.data.TasStore
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.CustomerMemoTag
import kr.co.takeaseat.app.domain.CustomerReservationGroup
import kr.co.takeaseat.app.domain.CustomerStats
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.ServiceItem
import kr.co.takeaseat.app.domain.servicePriceTotal
import kr.co.takeaseat.app.domain.UNASSIGNED_COLOR
import kr.co.takeaseat.app.domain.buildAssigneeColorMap
import kr.co.takeaseat.app.domain.buildServiceColorMap
import kr.co.takeaseat.app.domain.customerListOrder
import kr.co.takeaseat.app.domain.customerStats
import kr.co.takeaseat.app.domain.formatPrice
import kr.co.takeaseat.app.domain.formatTel
import kr.co.takeaseat.app.domain.groupedCustomerReservations
import kr.co.takeaseat.app.domain.searchCustomers
import kr.co.takeaseat.app.domain.toDateKey
import kr.co.takeaseat.app.ui.calendar.ReservationInfoCard
import kr.co.takeaseat.app.ui.components.AddPill
import kr.co.takeaseat.app.ui.components.ServiceChipList
import kr.co.takeaseat.app.ui.components.StatusBadge
import kr.co.takeaseat.app.ui.components.TasTextField
import kr.co.takeaseat.app.ui.components.backgroundForWhiteText
import kr.co.takeaseat.app.ui.components.hexColor
import kr.co.takeaseat.app.ui.components.lineBox
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.drawBehindThemed
import kr.co.takeaseat.app.ui.theme.TasShapes
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 `/address`(고객 명단) 모바일 — 헤더 · 소개(CUSTOMER) · 검색(이름·초성·연락처·메모) · 고객 행(펼치면 메모 태그 + 예약 묶음 카드).
 * 예약 카드를 누르면 캘린더와 같은 예약 상세 시트.
 * 펼친 행의 메모 태그는 추가·삭제(웹 AddressCustomerTags — 한 번에 한 고객).
 * 헤더 오른쪽 '+ 고객' → 고객 추가 시트. 펼친 행에 적립금 충전·이력(웹 AddressCustomerRecharge).
 * 고객 이름을 누르면 고객 상세 시트(웹 CustomerDetail). 병합(선택 체크)은 게스트라 없다(10-4 건너뜀).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CustomersScreen(store: TasStore, modifier: Modifier = Modifier, addRequested: Boolean = false, onAddHandled: () -> Unit = {}) {
    val snapshot by store.snapshot.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var openIds by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var adding by rememberSaveable { mutableStateOf(false) }
    // 넓은 화면 왼쪽 메뉴의 '고객추가'
    LaunchedEffect(addRequested) { if (addRequested) { adding = true; onAddHandled() } }
    // 열린 상세 창(고객 → 예약 → …) — 연 순서대로 쌓는다
    val details = rememberDetailStack()
    // 웹 address.tsx — 메모 태그는 한 번에 한 고객만 편집, 입력·고른 색은 화면에 하나
    var tagEditingId by rememberSaveable { mutableStateOf<Int?>(null) }
    var tagInput by rememberSaveable { mutableStateOf("") }
    var tagColor by rememberSaveable { mutableStateOf(MEMO_TAG_COLORS[0].first) }
    val today = LocalDate.now().toDateKey()

    val ordered = remember(snapshot.customers) { customerListOrder(snapshot.customers) }
    val matches = remember(ordered, query) { searchCustomers(ordered, query) }
    // 펼친 행의 예약 — 서버 모드는 고객별 조회(받은 달은 화면 값), 게스트는 스냅샷
    val byCustomer = rememberCustomerReservations(store, snapshot, openIds)
    // 고객별 통계: 서버 모드는 서버 집계(웹 useServerCustomerSummaries — 받은 달만 세면 틀린다).
    // 받기 전·실패면 null: 행은 건수 자리만 지키고 숨기며, 검색칸 아래에 불러오는 중·다시 시도(웹 #369)
    val server = store as? ServerStore
    val serverStats = rememberServerQuery(server) { customerSummaries().mapValues { it.value.stats() } }
    // 게스트 통계는 예약이 바뀔 때만 — 검색어를 칠 때마다 행마다 다시 세지 않게
    val statsById = remember(snapshot.reservations, today, server, serverStats.state) {
        if (server != null) serverStats.state.valueOrNull else snapshot.reservations.groupBy { it.customerId }.mapValues { (_, list) -> customerStats(list, today) }
    }
    val assigneeNames = remember(snapshot.assignees) { snapshot.assignees.associate { it.id to it.name } }
    val serviceColorMap = remember(snapshot.services, snapshot.categoryBaseColors) { buildServiceColorMap(snapshot.services, snapshot.categoryBaseColors) }
    val assigneeColors = remember(snapshot.assignees) { buildAssigneeColorMap(snapshot.assignees) }
    // 편집 중인 고객이 검색에서 빠지면(지운 태그로 검색 중 등) 편집도 끝 — 검색을 지웠을 때 편집 칸이 남아 있지 않게
    LaunchedEffect(matches) {
        if (tagEditingId != null && matches.none { it.customer.id == tagEditingId }) { tagEditingId = null; tagInput = "" }
    }

    Column(modifier.fillMaxSize()) {
        ScreenHeader("고객 명단") {
            // 캘린더의 '+ 예약' 자리 — 고객 화면에선 '+ 고객'(지시자 2026-10-20 — 웹 모바일도 같게 넣음, tas v0.64.7 #299)
            // 넓은 화면은 왼쪽 메뉴의 '고객추가'를 쓴다(웹 Header: 데스크톱은 aside 의 고객추가)
            if (LocalAsideToggle.current == null) AddPill("고객", description = "고객 추가", onClick = { adding = true })
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(maxWidth)) {
                item {
                    PageHero("CUSTOMER", "고객 정보, 예약 이력, 메모 태그를 관리합니다.", PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp))
                }
                stickyHeader {
                    // 웹 검색(위로 붙어 있다) — 32 높이 칸
                    Box(Modifier.fillMaxWidth().background(TasColors.Surface).padding(horizontal = 20.dp, vertical = 4.dp)) {
                        TasTextField(
                            label = "고객 검색",
                            value = query,
                            onValueChange = { query = it },
                            placeholder = "고객명, 연락처, 메모 검색",
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            showLabel = false,
                            compact = true,
                        )
                    }
                }
                if (server != null && serverStats.state !is Load.Ready) item {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        if (serverStats.state == Load.Failed) LoadError("예약 건수를 불러오지 못했어요", serverStats.retry, small = true)
                        else LoadingText(inline = true)
                    }
                }
                if (matches.isEmpty()) {
                    item {
                        Text("등록된 데이터가 없습니다", color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont,
                            modifier = Modifier.fillMaxWidth().padding(40.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
                items(matches, key = { it.customer.id }) { match ->
                    val customer = match.customer
                    val reservations = byCustomer.state[customer.id] ?: Load.Loading
                    val open = customer.id in openIds
                    CustomerRow(
                        customer = customer,
                        stats = statsById?.let { it[customer.id] ?: customerStats(emptyList(), today) },
                        matchedTags = match.matchedTags,
                        nameMatch = findMatchRange(customer.name, query.trim(), caseInsensitive = true),
                        open = open,
                        onNameClick = { details.openCustomer(customer.id) },
                        onToggle = {
                            openIds = if (open) openIds - customer.id else openIds + customer.id
                            // 편집 중에 접으면 편집도 끝 — 다시 펼쳤을 때 편집 칸·키보드가 갑자기 뜨지 않게
                            if (open && tagEditingId == customer.id) { tagEditingId = null; tagInput = "" }
                        },
                        serviceColorMap = serviceColorMap,
                    ) {
                        CustomerExpanded(
                            reservations, byCustomer.retry, today, serviceColorMap, assigneeColors, assigneeNames, snapshot.services,
                            memoSection = {
                                MemoTagSection(
                                    tags = customer.memoTags.orEmpty(),
                                    editing = tagEditingId == customer.id,
                                    input = tagInput,
                                    color = tagColor,
                                    onInput = { tagInput = it },
                                    onColor = { tagColor = it },
                                    onAdd = {
                                        // 못 더하면(빈 글자·같은 태그) 입력도 그대로 — 웹과 같다. 판단은 저장소의 최신 값으로.
                                        var added = false
                                        store.update { s -> addMemoTag(s, customer.id, tagInput, tagColor).also { added = it !== s } }
                                        if (added) tagInput = ""
                                    },
                                    onRemove = { text -> store.update { removeMemoTag(it, customer.id, text) } },
                                    onStart = { tagEditingId = customer.id; tagInput = "" },
                                    onFinish = { tagEditingId = null; tagInput = "" },
                                )
                            },
                            pointSection = {
                                CustomerPointSection(
                                    customer = customer,
                                    settings = snapshot.storeSettings.pointSettings,
                                    reservations = reservations.valueOrNull.orEmpty(),
                                    onCharge = { amount, paid, method, custom ->
                                        store.update { rechargePoints(it, customer.id, amount, paid, method, custom) }
                                    },
                                    onReservationClick = { details.openReservation(it.id) },
                                )
                            },
                        ) { details.openReservation(it.id) }
                    }
                }
                item { Box(Modifier.height(16.dp)) }
            }
        }
    }

    DetailSheets(store, details)
    if (adding) CustomerAddSheet(store, onDismiss = { adding = false })
}

/** 웹 HighlightMatch — 검색어가 걸린 구간만 연노랑 바탕(--warning-bg-soft), 글자색은 그대로. 웹의 모서리 2px 는 글자 배경에 줄 수 없다. */
@Composable
internal fun highlightMatch(text: String, range: IntRange?): AnnotatedString = buildAnnotatedString {
    append(text)
    if (range != null) addStyle(SpanStyle(background = TasColors.WarningBgSoft), range.first, range.last + 1)
}

/** 웹 AddressCustomerSummary(모바일 3줄) — 이름·연락처 / 최근 서비스 / 적립금 + 상태별 건수. 행 전체를 누르면 펼친다. */
@Composable
private fun CustomerRow(
    customer: Customer,
    stats: CustomerStats?, // null = 서버 집계를 아직 못 받음(받기 전·실패): 건수·최근 서비스를 그리지 않는다
    matchedTags: List<CustomerMemoTag>,
    nameMatch: IntRange?,
    open: Boolean,
    onToggle: () -> Unit,
    onNameClick: () -> Unit,
    serviceColorMap: Map<String, String>,
    expanded: @Composable () -> Unit,
) {
    val context = LocalContext.current
    Column(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .drawBehindThemed { colors ->
                // 웹: 접힘 1px 연회색, 펼침 2px 검정
                val h = (if (open) 2 else 1).dp.toPx()
                drawRect(if (open) colors.Black else colors.LightGray, topLeft = Offset(0f, size.height - h), size = Size(size.width, h))
            },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = if (open) "펼침" else "접힘" }
                .padding(top = 10.dp, bottom = 10.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // 웹 StyledNameButton — 이름을 누르면 고객 상세(행의 나머지는 펼치기)
                Text(highlightMatch(customer.name, nameMatch), color = TasColors.Black, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).heightIn(min = 24.dp).wrapContentHeight(Alignment.CenterVertically)
                        .clickable(role = Role.Button, onClickLabel = "고객 정보 보기", onClick = onNameClick))
                // 웹 tel: 링크 — 누르면 전화 앱(번호만 채움)
                if (customer.tel.isNotBlank()) {
                    Text(
                        formatTel(customer.tel),
                        color = TasColors.DarkGray,
                        fontSize = 14.sp,
                        modifier = Modifier
                            // 누르는 영역 높이 24 이상(WCAG 2.5.8) — 글자 줄(약 19)보다 조금 키운다
                            .heightIn(min = 24.dp)
                            .wrapContentHeight(Alignment.CenterVertically)
                            .clickable(role = Role.Button, onClickLabel = "전화 걸기") {
                                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${customer.tel}"))) }
                            },
                    )
                }
              }
                // 웹 StyledArrow — 오른쪽 작은 삼각형(펼치면 아래로)
                Box(
                    Modifier
                        .offset(x = 16.dp) // 웹은 행 오른쪽 여백(16) 바깥 끝에 붙는다
                        .size(10.dp)
                        .rotate(if (open) 90f else 0f)
                        .clearAndSetSemantics {}
                        .drawBehindThemed { colors ->
                            val p = Path().apply { moveTo(size.width * 0.25f, 0f); lineTo(size.width * 0.75f, size.height / 2); lineTo(size.width * 0.25f, size.height); close() }
                            drawPath(p, colors.DarkGray)
                        },
                )
            }
            if (matchedTags.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    matchedTags.forEach { MemoChip(it, small = true) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("최근 서비스", color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.Medium)
                if (stats?.recentService != null) ServiceChipList(stats.recentService, serviceColorMap)
                else if (stats != null) Text("-", fontSize = TasSizes.SmallFont, color = TasColors.Black)
            }
            // 자리가 모자라면(좁은 폰·큰 글자·큰 적립금) 상태 배지가 아랫줄로 내려간다(웹 flex-wrap, 배지는 오른쪽).
            // 적립금 글자는 줄바꿈하지 않는다 — 남는 폭(weight)에 맞추면 '171,850 / 원'처럼 금액이 두 줄로 깨졌다.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                // '적립금'과 금액 사이에서만 줄이 바뀐다(아주 큰 글자에서도 금액은 안 쪼개진다)
                FlowRow(Modifier.padding(end = 8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text("적립금 ", color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.Medium, softWrap = false)
                    Text(formatPrice(customer.points ?: 0), color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold, softWrap = false)
                }
                // 받기 전·실패면 자리만 지키고 숨긴다(0 을 보이지 않고, 받았을 때 행 높이가 바뀌지 않게) — 웹과 같다
                FlowRow(
                    if (stats == null) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier,
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StatusBadge("booked", "예약(${stats?.count(CustomerReservationGroup.Booked) ?: 0})")
                    StatusBadge("cancelled", "취소(${stats?.count(CustomerReservationGroup.Cancelled) ?: 0})")
                    StatusBadge("completed", "완료(${stats?.count(CustomerReservationGroup.Completed) ?: 0})")
                    StatusBadge("noshow", "노쇼(${stats?.count(CustomerReservationGroup.Noshow) ?: 0})")
                }
            }
        }
        if (open) Box(Modifier.padding(bottom = 12.dp)) { expanded() }
    }
}

/** 펼친 행 — 메모 태그(없으면 '메모 없음'), 예약 묶음(예약·완료·취소·노쇼, 카드는 미래 → 과거). */
@Composable
private fun CustomerExpanded(
    reservations: Load<List<Reservation>>,
    onRetry: () -> Unit,
    today: String,
    serviceColorMap: Map<String, String>,
    assigneeColors: Map<Int, String>,
    assigneeNames: Map<Int, String>,
    catalog: List<ServiceItem>,
    memoSection: @Composable () -> Unit,
    pointSection: @Composable () -> Unit,
    onReservationClick: (Reservation) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        memoSection()
        pointSection()
        when (reservations) {
            Load.Loading -> { LoadingText(); return@Column }
            Load.Failed -> { LoadError("예약 내역을 불러오지 못했어요", onRetry); return@Column }
            is Load.Ready -> Unit
        }
        val groups = groupedCustomerReservations(reservations.value, today)
        if (groups.isEmpty()) {
            Text("등록된 데이터가 없습니다", color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        groups.forEach { (group, list) ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${group.label} (${list.size})", color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
                list.forEach { r ->
                    val id = r.assigneeId?.takeIf { it != 0 }
                    ReservationInfoCard(
                        reservation = r,
                        serviceColorMap = serviceColorMap,
                        assigneeName = id?.let { assigneeNames[it] } ?: "미지정",
                        assigneeColor = hexColor(id?.let { assigneeColors[it] } ?: UNASSIGNED_COLOR),
                        displayPrice = r.price ?: servicePriceTotal(r.service, catalog),
                        onClick = { onReservationClick(r) },
                    )
                }
            }
        }
    }
}

/**
 * 웹 AddressCustomerTags — 보기: 태그(없으면 '메모 없음') + '추가'/'수정'.
 * 편집: 태그마다 ✕ → 색 8개 → 입력(자동 초점, 엔터 = 추가) + '추가' + '완료'.
 */
@Composable
private fun MemoTagSection(
    tags: List<CustomerMemoTag>,
    editing: Boolean,
    input: String,
    color: String,
    onInput: (String) -> Unit,
    onColor: (String) -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    onStart: () -> Unit,
    onFinish: () -> Unit,
) {
    if (!editing) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tags.isEmpty()) {
                Text("메모 없음", color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, modifier = Modifier.weight(1f))
            } else {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { MemoChip(it) }
                }
            }
            MemoButton(if (tags.isEmpty()) "추가" else "수정", onStart, description = if (tags.isEmpty()) "메모 태그 추가" else "메모 태그 수정")
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { tag -> MemoChip(tag, onRemove = { onRemove(tag.text) }) }
            }
        }
        MemoColorPalette(color, onColor)
        val focus = remember { FocusRequester() }
        // 웹 autoFocus — 편집을 열 때 한 번만. 목록을 스크롤해 이 줄이 다시 그려질 때·회전 뒤엔 다시 잡지 않는다(키보드가 갑자기 뜸).
        var autoFocused by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) { if (!autoFocused) { autoFocused = true; focus.requestFocus() } }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TasTextField(
                label = "메모 태그 입력",
                value = input,
                onValueChange = onInput,
                placeholder = "태그 입력",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                // 엔터 = 추가, 키보드는 그대로(이어서 칠 수 있게 — 웹과 같다)
                keyboardActions = KeyboardActions(onDone = { onAdd() }),
                showLabel = false,
                compact = true,
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 200.dp).focusRequester(focus),
            )
            MemoButton("추가", onAdd)
            MemoButton("완료", onFinish)
        }
    }
}

/** 메모 태그 색 8개(웹 ColorPickerButton) — [dot] 동그라미(고른 색은 2px 진회색 테두리), 누르는 영역은 24 이상. 고객 명단 18, 고객 상세 22. */
@Composable
internal fun MemoColorPalette(color: String, onColor: (String) -> Unit, dot: androidx.compose.ui.unit.Dp = 18.dp) {
    Row(Modifier.selectableGroup()) {
        MEMO_TAG_COLORS.forEach { (hex, name) ->
            val selected = color == hex
            Box(
                Modifier
                    .size(maxOf(24.dp, dot + 4.dp))
                    .selectable(selected, role = Role.RadioButton) { onColor(hex) }
                    .semantics { contentDescription = "태그 색 $name" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(dot)
                        .background(hexColor(hex), CircleShape)
                        .border(2.dp, if (selected) TasColors.DarkGray else Color.Transparent, CircleShape),
                )
            }
        }
    }
}

/** 웹 StyledMemoButton — 28 높이, 1px 옅은 회색 테두리, 4 둥글게, 흰 바탕, 10 진회색. */
@Composable
private fun MemoButton(text: String, onClick: () -> Unit, description: String = text) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier
            .heightIn(min = 28.dp)
            .clip(shape)
            .background(TasColors.Surface)
            .border(1.dp, TasColors.LightGray, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = TasColors.DarkGray, fontSize = TasSizes.TinyFont, modifier = Modifier.clearAndSetSemantics {}.lineBox(12.sp, TasSizes.TinyFont)) }
}

/**
 * 메모 태그 — 웹 ColorTag(soft, 4 둥글게). 검색에 걸린 태그는 작게(10, 위아래 1).
 * [onRemove] 가 있으면 편집 중 — 글자 뒤 ✕(누르는 영역 24, 웹처럼 흐리게 하지 않아 흰 글자 대비 유지).
 */
@Composable
internal fun MemoChip(tag: CustomerMemoTag, small: Boolean = false, onRemove: (() -> Unit)? = null) {
    if (onRemove != null) {
        Row(Modifier.background(backgroundForWhiteText(hexColor(tag.color)), TasShapes.RadiusSm).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // 긴 태그도 ✕ 자리는 남긴다(글자가 줄을 다 차지하면 ✕ 가 0 폭이 되어 지울 수 없었다)
            Text(tag.text, color = TasColors.White, fontSize = TasSizes.XSmallFont, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).lineBox(18.sp, TasSizes.XSmallFont))
            Box(
                Modifier
                    .size(24.dp)
                    .clickable(role = Role.Button, onClick = onRemove)
                    .semantics { contentDescription = "${tag.text} 태그 삭제" },
                contentAlignment = Alignment.Center,
            ) { Text("✕", color = TasColors.White, fontSize = TasSizes.TinyFont, modifier = Modifier.clearAndSetSemantics {}) }
        }
        return
    }
    Text(
        tag.text,
        color = TasColors.White,
        fontSize = if (small) TasSizes.TinyFont else TasSizes.XSmallFont,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = Modifier
            .background(backgroundForWhiteText(hexColor(tag.color)), TasShapes.RadiusSm)
            .padding(horizontal = if (small) 6.dp else 8.dp, vertical = if (small) 1.dp else 2.dp)
            // 줄 높이 고정 + 글자 가운데 — 영문(VIP)·한글 태그 높이가 달라 위아래가 어긋났다(상세 시트 MemoTag 와 같게)
            .lineBox(if (small) 14.sp else 18.sp, if (small) TasSizes.TinyFont else TasSizes.XSmallFont),
    )
}
