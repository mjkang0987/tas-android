package kr.co.takeaseat.app.ui.settings

import kr.co.takeaseat.app.ui.components.readableWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.takeaseat.app.data.AccountDeletion
import kr.co.takeaseat.app.data.AccountProfile
import kr.co.takeaseat.app.data.SessionStore
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.DetailSheet
import kr.co.takeaseat.app.ui.components.FieldError
import kr.co.takeaseat.app.ui.components.PageHero
import kr.co.takeaseat.app.ui.components.ScreenHeader
import kr.co.takeaseat.app.ui.components.TasTextField
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 `/mypage`(로그인 회원) — '사용 상태' 카드(세션·별명·이메일·권한) · '로그인 계정' 카드(로그아웃·회원탈퇴).
 * 별명 수정(`PATCH /api/user/nickname`)과 연결된 SNS(`GET /api/account/linked`)는 서버가 쿠키 세션만 받아 앱에서 부를 수 없다 — iOS 처럼 별명은 읽기만, SNS 줄은 뺀다.
 */
@Composable
fun AccountScreen(session: SessionStore, role: String?, profile: AccountProfile?, modifier: Modifier = Modifier) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { session.refreshProfile() } // 웹 세션처럼 열 때마다 최신 별명·이메일
    Column(modifier.fillMaxSize()) {
        ScreenHeader("계정 관리")
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).readableWidth()) {
            PageHero("MY PAGE", "로그인 회원", PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 10.dp))
            // 웹 StyledContainer 8 · StyledCard 위 8
            Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AccountCard("사용 상태") {
                    InfoRow("세션 상태", "로그인됨", first = true)
                    InfoRow("별명", profile?.nickname ?: "-")
                    InfoRow("이메일", profile?.email ?: "-")
                    InfoRow("권한", roleLabel(role))
                }
                AccountCard("로그인 계정") {
                    // 웹 StyledButtonRow — 사이 10
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionButton("로그아웃", onClick = session::signOut, tone = ActionTone.Inverse, icon = LogoutIcon)
                        ActionButton("회원탈퇴", onClick = { deleting = true }, tone = ActionTone.DangerSoft)
                    }
                }
            }
        }
    }
    if (deleting) {
        val deletion by session.deletion.collectAsState()
        AccountDeleteSheet(
            owner = role == "owner", deletion = deletion, onDelete = session::deleteAccount, onEdit = session::clearDeletionError,
            onDismiss = { session.clearDeletionError(); deleting = false },
        )
    }
}

/** 웹 ROLE_LABELS — 오너·멤버, 없으면 '없음'. */
internal fun roleLabel(role: String?): String = when (role) {
    null, "" -> "없음"
    "owner" -> "오너"
    "staff" -> "멤버"
    else -> role
}

/** 웹 StyledCard — 안 14, 제목(16 굵게) 아래 14. 매장 관리 카드와 같은 틀. */
@Composable
private fun AccountCard(title: String, content: @Composable () -> Unit) {
    StoreCard(title, padding = PaddingValues(14.dp), spacing = 14.dp) { Column { content() } }
}

/** 웹 StyledRow — 이름(13 회색) · 값(13 굵게, 오른쪽), 위 10 아래 10, 첫 줄 말고는 위에 옅은 선. */
@Composable
private fun InfoRow(label: String, value: String, first: Boolean = false) {
    if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(TasColors.Black10))
    Row(
        Modifier.fillMaxWidth().padding(top = if (first) 0.dp else 10.dp, bottom = 10.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(label, color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont)
        Text(value, color = TasColors.Black, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/**
 * 웹 AccountDeleteModal — '탈퇴'를 그대로 입력해야 누를 수 있다. 성공하면 [onDelete] 가 로그아웃까지 한다(로그인 화면으로).
 * 실패 문구는 입력칸 아래에 띄우고 화면 낭독기에 바로 읽힌다.
 */
@Composable
private fun AccountDeleteSheet(owner: Boolean, deletion: AccountDeletion, onDelete: () -> Unit, onEdit: () -> Unit, onDismiss: () -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val loading = deletion.loading
    val confirmed = input == CONFIRM_TEXT
    fun submit() { if (confirmed && !loading) onDelete() }
    DetailSheet(
        title = "회원탈퇴",
        onDismiss = { if (!loading) onDismiss() },
        centered = true,
        footer = {
            ActionButton("취소", onClick = onDismiss, enabled = !loading)
            // 웹 StyledDangerButton:disabled — 40% 로 흐리게
            ActionButton(if (loading) "처리 중..." else "회원탈퇴", onClick = ::submit, tone = ActionTone.Danger, enabled = confirmed && !loading,
                modifier = Modifier.alpha(if (confirmed && !loading) 1f else 0.4f))
        },
    ) {
        Text(
            if (owner) "탈퇴 시 매장의 모든 데이터(고객, 예약, 담당자 등)가 영구 삭제됩니다. 이 작업은 되돌릴 수 없습니다."
            else "탈퇴 시 계정이 삭제되고 매장 접근 권한이 제거됩니다. 이 작업은 되돌릴 수 없습니다.",
            color = TasColors.Danger, fontSize = TasSizes.MediumFont, lineHeight = 20.sp,
        )
        Text(
            buildAnnotatedString {
                append("확인을 위해 ")
                withStyle(SpanStyle(color = TasColors.Danger, fontWeight = FontWeight.Bold)) { append(CONFIRM_TEXT) }
                append("를 입력해주세요.")
            },
            color = TasColors.DarkGray, fontSize = TasSizes.MediumFont,
            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
        )
        TasTextField(
            label = "확인을 위해 탈퇴를 입력해주세요.", value = input, onValueChange = { input = it; onEdit() },
            placeholder = CONFIRM_TEXT, showLabel = false, enabled = !loading,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        )
        deletion.error?.let { FieldError(it, Modifier.padding(top = 4.dp)) } // 나타나면 낭독기가 읽는다
    }
}

private const val CONFIRM_TEXT = "탈퇴"
