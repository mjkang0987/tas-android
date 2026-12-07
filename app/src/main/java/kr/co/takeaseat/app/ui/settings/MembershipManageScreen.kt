package kr.co.takeaseat.app.ui.settings

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kr.co.takeaseat.app.data.ApiError
import kr.co.takeaseat.app.data.GuestStore
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.domain.CustomerMembership
import kr.co.takeaseat.app.domain.IssueMode
import kr.co.takeaseat.app.domain.MembershipProduct
import kr.co.takeaseat.app.domain.MembershipsResponse
import kr.co.takeaseat.app.domain.RECEIVED_PAYMENT_METHODS
import kr.co.takeaseat.app.domain.canCancelMembership
import kr.co.takeaseat.app.domain.canRestoreMembership
import kr.co.takeaseat.app.domain.canUseMembership
import kr.co.takeaseat.app.domain.describeIssuedMembership
import kr.co.takeaseat.app.domain.describeMembershipProduct
import kr.co.takeaseat.app.domain.formatPrice
import kr.co.takeaseat.app.domain.isSelectableCustomer
import kr.co.takeaseat.app.domain.membershipIssueError
import kr.co.takeaseat.app.domain.membershipProductDraftError
import kr.co.takeaseat.app.domain.sortCustomersByName
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.CustomerAutocomplete
import kr.co.takeaseat.app.ui.components.FieldError
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.components.PageHero
import kr.co.takeaseat.app.ui.components.ScreenHeader
import kr.co.takeaseat.app.ui.components.SystemDialogEffect
import kr.co.takeaseat.app.ui.components.TasSelect
import kr.co.takeaseat.app.ui.components.TasTextField
import kr.co.takeaseat.app.ui.components.ToastType
import kr.co.takeaseat.app.ui.components.readableWidth
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/** 발급 내역은 이만큼씩 '더 보기'(웹 ISSUED_PAGE_SIZE). */
private const val ISSUED_PAGE_SIZE = 20

/**
 * 웹 `/settings/membership`(MembershipManageSection) — 상품 탭(등록·수정·삭제) · 발급 탭(판매 발급·기존 등록 + 발급 내역 사용·복원·취소).
 * 계정 매장 전용이라 [ServerStore] 로 서버를 바로 부른다. 바꾼 뒤엔 웹처럼 다시 받는다.
 */
