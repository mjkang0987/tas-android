package kr.co.takeaseat.app.ui.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kr.co.takeaseat.app.data.TasStore
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.MessageKind
import kr.co.takeaseat.app.domain.NoticeVia
import kr.co.takeaseat.app.domain.noticeLabel
import kr.co.takeaseat.app.domain.ReservationStatus
import kr.co.takeaseat.app.domain.fillMessageTemplate
import kr.co.takeaseat.app.domain.formatTel
import kr.co.takeaseat.app.domain.messageValues
import kr.co.takeaseat.app.domain.templateFor
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.DetailSheet
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.components.TasTextArea
import kr.co.takeaseat.app.ui.components.ToastAction
import kr.co.takeaseat.app.ui.components.ToastState
import kr.co.takeaseat.app.ui.components.ToastType
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/** 웹 calendarStore `messageSheet` — 앱 전체에 하나. 상세가 닫힌 뒤(취소)에도 토스트 버튼으로 열려야 해서 상세 밖에 둔다 */
@Stable
class MessageSheetState {
    var target by mutableStateOf<Pair<Int, MessageKind>?>(null)
        private set
    fun open(reservationId: Int, kind: MessageKind) { target = reservationId to kind }
    fun close() { target = null }
}

val LocalMessageSheet = staticCompositionLocalOf { MessageSheetState() }

/**
 * 웹 offerReservationMessage — 바뀐 뒤 '안내 보내기' 버튼 달린 알림으로 권한다(강요 없음).
 * 지운 고객에겐 보낼 곳이 없어 권하지 않는다(상세의 버튼도 숨긴다). 같은 예약·종류는 한 장만.
 */
fun ToastState.offerReservationMessage(sheet: MessageSheetState, snapshot: LocalDbSnapshot, reservationId: Int, kind: MessageKind, message: String? = null) {
    val reservation = snapshot.reservations.firstOrNull { it.id == reservationId } ?: return
    if (snapshot.customers.firstOrNull { it.id == reservation.customerId }?.deleted == true) return
    // 서버 응답을 기다리는 사이 취소됐으면 확정·변경 안내는 늦은 제안이다
    if (kind != MessageKind.CANCEL && reservation.status == ReservationStatus.CANCELLED) return
    val done = message ?: when (kind) {
        MessageKind.CONFIRM -> "예약을 확정했어요"
        MessageKind.CANCEL -> "예약을 취소했어요"
        MessageKind.CHANGE -> "예약을 바꿨어요"
        MessageKind.REMIND -> return // 전날 안내는 권하지 않는다(웹과 같다). 보내기 창에서 고를 때만
    }
    show(done, ToastType.Success, ToastAction("안내 보내기", key = "message-$reservationId-${kind.key}") { sheet.open(reservationId, kind) })
}

/** 웹 ReservationMessageLayer — 앱 맨 위에 하나. 보내려던 예약이 사라지면(삭제) 닫는다 */
@Composable
fun ReservationMessageLayer(store: TasStore, onEditTemplates: () -> Unit) {
    val sheet = LocalMessageSheet.current
    val target = sheet.target ?: return
    val snapshot by store.snapshot.collectAsState()
    val reservation = snapshot.reservations.firstOrNull { it.id == target.first }
    if (reservation == null) {
        LaunchedEffect(target) { sheet.close() }
        return
    }
    key(target) {
        ReservationMessageSheet(
            store = store,
            snapshot = snapshot,
            reservationId = reservation.id,
            initialKind = target.second,
            onEditTemplates = {
                sheet.close()
                onEditTemplates()
            },
            onDismiss = sheet::close,
        )
    }
}

/**
 * 웹 MessageSheet — 종류 고르기 · 채워진 글(여기서 고쳐도 문구 틀은 그대로) · 복사하기·문자 보내기·카카오톡으로 보내기.
 * 서버는 보내지 않는다. 문자는 문자 앱(번호·본문 채움), 카카오톡은 카카오톡(없으면 시스템 공유 창)으로 글을 넘긴다.
 */
