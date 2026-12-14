package kr.co.takeaseat.app.ui.nav

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import kr.co.takeaseat.app.R
import kr.co.takeaseat.app.domain.CalendarView
import kr.co.takeaseat.app.ui.components.ChevronDownIcon
import kr.co.takeaseat.app.ui.settings.SettingsPage
import kr.co.takeaseat.app.ui.settings.WEB_ORIGIN
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasShapes
import kr.co.takeaseat.app.ui.theme.TasSizes

/** 넓은 화면이면 헤더 왼쪽 메뉴 버튼 상태 — 좁은 화면(아래 탭바)은 null. */
class AsideToggle(val open: Boolean, val toggle: () -> Unit)

val LocalAsideToggle = compositionLocalOf<AsideToggle?> { null }

/** 왼쪽 메뉴에서 고를 수 있는 곳 — 웹 `SETTINGS_SUBMENU`(매출·매장·적립금·서비스·담당자·고객 명단) + 앱 전용 예약 알림(설정 메뉴 화면). */
enum class AsideDestination { Revenue, Store, Point, Membership, Coupon, Booking, Notice, Message, Service, Assignee, Customers, Sns, Member, Account, AppSettings }

/** 로그인한 계정 — 웹 Aside 의 별명·이메일(누르면 계정 관리). [staff] 면 웹처럼 고객 명단·계정 관리만. */
data class AsideAccount(val name: String?, val email: String?, val staff: Boolean, val owner: Boolean = false)

/**
 * 웹 `layout/Aside.tsx` — 넓은 화면(웹 641px 이상, 접은 폰을 편 폴드 등)에서 아래 탭바 대신 쓰는 왼쪽 메뉴(200dp, 어두운 바탕).
 * 차례: 로고 · 매장명 · 게스트 / 예약관리(일·3일·주·월·년) / 예약추가 · 고객추가 / 설정(매출 … 고객 명단).
 * 웹에 있는 네이버 예약 연동은 앱에서 하지 않는다. SNS 연동·멤버 관리는 오너만(웹과 같다). 계정 관리는 로그인했을 때만(iOS 와 같이). 맨 아래 고객센터·사용 안내·로그아웃·약관.
 * 가로 맞춤은 iOS `WebAside` 와 같다: 메뉴 안쪽 좌우 [Inset] + 줄 안 [ItemPad] = 글자 시작선 하나, 하위만 20 들임 — 보라 칸이 양옆에서 뜬다.
 */
