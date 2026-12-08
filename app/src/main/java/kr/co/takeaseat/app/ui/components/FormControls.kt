package kr.co.takeaseat.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import android.app.Dialog
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.drawBehindThemed
import kr.co.takeaseat.app.ui.theme.TasShapes
import kr.co.takeaseat.app.ui.theme.TasSizes

// 웹 `StyledForm` 의 label > strong + input/select(formControlStyle, 36 높이) · `FieldError` inline · `StyledActionButton` 이식.

/**
 * 웹 formControlStyle — 흰 바탕, 1px #e3e3e3, 6 둥글게(36 높이), 아주 옅은 그림자. 초점이면 테두리 보라 + 바깥 3px 옅은 보라 링.
 * [compact] = 결제 줄 칸(웹 paymentEntryFieldStyles — 30 높이, 4 둥글게). [pill] = 헤더 알약(웹 StyledAssigneeFilter — 32 높이, 끝까지 둥글게).
 */
@Composable
private fun Modifier.formControl(focused: Boolean, compact: Boolean = false, pill: Boolean = false): Modifier {
    val shape = when { pill -> TasShapes.Chip; compact -> TasShapes.RadiusSm; else -> TasShapes.RadiusMd }
    val radius = when { pill -> 16.dp; compact -> 4.dp; else -> 6.dp }
    return this
        .drawBehindThemed { colors ->
            if (focused) {
                val ring = 3.dp.toPx()
                drawRoundRect(
                    colors.FocusRing,
                    topLeft = Offset(-ring, -ring),
                    size = Size(size.width + ring * 2, size.height + ring * 2),
                    cornerRadius = CornerRadius(radius.toPx() + ring),
                )
            }
        }
        .dropShadow(shape, Shadow(radius = 2.dp, color = TasColors.Scrim.copy(alpha = 0.04f), offset = DpOffset(0.dp, 1.dp)))
        .clip(shape)
        .background(TasColors.Surface)
        .border(1.dp, if (focused) TasColors.Brand else TasColors.LightGray, shape)
        // 최소 높이 — 큰 글자(시스템 글꼴 크기)에선 글자에 맞춰 늘어난다(고정이면 글자가 잘렸다)
        .heightIn(min = when { pill -> 32.dp; compact -> 30.dp; else -> 36.dp })
}

@Composable
private fun FieldLabel(text: String) {
    // 낭독은 입력 칸이 이름으로 읽는다 — 라벨 글자는 따로 읽지 않는다.
    Text(text, color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold, modifier = Modifier.clearAndSetSemantics {})
}

