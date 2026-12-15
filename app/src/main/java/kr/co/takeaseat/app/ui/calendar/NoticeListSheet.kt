package kr.co.takeaseat.app.ui.calendar

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import kr.co.takeaseat.app.domain.remindTextForDay
import kr.co.takeaseat.app.domain.morningTargets
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kr.co.takeaseat.app.data.TasStore
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.MessageKind
import kr.co.takeaseat.app.domain.NoticeVia
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.fillMessageTemplate
import kr.co.takeaseat.app.domain.formatMessageDate
import kr.co.takeaseat.app.domain.formatNoticeTime
import kr.co.takeaseat.app.domain.messageValues
import kr.co.takeaseat.app.domain.noticeLabel
import kr.co.takeaseat.app.domain.noticeListTitle
import kr.co.takeaseat.app.domain.remindProgress
import kr.co.takeaseat.app.domain.remindTargets
import kr.co.takeaseat.app.domain.templateFor
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.DetailSheet
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.settings.ConfirmSheet
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/** 전날 안내 목록을 여는 곳(앱에 하나, 웹 스토어 `noticeList: {date}`). 배너·알림 종·기기 알림이 연다 */
class NoticeListState {
    var date by mutableStateOf<String?>(null)
        private set
    fun open(date: String) { this.date = date }
    fun close() { date = null }
}

val LocalNoticeList = staticCompositionLocalOf { NoticeListState() }

/** 웹 NoticeListLayer: 앱 맨 위에 하나. 날짜를 받는다(지금은 내일, 12단계에서 오늘도 같은 화면) */
@Composable
fun NoticeListLayer(store: TasStore) {
    val state = LocalNoticeList.current
    val date = state.date ?: return
    key(date) { NoticeListSheet(store, date, onDismiss = state::close) }
}

private enum class LoadState { Loading, Ready, Failed }

