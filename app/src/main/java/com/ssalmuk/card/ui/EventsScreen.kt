package com.ssalmuk.card.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ssalmuk.card.data.Repository
import com.ssalmuk.card.domain.Schedule
import com.ssalmuk.card.model.AppData
import com.ssalmuk.card.model.CardEvent
import com.ssalmuk.card.model.CaveatStage
import com.ssalmuk.card.model.SpendLog
import com.ssalmuk.card.model.Stage
import com.ssalmuk.card.model.gateFor
import com.ssalmuk.card.model.iso
import com.ssalmuk.card.model.toDate
import java.time.LocalDate

private enum class Filter(val label: String) { ACTIVE("진행중"), WAITING("지급 대기"), KEEP("유지·해지"), ALL("전체") }

private fun Filter.match(e: CardEvent) = when (this) {
    Filter.ACTIVE -> e.stage <= Stage.ACHIEVED && e.cancelledOn == null
    Filter.WAITING -> e.stage == Stage.WAITING
    Filter.KEEP -> e.stage >= Stage.PAID
    Filter.ALL -> true
}

@Composable
fun EventsScreen(repo: Repository, data: AppData, selected: String?, onSelect: (String?) -> Unit, onRegister: () -> Unit) {
    val wide = LocalConfiguration.current.screenWidthDp >= 840
    val today = LocalDate.now()
    val sel = data.events.find { it.id == selected }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) { EventList(data, today, selected, onSelect, onRegister) }
            Box(Modifier.width(470.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surface)) {
                if (sel != null) EventDetail(repo, data, sel, today, onDeleted = { onSelect(null) })
                else Text("왼쪽에서 이벤트를 골라", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    } else {
        if (sel != null) Column {
            TextButton(onClick = { onSelect(null) }) { Text("← 목록") }
            EventDetail(repo, data, sel, today, onDeleted = { onSelect(null) })
        } else EventList(data, today, selected, onSelect, onRegister)
    }
}

