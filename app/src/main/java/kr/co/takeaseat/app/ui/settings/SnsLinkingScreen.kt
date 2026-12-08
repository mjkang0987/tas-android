package kr.co.takeaseat.app.ui.settings

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.data.SessionStore
import kr.co.takeaseat.app.domain.LAST_ACCOUNT_UNLINK_MESSAGE
import kr.co.takeaseat.app.domain.LinkedAccount
import kr.co.takeaseat.app.domain.SnsProvider
import kr.co.takeaseat.app.domain.canUnlink
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.LabelBadge
import kr.co.takeaseat.app.ui.components.LabelTone
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.components.PageHero
import kr.co.takeaseat.app.ui.components.ScreenHeader
import kr.co.takeaseat.app.ui.components.ToastType
import kr.co.takeaseat.app.ui.components.hexColor
import kr.co.takeaseat.app.ui.components.readableWidth
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 `/settings/sns`(SNSLinkingSection, 오너만) — Google·Kakao·Naver 줄마다 점 · 이름 · 연결됨 배지 | 연결하기/연결 해제.
 * 연결은 웹 로그인 창(Custom Tabs)에서 그 SNS 로 로그인한 뒤, 이 앱이 비밀값으로 확인해 지금 계정에 붙인다([SessionStore.startLink]).
 * 다른 계정에 이미 붙은 SNS 면 웹은 '계정 병합' 창을 띄우지만 앱은 안내만 한다(iOS 와 같다).
 */
@Composable
fun SnsLinkingScreen(store: ServerStore, session: SessionStore, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val linking by session.linking.collectAsState()
    val section = rememberServerSection(store, "api/account/linked", ListSerializer(LinkedAccount.serializer()), "연결된 SNS 를 불러오지 못했습니다.", toast, emptyList())
    var unlinkTarget by rememberSaveable { mutableStateOf<SnsProvider?>(null) }
    var unlinking by rememberSaveable { mutableStateOf<SnsProvider?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val linked = section.data.map { it.provider }.toSet()

    // 서버가 준 웹 로그인 창 주소 — 지금 화면(회전 뒤에도)이 연다
    LaunchedEffect(linking.openUrl) {
        val url = linking.openUrl ?: return@LaunchedEffect
        session.linkOpened(runCatching { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url)) }.isSuccess)
    }
    // 지난 실패 문구는 화면을 떠나면 지운다(웹은 다시 열면 비어 있다). 브라우저를 열기 전이면 시작도 거둔다
    // 회전 같은 설정 바뀜으로 화면이 다시 만들어질 때는 그대로 둔다
    val activity = context as? android.app.Activity
    DisposableEffect(Unit) { onDispose { if (activity?.isChangingConfigurations != true) session.leaveLinkScreen() } }
    // 브라우저에서 돌아와 붙었으면 토스트 · 다시 받기(화면을 떠나 있었어도 돌아오면)
    LaunchedEffect(linking.linked) {
        val p = linking.linked ?: return@LaunchedEffect
        toast.show("${p.label} 계정을 연결했습니다.")
        session.clearLinkResult() // 먼저 지워 회전 뒤 토스트가 다시 뜨지 않게
        scope.launch { section.fetch() } // 키가 바뀌어 이 효과가 취소돼도 받기는 이어지게
    }
    val shownError = linking.error ?: error

    Column(modifier.fillMaxSize()) {
        ScreenHeader("SNS 연동")
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).readableWidth()) {
            PageHero("SNS", "여러 SNS 계정을 연결하면 어떤 계정으로든 로그인할 수 있습니다.", PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 14.dp))
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
                // 웹 StyledSettingsCardTitle — 16 굵게, 아래 12. 카드 밖에 있다
                Text("SNS 계정 연동", color = TasColors.DarkGray, fontSize = TasSizes.LargeFont, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp).semantics { heading() })
                MenuGroup {
                    if (section.loading) {
                        Text("불러오는 중...", color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp))
                    } else {
                        SnsProvider.entries.forEachIndexed { i, p ->
                            if (i > 0) MenuDivider()
                            ProviderRow(
                                provider = p,
                                isLinked = p.id in linked,
                                processing = linking.provider == p || (section.busy && unlinking == p),
                                anyProcessing = linking.provider != null || section.busy,
                                onLink = {
                                    error = null
                                    session.clearLinkResult()
                                    session.startLink(p)
                                },
                                onUnlink = {
                                    // 웹: 마지막 하나는 창도 띄우지 않고 안내만
                                    if (!canUnlink(section.data)) toast.show(LAST_ACCOUNT_UNLINK_MESSAGE, ToastType.Info) else unlinkTarget = p
                                },
                            )
                        }
                    }
                }
                shownError?.let {
                    // 웹 StyledError — 위 12, 13 빨강 500
                    Text(it, color = TasColors.Danger, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        }
    }
    unlinkTarget?.let { p ->
        ConfirmSheet(
            title = "연결 해제",
            message = "${p.label} 연결을 해제하면 해당 계정으로 로그인할 수 없게 됩니다. 계속하시겠습니까?",
            confirm = "연결 해제",
            onDismiss = { unlinkTarget = null },
        ) {
            unlinkTarget = null
            error = null
            session.clearLinkResult()
            unlinking = p
            section.send("api/account/unlink", "DELETE", buildJsonObject { put("provider", p.id) }.toString(), fallback = "연결 해제에 실패했습니다.",
                onError = { error = it }) {
                toast.show("${p.label} 연결을 해제했습니다.", ToastType.Info)
            }
        }
    }
}

/** 웹 StyledProviderRow — 위아래 14 좌우 16, 점(28, 테두리) · 이름(14 굵게) · 연결됨(초록 알약) | 버튼. */
@Composable
private fun ProviderRow(provider: SnsProvider, isLinked: Boolean, processing: Boolean, anyProcessing: Boolean, onLink: () -> Unit, onUnlink: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(28.dp).background(hexColor(provider.dotFill), CircleShape).border(1.dp, hexColor(provider.dotBorder), CircleShape))
        Text(provider.label, color = TasColors.DarkGray, fontSize = TasSizes.Font, fontWeight = FontWeight.SemiBold)
        if (isLinked) LabelBadge("연결됨", LabelTone.Success, pill = true)
        Spacer(Modifier.weight(1f))
        val label = if (processing) "처리 중..." else if (isLinked) "연결 해제" else "연결하기"
        val description = "${provider.label} ${if (isLinked) "연결 해제" else "연결하기"}" + if (processing) ", 처리 중" else ""
        if (isLinked) {
            SmallButton(label, Modifier.semantics { contentDescription = description; if (anyProcessing) disabled() }, onClick = { if (!anyProcessing) onUnlink() })
        } else {
            ActionButton(label, onClick = onLink, tone = ActionTone.Primary, enabled = !anyProcessing,
                modifier = Modifier.semantics { contentDescription = description })
        }
    }
}
