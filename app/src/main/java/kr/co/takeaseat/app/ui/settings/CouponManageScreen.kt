package kr.co.takeaseat.app.ui.settings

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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.Serializable
import kr.co.takeaseat.app.data.GuestStore
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.CouponProduct
import kr.co.takeaseat.app.domain.CouponsResponse
import kr.co.takeaseat.app.domain.CustomerCoupon
import kr.co.takeaseat.app.domain.couponDisplayStatus
import kr.co.takeaseat.app.domain.couponDraftError
import kr.co.takeaseat.app.domain.couponProductSpecs
import kr.co.takeaseat.app.domain.couponStatusLabel
import kr.co.takeaseat.app.domain.describeCouponDiscount
import kr.co.takeaseat.app.domain.expiryText
import kr.co.takeaseat.app.domain.isSelectableCustomer
import kr.co.takeaseat.app.domain.sortCustomersByName
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.CustomerAutocomplete
import kr.co.takeaseat.app.ui.components.FieldError
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.components.PageHero
import kr.co.takeaseat.app.ui.components.ScreenHeader
import kr.co.takeaseat.app.ui.components.TasSelect
import kr.co.takeaseat.app.ui.components.TasTextField
import kr.co.takeaseat.app.ui.components.ToastType
import kr.co.takeaseat.app.ui.components.readableWidth
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

private const val ISSUED_PAGE_SIZE = 20

/**
 * 웹 `/settings/coupon`(CouponManageSection) — 상품 탭(추가·수정·삭제, 상품 카드 항목) · 발급 탭(발급 + 발급 내역 사용·되돌리기·취소).
 * 계정 매장 전용. 바꾼 뒤엔 웹처럼 다시 받는다.
 */
@Composable
fun CouponManageScreen(store: ServerStore, modifier: Modifier = Modifier) {
    val snapshot by store.snapshot.collectAsState()
    val toast = LocalToast.current
    var issueTab by rememberSaveable { mutableStateOf(false) }
    val section = rememberServerSection(store, "api/coupons", CouponsResponse.serializer(), "쿠폰 정보를 불러오지 못했습니다.", toast, CouponsResponse())
    fun failToast(msg: String): (String) -> Unit = { toast.show(msg, ToastType.Error) }
    val products = section.data.products.filter { it.status == "active" }
    // 탭을 바꿔도 다른 탭의 폼·고르던 값이 남게(웹은 화면 단위 상태)
    val tabState = rememberSaveableStateHolder()

    Column(modifier.fillMaxSize()) {
        ScreenHeader("쿠폰 관리")
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).readableWidth()) {
            PageHero("COUPON", "정액·정률 할인 쿠폰을 등록하고 고객에게 발급·사용 처리합니다. 결제 자동 차감은 추후 지원됩니다.",
                PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 18.dp))
            Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TabChip("상품", !issueTab) { issueTab = false }
                    TabChip("발급", issueTab) { issueTab = true }
                }
                if (!issueTab) tabState.SaveableStateProvider("products") {
                    CouponProductsTab(
                        products = products,
                        loading = section.loading,
                        busy = section.busy,
                        onSave = { editingId, draft, done ->
                            val body = buildJsonObject {
                                editingId?.let { put("id", it) }
                                put("name", draft.name.trim())
                                put("discountType", draft.type)
                                put("discountValue", draft.value.toInt())
                                put("maxDiscount", if (draft.type == "rate") draft.max.toIntOrNull() else null)
                                put("minOrderAmount", draft.min.toIntOrNull())
                                put("validDays", draft.days.toIntOrNull())
                                put("oncePerCustomer", draft.once)
                            }.toString()
                            section.send("api/coupons", if (editingId != null) "PUT" else "POST", body, onError = failToast("저장에 실패했습니다.")) {
                                toast.show(if (editingId != null) "쿠폰이 수정되었습니다." else "쿠폰이 추가되었습니다.")
                                done()
                            }
                        },
                        onDelete = { p ->
                            section.send("api/coupons", "DELETE", buildJsonObject { put("id", p.id) }.toString(), onError = failToast("삭제에 실패했습니다.")) { out ->
                                toast.show(if (out.contains("\"archived\":true")) "발급 이력이 있어 보관 처리했습니다." else "쿠폰이 삭제되었습니다.", ToastType.Info)
                            }
                        },
                    )
                } else tabState.SaveableStateProvider("issue") {
                    val customers = remember(snapshot.customers) { sortCustomersByName(snapshot.customers.filter(::isSelectableCustomer)) }
                    val names = remember(snapshot.customers) { snapshot.customers.associate { it.id to it.name } }
                    CouponIssueCard(customers, products, loading = section.loading, busy = section.busy) { customerId, productId, onError, done ->
                        val body = buildJsonObject { put("customerId", customerId); put("productId", productId) }.toString()
                        // 고객당 1장·보관 상품 등 서버가 거절 사유를 준다 — 그대로 보여준다(웹)
                        section.send("api/coupon-issue", "POST", body, fallback = "발급에 실패했습니다.", onError = onError) {
                            toast.show("쿠폰을 발급했습니다.")
                            done()
                        }
                    }
                    IssuedCoupons(
                        coupons = section.data.coupons,
                        loading = section.loading,
                        busy = section.busy,
                        customerName = { names[it] ?: "#$it" },
                        onUse = { c, restore ->
                            val body = buildJsonObject { put("couponId", c.id); put("action", if (restore) "restore" else "use") }.toString()
                            section.send("api/coupon-use", "POST", body) { toast.show(if (restore) "쿠폰 사용을 되돌렸습니다." else "쿠폰을 사용 처리했습니다.") }
                        },
                        onCancel = { c ->
                            section.send("api/coupon-issue", "DELETE", buildJsonObject { put("id", c.id) }.toString(), onError = failToast("취소에 실패했습니다.")) {
                                toast.show("쿠폰 발급을 취소했습니다.", ToastType.Info)
                            }
                        },
                    )
                }
            }
        }
    }
}

