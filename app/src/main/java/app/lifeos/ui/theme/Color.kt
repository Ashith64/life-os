package app.lifeos.ui.theme

import androidx.compose.ui.graphics.Color

// Legacy seed retained for compatibility
val IndigoSeed = Color(0xFF3F51B5)

// Obsidian OLED Calm Executive base tokens
val OledBlack = Color(0xFF000000)
val OledSurface = Color(0xFF0A0C10)
val OledSurfaceElevated = Color(0xFF11151E)
val OledSurfacePressed = Color(0xFF171D29)
val OledTrack = Color(0xFF151923)
val OledBorder = Color(0xFF191E29)
val OledDivider = Color(0xFF161B25)
val OledOutline = Color(0xFF283244)
val OledTextPrimary = Color(0xFFF3F4F6)
val OledTextMuted = Color(0xFF8B94A7)

// Disciplined Pure-OLED accents (Calm Blue / Mint Green / Warm Amber)
val AccentBrand = Color(0xFF38BDF8)
val AccentBrandEnd = Color(0xFF3B82F6)
val AccentBrandOnPrimary = Color(0xFF00141F)
val AccentBrandContainer = Color(0xFF091B26)
val AccentBrandOnContainer = Color(0xFFBAE6FD)

val AccentSleep = Color(0xFF3B82F6)
val AccentSleepEnd = Color(0xFF38BDF8)
val AccentSleepContainer = Color(0xFF0A1728)

val AccentScreen = Color(0xFFF59E0B)
val AccentScreenEnd = Color(0xFFFBBF24)
val AccentScreenContainer = Color(0xFF221606)

val AccentHealth = Color(0xFF10B981)
val AccentHealthEnd = Color(0xFF34D399)
val AccentHealthContainer = Color(0xFF081E16)

val AccentJournal = Color(0xFF38BDF8)
val AccentJournalContainer = Color(0xFF091B26)

object LifeOsColors {
    val Canvas = OledBlack
    val SurfaceCard = OledSurface
    val SurfaceElevated = OledSurfaceElevated
    val TrackSurface = OledTrack
    val HairlineBorder = OledBorder
    val Divider = OledDivider
    val TextPrimary = OledTextPrimary
    val TextSecondary = OledTextMuted

    val Cyan = Color(0xFF38BDF8)      // Signature Sky Blue: primary actions, Sleep & Focus
    val Teal = Color(0xFF0284C7)      // Deep Blue accent
    val Indigo = Color(0xFF3B82F6)    // Electric Blue: gradients & Sleep arc
    val Amber = AccentScreen          // Warm Amber: Attention / Screen Time
    val AmberLight = AccentScreenEnd
    val Emerald = AccentHealth        // Mint Green: Completed Tasks & Movement
    val EmeraldLight = AccentHealthEnd
    val Gold = Color(0xFFFACC15)      // Warm Gold: Highlights
    val Coral = Color(0xFFFB7185)     // Rose: Stress & Overdue alerts
}

// Semantic status tokens
val SemanticSuccess = AccentHealth
val SemanticSuccessContainer = AccentHealthContainer
val SemanticError = Color(0xFFFB7185)
val SemanticErrorContainer = Color(0xFF241116)
val SemanticErrorBorder = Color(0xFF4D1F28)

// Light palette (when Light theme is explicitly selected)
val LightPrimary = Color(0xFF4F5FE8)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFE4E7FF)
val LightOnPrimaryContainer = Color(0xFF10196B)

val LightSecondary = Color(0xFF565A70)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFECEEF8)
val LightOnSecondaryContainer = Color(0xFF161827)

val LightTertiary = Color(0xFF8B5CF6)
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFF3E8FF)
val LightOnTertiaryContainer = Color(0xFF2E1065)

val LightError = Color(0xFFE11D48)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFFE4E6)
val LightOnErrorContainer = Color(0xFF881337)

val LightBackground = Color(0xFFFAFAFC)
val LightOnBackground = Color(0xFF16161D)
val LightSurface = Color(0xFFFAFAFC)
val LightOnSurface = Color(0xFF16161D)
val LightSurfaceVariant = Color(0xFFE6E6EE)
val LightOnSurfaceVariant = Color(0xFF6B6B7A)
val LightOutline = Color(0xFFA1A1B0)
val LightOutlineVariant = Color(0xFFE2E2EA)

val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF4F4F8)
val LightSurfaceContainer = Color(0xFFFFFFFF)
val LightSurfaceContainerHigh = Color(0xFFF0F0F6)
val LightSurfaceContainerHighest = Color(0xFFE6E6EE)

// Dark palette mapped to Minimalist Vivid OLED
val DarkPrimary = AccentBrand
val DarkOnPrimary = AccentBrandOnPrimary
val DarkPrimaryContainer = AccentBrandContainer
val DarkOnPrimaryContainer = AccentBrandOnContainer

val DarkSecondary = AccentSleep
val DarkOnSecondary = AccentBrandOnPrimary
val DarkSecondaryContainer = AccentSleepContainer
val DarkOnSecondaryContainer = OledTextPrimary

val DarkTertiary = AccentJournal
val DarkOnTertiary = AccentBrandOnPrimary
val DarkTertiaryContainer = AccentJournalContainer
val DarkOnTertiaryContainer = OledTextPrimary

val DarkError = SemanticError
val DarkOnError = OledBlack
val DarkErrorContainer = SemanticErrorContainer
val DarkOnErrorContainer = SemanticError

val DarkBackground = OledBlack
val DarkOnBackground = OledTextPrimary
val DarkSurface = OledBlack
val DarkOnSurface = OledTextPrimary
val DarkSurfaceVariant = OledSurfaceElevated
val DarkOnSurfaceVariant = OledTextMuted
val DarkOutline = OledOutline
val DarkOutlineVariant = OledBorder

val DarkSurfaceContainerLowest = OledBlack
val DarkSurfaceContainerLow = OledSurface
val DarkSurfaceContainer = OledSurface
val DarkSurfaceContainerHigh = OledSurfaceElevated
val DarkSurfaceContainerHighest = OledSurfacePressed

// Pure black AMOLED token retained for compatibility
val AmoledBlack = OledBlack

// Shimmer placeholder tokens
val ShimmerBase = Color(0xFF15151C)
val ShimmerHighlight = Color(0xFF242430)
