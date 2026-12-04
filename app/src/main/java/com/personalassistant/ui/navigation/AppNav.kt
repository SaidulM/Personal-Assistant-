package com.personalassistant.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalassistant.PersonalAssistantApp
import com.personalassistant.ui.screens.*
import com.personalassistant.ui.viewmodels.ChatViewModel
import com.personalassistant.ui.viewmodels.LiveState
import com.personalassistant.ui.voice.BackgroundVoice
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AppNav(openLiveEvent: Int = 0) {
    val routes = remember { mutableStateListOf("chat") }
    val currentRoute = routes.last()
    var minimized by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    var bubbleExpanded by remember { mutableStateOf(false) }
    val app = remember { PersonalAssistantApp.instance() }
    val live = app.container.liveVoice
    val chat: ChatViewModel = viewModel(factory = ChatViewModel.factory(app.container.repository, app.container.prefs, app.container.voice, app.container.speaker))
    val liveState by live.state.collectAsState()
    val backgroundEnabled by BackgroundVoice.enabled.collectAsState()
    val chatState by chat.state.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val keyboardVisible = WindowInsets.isImeVisible

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP && !BackgroundVoice.enabled.value) live.stop() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer); if (!BackgroundVoice.enabled.value) live.stop() }
    }
    fun navigate(route: String) {
        if (route == "chat") { routes.clear(); routes.add("chat") }
        else if (routes.last() != route) routes.add(route)
        scope.launch { drawer.close() }
    }
    fun goBack() {
        if (drawer.isOpen) scope.launch { drawer.close() }
        else if (routes.size > 1) routes.removeAt(routes.lastIndex)
    }
    BackHandler(enabled = drawer.isOpen || (currentRoute != "chat" && currentRoute != "live")) { goBack() }
    fun openMenu() { scope.launch { drawer.open() } }
    LaunchedEffect(openLiveEvent) {
        if (openLiveEvent > 0) { restoring = true; minimized = false; navigate("live") }
    }

    ModalNavigationDrawer(drawerState = drawer, gesturesEnabled = currentRoute != "live", drawerContent = {
        ModalDrawerSheet(modifier = Modifier.widthIn(max = 320.dp)) {
            LazyColumn(modifier = Modifier.fillMaxHeight().width(300.dp), contentPadding = PaddingValues(12.dp)) {
                item { Text("Personal Assistant", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(12.dp)) }
                item { NavigationDrawerItem(label = { Text("Chat") }, selected = currentRoute == "chat", onClick = { navigate("chat") }) }
                item { NavigationDrawerItem(label = { Text("New chat") }, selected = false, onClick = { if (liveState.liveState == LiveState.Idle) { chat.newChat(); navigate("chat") } }) }
                item { NavigationDrawerItem(label = { Text("Manage history") }, selected = currentRoute == "history", onClick = { navigate("history") }) }
                item { NavigationDrawerItem(label = { Text("Memory") }, selected = currentRoute == "memory", onClick = { navigate("memory") }) }
                item { NavigationDrawerItem(label = { Text("Providers & keys") }, selected = currentRoute == "providers", onClick = { navigate("providers") }) }
                item { NavigationDrawerItem(label = { Text("Connections") }, selected = currentRoute == "connections", onClick = { navigate("connections") }) }
                item { NavigationDrawerItem(label = { Text("Settings") }, selected = currentRoute == "settings", onClick = { navigate("settings") }) }
                item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)); Text("Recent chats", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(8.dp)) }
                if (chatState.sessions.isEmpty()) item { Text("No chats yet", modifier = Modifier.padding(8.dp)) }
                items(chatState.sessions, key = { it.id }) { session ->
                    NavigationDrawerItem(label = { Text(session.title, maxLines = 1) },
                        selected = session.id == chatState.activeSessionId && currentRoute == "chat",
                        onClick = { if (liveState.liveState == LiveState.Idle) { chat.openSession(session.id); navigate("chat") } })
                }
                if (liveState.liveState != LiveState.Idle) item { Text("Pause live voice to switch chats.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp)) }
            }
        }
    }) {
        Scaffold(modifier = Modifier.imePadding(), bottomBar = {
            if (currentRoute != "chat" && currentRoute != "live" && !keyboardVisible) {
                Row {
                    IconButton(onClick = ::goBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Go back") }
                    IconButton(onClick = ::openMenu) { Icon(Icons.Default.Menu, contentDescription = "Open menu") }
                    TextButton(onClick = ::goBack) { Text("Back") }
                }
            }
        }) { padding ->
            Box(modifier = Modifier.padding(padding)) {
                when (currentRoute) {
                    "chat" -> ChatScreen(onGoToProviders = { navigate("providers") }, onGoToHistory = { navigate("history") },
                        onGoToLive = { restoring = minimized; minimized = false; navigate("live") }, onOpenMenu = ::openMenu,
                        liveVoiceActive = (minimized || backgroundEnabled) && liveState.liveState != LiveState.Idle)
                    "history" -> HistoryScreen(onOpenChat = { navigate("chat") })
                    "live" -> LiveVoiceScreen(onBack = { minimized = false; navigate("chat") },
                        onMinimize = { minimized = true; navigate("chat") },
                        onSettings = { live.stop(); restoring = true; navigate("settings") }, autoStart = !restoring)
                    "providers" -> ProviderSetupScreen()
                    "memory" -> MemoryScreen()
                    "connections" -> ConnectionsScreen()
                    "settings" -> SettingsScreen(onProviders = { navigate("providers") }, onMemory = { navigate("memory") }, voiceBusy = (minimized || backgroundEnabled) && liveState.liveState != LiveState.Idle)
                }
                if (minimized && currentRoute != "live" && !backgroundEnabled) {
                    Column(modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (keyboardVisible) 0.dp else 100.dp),
                        horizontalAlignment = Alignment.End) {
                        Surface(shape = CircleShape, color = androidx.compose.ui.graphics.Color(0xFFD8A62D), shadowElevation = 6.dp) {
                            IconButton(onClick = { bubbleExpanded = !bubbleExpanded }, modifier = Modifier.size(60.dp)) {
                                Icon(Icons.Default.Mic, contentDescription = "Toggle voice bubble")
                            }
                        }
                        if (bubbleExpanded) Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer, shadowElevation = 6.dp) {
                            Column(modifier = Modifier.padding(10.dp).widthIn(max = 300.dp)) {
                                Text("Live voice · ${when (liveState.liveState) { LiveState.Idle -> "paused"; LiveState.Listening -> "listening"; LiveState.Transcribing -> "transcribing"; LiveState.Thinking -> "thinking"; LiveState.Speaking -> "speaking" }}", style = MaterialTheme.typography.labelLarge)
                                Text("Only while this app is open", style = MaterialTheme.typography.bodySmall)
                                if (!liveState.error.isNullOrBlank()) Text(liveState.error.orEmpty(), style = MaterialTheme.typography.bodySmall)
                                if (liveState.liveState in listOf(LiveState.Speaking, LiveState.Thinking, LiveState.Transcribing)) {
                                    TextButton(onClick = { live.interruptAndListen(); bubbleExpanded = false }) { Text("Interrupt and speak") }
                                }
                                Row {
                                    TextButton(onClick = { restoring = true; minimized = false; navigate("live") }) { Text("Open") }
                                    if (liveState.liveState == LiveState.Idle) TextButton(onClick = { restoring = false; minimized = false; navigate("live") }) { Text("Resume") }
                                    else TextButton(onClick = { live.stop() }) { Text("Pause") }
                                    TextButton(onClick = { live.stop(); minimized = false }) { Text("End") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
