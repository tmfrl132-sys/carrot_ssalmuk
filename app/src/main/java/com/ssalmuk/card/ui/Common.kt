package com.ssalmuk.card.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ssalmuk.card.model.toDate
import java.time.LocalDate

object Palette {
    val stone = Color(0xFFE7E4DF)
    val ink = Color(0xFF141414)
    val brick = Color(0xFFC8371E)
    val brickBg = Color(0xFFF8E3DE)
    val ok = Color(0xFF1D6B45)
    val okBg = Color(0xFFDFF0E6)
    val mute = Color(0xFF5F5A55)
    val line = Color(0xFFD4CFC8)
    val soft = Color(0xFFF2EFEA)
}

private val Light: ColorScheme = lightColorScheme(
    primary = Palette.ink, onPrimary = Color.White, background = Palette.stone, surface = Color.White,
    onSurface = Palette.ink, onBackground = Palette.ink, error = Palette.brick, outline = Palette.line,
    surfaceVariant = Palette.soft, onSurfaceVariant = Palette.mute, secondaryContainer = Palette.soft,
)
private val Dark: ColorScheme = darkColorScheme(
    primary = Color(0xFFEFEBE6), onPrimary = Color(0xFF171513), background = Color(0xFF171513), surface = Color(0xFF211E1B),
    onSurface = Color(0xFFEFEBE6), onBackground = Color(0xFFEFEBE6), error = Color(0xFFFF6B4F), outline = Color(0xFF3A3530),
    surfaceVariant = Color(0xFF2A2622), onSurfaceVariant = Color(0xFFA8A19A), secondaryContainer = Color(0xFF2A2622),
)

@Composable
fun SsalmukTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

fun won(n: Long) = "%,d원".format(n)
fun man(n: Long): String {
    val v = n / 10000.0
    return (if (v == Math.floor(v)) "%,.0f".format(v) else "%,.1f".format(v)) + "만"
}
fun md(s: String?): String = s.toDate()?.let { "${it.monthValue}/${it.dayOfMonth}" } ?: "—"
fun dday(n: Long?): String = when { n == null -> ""; n == 0L -> "D-day"; n > 0 -> "D-$n"; else -> "D+${-n}" }

@Composable
fun Panel(modifier: Modifier = Modifier, border: Color = MaterialTheme.colorScheme.outline, content: @Composable () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) { content() }
}

@Composable
fun Tag(text: String, tone: Tone = Tone.NEUTRAL) {
    val (bg, fg) = when (tone) {
        Tone.RED -> Palette.brickBg to Palette.brick
        Tone.OK -> Palette.okBg to Palette.ok
        Tone.NEUTRAL -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(text, color = fg, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 8.dp, vertical = 2.dp))
}
enum class Tone { NEUTRAL, RED, OK }

@Composable
fun SectionTitle(text: String, sub: String? = null) {
    Column(Modifier.padding(bottom = 8.dp)) {
        Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        sub?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun Meter(progress: Float, done: Boolean) {
    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(10.dp).clip(RoundedCornerShape(5.dp))
            .background(if (done) Palette.ok else MaterialTheme.colorScheme.primary))
    }
}

/** 날짜 입력: 누르면 달력, 길게 비우기 버튼. 값은 ISO 문자열. */
@Composable
fun DateField(label: String, value: String?, modifier: Modifier = Modifier, onChange: (String?) -> Unit) {
    val ctx = LocalContext.current
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
            .clickable {
                val d = value.toDate() ?: LocalDate.now()
                DatePickerDialog(ctx, { _, y, m, day -> onChange(LocalDate.of(y, m + 1, day).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
            }.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value ?: "선택 안 함", fontSize = 16.sp)
        }
        if (value != null) TextButton(onClick = { onChange(null) }) { Text("지우기") }
    }
}

@Composable
fun NumberField(label: String, value: Long?, modifier: Modifier = Modifier, onChange: (Long?) -> Unit) {
    OutlinedTextField(
        value = value?.toString() ?: "", onValueChange = { s -> onChange(s.filter { it.isDigit() }.take(12).toLongOrNull()) },
        label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
fun TextIn(label: String, value: String, modifier: Modifier = Modifier, singleLine: Boolean = true, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine, modifier = modifier)
}

@Composable
fun Quote(text: String) {
    if (text.isBlank()) return
    Row(Modifier.padding(top = 4.dp)) {
        Box(Modifier.padding(end = 8.dp).height(16.dp).background(MaterialTheme.colorScheme.outline).padding(start = 3.dp))
        Text("원문: $text", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

val Gap = Arrangement.spacedBy(10.dp)
