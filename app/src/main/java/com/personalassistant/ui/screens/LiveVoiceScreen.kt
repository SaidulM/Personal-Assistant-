package com.personalassistant.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.personalassistant.PersonalAssistantApp
import com.personalassistant.ui.viewmodels.LiveState
import com.personalassistant.ui.voice.BackgroundVoice
import com.personalassistant.ui.viewmodels.LiveVoiceViewModel
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Live voice mode: a full-screen voice-to-voice interface.
 *  - A glowing orb with sound bars that grow/shrink with the mic level.
 *  - A colorful light ring rotating around the orb.
 *  - Subtitles for both the user and the AI.
 *  - Mic / stop controls at the bottom.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveVoiceScreen(onBack: () -> Unit, onMinimize: () -> Unit, onSettings: () -> Unit, autoStart: Boolean = true) {
    val app = remember { PersonalAssistantApp.instance() }
    val viewModel = app.container.liveVoice
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val backgroundEnabled by BackgroundVoice.enabled.collectAsState()
    val backgroundError by BackgroundVoice.error.collectAsState()
    var confirmBackground by remember { mutableStateOf(false) }
    val overlaySettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        scope.launch { snackbar.showSnackbar(if (Settings.canDrawOverlays(context)) "Overlay enabled. Tap Enable background bubble again." else "Display over other apps was not enabled.") }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scope.launch { snackbar.showSnackbar(if (granted) "Notifications enabled. Tap Enable background bubble again." else "Notifications are required for background voice.") }
    }
    var minimizing by remember { mutableStateOf(false) }
    fun minimize() { minimizing = true; onMinimize() }
    BackHandler { minimize() }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.start()
        } else {
            scope.launch { snackbar.showSnackbar("Microphone permission is needed for live voice.") }
        }
    }

    // Opening Live starts the continuous conversation after Android microphone consent.
    LaunchedEffect(Unit) {
        if (!autoStart) return@LaunchedEffect
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) viewModel.start()
        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP && !BackgroundVoice.enabled.value) viewModel.stop() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer); if (!minimizing && !BackgroundVoice.enabled.value) viewModel.stop() }
    }

    LaunchedEffect(backgroundError) { backgroundError?.let { snackbar.showSnackbar(it) } }
    if (confirmBackground) {
        AlertDialog(onDismissRequest = { confirmBackground = false }, title = { Text("Enable background voice?") },
            text = { Text("The microphone may continue listening after you leave the app. A visible system notification and a bubble over other apps provide Pause and Stop controls. This does not read or control the screen. Android permissions are required.") },
            confirmButton = { TextButton(onClick = {
                confirmBackground = false
                when {
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED -> notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    !Settings.canDrawOverlays(context) -> try { overlaySettings.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) } catch (_: Exception) { scope.launch { snackbar.showSnackbar("Open Android settings and allow display over other apps.") } }
                    else -> if (!BackgroundVoice.start(context)) scope.launch { snackbar.showSnackbar("Could not start background voice.") }
                }
            }) { Text("Continue") } }, dismissButton = { TextButton(onClick = { confirmBackground = false }) { Text("Cancel") } })
    }

    LaunchedEffect(state.error) {
        state.error?.let {
            snackbar.showSnackbar(it)
        }
    }

    Scaffold(
        containerColor = Color(0xFF0D0D12),
        topBar = {
            TopAppBar(
                title = { Text("Live voice", color = Color.White) },
                actions = { IconButton(onClick = { minimize() }) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Minimize live voice", tint = Color.White) } },
                navigationIcon = {
                    IconButton(onClick = {
                        BackgroundVoice.stop(context)
                        viewModel.stop()
                        onBack()
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Back", tint = Color.White)
                    }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0D0D12)
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Keep controls visible even on smaller phones or with a large font.
            val orbSize = if (maxHeight < 520.dp) 96.dp else if (maxHeight < 680.dp) 125.dp else 170.dp
            val subtitleScroll = rememberScrollState()
            LaunchedEffect(subtitleScroll) {
                snapshotFlow { subtitleScroll.maxValue }.collect { subtitleScroll.scrollTo(it) }
            }
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    when (state.liveState) {
                        LiveState.Idle -> "Live voice paused"
                        LiveState.Listening -> "Listening…"
                        LiveState.Transcribing -> "Transcribing audio…"
                        LiveState.Thinking -> "Thinking…"
                        LiveState.Speaking -> "${state.agentName} is speaking"
                    },
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.titleMedium
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { if (backgroundEnabled) BackgroundVoice.stop(context) else confirmBackground = true }) {
                        Text(if (backgroundEnabled) "Stop background bubble" else "Enable background bubble", color = Color.White)
                    }
                    TextButton(onClick = onSettings) { Text("Speech settings", color = Color.White) }
                }
                Spacer(Modifier.height(4.dp))
                VoiceOrb(
                    size = orbSize,
                    level = state.micLevel,
                    speaking = state.liveState == LiveState.Speaking,
                    listening = state.liveState == LiveState.Listening
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = Color(0xFF1D1D29),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(subtitleScroll).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!state.error.isNullOrBlank()) Text(state.error.orEmpty(), color = Color(0xFFFFB4AB), style = MaterialTheme.typography.bodySmall)
                        if (state.userSubtitle.isNotBlank()) {
                            Text("You", color = Color(0xFFB8B9D0), style = MaterialTheme.typography.labelMedium)
                            Text(state.userSubtitle, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
                        }
                        if (state.aiSubtitle.isNotBlank()) {
                            Text(state.agentName, color = Color(0xFFB8B9D0), style = MaterialTheme.typography.labelMedium)
                            Text(state.aiSubtitle, color = Color.White, style = MaterialTheme.typography.bodyLarge)
                        }
                        if (state.userSubtitle.isBlank() && state.aiSubtitle.isBlank()) {
                            Text("Subtitles will appear here.", color = Color.White.copy(alpha = 0.6f))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                // A compact animated speaking/listening indicator by the controls.
                Surface(shape = RoundedCornerShape(30.dp), color = Color(0xFF28283C)) {
                    Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SoundBars(level = state.micLevel, speaking = state.liveState == LiveState.Speaking,
                            listening = state.liveState == LiveState.Listening, compact = true)
                        Spacer(Modifier.width(12.dp))
                        Text(if (state.liveState == LiveState.Speaking) "Speaking" else if (state.liveState == LiveState.Listening) "Listening" else if (state.liveState == LiveState.Thinking) "Thinking" else if (state.liveState == LiveState.Transcribing) "Transcribing" else "Ready", color = Color.White)
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (state.liveState == LiveState.Speaking || state.liveState == LiveState.Thinking || state.liveState == LiveState.Transcribing) {
                    Button(onClick = viewModel::interruptAndListen) { Text("Interrupt and speak") }
                }
                FilterChip(selected = state.searchEnabled, onClick = { viewModel.setSearchEnabled(!state.searchEnabled) },
                    label = { Text(if (state.searchEnabled) "Search on · transcript sent to search engines" else "Search off (auto may apply)") })
                if (state.liveState == LiveState.Idle) {
                    Button(onClick = { micPermission.launch(Manifest.permission.RECORD_AUDIO) }) {
                        Icon(Icons.Default.Mic, contentDescription = null)
                        Spacer(Modifier.width(8.dp)); Text("Start live voice")
                    }
                } else {
                    Button(onClick = { viewModel.stop() }) {
                        Icon(Icons.Default.Close, contentDescription = null)
                        Spacer(Modifier.width(8.dp)); Text("Pause")
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceOrb(size: androidx.compose.ui.unit.Dp, level: Float, speaking: Boolean, listening: Boolean) {
    val transition = rememberInfiniteTransition(label = "glow")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(6000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )
    // Idle breathing pulse.
    val pulse by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val glowColors = listOf(
        Color(0xFF7C4DFF), Color(0xFF00BCD4), Color(0xFF4CAF50),
        Color(0xFFFFEB3B), Color(0xFFFF5722), Color(0xFFE91E63), Color(0xFF7C4DFF)
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size)
    ) {
        // Rotating colorful ring.
        Box(
            modifier = Modifier
                .size(size * 0.92f)
                .graphicsLayer {
                    rotationZ = rotation
                    scaleX = pulse
                    scaleY = pulse
                }
                .clip(CircleShape)
                .background(Brush.sweepGradient(glowColors))
        )
        // Inner dark circle to make it a ring.
        Box(
            modifier = Modifier
                .size(size * 0.82f)
                .clip(CircleShape)
                .background(Color(0xFF14141C))
        )
        // Orb core.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size * 0.65f)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFF3D348B), Color(0xFF1A1A2E))
                    )
                )
        ) {
            SoundBars(level = level, speaking = speaking, listening = listening)
        }
    }
}

@Composable
private fun SoundBars(level: Float, speaking: Boolean, listening: Boolean, compact: Boolean = false) {
    val transition = rememberInfiniteTransition(label = "bars")
    val time by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "time"
    )
    val barCount = 7
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp)
    ) {
        repeat(barCount) { index ->
            val phase = index * 0.9f
            val wave = if (speaking) {
                0.45f + 0.4f * sin(time + phase)
            } else if (listening) {
                0.15f + level * (0.6f + 0.4f * sin(time + phase))
            } else {
                0.12f
            }
            val height = (if (compact) 5f + wave * 14f else 14f + wave * 64f).dp
            Box(
                modifier = Modifier
                    .width(if (compact) 4.dp else 8.dp)
                    .height(height)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF00E5FF), Color(0xFF7C4DFF))
                        )
                    )
            )
        }
    }
}
