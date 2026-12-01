package com.ssalmuk.card.ui

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.ssalmuk.card.data.Repository
import com.ssalmuk.card.domain.ClaudeParser
import com.ssalmuk.card.domain.KeywordParser
import com.ssalmuk.card.domain.ParseFailure
import com.ssalmuk.card.domain.ParsedEvent
import com.ssalmuk.card.model.AppData
import com.ssalmuk.card.model.CardEvent
import com.ssalmuk.card.model.EVENT_TYPES
import com.ssalmuk.card.model.iso
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.util.UUID

/** 페이지의 접힌 유의사항을 펼치고 화면에 보이는 본문 텍스트를 가져오는 스크립트 */
private const val CAPTURE_JS = """
(function(){
  try{document.querySelectorAll('details').forEach(function(d){d.open=true});}catch(e){}
  return document.body ? document.body.innerText : '';
})()
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RegisterScreen(repo: Repository, data: AppData, url: String, onUrlChange: (String) -> Unit, onSaved: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf("") }
    var loadedUrl by remember { mutableStateOf<String?>(null) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var parsed by remember { mutableStateOf<ParsedEvent?>(null) }
    val hasKey = data.settings.apiKey.isNotBlank()

    if (loadedUrl == null && url.startsWith("http")) loadedUrl = url

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Gap) {
        Text("링크로 이벤트 등록", fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text("1) 링크 열기 2) 유의사항 펼치고 '본문 가져오기' 3) 분석 4) 원문과 대조해서 저장", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextIn("이벤트 링크", url, Modifier.weight(1f)) { onUrlChange(it.trim()) }
            Button(enabled = url.startsWith("http"), onClick = { loadedUrl = url; web?.loadUrl(url) }) { Text("페이지 열기") }
        }
        loadedUrl?.let { target ->
            Panel(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("페이지에서 '유의사항', '꼭 알아두세요' 같은 접힌 부분을 먼저 눌러 펼친 뒤 가져와", fontSize = 13.sp)
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                webViewClient = WebViewClient()
                                loadUrl(target)
                                web = this
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(460.dp),
                    )
                    Button(onClick = {
                        web?.evaluateJavascript(CAPTURE_JS) { raw ->
                            val text = runCatching { Json.parseToJsonElement(raw).jsonPrimitive.content }.getOrDefault("")
                            if (text.isBlank()) message = "본문을 못 가져왔어. 페이지가 다 열린 뒤 다시 눌러줘"
                            else { source = text.take(100_000); message = "본문 ${source.length}자 가져옴" }
                        }
                    }) { Text("본문 가져오기") }
                }
            }
        }
        OutlinedTextField(
            value = source, onValueChange = { source = it }, label = { Text("원문 (가져온 본문 또는 직접 붙여넣기)") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 360.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = source.isNotBlank() && !busy, onClick = {
                busy = true; message = null
                scope.launch {
                    parsed = if (hasKey) try {
                        ClaudeParser.parse(source, data.settings.apiKey, data.settings.model)
                    } catch (e: ParseFailure) {
                        message = e.message + " → 키워드 추출로 대신했어"
                        KeywordParser.parse(source)
                    } else KeywordParser.parse(source)
                    busy = false
                }
            }) { Text(if (busy) "분석 중…" else if (hasKey) "Claude로 분석" else "키워드로 추출") }
            if (!hasKey) Text("설정에 Claude API 키를 넣으면 금액·날짜·숙지 문제까지 자동으로 뽑아", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        message?.let { Text(it, fontSize = 13.sp, color = Palette.brick) }

        parsed?.let { p ->
            ReviewForm(p, data, onDiscard = { parsed = null }, onSave = { ev ->
                repo.upsertEvent(ev.copy(url = url, sourceText = source))
                parsed = null; source = ""; loadedUrl = null
                onSaved(ev.id)
            })
        }
    }
}

/** 분석 결과를 사용자가 확인·수정하는 폼. 편집 화면에도 재사용. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventFields(initial: CardEvent, issuers: List<String>, quotes: Map<String, String> = emptyMap(), onChange: (CardEvent) -> Unit) {
    var e by remember(initial.id) { mutableStateOf(initial) }
    fun set(n: CardEvent) { e = n; onChange(n) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Choice("카드사", e.issuer, (issuers + e.issuer).filter { it.isNotBlank() }.distinct(), Modifier.weight(1f)) { set(e.copy(issuer = it)) }
            TextIn("카드·행사 이름", e.cardName, Modifier.weight(1f)) { set(e.copy(cardName = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Choice("유형", e.type, EVENT_TYPES, Modifier.weight(1f)) { set(e.copy(type = it)) }
            TextIn("응모·발급 경로", e.channel, Modifier.weight(1f)) { set(e.copy(channel = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) { NumberField("캐시백(원)", e.reward.takeIf { it > 0 }, Modifier.fillMaxWidth()) { set(e.copy(reward = it ?: 0)) }; Quote(quotes["reward"].orEmpty()) }
            Column(Modifier.weight(1f)) { NumberField("목표 실적(원)", e.target.takeIf { it > 0 }, Modifier.fillMaxWidth()) { set(e.copy(target = it ?: 0)) }; Quote(quotes["target"].orEmpty()) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) { TextIn("지정 결제수단", e.payMethod, Modifier.fillMaxWidth()) { set(e.copy(payMethod = it)) }; Quote(quotes["pay_method"].orEmpty()) }
            NumberField("연회비(원)", e.annualFee.takeIf { it > 0 }, Modifier.weight(1f)) { set(e.copy(annualFee = it ?: 0)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DateField("행사 시작", e.eventStart, Modifier.weight(1f)) { set(e.copy(eventStart = it)) }
            DateField("행사 종료(신청 마감)", e.eventEnd, Modifier.weight(1f)) { set(e.copy(eventEnd = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DateField("응모일", e.appliedOn, Modifier.weight(1f)) { set(e.copy(appliedOn = it)) }
            DateField("발급완료일", e.issuedOn, Modifier.weight(1f)) { set(e.copy(issuedOn = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) { DateField("실적 마감", e.spendEnd, Modifier.fillMaxWidth()) { set(e.copy(spendEnd = it)) }; Quote(quotes["spend_end"].orEmpty()) }
            Column(Modifier.weight(1f)) { DateField("지급 예정", e.payoutExpected, Modifier.fillMaxWidth()) { set(e.copy(payoutExpected = it)) }; Quote(quotes["payout_expected"].orEmpty()) }
        }
        DateField("캐시백 지급 확인일", e.payoutReceivedOn, Modifier.fillMaxWidth()) { set(e.copy(payoutReceivedOn = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                NumberField("유지 의무 개월 (환수 조건, 없으면 비움)", e.keepMonths.toLong().takeIf { it > 0 }, Modifier.fillMaxWidth()) { set(e.copy(keepMonths = (it ?: 0).toInt().coerceAtMost(60))) }
                Quote(quotes["keep_months"].orEmpty())
            }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = e.keepFromPayout, onCheckedChange = { set(e.copy(keepFromPayout = it)) })
                Text(if (e.keepFromPayout) "지급일 기준" else "발급일 기준", Modifier.padding(start = 8.dp))
            }
        }
        TextIn("메모", e.memo, Modifier.fillMaxWidth(), singleLine = false) { set(e.copy(memo = it)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Choice(label: String, value: String, options: List<String>, modifier: Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }, modifier = modifier) {
        OutlinedTextField(value = value, onValueChange = {}, readOnly = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth())
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(o) }, onClick = { onPick(o); open = false }) }
        }
    }
}

@Composable
private fun ReviewForm(p: ParsedEvent, data: AppData, onDiscard: () -> Unit, onSave: (CardEvent) -> Unit) {
    val today = LocalDate.now()
    var ev by remember(p) {
        mutableStateOf(
            CardEvent(
                id = UUID.randomUUID().toString(), issuer = p.issuer, cardName = p.cardName.ifBlank { "대상 카드" }, type = p.type,
                channel = p.channel, registeredOn = today.iso(), reward = p.reward ?: 0, target = p.target ?: 0, payMethod = p.payMethod,
                annualFee = p.annualFee ?: 0, eventStart = p.eventStart, eventEnd = p.eventEnd, spendEnd = p.spendEnd,
                payoutExpected = p.payoutExpected, keepMonths = p.keepMonths ?: 0, keepFromPayout = p.keepFromPayout,
                caveats = p.caveats, quiz = p.quiz,
            )
        )
    }
    Panel(Modifier.fillMaxWidth(), border = MaterialTheme.colorScheme.primary) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("분석 결과 확인", p.method)
            EventFields(ev, data.issuers.map { it.name }, p.quotes) { ev = it }
            Text("주의사항 ${p.caveats.size}개" + if (p.quiz.isNotEmpty()) " · 숙지 문제 ${p.quiz.size}개" else "", fontWeight = FontWeight.Bold)
            p.caveats.forEach { c -> Text("[${c.stage.label}] ${c.text}", fontSize = 13.sp, color = if (c.highRisk) Palette.brick else MaterialTheme.colorScheme.onSurface) }
            if (ev.keepMonths == 0) Text("유지 의무(환수 조건)가 비어 있어. 원문에 '○개월 내 해지 시' 같은 문장이 정말 없는지 확인해", fontSize = 13.sp, color = Palette.brick)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDiscard) { Text("버리기") }
                Button(enabled = ev.issuer.isNotBlank(), onClick = { onSave(ev) }) { Text("저장") }
            }
        }
    }
}

@Composable
fun EditEventDialog(e: CardEvent, onDismiss: () -> Unit, onSave: (CardEvent) -> Unit) {
    var cur by remember(e.id) { mutableStateOf(e) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("조건·일정 편집") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { EventFields(e, emptyList()) { cur = it } } },
        confirmButton = { Button(onClick = { onSave(cur) }) { Text("저장") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
