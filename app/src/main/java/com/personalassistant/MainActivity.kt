package com.personalassistant

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.widget.Toast
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.personalassistant.data.update.AppRelease
import com.personalassistant.ui.navigation.AppNav
import com.personalassistant.ui.theme.PersonalAssistantTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var openLiveEvent by mutableStateOf(0)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("open_live_voice", false)) openLiveEvent++
    }

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ==
                getPreferences(MODE_PRIVATE).getLong("update_download", -1L)) installCompletedUpdate()
        }
    }

    override fun onResume() {
        super.onResume()
        ContextCompat.registerReceiver(this, downloadReceiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_EXPORTED)
        installCompletedUpdate()
    }

    override fun onPause() {
        unregisterReceiver(downloadReceiver)
        super.onPause()
    }

    private fun installCompletedUpdate() {
        val store = getPreferences(MODE_PRIVATE)
        val id = store.getLong("update_download", -1L)
        if (id < 0) return
        val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
        manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
            if (!cursor.moveToFirst()) return
            when (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    store.edit().remove("update_download").apply()
                    try { PersonalAssistantApp.instance().container.updateChecker.installApk(id) }
                    catch (_: Exception) { Toast.makeText(this, "Open the download notification to install the update.", Toast.LENGTH_LONG).show() }
                }
                DownloadManager.STATUS_FAILED -> {
                    store.edit().remove("update_download").apply()
                    Toast.makeText(this, "Update download failed.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra("open_live_voice", false) == true) openLiveEvent++
        enableEdgeToEdge()
        setContent {
            PersonalAssistantTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var update by remember { mutableStateOf<AppRelease?>(null) }

                    LaunchedEffect(Unit) {
                        checkForUpdates { release -> update = release }
                    }

                    val language by PersonalAssistantApp.instance().container.prefs.uiLanguage.collectAsState(initial = "en")
                    val baseContext = LocalContext.current
                    val baseConfiguration = LocalConfiguration.current
                    val localizedContext = remember(language, baseConfiguration) {
                        val config = Configuration(baseConfiguration)
                        config.setLocale(Locale.forLanguageTag(language))
                        baseContext.createConfigurationContext(config)
                    }
                    CompositionLocalProvider(LocalContext provides localizedContext,
                        LocalActivityResultRegistryOwner provides this@MainActivity,
                        LocalConfiguration provides localizedContext.resources.configuration) {
                        AppNav(openLiveEvent)
                    }

                    update?.let { release ->
                        UpdateDialog(
                            release = release,
                            onDismiss = { update = null },
                            onInstall = {
                                try {
                                    val downloadId = PersonalAssistantApp.instance()
                                        .container.updateChecker.downloadApk(release)
                                    getPreferences(MODE_PRIVATE).edit().putLong("update_download", downloadId).apply()
                                    update = null
                                } catch (_: Exception) {
                                    Toast.makeText(this@MainActivity, "Could not start the update download.", Toast.LENGTH_LONG).show()
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    private fun checkForUpdates(onFound: (AppRelease) -> Unit) {
        val app = PersonalAssistantApp.instance()
        val scope = lifecycleScope
        scope.launch {
            try {
                if (!app.container.prefs.autoUpdateEnabled.first()) return@launch
                val lastCheck = app.container.prefs.lastUpdateCheck.first()
                // Check at most once per day.
                if (System.currentTimeMillis() - lastCheck < 24 * 60 * 60 * 1000L) return@launch
                app.container.prefs.setLastUpdateCheck(System.currentTimeMillis())
                val release = app.container.updateChecker.checkForUpdate(BuildConfig.VERSION_NAME)
                if (release != null) onFound(release)
            } catch (_: Exception) {
                // Update check is best-effort; never block startup.
            }
        }
    }
}

@Composable
private fun UpdateDialog(
    release: AppRelease,
    onDismiss: () -> Unit,
    onInstall: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update available: v${release.version}") },
        text = {
            Text(
                "A newer version of Personal Assistant is ready.\n\n" +
                    "Tap Download. Android will ask you to confirm installation. " +
                    "The update must be signed with the same key as your installed app."
            )
        },
        confirmButton = {
            TextButton(onClick = onInstall) { Text("Download") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Later") }
        }
    )
}