@Composable
fun MembershipManageScreen(store: ServerStore, modifier: Modifier = Modifier) {
    val snapshot by store.snapshot.collectAsState()
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var issueTab by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var data by remember { mutableStateOf(MembershipsResponse()) }
    // 발급·사용·복원·취소 중엔 다른 요청을 막는다(연타로 두 번 처리 방지, 웹 useSingleFlight)
    var busy by remember { mutableStateOf(false) }

    suspend fun fetch() {
        try {
            data = GuestStore.json.decodeFromString(MembershipsResponse.serializer(), store.request("api/memberships", "GET"))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            toast.show("회원권 정보를 불러오지 못했습니다.", ToastType.Error)
        } finally {
            loading = false
        }
    }
    LaunchedEffect(Unit) { fetch() }

    /** 보내고 다시 받기. 실패 문구는 [onError] 가 받는다(없으면 토스트). */
    fun send(path: String, method: String, body: String, onError: ((String) -> Unit)? = null, onOk: (String) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val out = store.request(path, method, body)
                onOk(out)
                fetch()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val msg = (e as? ApiError.Server)?.serverMessage
                if (onError != null) onError(msg ?: "처리에 실패했습니다.") else toast.show(msg ?: "처리에 실패했습니다.", ToastType.Error)
            } finally {
                busy = false
            }
        }
    }

    val products = data.products.filter { it.status == "active" }
    Column(modifier.fillMaxSize()) {
        ScreenHeader("회원권 관리")
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).readableWidth()) {
            PageHero("MEMBERSHIP", "횟수·기간 회원권을 등록하고 고객에게 발급합니다.", PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 18.dp))
            Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TabChip("상품", !issueTab) { issueTab = false }
                    TabChip("발급", issueTab) { issueTab = true }
                }
                if (!issueTab) {
                    ProductsTab(
                        products = products,
                        loading = loading,
                        onSave = { editing, name, count, days, price, done ->
                            val body = buildJsonObject {
                                editing?.let { put("id", it) }
                                put("name", name.trim())
                                put("totalCount", count.toIntOrNull())
                                put("validDays", days.toIntOrNull())
                                put("price", price.toIntOrNull() ?: 0)
                            }.toString()
                            send("api/memberships", if (editing != null) "PUT" else "POST", body, onError = { toast.show("저장에 실패했습니다.", ToastType.Error) }) {
                                toast.show(if (editing != null) "회원권이 수정되었습니다." else "회원권이 추가되었습니다.")
                                done()
                            }
                        },
                        onDelete = { p ->
                            send("api/memberships", "DELETE", buildJsonObject { put("id", p.id) }.toString(), onError = { toast.show("삭제에 실패했습니다.", ToastType.Error) }) { out ->
                                toast.show(if (out.contains("\"archived\":true")) "발급 이력이 있어 보관 처리했습니다." else "회원권이 삭제되었습니다.", ToastType.Info)
                            }
                        },
                    )
                } else {
                    val customers = remember(snapshot.customers) { sortCustomersByName(snapshot.customers.filter(::isSelectableCustomer)) }
                    val names = remember(snapshot.customers) { snapshot.customers.associate { it.id to it.name } }
                    IssueCard(
                        customers = customers,
                        products = products,
                        busy = busy,
                        onIssue = { body, sale, onError, done ->
                            send("api/membership-issue", "POST", body, onError = { onError(it.takeUnless { m -> m == "처리에 실패했습니다." } ?: "발급에 실패했습니다.") }) {
                                toast.show(if (sale) "회원권을 판매 발급했습니다." else "기존 회원권을 등록했습니다.")
                                done()
                            }
                        },
                    )
                    IssuedList(
                        memberships = data.memberships,
                        loading = loading,
                        busy = busy,
                        customerName = { names[it] ?: "#$it" },
                        onUse = { m, restore ->
                            val body = buildJsonObject { put("membershipId", m.id); put("action", if (restore) "restore" else "use") }.toString()
                            send("api/membership-use", "POST", body) { toast.show(if (restore) "1회 복원했습니다." else "1회 차감했습니다.") }
                        },
                        onCancel = { m ->
                            send("api/membership-issue", "DELETE", buildJsonObject { put("id", m.id) }.toString(), onError = { toast.show("취소에 실패했습니다.", ToastType.Error) }) {
                                toast.show("회원권을 취소했습니다.", ToastType.Info)
                            }
                        },
                    )
                }
            }
        }
    }
}

