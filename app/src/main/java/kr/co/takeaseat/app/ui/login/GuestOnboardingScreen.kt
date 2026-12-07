package kr.co.takeaseat.app.ui.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.serialization.Serializable
import kr.co.takeaseat.app.R
import kr.co.takeaseat.app.data.GuestStore
import kr.co.takeaseat.app.domain.Assignee
import kr.co.takeaseat.app.domain.SHOP_INDUSTRIES
import kr.co.takeaseat.app.domain.ServiceItem
import kr.co.takeaseat.app.domain.addOnboardingAssignee
import kr.co.takeaseat.app.domain.addOnboardingService
import kr.co.takeaseat.app.domain.assigneeColor
import kr.co.takeaseat.app.domain.buildServiceColorMap
import kr.co.takeaseat.app.domain.formatDuration
import kr.co.takeaseat.app.domain.formatPrice
import kr.co.takeaseat.app.domain.onboardingCategoryColors
import kr.co.takeaseat.app.domain.onboardingDefaultAssignees
import kr.co.takeaseat.app.domain.onboardingServices
import kr.co.takeaseat.app.domain.onboardingStep1Error
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.FieldError
import kr.co.takeaseat.app.ui.components.ServiceChipList
import kr.co.takeaseat.app.ui.components.TasSelect
import kr.co.takeaseat.app.ui.components.TasTextField
import kr.co.takeaseat.app.ui.components.hexColor
import kr.co.takeaseat.app.ui.settings.AddServiceButton
import kr.co.takeaseat.app.ui.settings.ConfirmSheet
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/** 웹 STEP_LABELS — 4(네이버 예약 안내)는 게스트에 없다. */
private val STEP_LABELS = mapOf(0 to "매장 초기 설정", 1 to "매장 정보", 2 to "서비스 설정", 3 to "담당자 등록", 5 to "설정 완료")

/** 회전·프로세스 종료에도 고르던 것이 남게 한 덩어리로 저장한다. */
@Serializable
private data class OnboardingDraft(
    val step: Int = 0,
    val name: String = "",
    val types: List<String> = emptyList(),
    val services: List<ServiceItem> = emptyList(),
    val assignees: List<Assignee> = onboardingDefaultAssignees(),
)

private val DraftSaver = Saver<OnboardingDraft, String>(
    save = { GuestStore.json.encodeToString(OnboardingDraft.serializer(), it) },
    restore = { GuestStore.json.decodeFromString(OnboardingDraft.serializer(), it) },
)

/**
 * 게스트 온보딩 — 웹 `/onboarding/guest`. 0 안내 → 1 매장 정보 → 2 서비스(고른 업종에 추천이 있을 때) → 3 담당자 → 5 완료.
 * [onComplete] 는 (이름, 업종, 서비스, 담당자), [onSkip] 은 '건너뛰기'(기본 설정 없이 시작).
 * shortcut: 담당자 색은 웹의 색 고르기 대신 번호별 기본색만 쓴다. 색은 담당자 관리에서 바꾼다.
 */
