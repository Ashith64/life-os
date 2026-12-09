package app.lifeos.ui.export

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.lifeos.export.ExportFormat
import app.lifeos.export.ExportProgress
import app.lifeos.export.ExportResult
import app.lifeos.export.ImportMode
import app.lifeos.export.ImportProgress
import app.lifeos.export.ImportResult
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DataExportScreen(
    uiState: DataExportUiState,
    onSelectFormat: (ExportFormat) -> Unit,
    onToggleIncludeMedia: (Boolean) -> Unit,
    onSetDateRange: (String?, String?) -> Unit,
    onExportToUri: (Uri) -> Unit,
    onSelectImportMode: (ImportMode) -> Unit,
    onArchiveSelectedForImport: (Uri) -> Unit,
    onConfirmReplaceImport: () -> Unit,
    onDismissReplaceConfirm: () -> Unit,
    onClearMessages: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val today = remember { LocalDate.now() }
    val todayIso = remember(today) { today.format(DateTimeFormatter.ISO_LOCAL_DATE) }
    val last30StartIso = remember(today) { today.minusDays(29L).format(DateTimeFormatter.ISO_LOCAL_DATE) }
    val last7StartIso = remember(today) { today.minusDays(6L).format(DateTimeFormatter.ISO_LOCAL_DATE) }

    // Dedicated CreateDocument launchers per MIME type so SAF always receives the exact MIME type.
    val createZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.FULL_ZIP.mimeType)
    ) { uri ->
        if (uri != null) onExportToUri(uri)
    }

    val createJsonlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.JSONL_EVENTS.mimeType)
    ) { uri ->
        if (uri != null) onExportToUri(uri)
    }

    val openArchiveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onArchiveSelectedForImport(uri)
    }

    val isAllTime = uiState.startDate == null && uiState.endDate == null
    val isLast30 = uiState.startDate == last30StartIso && uiState.endDate == todayIso
    val isLast7 = uiState.startDate == last7StartIso && uiState.endDate == todayIso

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Data & Export",
                        style = MaterialTheme.typography.headlineSmall
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = LifeOsDimens.ScreenHorizontalPadding,
                end = LifeOsDimens.ScreenHorizontalPadding,
                top = 4.dp,
                bottom = 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
        ) {
            // 1. Export section
            item(key = "hdr_export") {
                SectionHeader("EXPORT LOCAL DATA")
            }

            item(key = "card_export_format") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalTop,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Export Format",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Every archive includes schema_version, data_dictionary.md, and SHA-256 checksums.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ExportFormat.entries.forEach { format ->
                                FilterChip(
                                    selected = uiState.selectedFormat == format,
                                    enabled = !uiState.isBusy,
                                    onClick = { onSelectFormat(format) },
                                    label = { Text(format.label) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "card_export_range") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val rangeSubtitle = if (isAllTime) {
                            "All recorded days"
                        } else {
                            "${uiState.startDate ?: "Start"} to ${uiState.endDate ?: "Today"}"
                        }
                        Text(
                            text = "Date Range",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = rangeSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = isAllTime,
                                enabled = !uiState.isBusy,
                                onClick = { onSetDateRange(null, null) },
                                label = { Text("All Time") }
                            )
                            FilterChip(
                                selected = isLast30,
                                enabled = !uiState.isBusy,
                                onClick = { onSetDateRange(last30StartIso, todayIso) },
                                label = { Text("Last 30 Days") }
                            )
                            FilterChip(
                                selected = isLast7,
                                enabled = !uiState.isBusy,
                                onClick = { onSetDateRange(last7StartIso, todayIso) },
                                label = { Text("Last 7 Days") }
                            )
                        }
                    }
                }
            }

            if (uiState.selectedFormat == ExportFormat.FULL_ZIP) {
                item(key = "card_export_media") {
                    Surface(
                        shape = LifeOsGroupedShapes.VerticalMiddle,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                                vertical = LifeOsDimens.ListTileVerticalPadding
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Include Media",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Stream decrypted journal photos, videos, and files into the ZIP.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.includeMedia,
                                enabled = !uiState.isBusy,
                                onCheckedChange = onToggleIncludeMedia
                            )
                        }
                    }
                }
            }

            item(key = "card_export_action") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalBottom,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (uiState.isExporting) {
                            ExportProgressBlock(progress = uiState.exportProgress)
                        }

                        Button(
                            onClick = {
                                val fileName = "lifeos-export-$todayIso.${uiState.selectedFormat.fileExtension}"
                                when (uiState.selectedFormat) {
                                    ExportFormat.JSONL_EVENTS -> createJsonlLauncher.launch(fileName)
                                    ExportFormat.FULL_ZIP,
                                    ExportFormat.CSV_BUNDLE -> createZipLauncher.launch(fileName)
                                }
                            },
                            enabled = !uiState.isBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileUpload,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text("Export via Files (SAF)")
                        }
                    }
                }
            }

            if (uiState.lastExportResult != null || !uiState.exportError.isNullOrBlank()) {
                item(key = "card_export_result") {
                    ExportResultCard(
                        result = uiState.lastExportResult,
                        errorMessage = uiState.exportError,
                        onDismiss = onClearMessages
                    )
                }
            }

            // 2. Restore / Import section
            item(key = "hdr_import") {
                SectionHeader("RESTORE / IMPORT BACKUP")
            }

            item(key = "card_import_mode") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalTop,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Import Mode",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Archives are verified against manifest.json SHA-256 checksums before any local data is modified.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = uiState.selectedImportMode == ImportMode.MERGE_SKIP_EXISTING,
                                enabled = !uiState.isBusy,
                                onClick = { onSelectImportMode(ImportMode.MERGE_SKIP_EXISTING) },
                                label = { Text("Merge & Skip Existing") }
                            )
                            FilterChip(
                                selected = uiState.selectedImportMode == ImportMode.REPLACE_ALL,
                                enabled = !uiState.isBusy,
                                onClick = { onSelectImportMode(ImportMode.REPLACE_ALL) },
                                label = { Text("Replace All Local Data") }
                            )
                        }
                    }
                }
            }

            item(key = "card_import_action") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalBottom,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (uiState.isImporting) {
                            ImportProgressBlock(progress = uiState.importProgress)
                        }

                        OutlinedButton(
                            onClick = {
                                openArchiveLauncher.launch(
                                    arrayOf("application/zip", "application/octet-stream")
                                )
                            },
                            enabled = !uiState.isBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileDownload,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text("Import Backup ZIP (SAF)")
                        }
                    }
                }
            }

            if (uiState.lastImportResult != null || !uiState.importError.isNullOrBlank()) {
                item(key = "card_import_result") {
                    ImportResultCard(
                        result = uiState.lastImportResult,
                        errorMessage = uiState.importError,
                        onDismiss = onClearMessages
                    )
                }
            }
        }
    }

    if (uiState.pendingReplaceConfirmUri != null) {
        AlertDialog(
            onDismissRequest = onDismissReplaceConfirm,
            title = { Text("Replace all local data?") },
            text = {
                Text(
                    "Once the backup ZIP passes manifest.json SHA-256 verification, all existing " +
                        "local events, rollups, task instances, sleep nights, journal entries, and " +
                        "day mirror files will be cleared and replaced from the archive."
                )
            },
            confirmButton = {
                Button(onClick = onConfirmReplaceImport) {
                    Text("Replace All")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissReplaceConfirm) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ExportProgressBlock(progress: ExportProgress?) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = progress?.stage ?: "Exporting…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (progress != null && progress.totalSteps > 0) {
            val fraction = (progress.completedSteps.toFloat() / progress.totalSteps.toFloat())
                .coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ImportProgressBlock(progress: ImportProgress?) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = progress?.stage ?: "Importing…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (progress != null && progress.totalSteps > 0) {
            val fraction = (progress.completedSteps.toFloat() / progress.totalSteps.toFloat())
                .coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ExportResultCard(
    result: ExportResult?,
    errorMessage: String?,
    onDismiss: () -> Unit
) {
    val isError = !errorMessage.isNullOrBlank()
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        shape = LifeOsGroupedShapes.SingleItem,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(
                start = LifeOsDimens.GlanceCardPadding,
                top = 12.dp,
                bottom = 12.dp,
                end = 4.dp
            ),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (isError) "Export Failed" else "Export Complete",
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor
                )
                if (isError) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor
                    )
                } else if (result != null) {
                    Text(
                        text = "${result.totalFiles} file(s) • ${result.totalRowsExported} rows • " +
                            "${formatByteSize(result.totalBytesWritten)} • ${result.durationMs} ms",
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor
                    )
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = contentColor
                )
            }
        }
    }
}