/** 상품 탭 — '회원권 추가' · 등록/수정 카드(이름·가격·횟수·유효기간) · 상품 줄(수정·삭제). 폼이 열려 있으면 줄 버튼은 숨긴다(웹). */
@Composable
private fun ProductsTab(
    products: List<MembershipProduct>,
    loading: Boolean,
    onSave: (editingId: String?, name: String, count: String, days: String, price: String, done: () -> Unit) -> Unit,
    onDelete: (MembershipProduct) -> Unit,
) {
    var formOpen by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var count by rememberSaveable { mutableStateOf("") }
    var days by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var errorKey by remember { mutableIntStateOf(0) }
    fun open(p: MembershipProduct?) {
        formOpen = true; editingId = p?.id; error = null
        name = p?.name.orEmpty(); price = p?.price?.toString().orEmpty()
        count = p?.totalCount?.toString().orEmpty(); days = p?.validDays?.toString().orEmpty()
    }
    val digits = { v: String -> v.filter { it.isDigit() }.take(9) }
    val number = KeyboardOptions(keyboardType = KeyboardType.Number)

    if (!formOpen) Row { SmallButton("회원권 추가") { open(null) } }
    if (formOpen) {
        SurfaceCard(PaddingValues(14.dp)) {
            Text(if (editingId != null) "회원권 상품 수정" else "회원권 상품 등록", color = TasColors.DarkGray, fontSize = TasSizes.LargeFont,
                fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            TasTextField(label = "이름", value = name, onValueChange = { name = it; error = null }, placeholder = "예: 두피케어 10회권")
            TasTextField(label = "가격(원)", value = price, onValueChange = { price = digits(it) }, placeholder = "0", keyboardOptions = number)
            TasTextField(label = "횟수 (비우면 무제한)", value = count, onValueChange = { count = digits(it) }, placeholder = "무제한", keyboardOptions = number)
            TasTextField(label = "유효기간(일, 비우면 무기한)", value = days, onValueChange = { days = digits(it) }, placeholder = "무기한", keyboardOptions = number)
            error?.let { FieldError(it, scrollKey = errorKey) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                ActionButton("취소", onClick = { formOpen = false; editingId = null; error = null })
                ActionButton("저장", tone = ActionTone.Primary, onClick = {
                    error = membershipProductDraftError(name)
                    if (error != null) errorKey++ else onSave(editingId, name, count, days, price) { formOpen = false; editingId = null }
                })
            }
        }
    }
    if (loading || products.isEmpty()) {
        EmptyText(40)
    } else {
        products.forEach { p ->
            ItemRow(title = p.name, meta = "${describeMembershipProduct(p)} · ${formatPrice(p.price)}") {
                if (!formOpen) {
                    SmallButton("수정") { open(p) }
                    ActionButton("삭제", tone = ActionTone.DangerSoft, onClick = { onDelete(p) })
                }
            }
        }
    }
}

/** 발급 카드 — 고객(찾아 고르기) · 회원권 · 발급 방식(판매/기존 등록) · 판매 금액·결제수단 또는 남은 횟수·만료일. */
@Composable
private fun IssueCard(
    customers: List<kr.co.takeaseat.app.domain.Customer>,
    products: List<MembershipProduct>,
    busy: Boolean,
    onIssue: (body: String, sale: Boolean, onError: (String) -> Unit, done: () -> Unit) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var customerId by rememberSaveable { mutableIntStateOf(0) }
    var suggesting by remember { mutableStateOf(false) }
    var productId by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(IssueMode.Sale) }
    var price by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf(RECEIVED_PAYMENT_METHODS.first()) }
    var remaining by rememberSaveable { mutableStateOf("") }
    var expiresAt by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var errorKey by remember { mutableIntStateOf(0) }
    val product = products.firstOrNull { it.id == productId }
    val periodOnly = product != null && product.totalCount == null
    val number = KeyboardOptions(keyboardType = KeyboardType.Number)

    SurfaceCard(PaddingValues(14.dp)) {
        Text("회원권 발급", color = TasColors.DarkGray, fontSize = TasSizes.LargeFont, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        CustomerAutocomplete(
            label = "고객",
            placeholder = "고객명 또는 연락처 검색",
            query = query,
            customers = remember(customers, query) { if (query.isBlank()) customers else customers.filter { it.name.contains(query) || it.tel.contains(query) } },
            selectedId = customerId,
            showSuggestions = suggesting,
            onQueryChange = { query = it; customerId = 0; suggesting = true; error = null },
            onFocusChange = { suggesting = it },
            onSelect = { customerId = it.id; query = it.name; suggesting = false; error = null },
        )
        TasSelect(
            label = "회원권",
            options = products.map { "${it.name} (${describeMembershipProduct(it)})" },
            selectedIndex = products.indexOfFirst { it.id == productId },
            placeholder = "회원권 선택",
            onSelect = { i ->
                val next = products[i]
                productId = next.id
                // 상품을 고르면 판매 금액·남은 횟수 기본값을 채운다(고칠 수 있음, 웹)
                price = next.price.toString()
                remaining = next.totalCount?.toString().orEmpty()
                error = null
            },
        )
        Column(Modifier.selectableGroup()) {
            Text("발급 방식", color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
            ModeOption(mode == IssueMode.Sale, "판매", "그날 매출로 잡힙니다") { mode = IssueMode.Sale; error = null }
            ModeOption(mode == IssueMode.Carryover, "기존 회원권 등록", "이미 팔았던 회원권(매출 없이 남은 횟수만)") { mode = IssueMode.Carryover; error = null }
        }
        if (mode == IssueMode.Sale) {
            TasTextField(label = "판매 금액(원)", value = price, onValueChange = { price = it.filter(Char::isDigit).take(9); error = null }, placeholder = "상품 가격", keyboardOptions = number)
            TasSelect(label = "결제수단", options = RECEIVED_PAYMENT_METHODS, selectedIndex = RECEIVED_PAYMENT_METHODS.indexOf(method), onSelect = { method = RECEIVED_PAYMENT_METHODS[it] })
        } else {
            if (product?.totalCount != null) {
                TasTextField(label = "남은 횟수", value = remaining, onValueChange = { remaining = it.filter(Char::isDigit).take(4); error = null }, placeholder = "남은 횟수", keyboardOptions = number)
            }
            // 기간권(횟수 없음)은 만료일이 곧 끝이라 비울 수 없다 — 서버도 거부한다
            ExpiryField(if (periodOnly) "만료일" else "만료일(비우면 무기한)", expiresAt, clearable = !periodOnly) { expiresAt = it; error = null }
        }
        error?.let { FieldError(it, scrollKey = errorKey) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            ActionButton(if (mode == IssueMode.Sale) "판매 발급" else "등록", tone = ActionTone.Primary, enabled = !busy, onClick = {
                error = membershipIssueError(customerId, product, mode, price, remaining, expiresAt)
                if (error != null) { errorKey++; return@ActionButton }
                val body = buildJsonObject {
                    put("customerId", customerId)
                    put("productId", productId)
                    if (mode == IssueMode.Sale) {
                        put("mode", "sale"); put("salePrice", price.toIntOrNull() ?: 0); put("paymentMethod", method)
                    } else {
                        put("mode", "carryover")
                        if (product?.totalCount != null) put("remainingCount", remaining.toIntOrNull())
                        put("expiresAt", expiresAt.ifBlank { null })
                    }
                }.toString()
                onIssue(body, mode == IssueMode.Sale, { error = it; errorKey++ }) {
                    query = ""; customerId = 0; productId = ""; price = ""; remaining = ""; expiresAt = ""; error = null
                }
            })
        }
    }
}

/** 웹 StyledModeOption — 라디오 + 이름 + 옅은 설명. 줄 전체를 누른다. */
@Composable
internal fun ModeOption(selected: Boolean, title: String, hint: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = TasColors.BrandFill))
        FlowRow(Modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = TasColors.Black, fontSize = TasSizes.MediumFont)
            Text(hint, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont)
        }
    }
}

