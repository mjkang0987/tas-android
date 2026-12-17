package kr.co.takeaseat.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 LoadError(tas #369): 서버에서 받아야 맞는 값을 받지 못했을 때 숫자 대신 보인다. 받아 둔 일부로 센 숫자가 맞는 숫자처럼 보이지 않게.
 * 위험색 문구 + '다시 시도'(기존 [ActionButton], 누르는 자리 48dp). [small] 은 줄 안의 숫자 자리(노쇼·건수 등).
 * 웹 role="alert" 처럼 나타나면 낭독기가 알린다.
 */
@Composable
fun LoadError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier, small: Boolean = false) {
    FlowRow(
        modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, color = TasColors.Danger, fontSize = if (small) TasSizes.XSmallFont else TasSizes.SmallFont)
        ActionButton("다시 시도", onClick = onRetry, tone = ActionTone.DangerSoft)
    }
}
