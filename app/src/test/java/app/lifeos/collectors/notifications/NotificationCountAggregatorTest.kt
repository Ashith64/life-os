package app.lifeos.collectors.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationCountAggregatorTest {

    @Test
    fun flushesWhenIntervalElapsesAndResetsPendingState() {
        val aggregator = NotificationCountAggregator(
            flushIntervalMs = 60_000L,
            maxBatchSize = 20
        )

        aggregator.record("com.whatsapp", 1_000L)
        aggregator.record("com.whatsapp", 10_000L)
        aggregator.record("com.google.android.gm", 25_000L)

        assertTrue(aggregator.flushIfDue(nowMs = 59_000L).isEmpty())
        assertEquals(3, aggregator.pendingCount())

        val buckets = aggregator.flushIfDue(nowMs = 61_000L)
        assertEquals(2, buckets.size)

        assertEquals("com.google.android.gm", buckets[0].packageName)
        assertEquals(1, buckets[0].count)
        assertEquals(1_000L, buckets[0].windowStartMs)
        assertEquals(61_000L, buckets[0].windowEndMs)
        assertEquals(60_000L, buckets[0].windowMs)

        assertEquals("com.whatsapp", buckets[1].packageName)
        assertEquals(2, buckets[1].count)

        assertEquals(0, aggregator.pendingCount())
        assertTrue(aggregator.flushIfDue(nowMs = 120_000L, force = true).isEmpty())
    }

    @Test
    fun flushesImmediatelyWhenMaxBatchSizeReached() {
        val aggregator = NotificationCountAggregator(
            flushIntervalMs = 60_000L,
            maxBatchSize = 3
        )

        aggregator.record("com.example.chat", 1_000L)
        aggregator.record("com.example.chat", 1_500L)
        assertTrue(aggregator.flushIfDue(nowMs = 2_000L).isEmpty())

        aggregator.record("com.example.mail", 2_500L)
        val buckets = aggregator.flushIfDue(nowMs = 2_500L)
        assertEquals(2, buckets.size)
        assertEquals(2, buckets.first { it.packageName == "com.example.chat" }.count)
        assertEquals(1, buckets.first { it.packageName == "com.example.mail" }.count)
        assertEquals(0, aggregator.pendingCount())
    }

    @Test
    fun forceFlushEmitsPendingAndIgnoresBlankPackages() {
        val aggregator = NotificationCountAggregator()

        aggregator.record("", 1_000L)
        aggregator.record("   ", 1_500L)
        assertEquals(0, aggregator.pendingCount())

        aggregator.record("com.example.news", 2_000L)
        val forced = aggregator.flushIfDue(nowMs = 2_100L, force = true)
        assertEquals(1, forced.size)
        assertEquals("com.example.news", forced[0].packageName)
        assertEquals(1, forced[0].count)
    }
}
