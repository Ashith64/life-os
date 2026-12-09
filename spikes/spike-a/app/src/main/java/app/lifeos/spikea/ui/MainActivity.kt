package app.lifeos.spikea.ui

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
import app.lifeos.spikea.data.UsageEventsDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val viewModel: SpikeAViewModel by viewModels {
        SpikeAViewModel.factory(
            dataSource = UsageEventsDataSource(context = applicationContext)
        )
    }

    private val snackbarHostState = SnackbarHostState()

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
                SpikeAScreen(
                    uiState = uiState,
                    snackbarHostState = snackbarHostState,
                    onGrantUsageAccess = { openUsageAccessSettings() },
                    onSelectDay = viewModel::selectDay,
                    onRefresh = viewModel::refresh,
                    onSelectTab = viewModel::selectTab,
                    onDigitalWellbeingInputChange = viewModel::updateDigitalWellbeingInput,
                    onSelectEventTypeFilter = viewModel::selectEventTypeFilter,
                    onPackageFilterChange = viewModel::updatePackageFilter,
                    onCopyLog = { copyLogToClipboard() },
                    onSaveTxt = { createDocumentLauncher.launch(viewModel.suggestedExportFileName()) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResumeCheckPermission()
    }

    private fun openUsageAccessSettings() {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    private fun copyLogToClipboard() {
        lifecycleScope.launch {
            val text = viewModel.buildClipboardLog()
            if (text == null) {
                snackbarHostState.showSnackbar("No report loaded yet.")
                return@launch
            }
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard == null) {
                snackbarHostState.showSnackbar("Clipboard service unavailable.")
                return@launch
            }
            clipboard.setPrimaryClip(ClipData.newPlainText("Life OS Spike A Log", text))
            snackbarHostState.showSnackbar("Copied log to clipboard (capped at 200 events).")
        }
    }

    private fun exportFullLogToUri(uri: Uri) {
        lifecycleScope.launch {
            val text = viewModel.buildFullExportLog()
            if (text == null) {
                snackbarHostState.showSnackbar("No report loaded to export.")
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
                snackbarHostState.showSnackbar("Saved full day log.")
            } else {
                snackbarHostState.showSnackbar(
                    "Export failed: ${result.exceptionOrNull()?.message ?: "unknown error"}"
                )
            }
        }
    }
}