@Composable
private fun EventList(data: AppData, today: LocalDate, selected: String?, onSelect: (String?) -> Unit, onRegister: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf(Filter.ACTIVE) }
    val agenda = remember(data, today) { Schedule.agenda(data, today) }
    val urgent = agenda.filter { it.urgent && !it.date.isAfter(today.plusDays(7)) }
    val active = data.events.filter { it.stage < Stage.PAID && it.cancelledOn == null }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("카드이벤트 트래커", fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Text("${today.year}년 ${today.monthValue}월 ${today.dayOfMonth}일", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = onRegister) { Text("+ 링크로 등록") }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("진행 중", "${active.size}건", Modifier.weight(1f))
                Stat("받을 예정", man(active.sumOf { it.reward }) + "원", Modifier.weight(1f))
                Stat("7일 안 챙길 일", "${urgent.size}건", Modifier.weight(1f), red = urgent.isNotEmpty())
                Stat("받은 금액", man(data.events.filter { it.payoutReceivedOn != null }.sumOf { it.reward }) + "원", Modifier.weight(1f))
            }
        }
        if (urgent.isNotEmpty()) item {
            Panel(Modifier.fillMaxWidth(), border = Palette.brick) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("지금 챙길 일", fontWeight = FontWeight.Bold, color = Palette.brick)
                    urgent.take(6).forEach { a ->
                        Row(Modifier.fillMaxWidth().clickable { a.eventId?.let(onSelect) }, verticalAlignment = Alignment.CenterVertically) {
                            Text(dday(Schedule.daysBetween(today, a.date)), Modifier.width(56.dp), fontWeight = FontWeight.Bold, color = Palette.brick)
                            Column { Text(a.title, fontSize = 14.sp); Text(a.detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Filter.entries.forEach { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }) }
            }
        }
        val list = data.events.filter { filter.match(it) }
        if (list.isEmpty()) item {
            Text(if (data.events.isEmpty()) "아직 이벤트가 없어. 카드사 이벤트 페이지에서 공유 → 쌀먹 카드를 누르거나 '링크로 등록'을 눌러." else "해당하는 이벤트가 없어",
                Modifier.padding(vertical = 40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(list, key = { it.id }) { e -> EventRow(e, today, e.id == selected) { onSelect(e.id) } }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier, red: Boolean = false) {
    Panel(modifier) {
        Column {
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = if (red) Palette.brick else MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun nextDeadline(e: CardEvent, today: LocalDate): Pair<String, Long?> {
    fun d(s: String?) = s.toDate()?.let { Schedule.daysBetween(today, it) }
    return when {
        e.stage <= Stage.APPLIED -> "신청 마감" to d(e.eventEnd)
        e.stage <= Stage.SPENDING -> "실적 마감" to d(e.spendEnd)
        e.stage <= Stage.WAITING -> "지급 예정" to d(e.payoutExpected)
        else -> "해지 가능" to null
    }
}

@Composable
private fun EventRow(e: CardEvent, today: LocalDate, selected: Boolean, onClick: () -> Unit) {
    val pct = if (e.target > 0) e.spent.toFloat() / e.target else 0f
    val (label, d) = nextDeadline(e, today)
    Panel(Modifier.fillMaxWidth().clickable(onClick = onClick), border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1.3f)) {
                    Text("${e.issuer} ${e.cardName}", fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
                    Text("${e.type} · ${e.channel.ifBlank { "경로 미입력" }} · ${e.stage.label}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Meter(pct, pct >= 1f)
                    Text("${man(e.spent)} / ${man(e.target)}원 · ${(pct * 100).toInt()}%", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(man(e.reward), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    if (d != null) Text("$label ${dday(d)}", fontSize = 13.sp, color = if (d <= 7) Palette.brick else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (d <= 7) FontWeight.Bold else FontWeight.Normal)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (e.learned) Tag("숙지 완료", Tone.OK) else Tag("숙지 전", Tone.RED)
                if (e.highRisks.isNotEmpty()) Tag("고위험 ${e.highRisks.size}", Tone.RED)
                if (e.issuedOn != null && e.appliedOn == null && e.stage < Stage.PAID) Tag("응모 기록 없음", Tone.RED)
                if (e.sourceText.isNotBlank()) Tag("원문 보관")
                if (e.cancelledOn != null) Tag("해지 ${md(e.cancelledOn)}")
            }
            StageTrack(e.stage)
        }
    }
}

@Composable
private fun StageTrack(stage: Stage) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Stage.entries.forEach { s ->
            Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(
                when { s < stage -> MaterialTheme.colorScheme.primary; s == stage -> Palette.brick; else -> MaterialTheme.colorScheme.outline }
            ))
        }
    }
}

/* ---------------- detail ---------------- */

@Composable
private fun EventDetail(repo: Repository, data: AppData, e: CardEvent, today: LocalDate, onDeleted: () -> Unit) {
    var tab by rememberSaveable(e.id) { mutableIntStateOf(if (e.learned) 0 else 1) }
    var editing by remember(e.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Gap) {
        Text("${e.type} · ${e.channel}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("${e.issuer} ${e.cardName}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(won(e.reward), fontSize = 38.sp, fontWeight = FontWeight.Bold)
        Text("실적 ${won(e.target)} 이상" + (if (e.payMethod.isNotBlank()) " · ${e.payMethod}로 결제" else ""), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (e.highRisks.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.brickBg).padding(12.dp)) {
                Text("놓치면 돈 잃는 조건", fontWeight = FontWeight.Bold, color = Palette.brick)
                e.highRisks.forEach { Text("• ${it.text}", color = Palette.brick, fontSize = 14.sp) }
            }
        }
        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surface) {
            listOf("진행", "주의사항" + if (e.learned) "" else " ●", "해지", "원문").forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
            }
        }
        when (tab) {
            0 -> ProgressTab(repo, data, e, today, onNeedLearn = { tab = 1 }, onEdit = { editing = true }, onDeleted = onDeleted)
            1 -> CaveatTab(repo, e)
            2 -> CancelTab(repo, data, e, today)
            else -> SourceTab(e)
        }
    }
    if (editing) EditEventDialog(e, onDismiss = { editing = false }, onSave = { repo.upsertEvent(it); editing = false })
}

@Composable
private fun ProgressTab(repo: Repository, data: AppData, e: CardEvent, today: LocalDate, onNeedLearn: () -> Unit, onEdit: () -> Unit, onDeleted: () -> Unit) {
    var amount by remember(e.id) { mutableStateOf<Long?>(null) }
    var gate by remember(e.id) { mutableStateOf<Stage?>(null) }
    var confirmDelete by remember(e.id) { mutableStateOf(false) }
    val left = (e.target - e.spent).coerceAtLeast(0)

    // 단계별 바로가기
    Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("오늘 한 일 기록")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (e.appliedOn == null) OutlinedButton(onClick = { repo.editEvent(e.id) { it.copy(appliedOn = today.iso(), stage = maxOf(it.stage, Stage.APPLIED)) } }) { Text("응모함") }
                if (e.issuedOn == null) OutlinedButton(onClick = { repo.editEvent(e.id) { it.copy(issuedOn = today.iso(), stage = maxOf(it.stage, Stage.ISSUED)) } }) { Text("발급 완료") }
                if (e.payoutReceivedOn == null && e.stage >= Stage.ACHIEVED) OutlinedButton(onClick = { repo.editEvent(e.id) { it.copy(payoutReceivedOn = today.iso(), stage = maxOf(it.stage, Stage.PAID)) } }) { Text("캐시백 들어옴") }
            }
            Text("날짜가 다르면 아래 '조건·일정 편집'에서 고쳐", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (e.stage <= Stage.SPENDING) Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("실적 입력", "남은 금액 ${won(left)}" + (e.spendEnd?.let { " · 마감 ${md(it)} (${dday(Schedule.daysBetween(today, it.toDate()!!))})" } ?: ""))
            Meter(if (e.target > 0) e.spent.toFloat() / e.target else 0f, left == 0L)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NumberField("결제 금액(원)", amount, Modifier.weight(1f)) { amount = it }
                Button(enabled = (amount ?: 0) > 0, onClick = {
                    val a = amount ?: return@Button
                    repo.editEvent(e.id) {
                        val n = it.copy(spendLogs = it.spendLogs + SpendLog(today.iso(), a))
                        if (n.spent >= n.target && n.stage == Stage.SPENDING) n.copy(stage = Stage.ACHIEVED) else n
                    }
                    amount = null
                }) { Text("더하기") }
            }
            Schedule.dailyPace(e, today)?.let { Text("하루 평균 ${won(it)}씩 쓰면 맞출 수 있어" + if (e.payMethod.isNotBlank()) " · ${e.payMethod}로만" else "", fontSize = 13.sp) }
            if (e.spendLogs.isNotEmpty()) {
                Text("최근 기록", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                e.spendLogs.takeLast(5).reversed().forEach { l ->
                    Row { Text(md(l.date), Modifier.width(56.dp), fontSize = 13.sp); Text(won(l.amount), fontSize = 13.sp, modifier = Modifier.weight(1f)) }
                }
                TextButton(onClick = { repo.editEvent(e.id) { it.copy(spendLogs = it.spendLogs.dropLast(1)) } }) { Text("마지막 기록 취소") }
            }
        }
    }

    Column {
        Stage.entries.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(
                    when { s < e.stage -> MaterialTheme.colorScheme.primary; s == e.stage -> Palette.brick; else -> MaterialTheme.colorScheme.outline }))
                Text(s.label, Modifier.padding(start = 10.dp), fontWeight = if (s == e.stage) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val next = e.stage.next()
        Button(modifier = Modifier.weight(1f), enabled = next != null, onClick = {
            val n = next ?: return@Button
            when {
                !e.learned && n <= Stage.SPENDING -> onNeedLearn()
                e.caveats.any { it.stage in gateFor(n) } -> gate = n
                else -> repo.editEvent(e.id) { it.copy(stage = n) }
            }
        }) { Text(next?.let { "다음: ${it.label}" } ?: "종료됨") }
        OutlinedButton(modifier = Modifier.weight(1f), enabled = e.stage.prev() != null, onClick = { repo.editEvent(e.id) { it.copy(stage = it.stage.prev() ?: it.stage) } }) { Text("되돌리기") }
    }
    if (!e.learned && e.stage <= Stage.ISSUED) Text("주의사항 숙지를 끝내야 실적 단계까지 넘어갈 수 있어", fontSize = 12.sp, color = Palette.brick)

    Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle("조건·일정")
            KV("행사 기간", "${md(e.eventStart)} ~ ${md(e.eventEnd)}")
            KV("응모일", md(e.appliedOn)); KV("발급완료일", md(e.issuedOn)); KV("실적 마감", md(e.spendEnd))
            KV("지급 예정", md(e.payoutExpected)); KV("지급 확인", md(e.payoutReceivedOn))
            KV("연회비", if (e.annualFee > 0) won(e.annualFee) else "—")
            KV("유지 의무", if (e.keepMonths > 0) "${e.keepMonths}개월 (${if (e.keepFromPayout) "지급일" else "발급일"} 기준)" else "원문에 없음")
            KV("지정 결제수단", e.payMethod.ifBlank { "제한 없음" })
            OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("조건·일정 편집") }
        }
    }
    OutlinedButton(onClick = { if (confirmDelete) { repo.deleteEvent(e.id); onDeleted() } else confirmDelete = true },
        border = BorderStroke(1.dp, Palette.brick), modifier = Modifier.fillMaxWidth()) {
        Text(if (confirmDelete) "한 번 더 누르면 삭제" else "이벤트 삭제", color = Palette.brick)
    }

    gate?.let { target ->
        GateDialog(e, target, onDismiss = { gate = null }, onConfirm = { repo.editEvent(e.id) { it.copy(stage = target) }; gate = null })
    }
}

