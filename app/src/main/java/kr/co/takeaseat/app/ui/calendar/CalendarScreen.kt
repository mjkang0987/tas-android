package kr.co.takeaseat.app.ui.calendar

import kr.co.takeaseat.app.ui.nav.LocalAsideToggle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kr.co.takeaseat.app.data.TasStore
import kr.co.takeaseat.app.domain.storeLabels
import kr.co.takeaseat.app.domain.noticeAlertsOf
import kr.co.takeaseat.app.domain.remindAlertLabel
import kr.co.takeaseat.app.domain.remindProgress
import kr.co.takeaseat.app.domain.remindTargets
import kr.co.takeaseat.app.domain.shouldAlertRemind
import kr.co.takeaseat.app.domain.UNASSIGNED_FILTER
import kr.co.takeaseat.app.domain.matchesCalendarAssignee
import kr.co.takeaseat.app.domain.effectiveCalendarAssignee
import kr.co.takeaseat.app.domain.CalendarView
import kr.co.takeaseat.app.domain.UNASSIGNED_COLOR
import kr.co.takeaseat.app.domain.bellIndicator
import kr.co.takeaseat.app.domain.messageKindForRequestDecision
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.data.currentRole
import kr.co.takeaseat.app.domain.showNaverSyncButton
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.domain.buildAssigneeColorMap
import kr.co.takeaseat.app.domain.upcomingReservations
import kr.co.takeaseat.app.domain.buildServiceColorMap
import kr.co.takeaseat.app.domain.knownFirstVisitDates
import kr.co.takeaseat.app.domain.morningAlertLabel
import kr.co.takeaseat.app.domain.morningTargets
import kr.co.takeaseat.app.domain.calendarVisibleMonths
import kr.co.takeaseat.app.domain.monthOf
import kr.co.takeaseat.app.ui.rememberServerQuery
import kr.co.takeaseat.app.ui.rememberMonthLoad
import kr.co.takeaseat.app.ui.map
import kr.co.takeaseat.app.domain.isNewCustomerVisit
import kr.co.takeaseat.app.domain.listDateWithin
import kr.co.takeaseat.app.domain.placeReservations
import kr.co.takeaseat.app.domain.storeClosedKind
import kr.co.takeaseat.app.domain.timelineRange
import kr.co.takeaseat.app.domain.timelineScaleFor
import kr.co.takeaseat.app.domain.toDateKey
import kr.co.takeaseat.app.domain.viewDates
import kr.co.takeaseat.app.domain.weekStart
import kr.co.takeaseat.app.ui.DetailSheets
import kr.co.takeaseat.app.ui.components.hexColor
import kr.co.takeaseat.app.ui.rememberDetailStack

