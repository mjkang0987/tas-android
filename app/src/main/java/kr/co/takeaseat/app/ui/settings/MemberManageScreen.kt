package kr.co.takeaseat.app.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kr.co.takeaseat.app.data.AppConfig
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.domain.MEMBER_ROLE_OPTIONS
import kr.co.takeaseat.app.domain.StoreInvite
import kr.co.takeaseat.app.domain.StoreMember
import kr.co.takeaseat.app.domain.inviteExpiryLabel
import kr.co.takeaseat.app.domain.inviteLink
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.FieldError
import kr.co.takeaseat.app.ui.components.LabelBadge
import kr.co.takeaseat.app.ui.components.LabelTone
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.components.PageHero
import kr.co.takeaseat.app.ui.components.ScreenHeader
import kr.co.takeaseat.app.ui.components.TasSelect
import kr.co.takeaseat.app.ui.components.ToastType
import kr.co.takeaseat.app.ui.components.readableWidth
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasShapes
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 `/settings/member`(MemberSection, 오너만) — 초대코드 생성 · 사용 가능한 초대코드(코드·링크 복사, 취소) ·
 * 현재 멤버(역할 변경·제거) · 사용/만료된 코드. 취소·제거는 확인 창, 결과는 토스트(문구는 웹과 같다).
 */
@Composable
fun MemberManageScreen(store: ServerStore, isOwner: Boolean, myUserId: String?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        ScreenHeader("멤버 관리")
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).readableWidth()) {
            PageHero("MEMBER", "초대코드를 생성하고 매장 멤버를 관리합니다.", PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 14.dp))
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (isOwner) MemberCards(store, myUserId)
                else Text("멤버 관리는 오너만 가능합니다.", color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont)
            }
        }
    }
}

@Composable
private fun MemberCards(store: ServerStore, myUserId: String?) {
    val toast = LocalToast.current
    val members = rememberServerSection(store, "api/members", ListSerializer(StoreMember.serializer()), "멤버 정보를 불러오지 못했습니다.", toast, emptyList())
    val invites = rememberServerSection(store, "api/invites", ListSerializer(StoreInvite.serializer()), "멤버 정보를 불러오지 못했습니다.", toast, emptyList())
    var newRole by rememberSaveable { mutableStateOf("staff") }
    var createError by rememberSaveable { mutableStateOf<String?>(null) }
    var errorKey by remember { mutableIntStateOf(0) }
    var deleteTarget by remember { mutableStateOf<StoreInvite?>(null) }
    var kickTarget by remember { mutableStateOf<StoreMember?>(null) }
    var roleSaving by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) } // 같은 칸의 취소도 busy 를 켠다 — '생성 중...'은 생성일 때만
    // 남은 시간·사용 가능 여부는 지금 시각에 달렸다 — 1분마다 다시 그린다(웹은 다시 그릴 때마다 계산)
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); tick++ } }
    val (active, usedOrExpired) = remember(invites.data, tick) { invites.data.partition { it.isActive() } }

    StoreCard("초대코드 생성", padding = PaddingValues(14.dp), spacing = 12.dp) {
        // 웹 StyledCreateRow(모바일) — 고르는 칸 · 버튼이 반씩
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TasSelect(
                label = "역할 선택", options = MEMBER_ROLE_OPTIONS.map { it.second },
                selectedIndex = MEMBER_ROLE_OPTIONS.indexOfFirst { it.first == newRole }.coerceAtLeast(0),
                onSelect = { newRole = MEMBER_ROLE_OPTIONS[it].first }, showLabel = false, modifier = Modifier.weight(1f),
            )
            ActionButton(if (creating && invites.busy) "생성 중..." else "코드 생성", tone = ActionTone.Primary, enabled = !invites.busy, modifier = Modifier.weight(1f), onClick = {
                createError = null
                creating = true
                invites.send("api/invites", "POST", buildJsonObject { put("role", newRole) }.toString(), fallback = "초대코드 생성에 실패했습니다.",
                    onError = { createError = it; errorKey++ }) { toast.show("초대코드가 생성되었습니다.") }
            })
        }
        createError?.let { FieldError(it, scrollKey = errorKey) }
    }

    StoreCard("사용 가능한 초대코드", padding = PaddingValues(14.dp), spacing = 12.dp) {
        Text("‘링크’를 복사해 전달하면 받는 사람이 코드를 입력하지 않아도 자동으로 매장에 합류합니다.", color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont)
        if (active.isEmpty() && !invites.loading) EmptyText(16)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            active.forEach { inv ->
                InviteItem(inv, dimmed = false) {
                    // 웹 StyledInviteActions — 남은 시간 · 코드 · 링크 · 취소(밀리면 줄내림)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
                        Text(inviteExpiryLabel(inv.expiresInstant()), color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont,
                            modifier = Modifier.heightIn(min = 48.dp).wrapContentHeight(Alignment.CenterVertically))
                        CopyButton(inv.code, "코드")
                        CopyButton(inviteLink(AppConfig.apiBaseUrl, inv.code), "링크")
                        ActionButton("취소", onClick = { deleteTarget = inv }, tone = ActionTone.DangerOutline, enabled = !invites.busy,
                            modifier = Modifier.semantics { contentDescription = "초대코드 ${inv.code} 취소" })
                    }
                }
            }
        }
    }

    StoreCard("현재 멤버", padding = PaddingValues(14.dp), spacing = 12.dp) {
        if (members.data.isEmpty() && !members.loading) EmptyText(16)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            members.data.forEach { m ->
                val self = m.user.id == myUserId
                val saving = roleSaving == m.id && members.busy
                MemberItem(m, self) {
                    if (self) {
                        RoleBadge(m.role)
                    } else {
                        TasSelect(
                            label = "${m.user.nickname} 역할 변경", options = MEMBER_ROLE_OPTIONS.map { it.second },
                            selectedIndex = MEMBER_ROLE_OPTIONS.indexOfFirst { it.first == m.role }.coerceAtLeast(0),
                            onSelect = { i ->
                                val role = MEMBER_ROLE_OPTIONS[i].first
                                if (role != m.role && !members.busy) {
                                    roleSaving = m.id
                                    members.send("api/members", "PATCH", buildJsonObject { put("membershipId", m.id); put("role", role) }.toString(),
                                        fallback = "역할 변경에 실패했습니다.", onError = { toast.show(it, ToastType.Error) }) { toast.show("역할이 변경되었습니다.") }
                                }
                            },
                            showLabel = false, compact = true, enabled = !members.busy, modifier = Modifier.weight(1f).alpha(if (saving) 0.5f else 1f),
                        )
                        ActionButton("제거", onClick = { kickTarget = m }, tone = ActionTone.DangerOutline, enabled = !members.busy, // 다른 줄 처리 중엔 확인을 눌러도 보내지 않으니 막아 둔다
                            modifier = Modifier.semantics { contentDescription = "${m.user.nickname} 제거" })
                    }
                }
            }
        }
    }

    if (usedOrExpired.isNotEmpty()) {
        StoreCard("사용/만료된 코드", padding = PaddingValues(14.dp), spacing = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                usedOrExpired.forEach { inv ->
                    InviteItem(inv, dimmed = true) { Text(inv.usedLabel(), color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont) }
                }
            }
        }
    }

    deleteTarget?.let { inv ->
        ConfirmSheet(
            title = "초대코드 취소", message = "초대코드를 취소하면 더 이상 사용할 수 없습니다. 계속하시겠습니까?",
            confirm = "취소하기", dismiss = "닫기", onDismiss = { deleteTarget = null },
        ) {
            deleteTarget = null
            creating = false
            invites.send("api/invites", "DELETE", buildJsonObject { put("id", inv.id) }.toString(), fallback = "초대코드 취소에 실패했습니다.",
                onError = { toast.show(it, ToastType.Error) }) { toast.show("초대코드가 취소되었습니다.", ToastType.Info) }
        }
    }
    kickTarget?.let { m ->
        ConfirmSheet(
            title = "멤버 제거", message = "${m.user.nickname}님을 매장에서 제거하면 더 이상 이 매장에 접근할 수 없습니다. 계속하시겠습니까?",
            confirm = "제거하기", onDismiss = { kickTarget = null },
        ) {
            kickTarget = null
            members.send("api/members", "DELETE", buildJsonObject { put("membershipId", m.id) }.toString(), fallback = "멤버 제거에 실패했습니다.",
                onError = { toast.show(it, ToastType.Error) }) { toast.show("${m.user.nickname}님을 멤버에서 제거했습니다.", ToastType.Info) }
        }
    }
}

