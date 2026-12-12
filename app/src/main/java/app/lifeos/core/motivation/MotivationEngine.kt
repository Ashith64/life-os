package app.lifeos.core.motivation

import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

data class MotivationTagOption(
    val id: String,
    val label: String,
    val tagline: String
)

object MotivationEngine {

    val AVAILABLE_TAGS: List<MotivationTagOption> = listOf(
        MotivationTagOption(
            id = "deep_focus",
            label = "Deep Focus",
            tagline = "Protect attention and ship high-leverage work"
        ),
        MotivationTagOption(
            id = "discipline",
            label = "Discipline",
            tagline = "Keep promises to yourself every single day"
        ),
        MotivationTagOption(
            id = "sleep_recovery",
            label = "Sleep & Recovery",
            tagline = "Guard energy, circadian rhythm, and deep rest"
        ),
        MotivationTagOption(
            id = "mindful_screen",
            label = "Mindful Screen",
            tagline = "Use tools deliberately instead of scrolling"
        ),
        MotivationTagOption(
            id = "vitality",
            label = "Daily Movement",
            tagline = "Build momentum through steps, strength, and stamina"
        ),
        MotivationTagOption(
            id = "calm_clarity",
            label = "Calm Clarity",
            tagline = "Reflect honestly and act without noise"
        )
    )

    private val SLOGANS_BY_TAG: Map<String, List<String>> = mapOf(
        "deep_focus" to listOf(
            "Guard the quiet hours where real work happens.",
            "One finished priority beats ten half-started tabs.",
            "Depth is built when distraction gets zero airtime."
        ),
        "discipline" to listOf(
            "Small daily promises compound into undeniable momentum.",
            "Show up on the ordinary days; the results handle themselves.",
            "Structure sets you free when motivation dips."
        ),
        "sleep_recovery" to listOf(
            "Tomorrow's focus starts with tonight's recovery.",
            "Rest is not a pause in output—it is the engine behind it.",
            "Honor your sleep window and your clarity follows."
        ),
        "mindful_screen" to listOf(
            "Pick up your phone with intent, put it down with peace.",
            "Your attention is finite; spend it where it builds your life.",
            "Fewer mindless checks, more presence in the room."
        ),
        "vitality" to listOf(
            "Move the body, sharpen the mind.",
            "Every step today invests in energy you will feel tonight.",
            "Steady motion beats occasional intensity."
        ),
        "calm_clarity" to listOf(
            "Quiet the noise, see what actually matters today.",
            "Self-awareness turns raw days into intentional direction.",
            "Breathe, measure honestly, move deliberately."
        )
    )

    private val DEFAULT_SLOGANS: List<String> = listOf(
        "Measure honestly, move deliberately.",
        "Quiet signal over daily noise.",
        "Own your hours, protect your rest, stack your wins."
    )

    fun greetingForHour(hour: Int, userName: String): String {
        val prefix = when (hour.coerceIn(0, 23)) {
            in 4..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Late focus"
        }
        val cleaned = userName.trim()
        return if (cleaned.isEmpty()) prefix else "$prefix, $cleaned"
    }

    fun greetingNow(userName: String, now: LocalTime = LocalTime.now()): String =
        greetingForHour(now.hour, userName)

    fun sloganForDay(
        tags: Set<String>,
        localDate: LocalDate = LocalDate.now()
    ): String {
        val pool = tags
            .sorted()
            .flatMap { SLOGANS_BY_TAG[it].orEmpty() }
            .ifEmpty { DEFAULT_SLOGANS }
        val index = abs((localDate.toEpochDay().toInt() + tags.size * 7)) % pool.size
        return pool[index]
    }

    fun hubMotto(
        tags: Set<String>,
        hour: Int = LocalTime.now().hour
    ): String {
        val cleanTag = tags.sorted().firstOrNull()?.let { id ->
            AVAILABLE_TAGS.firstOrNull { it.id == id }?.label
        }
        return when {
            cleanTag != null && hour in 4..11 -> "Morning Intention • $cleanTag"
            cleanTag != null && hour in 12..16 -> "Afternoon Cadence • $cleanTag"
            cleanTag != null && hour in 17..21 -> "Evening Reflection • $cleanTag"
            cleanTag != null -> "Quiet Focus • $cleanTag"
            else -> "Intentional Daily System"
        }
    }

