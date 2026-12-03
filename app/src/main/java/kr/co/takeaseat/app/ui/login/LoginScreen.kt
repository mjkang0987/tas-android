package kr.co.takeaseat.app.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.takeaseat.app.R
import kr.co.takeaseat.app.ui.components.svgLineIcon
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/** 웹 `ALL_PROVIDERS` 그대로 — id · 라벨 · 바탕 · 글자 · 테두리. 브랜드 색이라 어두운 화면에서도 같다. */
private data class Provider(val id: String, val label: String, val bg: Color, val color: Color, val border: Color)

private val PROVIDERS = listOf(
    Provider("google", "Google 로그인", Color.White, Color(0xFF333333), Color(0xFFDDDDDD)),
    Provider("kakao", "카카오 로그인", Color(0xFFFEE500), Color(0xFF191919), Color(0xFFFEE500)),
    Provider("naver", "네이버 로그인", Color(0xFF03C75A), Color.White, Color(0xFF03C75A)),
)

/** 웹 `AuthActionIcon direction="login"` (viewBox 24, 선 1.8). */
private val LoginIcon = svgLineIcon(24f, listOf("M10 7L15 12L10 17", "M4.5 12H14.5", "M19 4.5V19.5"), strokeWidth = 1.8f, name = "login")

/**
 * 앱 첫 화면 — 웹 `/login`(모바일 640 이하: 박스 없이 풀블리드, 안 32·20) 그대로.
 * 로고 → 'SNS 계정으로 로그인' → (오류) → 초대코드 → 소셜 버튼 → 또는 → 게스트로 사용하기.
 * 웹의 광고·인앱 브라우저 안내·DB 미설정 안내는 앱에 해당이 없어 뺀다.
 */
@Composable
fun LoginScreen(
    authenticating: String?,
    error: String?,
    onLogin: (provider: String, invite: String?) -> Unit,
    onGuest: () -> Unit,
) {
    var invite by rememberSaveable { mutableStateOf("") }
    val busy = authenticating != null
    Box(
        Modifier
            .fillMaxSize()
            .background(TasColors.Surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding() // 키보드가 뜨면 그 위까지로 줄여 버튼까지 스크롤된다
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 360.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 웹 h1 > logo-black.svg(높이 88, 브랜드 보라) — 앱 아이콘 앞면과 같은 의자 path
            Image(
                painterResource(R.drawable.ic_logo),
                contentDescription = "TAS",
                colorFilter = ColorFilter.tint(TasColors.Brand),
                modifier = Modifier.size(88.dp).semantics { heading() },
            )
            Spacer(Modifier.height(8.dp))
            Text("SNS 계정으로 로그인", color = TasColors.DarkGray2, fontSize = 14.sp)
            Spacer(Modifier.height(30.dp))
            if (error != null) {
                // 웹 StyledLoginError — 옅은 빨강 상자, 13 굵게
                Text(
                    error,
                    color = TasColors.Danger,
                    fontSize = TasSizes.MediumFont,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = (13 * 1.5).sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(TasColors.DangerBg)
                        .border(1.dp, TasColors.DangerBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                Spacer(Modifier.height(16.dp))
            }
            InviteField(invite, onChange = { invite = inviteInput(it) })
            Spacer(Modifier.height(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PROVIDERS.forEach { p ->
                    ProviderButton(p, loading = authenticating == p.id, enabled = !busy, dimmed = busy && authenticating != p.id) {
                        onLogin(p.id, invite.trim().ifEmpty { null })
                    }
                }
            }
            OrDivider()
            // 웹 StyledSecondaryButton — 위 12, 안 12, 8 둥글게, 연회색 테두리, 14 굵게
            Box(
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(TasColors.Surface)
                    .border(1.dp, TasColors.LightGray, RoundedCornerShape(8.dp))
                    .clickable(enabled = !busy, role = Role.Button, onClick = onGuest)
                    .padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("게스트로 사용하기", color = TasColors.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** 웹 StyledInviteSection — 라벨 13 굵게 + 가운데 정렬 대문자 6자리(16 굵게, 자간 4). 초점이면 파란 테두리·링. */
@Composable
private fun InviteField(value: String, onChange: (String) -> Unit) {
    var focused by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Text("초대코드 (신규 등록 시)", color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        val shape = RoundedCornerShape(8.dp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = TasColors.Black, fontSize = TasSizes.LargeFont, fontWeight = FontWeight.SemiBold, letterSpacing = 4.sp, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(TasColors.Black),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = "초대코드 (신규 등록 시)" }
                .clip(shape)
                .background(TasColors.Surface)
                .border(1.dp, if (focused) InviteFocus else TasColors.LightGray, shape)
                .heightIn(min = 46.dp),
            decorationBox = { inner ->
                Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                    if (value.isEmpty()) Text("6자리 코드 입력", color = TasColors.Placeholder, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    inner()
                }
            },
        )
    }
}

/** 초대코드 입력 — 웹처럼 대문자·6자. 코드는 영문·숫자라 한글 자판에서 들어온 글자·공백은 버린다. */
internal fun inviteInput(raw: String): String = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)

/** 웹 초대코드 초점 테두리 #2d7ff9. */
private val InviteFocus = Color(0xFF2D7FF9)

@Composable
private fun ProviderButton(p: Provider, loading: Boolean, enabled: Boolean, dimmed: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .alpha(if (dimmed) 0.5f else 1f)
            .clip(shape)
            .background(p.bg)
            .border(1.dp, p.border, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(color = p.color, strokeWidth = 2.dp, modifier = Modifier.size(18.dp).semantics { contentDescription = "${p.label} 중" })
        } else {
            Icon(LoginIcon, contentDescription = null, tint = p.color, modifier = Modifier.size(16.dp))
            Text(p.label, color = p.color, fontSize = TasSizes.LargeFont, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** 웹 StyledDivider — 위 16, 양옆 1px 연회색 선 사이 '또는' 13. */
@Composable
private fun OrDivider() {
    Row(Modifier.padding(top = 16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f).height(1.dp).background(TasColors.LightGray))
        Text("또는", color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont)
        Box(Modifier.weight(1f).height(1.dp).background(TasColors.LightGray))
    }
}
