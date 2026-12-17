package kr.co.takeaseat.app.ui.calendar

import kr.co.takeaseat.app.domain.MessageKind
import kr.co.takeaseat.app.domain.noticeLabel
import kr.co.takeaseat.app.ui.settings.ConfirmSheet
import kotlinx.coroutines.CoroutineStart
import kr.co.takeaseat.app.domain.BookingDecision
import kr.co.takeaseat.app.domain.messageKindForRequestDecision
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.ui.components.TasTextArea
import kr.co.takeaseat.app.ui.components.ToastType
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.launch
import kr.co.takeaseat.app.domain.MONTH_LOAD_FAILED
import kr.co.takeaseat.app.ui.Load
import kr.co.takeaseat.app.ui.map
import kr.co.takeaseat.app.ui.rememberServerQuery
import kr.co.takeaseat.app.ui.valueOrNull
import kr.co.takeaseat.app.domain.canDeleteReservation
import kr.co.takeaseat.app.domain.deleteReservation
import kr.co.takeaseat.app.domain.sameBooking
import kr.co.takeaseat.app.data.currentRole
import kr.co.takeaseat.app.domain.messageKindForStatusChange
import kr.co.takeaseat.app.ui.components.LocalToast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import kr.co.takeaseat.app.domain.PaymentForm
import kr.co.takeaseat.app.domain.applyPayment
import kr.co.takeaseat.app.domain.completeReservation
import kr.co.takeaseat.app.domain.hasCompletedPayment
import kr.co.takeaseat.app.domain.open
import kr.co.takeaseat.app.domain.validatePayment
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import kr.co.takeaseat.app.data.GuestStore
import kr.co.takeaseat.app.data.TasStore
import kr.co.takeaseat.app.domain.FormField
import kr.co.takeaseat.app.domain.DetailAction
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.ReservationForm
import kr.co.takeaseat.app.domain.ReservationStatus
import kr.co.takeaseat.app.domain.StoreLabels
import kr.co.takeaseat.app.domain.UNASSIGNED_COLOR
import kr.co.takeaseat.app.domain.applyEdit
import kr.co.takeaseat.app.domain.assigneeColor
import kr.co.takeaseat.app.domain.buildCatalogMap
import kr.co.takeaseat.app.domain.changeReservationStatus
import kr.co.takeaseat.app.domain.changedFields
import kr.co.takeaseat.app.domain.detailActions
import kr.co.takeaseat.app.domain.fromReservation
import kr.co.takeaseat.app.domain.isPastStart
import kr.co.takeaseat.app.domain.restoreReservation
import kr.co.takeaseat.app.domain.servicePriceTotal
import kr.co.takeaseat.app.domain.validateEdit
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.DetailSheet
import kr.co.takeaseat.app.ui.components.hexColor
import kr.co.takeaseat.app.ui.theme.TasColors

// 웹 ReservationDetailMode 중 지금 있는 것. 예약 전환은 따로 띄우는 확인창(restoring).
private enum class DetailMode { View, Cancelling, Noshow, Editing, Confirming, PastConfirm, Payment, Completing, Deleting, Approving, Rejecting }

private val paymentFormSaver = Saver<PaymentForm, String>(
    save = { GuestStore.json.encodeToString(PaymentForm.serializer(), it) },
    restore = { GuestStore.json.decodeFromString(PaymentForm.serializer(), it) },
)

/**
 * 웹 `overlays/ReservationDetail.tsx` — 예약 상세 시트. 보기 · 취소/노쇼 확인 · 변경(폼 → 바뀐 칸 확인) · 예약 전환 확인창.
 * 규칙은 `domain/ReservationStatusChange.kt`·`ReservationEdit.kt`, 여기는 모드를 바꾸고 그리기만 한다.
 */
