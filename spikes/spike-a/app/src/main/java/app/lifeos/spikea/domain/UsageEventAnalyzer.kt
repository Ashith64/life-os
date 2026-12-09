package app.lifeos.spikea.domain

import kotlin.math.abs

class UsageEventAnalyzer {

    fun analyze(
        events: List<RawUsageEvent>,
        dayStartMs: Long,
        dayEndMs: Long,
        appLabels: Map<String, String> = emptyMap()
    ): DayUsageReport {
        val initialCounts = UsageEventType.entries.associateWith { 0 }.toMutableMap()
        if (dayEndMs <= dayStartMs) {
            return DayUsageReport(
                dayStartMs = dayStartMs,
                dayEndMs = dayEndMs,
                totalScreenOnMs = 0L,
                totalAppForegroundMs = 0L,
                unlockCount = 0,
                eventCounts = initialCounts,
                perAppForeground = emptyList(),
                timeline = emptyList()
            )
        }

        val sortedEvents = events.sortedBy { it.timestampMs }

        var isShutdown = false
        var screenOnStartMs: Long? = null
        var activeAppPackage: String? = null
        var activeAppStartMs: Long? = null
        val activeAppClasses = mutableSetOf<String>()

        var totalScreenOnMs = 0L
        var totalAppForegroundMs = 0L
        var unlockCount = 0
        val perAppDurations = mutableMapOf<String, Long>()
        val timeline = mutableListOf<AnnotatedUsageEvent>()

        fun closeScreenSession(endMs: Long): Boolean {
            val start = screenOnStartMs ?: return false
            val duration = clampedDuration(start, endMs, dayStartMs, dayEndMs)
            totalScreenOnMs += duration
            screenOnStartMs = null
            return true
        }

        fun closeAppSession(endMs: Long): String? {
            val pkg = activeAppPackage ?: return null
            val start = activeAppStartMs ?: return null
            val duration = clampedDuration(start, endMs, dayStartMs, dayEndMs)
            if (duration > 0L) {
                totalAppForegroundMs += duration
                perAppDurations[pkg] = (perAppDurations[pkg] ?: 0L) + duration
            }
            activeAppPackage = null
            activeAppStartMs = null
            activeAppClasses.clear()
            return pkg
        }

        sortedEvents.forEachIndexed { index, event ->
            if (event.timestampMs > dayEndMs) {
                return@forEachIndexed
            }

            val inSelectedDay = event.timestampMs >= dayStartMs
            if (inSelectedDay) {
                initialCounts[event.type] = (initialCounts[event.type] ?: 0) + 1
            }

            var isForceClosed = false
            val forceClosedPackages = mutableListOf<String>()
            var isIgnoredBetweenShutdownAndStartup = false

            when (event.type) {
                UsageEventType.SCREEN_INTERACTIVE -> {
                    if (isShutdown) {
                        isIgnoredBetweenShutdownAndStartup = true
                    } else if (screenOnStartMs == null) {
                        screenOnStartMs = event.timestampMs
                    }
                }

                UsageEventType.SCREEN_NON_INTERACTIVE -> {
                    closeScreenSession(event.timestampMs)
                    val closedPkg = closeAppSession(event.timestampMs)
                    if (closedPkg != null) {
                        isForceClosed = true
                        forceClosedPackages.add(closedPkg)
                    }
                }

                UsageEventType.KEYGUARD_SHOWN -> {
                    // Tracked in event counts and timeline; does not close screen or app by itself.
                }

                UsageEventType.KEYGUARD_HIDDEN -> {
                    if (inSelectedDay && !isShutdown) {
                        unlockCount += 1
                    }
                }

                UsageEventType.ACTIVITY_RESUMED -> {
                    if (isShutdown) {
                        isIgnoredBetweenShutdownAndStartup = true
                    } else {
                        val pkg = event.packageName
                        if (activeAppPackage == null) {
                            activeAppPackage = pkg
                            activeAppStartMs = event.timestampMs
                            activeAppClasses.clear()
                            event.className?.let { activeAppClasses.add(it) }
                        } else if (activeAppPackage == pkg) {
                            event.className?.let { activeAppClasses.add(it) }
                        } else {
                            // Another package resumed before the previous one paused.
                            closeAppSession(event.timestampMs)
                            activeAppPackage = pkg
                            activeAppStartMs = event.timestampMs
                            activeAppClasses.clear()
                            event.className?.let { activeAppClasses.add(it) }
                        }
                    }
                }

                UsageEventType.ACTIVITY_PAUSED,
                UsageEventType.ACTIVITY_STOPPED -> {
                    if (activeAppPackage == event.packageName) {
                        val cls = event.className
                        if (cls == null || activeAppClasses.isEmpty()) {
                            closeAppSession(event.timestampMs)
                        } else {
                            activeAppClasses.remove(cls)
                            if (activeAppClasses.isEmpty()) {
                                closeAppSession(event.timestampMs)
                            }
                        }
                    }
                }

                UsageEventType.DEVICE_SHUTDOWN -> {
                    isShutdown = true
                    val closedScreen = closeScreenSession(event.timestampMs)
                    val closedPkg = closeAppSession(event.timestampMs)
                    if (closedScreen || closedPkg != null) {
                        isForceClosed = true
                        if (closedPkg != null) {
                            forceClosedPackages.add(closedPkg)
                        }
                    }
                }

                UsageEventType.DEVICE_STARTUP -> {
                    isShutdown = false
                    screenOnStartMs = null
                    activeAppPackage = null
                    activeAppStartMs = null
                    activeAppClasses.clear()
                }
            }

            if (inSelectedDay) {
                timeline.add(
                    AnnotatedUsageEvent(
                        id = "${index}_${event.timestampMs}_${event.type.name}_${event.packageName}",
                        event = event,
                        isForceClosed = isForceClosed,
                        forceClosedPackages = forceClosedPackages,
                        isIgnoredBetweenShutdownAndStartup = isIgnoredBetweenShutdownAndStartup
                    )
                )
            }
        }

        // Clamp any sessions still open at dayEndMs (not marked force-closed).
        if (!isShutdown) {
            closeScreenSession(dayEndMs)
            closeAppSession(dayEndMs)
        }

        val sortedApps = perAppDurations.entries
            .filter { it.value > 0L }
            .sortedWith(
                compareByDescending<Map.Entry<String, Long>> { it.value }
                    .thenBy { it.key }
            )
            .map { (pkg, duration) ->
                AppForegroundTotal(
                    packageName = pkg,
                    appLabel = appLabels[pkg] ?: pkg,
                    durationMs = duration
                )
            }

        return DayUsageReport(
            dayStartMs = dayStartMs,
            dayEndMs = dayEndMs,
            totalScreenOnMs = totalScreenOnMs,
            totalAppForegroundMs = totalAppForegroundMs,
            unlockCount = unlockCount,
            eventCounts = initialCounts.toMap(),
            perAppForeground = sortedApps,
            timeline = timeline
        )
    }