/** 쿠폰 상품 폼 값 — 글자 그대로(빈 칸 = 무제한·제한없음·무기한). 회전해도 남게 글자로 저장한다. */
@Serializable
private data class CouponDraft(
    val name: String = "", val type: String = "amount", val value: String = "", val max: String = "", val min: String = "", val days: String = "",
    val once: Boolean = false,
)

private val couponDraftSaver = Saver<CouponDraft, String>(
    save = { GuestStore.json.encodeToString(CouponDraft.serializer(), it) },
    restore = { GuestStore.json.decodeFromString(CouponDraft.serializer(), it) },
)

private fun CouponProduct.toDraft() = CouponDraft(
    name, discountType, discountValue.toString(), maxDiscount?.toString().orEmpty(), minOrderAmount?.toString().orEmpty(),
    validDays?.toString().orEmpty(), oncePerCustomer,
)

/** 상품 탭 — '쿠폰 추가'(늘 보임, 수정 중에 누르면 빈 추가 폼으로) · 추가 폼은 위, 수정 폼은 그 상품 자리(웹). */
@Composable
private fun CouponProductsTab(
    products: List<CouponProduct>,
    loading: Boolean,
    busy: Boolean,
    onSave: (editingId: String?, CouponDraft, done: () -> Unit) -> Unit,
    onDelete: (CouponProduct) -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by rememberSaveable(stateSaver = couponDraftSaver) { mutableStateOf(CouponDraft()) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var errorKey by remember { mutableIntStateOf(0) }
    fun close() { adding = false; editingId = null; error = null }
    val form = @Composable {
        CouponForm(editingId != null, draft, error, errorKey, busy, onChange = { draft = it; error = null }, onCancel = ::close) {
            error = couponDraftError(draft.name, draft.type, draft.value)
            if (error != null) errorKey++ else onSave(editingId, draft) { close() }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        SmallButton("쿠폰 추가") { adding = true; editingId = null; draft = CouponDraft(); error = null }
    }
    if (adding) form()
    if (loading || products.isEmpty()) {
        EmptyText(40)
        return
    }
    products.forEach { p ->
        if (editingId == p.id) {
            form()
        } else {
            SurfaceCard(PaddingValues(horizontal = 14.dp, vertical = 12.dp), gap = 8) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(p.name, color = TasColors.Black, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (editingId == null && !adding) {
                        SmallButton("수정") { editingId = p.id; draft = p.toDraft(); error = null }
                        ActionButton("삭제", tone = ActionTone.DangerSoft, enabled = !busy, onClick = { onDelete(p) })
                    }
                }
                couponProductSpecs(p).forEach { (label, value) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(label, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, modifier = Modifier.weight(0.4f))
                        Text(value, color = TasColors.Black, fontSize = TasSizes.SmallFont, modifier = Modifier.weight(0.6f))
                    }
                }
            }
        }
    }
}

