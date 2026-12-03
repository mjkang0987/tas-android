package kr.co.takeaseat.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.takeaseat.app.ui.components.DetailSheet
import kr.co.takeaseat.app.ui.components.svgLineIcon
import kr.co.takeaseat.app.ui.nav.TabIconKind
import kr.co.takeaseat.app.ui.nav.toImageVector
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

private class GuideStep(val icon: ImageVector, val title: String, val body: String)

/**
 * 사용 안내 — 웹 `MAIN_TOUR_STEPS`(캘린더 화면 투어) 6단계를 한 장으로(iOS `GuideView` 와 같은 방식).
 * 앱에 없는 기능(빈 칸 눌러 등록·멤버·예약 검색·예약 요청·네이버·쿠폰/회원권 알림)은 문구에서 뺐다.
 */
private val GUIDE_STEPS = listOf(
    GuideStep(TabIconKind.Create.toImageVector(1.8f), "예약 추가", "여기서 새 예약을 등록할 수 있어요."),
    GuideStep(TabIconKind.Day.toImageVector(1.8f), "보기 전환", "일·주·월 등 원하는 방식으로 달력을 볼 수 있어요."),
    GuideStep(TabIconKind.Settings.toImageVector(1.8f), "설정", "매장·서비스·담당자를 여기서 관리해요."),
    GuideStep(TabIconKind.Assignee.toImageVector(1.8f), "담당자 필터", "특정 담당자의 예약만 모아서 볼 수 있어요."),
    GuideStep(svgLineIcon(24f, listOf("M11 4A7 7 0 1 1 11 18A7 7 0 1 1 11 4Z", "M20 20L16 16"), strokeWidth = 1.8f, name = "search"), "고객 검색", "고객 명단에서 고객을 빠르게 찾을 수 있어요."),
    GuideStep(TabIconKind.Bell.toImageVector(1.8f), "알림", "곧 시작하는 예약이 여기에 모여요."),
)

@Composable
internal fun GuideSheet(onDismiss: () -> Unit) {
    DetailSheet(title = "사용 안내", onDismiss = onDismiss) {
        GUIDE_STEPS.forEachIndexed { index, step ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(TasColors.LightGray))
            val position = "${GUIDE_STEPS.size}단계 중 ${index + 1}단계"
            Row(
                // 한 단계를 한 번에 읽는다 — "6단계 중 1단계, 예약 추가, …"
                Modifier.fillMaxWidth().padding(vertical = 12.dp).clearAndSetSemantics { contentDescription = "$position, ${step.title}, ${step.body}" },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(TasColors.BrandBg), contentAlignment = Alignment.Center) {
                    Icon(step.icon, contentDescription = null, tint = TasColors.Brand, modifier = Modifier.size(18.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("${index + 1} / ${GUIDE_STEPS.size}", color = TasColors.DarkGray2, fontSize = TasSizes.XSmallFont)
                    Text(step.title, color = TasColors.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(step.body, color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, lineHeight = 20.sp)
                }
            }
        }
    }
}