    fun compareWithDigitalWellbeing(
        digitalWellbeingMinutes: Double?,
        screenOnMs: Long,
        appForegroundMs: Long
    ): DigitalWellbeingComparison? {
        if (digitalWellbeingMinutes == null ||
            digitalWellbeingMinutes.isNaN() ||
            digitalWellbeingMinutes.isInfinite() ||
            digitalWellbeingMinutes < 0.0
        ) {
            return null
        }

        val screenOnMinutes = screenOnMs.coerceAtLeast(0L) / MILLIS_PER_MINUTE
        val appForegroundMinutes = appForegroundMs.coerceAtLeast(0L) / MILLIS_PER_MINUTE

        val screenOnDelta = buildMetricDelta(screenOnMinutes, digitalWellbeingMinutes)
        val appForegroundDelta = buildMetricDelta(appForegroundMinutes, digitalWellbeingMinutes)

        val absScreenDiff = abs(screenOnDelta.diffMinutes)
        val absAppDiff = abs(appForegroundDelta.diffMinutes)

        val closerMetric = when {
            abs(absScreenDiff - absAppDiff) < EPSILON -> CloserMetric.EQUAL
            absScreenDiff < absAppDiff -> CloserMetric.SCREEN_ON
            else -> CloserMetric.APP_FOREGROUND
        }

        return DigitalWellbeingComparison(
            digitalWellbeingMinutes = digitalWellbeingMinutes,
            screenOnDelta = screenOnDelta,
            appForegroundDelta = appForegroundDelta,
            closerMetric = closerMetric
        )
    }

    private fun buildMetricDelta(measuredMinutes: Double, referenceMinutes: Double): MetricDelta {
        val diffMinutes = measuredMinutes - referenceMinutes
        val diffPercent = when {
            referenceMinutes == 0.0 && measuredMinutes == 0.0 -> 0.0
            referenceMinutes == 0.0 -> null
            else -> (diffMinutes / referenceMinutes) * 100.0
        }
        return MetricDelta(
            measuredMinutes = measuredMinutes,
            diffMinutes = diffMinutes,
            diffPercent = diffPercent
        )
    }

    private fun clampedDuration(
        startMs: Long,
        endMs: Long,
        dayStartMs: Long,
        dayEndMs: Long
    ): Long {
        val effectiveStart = maxOf(startMs, dayStartMs)
        val effectiveEnd = minOf(endMs, dayEndMs)
        return (effectiveEnd - effectiveStart).coerceAtLeast(0L)
    }

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000.0
        const val EPSILON = 1e-6
    }
}
