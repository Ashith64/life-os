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
}
