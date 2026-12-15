package kr.co.takeaseat.app.ui.settings

import kr.co.takeaseat.app.ui.components.readableWidth
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import android.app.NotificationManager
import kr.co.takeaseat.app.domain.REMINDER_LEAD_OPTIONS
import kr.co.takeaseat.app.domain.reminderLeadLabel
import kr.co.takeaseat.app.notify.ReminderScheduler
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.components.TasSelect
import kr.co.takeaseat.app.ui.components.ToastType
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.takeaseat.app.data.GuestStore
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.data.SessionStore
import kr.co.takeaseat.app.data.isStaff
import kr.co.takeaseat.app.data.currentRole
import kr.co.takeaseat.app.data.currentUserId
import androidx.compose.ui.text.style.TextOverflow
import kr.co.takeaseat.app.data.TasStore
import kr.co.takeaseat.app.domain.storeLabels
import kr.co.takeaseat.app.ui.components.ScreenHeader
import kr.co.takeaseat.app.ui.components.svgLineIcon
import kr.co.takeaseat.app.ui.nav.TabIconKind
import kr.co.takeaseat.app.ui.nav.toImageVector
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/** 설정 탭 안의 화면 — 메뉴(null) 또는 하위 화면. 글자로 둬 회전해도 남는다. */
object SettingsPage {
    const val STORE = "store"
    const val SERVICE = "service"
    const val ASSIGNEE = "assignee"
    const val POINT = "point"
    const val MESSAGE = "message"
    const val ACCOUNT = "account"
    const val MEMBERSHIP = "membership"
    const val COUPON = "coupon"
    const val BOOKING = "booking"
    const val NOTICE = "notice"
    const val SNS = "sns"
    const val MEMBER = "member"
}

/**
 * 웹 `/menu`(모바일 설정) — 위 카드(매장명·게스트) · 항목 묶음 · 이용약관·개인정보처리방침.
 * 아직 없는 화면의 줄은 숨긴다. 적립금 관리는 적립금 시스템을 켰을 때만, 계정 관리는 로그인했을 때만(iOS 와 같이), 멤버(staff)는 계정 관리만.
 * [onLoggedOut] — 게스트 로그아웃으로 데이터를 지운 뒤 처음 화면(캘린더)으로. [session] 이 있으면 계정 매장 — 웹처럼 확인 없이 로그아웃.
 * [page] 가 있으면 그 하위 화면 — 뒤로 가기·설정 탭 다시 누르기로 메뉴로 돌아온다(웹은 탭을 다시 눌러 /menu 로).
 */
@Composable
fun SettingsScreen(
    store: TasStore, page: String?, onPage: (String?) -> Unit, onLoggedOut: () -> Unit, modifier: Modifier = Modifier,
    session: SessionStore? = null,
    onLinkAccount: (() -> Unit)? = null, // 게스트 — 데이터를 지우지 않고 로그인 화면으로(로그인하면 이관)
) {
    val snapshot by store.snapshot.collectAsState()
    val labels = remember(snapshot.shopType) { storeLabels(snapshot.shopType) }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    val profile = session?.profile?.collectAsState()?.value
    val role = currentRole(session)
    val staff = isStaff(role)
    // 웹 isSettingsMenuVisible — 멤버는 계정 관리 말고 하위 화면에 들어가지 않는다(안내 메시지 시트의 '문구 수정' 등 다른 길로 와도 메뉴)
    val owner = role == "owner" && session != null && store is ServerStore // 웹: SNS 연동·멤버 관리는 오너만
    val shown = when {
        staff && page != SettingsPage.ACCOUNT -> null
        !owner && (page == SettingsPage.SNS || page == SettingsPage.MEMBER) -> null
        else -> page
    }
    if (shown != null) BackHandler { onPage(null) }
    when (shown) {
        SettingsPage.ACCOUNT -> if (session != null) AccountScreen(session, role, profile, modifier)
        SettingsPage.STORE -> StoreManageScreen(store, modifier)
        SettingsPage.SERVICE -> ServiceManageScreen(store, modifier)
        SettingsPage.ASSIGNEE -> AssigneeManageScreen(store, modifier)
        SettingsPage.POINT -> PointManageScreen(store, modifier)
        SettingsPage.MEMBERSHIP -> if (store is ServerStore) MembershipManageScreen(store, modifier)
        SettingsPage.COUPON -> if (store is ServerStore) CouponManageScreen(store, modifier)
        SettingsPage.BOOKING -> if (store is ServerStore) BookingSettingsScreen(store, modifier)
        SettingsPage.NOTICE -> if (store is ServerStore) NoticeManageScreen(store, modifier)
        SettingsPage.MESSAGE -> MessageTemplateScreen(store, modifier)
        SettingsPage.SNS -> if (store is ServerStore && session != null) SnsLinkingScreen(store, session, modifier)
        SettingsPage.MEMBER -> if (store is ServerStore) MemberManageScreen(store, owner, myUserId = currentUserId(session), modifier = modifier)
        else -> Column(modifier.fillMaxSize()) {
            ScreenHeader("설정")
            SettingsMenu(
                storeName = snapshot.storeName, serviceLabel = labels.service, assigneeLabel = labels.assignee, usePointSystem = snapshot.usePointSystem == true,
                // 웹 isSettingsMenuVisible — 회원권·쿠폰은 서버가 있어야 해 게스트엔 켜져 있어도 감춘다
                useMembershipSystem = store is ServerStore && snapshot.useMembershipSystem == true,
                useCouponSystem = store is ServerStore && snapshot.useCouponSystem == true,
                useOnlineBooking = store is ServerStore && snapshot.useOnlineBooking == true,
                guest = session == null, staff = staff, owner = owner, name = profile?.nickname, email = profile?.email,
                onPage = onPage, onGuide = { showGuide = true }, onLogout = session?.let { it::signOut } ?: { confirmLogout = true },
            )
            if (confirmLogout) GuestLogoutConfirm(store, onLinkAccount, onDismiss = { confirmLogout = false }, onLoggedOut = onLoggedOut)
            if (showGuide) GuideSheet(onDismiss = { showGuide = false })
        }
    }
}

