package com.personalassistant

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PersonalAssistantTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var update by remember { mutableStateOf<AppRelease?>(null) }
                    var downloadId by remember { mutableStateOf(-1L) }

                    LaunchedEffect(Unit) {
                        checkForUpdates { release -> update = release }
                    }

                    AppNav()

                    update?.let { release ->
                        UpdateDialog(
                            release = release,
                            onDismiss = { update = null },
                            onInstall = {
                                downloadId = PersonalAssistantApp.instance()
                                    .container.updateChecker.downloadApk(release)
                                update = null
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
                    "Tap Download to get the APK, then tap the notification " +
                    "to install it."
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