/** 웹 FieldError inline — 12, 빨강. 나타나면 낭독기가 읽고, 시트 밖(스크롤 아래)에 있으면 보이는 곳까지 스크롤한다. */
@Composable
fun FieldError(message: String, modifier: Modifier = Modifier, scrollKey: Any? = null) {
    val requester = remember { BringIntoViewRequester() }
    // scrollKey — 같은 오류로 다시 저장을 눌러도(문구가 같아도) 다시 보여 준다.
    LaunchedEffect(message, scrollKey) { requester.bringIntoView() }
    Text(
        message,
        color = TasColors.Danger,
        fontSize = TasSizes.SmallFont,
        lineHeight = (12 * 1.4).sp,
        modifier = modifier.bringIntoViewRequester(requester).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

private val LineBreaks = Regex("[\\r\\n]")

/** 한 줄 칸의 새 글자에서 줄바꿈을 뺀다. 줄바꿈 한 글자만 들어왔으면(엔터) 두 번째 값이 true. */
internal fun stripLineBreaks(old: String, new: String): Pair<String, Boolean> {
    if (!LineBreaks.containsMatchIn(new)) return new to false
    return new.replace(LineBreaks, "") to (new.length == old.length + 1)
}

private val NoDefaultKeyboardAction = object : KeyboardActionScope {
    override fun defaultKeyboardAction(imeAction: ImeAction) = Unit
}

/** 라벨 + 한 줄 입력. [suffix] 는 가격 칸의 '원'(입력 오른쪽 정렬). */
@Composable
fun TasTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: String? = null,
    errorKey: Any? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    suffix: String? = null,
    onFocusChange: (Boolean) -> Unit = {},
    showLabel: Boolean = true,
    compact: Boolean = false,
    enabled: Boolean = true,
) {
    val fontSize = if (compact) TasSizes.SmallFont else TasSizes.MediumFont
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val focusManager = LocalFocusManager.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicTextField(
            value = value,
            onValueChange = { v ->
                // 한 줄 칸인데 하드웨어 키보드 엔터·붙여넣기는 줄바꿈을 넣는다(IME 가 글자로 보냄) — 빼고, 엔터 한 번이면 칸의 키보드 동작(완료·다음·검색)으로
                val (text, enterPressed) = stripLineBreaks(value, v)
                if (text != v) {
                    onValueChange(text)
                    if (enterPressed) {
                        val action = when (keyboardOptions.imeAction) {
                            ImeAction.Next -> keyboardActions.onNext
                            ImeAction.Search -> keyboardActions.onSearch
                            ImeAction.Go -> keyboardActions.onGo
                            ImeAction.Send -> keyboardActions.onSend
                            else -> keyboardActions.onDone
                        }
                        if (action != null) action(NoDefaultKeyboardAction)
                        else if (keyboardOptions.imeAction == ImeAction.Next) focusManager.moveFocus(FocusDirection.Next)
                    }
                } else onValueChange(v)
            },
            singleLine = true,
            enabled = enabled,
            textStyle = TextStyle(
                // 웹 formControlStyle :disabled — 회색 바탕, 흐린 글자
                color = if (!enabled) TasColors.DarkGray2 else if (compact) TasColors.DarkGray else TasColors.Black,
                fontSize = fontSize,
                textAlign = if (suffix != null) TextAlign.End else TextAlign.Start,
            ),
            cursorBrush = SolidColor(TasColors.Brand),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().onFocusChanged { onFocusChange(it.isFocused) },
            decorationBox = { inner ->
                // 라벨·'원'까지 장식 상자 안에 둔다 — 입력 칸 낭독 노드 안에 들어가야 칸이 제 이름으로 읽힌다(바깥에 두면 따로 읽혔다).
                // 웹 <label> 처럼 라벨을 눌러도 입력 칸에 들어간다.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (showLabel) {
                        Text(label, color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            Modifier
                                .weight(1f)
                                .formControl(focused, compact)
                                .then(if (enabled) Modifier else Modifier.background(TasColors.Gray2))
                                .semantics {
                                    // 라벨을 숨기면(결제 줄) 칸 이름은 여기서 준다 — 웹 aria-label
                                    if (!showLabel) contentDescription = label
                                    if (error != null) error(error)
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = if (suffix != null) Alignment.CenterEnd else Alignment.CenterStart,
                        ) {
                            if (value.isEmpty() && placeholder.isNotEmpty()) {
                                Text(placeholder, color = TasColors.Placeholder, fontSize = fontSize, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            inner()
                        }
                        if (suffix != null) Text(suffix, color = TasColors.DarkGray, fontSize = TasSizes.MediumFont)
                    }
                }
            },
        )
        if (error != null) FieldError(error, scrollKey = errorKey)
    }
}

/**
 * 라벨 + 여러 줄 입력(웹 textarea + formControlStyle). [TasTextField] 와 같은 테두리·라벨·초점 링.
 * 값은 [TextFieldValue] — 커서 자리에 글을 넣는 화면(안내 문구 틀의 값 넣기)이 쓴다. [maxLength] 는 UTF-16 길이(웹 maxLength 와 같다).
 */
@Composable
fun TasTextArea(
    label: String,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    minLines: Int = 5,
    maxLength: Int? = null,
    showLabel: Boolean = true,
    placeholder: String = "",
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    BasicTextField(
        value = value,
        // 넘치면 방금 들어온 글(커서 앞)에서 넘는 만큼만 뺀다 — 웹 maxLength 처럼 있던 글 끝을 지우지 않는다. 이모지를 반으로 자르지 않게
        onValueChange = { v ->
            // 기준은 이전 글 길이와 한도 중 큰 쪽 — 저장값이 이모지로 한도를 넘어도(저장은 글자 단위) 커서 이동·지우기는 그대로 둔다
            val over = if (maxLength == null) 0 else v.text.length - maxOf(maxLength, value.text.length)
            if (over <= 0) {
                onValueChange(v)
            } else {
                val end = v.selection.end
                var start = end - over
                if (start < 0) {
                    // 커서 앞에서 다 못 빼는 경우(드묾) — 늘어나지 않게 그대로 둔다
                    return@BasicTextField
                }
                if (start > 0 && Character.isLowSurrogate(v.text[start])) start--
                onValueChange(TextFieldValue(v.text.removeRange(start, end), TextRange(start)))
            }
        },
        minLines = minLines,
        textStyle = TextStyle(color = TasColors.Black, fontSize = TasSizes.MediumFont, lineHeight = TasSizes.MediumFont * 1.6f),
        cursorBrush = SolidColor(TasColors.Brand),
        interactionSource = interaction,
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            // 라벨을 장식 상자 안에 둬 칸이 제 이름으로 읽힌다([TasTextField] 와 같다)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showLabel) {
                    Text(label, color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .formControl(focused)
                        .semantics { if (!showLabel) contentDescription = label }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (value.text.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, color = TasColors.Placeholder, fontSize = TasSizes.MediumFont, lineHeight = TasSizes.MediumFont * 1.6f)
                    }
                    inner()
                }
            }
        },
    )
}

