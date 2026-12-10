package app.lifeos.collectors.web

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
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
 * Privacy-hardened [AccessibilityService] reading browser URL bars via
 * `findAccessibilityNodeInfosByViewId` only (Chrome & Samsung Internet).
 *
 * Security & performance invariants:
 * - Never traverses full accessibility node trees.
 * - Never reads `isPassword == true` nodes.
 * - Skips best-effort incognito / Secret Mode sessions completely.
 * - Never logs URLs, domains, or personal data.
 * - All Room inserts, rollup rebuilds, and day-mirror writes run off the main thread.
 */
@AndroidEntryPoint
class WebAccessibilityService : AccessibilityService() {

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
    private val debouncer = WebVisitDebouncer()
    private val lastRollupRebuildMs = AtomicLong(0L)
    private val json: Json = EventEnvelope.DefaultJson

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                cachedPrefs.value = prefs
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventType = event.eventType
        if (
            eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val prefs = cachedPrefs.value
        if (!prefs.webEnabled) return

        val pkgName = event.packageName?.toString() ?: return
        val browserConfig = WebBrowserConfig.forPackage(pkgName) ?: return

        // Best-effort incognito check on event metadata before touching window nodes.
        if (isEventIncognito(event, browserConfig)) return

        val root = findBrowserRoot(browserConfig.packageName) ?: return

        // Best-effort incognito indicator check via explicit view IDs only.
        if (hasIncognitoIndicator(root, browserConfig)) return

        val urlNode = findUrlBarNode(root, browserConfig)
        val nowMs = System.currentTimeMillis()

        if (urlNode == null) {
            // Only emit url_unavailable on window state changes so scrolling doesn't create noise.
            if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                emitIfAllowed(
                    browserPackage = browserConfig.packageName,
                    domain = null,
                    status = WebVisitPayload.STATUS_URL_UNAVAILABLE,
                    nowMs = nowMs,
                    cutoffHour = prefs.dayCutoffHour
                )
            }
            return
        }

        if (urlNode.isPassword) return

        val hintOrDesc = listOfNotNull(
            urlNode.contentDescription?.toString(),
            urlNode.hintText?.toString()
        ).joinToString(" ")
        if (WebUrlParser.isIncognitoText(hintOrDesc, browserConfig.incognitoHints)) return

        val rawUrlText = urlNode.text?.toString()
        if (WebUrlParser.isIncognitoText(rawUrlText, browserConfig.incognitoHints)) return

        val domain = WebUrlParser.extractDomain(rawUrlText)
        if (domain != null) {
            emitIfAllowed(
                browserPackage = browserConfig.packageName,
                domain = domain,
                status = WebVisitPayload.STATUS_OK,
                nowMs = nowMs,
                cutoffHour = prefs.dayCutoffHour
            )
        } else if (
            rawUrlText.isNullOrBlank() &&
            eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) {
            emitIfAllowed(
                browserPackage = browserConfig.packageName,
                domain = null,
                status = WebVisitPayload.STATUS_URL_UNAVAILABLE,
                nowMs = nowMs,
                cutoffHour = prefs.dayCutoffHour
            )
        }
    }

    override fun onInterrupt() {
        // No-op; service remains passive.
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun findBrowserRoot(packageName: String): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() == packageName) {
            return active
        }
        return windows
            ?.asSequence()
            ?.mapNotNull { it.root }
            ?.firstOrNull { it.packageName?.toString() == packageName }
    }

    private fun findUrlBarNode(
        root: AccessibilityNodeInfo,
        config: BrowserConfig
    ): AccessibilityNodeInfo? {
        for (viewId in config.urlBarViewIds) {
            val matches = root.findAccessibilityNodeInfosByViewId(viewId)
            val node = matches?.firstOrNull()
            if (node != null) return node
        }
        // Bounded-depth fallback for browser toolbar EditText nodes (never password fields).
        return findToolbarEditText(root, depth = 0)
    }

    private fun findToolbarEditText(
        node: AccessibilityNodeInfo,
        depth: Int
    ): AccessibilityNodeInfo? {
        if (depth > MAX_FALLBACK_DEPTH || node.isPassword) return null
        val className = node.className?.toString().orEmpty()
        if (className == "android.widget.EditText") {
            val candidate = node.text?.toString()
            if (!candidate.isNullOrBlank() && WebUrlParser.extractDomain(candidate) != null) {
                return node
            }
        }
        val childCount = node.childCount.coerceAtMost(MAX_FALLBACK_CHILDREN)
        for (i in 0 until childCount) {
            val child = node.getChild(i) ?: continue
            val found = findToolbarEditText(child, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun isEventIncognito(
        event: AccessibilityEvent,
        config: BrowserConfig
    ): Boolean {
        if (WebUrlParser.isIncognitoText(event.contentDescription?.toString(), config.incognitoHints)) {
            return true
        }
        val eventTexts = event.text ?: return false
        for (item in eventTexts) {
            if (WebUrlParser.isIncognitoText(item?.toString(), config.incognitoHints)) {
                return true
            }
        }
        return false
    }

    private fun hasIncognitoIndicator(
        root: AccessibilityNodeInfo,
        config: BrowserConfig
    ): Boolean {
        for (indicatorId in config.incognitoIndicatorViewIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(indicatorId)
            if (!nodes.isNullOrEmpty()) {
                return true
            }
        }
        return false
    }

    private fun emitIfAllowed(
        browserPackage: String,
        domain: String?,
        status: String,
        nowMs: Long,
        cutoffHour: Int
    ) {
        if (!debouncer.shouldEmit(browserPackage, domain, status, nowMs)) return

        serviceScope.launch {
            try {
                val tzOffsetMin = ZoneId.systemDefault().rules
                    .getOffset(Instant.ofEpochMilli(nowMs))
                    .totalSeconds / 60
                val localDate = DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, cutoffHour)

                val payload = WebVisitPayload(
                    browserPackage = browserPackage,
                    domain = domain,
                    status = status
                )
                val envelope = EventEnvelope(
                    id = UUID.randomUUID().toString(),
                    tsUtc = nowMs,
                    tzOffsetMin = tzOffsetMin,
                    localDate = localDate,
                    stream = EventStreams.WEB,
                    type = TYPE_WEB_VISIT,
                    payload = json.encodeToJsonElement(payload),
                    source = SOURCE_ACCESSIBILITY,
                    schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                    appVersion = BuildConfig.VERSION_NAME
                )

                eventDao.insertAll(listOf(envelope.toEntity(json)))

                val prevRebuild = lastRollupRebuildMs.get()
                if (nowMs - prevRebuild >= ROLLUP_REBUILD_THROTTLE_MS &&
                    lastRollupRebuildMs.compareAndSet(prevRebuild, nowMs)
                ) {
                    dailyRollupRepository.rebuildDay(localDate, regenerateMirror = false)
                    dayMirrorRegenerator.regenerateDay(localDate)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Fail silently; never crash the accessibility service or log personal data.
            }
        }
    }

    companion object {
        const val TYPE_WEB_VISIT = "WEB_VISIT"
        const val SOURCE_ACCESSIBILITY = "accessibility_url_reader"
        private const val ROLLUP_REBUILD_THROTTLE_MS = 30_000L
        private const val MAX_FALLBACK_DEPTH = 6
        private const val MAX_FALLBACK_CHILDREN = 12
    }
}