@Composable
fun GuestOnboardingScreen(
    onComplete: (name: String, types: List<String>, services: List<ServiceItem>, assignees: List<Assignee>) -> Unit,
    onSkip: () -> Unit,
) {
    var draft by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf(OnboardingDraft()) }
    var skipping by rememberSaveable { mutableStateOf(false) }
    val real = draft.types.filter { it != "etc" }
    val skipServiceStep = real.isEmpty()
    fun go(step: Int) { draft = draft.copy(step = step) }
    val prev = when (draft.step) { 5 -> 3; 3 -> if (skipServiceStep) 1 else 2; 2 -> 1; else -> 0 }
    BackHandler(enabled = draft.step > 0) { go(prev) }
    val scroll = rememberScrollState()
    var shownStep by rememberSaveable { mutableStateOf(draft.step) }
    // 단계가 바뀌면 단계 이름부터 보이게 — 회전으로 다시 그릴 때는 보던 자리 그대로
    LaunchedEffect(draft.step) { if (shownStep != draft.step) { shownStep = draft.step; scroll.scrollTo(0) } }

    Box(
        Modifier.fillMaxSize().background(TasColors.Surface).statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(scroll),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // 웹 StyledCardHeader — 로고 · 단계 점 · 단계 이름
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(painterResource(R.drawable.ic_logo), contentDescription = "TAS", colorFilter = ColorFilter.tint(TasColors.Brand), modifier = Modifier.size(56.dp))
                if (draft.step != 0) StepDots(listOf(1, 2, 3, 5).filter { it != 2 || !skipServiceStep }, draft.step)
                Text(STEP_LABELS.getValue(draft.step), color = TasColors.Black, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            }
            when (draft.step) {
                0 -> IntroStep(onSkip = { skipping = true }, onStart = { go(1) })
                1 -> InfoStep(draft.name, draft.types, onName = { draft = draft.copy(name = it) },
                    onToggle = { t -> draft = draft.copy(types = if (t in draft.types) draft.types - t else draft.types + t) },
                    onBack = { go(0) },
                    onSkip = { draft = draft.copy(services = emptyList(), step = 3) },
                    onNext = {
                        // 웹 handleStep1Next — 업종을 고를 때마다 추천 서비스로 다시 채운다
                        draft = if (skipServiceStep) draft.copy(services = emptyList(), step = 3) else draft.copy(services = onboardingServices(real), step = 2)
                    })
                2 -> ServicesStep(draft.services, onboardingCategoryColors(real), onChange = { draft = draft.copy(services = it) },
                    onBack = { go(prev) }, onSkip = { draft = draft.copy(services = emptyList(), step = 3) }, onNext = { go(3) })
                3 -> AssigneesStep(draft.assignees, onChange = { draft = draft.copy(assignees = it) }, onBack = { go(prev) }, onNext = { go(5) })
                else -> CompleteStep(draft, real, onBack = { go(prev) }) { onComplete(draft.name, draft.types, draft.services, draft.assignees) }
            }
        }
    }
    if (skipping) ConfirmSheet(
        title = "설정을 건너뛸까요?",
        message = "기본 설정 없이 바로 시작합니다. 서비스·담당자는 나중에 설정에서 추가할 수 있어요.",
        confirm = "건너뛰고 시작",
        tone = ActionTone.Primary,
        onDismiss = { skipping = false },
    ) { skipping = false; onSkip() }
}

/** 웹 StyledStepDot — 지금 단계는 길쭉한 보라, 지난 단계는 옅은 보라, 남은 단계는 회색. */
@Composable
private fun StepDots(steps: List<Int>, current: Int) {
    val index = steps.indexOf(current)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.clearAndSetSemantics { contentDescription = "${steps.size}단계 중 ${index + 1}단계" }) {
        steps.forEachIndexed { i, _ ->
            Box(Modifier.size(width = if (i == index) 20.dp else 8.dp, height = 8.dp).background(
                when { i == index -> TasColors.Brand; i < index -> TasColors.BrandBorder; else -> TasColors.LightGray }, CircleShape))
        }
    }
}

/** 웹 StyledNavRow — 이전(왼쪽 끝, 테두리) · 건너뛰기(글자만) · 다음(채운 주 버튼). [centered] 는 완료 단계. */
@Composable
private fun NavRow(onBack: (() -> Unit)?, onSkip: (() -> Unit)?, next: String, onNext: () -> Unit, nextEnabled: Boolean = true, centered: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (centered) Alignment.CenterHorizontally else Alignment.End),
    ) {
        onBack?.let { ActionButton("← 이전", onClick = it, modifier = Modifier.heightIn(min = 48.dp)) }
        if (onBack != null && !centered) Spacer(Modifier.weight(1f))
        onSkip?.let {
            Text("건너뛰기", color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont,
                modifier = Modifier.heightIn(min = 48.dp).wrapContentHeight().clickable(role = Role.Button, onClick = it).padding(horizontal = 12.dp))
        }
        ActionButton(next, onClick = onNext, tone = ActionTone.Primary, enabled = nextEnabled, modifier = Modifier.heightIn(min = 48.dp))
    }
}