/** 웹 StyledInviteItem(모바일 세로) — 위 10 12, 6 둥글게, 쓸 수 있으면 보라 옅은 바탕, 끝났으면 회색에 65%. 코드(16 굵게 고정폭, 자간 3) · 역할 배지 / 아래 [actions]. */
@Composable
private fun InviteItem(inv: StoreInvite, dimmed: Boolean, actions: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().alpha(if (dimmed) 0.65f else 1f)
            .background(if (dimmed) TasColors.Gray2 else TasColors.BrandBg, TasShapes.RadiusMd)
            .border(1.dp, if (dimmed) TasColors.Border else TasColors.BrandBorder, TasShapes.RadiusMd)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SelectionContainer {
                Text(inv.code, color = if (dimmed) TasColors.DarkGray2 else TasColors.Brand, fontSize = TasSizes.LargeFont, fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace, letterSpacing = 3.sp)
            }
            RoleBadge(inv.role)
        }
        actions()
    }
}

/** 웹 StyledMemberItem(모바일 세로) — 회색 바탕 · 별명(16 굵게) · '나' · 이메일(12 회색) / 아래 역할·제거. */
@Composable
private fun MemberItem(m: StoreMember, self: Boolean, actions: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(TasColors.Gray2, TasShapes.RadiusMd).border(1.dp, TasColors.Border, TasShapes.RadiusMd)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(m.user.nickname, color = TasColors.DarkGray, fontSize = TasSizes.LargeFont, fontWeight = FontWeight.Bold)
                if (self) Text("나", color = TasColors.DarkGray2, fontSize = TasSizes.XSmallFont, fontWeight = FontWeight.Medium,
                    modifier = Modifier.background(TasColors.Black10, TasShapes.Chip).padding(horizontal = 6.dp, vertical = 1.dp))
            }
            m.user.email?.takeIf { it.isNotEmpty() }?.let { Text(it, color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

/** 웹 ROLE_TONE — 오너 보라 · 매니저 파랑 · 멤버 회색(soft). */
@Composable
private fun RoleBadge(role: String) {
    LabelBadge(roleLabel(role), when (role) { "owner" -> LabelTone.Purple; "manager" -> LabelTone.Info; else -> LabelTone.Neutral })
}

/** 웹 CopyButton — 누르면 1.5초 동안 '복사됨'. 안드로이드 13+ 은 시스템이 복사 알림을 띄운다. */
@Composable
private fun CopyButton(text: String, label: String) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    ActionButton(if (copied) "복사됨" else label, modifier = Modifier.semantics { contentDescription = if (copied) "$label 복사됨" else "$label 복사"; liveRegion = LiveRegionMode.Polite }, onClick = {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
        copied = true
    })
}
