package app.lifeos.ui.export

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.export.ExportFormat
import app.lifeos.export.ExportProgress
import app.lifeos.export.ExportRepository
import app.lifeos.export.ExportRequest
import app.lifeos.export.ExportResult
import app.lifeos.export.ImportMode
import app.lifeos.export.ImportProgress
import app.lifeos.export.ImportRepository
import app.lifeos.export.ImportResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DataExportUiState(
    val selectedFormat: ExportFormat = ExportFormat.FULL_ZIP,
    val includeMedia: Boolean = true,
    val startDate: String? = null,
    val endDate: String? = null,
    val isExporting: Boolean = false,
    val exportProgress: ExportProgress? = null,
    val lastExportResult: ExportResult? = null,
    val exportError: String? = null,
    val selectedImportMode: ImportMode = ImportMode.MERGE_SKIP_EXISTING,
    val pendingReplaceConfirmUri: Uri? = null,
    val isImporting: Boolean = false,
    val importProgress: ImportProgress? = null,
    val lastImportResult: ImportResult? = null,
    val importError: String? = null
) {
    val isBusy: Boolean
        get() = isExporting || isImporting
}

@HiltViewModel
class DataExportViewModel @Inject constructor(
    private val exportRepository: ExportRepository,
    private val importRepository: ImportRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DataExportUiState())
    val uiState: StateFlow<DataExportUiState> = _uiState.asStateFlow()

    fun setFormat(format: ExportFormat) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(selectedFormat = format) }
    }

    fun setIncludeMedia(include: Boolean) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(includeMedia = include) }
    }

    fun setDateRange(startDate: String?, endDate: String?) {
        if (_uiState.value.isBusy) return
        _uiState.update {
            it.copy(
                startDate = startDate,
                endDate = endDate
            )
        }
    }

    fun exportToUri(uri: Uri) {
        val current = _uiState.value
        if (current.isBusy) return

        val request = ExportRequest(
            format = current.selectedFormat,
            startDate = current.startDate,
            endDate = current.endDate,
            includeMedia = current.selectedFormat == ExportFormat.FULL_ZIP && current.includeMedia
        )

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExporting = true,
                    exportProgress = ExportProgress("Preparing export…", 0, 1),
                    lastExportResult = null,
                    exportError = null
                )
            }

            try {
                val outcome = exportRepository.exportToUri(
                    uri = uri,
                    request = request,
                    onProgress = { progress ->
                        _uiState.update { it.copy(exportProgress = progress) }
                    }
                )

                outcome.fold(
                    onSuccess = { result ->
                        _uiState.update {
                            it.copy(
                                isExporting = false,
                                exportProgress = null,
                                lastExportResult = result,
                                exportError = null
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isExporting = false,
                                exportProgress = null,
                                exportError = err.message?.takeIf { msg -> msg.isNotBlank() }
                                    ?: "Export failed. Please try again."
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                _uiState.update {
                    it.copy(isExporting = false, exportProgress = null)
                }
                throw e
            }
        }
    }

    fun setImportMode(mode: ImportMode) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(selectedImportMode = mode) }
    }

    fun onArchiveSelectedForImport(uri: Uri) {
        val current = _uiState.value
        if (current.isBusy) return

        when (current.selectedImportMode) {
            ImportMode.REPLACE_ALL -> {
                _uiState.update { it.copy(pendingReplaceConfirmUri = uri) }
            }

            ImportMode.MERGE_SKIP_EXISTING -> {
                startImport(uri = uri, mode = ImportMode.MERGE_SKIP_EXISTING)
            }
        }
    }

    fun confirmReplaceImport() {
        val uri = _uiState.value.pendingReplaceConfirmUri ?: return
        _uiState.update { it.copy(pendingReplaceConfirmUri = null) }
        startImport(uri = uri, mode = ImportMode.REPLACE_ALL)
    }

    fun dismissReplaceConfirm() {
        _uiState.update { it.copy(pendingReplaceConfirmUri = null) }
    }

    fun clearMessages() {
        _uiState.update {
            it.copy(
                lastExportResult = null,
                exportError = null,
                lastImportResult = null,
                importError = null
            )
        }
    }

    private fun startImport(uri: Uri, mode: ImportMode) {
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImporting = true,
                    importProgress = ImportProgress("Verifying archive…", 0, 1),
                    lastImportResult = null,
                    importError = null
                )
            }

            try {
                val result = importRepository.importFromUri(
                    uri = uri,
                    mode = mode,
                    onProgress = { progress ->
                        _uiState.update { it.copy(importProgress = progress) }
                    }
                )

                _uiState.update {
                    it.copy(
                        isImporting = false,
                        importProgress = null,
                        lastImportResult = result,
                        importError = if (!result.success && result.errors.isEmpty()) {
                            "Import failed."
                        } else {
                            null
                        }
                    )
                }
            } catch (e: CancellationException) {
                _uiState.update {
                    it.copy(isImporting = false, importProgress = null)
                }
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        importProgress = null,
                        importError = e.message?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Import failed. Please check the archive and try again."
                    )
                }
            }
        }
    }
}
