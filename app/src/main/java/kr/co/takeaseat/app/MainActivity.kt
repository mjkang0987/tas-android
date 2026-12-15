package kr.co.takeaseat.app

import kr.co.takeaseat.app.ui.calendar.LocalMessageSheet
import kr.co.takeaseat.app.ui.calendar.MessageSheetState
import kr.co.takeaseat.app.ui.calendar.LocalNoticeList
import kr.co.takeaseat.app.ui.calendar.NoticeListLayer
import kr.co.takeaseat.app.ui.calendar.NoticeListState
import kr.co.takeaseat.app.ui.calendar.ReservationMessageLayer
import kr.co.takeaseat.app.ui.components.ToastState
import kr.co.takeaseat.app.ui.components.ToastType
import kr.co.takeaseat.app.ui.components.ToastHost
import kr.co.takeaseat.app.ui.components.LocalToast
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import android.Manifest
import android.content.Intent
import android.graphics.Color
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import kr.co.takeaseat.app.notify.ReminderScheduler
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kr.co.takeaseat.app.data.GuestStore
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.ui.customers.MergeSuggestionHost
import kr.co.takeaseat.app.data.TasStore
import kr.co.takeaseat.app.data.seedDebugData
import kr.co.takeaseat.app.ui.calendar.CalendarScreen
import kr.co.takeaseat.app.ui.customers.CustomersScreen
import kr.co.takeaseat.app.ui.revenue.RevenueScreen
import kr.co.takeaseat.app.ui.settings.SettingsScreen
import kr.co.takeaseat.app.ui.nav.MobileTabBar
import kr.co.takeaseat.app.ui.nav.TasTab
import kr.co.takeaseat.app.ui.settings.SettingsPage
import kr.co.takeaseat.app.ui.settings.GuideSheet
import kr.co.takeaseat.app.ui.settings.GuestLogoutConfirm
import kr.co.takeaseat.app.ui.nav.WIDE_MIN
import kr.co.takeaseat.app.ui.nav.LocalAsideToggle
import kr.co.takeaseat.app.ui.nav.AsideToggle
import kr.co.takeaseat.app.ui.nav.AsidePrefs
import kr.co.takeaseat.app.ui.nav.AsideMenu
import kr.co.takeaseat.app.ui.nav.AsideDestination
import kr.co.takeaseat.app.ui.nav.AsideAccount
import kr.co.takeaseat.app.data.isStaff
import kr.co.takeaseat.app.data.currentRole
import kr.co.takeaseat.app.ui.calendar.CalendarCommand
import kr.co.takeaseat.app.domain.storeLabels
import kr.co.takeaseat.app.data.GuestMigration
import kr.co.takeaseat.app.data.AppConfig
import kr.co.takeaseat.app.ui.login.GuestMigrationLayer
import kr.co.takeaseat.app.domain.CalendarView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasTheme
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kr.co.takeaseat.app.data.SessionState
import kr.co.takeaseat.app.data.SessionStore
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.login.LoginScreen
import kr.co.takeaseat.app.ui.login.GuestConsentScreen
import kr.co.takeaseat.app.ui.login.GuestOnboardingScreen
import kr.co.takeaseat.app.domain.completeGuestOnboarding
import kr.co.takeaseat.app.domain.guestNeedsOnboarding

class MainActivity : ComponentActivity() {
    // 예약 알림을 눌러 열었을 때 띄울 예약 — 상세를 연 뒤 비운다
    private var openReservationId by mutableStateOf<Int?>(null)
    // 전날 안내 알림을 눌러 열었을 때 띄울 목록의 날짜. 목록을 연 뒤 비운다
    private var openNoticeDate by mutableStateOf<String?>(null)

