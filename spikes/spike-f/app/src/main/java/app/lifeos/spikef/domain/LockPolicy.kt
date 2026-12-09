package app.lifeos.spikef.domain

enum class LockTimeoutMode(
    val label: String,
    val timeoutMs: Long?
) {
    SIXTY_SECONDS("60s", 60_000L),
    FIVE_SECONDS("5s (fast test)", 5_000L),
    OFF("Off", null)
}

data class LockState(
    val isLocked: Boolean = true,
    val timeoutMode: LockTimeoutMode = LockTimeoutMode.SIXTY_SECONDS,
    val backgroundedAtMs: Long? = null
)

data class ForegroundResult(
    val state: LockState,
    val didRelock: Boolean,
    val elapsedBackgroundMs: Long?
)

object LockPolicy {

    fun onUnlockSucceeded(state: LockState): LockState =
        state.copy(
            isLocked = false,
            backgroundedAtMs = null
        )

    fun onManualLock(state: LockState): LockState =
        state.copy(
            isLocked = true,
            backgroundedAtMs = null
        )

    fun onBackgrounded(
        state: LockState,
        isChangingConfigurations: Boolean,
        nowMs: Long
    ): LockState {
        if (isChangingConfigurations) {
            return state
        }
        if (state.isLocked) {
            return state.copy(backgroundedAtMs = null)
        }
        return state.copy(backgroundedAtMs = nowMs)
    }

    fun onForegrounded(
        state: LockState,
        nowMs: Long
    ): ForegroundResult {
        if (state.isLocked) {
            return ForegroundResult(
                state = state.copy(backgroundedAtMs = null),
                didRelock = false,
                elapsedBackgroundMs = null
            )
        }

        val backgroundedAt = state.backgroundedAtMs
            ?: return ForegroundResult(
                state = state,
                didRelock = false,
                elapsedBackgroundMs = null
            )

        val elapsedMs = (nowMs - backgroundedAt).coerceAtLeast(0L)
        val timeoutMs = state.timeoutMode.timeoutMs
        val shouldRelock = timeoutMs != null && elapsedMs >= timeoutMs

        return ForegroundResult(
            state = state.copy(
                isLocked = shouldRelock,
                backgroundedAtMs = null
            ),
            didRelock = shouldRelock,
            elapsedBackgroundMs = elapsedMs
        )
    }

    fun onTimeoutModeChanged(
        state: LockState,
        mode: LockTimeoutMode
    ): LockState = state.copy(timeoutMode = mode)
}
