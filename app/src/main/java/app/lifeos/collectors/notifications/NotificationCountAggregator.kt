package app.lifeos.collectors.notifications

data class AggregatedNotifBucket(
    val packageName: String,
    val count: Int,
    val windowStartMs: Long,
    val windowEndMs: Long
) {
    val windowMs: Long
        get() = (windowEndMs - windowStartMs).coerceAtLeast(0L)
}

/**
 * Pure Kotlin thread-safe in-memory notification counter.
 * Batches bursts of notifications per package and flushes when the time window
 * reaches [flushIntervalMs], total pending count reaches [maxBatchSize], or [force] is true.
 */
class NotificationCountAggregator(
    private val flushIntervalMs: Long = DEFAULT_FLUSH_INTERVAL_MS,
    private val maxBatchSize: Int = DEFAULT_MAX_BATCH_SIZE
) {
    init {
        require(flushIntervalMs > 0L) { "flushIntervalMs must be positive" }
        require(maxBatchSize > 0) { "maxBatchSize must be positive" }
    }

    private val countsByPackage = LinkedHashMap<String, Int>()
    private var windowStartMs: Long = Long.MIN_VALUE
    private var pendingTotal: Int = 0

    @Synchronized
    fun record(packageName: String, timestampMs: Long) {
        if (packageName.isBlank()) return
        if (windowStartMs == Long.MIN_VALUE) {
            windowStartMs = timestampMs
        } else if (timestampMs < windowStartMs) {
            windowStartMs = timestampMs
        }
        countsByPackage[packageName] = (countsByPackage[packageName] ?: 0) + 1
        pendingTotal++
    }

    @Synchronized
    fun flushIfDue(
        nowMs: Long,
        force: Boolean = false
    ): List<AggregatedNotifBucket> {
        if (pendingTotal == 0 || countsByPackage.isEmpty()) {
            return emptyList()
        }

        val elapsed = nowMs - windowStartMs
        val isDue = force ||
            pendingTotal >= maxBatchSize ||
            (windowStartMs != Long.MIN_VALUE && elapsed >= flushIntervalMs)

        if (!isDue) {
            return emptyList()
        }

        val startTs = if (windowStartMs == Long.MIN_VALUE) nowMs else windowStartMs
        val endTs = maxOf(nowMs, startTs)

        val flushed = countsByPackage.entries
            .sortedBy { it.key }
            .map { (pkg, count) ->
                AggregatedNotifBucket(
                    packageName = pkg,
                    count = count,
                    windowStartMs = startTs,
                    windowEndMs = endTs
                )
            }

        countsByPackage.clear()
        windowStartMs = Long.MIN_VALUE
        pendingTotal = 0
        return flushed
    }

    @Synchronized
    fun pendingCount(): Int = pendingTotal

    companion object {
        const val DEFAULT_FLUSH_INTERVAL_MS = 60_000L
        const val DEFAULT_MAX_BATCH_SIZE = 20
    }
}
