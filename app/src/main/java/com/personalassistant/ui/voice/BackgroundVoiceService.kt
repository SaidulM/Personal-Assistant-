package com.personalassistant.ui.voice

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.personalassistant.MainActivity
import com.personalassistant.PersonalAssistantApp
import com.personalassistant.ui.viewmodels.LiveState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** State is process-local: the foreground service owns the microphone and overlay. */
object BackgroundVoice {
    private val _enabled = MutableStateFlow(false)
    val enabled = _enabled.asStateFlow()
    private val _ready = MutableStateFlow(false)
    val ready = _ready.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    fun start(context: Context): Boolean {
        return try {
            _error.value = null
            _ready.value = false
            // Mark immediately so the UI's ON_STOP does not stop the conversation
            // between startForegroundService and the service's onStartCommand.
            _enabled.value = true
            ContextCompat.startForegroundService(context, Intent(context, BackgroundVoiceService::class.java).setAction(BackgroundVoiceService.START))
            true
        } catch (_: Exception) {
            _enabled.value = false
            _error.value = "Could not start background voice. Open the app and try again."
            false
        }
    }
    fun stop(context: Context) { context.stopService(Intent(context, BackgroundVoiceService::class.java)) }
    internal fun ready() { _ready.value = true }
    internal fun stopped(error: String? = null) { _enabled.value = false; _ready.value = false; if (error != null) _error.value = error }
}

class BackgroundVoiceService : Service() {
    companion object {
        const val START = "com.personalassistant.voice.START"
        const val STOP = "com.personalassistant.voice.STOP"
        const val TOGGLE = "com.personalassistant.voice.TOGGLE"
        private const val CHANNEL = "background_voice"
        private const val NOTIFICATION_ID = 911
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val live get() = (application as PersonalAssistantApp).container.liveVoice
    private var root: View? = null
    private var statusLabel: TextView? = null
    private var toggleLabel: TextView? = null
    private var interruptLabel: TextView? = null
    private var observing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            STOP -> { stopSelf(); return START_NOT_STICKY }
            TOGGLE -> {
                if (!BackgroundVoice.enabled.value) stopSelf()
                else if (live.state.value.liveState == LiveState.Idle) live.start() else live.stop()
                return START_NOT_STICKY
            }
            START -> startVoice()
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startVoice() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED || !Settings.canDrawOverlays(this) ||
            (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) {
            BackgroundVoice.stopped("Microphone, notification and display-over-other-apps permissions are required.")
            stopSelf(); return
        }
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Background voice", NotificationManager.IMPORTANCE_LOW))
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            if (root == null) showBubble()
            BackgroundVoice.ready()
            if (!observing) {
                observing = true
                serviceScope.launch {
                    live.state.collect { state ->
                        statusLabel?.text = state.error?.let { "Voice paused: $it" } ?: "Voice: ${state.liveState.name.lowercase()}"
                        toggleLabel?.text = if (state.liveState == LiveState.Idle) "Resume" else "Pause"
                        interruptLabel?.visibility = if (state.liveState in listOf(LiveState.Speaking, LiveState.Thinking, LiveState.Transcribing)) View.VISIBLE else View.GONE
                    }
                }
            }
            live.start()
        } catch (_: Exception) {
            BackgroundVoice.stopped("Could not show the voice bubble or start the microphone service.")
            stopSelf()
        }
    }

    private fun notification() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.ic_btn_speak_now)
        .setContentTitle("Background voice is active")
        .setContentText("Microphone may listen. Use Pause or Stop to control it.")
        .setOngoing(true).setOnlyAlertOnce(true)
        .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        .addAction(0, "Pause / Resume", serviceAction(TOGGLE, 2))
        .addAction(0, "Stop", serviceAction(STOP, 3))
        .build()

    private fun serviceAction(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(this, requestCode,
        Intent(this, BackgroundVoiceService::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun label(text: String, action: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 16f
        setTextColor(android.graphics.Color.WHITE)
        setPadding(24, 18, 24, 18)
        setOnClickListener { action() }
    }

    private fun showBubble() {
        val window = getSystemService(WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.END; x = 20; y = 180 }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            background = GradientDrawable().apply { setColor(0xF0202035.toInt()); cornerRadius = 24f * resources.displayMetrics.density }
        }
        val handle = label("🎙") { controls.visibility = if (controls.visibility == View.VISIBLE) View.GONE else View.VISIBLE }.apply {
            val diameter = (60 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(diameter, diameter)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 0)
            textSize = 24f
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFD8A62D.toInt()); setStroke((2 * resources.displayMetrics.density).toInt(), android.graphics.Color.WHITE) }
        }
        handle.contentDescription = "Background voice controls"
        var downX = 0f; var downY = 0f; var initialX = 0; var initialY = 0; var moved = false
        handle.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; initialX = params.x; initialY = params.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX; val dy = event.rawY - downY
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > 12) moved = true
                    if (moved) {
                        params.x = (initialX - dx.toInt()).coerceIn(0, (resources.displayMetrics.widthPixels - handle.width).coerceAtLeast(0))
                        params.y = (initialY + dy.toInt()).coerceIn(0, (resources.displayMetrics.heightPixels - handle.height).coerceAtLeast(0))
                        try { window.updateViewLayout(box, params) } catch (_: Exception) { }
                    }; true
                }
                MotionEvent.ACTION_UP -> { if (!moved) view.performClick(); true }
                else -> false
            }
        }
        statusLabel = label("Voice: listening") { }
        toggleLabel = label("Pause") { if (live.state.value.liveState == LiveState.Idle) live.start() else live.stop() }
        controls.addView(statusLabel)
        controls.addView(toggleLabel)
        interruptLabel = label("Interrupt and speak") { live.interruptAndListen(); controls.visibility = View.GONE }.apply { visibility = View.GONE }
        controls.addView(interruptLabel)
        controls.addView(label("Open app") {
            try { startActivity(Intent(this, MainActivity::class.java).putExtra("open_live_voice", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
            catch (_: Exception) { Toast.makeText(this, "Open the app from the notification.", Toast.LENGTH_SHORT).show() }
        })
        controls.addView(label("Stop") { stopSelf() })
        box.addView(handle); box.addView(controls)
        window.addView(box, params)
        root = box
    }

    override fun onDestroy() {
        live.stop()
        serviceScope.cancel()
        root?.let { try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } catch (_: Exception) { } }
        root = null
        BackgroundVoice.stopped()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
