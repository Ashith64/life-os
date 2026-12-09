package app.lifeos.export

enum class ImportMode {
    MERGE_SKIP_EXISTING,
    REPLACE_ALL
}

enum class ImportErrorCode {
    MISSING_MANIFEST,
    INVALID_MANIFEST,
    UNSUPPORTED_SCHEMA_VERSION,
    MISSING_ARCHIVE_FILE,
    CHECKSUM_MISMATCH,
    MALFORMED_RECORD,
    IO_ERROR
}

data class ImportFailure(
    val code: ImportErrorCode,
    val filePath: String? = null,
    val message: String
)

data class ImportProgress(
    val stage: String,
    val completedSteps: Int,
    val totalSteps: Int
)

data class ImportResult(
    val success: Boolean,
    val mode: ImportMode,
    val importedEvents: Long = 0L,
    val importedRollups: Long = 0L,
    val importedTasks: Long = 0L,
    val importedSleepNights: Long = 0L,
    val importedJournalEntries: Long = 0L,
    val restoredFiles: Int = 0,
    val errors: List<ImportFailure> = emptyList(),
    val durationMs: Long = 0L
)