/** 웹 `<input type="date" min=오늘>` — 누르면 시스템 날짜 선택(오늘부터). [clearable] 이면 '지우기'로 무기한. */
@Composable
internal fun ExpiryField(label: String, value: String, clearable: Boolean, onChange: (String) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) {
        val start = runCatching { LocalDate.parse(value) }.getOrNull() ?: LocalDate.now()
        SystemDialogEffect(onDismissed = { picking = false }) {
            DatePickerDialog(it, { _, y, m, d -> onChange(LocalDate.of(y, m + 1, d).toString()) }, start.year, start.monthValue - 1, start.dayOfMonth).apply {
                datePicker.minDate = System.currentTimeMillis() - 1000
            }
        }
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TasSelect(label = label, valueText = value.ifBlank { "날짜 선택" }, onClick = { picking = true }, modifier = Modifier.weight(1f))
        if (clearable && value.isNotBlank()) ActionButton("지우기", onClick = { onChange("") })
    }
}

/** 발급 내역 — 고객 · 회원권 이름, 남은 횟수·만료·상태·판매. 사용·복원·취소(웹 조건). 20개씩 더 보기. */
@Composable
private fun IssuedList(
    memberships: List<CustomerMembership>,
    loading: Boolean,
    busy: Boolean,
    customerName: (Int) -> String,
    onUse: (CustomerMembership, restore: Boolean) -> Unit,
    onCancel: (CustomerMembership) -> Unit,
) {
    var visible by rememberSaveable { mutableIntStateOf(ISSUED_PAGE_SIZE) }
    if (loading || memberships.isEmpty()) {
        EmptyText(40)
        return
    }
    memberships.take(visible).forEach { m ->
        ItemRow(title = "${customerName(m.customerId)} · ${m.name}", meta = describeIssuedMembership(m)) {
            if (canUseMembership(m)) ActionButton("사용", enabled = !busy, onClick = { onUse(m, false) })
            if (canRestoreMembership(m)) ActionButton("복원", enabled = !busy, onClick = { onUse(m, true) })
            if (canCancelMembership(m)) ActionButton("취소", tone = ActionTone.DangerSoft, enabled = !busy, onClick = { onCancel(m) })
        }
    }
    if (memberships.size > visible) {
        Row { SmallButton("더 보기 ($visible/${memberships.size})") { visible += ISSUED_PAGE_SIZE } }
    }
}

/** 웹 StyledItem — 카드 한 줄: 이름(굵게) · 설명(작게 회색), 오른쪽 버튼(좁으면 아래로). */
@Composable
internal fun ItemRow(title: String, meta: String, actions: @Composable () -> Unit) {
    SurfaceCard(PaddingValues(horizontal = 14.dp, vertical = 12.dp), gap = 8) {
        Text(title, color = TasColors.Black, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.SemiBold)
        Text(meta, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            actions()
        }
    }
}
