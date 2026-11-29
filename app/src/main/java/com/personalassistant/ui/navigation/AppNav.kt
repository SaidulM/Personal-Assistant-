package com.personalassistant.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
                    onGoToLive = { currentRoute = "live" }
                )
                "history" -> HistoryScreen(onOpenChat = { currentRoute = "chat" })
                "live" -> LiveVoiceScreen(onBack = { currentRoute = "chat" })
                "providers" -> ProviderSetupScreen()
                "memory" -> MemoryScreen()
                "settings" -> SettingsScreen(onProviders = { currentRoute = "providers" }, onMemory = { currentRoute = "memory" })
            }
        }
    }
}
