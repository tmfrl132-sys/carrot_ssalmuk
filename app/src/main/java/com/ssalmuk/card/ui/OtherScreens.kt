package com.ssalmuk.card.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ssalmuk.card.data.Repository
import com.ssalmuk.card.domain.AgendaItem
import com.ssalmuk.card.domain.Schedule
import com.ssalmuk.card.model.AppData
import com.ssalmuk.card.notify.Reminders
import java.time.LocalDate

/* ---------------- 일정 ---------------- */

@Composable
fun AgendaScreen(data: AppData, onOpen: (String) -> Unit) {
    val today = LocalDate.now()
    val items = remember(data, today) { Schedule.agenda(data, today) }
    val groups = listOf(
        "오늘·지난 일" to items.filter { !it.date.isAfter(today) },
        "7일 안" to items.filter { it.date.isAfter(today) && !it.date.isAfter(today.plusDays(7)) },
        "30일 안" to items.filter { it.date.isAfter(today.plusDays(7)) && !it.date.isAfter(today.plusDays(30)) },
        "그 이후" to items.filter { it.date.isAfter(today.plusDays(30)) },
    )
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Column(Modifier.padding(top = 20.dp, bottom = 8.dp)) {
                Text("일정", fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text("신청 마감 · 실적 마감 · 지급 확인 · 해지 가능일 · 연회비 · 재참여를 한 줄로. 알림은 매일 ${data.settings.notifyHour}시쯤", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (items.isEmpty()) item { Text("챙길 일정이 없어", Modifier.padding(vertical = 40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        groups.filter { it.second.isNotEmpty() }.forEach { (title, list) ->
            item { Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)) }
            items(list) { a -> AgendaRow(a, today, onOpen) }
        }
    }
}

@Composable
private fun AgendaRow(a: AgendaItem, today: LocalDate, onOpen: (String) -> Unit) {
    Panel(Modifier.fillMaxWidth().clickable(enabled = a.eventId != null) { a.eventId?.let(onOpen) }, border = if (a.urgent) Palette.brick else MaterialTheme.colorScheme.outline) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(90.dp)) {
                Text("${a.date.monthValue}/${a.date.dayOfMonth}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(dday(Schedule.daysBetween(today, a.date)), fontSize = 12.sp, color = if (a.urgent) Palette.brick else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tag(a.kind.label, if (a.urgent) Tone.RED else Tone.NEUTRAL)
                    Text(a.title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                Text(a.detail, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/* ---------------- 카드사 ---------------- */

@Composable
fun IssuersScreen(repo: Repository, data: AppData) {
    val today = LocalDate.now()
    val rm = data.settings.reentryMonths
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Gap) {
        Text("카드사 재참여 일정", fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text("마지막 이용일·탈회일 + ${rm}개월 = 신규 이벤트 대상 예상일. 행사마다 6개월/12개월 기준이 달라서 원문 확인은 필요해", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        data.issuers.forEach { i ->
            val r = Schedule.reentryDate(i, rm)
            val ok = r == null || !r.isAfter(today)
            Panel(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(120.dp)) {
                        Text(i.name, fontWeight = FontWeight.Bold)
                        if (ok) Tag("참여 가능", Tone.OK) else Tag("${r} (${dday(Schedule.daysBetween(today, r!!))})")
                    }
                    DateField("마지막 이용", i.lastUsedOn, Modifier.weight(1f)) { repo.setIssuer(i.copy(lastUsedOn = it)) }
                    DateField("탈회일", i.closedOn, Modifier.weight(1f)) { repo.setIssuer(i.copy(closedOn = it)) }
                }
            }
        }
    }
}

/* ---------------- 설정 ---------------- */

@Composable
fun SettingsScreen(repo: Repository, data: AppData) {
    val ctx = LocalContext.current
    var s by remember(data.settings) { mutableStateOf(data.settings) }
    var msg by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        msg = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(repo.exportJson().toByteArray()) }; "백업 저장 완료" }.getOrElse { "백업 실패: ${it.message}" }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        msg = runCatching { repo.importJson(ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }); "백업 불러오기 완료" }
            .getOrElse { "불러오기 실패: ${it.message}" }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Gap) {
        Text("설정", fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Panel(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Gap) {
                SectionTitle("Claude 분석", "API 키를 넣으면 원문에서 금액·날짜·주의사항·숙지 문제를 자동으로 뽑아. 호출마다 API 사용료가 나가")
                OutlinedTextField(value = s.apiKey, onValueChange = { s = s.copy(apiKey = it.trim()) }, label = { Text("Anthropic API 키") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                TextIn("모델", s.model, Modifier.fillMaxWidth()) { s = s.copy(model = it.trim()) }
                Text("키는 이 기기 안에만 저장되고 백업 파일에는 들어가지 않아", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Gap) {
                SectionTitle("알림·계산 기준")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumberField("알림 시각 (0~23시)", s.notifyHour.toLong(), Modifier.weight(1f)) { s = s.copy(notifyHour = (it ?: 9).toInt().coerceIn(0, 23)) }
                    NumberField("재참여 기준 개월", s.reentryMonths.toLong(), Modifier.weight(1f)) { s = s.copy(reentryMonths = (it ?: 6).toInt().coerceIn(1, 24)) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { repo.setSettings(s); Reminders.schedule(ctx, s.notifyHour); msg = "저장했어" }) { Text("설정 저장") }
            OutlinedButton(onClick = { Reminders.checkNow(ctx); msg = "오늘 알림을 다시 확인했어" }) { Text("지금 알림 확인") }
        }
        HorizontalDivider()
        SectionTitle("백업", "기기를 바꾸거나 앱을 지우기 전에 꼭 내보내기. 데이터는 이 기기 안에만 있어")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { exportLauncher.launch("ssalmuk-backup-${LocalDate.now()}.json") }) { Text("백업 내보내기") }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json")) }) { Text("백업 불러오기") }
        }
        msg?.let { Text(it, fontSize = 13.sp) }
    }
}
