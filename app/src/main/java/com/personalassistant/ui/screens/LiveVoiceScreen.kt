package com.personalassistant.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Button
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalassistant.PersonalAssistantApp
import com.personalassistant.ui.viewmodels.LiveState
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
fun LiveVoiceScreen(onBack: () -> Unit) {
    val app = remember { PersonalAssistantApp.instance() }
    val viewModel: LiveVoiceViewModel = viewModel(
        factory = LiveVoiceViewModel.factory(
            app.container.repository,
            app.container.prefs,
            app.container.voice,
            app.container.speaker
        )
    )
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.start()
        } else {
            scope.launch { snackbar.showSnackbar("Microphone permission is needed for live voice.") }
        }
    }

    DisposableEffect(Unit) { onDispose { viewModel.stop() } }

    LaunchedEffect(state.error) {
        state.error?.let {
            snackbar.showSnackbar(it)
            viewModel.clearError()
        }
    }

    Scaffold(
        containerColor = Color(0xFF0D0D12),
        topBar = {
            TopAppBar(
                title = { Text("Live voice", color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = {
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))

            // Status
            Text(
                when (state.liveState) {
                    LiveState.Idle -> "Tap the mic to start talking"
                    LiveState.Listening -> "Listening…"
                    LiveState.Thinking -> "Thinking…"
                    LiveState.Speaking -> "${state.agentName} is speaking"
                },
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(Modifier.height(32.dp))

            // Orb with rotating glow + sound bars.
            VoiceOrb(
                level = state.micLevel,
                speaking = state.liveState == LiveState.Speaking,
                listening = state.liveState == LiveState.Listening
            )

            Spacer(Modifier.height(32.dp))

            // Subtitles.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (state.userSubtitle.isNotBlank()) {
                    Text(
                        state.userSubtitle,
                        color = Color.White.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (state.aiSubtitle.isNotBlank()) {
                    Text(
                        state.aiSubtitle,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Controls.
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.liveState == LiveState.Idle) {
                    Button(onClick = { micPermission.launch(Manifest.permission.RECORD_AUDIO) }) {
                        Icon(Icons.Default.Mic, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Start live voice")
                    }
                } else {
                    Button(onClick = { viewModel.stop() }) {
                        Icon(Icons.Default.Close, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Stop")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun VoiceOrb(level: Float, speaking: Boolean, listening: Boolean) {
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
        modifier = Modifier.size(260.dp)
    ) {
        // Rotating colorful ring.
        Box(
            modifier = Modifier
                .size(240.dp)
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
                .size(214.dp)
                .clip(CircleShape)
                .background(Color(0xFF14141C))
        )
        // Orb core.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(170.dp)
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
private fun SoundBars(level: Float, speaking: Boolean, listening: Boolean) {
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
        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
            val height = (14f + wave * 64f).dp
            Box(
                modifier = Modifier
                    .width(8.dp)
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
