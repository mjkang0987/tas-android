package kr.co.takeaseat.app.ui.calendar

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kr.co.takeaseat.app.domain.MONTH_LOAD_FAILED
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeParseException
import kr.co.takeaseat.app.data.TasStore
import kr.co.takeaseat.app.domain.CREATE_PAYMENT_METHODS
import kr.co.takeaseat.app.domain.FormError
import kr.co.takeaseat.app.domain.FormField
import kr.co.takeaseat.app.domain.PointSettings
import kr.co.takeaseat.app.domain.RESERVATION_CHANNELS
import kr.co.takeaseat.app.domain.ReservationForm
import kr.co.takeaseat.app.domain.activeAssignees
import kr.co.takeaseat.app.domain.applyCreate
import kr.co.takeaseat.app.domain.MessageKind
import kr.co.takeaseat.app.domain.shouldOfferConfirmOnCreate
import kr.co.takeaseat.app.domain.assigneeStatus
import kr.co.takeaseat.app.domain.buildCatalogMap
import kr.co.takeaseat.app.domain.buildServiceColorMap
import kr.co.takeaseat.app.domain.createPointPreview
import kr.co.takeaseat.app.domain.formatPrice
import kr.co.takeaseat.app.domain.isSelectableCustomer
import kr.co.takeaseat.app.domain.roundedStartTime
import kr.co.takeaseat.app.domain.sortCustomersByName
import kr.co.takeaseat.app.domain.storeLabels
import kr.co.takeaseat.app.domain.sumDurationMinutes
import kr.co.takeaseat.app.domain.sumPrice
import kr.co.takeaseat.app.domain.toDateKey
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.domain.validateCreate
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.CustomerAutocomplete
import kr.co.takeaseat.app.ui.components.DetailSheet
import kr.co.takeaseat.app.ui.components.FieldError
import kr.co.takeaseat.app.ui.components.ServiceFields
import kr.co.takeaseat.app.ui.components.SystemDialogEffect
import kr.co.takeaseat.app.ui.components.TasSelect
import kr.co.takeaseat.app.ui.components.TasTextField
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes
import kr.co.takeaseat.app.ui.theme.drawBehindThemed


/**
 * 웹 `overlays/ReservationCreate.tsx` + `useReservationCreateForm` — 예약 추가 시트.
 * 규칙(바꾸기·검사·저장)은 `domain/ReservationCreate.kt`, 여기는 칸을 그리고 부르기만 한다.
 * 웹 모바일 '+ 예약'처럼 오늘·지금(30분 반올림)으로 연다. 월 목록의 ＋ 는 그날 10:00 으로([initialDate]·[initialStart]).
 */
