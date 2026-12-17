package kr.co.takeaseat.app.ui.calendar

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import kr.co.takeaseat.app.domain.ReservationDiff
import kr.co.takeaseat.app.domain.CustomerMemoTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.MessageKind
import kr.co.takeaseat.app.domain.NoticeLine
import kr.co.takeaseat.app.domain.formatNoticeTime
import kr.co.takeaseat.app.domain.noticeLabel
import kr.co.takeaseat.app.domain.noticeLines
import kr.co.takeaseat.app.domain.toDateKey
import java.time.LocalDate
import androidx.compose.material3.minimumInteractiveComponentSize
import kr.co.takeaseat.app.domain.Reservation
import kr.co.takeaseat.app.domain.ReservationStatus
import kr.co.takeaseat.app.domain.StoreLabels
import kr.co.takeaseat.app.domain.formatPrice
import kr.co.takeaseat.app.domain.formatTel
import kr.co.takeaseat.app.domain.hasCompletedPayment
import kr.co.takeaseat.app.domain.paymentEntriesOf
import kr.co.takeaseat.app.domain.showsNaverDepositLine
import kr.co.takeaseat.app.ui.components.AssigneeLabel
import kr.co.takeaseat.app.ui.components.LabelBadge
import kr.co.takeaseat.app.ui.components.LabelTone
import kr.co.takeaseat.app.ui.components.NewCustomerBadge
import kr.co.takeaseat.app.ui.components.ServiceChipList
import kr.co.takeaseat.app.ui.components.StatusBadge
import kr.co.takeaseat.app.ui.components.hexColor
import kr.co.takeaseat.app.ui.components.backgroundForWhiteText
import kr.co.takeaseat.app.ui.components.lineBox
import kr.co.takeaseat.app.ui.components.LoadError
import kr.co.takeaseat.app.ui.customers.LoadingText
import kr.co.takeaseat.app.ui.Load
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.drawBehindThemed
import kr.co.takeaseat.app.ui.theme.TasShapes
import kr.co.takeaseat.app.ui.theme.TasSizes

/**
 * 웹 `ReservationViewSection` 이식 — 예약 상세(보기). 행 차례·조건이 웹과 같다(웹 dl: 항목명 60 + 값, 간격 8/12).
 * 회원권·쿠폰 행은 로그인 전용이라 게스트에선 없다.
 */
@Composable
fun ReservationDetailView(
    reservation: Reservation,
    customer: Customer?,
    isNewCustomer: Boolean,
    displayPrice: Int,
    assigneeName: String,
    assigneeColor: Color,
    serviceColorMap: Map<String, String>,
    labels: StoreLabels,
    historyCount: Load<Int> = Load.Ready(0), // 서버 모드는 받기 전 Loading, 실패면 Failed(웹 #370)
    onOpenHistory: () -> Unit = {},
    onRetryHistory: () -> Unit = {},
    onCustomerClick: (() -> Unit)? = null,
    onSendMessage: (() -> Unit)? = null,
    onUndoNotice: (MessageKind) -> Unit = {},
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (reservation.status) {
            ReservationStatus.CANCELLED -> DetailRow("상태") { StatusBadge("cancelled", "취소") }
            ReservationStatus.NOSHOW -> DetailRow("상태") { StatusBadge("noshow", "노쇼") }
            ReservationStatus.COMPLETED -> DetailRow("상태") { StatusBadge("completed", "완료") }
            ReservationStatus.REQUESTED -> DetailRow("상태") { StatusBadge("requested", "확정대기") }
        }
        DetailRow("날짜") { DetailText(reservation.date) }
        DetailRow("시간") { DetailText("${reservation.startTime} ~ ${reservation.endTime}") }
        DetailRow(labels.service) { ServiceChipList(reservation.service, serviceColorMap) }
        DetailRow("가격") { DetailText(formatPrice(displayPrice)) }
        DetailRow("결제") { PaymentValue(reservation) }
        DetailRow("고객명") {
            // 웹 StyledCustomerButton — 파란 링크(#1967D2, 13), 누르면 고객 상세. 누르는 자리 높이 24 이상.
            Row(
                Modifier
                    .heightIn(min = 24.dp)
                    .then(if (customer != null && onCustomerClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "고객 정보 보기", onClick = onCustomerClick) else Modifier),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isNewCustomer) NewCustomerBadge()
                DetailText(customer?.name ?: "-", color = if (customer != null && onCustomerClick != null) TasColors.Link else TasColors.Black)
            }
        }
        DetailRow("연락처") {
            val tel = customer?.tel.orEmpty()
            if (tel.isEmpty()) {
                DetailText("-")
            } else {
                // 웹 tel: 링크 — 누르면 전화 앱(번호만 채운다, 바로 걸지 않는다)
                DetailText(
                    formatTel(tel),
                    Modifier.clickable(role = Role.Button, onClickLabel = "전화 걸기") {
                        // 전화 앱이 없는 기기(와이파이 태블릿·업무 프로필)에선 열 곳이 없다 — 앱이 죽지 않게 넘어간다.
                        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$tel"))) }
                    },
                )
            }
        }
        val memoTags = customer?.memoTags.orEmpty()
        if (memoTags.isNotEmpty()) {
            DetailRow("고객 메모") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    memoTags.forEach { MemoTag(it) }
                }
            }
        }
        reservation.memo?.trim()?.takeIf { it.isNotEmpty() }?.let { memo -> DetailRow("요청사항") { DetailText(memo) } }
        DetailRow("적립금") { DetailText(formatPrice(customer?.points ?: 0)) }
        DetailRow(labels.assignee) { AssigneeLabel(assigneeName, assigneeColor) }
        DetailRow("예약경로") {
            val bookingId = reservation.naverBookingId?.takeIf { it.isNotEmpty() }
            if (bookingId != null) NaverBookingInfo(bookingId, reservation.naverBookingUrl)
            else LabelBadge(reservation.channel ?: "전화예약", LabelTone.Info, fontSize = TasSizes.TinyFont)
        }
        // 웹 — 서버가 보내지 않는다. 사장님이 복사·문자·카카오톡으로 보낼 글을 준비한다(지운 고객·확정대기는 없음)
        // 아래 줄은 버튼을 누른 기록이다(실제 전송 확인 아님). 직원·기기 사이에 같은 값이 보인다
        if (onSendMessage != null) SectionButton("손님에게 안내 보내기", onSendMessage) {
            NoticeList(noticeLines(reservation, LocalDate.now().toDateKey()), onUndoNotice)
        }
        when (historyCount) {
            Load.Loading -> HistoryStatus { LoadingText(inline = true) }
            Load.Failed -> HistoryStatus { LoadError("변경 이력을 불러오지 못했어요", onRetryHistory, small = true) }
            is Load.Ready -> if (historyCount.value > 0) SectionButton("변경 이력 (${historyCount.value})", onOpenHistory)
        }
    }
}

