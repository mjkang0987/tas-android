package kr.co.takeaseat.app.ui.components

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import android.content.ContextWrapper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/** 웹 ToastType. */
enum class ToastType { Success, Error, Info }

/** 웹 ToastAction — 알림 안 버튼 하나(예: '안내 보내기'). [key] 가 같은 것이 떠 있으면 다시 띄우지 않는다. */
data class ToastAction(val label: String, val key: String? = null, val onClick: () -> Unit)

/** [shownAt] — 띄운 시각(ms). 알림이 다른 창으로 옮겨 그려져도 3초를 처음부터 다시 세지 않게. */
data class ToastItem(val id: Long, val message: String, val type: ToastType, val shownAt: Long, val action: ToastAction? = null)

/** 웹 TOAST_MS · ACTION_TOAST_MS — 버튼이 있으면 누를 시간을 더 준다 */
private const val TOAST_MS = 3000L
private const val ACTION_TOAST_MS = 8000L

/** 웹 useToastStore — 띄운 알림 목록. 같은 문구·종류가 떠 있으면 겹쳐 쌓지 않는다(한 동작이 같은 알림을 여러 번 부를 때). */
@Stable
class ToastState {
    val toasts = mutableStateListOf<ToastItem>()
    /**
     * 열린 상세 창(대화상자 창) — 연 순서. 알림은 맨 위 창에만 그린다. 앱 화면에 띄운 팝업은 그 뒤에 열린 창 아래로 깔려
     * 시트를 열면 알림이 가려졌다(웹은 z-index 9999 로 늘 맨 위).
     */
    internal val windows = mutableStateListOf<Any>()
    private var nextId = 0L
    fun show(message: String, type: ToastType = ToastType.Success, action: ToastAction? = null) {
        // 버튼 달린 알림은 대상마다 따로다 — 같은 문구라도 막으면 뒤 예약의 안내를 잃는다(웹과 같다)
        if (action == null && toasts.any { it.message == message && it.type == type && it.action == null }) return
        if (action?.key != null && toasts.any { it.action?.key == action.key }) return
        toasts += ToastItem(nextId++, message, type, System.currentTimeMillis(), action)
    }
    fun dismiss(id: Long) { toasts.removeAll { it.id == id } }
    /** 다른 앱에서 돌아와 시간을 처음부터 다시 셀 때 — 기록해 둬야 다른 창으로 옮겨 그려도 남은 시간이 맞다 */
    internal fun restart(id: Long) {
        val i = toasts.indexOfFirst { it.id == id }
        if (i >= 0) toasts[i] = toasts[i].copy(shownAt = System.currentTimeMillis())
    }
}

/** 화면 어디서나 `LocalToast.current.show(…)`. 앱 맨 위(TasApp)에서 넣는다. */
val LocalToast = staticCompositionLocalOf { ToastState() } // 앱 밖(미리보기)에선 아무 데도 안 그리는 빈 상태

/**
 * 웹 `ui/ToastContainer` — 헤더(48) 아래 50, 가운데, 화면 폭 − 32 안, 8 간격으로 쌓고 3초 뒤 사라진다. ✕ 로 바로 닫는다.
 * 앱 화면과 상세 창(DetailSheet)이 각자 [ToastHost] 를 두고, 맨 위 창의 것만 팝업으로 그린다(웹 z-index 9999 처럼 늘 위).
 * 초점은 빼앗지 않고 라이브 영역으로 바로 읽힌다(웹 role=alert).
 */
