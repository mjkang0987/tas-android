package kr.co.takeaseat.app.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.takeaseat.app.data.MigrationPhase
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.DetailSheet
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasShapes
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 `GuestMigrationLayer` — 이미 데이터가 있는 매장에 로그인했을 때 게스트 데이터 병합 확인, 병합 중, 같은 이름 담당자 병합, 오류.
 * 웹 문구 그대로. 확인창은 기존 [DetailSheet](가운데 확인창)·[ActionButton] 을 쓴다.
 */
@Composable
fun GuestMigrationLayer(
    phase: MigrationPhase,
    assigneeLabel: String,
    onDiscard: () -> Unit,
    onMerge: () -> Unit,
    onRetry: () -> Unit,
    onToggle: (Int) -> Unit,
    onComplete: () -> Unit,
    onDismiss: () -> Unit,
    onAgree: () -> Unit,
    onDecline: () -> Unit,
    onViewDpa: () -> Unit,
) {
    when (phase) {
        MigrationPhase.Idle -> Unit
        is MigrationPhase.Consent -> {
            // 웹 ConsentDpaLayer — 닫기 버튼 없음, 바깥·뒤로는 '동의 안 함'(웹 onClose)
            var agree by rememberSaveable { mutableStateOf(false) }
            DetailSheet(
                title = "추가 동의 필요",
                onDismiss = { if (!phase.submitting) onDecline() },
                centered = true,
                footer = {
                    ActionButton("동의 안 함", onClick = onDecline, enabled = !phase.submitting)
                    ActionButton(if (phase.submitting) "처리 중..." else "동의하고 계속", onClick = onAgree, tone = ActionTone.Primary, enabled = agree && !phase.submitting)
                },
            ) {
                Text("계정 연동 시 데이터가 서버에 보관·처리되어 처리위탁 동의가 필요합니다.", color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, lineHeight = 20.sp)
                Row(Modifier.padding(top = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 48.dp).toggleable(value = agree, role = Role.Checkbox, onValueChange = { agree = it }),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(checked = agree, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = TasColors.Brand), modifier = Modifier.size(18.dp))
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = TasColors.Brand, fontWeight = FontWeight.SemiBold)) { append("(필수)") }
                                append(" 개인정보 처리위탁 동의")
                            },
                            color = TasColors.DarkGray, fontSize = TasSizes.Font, lineHeight = 20.sp,
                        )
                    }
                    Text(
                        "보기", color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont, textDecoration = TextDecoration.Underline,
                        modifier = Modifier.heightIn(min = 48.dp).wrapContentHeight()
                            .clickable(role = Role.Button, onClickLabel = "개인정보 처리위탁 약관 보기", onClick = onViewDpa),
                    )
                }
                phase.error?.let {
                    Text(
                        it, color = TasColors.Danger, fontSize = TasSizes.SmallFont, lineHeight = 18.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp).fillMaxWidth().background(TasColors.DangerBg, RoundedCornerShape(8.dp)).padding(8.dp)
                            .semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
            }
        }
        is MigrationPhase.Confirm -> DetailSheet(
            title = "로컬 데이터 병합",
            onDismiss = onDismiss,
            centered = true,
            footer = {
                ActionButton("삭제", onClick = onDiscard, tone = ActionTone.DangerOutline)
                ActionButton("병합", onClick = onMerge, tone = ActionTone.Primary)
            },
        ) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(phase.storeName) }
                    append(" 매장에 이미 데이터가 있습니다. 게스트 모드에서 만든 데이터를 어떻게 하시겠습니까?")
                },
                color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, lineHeight = 20.sp,
            )
            val stats = listOfNotNull(
                "$assigneeLabel ${phase.assignees}명".takeIf { phase.assignees > 0 },
                "고객 ${phase.customers}명".takeIf { phase.customers > 0 },
                "예약 ${phase.reservations}건".takeIf { phase.reservations > 0 },
            )
            if (stats.isNotEmpty()) Column(
                Modifier.padding(top = 12.dp).fillMaxWidth().background(TasColors.Black10, TasShapes.RadiusMd).padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                stats.forEach { Text("•  $it", color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, lineHeight = 23.sp) }
            }
        }
        MigrationPhase.Merging -> DetailSheet(title = "로컬 데이터 병합", onDismiss = {}, centered = true) {
            Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator(color = TasColors.Brand, modifier = Modifier.size(32.dp))
                Text("데이터를 병합하는 중...", color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        is MigrationPhase.Error -> DetailSheet(
            title = "오류",
            onDismiss = onDismiss,
            centered = true,
            footer = {
                // 이관이 끝난 뒤(담당자 병합 실패)엔 지울 게스트 데이터가 없다 — '닫기'
                if (phase.migrated) ActionButton("닫기", onClick = onDismiss) else ActionButton("게스트 데이터 삭제", onClick = onDiscard)
                ActionButton("다시 시도", onClick = onRetry, tone = ActionTone.Primary)
            },
        ) {
            Text(phase.message, color = TasColors.Danger, fontSize = TasSizes.MediumFont, lineHeight = 20.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
        }
        is MigrationPhase.AssigneeMerge -> DetailSheet(
            title = "$assigneeLabel 병합",
            onDismiss = onDismiss,
            centered = true,
            footer = { ActionButton(if (phase.processing) "처리 중..." else "완료", onClick = onComplete, tone = ActionTone.Primary, enabled = !phase.processing) },
        ) {
            Text(
                buildAnnotatedString {
                    append("게스트 데이터에 기존 ${assigneeLabel}와 이름이 같은 ${assigneeLabel}가 있습니다. 같은 ${assigneeLabel}라면 ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("병합") }
                    append("을 선택해 예약을 합쳐주세요.")
                },
                color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, lineHeight = 20.sp,
            )
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                phase.pairs.forEach { pair ->
                    val merge = phase.merge[pair.newAssignee.id] ?: true
                    // 웹 StyledPairRow — 좁은 화면(480 이하)에선 이름 아래로 버튼
                    FlowRow(
                        Modifier.fillMaxWidth().background(TasColors.Black10, TasShapes.RadiusMd).padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = TasColors.Black)) { append(pair.existing.name) }
                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = TasColors.Brand)) { append("  +  ") }
                                append("${pair.newAssignee.name} (게스트)")
                            },
                            color = TasColors.DarkGray, fontSize = TasSizes.MediumFont,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        // 둘 중 하나 고르기 — 화면 낭독기엔 라디오 묶음으로
                        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ActionButton("병합", onClick = { if (!merge) onToggle(pair.newAssignee.id) }, tone = if (merge) ActionTone.Primary else ActionTone.Default,
                                modifier = Modifier.semantics { role = Role.RadioButton; selected = merge })
                            ActionButton("따로 유지", onClick = { if (merge) onToggle(pair.newAssignee.id) }, tone = if (!merge) ActionTone.Primary else ActionTone.Default,
                                modifier = Modifier.semantics { role = Role.RadioButton; selected = !merge })
                        }
                    }
                }
            }
        }
    }
}