/** 웹 StyledHistorySection 자리(위 구분선)에 버튼 대신 불러오는 중·다시 시도. */
@Composable
private fun HistoryStatus(content: @Composable () -> Unit) {
    Box(
        Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .drawBehindThemed { colors -> drawRect(colors.LightGray, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
            .padding(top = 12.dp),
    ) { content() }
}

/** 웹 StyledHistorySection + StyledHistoryButton — 위 구분선(위 16·안 12), 흰 바탕 버튼("변경 이력 (N)"·"손님에게 안내 보내기") + 오른쪽 ›. */
@Composable
private fun SectionButton(text: String, onClick: () -> Unit, below: @Composable () -> Unit = {}) {
    Column(
        Modifier
            .padding(top = 8.dp) // 행 간격 8 + 8 = 웹 margin-top 16
            .fillMaxWidth()
            .drawBehindThemed { colors -> drawRect(colors.LightGray, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
            .padding(top = 12.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(TasColors.Surface)
                .border(1.dp, TasColors.LightGray, RoundedCornerShape(6.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).lineBox(14.sp, TasSizes.SmallFont))
            Text("\u203A", color = TasColors.Gray, fontSize = TasSizes.LargeFont, modifier = Modifier.clearAndSetSemantics {})
        }
        below()
    }
}

/**
 * 웹 StyledNoticeList — "확정 안내 보냄 12/8 14:02 [보냄 취소]" · "전날 안내 아직 안 보냄"(흐린 글씨).
 * 좁거나 글씨가 크면 '보냄 취소'가 다음 줄로(웹 flex-wrap). 누르는 자리는 48(웹 32 보다 크다, 안드로이드 접근성).
 */
@Composable
private fun NoticeList(lines: List<NoticeLine>, onUndo: (MessageKind) -> Unit) {
    if (lines.isEmpty()) return
    Column(Modifier.padding(top = 8.dp)) {
        lines.forEach { (kind, sent) ->
            FlowRow(Modifier.fillMaxWidth().heightIn(min = 32.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "${kind.noticeLabel} ${if (sent != null) "보냄 ${formatNoticeTime(sent.at)}" else "아직 안 보냄"}",
                    color = if (sent != null) TasColors.DarkGray else TasColors.DarkGray2,
                    fontSize = TasSizes.SmallFont,
                    modifier = Modifier.align(Alignment.CenterVertically).padding(end = 8.dp),
                )
                if (sent != null) {
                    Text(
                        "보냄 취소",
                        color = TasColors.DarkGray,
                        fontSize = TasSizes.SmallFont,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .minimumInteractiveComponentSize()
                            .clickable(role = Role.Button) { onUndo(kind) }
                            .semantics { contentDescription = "${kind.noticeLabel} 보냄 취소" }
                            .padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

/** 결제 — 배지는 위 한 줄, 아래에 종류·금액 목록(웹 v0.64.1). */
@Composable
private fun PaymentValue(reservation: Reservation) {
    val entries = paymentEntriesOf(reservation)
    val paid = hasCompletedPayment(reservation)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StatusBadge(if (paid) "paid" else "unpaid", if (paid) "결제완료" else "미결제")
        if (paid && entries.isEmpty()) DetailText("미입력", color = TasColors.DarkGray2)
        if (entries.isNotEmpty()) {
            Column(Modifier.widthIn(max = 220.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                entries.forEach { entry ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                        DetailText(entry.method, Modifier.weight(1f))
                        DetailText(formatPrice(entry.amount), style = LocalTextStyle.current.merge(TabularNums))
                    }
                }
            }
        }
    }
    // 웹은 결제 묶음(아래 2px) 다음 형제라 간격이 2 — 위 묶음의 6 간격에 넣지 않는다.
    if (showsNaverDepositLine(reservation, entries)) NaverDepositLine(reservation.naverDeposit ?: 0, Modifier.padding(top = 2.dp))
}

/** 웹 StyledNaverDepositLine — 연두 상자 + N 로고 + "네이버 예약 확정 예약금 N원". */
@Composable
private fun NaverDepositLine(deposit: Int, modifier: Modifier = Modifier) {
    val shape = TasShapes.RadiusMd
    Row(
        modifier
            .background(TasColors.SuccessBg, shape)
            .border(1.dp, TasColors.SuccessBorder, shape)
            .padding(horizontal = 8.dp, vertical = 4.dp), // 웹 패딩 3/7 + 바깥 테두리 1
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(NaverLogo, contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(14.dp))
        Text("네이버 예약 확정 예약금", color = TasColors.Black, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
        Text(formatPrice(deposit), color = TasColors.Black, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.SemiBold)
    }
}

private val NaverLogo: ImageVector = ImageVector.Builder(defaultWidth = 20.dp, defaultHeight = 20.dp, viewportWidth = 20f, viewportHeight = 20f)
    .addPath(PathParser().parsePathString("M4 0H16A4 4 0 0 1 20 4V16A4 4 0 0 1 16 20H4A4 4 0 0 1 0 16V4A4 4 0 0 1 4 0Z").toNodes(), fill = SolidColor(Color(0xFF03C75A)))
    .addPath(PathParser().parsePathString("M11.7 13.1L8.1 8.2V13.1H6V6h2.4l3.5 4.8V6H14v7.1h-2.3z").toNodes(), fill = SolidColor(Color.White))
    .build()

/** 웹 `NaverBookingInfo` + 안내 — 네이버예약 태그 · 예약번호 · 바로가기, 아래 초록 안내. */
@Composable
private fun NaverBookingInfo(bookingId: String, bookingUrl: String?) {
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        LabelBadge("네이버예약", LabelTone.Brand, fontSize = TasSizes.TinyFont)
        Text(bookingId, color = TasColors.DarkGray, fontSize = TasSizes.XSmallFont)
        if (!bookingUrl.isNullOrEmpty()) {
            Text(
                "바로가기 ↗",
                color = TasColors.SuccessText, // 웹 바로가기 #00803C 자리 — 흰 바탕 대비 4.5 이상(브랜드 #03C75A 는 2.3)
                fontSize = TasSizes.XSmallFont,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(role = Role.Button, onClickLabel = "네이버 예약 열기") {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(bookingUrl))) }
                },
            )
        }
    }
    Text(
        "네이버예약의 실제 변경/취소는 스마트플레이스 통해서 가능합니다.",
        color = TasColors.SuccessText,
        fontSize = TasSizes.SmallFont,
        lineHeight = 1.45.em,
        // 웹 word-break: keep-all — 한글을 글자마다 끊지 않는다(안드로이드 13+, 그 아래는 기본 줄바꿈)
        style = LocalTextStyle.current.copy(lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase)),
        modifier = Modifier
            .padding(top = 8.dp)
            // 따로 읽는다 — 행에 합치면 바로가기보다 먼저 읽혀 보이는 차례와 어긋난다.
            .semantics(mergeDescendants = true) {}
            .background(Color(3, 199, 90).copy(alpha = 0.08f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
    )
}

/** 웹 dt(60, 13 500 #525252) + dd(13). 낭독기는 항목명·값을 한 번에 읽는다(누를 수 있는 값은 따로 남는다). */
@Composable
private fun DetailRow(term: String, gap: androidx.compose.ui.unit.Dp = 12.dp, value: @Composable ColumnScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(gap)) {
        Text(
            term,
            color = TasColors.DarkGray,
            fontSize = TasSizes.MediumFont,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(60.dp),
        )
        Column(Modifier.weight(1f), content = value)
    }
}

@Composable
private fun DetailText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = TasColors.Black,
    style: androidx.compose.ui.text.TextStyle = LocalTextStyle.current,
) {
    Text(text, color = color, fontSize = TasSizes.MediumFont, style = style, modifier = modifier)
}

/**
 * 웹 `ReservationStaticDiffSection`(취소·노쇼 확인) / 예약 전환 확인창 본문 — 색 문구 + 서비스·날짜·시간·고객명.
 * [boxed] = 취소·노쇼(옅은 회색 상자, 간격 4/10). 예약 전환은 상자 없이 간격 8/12, 문구 아래 16.
 */
@Composable
internal fun ReservationConfirmSummary(
    message: String,
    color: Color,
    reservation: Reservation,
    customerName: String,
    labels: StoreLabels,
    boxed: Boolean = true,
) {
    Text(
        message,
        color = color,
        fontSize = 14.sp, // --modal-message-font
        fontWeight = FontWeight.SemiBold,
        lineHeight = (14 * 1.55).sp,
        // 버튼을 누르면 본문이 확인 문구로 바뀐다 — 낭독기가 바뀐 걸 알게 읽어 준다.
        modifier = Modifier.padding(bottom = if (boxed) 10.dp else 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
    Column(
        (if (boxed) Modifier.fillMaxWidth().background(TasColors.Black10, TasShapes.RadiusMd).padding(12.dp) else Modifier.fillMaxWidth()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val gap = if (boxed) 10.dp else 12.dp
        DetailRow(labels.service, gap) { DetailText(reservation.service) }
        DetailRow("날짜", gap) { DetailText(reservation.date) }
        DetailRow("시간", gap) { DetailText("${reservation.startTime} ~ ${reservation.endTime}") }
        DetailRow("고객명", gap) { DetailText(customerName) }
    }
}

/** 고객 메모 태그 — 웹 ColorTag 알약(흰 글자, 밝은 색은 같은 색을 진하게). 높이 22, 기준선 가운데(한 줄·말줄임 — 웹은 줄을 바꾼다). */
@Composable
private fun MemoTag(tag: CustomerMemoTag) {
    Text(
        tag.text,
        color = Color.White,
        fontSize = TasSizes.XSmallFont,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .background(backgroundForWhiteText(hexColor(tag.color)), TasShapes.Chip)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .lineBox(18.sp, TasSizes.XSmallFont),
    )
}

/** 웹 ReservationEditSection 머리 — 변경할 때 위에 고객 메모(테두리 상자 10 둥글게, 아래 14). */
@Composable
internal fun EditMemoSection(tags: List<CustomerMemoTag>) {
    if (tags.isEmpty()) return
    Column(
        Modifier
            .padding(bottom = 14.dp)
            .fillMaxWidth()
            .border(1.dp, TasColors.LightGray, RoundedCornerShape(10.dp))
            .background(TasColors.BgSubtle90, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("고객 메모", color = TasColors.DarkGray, fontSize = TasSizes.SmallFont, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.forEach { MemoTag(it) }
        }
    }
}

/**
 * 웹 `ReservationDiffSection` — 변경 확인. 문구 + 회색 상자에 항목마다 "예전(빨강 취소선) → 새 값(초록 굵게)".
 * [color] 없으면 웹 기본 #111827, 과거 시간이면 --caution-color.
 */
@Composable
internal fun ReservationDiffSummary(message: String, diffs: List<ReservationDiff>, color: Color = TasColors.Ink) {
    Text(
        message,
        color = color,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = (14 * 1.55).sp,
        modifier = Modifier.padding(bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
    if (diffs.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().background(TasColors.Black10, TasShapes.RadiusMd).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        diffs.forEach { diff ->
            DetailRow(diff.label, 10.dp) { DiffValue(diff, TasSizes.SmallFont, 8.dp) }
        }
    }
}

/** 웹 StyledDiffGridDel → StyledDiffGridIns — 예전 값(빨강 취소선) → 새 값(초록 굵게). 변경 확인·변경 이력이 같이 쓴다. */
@Composable
internal fun DiffValue(diff: ReservationDiff, fontSize: androidx.compose.ui.unit.TextUnit, gap: androidx.compose.ui.unit.Dp) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), itemVerticalAlignment = Alignment.CenterVertically) {
        Text(
            diff.before,
            color = TasColors.Danger,
            fontSize = fontSize,
            style = LocalTextStyle.current.copy(textDecoration = TextDecoration.LineThrough),
            modifier = Modifier.semantics { contentDescription = "예전 ${diff.before}" },
        )
        Text(
            "→\u00a0${diff.after}",
            color = TasColors.Success,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { contentDescription = "새 값 ${diff.after}" },
        )
    }
}
