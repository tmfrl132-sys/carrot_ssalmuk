package com.ssalmuk.card.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.ssalmuk.card.data.Repository
import com.ssalmuk.card.notify.Reminders

enum class Section(val label: String, val icon: ImageVector) {
    EVENTS("이벤트", Icons.Outlined.CreditCard),
    AGENDA("일정", Icons.Outlined.CalendarMonth),
    REGISTER("등록", Icons.Outlined.AddLink),
    ISSUERS("카드사", Icons.Outlined.Event),
    SETTINGS("설정", Icons.Outlined.Settings),
}

class MainActivity : ComponentActivity() {
    companion object { const val EXTRA_EVENT_ID = "event_id" }

    private val sharedUrl = mutableStateOf<String?>(null)
    private val openEventId = mutableStateOf<String?>(null)

    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) Reminders.checkNow(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        val repo = Repository.get(this)
        Reminders.ensureChannel(this)
        Reminders.schedule(this, repo.data.value.settings.notifyHour)
        Reminders.checkNow(this)
        if (Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { SsalmukTheme { AppRoot(repo, sharedUrl.value, openEventId.value, onConsumed = { sharedUrl.value = null; openEventId.value = null }) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.action == Intent.ACTION_SEND) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            sharedUrl.value = Regex("https?://\\S+").find(text)?.value ?: text.trim().takeIf { it.isNotEmpty() }
        }
        intent.getStringExtra(EXTRA_EVENT_ID)?.let { openEventId.value = it }
    }
}

@Composable
fun AppRoot(repo: Repository, sharedUrl: String?, openEventId: String?, onConsumed: () -> Unit) {
    val data by repo.data.collectAsState()
    var section by rememberSaveable { mutableStateOf(Section.EVENTS) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var registerUrl by rememberSaveable { mutableStateOf("") }

    if (sharedUrl != null) { registerUrl = sharedUrl; section = Section.REGISTER; onConsumed() }
    if (openEventId != null) { selected = openEventId; section = Section.EVENTS; onConsumed() }

    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        NavigationRail(containerColor = Palette.ink, contentColor = Color.White, header = { Text("쌀", color = Color.White, style = MaterialTheme.typography.headlineSmall) }) {
            Section.entries.forEach { s ->
                if (s == Section.SETTINGS) Spacer(Modifier.weight(1f))
                NavigationRailItem(
                    selected = section == s, onClick = { section = s },
                    icon = { Icon(s.icon, contentDescription = s.label) }, label = { Text(s.label) },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = Palette.ink, selectedTextColor = Color.White, indicatorColor = Palette.stone,
                        unselectedIconColor = Color(0xFFB8B2AA), unselectedTextColor = Color(0xFFB8B2AA),
                    ),
                )
            }
        }
        Box(Modifier.weight(1f)) {
            when (section) {
                Section.EVENTS -> EventsScreen(repo, data, selected, onSelect = { selected = it }, onRegister = { section = Section.REGISTER })
                Section.AGENDA -> AgendaScreen(data, onOpen = { id -> selected = id; section = Section.EVENTS })
                Section.REGISTER -> RegisterScreen(repo, data, registerUrl, onUrlChange = { registerUrl = it }, onSaved = { id ->
                    selected = id; registerUrl = ""; section = Section.EVENTS
                })
                Section.ISSUERS -> IssuersScreen(repo, data)
                Section.SETTINGS -> SettingsScreen(repo, data)
            }
        }
    }
}