/** 게스트 로그아웃 확인 — 웹 AsideGuestLogout 문구. 설정 메뉴와 넓은 화면 왼쪽 메뉴가 같이 쓴다. 확인하면 이 기기 게스트 데이터를 지운다. */
@Composable
internal fun GuestLogoutConfirm(store: TasStore, onLinkAccount: (() -> Unit)?, onDismiss: () -> Unit, onLoggedOut: () -> Unit) {
    val context = LocalContext.current
    val toast = LocalToast.current
    // 'SNS 계정 연동' 안내는 로그인을 켠 빌드에서만(로그인 화면이 없으면 갈 곳이 없다)
    ConfirmSheet(
        title = "로그아웃할까요?",
        message = "이 기기에 저장된 예약·서비스·담당자·고객명단이 모두 삭제되며, 되돌릴 수 없습니다.",
        confirm = "로그아웃",
        onDismiss = onDismiss,
        extra = onLinkAccount?.let { link -> {
            Text(
                "SNS 계정을 연동하면 지금 데이터를 계정에 보관하고 다른 기기에서도 쓸 수 있습니다.",
                color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, lineHeight = 19.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
            Text(
                "SNS 계정 연동하기",
                color = TasColors.Brand, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).wrapContentHeight()
                    .clickable(role = Role.Button) { onDismiss(); link() },
            )
        } },
    ) {
        onDismiss()
        (store as? GuestStore)?.reset()
        ReminderScheduler.sync(context, force = true) // 로그인 화면으로 가면 달력이 사라져 데이터 변경 sync 가 안 돈다: 지운 예약·안내 알람을 지금 거둔다
        context.getSystemService(NotificationManager::class.java)?.cancelAll() // 지운 예약의 알림이 남지 않게
        toast.show("로그아웃되었습니다.")
        onLoggedOut()
    }
}