/** 캘린더 탭 — 일·3일·주·월·년 보기(웹 `/day|three|week/yyyy/mm/dd`, `/month/yyyy/mm`, `/year/yyyy`). */
@Composable
fun CalendarScreen(
    store: TasStore,
    modifier: Modifier = Modifier,
    openReservationId: Int? = null,
    onReservationOpened: () -> Unit = {},
    command: CalendarCommand? = null,
    onCommandHandled: () -> Unit = {},
    onViewShown: (CalendarView) -> Unit = {},
) {
    val snapshot by store.snapshot.collectAsState()
    var dateKey by rememberSaveable { mutableStateOf(LocalDate.now().toDateKey()) }
    var view by rememberSaveable { mutableStateOf(CalendarView.Day) }
    // 월 보기 아래 목록의 날짜(웹 reservationListFilter) — 월에 들어오면 오늘, 달을 옮기면 따라간다.
    var listDateKey by rememberSaveable { mutableStateOf(LocalDate.now().toDateKey()) }
    // 연 보기 아래 목록의 달(1~12) — 해를 옮겨도 달은 그대로(웹 filterWithinTarget 'month').
    var listMonth by rememberSaveable { mutableStateOf(LocalDate.now().monthValue) }
    // 웹 calendarAssigneeId — null 전체보기, 0 미지정. 웹도 저장하지 않는다(새로 열면 전체보기).
    var assigneeFilter by rememberSaveable { mutableStateOf<Int?>(null) }
    val date = LocalDate.parse(dateKey)

    // 자정을 넘기면 '오늘'이 바뀐다 · 알림 종 '곧 시작'도 다시 센다 — 분이 바뀔 때마다
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val today = now.toLocalDate()
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            now = LocalDateTime.now()
        }
    }
    val upcoming = remember(snapshot.reservations, now) { upcomingReservations(snapshot.reservations, now) }
    var notifying by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }

    val serviceColorMap = remember(snapshot.services, snapshot.categoryBaseColors) {
        buildServiceColorMap(snapshot.services, snapshot.categoryBaseColors)
    }
    val assigneeColors = remember(snapshot.assignees) { buildAssigneeColorMap(snapshot.assignees) }
    val firstVisit = remember(snapshot) { knownFirstVisitDates(snapshot, store.partial) }
    val customers = remember(snapshot.customers) { snapshot.customers.associateBy { it.id } }
    val customerNames = remember(customers) { customers.mapValues { it.value.name } }
    // 전날 안내(웹 useRemindAlert): 설정 시각 이후 안 보낸 내일 예약이 있으면 배너·종 칸. 내일 달은 알림 창이라 늘 받아 둔다(monthsToLoad)
    val noticeList = LocalNoticeList.current
    val remindDate = today.plusDays(1).toDateKey()
    val remind = remember(snapshot.reservations, customers, remindDate) { remindProgress(remindTargets(snapshot.reservations, customers, remindDate)) }
    val remindLabel = remindAlertLabel(remind).takeIf { shouldAlertRemind(noticeAlertsOf(snapshot).eve, now, remind) }
    // 당일 아침(12단계): 오늘 시작 전 예약 중 안 보낸 것. 전날 것과 함께 뜨면 아침 것이 위(시작이 더 가깝다)
    val todayKey = today.toDateKey()
    val morning = remember(snapshot.reservations, customers, todayKey, now) { remindProgress(morningTargets(remindTargets(snapshot.reservations, customers, todayKey), now)) }
    val morningLabel = morningAlertLabel(morning).takeIf { shouldAlertRemind(noticeAlertsOf(snapshot).morning, now, morning) }
    val scale = remember(snapshot.services) { timelineScaleFor(snapshot.services) }

    // 담당자 필터로 거른 예약 — 타임라인·월·연·아래 목록이 모두 이걸 본다. 알림 종·신규 배지(첫 방문)는 거르지 않는다(웹과 같다).
    val filterId = effectiveCalendarAssignee(assigneeFilter, snapshot.assignees)
    val shown = remember(snapshot, filterId) {
        if (filterId == null) snapshot else snapshot.copy(reservations = snapshot.reservations.filter { matchesCalendarAssignee(it, filterId) })
    }
    // 웹 ReservationListSection — 목록 제목 뒤 ' · 이름'. 헤더 고르는 칸도 같은 이름을 보인다.
    val filterName = when (filterId) {
        null -> null
        UNASSIGNED_FILTER -> "미지정"
        else -> snapshot.assignees.firstOrNull { it.id == filterId }?.name
    }
    val labels = remember(snapshot.shopType) { storeLabels(snapshot.shopType) }
    // 취소·노쇼도 그대로 그린다(웹과 같이 빗금으로 구분).
    val reservationsByDate = remember(shown.reservations) { shown.reservations.groupBy { it.date } }
    val columns = remember(reservationsByDate, snapshot.storeSettings, dateKey, view, today, customers, firstVisit, assigneeColors) {
        if (view == CalendarView.Month || view == CalendarView.Year) return@remember emptyList()
        viewDates(date, view).map { day ->
            val key = day.toDateKey()
            TimelineColumn(
                date = day,
                items = placeReservations(reservationsByDate[key].orEmpty()).map { placed ->
                    val r = placed.reservation
                    TimelineCardItem(
                        placed = placed,
                        color = hexColor(r.assigneeId?.let { assigneeColors[it] } ?: UNASSIGNED_COLOR),
                        customerName = customers[r.customerId]?.name,
                        isNewCustomer = isNewCustomerVisit(firstVisit[r.customerId], r.date),
                    )
                },
                closedKind = storeClosedKind(snapshot.storeSettings, key),
                isToday = day == today,
                faded = day.monthValue != date.monthValue,
            )
        }
    }

    // 열린 상세 창(예약 → 고객 → …) — 회전해도 유지
    val details = rememberDetailStack()
    // 예약 알림을 눌러 들어왔으면 그 예약 상세(지워진 예약이면 상세 창이 알아서 닫힌다)
    LaunchedEffect(openReservationId) {
        if (openReservationId != null) {
            details.openReservation(openReservationId)
            onReservationOpened()
        }
    }
    // 예약 추가 창 — null 이면 닫힘, "" 이면 헤더 ＋예약(오늘·지금), 날짜면 월 목록 ＋(그날 10:00).
    var creating by rememberSaveable { mutableStateOf<String?>(null) }
    // 웹 MobileViewTabs·Aside — 일·3일·월·년은 오늘로, 주는 오늘이 든 주(그 주 일요일)로. 월·년은 아래 목록도 오늘(이번 달).
    fun selectView(it: CalendarView) {
        view = it
        val now = LocalDate.now()
        dateKey = (if (it == CalendarView.Week) weekStart(now) else now).toDateKey()
        listDateKey = now.toDateKey()
        listMonth = now.monthValue
    }
    // 넓은 화면 왼쪽 메뉴에서 온 요청(보기 바꾸기·예약추가) — 알림 예약 열기와 같은 방식
    LaunchedEffect(command) {
        when (command) {
            is CalendarCommand.SelectView -> selectView(command.view)
            CalendarCommand.Create -> creating = ""
            null -> return@LaunchedEffect
        }
        onCommandHandled()
    }
    LaunchedEffect(view) { onViewShown(view) }

    // 웹 useBookingRequests — 온라인 예약을 켠 계정 매장만. 게스트는 서버가 없어 칸도 없다
    val server = store as? ServerStore
    val requests = server?.requests?.collectAsState()?.value?.takeIf { snapshot.useOnlineBooking == true }
    val toast = LocalToast.current
    val messageSheet = LocalMessageSheet.current
    // 네이버 예약 '지금 동기화': 연동한 매장의 오너만. 연동 상태는 캘린더에 들어올 때 한 번 받는다
    val role = currentRole(store)
    LaunchedEffect(server, role) { if (role == "owner") server?.loadNaverStatus() }
    val naverConnected = server?.naverConnected?.collectAsState()?.value == true
    val naverSyncing = server?.naverSyncing?.collectAsState()?.value == true
    // 서버 모드는 보는 달(±1·오늘 달)만 받는다 — 안 받은 달만 새로(웹 ensureVisibleMonths)
    val visibleMonths = remember(view, dateKey, listDateKey, listMonth) { calendarVisibleMonths(view, date, LocalDate.parse(listDateKey), listMonth) }
    LaunchedEffect(server, visibleMonths) { server?.showMonths(visibleMonths) }
    // 연 보기 칸의 건수·매출은 서버 요약(그 해 예약을 다 받지 않게)
    // 아래 예약 목록의 달: 받기 전·실패면 '예약이 없습니다' 대신 불러오는 중·다시 시도
    val listLoad = rememberMonthLoad(store, when (view) {
        CalendarView.Year -> "%d-%02d".format(date.year, listMonth)
        CalendarView.Month -> monthOf(listDateKey)
        else -> null // 일·주·3일 보기엔 아래 목록이 없다
    })
    val yearTotals = rememberServerQuery(server.takeIf { view == CalendarView.Year }, date.year, filterId) { yearSummary(date.year, filterId) }

    Column(modifier.fillMaxSize()) {
        CalendarHeader(view = view, date = date, onDateChange = {
            dateKey = it.toDateKey()
            listDateKey = listDateWithin(LocalDate.parse(listDateKey), it).toDateKey()
        }, onCreate = { creating = "" }, bell = bellIndicator(todo = requests?.size ?: 0, soon = upcoming.soon.size), onBell = { notifying = true }, onSearch = { searching = true },
            assignees = snapshot.assignees, assigneeFilter = filterId, assigneeFilterName = filterName, onAssigneeFilter = { assigneeFilter = it }, assigneeLabel = labels.assignee,
            naverSyncing = naverSyncing.takeIf { showNaverSyncButton(server != null, role, naverConnected) }, onNaverSync = { server?.syncNaver() })
        // 넓은 화면은 왼쪽 메뉴가 보기를 고른다(웹 MobileViewTabs 는 640px 이하만)
        if (LocalAsideToggle.current == null) CalendarViewTabs(selected = view, onSelect = ::selectView)
        if (morningLabel != null) RemindBanner(morningLabel, todayKey, dismissKey = MORNING_BANNER_DISMISSED_ON) { noticeList.open(todayKey) }
        if (remindLabel != null) RemindBanner(remindLabel, todayKey, showHint = morningLabel == null) { noticeList.open(remindDate) }
        if (view == CalendarView.Year) {
            YearView(
                year = date.year,
                today = today,
                selectedMonth = listMonth,
                snapshot = shown,
                // 서버 모드는 받은 달만 있어 세면 틀린다: 받기 전엔 불러오는 중, 실패면 다시 시도
                monthTotals = if (server != null) yearTotals.state.map { list -> list.map { it.count to it.revenue } } else null,
                onRetryTotals = yearTotals.retry,
                filterName = filterName,
                customerNames = customerNames,
                firstVisit = firstVisit,
                assigneeColors = assigneeColors,
                serviceColorMap = serviceColorMap,
                onSelectMonth = { listMonth = it },
                onOpenMonth = { month ->
                    // 웹 '자세히' — 그 달 월 보기. 목록은 오늘이 그 달이면 오늘, 아니면 1일(웹도 결과가 같다).
                    val first = LocalDate.of(date.year, month, 1)
                    dateKey = first.toDateKey()
                    listDateKey = listDateWithin(LocalDate.now(), first).toDateKey()
                    view = CalendarView.Month
                },
                onReservationClick = { details.openReservation(it) },
                onCustomerClick = { details.openCustomer(it) },
                listLoad = listLoad,
                modifier = Modifier.weight(1f),
            )
        } else if (view == CalendarView.Month) {
            MonthView(
                date = date,
                today = today,
                selected = LocalDate.parse(listDateKey),
                snapshot = shown,
                filterName = filterName,
                reservationsByDate = reservationsByDate,
                customerNames = customerNames,
                firstVisit = firstVisit,
                assigneeColors = assigneeColors,
                serviceColorMap = serviceColorMap,
                onSelect = { listDateKey = it.toDateKey() },
                onReservationClick = { details.openReservation(it) },
                onCustomerClick = { details.openCustomer(it) },
                listLoad = listLoad,
                onCreate = { creating = it.toDateKey() },
                modifier = Modifier.weight(1f),
            )
        } else key(view) {
            // 뷰마다 스크롤을 새로 잡는다(웹도 뷰 종류마다 새 노드 — 주에서 민 가로 위치가 남지 않게).
            CalendarTimeline(
                view = view,
                hours = timelineRange(snapshot.storeSettings.businessHours),
                scale = scale,
                columns = columns,
                serviceColorMap = serviceColorMap,
                onReservationClick = { details.openReservation(it) },
                onDateClick = {
                    dateKey = it.toDateKey()
                    view = CalendarView.Day
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    DetailSheets(store, details)

    if (notifying) {
        LaunchedEffect(Unit) { server?.refreshRequests() }
        NotificationCenterSheet(
            upcoming = upcoming,
            customerNames = customerNames,
            assignees = remember(snapshot.assignees) { snapshot.assignees.associateBy { it.id } },
            assigneeColors = assigneeColors,
            onOpenReservation = { details.openReservation(it) },
            onDismiss = { notifying = false },
            requests = requests,
            notices = listOfNotNull(
                morningLabel?.let { NoticeAlertItem("당일 아침 안내", it) { noticeList.open(todayKey) } },
                remindLabel?.let { NoticeAlertItem("전날 안내", it) { noticeList.open(remindDate) } },
            ),
            decide = { req, decision ->
                server?.decideBooking(req.id, null, decision, null).also { error ->
                    // 웹: 예약이 바뀌는 결정(수락, 신규 거절) 뒤 손님 안내를 권한다
                    val kind = messageKindForRequestDecision(req.kind, decision)
                    // 받은 달 밖 예약이면 그 달을 받은 뒤(안내 창은 스냅샷에서 예약을 찾는다)
                    if (error == null && kind != null && req.legacyId != null && server != null && server.findReservation(req.legacyId)) {
                        toast.offerReservationMessage(messageSheet, server.snapshot.value, req.legacyId, kind)
                    }
                }
            },
        )
    }

    if (searching) {
        CustomerSearchSheet(snapshot.customers, onSelect = { searching = false; details.openCustomer(it) }, onDismiss = { searching = false })
    }

    creating?.let { day ->
        ReservationCreateSheet(
            store,
            onDismiss = { creating = null },
            initialDate = day.ifEmpty { null },
            initialStart = if (day.isEmpty()) null else "10:00",
        )
    }
}

/** 넓은 화면 왼쪽 메뉴가 캘린더에 보내는 요청. */
sealed interface CalendarCommand {
    data class SelectView(val view: CalendarView) : CalendarCommand
    data object Create : CalendarCommand
}