@Composable
private fun ReservationMessageSheet(store: TasStore, snapshot: LocalDbSnapshot, reservationId: Int, initialKind: MessageKind, onEditTemplates: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val toast = LocalToast.current
    val reservation = snapshot.reservations.first { it.id == reservationId }
    val customer = snapshot.customers.firstOrNull { it.id == reservation.customerId }
    // 웹은 담당자 번호 0 을 미지정으로 본다
    val assigneeName = reservation.assigneeId?.takeIf { it != 0 }?.let { id -> snapshot.assignees.firstOrNull { it.id == id }?.name }
    val values = messageValues(reservation, customer, assigneeName, snapshot.storeName)
    fun filled(kind: MessageKind) = fillMessageTemplate(templateFor(snapshot.messageTemplates, kind), values)

    var kind by rememberSaveable { mutableStateOf(initialKind) }
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(filled(initialKind))) }
    val tel = if (customer?.deleted == true) "" else customer?.tel.orEmpty().trim()
    val name = values["고객명"].orEmpty().ifEmpty { "고객" }

    // 버튼을 누른 기록일 뿐 실제로 갔는지는 모른다 — "보냈어요" 라고 단정하지 않는다. 저장 실패는 따로 알린다(보내기는 막지 않는다)
    val scope = rememberCoroutineScope()
    val marked = " ${kind.noticeLabel} 보냄 표시를 남겼어요."
    fun markSent(via: String) {
        val markKind = kind
        // 바로 시작 — 창을 곧 닫아도 기록은 끝까지 간다(서버는 스토어 범위에서 돈다)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { store.setNoticeSent(reservationId, markKind, via) }
    }

    fun ensureText(): Boolean {
        if (text.text.isNotBlank()) return true
        toast.show("보낼 글을 입력해 주세요.", ToastType.Error)
        return false
    }

    DetailSheet(
        title = "안내 보내기",
        subtitle = if (tel.isNotEmpty()) "$name · ${formatTel(tel)}" else name,
        onDismiss = onDismiss,
        footer = {
            ActionButton("복사하기", onClick = {
                if (ensureText()) {
                    copyMessage(context, text.text)
                    toast.show("복사했어요.$marked")
                    markSent(NoticeVia.COPY)
                }
            })
            ActionButton("문자 보내기", onClick = {
                if (ensureText()) {
                    if (openSmsApp(context, tel, text.text)) {
                        toast.show((if (tel.isNotEmpty()) "문자 앱을 열었어요." else "문자 앱을 열었어요. 받는 사람을 골라 주세요.") + marked, ToastType.Info)
                        markSent(NoticeVia.SMS)
                    } else {
                        copyMessage(context, text.text)
                        toast.show("문자 앱이 없어 복사했어요. 붙여 넣어 주세요.$marked", ToastType.Info)
                        markSent(NoticeVia.COPY)
                    }
                }
            })
            ActionButton("카카오톡으로 보내기", tone = ActionTone.Primary, onClick = {
                if (ensureText()) {
                    when (shareToKakao(context, text.text)) {
                        KakaoShareResult.Kakao -> {
                            toast.show("카카오톡을 열었어요. 손님을 골라 주세요.$marked", ToastType.Info)
                            markSent(NoticeVia.KAKAO)
                        }
                        KakaoShareResult.Chooser -> {
                            toast.show("카카오톡이 없어 공유 창을 열었어요.$marked", ToastType.Info)
                            markSent(NoticeVia.KAKAO)
                        }
                        KakaoShareResult.Failed -> {
                            copyMessage(context, text.text)
                            toast.show("복사했어요. 카카오톡에 붙여 넣어 주세요.$marked", ToastType.Info)
                            markSent(NoticeVia.COPY)
                        }
                    }
                }
            })
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SegmentedTabs(
                labels = MessageKind.entries.map { it.label },
                selectedIndex = MessageKind.entries.indexOf(kind),
                onSelect = { index ->
                    kind = MessageKind.entries[index]
                    text = TextFieldValue(filled(kind))
                },
                role = Role.RadioButton,
                fontSize = TasSizes.SmallFont,
                minHeight = 30.dp,
                groupLabel = "안내 종류",
                wrap = true, // 네 칸이라 큰 글씨에선 좁다
            )
            TasTextArea(label = "보낼 글 (여기서 고쳐도 문구 틀은 그대로예요)", value = text, onValueChange = { text = it }, minLines = 9)
            // 웹 휴대폰 안내 + '문구 틀 바꾸기' 링크(게스트 = 오너)
            val hint = listOfNotNull(
                "고객 전화번호가 없어요. 문자 앱에서 받는 사람을 골라 주세요.".takeIf { tel.isEmpty() },
                "카카오톡이 열리면 손님을 골라 주세요. 카카오톡이 없으면 공유 창이 열려요.",
            ).joinToString(" ")
            Text(hint, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, lineHeight = 18.sp)
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = TasColors.Brand, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)) { append("문구 틀 바꾸기") }
                },
                fontSize = TasSizes.SmallFont,
                // 글자만 한 링크는 누르기 어려워 누르는 자리를 48 로 넓힌다
                modifier = Modifier.minimumInteractiveComponentSize().clickable(role = Role.Button, onClick = onEditTemplates),
            )
        }
    }
}
