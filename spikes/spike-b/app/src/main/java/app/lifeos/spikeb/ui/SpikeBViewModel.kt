package app.lifeos.spikeb.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.lifeos.spikeb.data.SleepRegistrar
import app.lifeos.spikeb.data.SpikeBPrefs
import app.lifeos.spikeb.domain.LifecycleMarkerType
import app.lifeos.spikeb.domain.PendingIntentMode
import app.lifeos.spikeb.domain.ReceiverHandoffMode
import app.lifeos.spikeb.domain.SleepLogStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class IndexedLogLine(
    val index: Int,
    val text: String
)

data class SpikeBUiState(
    val hasPermission: Boolean = false,
    val isRegistered: Boolean = false,
    val pendingIntentMode: PendingIntentMode = PendingIntentMode.MUTABLE,
    val handoffMode: ReceiverHandoffMode = ReceiverHandoffMode.GO_ASYNC,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val last50Lines: List<IndexedLogLine> = emptyList()
)

class SpikeBViewModel(
    private val prefs: SpikeBPrefs,
    private val registrar: SleepRegistrar,
    private val logStore: SleepLogStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() }
) : ViewModel() {

    private val _uiState = MutableStateFlow(SpikeBUiState())
    val uiState: StateFlow<SpikeBUiState> = _uiState.asStateFlow()

    private var didLaunchReregister = false

    init {
        onAppLaunchCheck()
    }

    private fun onAppLaunchCheck() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val snapshot = withContext(ioDispatcher) { readCurrentSnapshot() }
            _uiState.update {
                it.copy(
                    hasPermission = snapshot.hasPermission,
                    isRegistered = snapshot.isRegistered,
                    pendingIntentMode = snapshot.pendingIntentMode,
                    handoffMode = snapshot.handoffMode,
                    last50Lines = snapshot.last50Lines
                )
            }

            if (snapshot.hasPermission && snapshot.isRegistered && !didLaunchReregister) {
                didLaunchReregister = true
                val result = registrar.register(
                    mode = snapshot.pendingIntentMode,
                    triggerMarker = LifecycleMarkerType.RE_REGISTER_ON_LAUNCH
                )
                val updated = withContext(ioDispatcher) { readCurrentSnapshot() }
                _uiState.update {
                    it.copy(
                        hasPermission = updated.hasPermission,
                        isRegistered = updated.isRegistered,
                        pendingIntentMode = updated.pendingIntentMode,
                        handoffMode = updated.handoffMode,
                        last50Lines = updated.last50Lines,
                        isBusy = false,
                        statusMessage = if (result.isSuccess) {
                            "Re-registered on launch (${updated.pendingIntentMode.label})."
                        } else {
                            "Launch re-register failed: ${result.exceptionOrNull()?.message ?: "unknown"}"
                        }
                    )
                }
            } else {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun onResumeRefresh() {
        viewModelScope.launch {
            val snapshot = withContext(ioDispatcher) { readCurrentSnapshot() }
            _uiState.update {
                it.copy(
                    hasPermission = snapshot.hasPermission,
                    isRegistered = snapshot.isRegistered,
                    pendingIntentMode = snapshot.pendingIntentMode,
                    handoffMode = snapshot.handoffMode,
                    last50Lines = snapshot.last50Lines
                )
            }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        viewModelScope.launch {
            val snapshot = withContext(ioDispatcher) { readCurrentSnapshot() }
            _uiState.update {
                it.copy(
                    hasPermission = granted || snapshot.hasPermission,
                    isRegistered = snapshot.isRegistered,
                    pendingIntentMode = snapshot.pendingIntentMode,
                    handoffMode = snapshot.handoffMode,
                    last50Lines = snapshot.last50Lines,
                    statusMessage = if (granted || snapshot.hasPermission) {
                        "ACTIVITY_RECOGNITION granted."
                    } else {
                        "ACTIVITY_RECOGNITION denied. Use App Settings if permanently denied."
                    }
                )
            }
        }
    }

    fun setPendingIntentMode(mode: PendingIntentMode) {
        if (_uiState.value.pendingIntentMode == mode) return
        viewModelScope.launch {
            withContext(ioDispatcher) {
                prefs.setPendingIntentMode(mode)
            }
            _uiState.update { it.copy(pendingIntentMode = mode) }

            val state = _uiState.value
            if (state.isRegistered && state.hasPermission) {
                executeRegister(
                    mode = mode,
                    successMessage = "Switched flag & re-registered (${mode.label})."
                )
            } else {
                _uiState.update {
                    it.copy(statusMessage = "PendingIntent flag set to ${mode.label}. Tap Register to apply.")
                }
            }
        }
    }

    fun setHandoffMode(mode: ReceiverHandoffMode) {
        if (_uiState.value.handoffMode == mode) return
        viewModelScope.launch {
            withContext(ioDispatcher) {
                prefs.setHandoffMode(mode)
            }
            _uiState.update {
                it.copy(
                    handoffMode = mode,
                    statusMessage = "Receiver handoff switched to ${mode.label}."
                )
            }
        }
    }

    fun register() {
        val mode = _uiState.value.pendingIntentMode
        viewModelScope.launch {
            executeRegister(
                mode = mode,
                successMessage = "Registered Sleep API (${mode.label}, ${_uiState.value.handoffMode.label})."
            )
        }
    }

    fun unregister() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = registrar.unregister()
            val snapshot = withContext(ioDispatcher) { readCurrentSnapshot() }
            _uiState.update {
                it.copy(
                    hasPermission = snapshot.hasPermission,
                    isRegistered = snapshot.isRegistered,
                    pendingIntentMode = snapshot.pendingIntentMode,
                    handoffMode = snapshot.handoffMode,
                    last50Lines = snapshot.last50Lines,
                    isBusy = false,
                    statusMessage = if (result.isSuccess) {
                        "Unregistered Sleep API updates."
                    } else {
                        "Unregister finished with error: ${result.exceptionOrNull()?.message ?: "unknown"}"
                    }
                )
            }
        }
    }

    fun refreshLogs() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val snapshot = withContext(ioDispatcher) { readCurrentSnapshot() }
            _uiState.update {
                it.copy(
                    hasPermission = snapshot.hasPermission,
                    isRegistered = snapshot.isRegistered,
                    pendingIntentMode = snapshot.pendingIntentMode,
                    handoffMode = snapshot.handoffMode,
                    last50Lines = snapshot.last50Lines,
                    isBusy = false
                )
            }
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            withContext(ioDispatcher) {
                logStore.clear()
            }
            val snapshot = withContext(ioDispatcher) { readCurrentSnapshot() }
            _uiState.update {
                it.copy(
                    last50Lines = snapshot.last50Lines,
                    isBusy = false,
                    statusMessage = "Log file cleared."
                )
            }
        }
    }

    suspend fun buildClipboardText(): String = withContext(ioDispatcher) {
        logStore.readLastLines(SleepLogStore.DEFAULT_TAIL_LIMIT).joinToString("\n")
    }

    suspend fun buildFullExportText(): String = withContext(ioDispatcher) {
        logStore.readAllText()
    }

    fun suggestedExportFileName(): String {
        val dateStamp = LocalDate.now(zoneIdProvider()).format(DateTimeFormatter.ISO_LOCAL_DATE)
        return "lifeos_spike_b_sleep_log_$dateStamp.txt"
    }

    private suspend fun executeRegister(
        mode: PendingIntentMode,
        successMessage: String
    ) {
        _uiState.update { it.copy(isBusy = true) }
        val result = registrar.register(mode = mode)
        val snapshot = withContext(ioDispatcher) { readCurrentSnapshot() }
        _uiState.update {
            it.copy(
                hasPermission = snapshot.hasPermission,
                isRegistered = snapshot.isRegistered,
                pendingIntentMode = snapshot.pendingIntentMode,
                handoffMode = snapshot.handoffMode,
                last50Lines = snapshot.last50Lines,
                isBusy = false,
                statusMessage = if (result.isSuccess) {
                    successMessage
                } else {
                    "Register failed: ${result.exceptionOrNull()?.message ?: "unknown"}"
                }
            )
        }
    }

    private fun readCurrentSnapshot(): Snapshot {
        val lines = logStore.readLastLines(SleepLogStore.DEFAULT_TAIL_LIMIT)
            .mapIndexed { idx, line -> IndexedLogLine(index = idx, text = line) }
        return Snapshot(
            hasPermission = registrar.hasActivityRecognitionPermission(),
            isRegistered = prefs.isRegistered(),
            pendingIntentMode = prefs.getPendingIntentMode(),
            handoffMode = prefs.getHandoffMode(),
            last50Lines = lines
        )
    }

    private data class Snapshot(
        val hasPermission: Boolean,
        val isRegistered: Boolean,
        val pendingIntentMode: PendingIntentMode,
        val handoffMode: ReceiverHandoffMode,
        val last50Lines: List<IndexedLogLine>
    )

    companion object {
        fun factory(
            prefs: SpikeBPrefs,
            registrar: SleepRegistrar,
            logStore: SleepLogStore
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(SpikeBViewModel::class.java)) {
                    return SpikeBViewModel(
                        prefs = prefs,
                        registrar = registrar,
                        logStore = logStore
                    ) as T
                }
                throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
    }
}
