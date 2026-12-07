package kr.co.takeaseat.app.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kr.co.takeaseat.app.data.ApiError
import kr.co.takeaseat.app.data.GuestStore
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.domain.BOOKING_HOST
import kr.co.takeaseat.app.domain.BOOKING_SLOT_OPTIONS
import kr.co.takeaseat.app.domain.DefaultBookingTexts
import kr.co.takeaseat.app.domain.bookingSettingsSaveError
import kr.co.takeaseat.app.domain.buildServiceColorMap
import kr.co.takeaseat.app.domain.isValidBookingSlug
import kr.co.takeaseat.app.domain.isValidContactTel
import kr.co.takeaseat.app.domain.toggleBookableService
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.FieldError
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.components.PageHero
import kr.co.takeaseat.app.ui.components.ScreenHeader
import kr.co.takeaseat.app.ui.components.ServiceChipList
import kr.co.takeaseat.app.ui.components.TasSelect
import kr.co.takeaseat.app.ui.components.TasTextArea
import kr.co.takeaseat.app.ui.components.TasTextField
import kr.co.takeaseat.app.ui.components.ToastType
import kr.co.takeaseat.app.ui.components.readableWidth
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/** 웹 중복 확인 버튼 상태 */
private enum class SlugCheck { Idle, Checking, Available, Taken, Invalid }

/**
 * 웹 `/settings/booking`(BookingManageSection) — 공개 예약 페이지 주소(영문 매장명·중복 확인·매장 연락처) · 예약 규칙 · 안내문구 · 노출 서비스.
 * 서버가 준 bookingSettings 를 통째로 들고 있다가 고친 칸만 바꿔 PATCH 한다 — 앱에 아직 없는 언어별 번역(noticeI18n 등)을 지우지 않게.
 */
