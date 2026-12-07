package kr.co.takeaseat.app.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.takeaseat.app.R
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.settings.ConfirmSheet
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 게스트 약관 동의 — 웹 `/consent`(게스트: 이용약관 + 개인정보 수집·이용, 처리위탁은 계정 연동 때 따로).
 * 동의 안 함은 확인 창 뒤 로그인 화면으로(데이터는 그대로).
 */
@Composable
fun GuestConsentScreen(onAgree: () -> Unit, onDecline: () -> Unit, onView: (slug: String) -> Unit) {
    var terms by rememberSaveable { mutableStateOf(false) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var declining by rememberSaveable { mutableStateOf(false) }
    val all = terms && privacy
    Box(
        Modifier.fillMaxSize().background(TasColors.Surface).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center,
    ) {
        // 웹 StyledCard 모바일 — 박스 없이 안 28·20
        Column(Modifier.widthIn(max = 360.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.ic_logo), contentDescription = "TAS", colorFilter = ColorFilter.tint(TasColors.Brand), modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(12.dp))
            Text("약관 동의", color = TasColors.Black, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(6.dp))
            Text("TAS 이용을 위해 아래 약관에 동의해 주세요.", color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            ConsentCheckRow(all, "전체 동의", required = false, bold = true) { terms = it; privacy = it }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = TasColors.LightGray)
            ConsentCheckRow(terms, "이용약관 동의", viewLabel = "이용약관 보기", onView = { onView("terms") }) { terms = it }
            ConsentCheckRow(privacy, "개인정보 수집·이용 동의", viewLabel = "개인정보 처리방침 보기", onView = { onView("privacy") }) { privacy = it }
            Spacer(Modifier.height(24.dp))
            ActionButton("동의하고 시작하기", onClick = onAgree, tone = ActionTone.Primary, enabled = all, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
            Spacer(Modifier.height(8.dp))
            ActionButton("동의 안 함", onClick = { declining = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
        }
    }
    if (declining) ConfirmSheet(
        title = "약관에 동의해야 이용할 수 있어요",
        message = "동의하지 않으면 로그인 화면으로 돌아갑니다.",
        confirm = "나가기",
        onDismiss = { declining = false },
    ) { declining = false; onDecline() }
}

/** 약관 한 줄 — 체크(줄 전체가 48 높이 터치) · (필수) 이름 · 오른쪽 '보기'. 게스트 동의와 계정 처리위탁 동의 창이 같이 쓴다. */
@Composable
internal fun ConsentCheckRow(
    checked: Boolean, label: String, required: Boolean = true, bold: Boolean = false,
    viewLabel: String? = null, onView: (() -> Unit)? = null, onToggle: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).toggleable(value = checked, role = Role.Checkbox, onValueChange = onToggle),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Checkbox(checked = checked, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = TasColors.Brand), modifier = Modifier.size(18.dp))
            Text(
                buildAnnotatedString {
                    if (required) withStyle(SpanStyle(color = TasColors.Brand, fontWeight = FontWeight.SemiBold)) { append("(필수) ") }
                    append(label)
                },
                color = if (bold) TasColors.Black else TasColors.DarkGray, fontSize = TasSizes.Font, lineHeight = 20.sp,
                fontWeight = if (bold) FontWeight.Bold else null,
            )
        }
        if (onView != null) Text(
            "보기", color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, textDecoration = TextDecoration.Underline,
            textAlign = TextAlign.Center,
            modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).wrapContentHeight().clickable(role = Role.Button, onClickLabel = viewLabel, onClick = onView),
        )
    }
}