@Composable
internal fun ReservationDetailSheet(
    store: TasStore,
    reservation: Reservation,
    isNewCustomer: Boolean,
    serviceColorMap: Map<String, String>,
    labels: StoreLabels,
    onCustomerClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val snapshot by store.snapshot.collectAsState()
    val customer = snapshot.customers.firstOrNull { it.id == reservation.customerId }
    val toast = LocalToast.current
    val messageSheet = LocalMessageSheet.current
    // 바뀐 뒤 손님 안내를 권한다(웹 updateReservation·cancelReservation 끝) — 취소·변경만, 노쇼·완료·결제는 없음
    fun offerMessage() {
        val now = store.snapshot.value
        val after = now.reservations.firstOrNull { it.id == reservation.id } ?: return
        messageKindForStatusChange(reservation, after)?.let { toast.offerReservationMessage(messageSheet, now, reservation.id, it) }
    }
    // 웹은 담당자 번호 0 을 미지정으로 본다
    val assignee = reservation.assigneeId?.takeIf { it != 0 }?.let { id -> snapshot.assignees.firstOrNull { it.id == id } }
    val catalogMap = remember(snapshot.services) { buildCatalogMap(snapshot.services) }
    val knownNames = serviceColorMap.keys

    var mode by rememberSaveable(reservation.id) { mutableStateOf(DetailMode.View) }
    var restoring by rememberSaveable(reservation.id) { mutableStateOf(false) }
    var historyOpen by rememberSaveable(reservation.id) { mutableStateOf(false) }
    var undoNotice by rememberSaveable(reservation.id) { mutableStateOf<MessageKind?>(null) }
    // 서버 모드는 이력을 상세를 열 때 그 예약 것만 받는다(쓰기가 서버에 들어가면 다시). 게스트는 스냅샷에 있다
    val server = store as? ServerStore
    val serverHistory = rememberServerQuery(server.takeIf { reservation.id > 0 }, reservation.id) { reservationHistory(reservation.id) } // 음수 = 아직 못 보낸 새 예약
    val history = if (server != null) serverHistory.state.valueOrNull.orEmpty() else snapshot.history.filter { it.reservationId == reservation.id }
    // 아직 못 보낸 새 예약(음수)은 서버에 이력이 없다: 0건
    val historyCount: Load<Int> = if (server != null && reservation.id > 0) serverHistory.state.map { it.size } else Load.Ready(history.size)
    var checking by remember { mutableStateOf(false) } // 서버 모드: 그 날의 달을 받는 중 — 저장을 두 번 누르지 않게
    var form by rememberSaveable(reservation.id, stateSaver = reservationFormSaver) { mutableStateOf(ReservationForm.fromReservation(reservation, knownNames, snapshot.services)) }
    var errorField by rememberSaveable(reservation.id) { mutableStateOf<FormField?>(null) }
    var errorMessage by rememberSaveable(reservation.id) { mutableStateOf("") }
    var errorSeq by rememberSaveable(reservation.id) { mutableIntStateOf(0) }
    val displayPrice = reservation.price ?: servicePriceTotal(reservation.service, snapshot.services)
    val pointSettings = snapshot.storeSettings.pointSettings
    var payment by rememberSaveable(reservation.id, stateSaver = paymentFormSaver) { mutableStateOf(PaymentForm.open(reservation, displayPrice, pointSettings)) }
    var paymentError by rememberSaveable(reservation.id) { mutableStateOf<String?>(null) }
    var paymentErrorSeq by rememberSaveable(reservation.id) { mutableIntStateOf(0) } // 같은 오류로 다시 눌러도 다시 보이게
    fun edit(next: ReservationForm) {
        form = next
        errorField = null
    }
    fun errorFor(field: FormField) = errorMessage.takeIf { errorField == field }
    fun startEditing() {
        form = ReservationForm.fromReservation(reservation, knownNames, snapshot.services) // 웹: 열 때마다 저장된 값으로 다시
        errorField = null
        mode = DetailMode.Editing
    }

    val customerName = customer?.name ?: "-"
    val actions = detailActions(reservation, customerDeleted = customer?.deleted == true, canDelete = canDeleteReservation(currentRole(store)), canDecideBooking = server != null)
    // 확정·거절 사유(선택) — 웹: 확인 단계를 열 때마다 비운다. 고객 조회 페이지에 보인다
    var reason by rememberSaveable(reservation.id, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var deciding by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun openDecision(next: DetailMode) {
        reason = TextFieldValue()
        mode = next
    }
    fun decide(decision: String) {
        if (server == null || deciding) return
        deciding = true
        scope.launch {
            val error = server.decideBooking(null, reservation.id, decision, reason.text)
            deciding = false
            if (error != null) {
                toast.show(error, ToastType.Error)
            } else {
                messageKindForRequestDecision("new", decision)?.let { toast.offerReservationMessage(messageSheet, server.snapshot.value, reservation.id, it) }
                onDismiss() // 웹은 새로고침으로 닫힌다
            }
        }
    }
    // 웹 dialogTitle — 보기·변경은 고객 이름, 나머지 모드는 모드 이름(MODE_LABELS)
    val title = when (mode) {
        DetailMode.View, DetailMode.Editing, DetailMode.Deleting -> customer?.name ?: "예약 상세"
        DetailMode.Confirming, DetailMode.PastConfirm -> "변경 확인"
        DetailMode.Cancelling -> "예약 취소"
        DetailMode.Noshow -> "노쇼 처리"
        DetailMode.Payment -> "결제 처리"
        DetailMode.Completing -> "예약 완료"
        DetailMode.Approving -> "예약 확정"
        DetailMode.Rejecting -> "예약 거절"
    }
    DetailSheet(
        title = title,
        onDismiss = onDismiss,
        footer = if (mode == DetailMode.View && actions.isEmpty()) null else {
            {
                when (mode) {
                    DetailMode.View -> actions.forEach { action ->
                        when (action) {
                            DetailAction.Pay -> {
                                // 채운 색은 주 동작 하나만 — 미결제면 결제완료, 결제 후엔 예약완료(웹과 같다)
                                val paid = hasCompletedPayment(reservation)
                                ActionButton(if (paid) "결제수단 변경" else "결제완료", tone = if (paid) ActionTone.Default else ActionTone.Primary, onClick = {
                                    payment = PaymentForm.open(reservation, displayPrice, pointSettings)
                                    paymentError = null
                                    mode = DetailMode.Payment
                                })
                            }
                            DetailAction.Complete -> ActionButton("예약완료", tone = ActionTone.Primary, onClick = { mode = DetailMode.Completing })
                            DetailAction.Restore -> ActionButton("예약전환", tone = ActionTone.Primary, onClick = { restoring = true })
                            DetailAction.Cancel -> ActionButton("취소", tone = ActionTone.DangerOutline, onClick = { mode = DetailMode.Cancelling })
                            DetailAction.Noshow -> ActionButton("노쇼", tone = ActionTone.DangerOutline, onClick = { mode = DetailMode.Noshow })
                            DetailAction.Edit -> ActionButton("변경", onClick = ::startEditing)
                            DetailAction.Approve -> ActionButton("예약확정", tone = ActionTone.Primary, onClick = { openDecision(DetailMode.Approving) })
                            DetailAction.Reject -> ActionButton("거절", tone = ActionTone.DangerOutline, onClick = { openDecision(DetailMode.Rejecting) })
                            DetailAction.Delete -> ActionButton("삭제", tone = ActionTone.DangerOutline, onClick = { mode = DetailMode.Deleting })
                        }
                    }
                    DetailMode.Cancelling, DetailMode.Noshow -> {
                        ActionButton("취소", onClick = { mode = DetailMode.View })
                        val status = if (mode == DetailMode.Cancelling) ReservationStatus.CANCELLED else ReservationStatus.NOSHOW
                        ActionButton(if (mode == DetailMode.Cancelling) "예약 취소" else "노쇼 처리", tone = ActionTone.Danger, onClick = {
                            store.update { changeReservationStatus(it, reservation.id, status) }
                            offerMessage()
                            onDismiss() // 웹: 취소·노쇼하면 상세가 닫힌다
                        })
                    }
                    DetailMode.Editing -> {
                        ActionButton("취소", onClick = { mode = DetailMode.View })
                        ActionButton("저장", tone = ActionTone.Primary, onClick = {
                            fun check() {
                                val error = validateEdit(reservation, form, store.snapshot.value, labels)
                                when {
                                    error != null -> {
                                        errorField = error.field
                                        errorMessage = error.message
                                        errorSeq++
                                    }
                                    // 웹: 바뀐 게 없으면 확인 없이 보기로
                                    changedFields(reservation, form, snapshot.assignees, labels, knownNames, snapshot.services).isEmpty() -> mode = DetailMode.View
                                    isPastStart(form, LocalDateTime.now()) -> mode = DetailMode.PastConfirm
                                    else -> mode = DetailMode.Confirming
                                }
                            }
                            // 서버 모드: 다른 달로 옮기면 그 달을 먼저 받은 뒤 겹침 검사(웹 findOverlapLoaded)
                            if (!store.partial) check()
                            else if (!checking) scope.launch {
                                checking = true
                                val loaded = try { store.ensureDates(listOf(form.date)) } finally { checking = false }
                                if (loaded) check() else { errorField = FormField.Date; errorMessage = MONTH_LOAD_FAILED; errorSeq++ }
                            }
                        })
                    }
                    DetailMode.Payment -> {
                        ActionButton("취소", onClick = { mode = DetailMode.View })
                        ActionButton("결제 저장", tone = ActionTone.Primary, onClick = {
                            val error = validatePayment(payment, reservation, displayPrice, customer?.points ?: 0, labels)
                            if (error != null) {
                                paymentError = error
                                paymentErrorSeq++
                            } else {
                                store.update { applyPayment(it, reservation.id, payment) }
                                paymentError = null
                                mode = DetailMode.View
                            }
                        })
                    }
                    DetailMode.Approving, DetailMode.Rejecting -> {
                        val approve = mode == DetailMode.Approving
                        ActionButton("취소", onClick = { mode = DetailMode.View })
                        ActionButton(
                            if (approve) "예약확정" else "거절",
                            tone = if (approve) ActionTone.Primary else ActionTone.Danger,
                            enabled = !deciding,
                            onClick = { decide(if (approve) BookingDecision.APPROVE else BookingDecision.REJECT) },
                        )
                    }
                    DetailMode.Deleting -> {
                        ActionButton("취소", onClick = { mode = DetailMode.View })
                        ActionButton("삭제", tone = ActionTone.Danger, onClick = {
                            // 번호만 믿지 않는다 — 다시 받은 뒤 같은 번호가 다른 예약이면 지우지 않는다(되돌릴 수 없으니)
                            store.update { s -> if (s.reservations.firstOrNull { it.id == reservation.id }?.sameBooking(reservation) == true) deleteReservation(s, reservation.id) else s }
                            toast.show("예약을 삭제했습니다.")
                            onDismiss()
                        })
                    }
                    DetailMode.Completing -> {
                        ActionButton("취소", onClick = { mode = DetailMode.View })
                        ActionButton("예약완료", tone = ActionTone.Primary, onClick = {
                            store.update { completeReservation(it, reservation.id) }
                            mode = DetailMode.View
                        })
                    }
                    DetailMode.Confirming, DetailMode.PastConfirm -> {
                        ActionButton("취소", onClick = { mode = DetailMode.Editing })
                        ActionButton("저장", tone = ActionTone.Primary, onClick = {
                            store.update { applyEdit(it, reservation, form, knownNames) }
                            offerMessage()
                            mode = DetailMode.View // 웹: 저장하면 상세(보기)로 남는다
                        })
                    }
                }
            }
        },
    ) {
        when (mode) {
            DetailMode.View -> ReservationDetailView(
                reservation = reservation,
                customer = customer,
                isNewCustomer = isNewCustomer,
                displayPrice = displayPrice,
                assigneeName = assignee?.name ?: "미지정",
                assigneeColor = hexColor(assignee?.let { assigneeColor(it) } ?: UNASSIGNED_COLOR),
                serviceColorMap = serviceColorMap,
                labels = labels,
                historyCount = historyCount,
                onRetryHistory = serverHistory.retry,
                onOpenHistory = { historyOpen = true },
                onCustomerClick = onCustomerClick,
                onSendMessage = if (customer?.deleted == true || reservation.status == ReservationStatus.REQUESTED) {
                    null // 지운 고객은 보낼 곳이 없고, 확정대기는 아직 알릴 결과가 없다(웹과 같다)
                } else {
                    { messageSheet.open(reservation.id, if (reservation.status == ReservationStatus.CANCELLED) MessageKind.CANCEL else MessageKind.CONFIRM) }
                },
                onUndoNotice = { undoNotice = it },
            )
            DetailMode.Cancelling -> ReservationConfirmSummary("이 예약을 취소하시겠습니까?", TasColors.Danger, reservation, customerName, labels)
            DetailMode.Noshow -> ReservationConfirmSummary("이 예약을 노쇼 처리하시겠습니까?", TasColors.Warning, reservation, customerName, labels)
            DetailMode.Editing -> {
                EditMemoSection(customer?.memoTags.orEmpty())
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReservationFormFields(
                        form = form,
                        onChange = ::edit,
                        snapshot = snapshot,
                        labels = labels,
                        catalogMap = catalogMap,
                        serviceColorMap = serviceColorMap,
                        currentAssignee = assignee,
                        errorFor = ::errorFor,
                        errorSeq = errorSeq,
                    )
                }
            }
            DetailMode.Payment -> ReservationPaymentSection(
                form = payment,
                onChange = {
                    payment = it
                    paymentError = null
                },
                settings = pointSettings,
                displayPrice = displayPrice,
                naverDeposit = reservation.naverDeposit ?: 0,
                customerPoints = customer?.points ?: 0,
                error = paymentError,
                errorKey = paymentErrorSeq,
            )
            DetailMode.Approving, DetailMode.Rejecting -> {
                val approve = mode == DetailMode.Approving
                ReservationConfirmSummary(
                    if (approve) "이 예약 신청을 확정할까요?" else "이 예약 신청을 거절하시겠습니까? 거절하면 취소됩니다.",
                    if (approve) TasColors.Blue else TasColors.Danger, reservation, customerName, labels,
                )
                TasTextArea(
                    label = "사유 (선택)",
                    value = reason,
                    onValueChange = { reason = it },
                    minLines = 2,
                    maxLength = 300,
                    placeholder = "고객 조회 페이지에 표시됩니다. 미입력 시 기본 안내로 대체됩니다.",
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            DetailMode.Deleting -> ReservationConfirmSummary("이 예약을 영구 삭제하시겠습니까? (되돌릴 수 없습니다)", TasColors.Danger, reservation, customerName, labels)
            DetailMode.Completing -> ReservationConfirmSummary("이 예약을 완료 처리하시겠습니까?", TasColors.Blue, reservation, customerName, labels)
            DetailMode.Confirming -> ReservationDiffSummary("수정하시겠습니까?", changedFields(reservation, form, snapshot.assignees, labels, knownNames, snapshot.services))
            DetailMode.PastConfirm -> ReservationDiffSummary(
                "현재 시간보다 과거입니다. 변경하시겠습니까?",
                changedFields(reservation, form, snapshot.assignees, labels, knownNames, snapshot.services),
                TasColors.Caution,
            )
        }
    }
    if (historyOpen) {
        ReservationHistorySheet(history, snapshot.assignees, labels, onDismiss = { historyOpen = false })
    }
    undoNotice?.let { kind ->
        ConfirmSheet(
            title = "보냄 표시를 지울까요?",
            message = "${kind.noticeLabel} 보냄 표시가 지워져요. 손님에게 간 글은 그대로예요.",
            confirm = "지우기",
            onDismiss = { undoNotice = null },
        ) {
            undoNotice = null
            // 실패 문구는 스토어가 띄운다
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                if (store.setNoticeSent(reservation.id, kind, null)) toast.show("${kind.noticeLabel} 보냄 표시를 지웠어요.")
            }
        }
    }
    if (restoring) {
        DetailSheet(
            title = "예약 전환",
            onDismiss = { restoring = false },
            centered = true,
            footer = {
                ActionButton("취소", onClick = { restoring = false })
                ActionButton("예약전환", tone = ActionTone.Primary, onClick = {
                    restoring = false
                    store.update { restoreReservation(it, reservation.id) } // 웹: 되돌린 뒤 상세는 열어 둔다
                })
            },
        ) {
            ReservationConfirmSummary("취소된 예약을 되돌리시겠습니까?", TasColors.Blue, reservation, customerName, labels, boxed = false)
        }
    }
}