@Composable
fun BookingSettingsScreen(store: ServerStore, modifier: Modifier = Modifier) {
    val snapshot by store.snapshot.collectAsState()
    val toast = LocalToast.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val serviceColorMap = remember(snapshot.services, snapshot.categoryBaseColors) { buildServiceColorMap(snapshot.services, snapshot.categoryBaseColors) }
    val allServices = snapshot.services.map { it.name }

    var loading by remember { mutableStateOf(true) }
    // 서버 값을 받았는지 — 못 받은 채 저장하면 안내문구·노출 서비스·웹에서 넣은 번역이 기본값으로 덮인다
    var fetched by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf(JsonObject(emptyMap())) }
    var slug by rememberSaveable { mutableStateOf("") }
    var check by rememberSaveable { mutableStateOf(SlugCheck.Idle) }
    var contact by rememberSaveable { mutableStateOf("") }
    var slot by rememberSaveable { mutableStateOf(30) }
    var lead by rememberSaveable { mutableStateOf("60") }
    var advance by rememberSaveable { mutableStateOf("30") }
    var assigneeChoice by rememberSaveable { mutableStateOf(true) }
    var noticeText by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var doneText by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var confirmText by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var cancelText by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var bookable by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var loaded by rememberSaveable { mutableStateOf(false) } // 회전 뒤 고치던 값을 서버 값으로 덮지 않게

    LaunchedEffect(attempt) {
        loading = true
        try {
            val data = GuestStore.json.parseToJsonElement(store.request("api/store", "GET")).jsonObject
            val bs = (data["bookingSettings"] as? JsonObject) ?: JsonObject(emptyMap())
            original = bs
            if (!loaded) {
                fun text(key: String, fallback: String) = TextFieldValue((bs[key] as? JsonPrimitive)?.contentOrNull ?: fallback)
                slug = (data["bookingSlug"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                contact = (bs["contactTel"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                slot = (bs["slotIntervalMin"] as? JsonPrimitive)?.intOrNull ?: 30
                lead = ((bs["minLeadMinutes"] as? JsonPrimitive)?.intOrNull ?: 60).toString()
                advance = ((bs["maxAdvanceDays"] as? JsonPrimitive)?.intOrNull ?: 30).toString()
                assigneeChoice = (bs["allowAssigneeChoice"] as? JsonPrimitive)?.booleanOrNull ?: true
                // 안내문구는 비어 있으면 기본 문구로 채워 보여준다 — 그대로 저장하면 그 문구가 나간다(웹)
                noticeText = text("noticeText", DefaultBookingTexts.NOTICE)
                doneText = text("doneText", DefaultBookingTexts.DONE)
                confirmText = text("confirmText", DefaultBookingTexts.CONFIRM)
                cancelText = text("cancelText", DefaultBookingTexts.CANCEL)
                bookable = (bs["bookableServiceNames"] as? JsonArray)?.map { it.jsonPrimitive.content }
                loaded = true
            }
            fetched = true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // 웹은 조용히 기본값으로 저장까지 열어 두지만, 여기선 덮어쓰지 않게 저장을 막고 다시 받기를 둔다
        } finally {
            loading = false
        }
    }

    val trimmedSlug = slug.trim().lowercase()
    val slugFormatInvalid = trimmedSlug.isNotEmpty() && !isValidBookingSlug(trimmedSlug)
    val slugValid = trimmedSlug.isNotEmpty() && !slugFormatInvalid
    val contactRaw = contact.trim()
    val contactFormatInvalid = contactRaw.isNotEmpty() && !isValidContactTel(contactRaw)

    fun checkSlug() {
        if (!slugValid) { check = SlugCheck.Invalid; return }
        check = SlugCheck.Checking
        scope.launch {
            check = try {
                val out = GuestStore.json.parseToJsonElement(store.request("api/store?checkSlug=${URLEncoder.encode(trimmedSlug, "UTF-8")}", "GET")).jsonObject
                when {
                    out["available"]?.jsonPrimitive?.booleanOrNull == true -> SlugCheck.Available
                    out["reason"]?.jsonPrimitive?.contentOrNull == "format" -> SlugCheck.Invalid
                    else -> SlugCheck.Taken
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                toast.show("중복 확인 중 오류가 발생했습니다.", ToastType.Error)
                SlugCheck.Idle
            }
        }
    }

    fun save() {
        if (saving || loading) return
        bookingSettingsSaveError(slug, contact)?.let { toast.show(it, ToastType.Error); return }
        fun textOrNull(v: TextFieldValue) = v.text.takeIf { it.isNotEmpty() }?.let(::JsonPrimitive) ?: JsonNull
        val next = JsonObject(
            original + mapOf(
                "slotIntervalMin" to JsonPrimitive(slot),
                "minLeadMinutes" to JsonPrimitive((lead.toIntOrNull() ?: 0).coerceIn(0, 43200)),
                "maxAdvanceDays" to JsonPrimitive((advance.toIntOrNull() ?: 1).coerceIn(1, 365)),
                "allowAssigneeChoice" to JsonPrimitive(assigneeChoice),
                "contactTel" to JsonPrimitive(contact),
                "noticeText" to textOrNull(noticeText),
                "doneText" to textOrNull(doneText),
                "confirmText" to textOrNull(confirmText),
                "cancelText" to textOrNull(cancelText),
                "bookableServiceNames" to (bookable?.let { JsonArray(it.map(::JsonPrimitive)) } ?: JsonNull),
            ),
        )
        val body = JsonObject(mapOf("bookingSlug" to JsonPrimitive(trimmedSlug), "bookingSettings" to next)).toString()
        saving = true
        scope.launch {
            try {
                store.request("api/store", "PATCH", body)
                original = next
                toast.show("고객 예약 설정을 저장했습니다.")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                toast.show(
                    when {
                        e is ApiError.Server && e.status == 409 -> "이미 사용 중인 슬러그입니다. 다른 값을 입력해 주세요."
                        e is ApiError.Transport -> "네트워크 오류가 발생했습니다."
                        else -> "저장 중 오류가 발생했습니다."
                    },
                    ToastType.Error,
                )
            } finally {
                saving = false
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        ScreenHeader("고객 예약 설정")
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).readableWidth()) {
            PageHero("BOOKING", "고객이 직접 예약하는 공개 예약 페이지의 주소와 규칙을 설정합니다.", PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 18.dp))
            Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StoreCard("공개 예약 페이지 주소") {
                    Hint("영문 매장명이 예약 페이지 주소가 됩니다. 영문 소문자·숫자·하이픈, 3~32자.")
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TasTextField(label = "영문 매장명 (필수)", value = slug, onValueChange = { slug = it; check = SlugCheck.Idle }, placeholder = "예) mystore",
                            enabled = !loading, modifier = Modifier.weight(1f))
                        ActionButton(if (check == SlugCheck.Checking) "확인 중…" else "중복 확인", enabled = !loading && slugValid && check != SlugCheck.Checking,
                            onClick = ::checkSlug, modifier = Modifier.heightIn(min = 48.dp))
                    }
                    when {
                        slugFormatInvalid -> FieldError("영문 소문자·숫자·하이픈 3~32자, 하이픈으로 시작·끝 불가.")
                        check == SlugCheck.Available -> Ok("사용 가능한 주소입니다. ✓")
                        check == SlugCheck.Taken -> FieldError("이미 사용 중인 주소입니다. 다른 값을 입력해 주세요. ✗")
                        check == SlugCheck.Invalid -> FieldError("형식을 확인해 주세요.")
                    }
                    TasTextField(label = "매장 연락처 (필수)", value = contact, onValueChange = { contact = it }, placeholder = "02-1234-5678",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), enabled = !loading)
                    Hint("고객이 예약 문의와 개인정보 열람·삭제를 요구할 창구입니다. 예약 페이지와 개인정보 안내에 표시됩니다.")
                    if (contactFormatInvalid) FieldError("숫자와 하이픈만 8~20자로 입력해 주세요.")
                    else if (contactRaw.isNotEmpty()) Ok("고객에게 $contactRaw 로 표시됩니다.")
                    Text("공개 주소: https://$BOOKING_HOST/${trimmedSlug.ifEmpty { "(영문 매장명 미설정)" }}", color = TasColors.DarkGray, fontSize = TasSizes.SmallFont)
                    if (slugValid) {
                        Row {
                            SmallButton("예약 페이지 열어보기 ↗") {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://$BOOKING_HOST/$trimmedSlug"))) }
                            }
                        }
                    }
                }
                StoreCard("예약 규칙") {
                    TasSelect(label = "예약 시간 간격", options = BOOKING_SLOT_OPTIONS.map { "${it}분" }, selectedIndex = BOOKING_SLOT_OPTIONS.indexOf(slot),
                        onSelect = { slot = BOOKING_SLOT_OPTIONS[it] })
                    TasTextField(label = "최소 사전 예약 시간(분)", value = lead, onValueChange = { lead = it.filter(Char::isDigit).take(5) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = !loading)
                    Hint("지금부터 이 시간 이내의 슬롯은 예약할 수 없습니다. (예: 60 = 1시간 전까지)")
                    TasTextField(label = "최대 예약 가능 일수", value = advance, onValueChange = { advance = it.filter(Char::isDigit).take(3) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = !loading)
                    Hint("오늘부터 며칠 후까지 예약을 받을지. (예: 30 = 한 달)")
                    CheckRow(assigneeChoice, "고객이 담당자를 선택할 수 있게 하기 (끄면 매장이 배정)", enabled = !loading) { assigneeChoice = it }
                }
                StoreCard("안내문구") {
                    Hint("예약 흐름의 각 단계에서 고객에게 보여줄 문구입니다. 기본 문구가 채워져 있으니 그대로 쓰시거나 매장에 맞게 고쳐 주세요. 비우면 표시되지 않습니다. 언어별 번역은 웹에서 고칠 수 있습니다.")
                    MessageField("사전 안내문", "예약 페이지 상단(예약 시작 전)에 표시됩니다.", noticeText) { noticeText = it }
                    MessageField("예약완료 안내문", "고객이 예약을 신청하고 완료 화면에서 표시됩니다.", doneText) { doneText = it }
                    MessageField("예약 확정 안내문", "예약이 확정된 뒤 고객이 예약 조회 페이지를 열면 표시됩니다.", confirmText) { confirmText = it }
                    MessageField("예약 취소 안내문", "예약이 취소된 뒤 고객이 예약 조회 페이지를 열면 표시됩니다.", cancelText) { cancelText = it }
                }
                if (allServices.isNotEmpty()) {
                    StoreCard("노출 서비스") {
                        Hint("고객 예약 페이지에 보여줄 서비스를 선택합니다. 하나도 선택하지 않으면 전체가 노출됩니다.")
                        allServices.forEach { name ->
                            val checked = bookable == null || name in bookable!!
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .toggleable(checked, enabled = !loading, role = Role.Checkbox) { bookable = toggleBookableService(bookable, allServices, name) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Checkbox(checked = checked, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = TasColors.BrandFill), modifier = Modifier.size(20.dp))
                                ServiceChipList(name, serviceColorMap)
                            }
                        }
                    }
                }
                if (!loading && !fetched) FieldError("설정을 불러오지 못했어요. 다시 불러온 뒤 저장해 주세요.")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    if (!loading && !fetched) ActionButton("다시 불러오기", onClick = { attempt++ })
                    ActionButton(if (saving) "저장 중..." else "저장", tone = ActionTone.Primary, enabled = !saving && !loading && fetched, onClick = ::save)
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, lineHeight = TasSizes.SmallFont * 1.5f)
}

/** 웹 StyledOk — 초록 안내 */
@Composable
private fun Ok(text: String) {
    Text(text, color = TasColors.Success, fontSize = TasSizes.SmallFont)
}

/** 웹 체크박스 줄 — 줄 전체를 누른다. */
@Composable
internal fun CheckRow(checked: Boolean, label: String, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, colors = CheckboxDefaults.colors(checkedColor = TasColors.BrandFill), modifier = Modifier.size(20.dp))
        Text(label, color = if (enabled) TasColors.Black else TasColors.DarkGray2, fontSize = TasSizes.MediumFont)
    }
}

/** 웹 LocalizedMessageField 의 한국어 칸(제목 · 설명 · 여러 줄). */
@Composable
private fun MessageField(label: String, caption: String, value: TextFieldValue, onChange: (TextFieldValue) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.SemiBold)
        Hint(caption)
        TasTextArea(label = label, value = value, onValueChange = onChange, minLines = 3, showLabel = false)
    }
}