/**
 * 라벨 + 고르는 칸(웹 select · date · time 이 같은 모양). 누르면 [onClick] — 날짜·시간은 시스템 선택 창을 띄운다.
 * [valueDescription] 은 낭독용 값(예: "2026년 10월 19일"). 없으면 [valueText].
 */
@Composable
fun TasSelect(
    label: String,
    valueText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    valueDescription: String = valueText,
    error: String? = null,
    errorKey: Any? = null,
    centered: Boolean = false,
    showLabel: Boolean = true,
    compact: Boolean = false,
    enabled: Boolean = true,
    pill: Boolean = false,
    menu: @Composable () -> Unit = {},
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showLabel) FieldLabel(label)
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .formControl(focused, compact, pill)
                    // 웹 formControlStyle :disabled — 옅은 회색 바탕 · 회색 글자(TasTextField 와 같게)
                    .then(if (enabled) Modifier else Modifier.background(TasColors.Gray2))
                    .clickable(enabled = enabled, interactionSource = interaction, indication = null, role = Role.DropdownList, onClick = onClick)
                    .semantics {
                        contentDescription = label
                        stateDescription = valueDescription
                        if (error != null) error(error)
                    }
                    // 웹 StyledAssigneeFilter padding 0 28 0 8(화살표 오른쪽 10) — 화살표는 줄 안이라 끝 여백 10
                    .padding(start = if (pill) 8.dp else 10.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (pill) 6.dp else 0.dp),
            ) {
                Text(
                    valueText,
                    color = if (!enabled) TasColors.DarkGray2 else if (compact || pill) TasColors.DarkGray else TasColors.Black,
                    fontSize = if (compact || pill) TasSizes.SmallFont else TasSizes.MediumFont,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.weight(1f),
                )
                if (!centered) Icon(ChevronDownIcon, contentDescription = null, tint = TasColors.DarkGray2, modifier = Modifier.size(12.dp))
            }
            menu()
        }
        if (error != null) FieldError(error, scrollKey = errorKey)
    }
}

/** 웹 `<select>` — 선택지 중 하나. */
@Composable
fun TasSelect(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    errorKey: Any? = null,
    showLabel: Boolean = true,
    compact: Boolean = false,
    placeholder: String = "",
    enabled: Boolean = true,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    TasSelect(
        label = label,
        valueText = options.getOrElse(selectedIndex) { placeholder },
        onClick = { open = true },
        modifier = modifier,
        error = error,
        errorKey = errorKey,
        showLabel = showLabel,
        compact = compact,
        enabled = enabled,
    ) {
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(option, fontSize = TasSizes.MediumFont, color = TasColors.Black, fontWeight = if (index == selectedIndex) FontWeight.SemiBold else null) },
                    onClick = {
                        open = false
                        onSelect(index)
                    },
                )
            }
        }
    }
}