@Composable
fun AsideMenu(
    storeName: String?,
    account: AsideAccount?, // null = 게스트
    tab: TasTab,
    calendarView: CalendarView,
    settingsPage: String?,
    usePointSystem: Boolean,
    useMembershipSystem: Boolean = false, // 계정 매장에서 켰을 때만(게스트는 감춘다)
    useCouponSystem: Boolean = false,
    useOnlineBooking: Boolean = false,
    serviceLabel: String,
    assigneeLabel: String,
    onSelectView: (CalendarView) -> Unit,
    onCreateReservation: () -> Unit,
    onCreateCustomer: () -> Unit,
    onOpen: (AsideDestination) -> Unit,
    onGuide: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    fun openWeb(path: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$WEB_ORIGIN$path"))) }
    var reservationOpen by rememberSaveable { mutableStateOf(true) }
    var settingsOpen by rememberSaveable { mutableStateOf(true) }
    Column(modifier.width(AsideWidth).fillMaxHeight().background(TasColors.AsideBg)) {
        // 웹 StyledBrandLink(높이 48, 로고 30) — 로고 그림 안 왼쪽 빈자리(약 4)만큼 당겨 글자 시작선에 맞춘다
        Box(Modifier.height(48.dp).padding(start = TextStart - 4.dp), contentAlignment = Alignment.CenterStart) {
            Image(painterResource(R.drawable.ic_logo), contentDescription = "TAS", modifier = Modifier.size(30.dp))
        }
        // 웹 StyledStoreNameLink(11, 60%) · StyledGuestInfo / StyledUserInfoLink — 별명(12 600) · 이메일(11, 70%)
        if (!storeName.isNullOrBlank()) {
            Text(storeName, color = TasColors.AsideText.copy(alpha = 0.6f), fontSize = TasSizes.XSmallFont, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = TextStart, end = Inset, bottom = 6.dp))
        }
        if (account == null) {
            Text("게스트", color = TasColors.AsideText, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = TextStart, end = Inset, bottom = 10.dp))
        } else {
            // 누르면 계정 관리. 아래 구분선(좌우 Inset 안)
            Column(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "계정 관리 열기") { onOpen(AsideDestination.Account) }
                    .padding(start = TextStart, end = Inset, top = 4.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(account.name ?: "-", color = TasColors.AsideText, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp)
                if (!account.email.isNullOrEmpty()) Text(account.email, color = TasColors.AsideText.copy(alpha = 0.7f), fontSize = TasSizes.XSmallFont,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.padding(horizontal = Inset).fillMaxWidth().height(1.dp).background(TasColors.AsideDivider))
        }

        // 웹 StyledNav — 위 8, 줄 사이 2. 웹은 왼쪽 0 이지만 보라 칸이 양옆에서 뜨게 좌우 같은 Inset(iOS 와 같음)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, start = Inset, end = Inset),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            AccordionToggle(TabIconKind.CalendarManage, "예약관리", reservationOpen) { reservationOpen = !reservationOpen }
            if (reservationOpen) {
                CalendarView.entries.forEach { view ->
                    SubItem(view.asideIcon, view.asideLabel, active = tab == TasTab.Calendar && calendarView == view) { onSelectView(view) }
                }
            }
            Divider()
            Item(TabIconKind.Create, "예약추가", onClick = onCreateReservation)
            Item(TabIconKind.CustomerAdd, "고객추가", onClick = onCreateCustomer)
            Divider()
            AccordionToggle(TabIconKind.Settings, "설정", settingsOpen) { settingsOpen = !settingsOpen }
            if (settingsOpen) {
                // 웹 isSettingsMenuVisible — 멤버(staff)는 고객 명단·계정 관리만
                if (account?.staff != true) {
                    SubItem(TabIconKind.Revenue, "매출", active = tab == TasTab.Revenue) { onOpen(AsideDestination.Revenue) }
                    SubItem(TabIconKind.Store, "매장 관리", active = tab == TasTab.Settings && settingsPage == SettingsPage.STORE) { onOpen(AsideDestination.Store) }
                    if (usePointSystem) {
                        SubItem(TabIconKind.Point, "적립금 관리", active = tab == TasTab.Settings && settingsPage == SettingsPage.POINT) { onOpen(AsideDestination.Point) }
                    }
                    if (useMembershipSystem) {
                        SubItem(TabIconKind.Membership, "회원권 관리", active = tab == TasTab.Settings && settingsPage == SettingsPage.MEMBERSHIP) { onOpen(AsideDestination.Membership) }
                    }
                    if (useCouponSystem) {
                        SubItem(TabIconKind.Coupon, "쿠폰 관리", active = tab == TasTab.Settings && settingsPage == SettingsPage.COUPON) { onOpen(AsideDestination.Coupon) }
                    }
                    if (useOnlineBooking) {
                        SubItem(TabIconKind.Booking, "고객 예약 설정", active = tab == TasTab.Settings && settingsPage == SettingsPage.BOOKING) { onOpen(AsideDestination.Booking) }
                        SubItem(TabIconKind.Notice, "공지사항 관리", active = tab == TasTab.Settings && settingsPage == SettingsPage.NOTICE) { onOpen(AsideDestination.Notice) }
                    }
                    SubItem(TabIconKind.Message, "안내 메시지", active = tab == TasTab.Settings && settingsPage == SettingsPage.MESSAGE) { onOpen(AsideDestination.Message) }
                    SubItem(TabIconKind.Service, "$serviceLabel 관리", active = tab == TasTab.Settings && settingsPage == SettingsPage.SERVICE) { onOpen(AsideDestination.Service) }
                    SubItem(TabIconKind.Assignee, "$assigneeLabel 관리", active = tab == TasTab.Settings && settingsPage == SettingsPage.ASSIGNEE) { onOpen(AsideDestination.Assignee) }
                }
                SubItem(TabIconKind.Customers, "고객 명단", active = tab == TasTab.Customers) { onOpen(AsideDestination.Customers) }
                if (account?.owner == true) {
                    SubItem(TabIconKind.Sns, "SNS 연동", active = tab == TasTab.Settings && settingsPage == SettingsPage.SNS) { onOpen(AsideDestination.Sns) }
                    SubItem(TabIconKind.Member, "멤버 관리", active = tab == TasTab.Settings && settingsPage == SettingsPage.MEMBER) { onOpen(AsideDestination.Member) }
                }
                if (account != null) {
                    SubItem(TabIconKind.Account, "계정 관리", active = tab == TasTab.Settings && settingsPage == SettingsPage.ACCOUNT) { onOpen(AsideDestination.Account) }
                }
                // 앱 전용(예약 알림)·약관 링크는 설정 메뉴 화면에 있다 — 웹엔 없는 줄
                SubItem(TabIconKind.Bell, "알림·약관", active = tab == TasTab.Settings && settingsPage == null) { onOpen(AsideDestination.AppSettings) }
            }
            // 웹 StyledInquiryLink · StyledHelpButton · StyledLogoutButton — 흐리게(70%)
            Divider()
            Item(TabIconKind.Inquiry, "고객센터", dimmed = true, onClickLabel = "웹 페이지 열기") { openWeb("/inquiry") }
            Item(TabIconKind.Guide, "사용 안내", dimmed = true, onClick = onGuide)
            Item(TabIconKind.Logout, "로그아웃", dimmed = true, onClick = onLogout)
            // 웹 StyledLegalLinks — 10, 55%, 위 6. 처리위탁은 로그인했을 때만
            Column(Modifier.padding(top = 6.dp)) {
                listOfNotNull("이용약관" to "/terms", "개인정보처리방침" to "/privacy", ("개인정보 처리위탁" to "/dpa").takeIf { account != null }).forEach { (label, path) ->
                    Text(label, color = TasColors.AsideText.copy(alpha = 0.55f), fontSize = TasSizes.TinyFont, maxLines = 1,
                        modifier = Modifier.heightIn(min = 32.dp).wrapContentHeight(Alignment.CenterVertically).clip(TasShapes.RadiusMd)
                            .clickable(role = Role.Button, onClickLabel = "웹 페이지 열기") { openWeb(path) }.padding(horizontal = ItemPad))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** 웹 Header StyledAsideToggle — 32 사각 버튼, 펼침/접힘 화살촉. 누르는 자리는 48(안드로이드 최소 터치). */
@Composable
fun AsideToggleButton(open: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(48.dp)
            .clickable(role = Role.Button, onClickLabel = if (open) "사이드바 접기" else "사이드바 펼치기", onClick = onClick)
            .semantics { stateDescription = if (open) "펼침" else "접힘" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            (if (open) TabIconKind.SidebarClose else TabIconKind.SidebarOpen).toImageVector(2f),
            contentDescription = if (open) "사이드바 접기" else "사이드바 펼치기",
            tint = TasColors.DarkGray,
            modifier = Modifier.size(TasSizes.HeaderIcon),
        )
    }
}

private val AsideWidth = 200.dp // --aside-width
private val Inset = 10.dp // 메뉴 안쪽 좌우 — 보라 칸·구분선이 양옆에서 뜬다
private val ItemPad = 8.dp // 줄 안 좌우
private val TextStart = Inset + ItemPad // 로고·매장명·이름·메뉴 글자 시작선

/** 이 폭을 넘으면 아래 탭바 대신 왼쪽 메뉴 — 웹 `@media (max-width: 640px)` 의 반대편(641px 이상). */
val WIDE_MIN = 640.dp

/** 웹 localStorage 'aside-visible' — 메뉴를 펴 둔 채로 끄면 다음에도 펴져 있다. 처음엔 접힘(웹 기본). */
object AsidePrefs {
    private fun prefs(context: Context) = context.getSharedPreferences("layout", Context.MODE_PRIVATE)
    fun open(context: Context): Boolean = prefs(context).getBoolean("aside-visible", false)
    fun setOpen(context: Context, open: Boolean) = prefs(context).edit { putBoolean("aside-visible", open) }
}

private val CalendarView.asideLabel: String
    get() = when (this) {
        CalendarView.Day -> "일별"
        CalendarView.Three -> "3일"
        CalendarView.Week -> "주별"
        CalendarView.Month -> "월별"
        CalendarView.Year -> "연별"
    }

private val CalendarView.asideIcon: TabIconKind
    get() = when (this) {
        CalendarView.Day -> TabIconKind.Day
        CalendarView.Three -> TabIconKind.Three
        CalendarView.Week -> TabIconKind.Week
        CalendarView.Month -> TabIconKind.Month
        CalendarView.Year -> TabIconKind.Year
    }

/** 웹 StyledCreateButton(예약추가·고객추가) · 아래 묶음([dimmed] 70%) — 높이 36, 좌우 8, 아이콘 16 + 8 + 12 글자. */
@Composable
private fun Item(icon: TabIconKind, label: String, dimmed: Boolean = false, onClickLabel: String? = null, onClick: () -> Unit) {
    val fg = if (dimmed) TasColors.AsideText.copy(alpha = 0.7f) else TasColors.AsideText
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .clip(TasShapes.RadiusMd)
            .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
            .padding(horizontal = ItemPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon.toImageVector(1.8f), contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        Text(label, color = fg, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** 웹 StyledAccordionToggle — 묶음 머리(예약관리·설정), 오른쪽 꺾쇠. */
@Composable
private fun AccordionToggle(icon: TabIconKind, label: String, open: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .clip(TasShapes.RadiusMd)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { heading(); stateDescription = if (open) "펼침" else "접힘" }
            .padding(horizontal = ItemPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon.toImageVector(1.8f), contentDescription = null, tint = TasColors.AsideText, modifier = Modifier.size(16.dp))
        Text(label, color = TasColors.AsideText, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Icon(ChevronDownIcon, contentDescription = null, tint = TasColors.AsideText, modifier = Modifier.size(14.dp).rotate(if (open) 180f else 0f))
    }
}

/** 웹 StyledSubNavLink — 높이 32, 왼쪽 20 들여쓰기, 고른 곳은 보라 채움 + 흰 글자, 아니면 흐리게(80%). */
@Composable
private fun SubItem(icon: TabIconKind, label: String, active: Boolean, onClick: () -> Unit) {
    val fg = if (active) TasColors.White else TasColors.AsideText.copy(alpha = 0.8f)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .clip(TasShapes.RadiusMd)
            .background(if (active) TasColors.BrandFill else TasColors.AsideBg)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = active }
            .padding(start = 20.dp, end = ItemPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon.toImageVector(1.8f), contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        Text(label, color = fg, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** 웹 StyledDivider — 위아래 8, 1px. */
@Composable
private fun Divider() {
    Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(1.dp).background(TasColors.AsideDivider))
}