@Composable
private fun SettingsMenu(
    storeName: String?, serviceLabel: String, assigneeLabel: String, usePointSystem: Boolean, useMembershipSystem: Boolean, useCouponSystem: Boolean, useOnlineBooking: Boolean, guest: Boolean, staff: Boolean, owner: Boolean, name: String?, email: String?,
    onPage: (String) -> Unit, onGuide: () -> Unit, onLogout: () -> Unit,
) {
    val context = LocalContext.current
    fun openWeb(path: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$WEB_ORIGIN$path"))) }
    // 웹 StyledPage — 12 12 24, 사이 14
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).readableWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 웹 StyledHeaderCard — 매장명(11 굵게 회색) · 게스트/별명(18 굵게) · 이메일(12 회색)
        Column(
            Modifier.fillMaxWidth().clip(GroupShape).background(TasColors.Surface).border(1.dp, TasColors.LightGray, GroupShape).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (!storeName.isNullOrBlank()) Text(storeName, color = TasColors.DarkGray2, fontSize = TasSizes.XSmallFont, fontWeight = FontWeight.SemiBold)
            Text(if (guest) "게스트" else name ?: "-", color = TasColors.Black, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (!guest && !email.isNullOrEmpty()) {
                Text(email, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        MenuGroup {
            // 웹 isSettingsMenuVisible — 멤버(staff)는 고객 명단(아래 탭)·계정 관리만
            if (!staff) {
                MenuRow(StoreIcon, "매장 관리") { onPage(SettingsPage.STORE) }
                // 웹 settingsMenu — 적립금 시스템을 켠 매장만
                if (usePointSystem) {
                    MenuDivider()
                    MenuRow(PointIcon, "적립금 관리") { onPage(SettingsPage.POINT) }
                }
                if (useMembershipSystem) {
                    MenuDivider()
                    MenuRow(MembershipIcon, "회원권 관리") { onPage(SettingsPage.MEMBERSHIP) }
                }
                if (useCouponSystem) {
                    MenuDivider()
                    MenuRow(CouponIcon, "쿠폰 관리") { onPage(SettingsPage.COUPON) }
                }
                // 웹 settingsMenu — 고객 예약 서비스를 켠 계정 매장만(공지는 예약 페이지에 보인다)
                if (useOnlineBooking) {
                    MenuDivider()
                    MenuRow(BookingIcon, "고객 예약 설정") { onPage(SettingsPage.BOOKING) }
                    MenuDivider()
                    MenuRow(NoticeIcon, "공지사항 관리") { onPage(SettingsPage.NOTICE) }
                }
                // 웹 settingsMenu 차례 — 적립금 다음, 서비스 앞
                MenuDivider()
                MenuRow(MessageIcon, "안내 메시지") { onPage(SettingsPage.MESSAGE) }
                MenuDivider()
                MenuRow(ServiceIcon, "$serviceLabel 관리") { onPage(SettingsPage.SERVICE) }
                MenuDivider()
                MenuRow(AssigneeIcon, "$assigneeLabel 관리") { onPage(SettingsPage.ASSIGNEE) }
            }
            // 웹 settingsMenu 차례 — 담당자 다음, 계정 관리 앞. 서버 로그인 오너만
            if (owner) {
                MenuDivider()
                MenuRow(SnsIcon, "SNS 연동") { onPage(SettingsPage.SNS) }
                MenuDivider()
                MenuRow(MemberIcon, "멤버 관리") { onPage(SettingsPage.MEMBER) }
            }
            // 웹 settingsMenu 마지막 'my' — 게스트는 계정이 없어 뺀다(iOS 와 같다)
            if (!guest) {
                if (!staff) MenuDivider()
                MenuRow(AccountIcon, "계정 관리") { onPage(SettingsPage.ACCOUNT) }
            }
        }
        // 웹 `/menu` 둘째 묶음 — 고객센터 · 사용 안내 · 로그아웃(꺾쇠 없음).
        // 아래 안내 줄은 iOS 문구와 같다.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MenuGroup {
                MenuRow(InquiryIcon, "고객센터", onClickLabel = "웹 페이지 열기") { openWeb("/inquiry") }
                MenuDivider()
                MenuRow(GuideIcon, "사용 안내", onClick = onGuide)
                MenuDivider()
                MenuRow(LogoutIcon, "로그아웃", chevron = false, onClick = onLogout)
            }
            if (guest) Text(
                "게스트 데이터는 이 기기에만 저장돼요. 로그아웃하면 모두 삭제됩니다. 로그인하면 데이터를 계정으로 옮길 수 있어요.",
                color = TasColors.DarkGray2, fontSize = TasSizes.XSmallFont, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
        // 웹에 없는 안드로이드 기능(지시자 2026-10-22) — 예약 시각 전 휴대폰 알림
        MenuGroup { ReminderRow() }
        // 웹 StyledLegalLinks — 11 회색, 사이 6 16
        FlowRow(Modifier.padding(start = 6.dp, end = 6.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LegalLink("이용약관") { openWeb("/terms") }
            LegalLink("개인정보처리방침") { openWeb("/privacy") }
            if (!guest) LegalLink("개인정보 처리위탁") { openWeb("/dpa") }
        }
    }
}

/**
 * 예약 알림 줄 — 메뉴 줄과 같은 모양(아이콘 상자·이름)에 오른쪽은 › 대신 고르는 칸(끔·10분·30분·1시간 전).
 * 켤 때 알림 권한이 없으면(Android 13+) 묻고, 거절하면 휴대폰 설정에서 켜라고 알린다.
 */
@Composable
private fun ReminderRow() {
    val context = LocalContext.current
    val toast = LocalToast.current
    var lead by remember { mutableIntStateOf(ReminderScheduler.leadMinutes(context)) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) toast.show("알림 권한이 꺼져 있어 알림을 보낼 수 없습니다. 휴대폰 설정에서 켜 주세요.", ToastType.Info)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).background(TasColors.BrandBg), contentAlignment = Alignment.Center) {
            Icon(BellIcon, contentDescription = null, tint = TasColors.Brand, modifier = Modifier.size(18.dp))
        }
        // 이름은 옆 고르는 칸이 "예약 알림, 30분 전" 으로 함께 읽는다 — 글자만 따로 한 번 더 읽히지 않게
        Text("예약 알림", color = TasColors.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).clearAndSetSemantics {})
        TasSelect(
            label = "예약 알림",
            options = REMINDER_LEAD_OPTIONS.map(::reminderLeadLabel),
            selectedIndex = REMINDER_LEAD_OPTIONS.indexOf(lead).coerceAtLeast(0),
            onSelect = { index ->
                lead = REMINDER_LEAD_OPTIONS[index]
                ReminderScheduler.setLeadMinutes(context, lead)
                if (lead > 0 && Build.VERSION.SDK_INT >= 33 && !ReminderScheduler.hasNotificationPermission(context)) {
                    askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            showLabel = false,
            compact = true,
            modifier = Modifier.width(104.dp),
        )
    }
}

/** 웹 rowBase border-top — 줄 사이 1px 옅은 회색(첫 줄 위는 없음). */
@Composable
internal fun MenuDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(TasColors.LightGray))
}