/** 웹 couponForm — 머리에 취소·저장, 중복 발권 · 할인 방식 · 이름 · 할인값 · (정률) 최대 할인액 · 최소 결제금액 · 유효기간. */
@Composable
private fun CouponForm(editing: Boolean, draft: CouponDraft, error: String?, errorKey: Int, busy: Boolean, onChange: (CouponDraft) -> Unit, onCancel: () -> Unit, onSave: () -> Unit) {
    val number = KeyboardOptions(keyboardType = KeyboardType.Number)
    val digits = { v: String -> v.filter { it.isDigit() }.take(9) }
    SurfaceCard(PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (editing) "쿠폰 수정" else "쿠폰 추가", color = TasColors.DarkGray, fontSize = TasSizes.LargeFont, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).semantics { heading() })
            ActionButton("취소", onClick = onCancel)
            ActionButton("저장", tone = ActionTone.Primary, enabled = !busy, onClick = onSave)
        }
        Text("중복 발권", color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp).toggleable(draft.once, role = Role.Checkbox) { onChange(draft.copy(once = it)) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Checkbox(checked = draft.once, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = TasColors.BrandFill), modifier = Modifier.size(20.dp))
            Text("고객당 1장 (미사용 보유 시 재발급 불가)", color = TasColors.Black, fontSize = TasSizes.MediumFont)
        }
        Column(Modifier.selectableGroup()) {
            Text("할인 방식", color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
            Row {
                Column(Modifier.weight(1f)) { ModeOption(draft.type == "amount", "정액(원)", "") { onChange(draft.copy(type = "amount")) } }
                Column(Modifier.weight(1f)) { ModeOption(draft.type == "rate", "정률(%)", "") { onChange(draft.copy(type = "rate")) } }
            }
        }
        TasTextField(label = "이름", value = draft.name, onValueChange = { onChange(draft.copy(name = it)) }, placeholder = "예: 신규고객 5천원 할인")
        val amount = draft.type == "amount"
        TasTextField(label = if (amount) "할인액(원)" else "할인율(%)", value = draft.value, onValueChange = { onChange(draft.copy(value = digits(it))) },
            placeholder = if (amount) "5000" else "10", keyboardOptions = number)
        if (!amount) {
            TasTextField(label = "최대 할인액(원, 비우면 무제한)", value = draft.max, onValueChange = { onChange(draft.copy(max = digits(it))) }, placeholder = "무제한", keyboardOptions = number)
        }
        TasTextField(label = "최소 결제금액(원, 비우면 제한없음)", value = draft.min, onValueChange = { onChange(draft.copy(min = digits(it))) }, placeholder = "제한없음", keyboardOptions = number)
        TasTextField(label = "유효기간(일, 비우면 무기한)", value = draft.days, onValueChange = { onChange(draft.copy(days = digits(it))) }, placeholder = "무기한", keyboardOptions = number)
        error?.let { FieldError(it, scrollKey = errorKey) }
    }
}

/** 발급 카드 — 고객 · 쿠폰 고르기 → 발급. 서버 거절 사유는 칸 아래에. */
@Composable
private fun CouponIssueCard(
    customers: List<Customer>,
    products: List<CouponProduct>,
    loading: Boolean,
    busy: Boolean,
    onIssue: (customerId: Int, productId: String, onError: (String) -> Unit, done: () -> Unit) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var customerId by rememberSaveable { mutableIntStateOf(0) }
    var suggesting by remember { mutableStateOf(false) }
    var productId by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var errorKey by remember { mutableIntStateOf(0) }
    SurfaceCard(PaddingValues(14.dp)) {
        Text("쿠폰 발급", color = TasColors.DarkGray, fontSize = TasSizes.LargeFont, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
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
            label = "쿠폰",
            options = products.map { "${it.name} (${describeCouponDiscount(it.discountType, it.discountValue, it.maxDiscount)})" },
            selectedIndex = products.indexOfFirst { it.id == productId },
            placeholder = "쿠폰 선택",
            onSelect = { productId = products[it].id; error = null },
        )
        if (!loading && products.isEmpty()) {
            Text("발급할 수 있는 쿠폰이 없습니다. 상품 탭에서 쿠폰을 먼저 추가해 주세요.", color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont)
        }
        error?.let { FieldError(it, scrollKey = errorKey) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            ActionButton("발급", tone = ActionTone.Primary, enabled = !busy, onClick = {
                error = when {
                    customerId == 0 -> "고객을 선택해 주세요."
                    productId.isEmpty() -> "쿠폰을 선택해 주세요."
                    else -> null
                }
                if (error != null) { errorKey++; return@ActionButton }
                onIssue(customerId, productId, { error = it; errorKey++ }) { query = ""; customerId = 0; productId = ""; error = null }
            })
        }
    }
}

/** 발급 내역 — 고객 · 쿠폰, 할인·만료·상태. 미사용이면 사용·취소, 사용이면 되돌리기. 20개씩 더 보기. */
@Composable
private fun IssuedCoupons(
    coupons: List<CustomerCoupon>,
    loading: Boolean,
    busy: Boolean,
    customerName: (Int) -> String,
    onUse: (CustomerCoupon, restore: Boolean) -> Unit,
    onCancel: (CustomerCoupon) -> Unit,
) {
    var visible by rememberSaveable { mutableIntStateOf(ISSUED_PAGE_SIZE) }
    if (loading || coupons.isEmpty()) {
        EmptyText(40)
        return
    }
    coupons.take(visible).forEach { c ->
        val status = couponDisplayStatus(c)
        ItemRow(
            title = "${customerName(c.customerId)} · ${c.name}",
            meta = "${describeCouponDiscount(c.discountType, c.discountValue, c.maxDiscount)} · ${expiryText(c.expiresAt)} · ${couponStatusLabel(status)}",
        ) {
            if (status == "active") ActionButton("사용", enabled = !busy, onClick = { onUse(c, false) })
            if (status == "used") ActionButton("되돌리기", enabled = !busy, onClick = { onUse(c, true) })
            if (status == "active") ActionButton("취소", tone = ActionTone.DangerSoft, enabled = !busy, onClick = { onCancel(c) })
        }
    }
    if (coupons.size > visible) {
        Row { SmallButton("더 보기 ($visible/${coupons.size})") { visible += ISSUED_PAGE_SIZE } }
    }
}
