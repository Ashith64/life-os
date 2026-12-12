package app.lifeos.ui.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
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
import app.lifeos.core.motivation.MotivationEngine
import app.lifeos.core.prefs.UserPreferences
import app.lifeos.security.BiometricCapability
import app.lifeos.ui.export.DataExportScreen
import app.lifeos.ui.export.DataExportViewModel
import app.lifeos.ui.journal.JournalQuestionsScreen
import app.lifeos.ui.journal.JournalQuestionsViewModel
import app.lifeos.ui.journal.JournalScreen
import app.lifeos.ui.journal.JournalViewModel
import app.lifeos.ui.screen.ScreenTimeScreen
import app.lifeos.ui.screen.ScreenTimeViewModel
import app.lifeos.ui.security.EncryptionScreen
import app.lifeos.ui.security.EncryptionViewModel
import app.lifeos.ui.settings.DiagnosticsScreen
import app.lifeos.ui.settings.DiagnosticsViewModel
import app.lifeos.ui.settings.SetupHealthScreen
import app.lifeos.ui.sleep.SleepScreen
import app.lifeos.ui.sleep.SleepViewModel
import app.lifeos.ui.sync.DriveBackupScreen
import app.lifeos.ui.sync.DriveBackupViewModel
import app.lifeos.ui.tasks.TaskTemplatesScreen
import app.lifeos.ui.tasks.TaskTemplatesViewModel
import app.lifeos.ui.theme.LifeOsColors
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.pressScaleClickable
import app.lifeos.ui.today.TodayScreen
import app.lifeos.ui.today.TodayViewModel
import app.lifeos.ui.trends.WeeklyTrendsScreen
import app.lifeos.ui.trends.WeeklyTrendsViewModel