    private val askNotificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 시스템 바 아이콘도 테마를 따른다(밝은 화면 = 어두운 아이콘, 어두운 화면 = 밝은 아이콘).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        // shortcut: 첫 실행 때 메인 스레드에서 작은 JSON 파일 하나를 읽는다. 데이터가 커지면 백그라운드 로드로 바꾼다.
        val store = GuestStore.forApp(this)
        ReminderScheduler.ensureChannel(this)
        if (ReminderScheduler.shouldAskPermissionOnce(this)) askNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        // 회전으로 다시 만들어질 때 같은 알림 인텐트로 상세를 또 열지 않게 처음 만들 때만
        if (savedInstanceState == null) {
            openReservationId = reminderTarget(intent)
            openNoticeDate = noticeTarget(intent)
        }
        val session = SessionStore.forApp(this).also { it.bootstrap() }
        // 브라우저에 가 있는 사이 프로세스가 죽었으면 로그인 콜백이 처음 인텐트로 온다
        if (savedInstanceState == null) fresh(intent)?.dataString?.let(session::handleCallback)
        setContent {
            TasTheme {
                val state by session.state.collectAsState()
                when (val s = state) {
                    // 저장된 토큰을 서버에 확인하는 동안(iOS '불러오는 중…')
                    SessionState.Loading -> Loading()
                    SessionState.SignedOut -> {
                        val authenticating by session.authenticating.collectAsState()
                        val error by session.lastError.collectAsState()
                        LoginScreen(authenticating, error, onLogin = { provider, invite -> openLogin(session.beginSignIn(provider, invite)) }, onGuest = session::enterGuest)
                    }
                    SessionState.Guest -> {
                        // 웹 게스트 진입 순서: 약관 동의 → 온보딩 → 메인
                        val consented by session.guestConsented.collectAsState()
                        val snapshot by store.snapshot.collectAsState()
                        // 예전 앱은 온보딩 없이 빈 매장으로 시작했다 — 쓰던 데이터가 있으면 온보딩을 마친 것으로(로그인 때 이관도 onboarded 를 본다)
                        LaunchedEffect(snapshot.onboarded) {
                            if (!snapshot.onboarded && !guestNeedsOnboarding(snapshot)) store.update { it.copy(onboarded = true) }
                        }
                        when {
                            !consented -> GuestConsentScreen(
                                onAgree = { session.agreeGuestTerms(permanent = !guestNeedsOnboarding(snapshot)) },
                                onDecline = session::leaveGuest,
                                onView = { slug -> runCatching { CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse("${AppConfig.apiBaseUrl}/$slug")) } },
                            )
                            guestNeedsOnboarding(snapshot) -> GuestOnboardingScreen(
                                onComplete = { name, types, services, assignees ->
                                    store.update { completeGuestOnboarding(it, name, types, services, assignees) }
                                    session.recordGuestTerms() // 웹: 서비스 개시 때 동의를 영구 기록
                                },
                                onSkip = {
                                    // 디버그 빌드는 '건너뛰기'로 예시 데이터가 든 매장을 연다(릴리스는 아무것도 안 함)
                                    seedDebugData(store)
                                    store.update { it.copy(onboarded = true) }
                                    session.recordGuestTerms()
                                },
                            )
                            else -> TasApp(store, openReservationId, onReservationOpened = { openReservationId = null }, openNoticeDate = openNoticeDate, onNoticeOpened = { openNoticeDate = null }, onGuestLoggedOut = session::leaveGuest,
                                onLinkAccount = session::linkAccount.takeIf { BuildConfig.LOGIN_ENABLED })
                        }
                    }
                    is SessionState.SignedIn -> {
                        val server = remember { ServerStore.forApp(this) }
                        val ready by server.ready.collectAsState()
                        val loadError by server.firstLoadError.collectAsState()
                        val migration = remember { GuestMigration.forApp(this) }
                        LaunchedEffect(s.user) {
                            server.refresh()
                            session.refreshProfile() // 설정 머리·계정 관리의 별명·이메일
                            migration.start(s.user.role, s.storeName) // 웹 _app: 로그인 직후 게스트 데이터를 계정으로
                        }
                        // 캐시 없이 처음 받기가 실패하면 빈 매장을 띄우지 않고 로그인 화면에 이유를 — 토큰은 남겨 다음 실행에 다시
                        LaunchedEffect(loadError) { loadError?.let(session::loadFailed) }
                        // 처음 로그인한 기기는 캐시가 없다 — 빈 매장을 잠깐 보이지 않게 받을 때까지 로딩
                        if (ready) TasApp(server, openReservationId, onReservationOpened = { openReservationId = null }, openNoticeDate = openNoticeDate, onNoticeOpened = { openNoticeDate = null }, onGuestLoggedOut = {}, session = session)
                        else Loading()
                        val phase by migration.phase.collectAsState()
                        val shopType = server.snapshot.collectAsState().value.shopType
                        val assigneeLabel = remember(shopType) { storeLabels(shopType).assignee }.also { migration.assigneeLabel = it }
                        GuestMigrationLayer(
                            phase, assigneeLabel,
                            onDiscard = migration::discard, onMerge = migration::merge, onRetry = migration::retry,
                            onToggle = migration::toggle, onComplete = migration::completeAssigneeMerge, onDismiss = migration::dismiss,
                            onAgree = migration::agree,
                            onDecline = { migration.decline(); session.signOut() }, // 웹: 동의 안 하면 로그아웃 — 게스트 데이터는 그대로('게스트로 사용하기'로 이어 쓴다)
                            onViewDpa = { runCatching { CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse("${AppConfig.apiBaseUrl}/dpa")) } },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.dataString?.let(SessionStore.forApp(this)::handleCallback) == true) return
        reminderTarget(intent)?.let { openReservationId = it }
        noticeTarget(intent)?.let { openNoticeDate = it }
    }

    override fun onResume() {
        super.onResume()
        // 콜백 없이 돌아왔으면(브라우저 닫기·뒤로) 로그인 취소 — onNewIntent(콜백)가 먼저 불린다
        SessionStore.forApp(this).browserClosed()
        // 다른 기기·온라인 예약으로 바뀌었을 수 있다 — 돌아올 때마다 계정 매장을 다시 받는다
        if (SessionStore.forApp(this).state.value is SessionState.SignedIn) ServerStore.forApp(this).refresh()
    }

    override fun onStop() {
        super.onStop()
        // 저장 파일은 뒤에서 쓴다 — 뒤로 간 앱은 언제든 죽을 수 있어 밀린 쓰기를 여기서 마친다(게스트 데이터는 이 파일뿐이다)
        GuestStore.forApp(this).flush()
        if (SessionStore.forApp(this).state.value is SessionState.SignedIn) ServerStore.forApp(this).flush()
    }

    // 웹 로그인을 Custom Tabs 로 — 진짜 브라우저라 Google OAuth 가 막히지 않고, 이미 로그인한 브라우저 쿠키도 쓴다(iOS ASWebAuthenticationSession 자리)
    private fun openLogin(url: String) {
        try {
            CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse(url))
        } catch (e: ActivityNotFoundException) {
            SessionStore.forApp(this).browserClosed()
        }
    }