@Composable
private fun KV(k: String, v: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(k, Modifier.weight(1f), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(v, fontSize = 14.sp)
    }
}

/** 단계를 넘기기 전 해당 구간 주의사항을 하나씩 체크해야 확인 버튼이 켜짐 */
@Composable
private fun GateDialog(e: CardEvent, target: Stage, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val items = e.caveats.filter { it.stage in gateFor(target) }
    val checked = remember { mutableStateOf(setOf<String>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${target.label}(으)로 넘어가기 전에") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("이 단계에서 지켜야 할 조건이야. 하나씩 확인해야 넘어가.", fontSize = 13.sp)
                items.forEach { c ->
                    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 8.dp).clickable {
                        checked.value = if (c.id in checked.value) checked.value - c.id else checked.value + c.id
                    }) {
                        Checkbox(checked = c.id in checked.value, onCheckedChange = null)
                        Text(c.text, Modifier.padding(start = 8.dp, top = 2.dp), color = if (c.highRisk) Palette.brick else Color.Unspecified)
                    }
                }
            }
        },
        confirmButton = { Button(enabled = items.all { it.id in checked.value }, onClick = onConfirm) { Text("확인했고 넘어갈게") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
    )
}

@Composable
private fun CaveatTab(repo: Repository, e: CardEvent) {
    var quizIdx by remember(e.id) { mutableStateOf<Int?>(null) }
    var pick by remember(e.id) { mutableStateOf<Int?>(null) }
    var right by remember(e.id) { mutableIntStateOf(0) }
    if (e.quiz.isNotEmpty()) Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val i = quizIdx
            when {
                i == null -> {
                    SectionTitle("숙지 테스트 · ${e.quiz.size}문제", if (e.quizPassedOn != null) "통과 ${md(e.quizPassedOn)}" else "전부 맞혀야 숙지 완료")
                    Button(onClick = { quizIdx = 0; pick = null; right = 0 }) { Text(if (e.quizPassedOn != null) "다시 풀기" else "테스트 시작") }
                }
                i >= e.quiz.size -> {
                    val all = right == e.quiz.size
                    Text(if (all) "전부 맞혔어. 숙지 완료!" else "${e.quiz.size}문제 중 ${right}개 맞혔어. 전부 맞혀야 완료야", fontWeight = FontWeight.Bold)
                    Button(onClick = { quizIdx = if (all) null else 0; pick = null; right = 0 }) { Text(if (all) "닫기" else "다시 풀기") }
                }
                else -> {
                    val q = e.quiz[i]
                    Text("${i + 1} / ${e.quiz.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(q.question, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    q.options.forEachIndexed { k, o ->
                        val bg = when { pick == null -> MaterialTheme.colorScheme.surface; k == q.answer -> Palette.okBg; k == pick -> Palette.brickBg; else -> MaterialTheme.colorScheme.surface }
                        Text(o, Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(bg)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                            .clickable(enabled = pick == null) { pick = k; if (k == q.answer) right++ }.padding(14.dp))
                    }
                    if (pick != null) {
                        Quote(q.quote)
                        Button(onClick = {
                            val next = i + 1
                            if (next >= e.quiz.size && right == e.quiz.size) repo.editEvent(e.id) { it.copy(quizPassedOn = LocalDate.now().iso()) }
                            quizIdx = next; pick = null
                        }) { Text(if (i + 1 < e.quiz.size) "다음 문제" else "결과 보기") }
                    }
                }
            }
        }
    }
    Panel(Modifier.fillMaxWidth()) {
        Column {
            SectionTitle("주의사항 ${e.caveats.size}개", "읽고 체크. 빨간 글씨는 돈을 잃을 수 있는 조건")
            if (e.caveats.isEmpty()) Text("추출된 주의사항이 없어. 원문 탭을 직접 읽어봐", fontSize = 13.sp)
            CaveatStage.entries.forEach { st ->
                e.caveats.filter { it.stage == st }.forEach { c ->
                    Row(Modifier.fillMaxWidth().clickable {
                        repo.editEvent(e.id) { ev -> ev.copy(caveats = ev.caveats.map { if (it.id == c.id) it.copy(acknowledged = !it.acknowledged) else it }) }
                    }.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                        Checkbox(checked = c.acknowledged, onCheckedChange = null)
                        Text(st.label, Modifier.width(40.dp).padding(start = 6.dp, top = 2.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(c.text, fontSize = 14.sp, color = if (c.highRisk) Palette.brick else Color.Unspecified)
                            if (c.quote.isNotBlank() && c.quote != c.text) Quote(c.quote)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

@Composable
private fun CancelTab(repo: Repository, data: AppData, e: CardEvent, today: LocalDate) {
    val plan = Schedule.cancelPlan(e, today, data.settings.reentryMonths)
    var wholeIssuer by remember(e.id) { mutableStateOf(true) }
    var confirm by remember(e.id) { mutableStateOf(false) }
    Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("해지해도 되는 날", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val safe = plan.safeFrom
            Text(
                when { e.cancelledOn != null -> "해지함 (${e.cancelledOn})"; safe == null -> "아직 판단 불가"; !safe.isAfter(today) -> "지금 해지 가능"; else -> "$safe (${dday(Schedule.daysBetween(today, safe))})" },
                fontSize = 28.sp, fontWeight = FontWeight.Bold, color = if (safe == null && e.cancelledOn == null) Palette.brick else MaterialTheme.colorScheme.onSurface,
            )
            plan.blockers.forEach { Text("• $it", color = Palette.brick, fontSize = 14.sp) }
            plan.reasons.forEach { Text("• $it", fontSize = 14.sp) }
            plan.feeRenewal?.let { f ->
                if (e.annualFee > 0 && e.cancelledOn == null) {
                    val d = Schedule.daysBetween(today, f)
                    Text("연회비 청구 예상까지 ${dday(d)}. 계속 쓸 카드가 아니면 그 전에 정리해", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = if (d <= 30) Palette.brick else Color.Unspecified)
                }
            }
            Text("오늘 해지하면 ${e.issuer} 신규 이벤트 재참여 예상: ${plan.reentryIfCancelToday} (${data.settings.reentryMonths}개월 기준)", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (e.cancelledOn == null) Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("해지 기록")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = wholeIssuer, onCheckedChange = { wholeIssuer = it })
                Text("${e.issuer} 전체 탈회 (재참여 계산에 반영)", Modifier.padding(start = 8.dp), fontSize = 14.sp)
            }
            val early = plan.safeFrom == null || plan.safeFrom.isAfter(today)
            if (early) Text("아직 해지 가능일 전이야. 지금 해지하면 캐시백을 못 받거나 환수될 수 있어", color = Palette.brick, fontSize = 13.sp)
            Button(onClick = { if (confirm || !early) { repo.recordCancel(e.id, today, wholeIssuer); confirm = false } else confirm = true }) {
                Text(if (confirm) "그래도 오늘 해지로 기록" else "오늘 해지했어")
            }
        }
    }
}

@Composable
private fun SourceTab(e: CardEvent) {
    val ctx = LocalContext.current
    Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionTitle("이벤트 링크", "등록 ${e.registeredOn} · 행사가 끝나면 페이지가 내려가도 아래 사본은 남아")
            if (e.url.startsWith("https://") || e.url.startsWith("http://")) {
                Text(e.url, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, modifier = Modifier.clickable {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(e.url))) }
                })
            } else Text("링크 없음", fontSize = 13.sp)
        }
    }
    Panel(Modifier.fillMaxWidth()) {
        Column {
            SectionTitle("원문 사본", "노란색 = 주의사항으로 뽑힌 문장")
            if (e.sourceText.isBlank()) Text("저장된 원문이 없어", fontSize = 13.sp)
            else SelectionContainer {
                val quotes = e.caveats.map { it.quote.trim() }.filter { it.length >= 8 }
                Text(buildAnnotatedString {
                    append(e.sourceText)
                    quotes.forEach { q ->
                        var idx = e.sourceText.indexOf(q)
                        while (idx >= 0) { addStyle(SpanStyle(background = Color(0xFFFFF0B8)), idx, idx + q.length); idx = e.sourceText.indexOf(q, idx + q.length) }
                    }
                }, fontSize = 14.sp, lineHeight = 22.sp)
            }
        }
    }
}