@Composable
fun ReservationCreateSheet(store: TasStore, onDismiss: () -> Unit, initialDate: String? = null, initialStart: String? = null) {
    val snapshot by store.snapshot.collectAsState()
    val toast = LocalToast.current
    val messageSheet = LocalMessageSheet.current
    val labels = remember(snapshot.shopType) { storeLabels(snapshot.shopType) }
    val catalogMap = remember(snapshot.services) { buildCatalogMap(snapshot.services) }
    val serviceColorMap = remember(snapshot.services, snapshot.categoryBaseColors) { buildServiceColorMap(snapshot.services, snapshot.categoryBaseColors) }
    val active = remember(snapshot.assignees) { activeAssignees(snapshot.assignees) }
    val customers = remember(snapshot.customers) { sortCustomersByName(snapshot.customers.filter(::isSelectableCustomer)) }

    var form by rememberSaveable(stateSaver = reservationFormSaver) {
        mutableStateOf(ReservationForm.initial(initialDate ?: LocalDate.now().toDateKey(), initialStart ?: roundedStartTime(LocalDateTime.now()), snapshot.assignees))
    }
    var errorField by rememberSaveable { mutableStateOf<FormField?>(null) }
    var errorMessage by rememberSaveable { mutableStateOf("") }
    var errorSeq by rememberSaveable { mutableIntStateOf(0) } // 저장 실패마다 +1 — 같은 오류도 다시 보이는 곳으로 스크롤
    var showSuggestions by rememberSaveable { mutableStateOf(false) }
    fun edit(next: ReservationForm) {
        form = next
        errorField = null
    }
    fun errorFor(field: FormField) = errorMessage.takeIf { errorField == field }

    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) } // 서버 모드: 그 날의 달을 받는 중
    fun commit() {
        val error: FormError? = validateCreate(form, store.snapshot.value, labels)
        if (error != null) {
            errorField = error.field
            errorMessage = error.message
            errorSeq++
        } else {
            val saving = form
            val today = LocalDate.now().toDateKey() // 웹처럼 저장한 때의 오늘로 판정
            // 웹 addReservation 끝 — 저장된(서버면 POST 성공한) 예약에 확정 안내를 권한다
            store.addReservation({ applyCreate(saving, it, temporaryId = store.partial) }) { id ->
                val now = store.snapshot.value
                val saved = now.reservations.firstOrNull { it.id == id } ?: return@addReservation
                if (shouldOfferConfirmOnCreate(saved, now.customers.firstOrNull { it.id == saved.customerId }, today)) {
                    toast.offerReservationMessage(messageSheet, now, id, MessageKind.CONFIRM, "예약을 저장했어요")
                }
            }
            onDismiss()
        }
    }
    // 서버 모드: 그 날의 달을 먼저 받은 뒤 겹침 검사(웹 findOverlapLoaded). 받는 동안 다시 누르면 무시
    fun save() {
        if (!store.partial) return commit()
        if (checking) return
        scope.launch {
            checking = true
            val loaded = try { store.ensureDates(listOf(form.date)) } finally { checking = false }
            if (loaded) commit() else { errorField = FormField.Date; errorMessage = MONTH_LOAD_FAILED; errorSeq++ }
        }
    }

    DetailSheet(
        title = "예약 추가",
        onDismiss = onDismiss,
        footer = {
            ActionButton("취소", onClick = onDismiss)
            ActionButton("저장", tone = ActionTone.Primary, onClick = ::save)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 고객(웹 ReservationCreateCustomerFields — 간격 8)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val query = form.customerQuery
                CustomerAutocomplete(
                    label = "고객명",
                    placeholder = "고객명 검색 또는 신규 입력",
                    query = query,
                    customers = remember(customers, query) {
                        if (query.isBlank()) customers else customers.filter { it.name.contains(query) || it.tel.contains(query) }
                    },
                    selectedId = form.customerId,
                    showSuggestions = showSuggestions,
                    onQueryChange = {
                        edit(form.changeCustomerQuery(it))
                        showSuggestions = true
                    },
                    onFocusChange = { showSuggestions = it },
                    onSelect = {
                        edit(form.selectCustomer(it))
                        showSuggestions = false
                    },
                )
                TasTextField(
                    label = "연락처",
                    value = form.customerTel,
                    onValueChange = { edit(form.copy(customerTel = it)) },
                    placeholder = "01012345678",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                    error = errorFor(FormField.Customer),
                    errorKey = errorSeq,
                )
            }

            ReservationFormFields(
                form = form,
                onChange = ::edit,
                snapshot = snapshot,
                labels = labels,
                catalogMap = catalogMap,
                serviceColorMap = serviceColorMap,
                currentAssignee = null,
                errorFor = ::errorFor,
                errorSeq = errorSeq,
            )
            CreatePaymentFields(form, ::edit, snapshot.storeSettings.pointSettings, errorFor(FormField.Payment), errorSeq)
        }
    }
}

/**
 * '결제완료로 등록' — 웹 추가 화면엔 없는 앱 기능(iOS 와 같다). 생김새는 웹 결제 칸('적립 적용' 체크 행·고르는 칸)을 따른다.
 * 켜면 결제수단(기본 카드) · 안내 한 줄. 저장은 상세 결제와 같은 규칙([createPaymentForm]).
 */
@Composable
private fun CreatePaymentFields(form: ReservationForm, onChange: (ReservationForm) -> Unit, settings: PointSettings, error: String?, errorSeq: Int) {
    Column(
        Modifier.fillMaxWidth().drawBehindThemed { colors -> drawRect(colors.LightGray, size = Size(size.width, 1.dp.toPx())) }.padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.toggleable(form.markPaid, role = Role.Checkbox) { onChange(form.copy(markPaid = it)) }.heightIn(min = 30.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(checked = form.markPaid, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = TasColors.BrandFill), modifier = Modifier.size(20.dp))
            Text("결제완료로 등록", color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
        }
        if (form.markPaid) {
            TasSelect(
                label = "결제수단",
                options = CREATE_PAYMENT_METHODS,
                selectedIndex = CREATE_PAYMENT_METHODS.indexOf(form.payMethod),
                onSelect = { onChange(form.copy(payMethod = CREATE_PAYMENT_METHODS[it])) },
            )
            val earned = createPointPreview(form, settings)
            // 적립률은 설정에서 정수만 받지만 소수가 들어와도 틀리게 보이지 않게(2.5 → "2.5", 5.0 → "5")
            val rate = settings.serviceRate.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }
            // 저장 오류가 떠 있으면(같은 뜻) 안내는 숨긴다
            if (error == null) Text(
                when {
                    // 저장하면 막힌다 — 미리 고칠 곳을 알려 준다
                    form.price <= 0 -> "가격을 입력해야 결제완료로 등록할 수 있습니다."
                    earned != null -> "결제 ${formatPrice(form.price)} · 적립률 $rate% → ${formatPrice(earned)} 적립"
                    // 금액은 늘 "원"(받침)으로 끝나 "으로"
                    else -> "결제 ${formatPrice(form.price)}으로 결제완료 처리됩니다."
                },
                color = TasColors.DarkGray2,
                fontSize = TasSizes.SmallFont,
                // 결제수단·가격을 바꾸면 문구가 바뀐다 — 낭독기도 알려 준다
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (error != null) FieldError(error, scrollKey = errorSeq)
    }
}