    // 최근 앱에서 다시 열면 시스템이 처음 인텐트(알림·로그인 콜백)를 또 주므로 그때는 무시한다
    private fun fresh(intent: Intent?): Intent? = intent?.takeIf { it.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 }

    private fun reminderTarget(intent: Intent?): Int? =
        fresh(intent)
            ?.getIntExtra(ReminderScheduler.EXTRA_RESERVATION_ID, -1)?.takeIf { it >= 0 }

    private fun noticeTarget(intent: Intent?): String? = fresh(intent)?.getStringExtra(ReminderScheduler.EXTRA_NOTICE_DATE)
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize().background(TasColors.Surface), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = TasColors.Brand, modifier = Modifier.semantics { contentDescription = "불러오는 중" })
    }
}

@Composable
private fun TasApp(store: TasStore, openReservationId: Int?, onReservationOpened: () -> Unit, openNoticeDate: String?, onNoticeOpened: () -> Unit, onGuestLoggedOut: () -> Unit, session: SessionStore? = null, onLinkAccount: (() -> Unit)? = null) {
    var tab by rememberSaveable { mutableStateOf(TasTab.Calendar) }
    // 예약 알림 — 데이터가 바뀔 때마다(추가·변경·취소) 알람을 다시 맞춘다
    val context = LocalContext.current
    val snapshot by store.snapshot.collectAsState()
    LaunchedEffect(snapshot) { ReminderScheduler.sync(context) }
    // 알림을 눌러 들어오면 캘린더 탭에서 그 예약 상세
    LaunchedEffect(openReservationId) { if (openReservationId != null) tab = TasTab.Calendar }
    // 설정 탭 안의 하위 화면(서비스 관리 등) — 설정 탭을 누르면 늘 메뉴부터(웹 탭이 /menu 로 간다)
    var settingsPage by rememberSaveable { mutableStateOf<String?>(null) }
    // SNS 연결 결과 — 앱이 새로 열려 다른 화면에 떨어졌어도 결과(성공·실패 문구)가 보이는 SNS 화면으로
    if (session != null && store is ServerStore && currentRole(session) == "owner") {
        val linking by session.linking.collectAsState()
        LaunchedEffect(linking.error, linking.linked) {
            if ((linking.error != null || linking.linked != null) && (tab != TasTab.Settings || settingsPage != SettingsPage.SNS)) {
                tab = TasTab.Settings
                settingsPage = SettingsPage.SNS
            }
        }
    }
    // 웹 ToastContainer — 어느 화면에서든 LocalToast.current.show(…)
    val toast = remember { ToastState() }
    // 계정 매장 저장 실패(서버 데이터로 다시 맞춘 뒤) — 웹 토스트
    LaunchedEffect(store) { store.errors.collect { toast.show(it, ToastType.Error) } }
    LaunchedEffect(store) { (store as? ServerStore)?.notices?.collect { toast.show(it) } }
    // 예약 안내 보내기 시트 — 앱에 하나(웹 _app 의 ReservationMessageLayer)
    // 화면을 다시 만들면(회전 등) 닫힌다 — 되살리면 되살아난 상세 창 뒤에 깔려 가려졌다(창 순서는 만든 순서). 상세는 남아 다시 누르면 된다
    val messageSheet = remember { MessageSheetState() }
    // 전날 안내 목록(웹 _app 의 NoticeListLayer). 알림을 눌러 들어오면 캘린더 탭 위에 그 날 목록
    val noticeList = remember { NoticeListState() }
    LaunchedEffect(openNoticeDate) {
        if (openNoticeDate != null) {
            tab = TasTab.Calendar
            noticeList.open(openNoticeDate)
            onNoticeOpened()
        }
    }
    // 넓은 화면 왼쪽 메뉴가 화면에 보내는 요청(보기 바꾸기·예약추가·고객추가)
    var calendarCommand by remember { mutableStateOf<CalendarCommand?>(null) }
    var calendarView by rememberSaveable { mutableStateOf(CalendarView.Day) }
    var customerAdd by remember { mutableStateOf(false) }
    // 웹 aside-visible(localStorage) — 다시 켜도 열려 있던 그대로
    var asideOpen by rememberSaveable { mutableStateOf(AsidePrefs.open(context)) }
    // 왼쪽 메뉴 아래 사용 안내·게스트 로그아웃 확인(설정 메뉴와 같은 창)
    var asideGuide by rememberSaveable { mutableStateOf(false) }
    var asideLogout by rememberSaveable { mutableStateOf(false) }
    val loggedOut = { settingsPage = null; tab = TasTab.Calendar; onGuestLoggedOut() }
    CompositionLocalProvider(LocalToast provides toast, LocalMessageSheet provides messageSheet, LocalNoticeList provides noticeList) {
        // 웹 Header 의 자동 병합 추천 — 계정 매장만
        (store as? ServerStore)?.let { MergeSuggestionHost(it) }
        // 웹 641px 이상(펼친 폴드·태블릿) = 아래 탭바 대신 왼쪽 메뉴(웹 Aside). 640 이하 = 지금 그대로.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > WIDE_MIN
            Column(
                Modifier
                    .fillMaxSize()
                    // 상태 표시줄 자리는 늘 바탕색 — 어두운 메뉴 위면 밝은 화면의 어두운 시계·배터리 아이콘이 안 보인다
                    .background(TasColors.Surface)
                    .statusBarsPadding()
                    // 키보드가 뜨면 화면을 키보드 위까지로 줄인다(웹 모바일처럼 탭바는 키보드 위에) — 아래쪽 입력칸(고객 메모 태그 등)이 가리지 않게.
                    // 내비게이션 바 몫은 탭바가 이미 띄우므로 뺀다. 시트는 따로 창이라 각자 키보드를 피한다.
                    .windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars)),
            ) {
                // 화면은 한 자리에서만 그린다 — 좁/넓에 따라 부르는 자리가 다르면 Compose 가 다른 화면으로 보고
                // 새로 만들어, 접고 펼 때(640dp 넘나듦) 날짜·보기·열린 상세 같은 rememberSaveable 값이 처음으로 돌아간다.
                val aside = wide && asideOpen
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        // 좁을 땐 탭바가 내비게이션 바 몫을 띄운다
                        .then(if (wide) Modifier.background(if (asideOpen) TasColors.AsideBg else TasColors.Surface).navigationBarsPadding() else Modifier),
                ) {
                    if (aside) {
                        val labels = remember(snapshot.shopType) { storeLabels(snapshot.shopType) }
                        val profile = session?.profile?.collectAsState()?.value
                        val role = currentRole(session)
                        AsideMenu(
                            storeName = snapshot.storeName,
                            account = session?.let { AsideAccount(profile?.nickname, profile?.email, staff = isStaff(role), owner = role == "owner" && store is ServerStore) },
                            tab = tab,
                            calendarView = calendarView,
                            settingsPage = settingsPage,
                            usePointSystem = snapshot.usePointSystem == true,
                            useMembershipSystem = store is ServerStore && snapshot.useMembershipSystem == true,
                            useCouponSystem = store is ServerStore && snapshot.useCouponSystem == true,
                            useOnlineBooking = store is ServerStore && snapshot.useOnlineBooking == true,
                            serviceLabel = labels.service,
                            assigneeLabel = labels.assignee,
                            onSelectView = { tab = TasTab.Calendar; calendarCommand = CalendarCommand.SelectView(it) },
                            onCreateReservation = { tab = TasTab.Calendar; calendarCommand = CalendarCommand.Create },
                            onCreateCustomer = { tab = TasTab.Customers; customerAdd = true },
                            onOpen = { dest ->
                                when (dest) {
                                    AsideDestination.Revenue -> tab = TasTab.Revenue
                                    AsideDestination.Customers -> tab = TasTab.Customers
                                    else -> {
                                        tab = TasTab.Settings
                                        settingsPage = when (dest) {
                                            AsideDestination.Store -> SettingsPage.STORE
                                            AsideDestination.Point -> SettingsPage.POINT
                                            AsideDestination.Membership -> SettingsPage.MEMBERSHIP
                                            AsideDestination.Coupon -> SettingsPage.COUPON
                                            AsideDestination.Booking -> SettingsPage.BOOKING
                                            AsideDestination.Notice -> SettingsPage.NOTICE
                                            AsideDestination.Message -> SettingsPage.MESSAGE
                                            AsideDestination.Service -> SettingsPage.SERVICE
                                            AsideDestination.Assignee -> SettingsPage.ASSIGNEE
                                            AsideDestination.Sns -> SettingsPage.SNS
                                            AsideDestination.Member -> SettingsPage.MEMBER
                                            AsideDestination.Account -> SettingsPage.ACCOUNT
                                            else -> null
                                        }
                                    }
                                }
                            },
                            onGuide = { asideGuide = true },
                            // 설정 메뉴와 같다: 계정은 확인 없이, 게스트는 데이터가 지워지니 확인
                            onLogout = session?.let { it::signOut } ?: { asideLogout = true },
                        )
                    }
                    // 웹: 메뉴를 펴면 본문이 둥근 카드로 떠 보인다(위·오른쪽·아래 6)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(if (aside) Modifier.padding(top = 6.dp, end = 6.dp, bottom = 6.dp).clip(RoundedCornerShape(10.dp)).background(TasColors.Surface) else Modifier),
                    ) {
                        // 넓은 화면에서만 — 화면들은 이 값이 있으면 넓은 화면 배치(보기 탭·'+ 예약' 감춤 등)
                        CompositionLocalProvider(LocalAsideToggle provides if (wide) AsideToggle(asideOpen) {
                            asideOpen = !asideOpen
                            AsidePrefs.setOpen(context, asideOpen)
                        } else null) {
                            when (tab) {
                                TasTab.Calendar -> CalendarScreen(
                                    store, openReservationId = openReservationId, onReservationOpened = onReservationOpened,
                                    command = calendarCommand, onCommandHandled = { calendarCommand = null }, onViewShown = { calendarView = it },
                                )
                                TasTab.Customers -> CustomersScreen(store, addRequested = customerAdd, onAddHandled = { customerAdd = false })
                                TasTab.Revenue -> RevenueScreen(store)
                                TasTab.Settings -> SettingsScreen(store, settingsPage, onPage = { settingsPage = it }, onLoggedOut = loggedOut, session = session, onLinkAccount = onLinkAccount)
                            }
                        }
                    }
                }
                if (!wide) MobileTabBar(selected = tab, onSelect = {
                    if (it == TasTab.Settings) settingsPage = null
                    tab = it
                })
            }
        }
        if (asideGuide) GuideSheet(onDismiss = { asideGuide = false })
        if (asideLogout) GuestLogoutConfirm(store, onLinkAccount, onDismiss = { asideLogout = false }, onLoggedOut = loggedOut)
        NoticeListLayer(store)
        ReservationMessageLayer(store, onEditTemplates = {
            tab = TasTab.Settings
            settingsPage = SettingsPage.MESSAGE
        })
        ToastHost(toast, topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
    }
}
