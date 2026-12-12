package app.lifeos.ui.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.lifeos.R
import app.lifeos.core.model.EventStreams
import app.lifeos.core.motivation.MotivationEngine
import app.lifeos.core.permissions.DeviceHealthChecker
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
import app.lifeos.ui.settings.SetupHealthScreen
import app.lifeos.ui.sleep.SleepScreen
import app.lifeos.ui.sleep.SleepViewModel
import app.lifeos.ui.sync.DriveBackupScreen
import app.lifeos.ui.sync.DriveBackupViewModel
import app.lifeos.ui.tasks.TaskTemplatesScreen
import app.lifeos.ui.tasks.TaskTemplatesViewModel
import app.lifeos.ui.theme.LifeOsColors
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
    onToggleSleepWakeupReminder: (Boolean) -> Unit = {},
    pendingOpenDriveBackup: Boolean = false,
    onConsumeOpenDriveBackup: () -> Unit = {},
    pendingOpenSleepConfirmDate: String? = null,
    onConsumeOpenSleepConfirmDate: () -> Unit = {},
    pendingOpenJournal: Boolean = false,
    onConsumeOpenJournal: () -> Unit = {},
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

    LaunchedEffect(pendingOpenSleepConfirmDate) {
        if (!pendingOpenSleepConfirmDate.isNullOrBlank()) {
            navController.navigate(TopLevelTab.SLEEP.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    LaunchedEffect(pendingOpenJournal) {
        if (pendingOpenJournal) {
            navController.navigate(TopLevelTab.JOURNAL.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            onConsumeOpenJournal()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LifeOsColors.Canvas)
    ) {
        NavHost(
            navController = navController,
            startDestination = TopLevelTab.TODAY.route,
            enterTransition = {
                fadeIn(animationSpec = tween(130, easing = FastOutSlowInEasing))
            },
            exitTransition = {
                fadeOut(animationSpec = tween(100, easing = FastOutSlowInEasing))
            },
            popEnterTransition = {
                fadeIn(animationSpec = tween(130, easing = FastOutSlowInEasing))
            },
            popExitTransition = {
                fadeOut(animationSpec = tween(100, easing = FastOutSlowInEasing))
            },
            modifier = Modifier.fillMaxSize()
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
                LaunchedEffect(pendingOpenSleepConfirmDate) {
                    val date = pendingOpenSleepConfirmDate ?: return@LaunchedEffect
                    sleepViewModel.openEditorForDate(date)
                    onConsumeOpenSleepConfirmDate()
                }
                SleepScreen(
                    uiState = sleepState,
                    onSelectDate = sleepViewModel::selectDate,
                    onSelectWindowDays = sleepViewModel::selectWindowDays,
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
                    onSelectWindowDays = screenViewModel::selectWindowDays,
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
                    onSelectDate = journalViewModel::selectDate,
                    onAnswerChanged = journalViewModel::onAnswerChanged,
                    onFreeTextChanged = journalViewModel::onFreeTextChanged,
                    onSelectMood = journalViewModel::onSelectMood,
                    onMediaPicked = journalViewModel::onMediaPicked,
                    onFilePicked = journalViewModel::onFilePicked,
                    onOpenAttachment = journalViewModel::openAttachment,
                    onDeleteAttachment = journalViewModel::deleteAttachment,
                    onResolvePreviewFile = journalViewModel::resolvePreviewFile,
                    onSaveReminder = journalViewModel::setJournalReminder
                )
            }
            composable(TopLevelTab.MORE.route) {
                MoreTabScreen(
                    preferences = userPreferences,
                    onToggleAppLock = onToggleAppLock,
                    onUpdateProfile = onUpdateProfile,
                    onToggleStream = onToggleStream,
                    onToggleSleepWakeupReminder = onToggleSleepWakeupReminder,
                    onOpenTaskTemplates = { navController.navigate(NestedRoutes.TASK_TEMPLATES) },
                    onOpenJournalQuestions = { navController.navigate(NestedRoutes.JOURNAL_QUESTIONS) },
                    onOpenDriveBackup = { navController.navigate(NestedRoutes.DRIVE_BACKUP) },
                    onOpenDataExport = { navController.navigate(NestedRoutes.DATA_EXPORT) },
                    onOpenSetupHealth = { navController.navigate(NestedRoutes.SETUP_HEALTH) }
                )
            }
            composable(NestedRoutes.TASK_TEMPLATES) {
                val templatesViewModel: TaskTemplatesViewModel = hiltViewModel()
                val templatesState by templatesViewModel.uiState.collectAsStateWithLifecycle()
                TaskTemplatesScreen(
                    uiState = templatesState,
                    onCreateTemplate = { title, recurrence, remEnabled, remHour, remMin ->
                        templatesViewModel.createTemplate(title, recurrence, remEnabled, remHour, remMin)
                    },
                    onUpdateTemplate = { template, title, recurrence, remEnabled, remHour, remMin ->
                        templatesViewModel.updateTemplate(template, title, recurrence, remEnabled, remHour, remMin)
                    },
                    onSetTemplateReminder = templatesViewModel::setTemplateReminder,
                    onSetArchived = templatesViewModel::setArchived,
                    onReorderTemplates = templatesViewModel::reorderTemplates,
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
                    onReorderQuestions = questionsViewModel::reorderQuestions,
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
        }

        // Ultra-Slim 52dp Executive Floating Dock
        if (isTopLevel) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xEB0A0C10),
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TopLevelTab.entries.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == tab.route
                            } == true
                            val itemTint = if (selected) LifeOsColors.Cyan else LifeOsColors.TextSecondary
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = itemTint,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = tab.label,
                                    fontSize = 10.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = itemTint,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .size(width = 12.dp, height = 2.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) LifeOsColors.Cyan else Color.Transparent)
                                )
                            }
                        }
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
    onToggleAppLock: (Boolean) -> Unit,
    onUpdateProfile: (String, Set<String>) -> Unit,
    onToggleStream: (String, Boolean) -> Unit,
    onToggleSleepWakeupReminder: (Boolean) -> Unit,
    onOpenTaskTemplates: () -> Unit,
    onOpenJournalQuestions: () -> Unit,
    onOpenDriveBackup: () -> Unit,
    onOpenDataExport: () -> Unit,
    onOpenSetupHealth: () -> Unit
) {
    val context = LocalContext.current
    val healthStatus = remember { DeviceHealthChecker.check(context) }
    var showProfileSheet by rememberSaveable { mutableStateOf(false) }

    val selectedTagLabels = remember(preferences.motivationTags) {
        MotivationEngine.AVAILABLE_TAGS
            .filter { it.id in preferences.motivationTags }
            .map { it.label }
            .ifEmpty { listOf("Deep Focus", "Sleep & Recovery") }
    }

    val driveBadge = when {
        !preferences.lastDriveSyncError.isNullOrBlank() -> "Error"
        preferences.driveConnected -> "Active"
        else -> "Off"
    }
    val driveAccent = when {
        !preferences.lastDriveSyncError.isNullOrBlank() -> LifeOsColors.Coral
        preferences.driveConnected -> LifeOsColors.Emerald
        else -> LifeOsColors.TextSecondary
    }
    val sensorsReady = healthStatus.hasUsageAccess &&
        healthStatus.hasActivityRecognition &&
        healthStatus.isIgnoringBatteryOptimizations

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LifeOsColors.Canvas)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 82.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Sleek Obsidian Profile Hero Card
            item(key = "profile_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(LifeOsColors.SurfaceCard)
                        .border(
                            1.dp,
                            LifeOsColors.HairlineBorder,
                            RoundedCornerShape(22.dp)
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(CircleShape)
                                    .border(
                                        width = 2.dp,
                                        brush = Brush.linearGradient(
                                            listOf(LifeOsColors.Cyan, LifeOsColors.Indigo)
                                        ),
                                        shape = CircleShape
                                    )
                                    .background(LifeOsColors.SurfaceElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.life_os_logo),
                                    contentDescription = "Life OS",
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = preferences.userName.trim().ifEmpty { "Life OS Profile" },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = LifeOsColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = MotivationEngine.hubMotto(preferences.motivationTags),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LifeOsColors.Cyan
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(50),
                                color = LifeOsColors.SurfaceElevated,
                                border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                                modifier = Modifier.pressScaleClickable { showProfileSheet = true }
                            ) {
                                Text(
                                    text = "Edit",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LifeOsColors.TextPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            selectedTagLabels.take(3).forEachIndexed { idx, tagLabel ->
                                val tagColor = when (idx) {
                                    0 -> LifeOsColors.Cyan
                                    1 -> LifeOsColors.Emerald
                                    else -> LifeOsColors.Amber
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = tagColor.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, tagColor.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = tagLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tagColor,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. 2x2 Bento Quick Hub Grid
            item(key = "bento_row_1") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BentoHubTile(
                        icon = Icons.Rounded.Checklist,
                        accent = LifeOsColors.Cyan,
                        badge = "Daily",
                        badgeColor = LifeOsColors.Cyan,
                        title = "Task Rituals",
                        subtitle = "Recurring cadence",
                        onClick = onOpenTaskTemplates,
                        modifier = Modifier.weight(1f)
                    )
                    BentoHubTile(
                        icon = Icons.Rounded.EditNote,
                        accent = LifeOsColors.Amber,
                        badge = "Prompts",
                        badgeColor = LifeOsColors.Amber,
                        title = "Journal Prompts",
                        subtitle = "Reflection cues",
                        onClick = onOpenJournalQuestions,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "bento_row_2") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BentoHubTile(
                        icon = Icons.Rounded.CloudUpload,
                        accent = LifeOsColors.Cyan,
                        badge = driveBadge,
                        badgeColor = driveAccent,
                        title = "Drive Sync",
                        subtitle = if (preferences.driveConnected) "Wi-Fi backup" else "Tap to connect",
                        onClick = onOpenDriveBackup,
                        modifier = Modifier.weight(1f)
                    )
                    BentoHubTile(
                        icon = Icons.Rounded.HealthAndSafety,
                        accent = LifeOsColors.Emerald,
                        badge = if (sensorsReady) "All Ready" else "Review",
                        badgeColor = if (sensorsReady) LifeOsColors.Emerald else LifeOsColors.Amber,
                        title = "Sensors",
                        subtitle = "Health Connect & access",
                        onClick = onOpenSetupHealth,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 3. Compact Unified Preferences & Data Card (ZERO Diagnostics / ZERO Encryption clutter!)
            item(key = "preferences_data_card") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Preferences & Data",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = LifeOsColors.TextPrimary
                            )
                            Text(
                                text = "Streams & Export",
                                style = MaterialTheme.typography.labelSmall,
                                color = LifeOsColors.TextSecondary
                            )
                        }

                        HorizontalDivider(thickness = 1.dp, color = LifeOsColors.Divider)

                        CompactSwitchRow(
                            icon = Icons.Rounded.PhoneAndroid,
                            accent = LifeOsColors.Amber,
                            title = "Screen & App Usage",
                            subtitle = "Foreground screen tracking",
                            checked = preferences.screenEnabled && preferences.appSessionEnabled,
                            onCheckedChange = { enabled ->
                                onToggleStream(EventStreams.SCREEN, enabled)
                                onToggleStream(EventStreams.APP_SESSION, enabled)
                            }
                        )

                        HorizontalDivider(thickness = 1.dp, color = LifeOsColors.Divider)

                        CompactSwitchRow(
                            icon = Icons.Rounded.NightsStay,
                            accent = LifeOsColors.Cyan,
                            title = "Sleep Telemetry",
                            subtitle = "Auto bedtime & wake detection",
                            checked = preferences.sleepEnabled,
                            onCheckedChange = { onToggleStream(EventStreams.SLEEP_API, it) }
                        )

                        HorizontalDivider(thickness = 1.dp, color = LifeOsColors.Divider)

                        CompactSwitchRow(
                            icon = Icons.Rounded.NightsStay,
                            accent = LifeOsColors.Indigo,
                            title = "Wake-up Sleep Check",
                            subtitle = "Morning confirm & quality alert",
                            checked = preferences.sleepWakeupReminderEnabled,
                            onCheckedChange = onToggleSleepWakeupReminder
                        )

                        HorizontalDivider(thickness = 1.dp, color = LifeOsColors.Divider)

                        CompactSwitchRow(
                            icon = Icons.AutoMirrored.Rounded.DirectionsWalk,
                            accent = LifeOsColors.Emerald,
                            title = "Daily Steps",
                            subtitle = "Health Connect step sync",
                            checked = preferences.stepsEnabled,
                            onCheckedChange = { onToggleStream(EventStreams.STEPS, it) }
                        )

                        HorizontalDivider(thickness = 1.dp, color = LifeOsColors.Divider)

                        CompactActionRow(
                            icon = Icons.Rounded.ImportExport,
                            accent = LifeOsColors.TextPrimary,
                            title = "Export Archive",
                            onClick = onOpenDataExport
                        )

                        HorizontalDivider(thickness = 1.dp, color = LifeOsColors.Divider)

                        CompactSwitchRow(
                            icon = Icons.Rounded.Lock,
                            accent = LifeOsColors.Emerald,
                            title = "App Lock",
                            subtitle = "Require fingerprint / PIN on launch",
                            checked = preferences.appLockEnabled,
                            onCheckedChange = onToggleAppLock
                        )
                    }
                }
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
                        focusedBorderColor = LifeOsColors.Cyan,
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
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LifeOsColors.Cyan,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Save Profile", fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun BentoHubTile(
    icon: ImageVector,
    accent: Color,
    badge: String,
    badgeColor: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = LifeOsColors.SurfaceCard,
        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
        modifier = modifier.pressScaleClickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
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

                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = LifeOsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = LifeOsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CompactSwitchRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = LifeOsColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = LifeOsColors.TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = LifeOsColors.Cyan
            )
        )
    }
}

@Composable
private fun CompactActionRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = LifeOsColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = LifeOsColors.TextSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}
