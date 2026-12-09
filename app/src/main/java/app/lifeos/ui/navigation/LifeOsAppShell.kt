package app.lifeos.ui.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.lifeos.core.model.EventStreams
import app.lifeos.core.prefs.ThemeMode
import app.lifeos.core.prefs.UserPreferences
import app.lifeos.security.BiometricCapability
import androidx.compose.material.icons.rounded.EnhancedEncryption
import app.lifeos.ui.export.DataExportScreen
import app.lifeos.ui.export.DataExportViewModel
import app.lifeos.ui.security.EncryptionScreen
import app.lifeos.ui.security.EncryptionViewModel
import app.lifeos.ui.journal.JournalQuestionsScreen
import app.lifeos.ui.journal.JournalQuestionsViewModel
import app.lifeos.ui.journal.JournalScreen
import app.lifeos.ui.journal.JournalViewModel
import app.lifeos.ui.screen.ScreenTimeScreen
import app.lifeos.ui.screen.ScreenTimeViewModel
import app.lifeos.ui.settings.DiagnosticsScreen
import app.lifeos.ui.settings.DiagnosticsViewModel
import app.lifeos.ui.settings.SetupHealthScreen
import app.lifeos.ui.settings.UsageDebugScreen
import app.lifeos.ui.settings.UsageDebugViewModel
import app.lifeos.ui.sleep.SleepScreen
import app.lifeos.ui.sleep.SleepViewModel
import app.lifeos.ui.sync.DriveBackupScreen
import app.lifeos.ui.sync.DriveBackupViewModel
import app.lifeos.ui.tasks.TaskTemplatesScreen
import app.lifeos.ui.tasks.TaskTemplatesViewModel
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes
import app.lifeos.ui.today.TodayScreen
import app.lifeos.ui.today.TodayViewModel
import app.lifeos.ui.trends.WeeklyTrendsScreen
import app.lifeos.ui.trends.WeeklyTrendsViewModel
import app.lifeos.ui.websites.WebsitesScreen
import app.lifeos.ui.websites.WebsitesViewModel

private data class TimePreset(
    val hour: Int,
    val minute: Int,
    val label: String
)