/** 웹 StyledGroup — 1px 옅은 회색 테두리, 8 둥글게, 줄 사이 1px. */
@Composable
internal fun MenuGroup(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(GroupShape).background(TasColors.Surface).border(1.dp, TasColors.LightGray, GroupShape)) { content() }
}

/** 웹 StyledRow — 52 높이, 좌우 14, 아이콘 상자 30(브랜드 옅은 배경) · 이름 14 굵게 · › . */
@Composable
private fun MenuRow(icon: ImageVector, label: String, chevron: Boolean = true, onClickLabel: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).background(TasColors.BrandBg), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = TasColors.Brand, modifier = Modifier.size(18.dp))
        }
        Text(label, color = TasColors.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (chevron) Icon(ChevronRightIcon, contentDescription = null, tint = TasColors.DarkGray2, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun LegalLink(text: String, onClick: () -> Unit) {
    Text(text, color = TasColors.DarkGray2, fontSize = TasSizes.XSmallFont,
        modifier = Modifier.heightIn(min = 24.dp).wrapContentHeight(Alignment.CenterVertically).clickable(role = Role.Button, onClickLabel = "웹 페이지 열기", onClick = onClick))
}

internal const val WEB_ORIGIN = "https://takeaseat.co.kr"
private val GroupShape = RoundedCornerShape(8.dp) // --radius-lg

// 웹 AsideMenuIcon(viewBox 24, 선 1.8) · 줄 끝 꺾쇠(선 2)
// 웹 AsideMenuIcon(viewBox 24, 선 1.8) — 넓은 화면 왼쪽 메뉴와 같은 그림(TabIconKind)
private val StoreIcon = TabIconKind.Store.toImageVector(1.8f)
private val BellIcon = TabIconKind.Bell.toImageVector(1.8f)
private val PointIcon = TabIconKind.Point.toImageVector(1.8f)
private val MembershipIcon = TabIconKind.Membership.toImageVector(1.8f)
private val CouponIcon = TabIconKind.Coupon.toImageVector(1.8f)
private val BookingIcon = TabIconKind.Booking.toImageVector(1.8f)
private val NoticeIcon = TabIconKind.Notice.toImageVector(1.8f)
private val AssigneeIcon = TabIconKind.Assignee.toImageVector(1.8f)
private val ServiceIcon = TabIconKind.Service.toImageVector(1.8f)
// 웹 AsideMenuIcon inquiry·guide, AuthActionIcon logout(선 1.8)
private val InquiryIcon = TabIconKind.Inquiry.toImageVector(1.8f)
private val GuideIcon = TabIconKind.Guide.toImageVector(1.8f)
internal val LogoutIcon = TabIconKind.Logout.toImageVector(1.8f)
private val MessageIcon = TabIconKind.Message.toImageVector(1.8f)
private val AccountIcon = TabIconKind.Account.toImageVector(1.8f)
private val SnsIcon = TabIconKind.Sns.toImageVector(1.8f)
private val MemberIcon = TabIconKind.Member.toImageVector(1.8f)
private val ChevronRightIcon = svgLineIcon(24f, listOf("M9 6l6 6-6 6"), strokeWidth = 2f, name = "chevron-right")