/** 웹 StyledSectionNote — 강조 한 줄 + 설명. */
@Composable
private fun SectionNote(highlight: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(highlight, color = TasColors.Brand, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.SemiBold)
        Text(text, color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont)
    }
}

@Composable
private fun ColumnScope.IntroStep(onSkip: () -> Unit, onStart: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("⚡ 30초 설정으로 바로 시작", color = TasColors.Brand, fontSize = TasSizes.Font, fontWeight = FontWeight.SemiBold)
        Text("업종별 서비스와 가격을 자동 추천해드립니다.", color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont, textAlign = TextAlign.Center)
    }
    // 웹 GuestNotice — 브라우저 → 이 기기
    Column(
        Modifier.fillMaxWidth().background(TasColors.BrandBg, RoundedCornerShape(10.dp)).border(1.dp, TasColors.BrandBorder, RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("📌 게스트 로그인 안내", color = TasColors.Black, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.Bold)
        listOf("💾 데이터는 이 기기에만 저장됩니다.", "🗑️ 앱 데이터 삭제 시 초기화됩니다.", "🚫 다른 기기에서 데이터를 불러올 수 없습니다.", "⚠️ 데이터 복구 및 백업이 불가합니다.")
            .forEach { Text(it, color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, lineHeight = 18.sp) }
        Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(TasColors.BrandBorder))
        Text("🔗 SNS 로그인 시 모든 기기에서 데이터를 연동할 수 있습니다.", color = TasColors.Brand, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
    }
    NavRow(onBack = null, onSkip = onSkip, next = "설정 시작", onNext = onStart)
}

