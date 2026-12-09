package app.lifeos.spikeb.domain

enum class PendingIntentMode(val label: String) {
    MUTABLE("FLAG_MUTABLE"),
    IMMUTABLE("FLAG_IMMUTABLE")
}

enum class ReceiverHandoffMode(val label: String) {
    GO_ASYNC("goAsync"),
    WORK_MANAGER("WorkManager")
}

enum class SleepSegmentStatus(val label: String) {
    SUCCESSFUL("SUCCESSFUL"),
    MISSING_DATA("MISSING_DATA"),
    NOT_DETECTED("NOT_DETECTED"),
    UNKNOWN("UNKNOWN")
}

data class SleepSegmentData(
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val status: SleepSegmentStatus,
    val receivedAtUtcMs: Long
)

data class SleepClassifyData(
    val timestampMillis: Long,
    val confidence: Int,
    val motion: Int,
    val light: Int,
    val receivedAtUtcMs: Long
)

enum class LifecycleMarkerType {
    REGISTER_SUCCESS,
    REGISTER_ERROR,
    UNREGISTER_SUCCESS,
    UNREGISTER_ERROR,
    BOOT_COMPLETED,
    MY_PACKAGE_REPLACED,
    RE_REGISTER_ON_LAUNCH,
    EMPTY_INTENT_RECEIVED
}
