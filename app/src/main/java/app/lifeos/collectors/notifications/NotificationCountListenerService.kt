package app.lifeos.collectors.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.lifeos.BuildConfig
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.prefs.UserPreferences
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.rollups.DailyRollupRepository
import app.lifeos.core.time.DayCutoff
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

/**
 * Privacy-strict [NotificationListenerService] that counts posted notifications per package.
 *
 * Security invariants:
 * - Counts ONLY (`packageName` and timestamp).
 * - NEVER reads `notification.extras`, title, text, subtext, or `tickerText`.
 * - Never logs personal data or package notifications.
 */
@AndroidEntryPoint
class NotificationCountListenerService : NotificationListenerService() {

    @Inject
    lateinit var eventDao: EventDao

    @Inject
    lateinit var preferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var dailyRollupRepository: DailyRollupRepository

    @Inject
    lateinit var dayMirrorRegenerator: DayMirrorRegenerator

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cachedPrefs = MutableStateFlow(UserPreferences())
    private val aggregator = NotificationCountAggregator()
    private val lastRollupRebuildMs = AtomicLong(0L)
    private val json: Json = EventEnvelope.DefaultJson

    override fun onCreate() {
        super.onCreate()
        serviceScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                cachedPrefs.value = prefs
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.isOngoing) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val sourcePkg = sbn.packageName
        if (sourcePkg.isNullOrBlank() || sourcePkg == packageName) return

        val prefs = cachedPrefs.value
        if (!prefs.notifCountEnabled) return

        val nowMs = System.currentTimeMillis()
        val eventTs = sbn.postTime.takeIf { it > 0L } ?: nowMs
        aggregator.record(sourcePkg, eventTs)

        val dueBuckets = aggregator.flushIfDue(nowMs = nowMs, force = false)
        if (dueBuckets.isNotEmpty()) {
            persistBucketsAsync(
                buckets = dueBuckets,
                cutoffHour = prefs.dayCutoffHour,
                scope = serviceScope,
                cancelScopeAfter = false
            )
        }
    }

    override fun onDestroy() {
        val prefs = cachedPrefs.value
        val remaining = aggregator.flushIfDue(nowMs = System.currentTimeMillis(), force = true)
        if (remaining.isNotEmpty() && prefs.notifCountEnabled) {
            val shutdownScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            persistBucketsAsync(
                buckets = remaining,
                cutoffHour = prefs.dayCutoffHour,
                scope = shutdownScope,
                cancelScopeAfter = true
            )
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun persistBucketsAsync(
        buckets: List<AggregatedNotifBucket>,
        cutoffHour: Int,
        scope: CoroutineScope,
        cancelScopeAfter: Boolean
    ) {
        scope.launch {
            try {
                val zoneRules = ZoneId.systemDefault().rules
                val affectedDates = mutableSetOf<String>()
                val entities = buckets.map { bucket ->
                    val ts = bucket.windowEndMs
                    val tzOffsetMin = zoneRules.getOffset(Instant.ofEpochMilli(ts)).totalSeconds / 60
                    val localDate = DayCutoff.deriveLocalDate(ts, tzOffsetMin, cutoffHour)
                    affectedDates.add(localDate)

                    val payload = NotifCountPayload(
                        packageName = bucket.packageName,
                        count = bucket.count,
                        windowMs = bucket.windowMs
                    )
                    EventEnvelope(
                        id = UUID.randomUUID().toString(),
                        tsUtc = ts,
                        tzOffsetMin = tzOffsetMin,
                        localDate = localDate,
                        stream = EventStreams.NOTIF_COUNT,
                        type = TYPE_NOTIF_COUNT,
                        payload = json.encodeToJsonElement(payload),
                        source = SOURCE_NOTIFICATION_LISTENER,
                        schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                        appVersion = BuildConfig.VERSION_NAME
                    ).toEntity(json)
                }

                eventDao.insertAll(entities)

                val nowMs = System.currentTimeMillis()
                val prevRebuild = lastRollupRebuildMs.get()
                if (nowMs - prevRebuild >= ROLLUP_REBUILD_THROTTLE_MS &&
                    lastRollupRebuildMs.compareAndSet(prevRebuild, nowMs)
                ) {
                    for (date in affectedDates.sorted()) {
                        dailyRollupRepository.rebuildDay(date, regenerateMirror = false)
                        dayMirrorRegenerator.regenerateDay(date)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Fail silently; never crash listener service or log personal data.
            } finally {
                if (cancelScopeAfter) {
                    scope.cancel()
                }
            }
        }
    }

    companion object {
        const val TYPE_NOTIF_COUNT = "NOTIF_COUNT"
        const val SOURCE_NOTIFICATION_LISTENER = "notification_listener"
        private const val ROLLUP_REBUILD_THROTTLE_MS = 30_000L
    }
}
