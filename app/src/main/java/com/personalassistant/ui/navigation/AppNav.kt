package com.personalassistant.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalassistant.PersonalAssistantApp
import com.personalassistant.ui.viewmodels.LiveState
import com.personalassistant.ui.viewmodels.LiveVoiceViewModel
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.personalassistant.R
import com.personalassistant.ui.screens.ChatScreen
import com.personalassistant.ui.screens.HistoryScreen
import com.personalassistant.ui.screens.LiveVoiceScreen
import com.personalassistant.ui.screens.MemoryScreen
import com.personalassistant.ui.screens.ProviderSetupScreen
import com.personalassistant.ui.screens.SettingsScreen

private data class Tab(val route: String, val labelRes: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab("chat", R.string.tab_chat, Icons.Default.Chat),
    Tab("settings", R.string.tab_settings, Icons.Default.Settings)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNav() {
    var currentRoute by remember { mutableStateOf("chat") }
    var minimized by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    val app = remember { PersonalAssistantApp.instance() }
    val live: LiveVoiceViewModel = viewModel(factory = LiveVoiceViewModel.factory(app.container.repository, app.container.prefs, app.container.voice, app.container.speaker))
    val liveState by live.state.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) live.stop() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer); live.stop() }
    }

    val keyboardVisible = WindowInsets.isImeVisible
    Scaffold(
        modifier = Modifier.imePadding(),
        bottomBar = {
            if (!keyboardVisible && currentRoute != "live") NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route || (tab.route == "settings" && currentRoute in listOf("providers", "memory")),
                        onClick = { currentRoute = tab.route },
                        icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                        label = { Text(stringResource(tab.labelRes)) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (currentRoute) {
                "chat" -> ChatScreen(
                    onGoToProviders = { currentRoute = "providers" },
                    onGoToHistory = { currentRoute = "history" },
                    onGoToLive = { restoring = minimized; minimized = false; currentRoute = "live" },
                    liveVoiceActive = minimized && liveState.liveState != LiveState.Idle
                )
                "history" -> HistoryScreen(onOpenChat = { currentRoute = "chat" })
                "live" -> LiveVoiceScreen(
                    onBack = { minimized = false; currentRoute = "chat" },
                    onMinimize = { minimized = true; currentRoute = "chat" },
                    autoStart = !restoring
                )
                "providers" -> ProviderSetupScreen()
                "memory" -> MemoryScreen()
                "settings" -> SettingsScreen(onProviders = { currentRoute = "providers" }, onMemory = { currentRoute = "memory" }, voiceBusy = minimized && liveState.liveState != LiveState.Idle)
            }
            if (minimized && currentRoute != "live") {
                Surface(modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (keyboardVisible) 0.dp else 100.dp).widthIn(max = 320.dp),
                    shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer, shadowElevation = 6.dp) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Live voice · ${when (liveState.liveState) { LiveState.Idle -> "paused"; LiveState.Listening -> "listening"; LiveState.Thinking -> "thinking"; LiveState.Speaking -> "speaking" }}", style = MaterialTheme.typography.labelLarge)
                        Text("Only while this app is open", style = MaterialTheme.typography.bodySmall)
                        if (!liveState.error.isNullOrBlank()) Text(liveState.error.orEmpty(), style = MaterialTheme.typography.bodySmall)
                        Row {
                            TextButton(onClick = { restoring = true; minimized = false; currentRoute = "live" }) { Text("Open") }
                            if (liveState.liveState == LiveState.Idle) TextButton(onClick = { restoring = false; minimized = false; currentRoute = "live" }) { Text("Resume") }
                            else TextButton(onClick = { live.stop() }) { Text("Pause") }
                            TextButton(onClick = { live.stop(); minimized = false }) { Text("End") }
                        }
                    }
                }
            }
        }
    }
}