@Composable
fun LifeOsAppShell(
    userPreferences: UserPreferences,
    biometricCapability: BiometricCapability,
    onToggleAppLock: (Boolean) -> Unit,
    onUpdateProfile: (String, Set<String>) -> Unit,
    onToggleStream: (String, Boolean) -> Unit = { _, _ -> },
    pendingOpenDriveBackup: Boolean = false,
    onConsumeOpenDriveBackup: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isTopLevel = TopLevelTab.entries.any { tab ->
        currentDestination?.hierarchy?.any { it.route == tab.route } == true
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
        containerColor = LifeOsColors.Canvas,
        bottomBar = {
            if (isTopLevel) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = LifeOsColors.HairlineBorder
                    )
                    NavigationBar(
                        containerColor = Color(0xFF07070B),
                        tonalElevation = 0.dp,
                        modifier = Modifier.defaultMinSize(minHeight = LifeOsDimens.BottomNavHeight)
                    ) {
                        val navItemColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = LifeOsColors.Indigo,
                            selectedTextColor = LifeOsColors.TextPrimary,
                            indicatorColor = LifeOsColors.Indigo.copy(alpha = 0.16f),
                            unselectedIconColor = LifeOsColors.TextSecondary,
                            unselectedTextColor = LifeOsColors.TextSecondary
                        )
                        TopLevelTab.entries.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == tab.route
                            } == true
                            NavigationBarItem(
                                selected = selected,
                                colors = navItemColors,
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
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelTab.TODAY.route,
            enterTransition = {
                fadeIn(animationSpec = tween(140, easing = FastOutSlowInEasing))
            },
            exitTransition = {
                fadeOut(animationSpec = tween(110, easing = FastOutSlowInEasing))
            },
            popEnterTransition = {
                fadeIn(animationSpec = tween(140, easing = FastOutSlowInEasing))
            },
            popExitTransition = {
                fadeOut(animationSpec = tween(110, easing = FastOutSlowInEasing))
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(TopLevelTab.TODAY.route) {
                val todayViewModel: TodayViewModel = hiltViewModel()
                val todayState by todayViewModel.uiState.collectAsStateWithLifecycle()
                TodayScreen(
                    uiState = todayState,
                    userName = userPreferences.userName,
                    motivationTags = userPreferences.motivationTags,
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
                    onOpenSleep = {
                        navController.navigate(TopLevelTab.SLEEP.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenScreenTime = {
                        navController.navigate(TopLevelTab.SCREEN.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable(TopLevelTab.SLEEP.route) {
                val sleepViewModel: SleepViewModel = hiltViewModel()
                val sleepState by sleepViewModel.uiState.collectAsStateWithLifecycle()
                SleepScreen(
                    uiState = sleepState,
                    onSelectDate = sleepViewModel::selectDate,
                    onRefreshToday = sleepViewModel::refreshTodaySleep,
                    onConfirmNight = { night -> sleepViewModel.confirmNight(night.id) },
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
                    onOpenSetupHealth = { navController.navigate(NestedRoutes.SETUP_HEALTH) }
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
                    onToggleAppLock = onToggleAppLock,
                    onUpdateProfile = onUpdateProfile,
                    onToggleStream = onToggleStream,
                    onOpenTaskTemplates = { navController.navigate(NestedRoutes.TASK_TEMPLATES) },
                    onOpenJournalQuestions = { navController.navigate(NestedRoutes.JOURNAL_QUESTIONS) },
                    onOpenDriveBackup = { navController.navigate(NestedRoutes.DRIVE_BACKUP) },
                    onOpenDataExport = { navController.navigate(NestedRoutes.DATA_EXPORT) },
                    onOpenEncryption = { navController.navigate(NestedRoutes.ENCRYPTION) },
                    onOpenSetupHealth = { navController.navigate(NestedRoutes.SETUP_HEALTH) },
                    onOpenDiagnostics = { navController.navigate(NestedRoutes.DIAGNOSTICS) }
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MoreTabScreen(
    preferences: UserPreferences,
    onToggleAppLock: (Boolean) -> Unit,
    onUpdateProfile: (String, Set<String>) -> Unit,
    onToggleStream: (String, Boolean) -> Unit,
    onOpenTaskTemplates: () -> Unit,
    onOpenJournalQuestions: () -> Unit,
    onOpenDriveBackup: () -> Unit,
    onOpenDataExport: () -> Unit,
    onOpenEncryption: () -> Unit = {},
    onOpenSetupHealth: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    var showProfileSheet by rememberSaveable { mutableStateOf(false) }

    val driveSubtitle = when {
        !preferences.lastDriveSyncError.isNullOrBlank() -> "Needs attention: ${preferences.lastDriveSyncError}"
        preferences.driveConnected -> "Connected to LifeLog (automatic Wi-Fi backup)"
        else -> "Back up and restore your LifeLog folder on Google Drive"
    }

    val profileSubtitle = remember(preferences.userName, preferences.motivationTags) {
        val namePart = preferences.userName.trim().ifEmpty { "Tap to set your name" }
        val tagCount = preferences.motivationTags.size
        "$namePart • $tagCount focus ${if (tagCount == 1) "tag" else "tags"}"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LifeOsColors.Canvas)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "more_header") {
                Text(
                    text = "Settings & Workspace",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = LifeOsColors.TextPrimary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            item(key = "section_planning") {
                ObsidianSectionHeader("PERSONAL & PLANNING")
            }
            item(key = "tile_profile") {
                ObsidianActionTile(
                    icon = Icons.Rounded.PersonOutline,
                    accent = LifeOsColors.Violet,
                    title = "Focus Profile & Motivation Tags",
                    subtitle = profileSubtitle,
                    onClick = { showProfileSheet = true }
                )
            }
            item(key = "tile_task_templates") {
                ObsidianActionTile(
                    icon = Icons.Rounded.Checklist,
                    accent = LifeOsColors.Emerald,
                    title = "Task Templates",
                    subtitle = "Manage recurring daily and weekday focus tasks",
                    onClick = onOpenTaskTemplates
                )
            }
            item(key = "tile_journal_questions") {
                ObsidianActionTile(
                    icon = Icons.Rounded.EditNote,
                    accent = LifeOsColors.JournalPurple,
                    title = "Journal Questions",
                    subtitle = "Customize your daily reflection prompts",
                    onClick = onOpenJournalQuestions
                )
            }

            item(key = "section_data_streams") {
                ObsidianSectionHeader("SIGNAL STREAMS")
            }
            item(key = "stream_screen") {
                ObsidianToggleTile(
                    title = "Screen & App Sessions",
                    subtitle = "Screen intervals and foreground app usage",
                    checked = preferences.screenEnabled && preferences.appSessionEnabled,
                    onCheckedChange = { enabled ->
                        onToggleStream(EventStreams.SCREEN, enabled)
                        onToggleStream(EventStreams.APP_SESSION, enabled)
                    }
                )
            }
            item(key = "stream_sleep") {
                ObsidianToggleTile(
                    title = "Sleep Detection",
                    subtitle = "Health Connect & passive Sleep API ingestion",
                    checked = preferences.sleepEnabled,
                    onCheckedChange = { onToggleStream(EventStreams.SLEEP_API, it) }
                )
            }
            item(key = "stream_steps") {
                ObsidianToggleTile(
                    title = "Daily Steps",
                    subtitle = "Health Connect authoritative step sync",
                    checked = preferences.stepsEnabled,
                    onCheckedChange = { onToggleStream(EventStreams.STEPS, it) }
                )
            }

            item(key = "section_system") {
                ObsidianSectionHeader("BACKUP & PRIVACY")
            }
            item(key = "tile_drive_backup") {
                ObsidianActionTile(
                    icon = Icons.Rounded.CloudUpload,
                    accent = LifeOsColors.Indigo,
                    title = "Drive Backup",
                    subtitle = driveSubtitle,
                    onClick = onOpenDriveBackup
                )
            }
            item(key = "tile_data_export") {
                ObsidianActionTile(
                    icon = Icons.Rounded.ImportExport,
                    accent = LifeOsColors.Amber,
                    title = "Data & Export",
                    subtitle = "Export ZIP/CSV/JSONL archives or restore",
                    onClick = onOpenDataExport
                )
            }
            item(key = "tile_encryption") {
                ObsidianActionTile(
                    icon = Icons.Rounded.EnhancedEncryption,
                    accent = LifeOsColors.Emerald,
                    title = "Encryption & Recovery",
                    subtitle = "Tink AES-256 encryption & 24-word recovery phrase",
                    onClick = onOpenEncryption
                )
            }
            item(key = "toggle_app_lock") {
                ObsidianToggleTile(
                    title = "Biometric App Lock",
                    subtitle = "Require fingerprint/PIN each time you open Life OS",
                    checked = preferences.appLockEnabled,
                    onCheckedChange = onToggleAppLock
                )
            }
            item(key = "tile_setup_health") {
                ObsidianActionTile(
                    icon = Icons.Rounded.HealthAndSafety,
                    accent = LifeOsColors.Emerald,
                    title = "Permissions & Setup Check",
                    subtitle = "Health Connect, Usage Access & battery unrestricted",
                    onClick = onOpenSetupHealth
                )
            }
            item(key = "tile_diagnostics") {
                ObsidianActionTile(
                    icon = Icons.Rounded.QueryStats,
                    accent = LifeOsColors.TextSecondary,
                    title = "Diagnostics",
                    subtitle = "Room schema version and local table counts",
                    onClick = onOpenDiagnostics
                )
            }

            item(key = "more_bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showProfileSheet) {
        var draftName by remember(preferences.userName) { mutableStateOf(preferences.userName) }
        var draftTags by remember(preferences.motivationTags) {
            mutableStateOf(preferences.motivationTags)
        }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showProfileSheet = false },
            sheetState = sheetState,
            containerColor = LifeOsColors.SurfaceCard,
            contentColor = LifeOsColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Focus Profile",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = LifeOsColors.TextPrimary
                )
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { if (it.length <= 28) draftName = it },
                    label = { Text("First name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LifeOsColors.Indigo,
                        unfocusedBorderColor = LifeOsColors.HairlineBorder,
                        focusedTextColor = LifeOsColors.TextPrimary,
                        unfocusedTextColor = LifeOsColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MotivationEngine.AVAILABLE_TAGS.forEach { option ->
                        val selected = option.id in draftTags
                        FilterChip(
                            selected = selected,
                            onClick = {
                                draftTags = if (selected) {
                                    draftTags - option.id
                                } else {
                                    (draftTags + option.id).take(3).toSet()
                                }
                            },
                            label = { Text(option.label) }
                        )
                    }
                }
                Button(
                    onClick = {
                        onUpdateProfile(draftName, draftTags)
                        showProfileSheet = false
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LifeOsColors.Indigo,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Save Profile")
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun ObsidianSectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = LifeOsColors.TextSecondary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
    )
}

@Composable
private fun ObsidianToggleTile(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LifeOsColors.SurfaceCard,
        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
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
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = LifeOsColors.TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = LifeOsColors.TextSecondary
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
private fun ObsidianActionTile(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LifeOsColors.SurfaceCard,
        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = LifeOsColors.TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = LifeOsColors.TextSecondary
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = LifeOsColors.TextSecondary
            )
        }
    }
}