@Composable
private fun NoticeListSheet(store: TasStore, date: String, onDismiss: () -> Unit) {
    val snapshot by store.snapshot.collectAsState()
    // 그 날의 달을 받아야 목록이 맞다(서버 모드 스냅샷은 받은 달만 들고 있다)
    var loadState by remember { mutableStateOf(LoadState.Loading) }
    LaunchedEffect(date) { loadState = if (store.ensureDates(listOf(date))) LoadState.Ready else LoadState.Failed }
    val customers = remember(snapshot.customers) { snapshot.customers.associateBy { it.id } }
    val all = remember(snapshot.reservations, customers, date) { remindTargets(snapshot.reservations, customers, date) }
    // 오늘이면 아침 알림과 같은 기준(시작한 예약은 빠진다, 웹 morningTargets). 다시 그릴 때의 시각
    val isToday = date == LocalDate.now().toString()
    val targets = if (isToday) morningTargets(all, LocalDateTime.now()) else all
    val progress = remindProgress(targets)
    val hasDay = snapshot.reservations.any { it.date == date }
    // 보낸 뒤 다음 줄의 첫 버튼으로(차례로 보내기)
    val focus = remember(targets.size) { List(targets.size) { FocusRequester() } }

    DetailSheet(title = noticeListTitle(date, LocalDate.now()), subtitle = formatMessageDate(date), onDismiss = onDismiss) {
        when {
            loadState == LoadState.Loading && !hasDay -> Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TasColors.Brand, modifier = Modifier.semantics { contentDescription = "불러오는 중" })
            }
            loadState == LoadState.Failed && !hasDay -> Note("예약을 불러오지 못했어요. 닫았다가 다시 열어 주세요.")
            else -> {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("${progress.total}건") }
                        append(" 중 ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("${progress.sent}건") }
                        append(" 보냄")
                    },
                    color = TasColors.DarkGray,
                    fontSize = TasSizes.MediumFont,
                    modifier = Modifier.padding(bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
                Text(
                    "줄마다 문자나 카카오톡을 누르면 전날 안내 글이 채워져요." +
                        (if (isToday) " 오늘 예약이라 글의 '내일'은 '오늘'로 바꿔 채워요." else "") +
                        " 문자는 휴대폰 요금제의 문자 한도를 쓰고, 한꺼번에 많이 보내면 통신사가 스팸으로 볼 수 있어요.",
                    color = TasColors.DarkGray2,
                    fontSize = TasSizes.SmallFont,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                if (targets.isEmpty()) {
                    Note("보낼 예약이 없어요. 전화번호가 있는 예약만 보여요(네이버 예약은 네이버가 알려요)." + if (isToday) " 이미 시작한 예약은 빠져요." else "")
                } else {
                    targets.forEachIndexed { index, r ->
                        if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(TasColors.LightGray))
                        key(r.id) { NoticeRow(store, snapshot, r, customers[r.customerId], focus[index]) { focus.getOrNull(index + 1)?.requestFocus() } }
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, modifier = Modifier.padding(vertical = 12.dp))
}

/** 웹 NoticeRow: 시간·손님·서비스, 보냄 표시(보냄 취소) 또는 "확정 안내도 안 보냄", 오른쪽 문자·카톡 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoticeRow(store: TasStore, snapshot: LocalDbSnapshot, reservation: Reservation, customer: Customer?, firstButton: FocusRequester, onSent: () -> Unit) {
    val context = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var confirmUndo by remember { mutableStateOf(false) }
    val kind = MessageKind.REMIND
    val remind = reservation.noticeSent?.get(kind.key)
    val assigneeName = reservation.assigneeId?.takeIf { it != 0 }?.let { id -> snapshot.assignees.firstOrNull { it.id == id }?.name }
    val values = messageValues(reservation, customer, assigneeName, snapshot.storeName)
    val name = values["고객명"].orEmpty().ifEmpty { "고객" }
    val tel = customer?.tel.orEmpty().trim()

    fun send(via: String) {
        val text = fillMessageTemplate(remindTextForDay(templateFor(snapshot.messageTemplates, kind), reservation.date, LocalDate.now().toString()), values)
        val used = sendMessage(context, toast, via, tel, text, kind.noticeLabel)
        // 바로 시작: 문자 앱으로 나가도 기록은 끝까지 간다(서버는 스토어 범위에서 돈다). 실패 문구는 스토어가 띄운다
        scope.launch(start = CoroutineStart.UNDISPATCHED) { store.setNoticeSent(reservation.id, kind, used) }
        onSent()
    }

    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(reservation.startTime, color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.SemiBold)
                Text(name, color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (reservation.service.isNotBlank()) Sub(reservation.service)
            if (remind != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text("보냄 ✓ ${formatNoticeTime(remind.at)}", color = TasColors.Success, fontSize = TasSizes.SmallFont)
                    Text(
                        "보냄 취소",
                        color = TasColors.DarkGray,
                        fontSize = TasSizes.SmallFont,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable(role = Role.Button) { confirmUndo = true }
                            .semantics { contentDescription = "$name ${kind.noticeLabel} 보냄 취소" },
                    )
                }
            } else if (reservation.noticeSent?.get(MessageKind.CONFIRM.key) == null) {
                Sub("확정 안내도 안 보냄")
            }
        }
        ActionButton("문자", onClick = { send(NoticeVia.SMS) },
            modifier = Modifier.focusRequester(firstButton).semantics { contentDescription = "${name}에게 문자 보내기" })
        ActionButton("카톡", onClick = { send(NoticeVia.KAKAO) },
            modifier = Modifier.semantics { contentDescription = "${name}에게 카카오톡 보내기" })
    }
    if (confirmUndo) {
        ConfirmSheet(
            title = "보냄 표시를 지울까요?",
            message = "${name}님 ${kind.noticeLabel} 보냄 표시가 지워져요. 손님에게 간 글은 그대로예요.",
            confirm = "지우기",
            onDismiss = { confirmUndo = false },
        ) {
            confirmUndo = false
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                if (store.setNoticeSent(reservation.id, kind, null)) toast.show("${kind.noticeLabel} 보냄 표시를 지웠어요.")
            }
        }
    }
}

@Composable
private fun Sub(text: String) {
    Text(text, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, modifier = Modifier.padding(top = 2.dp))
}

/**
 * 웹 RemindBanner: 달력 위 한 줄. 전날 "내일 예약 N건, 안내 보내기 ›", 아침 "오늘 예약 중 안내 안 한 N건, 안내 보내기 ›". 설정 시각 이후, 안 보낸 대상이 있을 때만(부르는 쪽이 거른다).
 * ✕ 를 누르면 그날(기기 날짜)은 다시 안 뜬다. 알림 종의 같은 칸은 닫아도 남는다. 처음 한 번은 "설정에서 끌 수 있어요".
 */
@Composable
fun RemindBanner(label: String, today: String, dismissKey: String = KEY_DISMISSED_ON, showHint: Boolean = true, onOpen: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(BANNER_PREFS, Context.MODE_PRIVATE) }
    var dismissedOn by remember { mutableStateOf(prefs.getString(dismissKey, null)) }
    var hintSeen by remember { mutableStateOf(prefs.getBoolean(KEY_HINT_SEEN, false)) }
    if (dismissedOn == today) return
    fun markHintSeen() {
        hintSeen = true
        prefs.edit().putBoolean(KEY_HINT_SEEN, true).apply()
    }
    val shape = RoundedCornerShape(8.dp) // --radius-lg
    Row(
        Modifier
            .padding(4.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(TasColors.BrandBg)
            .border(1.dp, TasColors.BrandBorder, shape),
    ) {
        Column(
            Modifier
                .weight(1f)
                .clickable(role = Role.Button) { markHintSeen(); onOpen() }
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(label, color = TasColors.Brand, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
            if (showHint && !hintSeen) Text("설정에서 끌 수 있어요", color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont)
        }
        Box(
            Modifier
                .minimumInteractiveComponentSize()
                .clickable(role = Role.Button) {
                    prefs.edit().putString(dismissKey, today).apply()
                    markHintSeen()
                    dismissedOn = today
                }
                .semantics { contentDescription = "오늘은 그만 보기" },
            contentAlignment = Alignment.Center,
        ) { Text("✕", color = TasColors.Brand, fontSize = TasSizes.MediumFont) }
    }
}

private const val BANNER_PREFS = "remind_banner"
private const val KEY_DISMISSED_ON = "dismissedOn"
/** 아침 배너 닫음(전날 것과 따로: 전날 것을 닫아도 아침 것은 뜬다) */
const val MORNING_BANNER_DISMISSED_ON = "morningDismissedOn"
private const val KEY_HINT_SEEN = "hintSeen"
