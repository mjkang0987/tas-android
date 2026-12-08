package kr.co.takeaseat.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.domain.MAX_VISIBLE_NOTICES
import kr.co.takeaseat.app.domain.NOTICE_CATEGORIES
import kr.co.takeaseat.app.domain.NoticesResponse
import kr.co.takeaseat.app.domain.StoreNotice
import kr.co.takeaseat.app.domain.formatNoticeDate
import kr.co.takeaseat.app.domain.noticeCategoryLabel
import kr.co.takeaseat.app.domain.noticeDraftError
import kr.co.takeaseat.app.domain.noticeVisibleLimitReached
import kr.co.takeaseat.app.ui.components.ActionButton
import kr.co.takeaseat.app.ui.components.ActionTone
import kr.co.takeaseat.app.ui.components.FieldError
import kr.co.takeaseat.app.ui.components.LocalToast
import kr.co.takeaseat.app.ui.components.PageHero
import kr.co.takeaseat.app.ui.components.ScreenHeader
import kr.co.takeaseat.app.ui.components.TasSelect
import kr.co.takeaseat.app.ui.components.TasTextArea
import kr.co.takeaseat.app.ui.components.TasTextField
import kr.co.takeaseat.app.ui.components.ToastType
import kr.co.takeaseat.app.ui.components.readableWidth
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 `/settings/notice`(NoticeManageSection) — 공지 추가 · 작성/수정 카드(분류·노출·제목·내용) · 공지 줄(분류 칩·제목·미노출·내용·날짜, 수정·삭제).
 * 앱은 한국어만 고친다 — 고칠 때 언어별 번역(titleI18n·bodyI18n)은 보내지 않아 서버에 있던 번역이 그대로 남는다.
 */
@Composable
fun NoticeManageScreen(store: ServerStore, modifier: Modifier = Modifier) {
    val toast = LocalToast.current
    val section = rememberServerSection(store, "api/notices", NoticesResponse.serializer(), "공지사항을 불러오지 못했습니다.", toast, NoticesResponse())
    val notices = section.data.notices

    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf("notice") }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var visible by rememberSaveable { mutableStateOf(true) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var errorKey by remember { mutableIntStateOf(0) }
    val editing = adding || editingId != null
    fun close() { adding = false; editingId = null; error = null }
    val limitReached = noticeVisibleLimitReached(notices, editingId)

    fun save() {
        error = noticeDraftError(title, body.text)
        if (error != null) { errorKey++; return }
        val payload = buildJsonObject {
            editingId?.let { put("id", it) }
            put("category", category)
            put("title", title.trim())
            put("body", body.text.trim())
            put("visible", visible)
        }.toString()
        val id = editingId
        section.send("api/notices", if (id != null) "PUT" else "POST", payload, onError = { msg ->
            // 웹: 노출 상한(409 visible_limit)만 칸 아래에, 나머지는 토스트
            if (msg == "visible_limit") { error = "노출은 최대 ${MAX_VISIBLE_NOTICES}개까지 가능합니다."; errorKey++ }
            else toast.show("저장에 실패했습니다.", ToastType.Error)
        }) {
            toast.show(if (id != null) "공지사항이 수정되었습니다." else "공지사항이 추가되었습니다.")
            close()
        }
    }

    Column(modifier.fillMaxSize()) {
        ScreenHeader("공지사항 관리")
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).readableWidth()) {
            PageHero("NOTICE", "'노출'을 체크한 공지만 고객 예약 페이지에 보입니다 (최대 ${MAX_VISIBLE_NOTICES}개).", PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 18.dp))
            Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!editing) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        SmallButton("공지 추가") {
                            adding = true; editingId = null; error = null
                            category = "notice"; title = ""; body = TextFieldValue()
                            // 이미 상한만큼 노출 중이면 새 공지는 꺼진 채로 시작(웹)
                            visible = !noticeVisibleLimitReached(notices, null)
                        }
                    }
                }
                if (editing) {
                    SurfaceCard(PaddingValues(14.dp)) {
                        Text(if (editingId != null) "공지 수정" else "공지 작성", color = TasColors.DarkGray, fontSize = TasSizes.LargeFont, fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() })
                        TasSelect(label = "분류", options = NOTICE_CATEGORIES.map { it.second }, selectedIndex = NOTICE_CATEGORIES.indexOfFirst { it.first == category },
                            onSelect = { category = NOTICE_CATEGORIES[it].first })
                        val locked = !visible && limitReached
                        CheckRow(visible, "노출 (고객 예약 페이지에 표시)${if (locked) " · 최대 ${MAX_VISIBLE_NOTICES}개" else ""}", enabled = !locked) { visible = it }
                        TasTextField(label = "제목", value = title, onValueChange = { title = it; error = null }, placeholder = "예: 여름 휴가 안내")
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("내용", color = TasColors.DarkGray, fontSize = TasSizes.MediumFont, fontWeight = FontWeight.SemiBold)
                            TasTextArea(label = "내용", value = body, onValueChange = { body = it; error = null }, minLines = 3, showLabel = false)
                        }
                        error?.let { FieldError(it, scrollKey = errorKey) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                            ActionButton("취소", onClick = ::close)
                            ActionButton("저장", tone = ActionTone.Primary, enabled = !section.busy, onClick = ::save)
                        }
                    }
                }
                if (section.loading || notices.isEmpty()) {
                    EmptyText(40)
                } else {
                    notices.forEach { n ->
                        NoticeRow(n, showActions = !editing, busy = section.busy,
                            onEdit = {
                                editingId = n.id; adding = false; error = null
                                category = n.category; title = n.title; body = TextFieldValue(n.body); visible = n.visible
                            },
                            onDelete = {
                                section.send("api/notices", "DELETE", buildJsonObject { put("id", n.id) }.toString(), onError = { toast.show("삭제에 실패했습니다.", ToastType.Error) }) {
                                    toast.show("공지사항이 삭제되었습니다.", ToastType.Info)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** 웹 StyledItem — 분류 칩 · 제목 · 미노출 / 내용 / 날짜, 오른쪽 수정·삭제. */
@Composable
private fun NoticeRow(n: StoreNotice, showActions: Boolean, busy: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    SurfaceCard(PaddingValues(horizontal = 14.dp, vertical = 12.dp), gap = 6) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            // 웹 StyledChip — 공지 파랑 · 이벤트 보라 · 안내 초록(옅은 바탕)
            val (fg, bg) = when (n.category) {
                "event" -> TasColors.Brand to TasColors.BrandBg
                "info" -> TasColors.Success to TasColors.SuccessBg
                else -> TasColors.Blue to TasColors.InfoBg
            }
            Text(noticeCategoryLabel(n.category), color = fg, fontSize = TasSizes.XSmallFont, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(bg, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
            Text(n.title, color = TasColors.Black, fontSize = TasSizes.LargeFont, fontWeight = FontWeight.Bold)
            if (!n.visible) {
                Text("미노출", color = TasColors.DarkGray2, fontSize = TasSizes.XSmallFont, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.background(TasColors.Gray2, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
        Text(n.body, color = TasColors.DarkGray, fontSize = TasSizes.MediumFont)
        Text(formatNoticeDate(n.createdAt), color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont)
        if (showActions) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                SmallButton("수정", onClick = onEdit)
                ActionButton("삭제", tone = ActionTone.DangerSoft, enabled = !busy, onClick = onDelete)
            }
        }
    }
}