@Composable
private fun ImportResultCard(
    result: ImportResult?,
    errorMessage: String?,
    onDismiss: () -> Unit
) {
    val isError = !errorMessage.isNullOrBlank() || (result != null && !result.success)
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        shape = LifeOsGroupedShapes.SingleItem,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(
                start = LifeOsDimens.GlanceCardPadding,
                top = 12.dp,
                bottom = 12.dp,
                end = 4.dp
            ),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (isError) "Import Failed" else "Import Complete",
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor
                    )
                }
                if (result != null) {
                    if (result.success) {
                        Text(
                            text = "Events: ${result.importedEvents} • Rollups: ${result.importedRollups} • " +
                                "Tasks: ${result.importedTasks} • Sleep: ${result.importedSleepNights} • " +
                                "Journal: ${result.importedJournalEntries} • Files: ${result.restoredFiles} " +
                                "(${result.durationMs} ms)",
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor
                        )
                    } else {
                        result.errors.take(6).forEach { failure ->
                            val pathPrefix = failure.filePath?.let { "$it: " }.orEmpty()
                            Text(
                                text = "[${failure.code.name}] $pathPrefix${failure.message}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = contentColor
                            )
                        }
                        if (result.errors.size > 6) {
                            Text(
                                text = "+ ${result.errors.size - 6} more error(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = contentColor
                            )
                        }
                    }
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = contentColor
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp, start = 4.dp)
    )
}

private fun formatByteSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
        safe >= 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
        else -> "$safe B"
    }
}
