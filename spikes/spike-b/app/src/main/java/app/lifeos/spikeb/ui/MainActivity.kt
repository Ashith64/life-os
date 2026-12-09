package app.lifeos.spikeb.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.lifeos.spikeb.data.SleepRegistrar
import app.lifeos.spikeb.data.SpikeBPrefs
import app.lifeos.spikeb.domain.SleepLogStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: SpikeBViewModel by viewModels {
        val appContext = applicationContext
        val prefs = SpikeBPrefs(appContext)
        val logStore = SleepLogStore(File(appContext.filesDir, SleepLogStore.LOG_FILE_NAME))
        val registrar = SleepRegistrar(
            context = appContext,
            prefs = prefs,
            logStore = logStore
        )
        SpikeBViewModel.factory(
            prefs = prefs,
            registrar = registrar,
            logStore = logStore
        )
    }

    private val snackbarHostState = SnackbarHostState()

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        viewModel.onPermissionResult(granted)
    }

    private val createDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        if (uri != null) {
            exportFullLogToUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()

            MaterialTheme(colorScheme = colorScheme) {
                SpikeBScreen(
                    uiState = uiState,
                    snackbarHostState = snackbarHostState,
                    onRequestPermission = {
                        requestPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                    },
                    onOpenAppSettings = { openAppSettings() },
                    onSelectPendingIntentMode = viewModel::setPendingIntentMode,
                    onSelectHandoffMode = viewModel::setHandoffMode,
                    onRegister = viewModel::register,
                    onUnregister = viewModel::unregister,
                    onRefreshLogs = viewModel::refreshLogs,
                    onCopyLog = { copyLogToClipboard() },
                    onSaveTxt = { createDocumentLauncher.launch(viewModel.suggestedExportFileName()) },
                    onClearLogs = viewModel::clearLogs
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResumeRefresh()
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    private fun copyLogToClipboard() {
        lifecycleScope.launch {
            val text = viewModel.buildClipboardText()
            if (text.isBlank()) {
                snackbarHostState.showSnackbar("Log is empty.")
                return@launch
            }
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard == null) {
                snackbarHostState.showSnackbar("Clipboard service unavailable.")
                return@launch
            }
            clipboard.setPrimaryClip(ClipData.newPlainText("Life OS Spike B Sleep Log", text))
            snackbarHostState.showSnackbar("Copied last 50 lines to clipboard.")
        }
    }

    private fun exportFullLogToUri(uri: Uri) {
        lifecycleScope.launch {
            val text = viewModel.buildFullExportText()
            if (text.isBlank()) {
                snackbarHostState.showSnackbar("Log is empty.")
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("Unable to open output stream.")
                }
            }
            if (result.isSuccess) {
                snackbarHostState.showSnackbar("Saved full sleep log.")
            } else {
                snackbarHostState.showSnackbar(
                    "Export failed: ${result.exceptionOrNull()?.message ?: "unknown error"}"
                )
            }
        }
    }
}
