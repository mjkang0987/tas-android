package kr.co.takeaseat.app.ui.settings

import kr.co.takeaseat.app.ui.components.readableWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.LifecycleResumeEffect
import kr.co.takeaseat.app.data.TasStore
import kr.co.takeaseat.app.domain.NoticeAlert
import kr.co.takeaseat.app.domain.NoticeAlerts
import kr.co.takeaseat.app.domain.isAlertTime
import kr.co.takeaseat.app.domain.noticeAlertsOf
import kr.co.takeaseat.app.domain.withNoticeAlerts
import kr.co.takeaseat.app.notify.ReminderScheduler
import kr.co.takeaseat.app.domain.DEFAULT_MESSAGE_TEMPLATES
import kr.co.takeaseat.app.domain.MESSAGE_TEMPLATE_MAX_LENGTH
import kr.co.takeaseat.app.domain.MESSAGE_VARIABLES
import kr.co.takeaseat.app.domain.MessageKind
import kr.co.takeaseat.app.domain.saveMessageTemplate
import kr.co.takeaseat.app.domain.templateFor
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.DetailSheet
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.components.PageHero
import kr.co.takeaseat.app.ui.components.ScreenHeader
import kr.co.takeaseat.app.ui.components.TasTextArea
import kr.co.takeaseat.app.ui.components.ToastType
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 `/settings/message`(MessageTemplateSection) — 손님에게 보낼 예약 확정·변경·취소·전날 안내의 문구 틀.
 * 보내는 일은 사장님이 한다(예약 상세 '손님에게 안내 보내기' → 복사·문자·카카오톡). 규칙은 `domain/MessageTemplate.kt`.
 */
@Composable
fun MessageTemplateScreen(store: TasStore, modifier: Modifier = Modifier) {
    val snapshot by store.snapshot.collectAsState()
    Column(modifier.fillMaxSize()) {
        ScreenHeader("안내 메시지")
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).readableWidth()) {
            PageHero(
                "MESSAGE",
                "손님에게 보낼 안내문의 틀이에요. 예약 상세의 '안내 보내기'에서 값이 채워진 글을 복사하거나 문자·카카오톡으로 보낼 수 있어요.",
                PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 18.dp),
            )
            Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NoticeAlertsCard(noticeAlertsOf(snapshot)) { next -> store.update { withNoticeAlerts(it, next) } }
                MessageKind.entries.forEach { kind ->
                    MessageTemplateCard(kind, templateFor(snapshot.messageTemplates, kind)) { text ->
                        store.update { saveMessageTemplate(it, kind, text) }
                    }
                }
                // 앱은 게스트라 고객 예약 페이지가 없다 — 웹 useOnlineBooking 꺼짐과 같은 안내
                Text(
                    "값이 없는 칸만 있는 줄은 보낼 때 빠져요(예: 담당자가 없으면 담당 줄). {예약 조회 링크}는 고객 예약 페이지를 켜면 채워져요.",
                    color = TasColors.DarkGray2,
                    fontSize = TasSizes.SmallFont,
                    lineHeight = 18.sp,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageTemplateCard(kind: MessageKind, saved: String, onSave: (String) -> Unit) {
    val toast = LocalToast.current
    val label = kind.label
    // 저장값이 바뀌면(되돌리기 등) 고치지 않은 칸은 따라간다(웹 lastSaved)
    var draft by rememberSaveable(saved, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(saved, TextRange(saved.length))) }  // 커서는 끝(웹과 같다)
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val default = DEFAULT_MESSAGE_TEMPLATES.getValue(kind)
    val dirty = draft.text != saved
    val isDefault = saved == default && !dirty

    StoreCard(label) {
        TasTextArea(label = "$label 문구", value = draft, onValueChange = { draft = it }, minLines = 7, maxLength = MESSAGE_TEMPLATE_MAX_LENGTH, showLabel = false, modifier = Modifier.focusRequester(field))
        Text("넣을 수 있는 값 (누르면 커서 자리에 들어가요)", color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont)
        // 줄 사이는 0 — 버튼 누르는 자리(48)가 위아래 9씩 커서 보이는 간격은 18
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MESSAGE_VARIABLES.forEach { variable ->
                SmallButton("{$variable}") {
                    // 커서 자리에 넣는다(고른 글이 있으면 바꾼다). 넘치면 끝을 몰래 자르지 않고 알린다.
                    val token = "{$variable}"
                    val start = draft.selection.min
                    val next = draft.text.substring(0, start) + token + draft.text.substring(draft.selection.max)
                    if (next.length > MESSAGE_TEMPLATE_MAX_LENGTH) {
                        toast.show("문구는 ${MESSAGE_TEMPLATE_MAX_LENGTH}자까지 쓸 수 있어요. 조금 줄인 뒤 넣어 주세요.", ToastType.Error)
                    } else {
                        draft = TextFieldValue(next, TextRange(start + token.length))
                        field.requestFocus() // 웹처럼 칸으로 돌아가 이어 쓰게(낭독기도 넣은 글을 읽는다)
                    }
                }
            }
        }
        // 웹 StyledActions — 끝 정렬, 6 간격, 흐린 버튼도 누르면 까닭을 알린다(aria-disabled)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, androidx.compose.ui.Alignment.End)) {
            ActionButton(
                "기본 문구로 되돌리기",
                onClick = { if (isDefault) toast.show("이미 기본 문구예요.", ToastType.Info) else confirmReset = true },
                modifier = Modifier.alpha(if (isDefault) 0.5f else 1f).dimmedState(isDefault),
            )
            ActionButton(
                "저장",
                tone = ActionTone.Primary,
                onClick = {
                    when {
                        !dirty -> toast.show("바뀐 내용이 없어요.", ToastType.Info)
                        draft.text.isBlank() -> {
                            toast.show("문구를 입력해 주세요. 처음 문구가 필요하면 기본 문구로 되돌리기를 눌러 주세요.", ToastType.Error)
                            field.requestFocus() // 웹과 같이 빈 칸으로
                        }
                        else -> {
                            onSave(draft.text)
                            toast.show("$label 문구를 저장했어요.")
                        }
                    }
                },
                modifier = Modifier.alpha(if (dirty) 1f else 0.5f).dimmedState(!dirty),
            )
        }
    }
    if (confirmReset) {
        DetailSheet(
            title = "기본 문구로 되돌릴까요?",
            onDismiss = { confirmReset = false },
            centered = true,
            footer = {
                ActionButton("취소", onClick = { confirmReset = false })
                ActionButton("되돌리기", tone = ActionTone.Danger, onClick = {
                    confirmReset = false
                    draft = TextFieldValue(default)
                    onSave(default)
                    toast.show("$label 문구를 기본 문구로 되돌렸어요.")
                })
            },
        ) { Text("$label 문구가 처음 문구로 바뀌고 바로 저장돼요.", color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, lineHeight = 20.sp) }
    }
}

