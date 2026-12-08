package kr.co.takeaseat.app.ui.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.findMatchRange
import kr.co.takeaseat.app.domain.formatTel
import kr.co.takeaseat.app.domain.headerSearchCustomers
import kr.co.takeaseat.app.ui.components.DetailSheet
import kr.co.takeaseat.app.ui.components.TasTextField
import kr.co.takeaseat.app.ui.components.svgLineIcon
import kr.co.takeaseat.app.ui.customers.highlightMatch
import kr.co.takeaseat.app.ui.theme.TasColors
import kr.co.takeaseat.app.ui.theme.TasShapes
import kr.co.takeaseat.app.ui.theme.TasSizes

/** 웹 헤더 고객검색 버튼(StyledCustomerSearchButton) — 종과 같은 32 투명 버튼, 진회색 돋보기. */
@Composable
fun CustomerSearchButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .minimumInteractiveComponentSize() // 보이는 칸은 32, 누르는 자리는 48(접근성)
            .size(32.dp)
            .clip(TasShapes.RadiusMd)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "고객검색" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(searchIcon, contentDescription = null, tint = TasColors.DarkGray, modifier = Modifier.size(18.dp))
    }
}

/** 웹 HeaderSearchLayer — 검색 칸(열리면 바로 입력) + 이름순 결과(이름 강조·연락처). 고르면 그 고객 상세. */
@Composable
fun CustomerSearchSheet(customers: List<Customer>, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    val results = remember(customers, term) { headerSearchCustomers(customers, term) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    DetailSheet(title = "고객 검색", onDismiss = onDismiss, scrollable = false) {
        TasTextField(
            label = "고객 검색",
            value = query,
            onValueChange = { query = it },
            placeholder = "고객명 또는 연락처 검색",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            showLabel = false,
            modifier = Modifier.focusRequester(focus),
        )
        if (term.isNotEmpty() && results.isEmpty()) {
            Text("검색 결과 없음", color = TasColors.DarkGray2, fontSize = TasSizes.MediumFont, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(24.dp).padding(bottom = 24.dp)) // 아래는 시트 여백 몫까지
        } else {
            // 고객이 많아도 보이는 줄만 그린다 — 전부 그리던 때는 고객 3천 명에서 열 때 2초 가까이 멈췄다
            LazyColumn(Modifier.padding(top = 4.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(results, key = { it.id }) { c ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(TasShapes.RadiusMd)
                            .clickable(role = Role.Button, onClickLabel = "고객 상세 열기") { onSelect(c.id) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(highlightMatch(c.name, findMatchRange(c.name, term)), color = TasColors.Black, fontSize = TasSizes.MediumFont, modifier = Modifier.weight(1f))
                        if (c.tel.isNotBlank()) Text(formatTel(c.tel), color = TasColors.DarkGray2, fontSize = TasSizes.SmallFont)
                    }
                }
            }
        }
    }
}

// 웹 StyledSearchIcon(viewBox 24, 선 2) — 원(cx 10.5 cy 10.5 r 7.5)을 호 두 개로.
private val searchIcon = svgLineIcon(24f, listOf("M3 10.5a7.5 7.5 0 1 0 15 0a7.5 7.5 0 1 0 -15 0", "M15.8 15.8L21 21"), strokeWidth = 2f)
