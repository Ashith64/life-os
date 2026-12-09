package app.lifeos.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.ui.graphics.vector.ImageVector

enum class TopLevelTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    TODAY("today", "Today", Icons.Rounded.Home),
    SLEEP("sleep", "Sleep", Icons.Rounded.Bedtime),
    SCREEN("screen", "Screen", Icons.Rounded.PhoneAndroid),
    JOURNAL("journal", "Journal", Icons.Rounded.Book),
    MORE("more", "More", Icons.Rounded.MoreHoriz)
}

object NestedRoutes {
    const val SETUP_HEALTH = "setup_health"
    const val DIAGNOSTICS = "diagnostics"
    const val TASK_TEMPLATES = "task_templates"
    const val JOURNAL_QUESTIONS = "journal_questions"
    const val USAGE_DEBUG = "usage_debug"
    const val DRIVE_BACKUP = "drive_backup"
    const val WEEKLY_TRENDS = "weekly_trends"
    const val DATA_EXPORT = "data_export"
    const val WEBSITES = "websites"
    const val ENCRYPTION = "encryption"
}
