package app.lifeos.ui.theme

import androidx.compose.ui.graphics.Color

// Legacy seed retained for compatibility
val IndigoSeed = Color(0xFF3F51B5)

// Obsidian Cyan & Midnight Executive base tokens (Stitch Design System)
val OledBlack = Color(0xFF000000)
val OledSurface = Color(0xFF0B0D12)
val OledSurfaceElevated = Color(0xFF111520)
val OledSurfacePressed = Color(0xFF181E2C)
val OledTrack = Color(0xFF161B28)
val OledBorder = Color(0xFF1D2332)
val OledDivider = Color(0xFF171C28)
val OledOutline = Color(0xFF2D3648)
val OledTextPrimary = Color(0xFFF4F6FA)
val OledTextMuted = Color(0xFF8B95A8)

// Executive semantic accents (Cyan + Midnight Indigo, Amber, Mint Emerald, Champagne Gold)
val AccentBrand = Color(0xFF38BDF8)
val AccentBrandEnd = Color(0xFF0EA5E9)
val AccentBrandOnPrimary = Color(0xFF001E2E)
val AccentBrandContainer = Color(0xFF0D2130)
val AccentBrandOnContainer = Color(0xFFC4EAFF)

val AccentSleep = Color(0xFF6366F1)
val AccentSleepEnd = Color(0xFF38BDF8)
val AccentSleepContainer = Color(0xFF0E1828)

val AccentScreen = Color(0xFFF59E0B)
val AccentScreenEnd = Color(0xFFFBBF24)
val AccentScreenContainer = Color(0xFF241B0D)

val AccentHealth = Color(0xFF10B981)
val AccentHealthEnd = Color(0xFF34D399)
val AccentHealthContainer = Color(0xFF0B221A)

val AccentJournal = Color(0xFF38BDF8)
val AccentJournalContainer = Color(0xFF0D2130)

object LifeOsColors {
    val Canvas = OledBlack
    val SurfaceCard = OledSurface
    val SurfaceElevated = OledSurfaceElevated
    val TrackSurface = OledTrack
    val HairlineBorder = OledBorder
    val Divider = OledDivider
    val TextPrimary = OledTextPrimary
    val TextSecondary = OledTextMuted

    val Cyan = Color(0xFF38BDF8)
    val Teal = Color(0xFF0EA5E9)
    val Indigo = Color(0xFF6366F1)
    val Amber = AccentScreen
    val AmberLight = AccentScreenEnd
    val Emerald = AccentHealth
    val EmeraldLight = AccentHealthEnd
    val Gold = Color(0xFFFACC15)
    val Coral = Color(0xFFFB7185)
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
