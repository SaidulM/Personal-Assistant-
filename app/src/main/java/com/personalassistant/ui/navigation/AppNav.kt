package com.personalassistant.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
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
import com.personalassistant.ui.screens.ChatScreen
import com.personalassistant.ui.screens.MemoryScreen
import com.personalassistant.ui.screens.ProviderSetupScreen
import com.personalassistant.ui.screens.SettingsScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("chat", "Chat", Icons.Default.Chat),
    Tab("providers", "Providers", Icons.Default.Key),
    Tab("memory", "Memory", Icons.Default.Memory),
    Tab("settings", "Settings", Icons.Default.Settings)
)

@Composable
fun AppNav() {
    var currentRoute by remember { mutableStateOf("chat") }

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = { currentRoute = tab.route },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (currentRoute) {
                "chat" -> ChatScreen(onGoToProviders = { currentRoute = "providers" })
                "providers" -> ProviderSetupScreen()
                "memory" -> MemoryScreen()
                "settings" -> SettingsScreen()
            }
        }
    }
}