/** 버튼 글자 한 줄 높이 — 웹 12 × 1.2 ≈ 14. 짝수 px(2배 화면 28)로 둬야 버튼 안에서 반 픽셀 밀리지 않는다. */
internal val ButtonLine = 14.sp

/** 웹 StyledActionButton 의 $primary / $danger / $dangerOutline. */
/** [Blue] = 웹 --blue-color 채운 버튼(적립금 '충전'). [DangerSoft] = 웹 설정 StyledDeleteBtn(옅은 빨강 바탕 · 빨강 테두리·글자). */
enum class ActionTone { Default, Primary, Danger, DangerOutline, DangerSoft, Blue, Inverse }

/** 웹 StyledActionButton(모바일) — 30 높이, 7 둥글게, 좌우 10, 12. 채운 것(주·위험)은 흰 글자 600, 나머지 500. 누르는 자리는 48(접근성), 보이는 크기는 그대로. */
@Composable
fun ActionButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, tone: ActionTone = ActionTone.Default, enabled: Boolean = true, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(7.dp)
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 30.dp)
            .alpha(if (enabled) 1f else 0.45f) // 웹 &:disabled { opacity: 0.45 } — 누를 수 없는 버튼이 눌릴 것처럼 보이지 않게
            .dropShadow(shape, Shadow(radius = TasSizes.ShadowSmBlur, color = TasColors.ShadowSm, offset = DpOffset(0.dp, TasSizes.ShadowSmOffsetY)))
            .clip(shape)
            .background(
                when (tone) {
                    ActionTone.Primary -> TasColors.BrandFill
                    ActionTone.Danger -> TasColors.DangerFill
                    ActionTone.Blue -> TasColors.BlueFill
                    ActionTone.DangerSoft -> TasColors.DangerBg
                    ActionTone.Inverse -> TasColors.InverseBg // 웹 mypage StyledLogoutBtn
                    else -> TasColors.Surface
                },
            )
            .then(
                when (tone) {
                    ActionTone.Default -> Modifier.border(1.dp, TasColors.Border, shape)
                    ActionTone.Inverse -> Modifier.border(1.dp, TasColors.LightGray, shape)
                    ActionTone.DangerOutline, ActionTone.DangerSoft -> Modifier.border(1.dp, TasColors.DangerBorder, shape)
                    else -> Modifier
                },
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        val color = when (tone) {
            ActionTone.Default -> TasColors.DarkGray
            ActionTone.DangerOutline, ActionTone.DangerSoft -> TasColors.Danger
            ActionTone.Inverse -> TasColors.InverseText
            else -> TasColors.White
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(
                text,
                color = color,
                fontSize = TasSizes.SmallFont,
                fontWeight = if (tone == ActionTone.Default || tone == ActionTone.Inverse) FontWeight.Medium else FontWeight.SemiBold,
                maxLines = 1,
                // 글자 상자 가운데가 아니라 글자 몸통 가운데로 — 한글이 1dp 아래로 처졌다(배지와 같은 방식, 웹 line-height normal 1.2)
                modifier = Modifier.lineBox(ButtonLine, TasSizes.SmallFont),
            )
        }
    }
}

/**
 * 시스템 대화상자(날짜·시간 선택)를 컴포지션에 묶는다 — 화면이 사라지면 닫고(창 누수 방지), 회전하면 다시 띄운다.
 * 보일 때만 부른다: `if (picking) SystemDialogEffect(onDismissed = { picking = false }) { DatePickerDialog(it, ...) }`.
 */
@Composable
fun SystemDialogEffect(onDismissed: () -> Unit, create: (Context) -> Dialog) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val dialog = create(context)
        dialog.setOnDismissListener { onDismissed() }
        dialog.show()
        onDispose {
            dialog.setOnDismissListener(null)
            dialog.dismiss()
        }
    }
}