@Composable
fun LifeOsAppShell(
    userPreferences: UserPreferences,
    biometricCapability: BiometricCapability,
    onSelectDayCutoffHour: (Int) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleAmoledDark: (Boolean) -> Unit,
    onSelectSleepMorningTime: (Int, Int) -> Unit,
    onSelectSleepMiddayTime: (Int, Int) -> Unit,
    onToggleStream: (String, Boolean) -> Unit = { _, _ -> },
    pendingEditSleepDate: String?,
    onConsumeEditSleepDate: () -> Unit,
    pendingOpenDriveBackup: Boolean = false,
    onConsumeOpenDriveBackup: () -> Unit = {},
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isTopLevel = TopLevelTab.entries.any { tab ->
        currentDestination?.hierarchy?.any { it.route == tab.route } == true
    }

    LaunchedEffect(pendingEditSleepDate) {
        if (!pendingEditSleepDate.isNullOrBlank()) {
            navController.navigate(TopLevelTab.SLEEP.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    LaunchedEffect(pendingOpenDriveBackup) {
        if (pendingOpenDriveBackup) {
            navController.navigate(NestedRoutes.DRIVE_BACKUP) {
                launchSingleTop = true
            }
            onConsumeOpenDriveBackup()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        bottomBar = {
            if (isTopLevel) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.defaultMinSize(minHeight = LifeOsDimens.BottomNavHeight)
                ) {
                    TopLevelTab.entries.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route == tab.route
                        } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelTab.TODAY.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(TopLevelTab.TODAY.route) {
                val todayViewModel: TodayViewModel = hiltViewModel()
                val todayState by todayViewModel.uiState.collectAsStateWithLifecycle()
                TodayScreen(
                    uiState = todayState,
                    onToggleTask = todayViewModel::toggleTask,
                    onAddExtraTask = todayViewModel::addExtraTask,
                    onDeleteExtraTask = todayViewModel::deleteExtraTask,
                    onSelectMood = todayViewModel::selectMood,
                    onSelectEnergy = todayViewModel::selectEnergy,
                    onSelectStress = todayViewModel::selectStress,
                    onToggleTag = todayViewModel::toggleTag,
                    onSubmitCheckIn = todayViewModel::submitCheckIn,
                    onOpenWeeklyTrends = { navController.navigate(NestedRoutes.WEEKLY_TRENDS) },
                    onOpenDriveBackup = { navController.navigate(NestedRoutes.DRIVE_BACKUP) },
                    onOpenWebsites = { navController.navigate(NestedRoutes.WEBSITES) }
                )
            }
            composable(TopLevelTab.SLEEP.route) {
                val sleepViewModel: SleepViewModel = hiltViewModel()
                val sleepState by sleepViewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(pendingEditSleepDate) {
                    if (!pendingEditSleepDate.isNullOrBlank()) {
                        sleepViewModel.openEditorForDate(pendingEditSleepDate)
                        onConsumeEditSleepDate()
                    }
                }

                SleepScreen(
                    uiState = sleepState,
                    onSelectDate = sleepViewModel::selectDate,
                    onRefreshToday = sleepViewModel::refreshTodaySleep,
                    onConfirmNight = sleepViewModel::confirmNight,
                    onOpenEditor = sleepViewModel::openEditor,
                    onOpenEditorForDate = sleepViewModel::openEditorForDate,
                    onDismissEditor = sleepViewModel::dismissEditor,
                    onSaveEdit = sleepViewModel::saveEdit
                )
            }
            composable(TopLevelTab.SCREEN.route) {
                val screenViewModel: ScreenTimeViewModel = hiltViewModel()
                val screenState by screenViewModel.uiState.collectAsStateWithLifecycle()
                ScreenTimeScreen(
                    uiState = screenState,
                    onSelectDate = screenViewModel::selectDate,
                    onRefreshNow = screenViewModel::refreshNow,
                    onResumeCheck = screenViewModel::onResumeCheck,
                    onOpenSetupHealth = { navController.navigate(NestedRoutes.SETUP_HEALTH) },
                    onOpenWebsites = { navController.navigate(NestedRoutes.WEBSITES) }
                )
            }
            composable(TopLevelTab.JOURNAL.route) {
                val journalViewModel: JournalViewModel = hiltViewModel()
                val journalState by journalViewModel.uiState.collectAsStateWithLifecycle()
                JournalScreen(
                    uiState = journalState,
                    onPreviousDay = journalViewModel::selectPreviousDay,
                    onNextDay = journalViewModel::selectNextDay,
                    onSelectToday = journalViewModel::selectToday,
                    onAnswerChanged = journalViewModel::onAnswerChanged,
                    onFreeTextChanged = journalViewModel::onFreeTextChanged,
                    onSelectMood = journalViewModel::onSelectMood,
                    onSave = journalViewModel::saveEntry,
                    onMediaPicked = journalViewModel::onMediaPicked,
                    onFilePicked = journalViewModel::onFilePicked,
                    onOpenAttachment = journalViewModel::openAttachment,
                    onDeleteAttachment = journalViewModel::deleteAttachment
                )
            }
            composable(TopLevelTab.MORE.route) {
                MoreTabScreen(
                    preferences = userPreferences,
                    onSelectDayCutoffHour = onSelectDayCutoffHour,
                    onSelectThemeMode = onSelectThemeMode,
                    onToggleAmoledDark = onToggleAmoledDark,
                    onSelectSleepMorningTime = onSelectSleepMorningTime,
                    onSelectSleepMiddayTime = onSelectSleepMiddayTime,
                    onToggleStream = onToggleStream,
                    onOpenTaskTemplates = { navController.navigate(NestedRoutes.TASK_TEMPLATES) },
                    onOpenJournalQuestions = { navController.navigate(NestedRoutes.JOURNAL_QUESTIONS) },
                    onOpenDriveBackup = { navController.navigate(NestedRoutes.DRIVE_BACKUP) },
                    onOpenDataExport = { navController.navigate(NestedRoutes.DATA_EXPORT) },
                    onOpenEncryption = { navController.navigate(NestedRoutes.ENCRYPTION) },
                    onOpenSetupHealth = { navController.navigate(NestedRoutes.SETUP_HEALTH) },
                    onOpenDiagnostics = { navController.navigate(NestedRoutes.DIAGNOSTICS) },
                    onLockNow = onLockNow
                )
            }
            composable(NestedRoutes.TASK_TEMPLATES) {
                val templatesViewModel: TaskTemplatesViewModel = hiltViewModel()
                val templatesState by templatesViewModel.uiState.collectAsStateWithLifecycle()
                TaskTemplatesScreen(
                    uiState = templatesState,
                    onCreateTemplate = templatesViewModel::createTemplate,
                    onUpdateTemplate = templatesViewModel::updateTemplate,
                    onSetArchived = templatesViewModel::setArchived,
                    onMoveTemplate = templatesViewModel::moveTemplate,
                    onToggleShowArchived = templatesViewModel::setShowArchived,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(NestedRoutes.JOURNAL_QUESTIONS) {
                val questionsViewModel: JournalQuestionsViewModel = hiltViewModel()
                val questionsState by questionsViewModel.uiState.collectAsStateWithLifecycle()
                JournalQuestionsScreen(
                    uiState = questionsState,
                    onCreateQuestion = questionsViewModel::createQuestion,
                    onUpdateQuestion = questionsViewModel::updateQuestion,
                    onSetActive = questionsViewModel::setActive,
                    onMoveQuestion = questionsViewModel::moveQuestion,
                    onToggleShowInactive = questionsViewModel::setShowInactive,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(NestedRoutes.DRIVE_BACKUP) {
                val driveViewModel: DriveBackupViewModel = hiltViewModel()
                val driveState by driveViewModel.uiState.collectAsStateWithLifecycle()
                DriveBackupScreen(
                    uiState = driveState,
                    onConnectDrive = driveViewModel::connectDrive,
                    onConnectWithAccount = driveViewModel::connectWithAccount,
                    onConsentResult = driveViewModel::onConsentResult,
                    onConsumeConsentIntent = driveViewModel::consumeConsentIntent,
                    onDisconnectDrive = driveViewModel::disconnectDrive,
                    onSyncNow = driveViewModel::syncNow,
                    onRestoreFromDrive = driveViewModel::restoreFromDrive,
                    onUnlockAndResumeRestore = driveViewModel::unlockAndResumeDriveRestore,
                    onDismissEncryptionUnlock = driveViewModel::dismissEncryptionUnlockDialog,
                    onDismissStatusMessage = driveViewModel::clearStatusMessage,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(NestedRoutes.DATA_EXPORT) {
                val exportViewModel: DataExportViewModel = hiltViewModel()
                val exportState by exportViewModel.uiState.collectAsStateWithLifecycle()
                DataExportScreen(
                    uiState = exportState,
                    onSelectFormat = exportViewModel::setFormat,
                    onToggleIncludeMedia = exportViewModel::setIncludeMedia,
                    onSetDateRange = exportViewModel::setDateRange,
                    onExportToUri = exportViewModel::exportToUri,
                    onSelectImportMode = exportViewModel::setImportMode,
                    onArchiveSelectedForImport = exportViewModel::onArchiveSelectedForImport,
                    onConfirmReplaceImport = exportViewModel::confirmReplaceImport,
                    onDismissReplaceConfirm = exportViewModel::dismissReplaceConfirm,
                    onClearMessages = exportViewModel::clearMessages,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(NestedRoutes.SETUP_HEALTH) {
                SetupHealthScreen(
                    biometricCapability = biometricCapability,
                    driveConnected = userPreferences.driveConnected,
                    onOpenDriveBackup = { navController.navigate(NestedRoutes.DRIVE_BACKUP) },
                    onOpenEncryption = { navController.navigate(NestedRoutes.ENCRYPTION) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(NestedRoutes.DIAGNOSTICS) {
                val diagnosticsViewModel: DiagnosticsViewModel = hiltViewModel()
                val diagnosticsState by diagnosticsViewModel.uiState.collectAsStateWithLifecycle()
                DiagnosticsScreen(
                    uiState = diagnosticsState,
                    onOpenUsageDebug = { navController.navigate(NestedRoutes.USAGE_DEBUG) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(NestedRoutes.USAGE_DEBUG) {
                val debugViewModel: UsageDebugViewModel = hiltViewModel()
                val debugState by debugViewModel.uiState.collectAsStateWithLifecycle()
                UsageDebugScreen(
                    uiState = debugState,
                    onRunCatchUpNow = debugViewModel::runCatchUpAndRebuildNow,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(NestedRoutes.WEEKLY_TRENDS) {
                val trendsViewModel: WeeklyTrendsViewModel = hiltViewModel()
                val trendsState by trendsViewModel.uiState.collectAsStateWithLifecycle()
                WeeklyTrendsScreen(
                    uiState = trendsState,
                    onSelectWindowDays = trendsViewModel::selectWindowDays,
                    onSelectDate = trendsViewModel::selectDate,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(NestedRoutes.WEBSITES) {
                val websitesViewModel: WebsitesViewModel = hiltViewModel()
                val websitesState by websitesViewModel.uiState.collectAsStateWithLifecycle()
                WebsitesScreen(
                    uiState = websitesState,
                    onSelectDate = websitesViewModel::selectDate,
                    onResumeCheck = websitesViewModel::onResumeCheck,
                    onOpenSetupHealth = { navController.navigate(NestedRoutes.SETUP_HEALTH) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(NestedRoutes.ENCRYPTION) {
                val encryptionViewModel: EncryptionViewModel = hiltViewModel()
                val encryptionState by encryptionViewModel.uiState.collectAsStateWithLifecycle()
                EncryptionScreen(
                    uiState = encryptionState,
                    onBeginSetupWizard = encryptionViewModel::beginSetupWizard,
                    onProceedToWordConfirmation = encryptionViewModel::proceedToWordConfirmation,
                    onCancelSetupWizard = encryptionViewModel::cancelSetupWizard,
                    onConfirmAndStartMigration = encryptionViewModel::confirmAndStartMigration,
                    onResumePendingMigration = encryptionViewModel::resumePendingMigration,
                    onStartRollback = encryptionViewModel::startRollback,
                    onSetOrUpdatePassphrase = encryptionViewModel::setOrUpdatePassphrase,
                    onClearMessages = encryptionViewModel::clearMessages,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabPlaceholderScreen(
    title: String,
    subtitle: String
) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = LifeOsDimens.ScreenHorizontalPadding,
                vertical = 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
        ) {
            item(key = "placeholder_card") {
                Surface(
                    shape = LifeOsGroupedShapes.SingleItem,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "$title — Coming in later phases",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MoreTabScreen(
    preferences: UserPreferences,
    onSelectDayCutoffHour: (Int) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleAmoledDark: (Boolean) -> Unit,
    onSelectSleepMorningTime: (Int, Int) -> Unit,
    onSelectSleepMiddayTime: (Int, Int) -> Unit,
    onToggleStream: (String, Boolean) -> Unit,
    onOpenTaskTemplates: () -> Unit,
    onOpenJournalQuestions: () -> Unit,
    onOpenDriveBackup: () -> Unit,
    onOpenDataExport: () -> Unit,
    onOpenEncryption: () -> Unit = {},
    onOpenSetupHealth: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onLockNow: () -> Unit
) {
    val cutoffPresets = listOf(0, 1, 2, 3, 4, 5, 6)
    val morningPresets = listOf(
        TimePreset(7, 0, "07:00"),
        TimePreset(8, 0, "08:00"),
        TimePreset(9, 0, "09:00")
    )
    val middayPresets = listOf(
        TimePreset(12, 0, "12:00"),
        TimePreset(12, 30, "12:30"),
        TimePreset(13, 30, "13:30")
    )

    val driveSubtitle = when {
        !preferences.lastDriveSyncError.isNullOrBlank() -> "Needs attention: ${preferences.lastDriveSyncError}"
        preferences.driveConnected -> "Connected to LifeLog folder (automatic Wi-Fi + charging backup)"
        else -> "Back up and restore your LifeLog folder on Google Drive"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = "More",
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = LifeOsDimens.ScreenHorizontalPadding,
                vertical = 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
        ) {
            item(key = "section_planning") {
                Text(
                    text = "PLANNING",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp, start = 4.dp)
                )
            }
            item(key = "tile_task_templates") {
                GroupedActionTile(
                    icon = Icons.Rounded.Checklist,
                    title = "Task Templates",
                    subtitle = "Manage recurring daily and weekday default tasks",
                    shape = LifeOsGroupedShapes.VerticalTop,
                    onClick = onOpenTaskTemplates
                )
            }
            item(key = "tile_journal_questions") {
                GroupedActionTile(
                    icon = Icons.Rounded.EditNote,
                    title = "Journal Questions",
                    subtitle = "Customize your daily reflection prompts",
                    shape = LifeOsGroupedShapes.VerticalBottom,
                    onClick = onOpenJournalQuestions
                )
            }

            item(key = "section_preferences") {
                Text(
                    text = "PREFERENCES",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 14.dp, bottom = 8.dp, start = 4.dp)
                )
            }

            item(key = "pref_day_cutoff") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalTop,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = LifeOsDimens.ListTileHorizontalPadding,
                            vertical = LifeOsDimens.ListTileVerticalPadding
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Day Cutoff Hour (${preferences.formattedCutoffHour})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Events and tasks before this hour belong to the previous logical day.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            cutoffPresets.forEach { hour ->
                                FilterChip(
                                    selected = preferences.dayCutoffHour == hour,
                                    onClick = { onSelectDayCutoffHour(hour) },
                                    label = { Text(UserPreferences.formatCutoffHour(hour)) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "pref_sleep_prompts") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = LifeOsDimens.ListTileHorizontalPadding,
                            vertical = LifeOsDimens.ListTileVerticalPadding
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Sleep Prompt (${preferences.formattedSleepMorningTime}) & Reminder (${preferences.formattedSleepMiddayTime})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            morningPresets.forEach { preset ->
                                val selected = preferences.sleepMorningHour == preset.hour &&
                                    preferences.sleepMorningMinute == preset.minute
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectSleepMorningTime(preset.hour, preset.minute) },
                                    label = { Text(preset.label) }
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            middayPresets.forEach { preset ->
                                val selected = preferences.sleepMiddayHour == preset.hour &&
                                    preferences.sleepMiddayMinute == preset.minute
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectSleepMiddayTime(preset.hour, preset.minute) },
                                    label = { Text(preset.label) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "pref_theme_mode") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = LifeOsDimens.ListTileHorizontalPadding,
                            vertical = LifeOsDimens.ListTileVerticalPadding
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Theme",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = preferences.themeMode == mode,
                                    onClick = { onSelectThemeMode(mode) },
                                    label = { Text(mode.label) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "pref_amoled") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalBottom,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = LifeOsDimens.ListTileHorizontalPadding,
                            vertical = LifeOsDimens.ListTileVerticalPadding
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "AMOLED Pure Black",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Use #000000 surface in Dark theme",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.amoledDark,
                            onCheckedChange = onToggleAmoledDark
                        )
                    }
                }
            }

            item(key = "section_data_streams") {
                Text(
                    text = "DATA STREAMS",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 14.dp, bottom = 8.dp, start = 4.dp)
                )
            }
            item(key = "stream_screen") {
                StreamToggleTile(
                    title = "Screen events",
                    subtitle = "Screen on/off intervals and device unlock counts",
                    checked = preferences.screenEnabled,
                    shape = LifeOsGroupedShapes.VerticalTop,
                    onCheckedChange = { onToggleStream(EventStreams.SCREEN, it) }
                )
            }
            item(key = "stream_app_session") {
                StreamToggleTile(
                    title = "App sessions",
                    subtitle = "Foreground app usage durations and session counts",
                    checked = preferences.appSessionEnabled,
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    onCheckedChange = { onToggleStream(EventStreams.APP_SESSION, it) }
                )
            }
            item(key = "stream_web") {
                StreamToggleTile(
                    title = "Websites",
                    subtitle = "Best-effort Chrome and Samsung Internet domains (skips incognito)",
                    checked = preferences.webEnabled,
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    onCheckedChange = { onToggleStream(EventStreams.WEB, it) }
                )
            }
            item(key = "stream_sleep") {
                StreamToggleTile(
                    title = "Sleep",
                    subtitle = "Passive Google Sleep API ingestion and morning prompts",
                    checked = preferences.sleepEnabled,
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    onCheckedChange = { onToggleStream(EventStreams.SLEEP_API, it) }
                )
            }
            item(key = "stream_notif_count") {
                StreamToggleTile(
                    title = "Notification counts",
                    subtitle = "Per-app notification totals only (never reads content)",
                    checked = preferences.notifCountEnabled,
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    onCheckedChange = { onToggleStream(EventStreams.NOTIF_COUNT, it) }
                )
            }
            item(key = "stream_steps") {
                StreamToggleTile(
                    title = "Daily steps",
                    subtitle = "Hardware step counter deltas synced periodically",
                    checked = preferences.stepsEnabled,
                    shape = LifeOsGroupedShapes.VerticalBottom,
                    onCheckedChange = { onToggleStream(EventStreams.STEPS, it) }
                )
            }

            item(key = "section_system") {
                Text(
                    text = "SYSTEM & PRIVACY",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 14.dp, bottom = 8.dp, start = 4.dp)
                )
            }
            item(key = "tile_drive_backup") {
                GroupedActionTile(
                    icon = Icons.Rounded.CloudUpload,
                    title = "Drive Backup",
                    subtitle = driveSubtitle,
                    shape = LifeOsGroupedShapes.VerticalTop,
                    onClick = onOpenDriveBackup
                )
            }
            item(key = "tile_data_export") {
                GroupedActionTile(
                    icon = Icons.Rounded.ImportExport,
                    title = "Data & Export",
                    subtitle = "Export ZIP/CSV/JSONL archives or restore from backup",
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    onClick = onOpenDataExport
                )
            }
            item(key = "tile_encryption") {
                GroupedActionTile(
                    icon = Icons.Rounded.EnhancedEncryption,
                    title = "Encryption & Recovery",
                    subtitle = "Tink keyset encryption, 24-word phrase, and rollback",
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    onClick = onOpenEncryption
                )
            }
            item(key = "tile_setup_health") {
                GroupedActionTile(
                    icon = Icons.Rounded.HealthAndSafety,
                    title = "Setup Health Check",
                    subtitle = "Permissions, battery optimization, and lock readiness",
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    onClick = onOpenSetupHealth
                )
            }
            item(key = "tile_diagnostics") {
                GroupedActionTile(
                    icon = Icons.Rounded.QueryStats,
                    title = "Diagnostics",
                    subtitle = "Database schema version and local table counts",
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    onClick = onOpenDiagnostics
                )
            }
            item(key = "tile_lock_now") {
                GroupedActionTile(
                    icon = Icons.Rounded.Lock,
                    title = "Lock Now",
                    subtitle = "Lock Life OS immediately with biometric / PIN",
                    shape = LifeOsGroupedShapes.VerticalBottom,
                    onClick = onLockNow
                )
            }
        }
    }
}

@Composable
private fun StreamToggleTile(
    title: String,
    subtitle: String,
    checked: Boolean,
    shape: Shape,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = LifeOsDimens.ListTileVerticalPadding
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Composable
private fun GroupedActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    shape: Shape,
    onClick: () -> Unit
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = LifeOsDimens.ListTileVerticalPadding
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