    data class DashboardMotivationContext(
        val userName: String = "",
        val tags: Set<String> = emptySet(),
        val hour: Int = LocalTime.now().hour,
        val localDate: LocalDate = LocalDate.now(),
        val sleepHours: Float? = null,
        val sleepLabel: String = "",
        val tasksDone: Int = 0,
        val tasksTotal: Int = 0,
        val stepCount: Int = 0,
        val screenHours: Float = 0f,
        val screenLabel: String = "",
        val mood: Int? = null,
        val energy: Int? = null,
        val stress: Int? = null
    )

    fun personalizedDashboardQuote(ctx: DashboardMotivationContext): String {
        val firstName = ctx.userName.trim().substringBefore(' ')
        val who = firstName.takeIf { it.isNotEmpty() }
        val addr = who?.let { "$it, " }.orEmpty()
        val h = ctx.hour.coerceIn(0, 23)

        // 1. Live emotional & physiological check-in awareness
        if (ctx.stress != null && ctx.stress >= 4) {
            return if (h >= 19) {
                "${addr}heavy stress logged today — step away from screens early and let tonight restore your baseline."
            } else {
                "${addr}stress is elevated right now — slow down, pick one essential block, and mute everything else."
            }
        }
        if (ctx.energy != null && ctx.energy <= 2) {
            return if (ctx.stepCount < 2_500 && h in 7..18) {
                "${addr}energy feels low — take a brief 10-minute walk before pushing through deep work."
            } else {
                "${addr}keep scope light today; consistency at 60% effort beats burning out at 100%."
            }
        }
        if (ctx.mood != null && ctx.mood >= 4 && ctx.energy != null && ctx.energy >= 4 && h in 5..16) {
            return "${addr}energy and mood are both peaking — protect this window for your highest-leverage work."
        }

        // 2. Sleep recovery context
        val sleepHrs = ctx.sleepHours
        if (sleepHrs != null && sleepHrs in 0.5f..5.8f) {
            return "${addr}running on ${ctx.sleepLabel} sleep — stick to core priorities and guard an earlier bedtime tonight."
        }
        if (sleepHrs != null && sleepHrs >= 7.5f && h in 4..11) {
            return "${addr}well-rested on ${ctx.sleepLabel} sleep — launch into your hardest task before midday noise hits."
        }

        // 3. Task completion & screen mindfulness awareness
        if (ctx.tasksTotal > 0 && ctx.tasksDone >= ctx.tasksTotal) {
            return if (h >= 18) {
                "${addr}all ${ctx.tasksTotal} focus tasks done — close the day cleanly and enjoy uninterrupted rest."
            } else {
                "${addr}all ${ctx.tasksTotal} planned tasks cleared — guard the momentum without filling space with busywork."
            }
        }
        if (ctx.screenHours >= 4.5f && h >= 13 && ctx.screenLabel.isNotBlank()) {
            return "${addr}screen time reached ${ctx.screenLabel} — trade your next reflex check for 25 minutes offline."
        }
        if (ctx.stepCount >= 8_000) {
            return "${addr}${ctx.stepCount} steps logged today — strong physical rhythm feeding clear focus."
        }

        // 4. Time-of-day + remaining tasks + personal focus tags
        val remaining = (ctx.tasksTotal - ctx.tasksDone).coerceAtLeast(0)
        return when {
            h in 4..10 && remaining > 0 ->
                "${addr}$remaining focus ${if (remaining == 1) "task" else "tasks"} queued this morning — start with the one that moves the needle most."
            h in 11..16 && remaining > 0 ->
                "${addr}$remaining ${if (remaining == 1) "task" else "tasks"} open — protect one quiet 45-minute sprint this afternoon."
            h in 17..20 && remaining > 0 ->
                "${addr}$remaining ${if (remaining == 1) "task" else "tasks"} left — finish what matters now so your evening stays light."
            h >= 21 || h < 4 ->
                "${addr}late hours — wind down inputs, jot one honest line in Journal, and anchor tomorrow's rest."
            else -> sloganForDay(ctx.tags, ctx.localDate)
        }
    }
}