@Composable
private fun InfoStep(name: String, types: List<String>, onName: (String) -> Unit, onToggle: (String) -> Unit, onBack: () -> Unit, onSkip: () -> Unit, onNext: () -> Unit) {
    var nameError by rememberSaveable { mutableStateOf<String?>(null) }
    var typeError by rememberSaveable { mutableStateOf<String?>(null) }
    TasTextField(label = "샵 이름", value = name, onValueChange = { onName(it); nameError = null; typeError = null }, placeholder = "예) 우리 매장", error = nameError)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("업종 (복수 선택 가능)", color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.SemiBold)
        // 웹 StyledTypeGrid — 480 이하 두 칸
        SHOP_INDUSTRIES.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { item ->
                    val selected = item.value in types
                    Column(
                        Modifier.weight(1f)
                            .background(if (selected) TasColors.InfoBg else TasColors.Surface, RoundedCornerShape(12.dp))
                            .border(2.dp, if (selected) TasColors.Blue else TasColors.LightGray, RoundedCornerShape(12.dp))
                            .toggleable(selected, role = Role.Checkbox) { onToggle(item.value); typeError = null }
                            .padding(horizontal = 8.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(item.emoji, fontSize = 24.sp, modifier = Modifier.clearAndSetSemantics {})
                        Text(item.label, color = TasColors.Black, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
                        Text(item.desc, color = TasColors.DarkGray2, fontSize = TasSizes.XSmallFont, textAlign = TextAlign.Center, lineHeight = 14.sp)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    typeError?.let { FieldError(it) }
    NavRow(onBack = onBack, onSkip = { nameError = null; typeError = null; onSkip() }, next = "다음", onNext = {
        when (val e = onboardingStep1Error(name, types)) {
            null -> onNext()
            "샵 이름을 입력해 주세요." -> nameError = e
            else -> typeError = e
        }
    })
}

@Composable
private fun ServicesStep(services: List<ServiceItem>, categoryColors: Map<String, String>, onChange: (List<ServiceItem>) -> Unit, onBack: () -> Unit, onSkip: () -> Unit, onNext: () -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf("") }
    var newCategory by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var duration by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val grouped = services.groupBy { it.category }
    val colorMap = remember(services, categoryColors) { buildServiceColorMap(services, categoryColors) }
    SectionNote("서비스 변경, 추가는 초기 매장 설정 완료 이후 언제든 가능합니다.", "업종별 기본 서비스 목록입니다.")
    if (grouped.isEmpty()) Text("서비스가 없습니다. 아래에서 추가해 주세요.", color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp))
    grouped.forEach { (cat, items) ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(cat, color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.Bold)
            items.forEach { item ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ServiceChipList(item.name, colorMap)
                        val meta = listOfNotNull(formatDuration(item.durationMinutes).ifEmpty { null }, item.price.takeIf { it > 0 }?.let(::formatPrice)).joinToString(" · ")
                        if (meta.isNotEmpty()) Text(meta, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont)
                    }
                    Box(
                        Modifier.size(48.dp).clickable(role = Role.Button) { removing = item.name }
                            .semantics { contentDescription = "${item.name} 삭제" },
                        contentAlignment = Alignment.Center,
                    ) { Text("×", color = TasColors.DarkGray2, fontSize = 18.sp) }
                }
            }
        }
    }
    if (adding) {
        val categories = grouped.keys.toList()
        val isNew = category !in categories
        Column(Modifier.fillMaxWidth().background(TasColors.Black10, RoundedCornerShape(10.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TasSelect(label = "카테고리", options = categories + "+ 새 카테고리", selectedIndex = if (isNew) categories.size else categories.indexOf(category),
                onSelect = { category = categories.getOrElse(it) { "" }; newCategory = ""; error = null })
            if (isNew) TasTextField(label = "새 카테고리명", value = newCategory, onValueChange = { newCategory = it; error = null }, placeholder = "카테고리명")
            TasTextField(label = "서비스명", value = name, onValueChange = { name = it; error = null }, placeholder = "서비스명 *")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TasTextField(label = "소요(분)", value = duration, onValueChange = { duration = it.filter(Char::isDigit) }, placeholder = "소요(분)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                TasTextField(label = "가격(원)", value = price, onValueChange = { price = it.filter(Char::isDigit) }, placeholder = "가격(원)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            }
            error?.let { FieldError(it) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                ActionButton("취소", onClick = { adding = false; error = null }, modifier = Modifier.heightIn(min = 48.dp))
                ActionButton("추가", tone = ActionTone.Primary, modifier = Modifier.heightIn(min = 48.dp), onClick = {
                    val (next, e) = addOnboardingService(services, if (isNew) newCategory else category, isNew, name, duration, price)
                    if (e != null) error = e else { onChange(next); adding = false }
                })
            }
        }
    } else {
        AddServiceButton("+ 서비스 추가", Modifier.heightIn(min = 48.dp)) {
            adding = true; category = grouped.keys.firstOrNull().orEmpty(); newCategory = ""; name = ""; duration = ""; price = ""; error = null
        }
    }
    NavRow(onBack = onBack, onSkip = onSkip, next = "적용", onNext = onNext)
    removing?.let { target ->
        ConfirmSheet(title = "서비스를 뺄까요?", message = "\"$target\" 서비스를 목록에서 뺍니다.", confirm = "빼기", onDismiss = { removing = null }) {
            onChange(services.filter { it.name != target }); removing = null
        }
    }
}

@Composable
private fun AssigneesStep(assignees: List<Assignee>, onChange: (List<Assignee>) -> Unit, onBack: () -> Unit, onNext: () -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf<Int?>(null) }
    var editName by rememberSaveable { mutableStateOf("") } // '완료'를 눌러 검사를 통과해야 목록에 들어간다 — 단계를 떠나면 버린다
    var removing by rememberSaveable { mutableStateOf<Int?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    // 고치던 이름을 '완료'와 같은 검사로 확정 — 통과하면 true. 다음·건너뛰기·이전·뒤로·다른 줄 수정 전에 부른다(말없이 버리지 않게)
    fun commitEdit(): Boolean {
        val id = editingId ?: return true
        val n = editName.trim()
        error = when {
            n.isEmpty() -> "담당자 이름을 입력해 주세요."
            assignees.any { it.id != id && it.name == n } -> "\"$n\" 담당자는 이미 있습니다."
            else -> null
        }
        if (error != null) return false
        onChange(assignees.map { if (it.id == id) it.copy(name = n) else it })
        editingId = null
        return true
    }
    BackHandler(enabled = editingId != null) { commitEdit() }
    SectionNote("담당자 변경, 추가는 초기 매장 설정 완료 이후 언제든 가능합니다.", "담당자를 등록하세요.")
    assignees.forEach { a ->
        val color = assigneeColor(a)
        Row(
            Modifier.fillMaxWidth().background(TasColors.Surface, RoundedCornerShape(10.dp))
                .border(1.dp, if (editingId == a.id) hexColor(color) else TasColors.LightGray, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(12.dp).background(hexColor(color), CircleShape))
            if (editingId == a.id) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() } // 웹 autoFocus
                TasTextField(label = "담당자명", value = editName, onValueChange = { editName = it; error = null },
                    placeholder = "담당자명", showLabel = false, error = error, modifier = Modifier.weight(1f).focusRequester(focus))
                if (assignees.size > 1) ActionButton("삭제", tone = ActionTone.DangerSoft, modifier = Modifier.heightIn(min = 48.dp), onClick = { removing = a.id })
                ActionButton("완료", tone = ActionTone.Primary, modifier = Modifier.heightIn(min = 48.dp), onClick = { commitEdit() })
            } else {
                Text(a.name, color = TasColors.Black, fontSize = TasSizes.Font, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                ActionButton("수정", modifier = Modifier.heightIn(min = 48.dp), onClick = { if (commitEdit()) { editingId = a.id; editName = a.name; adding = false; error = null } })
            }
        }
    }
    if (!adding && editingId == null) error?.let { FieldError(it) }
    if (adding) {
        Column(Modifier.fillMaxWidth().background(TasColors.Black10, RoundedCornerShape(10.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() } // 웹 autoFocus
            TasTextField(label = "담당자명", value = newName, onValueChange = { newName = it; error = null }, placeholder = "담당자명 *", showLabel = false,
                modifier = Modifier.focusRequester(focus))
            error?.let { FieldError(it) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                ActionButton("취소", onClick = { adding = false; newName = ""; error = null }, modifier = Modifier.heightIn(min = 48.dp))
                ActionButton("추가", tone = ActionTone.Primary, modifier = Modifier.heightIn(min = 48.dp), onClick = {
                    val (next, e) = addOnboardingAssignee(assignees, newName)
                    if (e != null) error = e else { onChange(next); adding = false; newName = "" }
                })
            }
        }
    } else if (editingId == null) {
        AddServiceButton("+ 담당자 추가", Modifier.heightIn(min = 48.dp)) { adding = true; error = null }
    }
    NavRow(onBack = { if (commitEdit()) onBack() }, onSkip = { if (commitEdit()) onNext() }, next = "다음", onNext = { if (commitEdit()) onNext() })
    removing?.let { id ->
        ConfirmSheet(title = "담당자를 뺄까요?", message = "\"${assignees.firstOrNull { it.id == id }?.name.orEmpty()}\" 담당자를 목록에서 뺍니다.", confirm = "빼기",
            onDismiss = { removing = null }) {
            onChange(assignees.filter { it.id != id }); removing = null; editingId = null; error = null
        }
    }
}

@Composable
private fun CompleteStep(draft: OnboardingDraft, real: List<String>, onBack: () -> Unit, onStart: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(56.dp).background(TasColors.BrandBg, CircleShape), contentAlignment = Alignment.Center) {
            Text("✓", color = TasColors.Brand, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clearAndSetSemantics {})
        }
        Text("매장 설정이 완료되었습니다.", color = TasColors.Black, fontSize = TasSizes.LargeFont, fontWeight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().background(TasColors.Black10, RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val rows = listOfNotNull(
                draft.name.trim().takeIf { it.isNotEmpty() }?.let { "매장명" to it },
                real.takeIf { it.isNotEmpty() }?.let { t -> "업종" to t.mapNotNull { v -> SHOP_INDUSTRIES.firstOrNull { it.value == v }?.label }.joinToString(", ") },
                "서비스" to "${draft.services.size}개",
                "담당자" to "${draft.assignees.size}명",
            )
            rows.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(label, color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont, modifier = Modifier.widthIn(min = 52.dp))
                    Text(value, color = TasColors.Black, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                }
            }
        }
    }
    NavRow(onBack = onBack, onSkip = null, next = "시작하기", onNext = onStart, centered = true)
}