@Composable
fun ToastHost(state: ToastState, topInset: androidx.compose.ui.unit.Dp, window: Any? = null) {
    // 맨 위 창만 그린다 — 앱 화면(window = null)은 열린 상세 창이 없을 때만
    if (state.toasts.isEmpty() || state.windows.lastOrNull() != window) return
    val offsetY = with(LocalDensity.current) { (topInset + 48.dp + 50.dp).roundToPx() }
    val maxWidth = LocalConfiguration.current.screenWidthDp.dp - 32.dp
    val a11y = LocalAccessibilityManager.current
    // 상세 창(Dialog)의 생명주기는 다른 앱에 다녀와도 멈추지 않아 액티비티 것을 쓴다
    val context = LocalContext.current
    val lifecycle = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<LifecycleOwner>().firstOrNull()?.lifecycle
        ?: LocalLifecycleOwner.current.lifecycle
    val manager = context.getSystemService(AccessibilityManager::class.java)
    var touchExploration by remember { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { touchExploration = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    Popup(alignment = Alignment.TopCenter, offset = IntOffset(0, offsetY), properties = PopupProperties(focusable = false, clippingEnabled = false)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            state.toasts.forEach { toast ->
                key(toast.id) {
                    // 버튼이 있으면 접근성 설정('조치를 취할 시간')만큼 늘린다 — TalkBack 으로도 사라지기 전에 누르게(WCAG 2.2.1)
                    val shownMs = if (toast.action == null) {
                        TOAST_MS
                    } else {
                        a11y?.calculateRecommendedTimeoutMillis(ACTION_TOAST_MS, containsIcons = true, containsText = true, containsControls = true)
                            ?: ACTION_TOAST_MS
                    }
                    // TalkBack 을 켰으면 버튼 달린 알림은 저절로 닫지 않는다(머티리얼 스낵바와 같다) — 쓸어 넘겨 찾아가는 사이 사라지지 않게. ✕ 로 닫는다
                    val keep = toast.action != null && touchExploration
                    // 다른 앱(문자·공유 창)에 가 있는 동안엔 세지 않는다 — 돌아오면 처음부터 센다(결과 알림을 사장님이 보게).
                    // 문자 앱을 여는 동작은 알림을 띄우자마자 앱을 멈춰, 멈춘 뒤 시작했으면 그것도 돌아온 것으로 친다
                    if (!keep) LaunchedEffect(toast.id, keep) {
                        var fresh = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                            if (!fresh) state.restart(toast.id)
                            fresh = false
                            val shownAt = state.toasts.firstOrNull { it.id == toast.id }?.shownAt ?: return@repeatOnLifecycle
                            delay(maxOf(0L, shownMs - (System.currentTimeMillis() - shownAt)))
                            state.dismiss(toast.id)
                        }
                    }
                    ToastRow(toast, maxWidth) { state.dismiss(toast.id) }
                }
            }
        }
    }
}

@Composable
private fun ToastRow(toast: ToastItem, maxWidth: androidx.compose.ui.unit.Dp, onDismiss: () -> Unit) {
    // 웹 slideIn — 위에서 8 내려오며 나타난다(0.18초)
    // 다른 창으로 옮겨 다시 그릴 땐 움직이지 않는다
    val appear = remember { Animatable(if (System.currentTimeMillis() - toast.shownAt < 200) 0f else 1f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(180)) }
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .widthIn(max = maxWidth)
            .graphicsLayer { alpha = appear.value; translationY = (1 - appear.value) * -8.dp.toPx() }
            .dropShadow(shape, Shadow(radius = TasSizes.ShadowMdBlur, color = TasColors.ShadowMd, offset = DpOffset(0.dp, TasSizes.ShadowMdOffsetY)))
            .clip(shape)
            .background(toast.type.bg)
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Assertive
                // 버튼이 있다는 것도 함께 읽는다(웹은 버튼에 초점을 옮겨 알린다)
                toast.action?.let { contentDescription = "${toast.message}. ${it.label} 버튼이 있어요" }
            }
            .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(toast.type.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(toast.message, color = Color.White, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f, fill = false))
        toast.action?.let { action ->
            // 웹 StyledAction — 흰 글자 위 테두리 버튼(바탕색과 상관없이 같은 모양), 높이 32
            val actionShape = RoundedCornerShape(6.dp)
            Box(
                Modifier
                    .heightIn(min = 32.dp)
                    .clip(actionShape)
                    .border(1.dp, Color.White, actionShape)
                    .clickable(role = Role.Button) {
                        action.onClick()
                        onDismiss()
                    }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(action.label, color = Color.White, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold) }
        }
        // 웹 ✕(16, 70% 흰색) — 누르는 자리 32
        Box(
            Modifier.size(32.dp).clickable(role = Role.Button, onClickLabel = "알림 닫기", onClick = onDismiss).semantics { contentDescription = "닫기" },
            contentAlignment = Alignment.Center,
        ) { Text("×", color = Color.White.copy(alpha = 0.7f), fontSize = TasSizes.LargeFont) }
    }
}

// 웹 typeStyles 색 · TOAST_ICON_PATHS(동그라미 + 표시, 선 2)
private val ToastType.bg: Color
    @Composable @ReadOnlyComposable get() = when (this) {
        ToastType.Success -> Color(0xFF1A7F3C)
        ToastType.Error -> TasColors.DangerFill // 흰 글자를 얹는 채움
        ToastType.Info -> TasColors.Toast
    }

private val ToastType.icon
    get() = when (this) {
        ToastType.Success -> SuccessIcon
        ToastType.Error -> ErrorIcon
        ToastType.Info -> InfoIcon
    }

private const val CIRCLE = "M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12Z"
private val SuccessIcon = svgLineIcon(24f, listOf(CIRCLE, "M8 12.5L10.5 15L16 9.5"), strokeWidth = 2f, name = "toast-success")
private val ErrorIcon = svgLineIcon(24f, listOf(CIRCLE, "M12 7.5V13M12 16.5H12.01"), strokeWidth = 2f, name = "toast-error")
private val InfoIcon = svgLineIcon(24f, listOf(CIRCLE, "M12 11V16.5M12 7.5H12.01"), strokeWidth = 2f, name = "toast-info")