/** 웹 aria-disabled — 흐린 버튼도 누르면 까닭을 알리지만, 낭독기엔 지금 쓸 수 없다고 먼저 읽힌다 */
private fun Modifier.dimmedState(dimmed: Boolean) = if (dimmed) semantics { stateDescription = "사용 중지됨" } else this

private data class AlertRow(val label: String, val hint: String, val get: (NoticeAlerts) -> NoticeAlert, val set: (NoticeAlerts, NoticeAlert) -> NoticeAlerts)

private val ALERT_ROWS = listOf(
    AlertRow("전날 안내 알림", "이 시각에 휴대폰 알림이 오고, 달력 위·알림 종에 \"내일 예약 N건, 안내 보내기\"가 떠요.", { it.eve }, { a, v -> a.copy(eve = v) }),
    AlertRow("당일 아침 알림", "전날 안내를 못 보낸 오늘 예약이 남아 있으면 이 시각에 휴대폰 알림으로 알려 드려요.", { it.morning }, { a, v -> a.copy(morning = v) }),
)

/**
 * 웹 NoticeAlertsCard: 전날·당일 아침 안내 알림 켜기·시각(매장 단위, 웹과 같은 값). 시각은 시스템 시간 고르기에서 고르면 바로 저장.
 * 켜 둔 알림이 기기에서 막혀 있으면(권한 거절·앱 알림 끔·채널 끔) "알림이 꺼져 있어요 [기기 설정 열기]". 돌아오면 다시 본다.
 */
@Composable
private fun NoticeAlertsCard(alerts: NoticeAlerts, onSave: (NoticeAlerts) -> Unit) {
    val context = LocalContext.current
    val toast = LocalToast.current
    var blocked by remember { mutableStateOf(ReminderScheduler.noticeNotificationsBlocked(context)) }
    LifecycleResumeEffect(Unit) {
        blocked = ReminderScheduler.noticeNotificationsBlocked(context)
        onPauseOrDispose {}
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        blocked = ReminderScheduler.noticeNotificationsBlocked(context)
    }
    StoreCard("안내 알림") {
        ALERT_ROWS.forEach { row ->
            val alert = row.get(alerts)
            Column {
                CheckRow(alert.enabled, row.label) { on ->
                    onSave(row.set(alerts, alert.copy(enabled = on)))
                    toast.show("${row.label}을 ${if (on) "켰어요" else "껐어요"}.")
                    if (on && Build.VERSION.SDK_INT >= 33 && !ReminderScheduler.hasNotificationPermission(context)) {
                        askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("시각", color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, modifier = Modifier.clearAndSetSemantics {})
                    TimeField("${row.label} 시각", alert.time, alert.enabled, Modifier.width(130.dp), showLabel = false) { time ->
                        if (time != alert.time && isAlertTime(time)) {
                            onSave(row.set(alerts, alert.copy(time = time)))
                            toast.show("${row.label} 시각을 ${time}로 바꿨어요.")
                        }
                    }
                }
                Text(row.hint, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (blocked && (alerts.eve.enabled || alerts.morning.enabled)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("알림이 꺼져 있어요", color = TasColors.Danger, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                ActionButton("기기 설정 열기", onClick = {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    try {
                        context.startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                        toast.show("휴대폰 설정 > 앱 > TAS > 알림에서 켜 주세요.", ToastType.Info)
                    }
                })
            }
        }
    }
}
