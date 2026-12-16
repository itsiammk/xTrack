package com.example.ui

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.RuleParser
import com.example.rewards.RewardToastEvent
import com.example.rewards.RewardsOverlaysHost
import com.example.rewards.RewardsViewModel
import com.example.rewards.rememberRewardsOverlayController
import com.example.ui.components.UniversalSearchSheet
import com.example.ui.components.XSeparator
import com.example.ui.components.XToastHost
import com.example.ui.components.XToastState
import com.example.ui.screens.AddSheet
import com.example.ui.screens.AskYourDataSheet
import com.example.ui.screens.CompleteRecurringReminderSheet
import com.example.ui.screens.ExportExcelSheet
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InboxScreen
import com.example.ui.screens.LockScreen
import com.example.ui.screens.MoneyScreen
import com.example.ui.screens.PeopleScreen
import com.example.ui.screens.PermissionsOnboardingSheet
import com.example.ui.screens.PlanScreen
import com.example.ui.screens.ReviewSheet
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.rememberLivePermissionStatus
import com.example.ui.theme.XTheme
import com.example.ui.theme.XThemeBackdrop
import com.example.ui.theme.XTrackTheme

object XRoutes {
    const val HOME = "home"
    const val MONEY = "money"
    const val PEOPLE = "people"
    const val PLAN = "plan"
    const val SETTINGS = "settings"
    const val INBOX = "inbox"
}

private data class BottomTab(
    val route: String,
    val label: String,
    val outlinedIcon: ImageVector,
    val filledIcon: ImageVector
)

private val bottomTabs = listOf(
    BottomTab(XRoutes.HOME, "Home", Icons.Outlined.Home, Icons.Filled.Home),
    BottomTab(XRoutes.MONEY, "Money", Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet),
    BottomTab(XRoutes.PEOPLE, "People", Icons.Outlined.PeopleOutline, Icons.Filled.People),
    BottomTab(XRoutes.PLAN, "Plan", Icons.Outlined.Checklist, Icons.Filled.Checklist),
    BottomTab(XRoutes.SETTINGS, "Settings", Icons.Outlined.Settings, Icons.Filled.Settings)
)

@Composable
fun XTrackAppRoot(
    viewModel: XTrackViewModel,
    isLocked: Boolean,
    lockError: String?,
    onRequestUnlock: () -> Unit,
    pendingDeepLinkInbox: Boolean,
    pendingDeepLinkPlan: Boolean = false,
    pendingDeepLinkRewards: Boolean = false,
    pendingDeepLinkReminderId: Long?,
    pendingSharedText: String? = null,
    onDeepLinksConsumed: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val rewardsViewModel: RewardsViewModel = viewModel()
    val rewardsState by rewardsViewModel.uiState.collectAsStateWithLifecycle()
    val rewardsOverlay = rememberRewardsOverlayController()
    val context = LocalContext.current
    val navController = rememberNavController()
    val toastState = remember { XToastState() }
    var planInitialTab by remember { mutableIntStateOf(0) }
    var planActiveTab by remember { mutableIntStateOf(0) }
    var showAddPersonSheet by remember { mutableStateOf(false) }
    var showUniversalSearch by rememberSaveable { mutableStateOf(false) }
    val (permStatus, _) = rememberLivePermissionStatus()
    var showPermissionsOnboarding by rememberSaveable { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, rewardsViewModel, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                rewardsViewModel.refreshToday()
                viewModel.onAppResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.isLoading, state.prefs.permissionsPromptShown, isLocked) {
        if (!isLocked && !state.isLoading && !state.prefs.permissionsPromptShown && !permStatus.allGranted) {
            showPermissionsOnboarding = true
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.Toast -> toastState.show(
                    message = event.message,
                    actionLabel = event.actionLabel,
                    durationMs = event.durationMs,
                    onAction = event.onAction
                )
                is UiEvent.ShareFile -> {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = event.mimeType
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(share, event.title))
                    }.onFailure {
                        toastState.show("No app available to share this file")
                    }
                }
                is UiEvent.OpenInbox -> {
                    navController.navigate(XRoutes.INBOX) { launchSingleTop = true }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        rewardsViewModel.events.collect { event ->
            when (event) {
                is RewardToastEvent.Show -> toastState.show(
                    message = event.message,
                    actionLabel = event.actionLabel,
                    durationMs = event.durationMs,
                    onAction = event.onAction
                )
            }
        }
    }

    LaunchedEffect(
        pendingDeepLinkInbox,
        pendingDeepLinkPlan,
        pendingDeepLinkRewards,
        pendingDeepLinkReminderId,
        pendingSharedText,
        isLocked
    ) {
        if (!isLocked) {
            if (!pendingSharedText.isNullOrBlank()) {
                viewModel.submitComposer(pendingSharedText, isVoice = false)
                onDeepLinksConsumed()
            } else if (pendingDeepLinkInbox) {
                navController.navigate(XRoutes.INBOX) { launchSingleTop = true }
                onDeepLinksConsumed()
            } else if (pendingDeepLinkRewards) {
                planInitialTab = 3
                planActiveTab = 3
                navController.navigate(XRoutes.PLAN) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                }
                onDeepLinksConsumed()
            } else if (pendingDeepLinkPlan) {
                planInitialTab = 2
                navController.navigate(XRoutes.PLAN) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                }
                onDeepLinksConsumed()
            } else if (pendingDeepLinkReminderId != null && pendingDeepLinkReminderId > 0L) {
                viewModel.openReminderById(pendingDeepLinkReminderId)
                onDeepLinksConsumed()
            }
        }
    }

    XTrackTheme(
        themeMode = state.prefs.themeMode,
        appFont = state.prefs.appFont,
        appFontSize = state.prefs.appFontSize
    ) {
        if (isLocked) {
            LockScreen(errorMessage = lockError, onUnlockClick = onRequestUnlock)
            return@XTrackTheme
        }

        val colors = XTheme.colors
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: XRoutes.HOME
        val showNavChrome = currentRoute != XRoutes.INBOX
        val showFab = currentRoute in setOf(XRoutes.HOME, XRoutes.MONEY, XRoutes.PEOPLE, XRoutes.PLAN)

        fun navigateTopLevel(route: String) {
            if (route != currentRoute) {
                if (route == XRoutes.PEOPLE) viewModel.selectPerson(null)
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }

        XThemeBackdrop {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWideScreen = maxWidth >= 600.dp

                Row(modifier = Modifier.fillMaxSize()) {
                    if (isWideScreen && showNavChrome) {
                        XNavigationRail(
                            currentRoute = currentRoute,
                            onSelect = ::navigateTopLevel
                        )
                    }

                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = {
                            if (!isWideScreen && showNavChrome) {
                                XBottomNavBar(
                                    currentRoute = currentRoute,
                                    onSelect = ::navigateTopLevel
                                )
                            }
                        },
                        floatingActionButton = {
                            if (showFab) {
                                FloatingActionButton(
                                    onClick = {
                                        when (currentRoute) {
                                            XRoutes.PEOPLE -> {
                                                if (state.selectedPersonId != null) {
                                                    viewModel.openAddSheet(
                                                        AddSheetRequest(
                                                            initialTab = RuleParser.ManualTab.LEND_BORROW,
                                                            preselectedPersonId = state.selectedPersonId
                                                        )
                                                    )
                                                } else {
                                                    showAddPersonSheet = true
                                                }
                                            }
                                            XRoutes.PLAN -> {
                                                if (planActiveTab == 3) {
                                                    rewardsOverlay.showFabMenu = true
                                                } else {
                                                    val tab = when (planActiveTab) {
                                                        1 -> RuleParser.ManualTab.TODO
                                                        2 -> RuleParser.ManualTab.REMINDER
                                                        else -> RuleParser.ManualTab.BUY
                                                    }
                                                    viewModel.openAddSheet(AddSheetRequest(initialTab = tab))
                                                }
                                            }
                                            else -> viewModel.openAddSheet(AddSheetRequest(RuleParser.ManualTab.EXPENSE))
                                        }
                                    },
                                    shape = CircleShape,
                                    containerColor = colors.primary,
                                    contentColor = colors.primaryForeground,
                                    elevation = FloatingActionButtonDefaults.elevation(
                                        defaultElevation = 2.dp,
                                        pressedElevation = 4.dp
                                    ),
                                    modifier = Modifier.size(54.dp).testTag("fab_add")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "Add entry",
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        NavHost(
                            navController = navController,
                            startDestination = XRoutes.HOME,
                            enterTransition = {
                                fadeIn(tween(180)) + scaleIn(initialScale = 0.985f, animationSpec = tween(180))
                            },
                            exitTransition = {
                                fadeOut(tween(150))
                            },
                            popEnterTransition = {
                                fadeIn(tween(180)) + scaleIn(initialScale = 0.985f, animationSpec = tween(180))
                            },
                            popExitTransition = {
                                fadeOut(tween(150))
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(innerPadding)
                        ) {
                            composable(XRoutes.HOME) {
                                HomeScreen(
                                    state = state,
                                    onOpenInbox = { navController.navigate(XRoutes.INBOX) { launchSingleTop = true } },
                                    onOpenSearch = { showUniversalSearch = true },
                                    onSubmitComposer = { txt, isVoice -> viewModel.submitComposer(txt, isVoice) },
                                    onOpenAskAi = { viewModel.openAskDataSheet() },
                                    onOpenAdd = { viewModel.openAddSheet(it) },
                                    onToggleReminder = { viewModel.toggleReminder(it) },
                                    onToggleTodo = { viewModel.toggleTodo(it) },
                                    onToggleBuy = { viewModel.toggleBuyItem(it) },
                                    onViewAllBuy = {
                                        planInitialTab = 0
                                        planActiveTab = 0
                                        navController.navigate(XRoutes.PLAN) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                        }
                                    },
                                    onViewAllPlan = {
                                        planInitialTab = 2
                                        planActiveTab = 2
                                        navController.navigate(XRoutes.PLAN) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                        }
                                    },
                                    onOpenMoney = {
                                        navController.navigate(XRoutes.MONEY) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                        }
                                    },
                                    onOpenMoneyDrilldown = { subTab, dayFilter, typeFilter ->
                                        viewModel.requestMoneyView(
                                            subTab = subTab,
                                            dayFilter = dayFilter,
                                            typeFilter = typeFilter
                                        )
                                        navController.navigate(XRoutes.MONEY) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                        }
                                    },
                                    onToast = { viewModel.emitToast(it) },
                                    expiringRewards = rewardsState.homeExpiringSummaries,
                                    onOpenRewards = {
                                        planInitialTab = 3
                                        planActiveTab = 3
                                        navController.navigate(XRoutes.PLAN) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                        }
                                    }
                                )
                            }

                            composable(
                                route = XRoutes.INBOX,
                                enterTransition = {
                                    slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(200))
                                },
                                exitTransition = {
                                    fadeOut(tween(160))
                                },
                                popEnterTransition = {
                                    fadeIn(tween(180))
                                },
                                popExitTransition = {
                                    slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(180))
                                }
                            ) {
                                InboxScreen(
                                    state = state,
                                    onBack = { navController.popBackStack() },
                                    onOpenReview = { viewModel.openReviewForInbox(it) },
                                    onRetryItem = { viewModel.retryInboxItem(it) },
                                    onRetryAll = { viewModel.retryAllWaiting() },
                                    onFileManually = { viewModel.fileInboxManually(it) },
                                    onDeleteItem = { viewModel.deleteInboxItem(it) }
                                )
                            }

                            composable(XRoutes.MONEY) {
                                MoneyScreen(
                                    state = state,
                                    onOpenExport = { viewModel.openExportSheet(true) },
                                    onOpenAskAi = { viewModel.openAskDataSheet() },
                                    onRefreshMonthlyBrief = { viewModel.refreshMonthlyBrief() },
                                    onOpenAdd = { viewModel.openAddSheet(it) },
                                    onDeleteTransaction = { viewModel.deleteTransaction(it) },
                                    onDuplicateTransaction = { tx, items -> viewModel.duplicateTransaction(tx, items) },
                                    onSetBudget = { cid, limit -> viewModel.setBudget(cid, limit) },
                                    onSaveAccount = { viewModel.saveAccount(it) },
                                    onClearExternalAccountFilter = { viewModel.setMoneyAccountFilter(null) },
                                    onClearMoneyNavRequest = { viewModel.clearMoneyNavRequest() }
                                )
                            }

                            composable(XRoutes.PEOPLE) {
                                PeopleScreen(
                                    state = state,
                                    showAddPersonTrigger = showAddPersonSheet,
                                    onDismissAddPerson = { showAddPersonSheet = false },
                                    onSelectPerson = { viewModel.selectPerson(it) },
                                    onCreatePerson = { name, aliases -> viewModel.createPerson(name, aliases) },
                                    onUpdatePerson = { person, name, aliases -> viewModel.updatePerson(person, name, aliases) },
                                    onDeletePerson = { person -> viewModel.deletePerson(person) },
                                    onOpenAddLedger = { viewModel.openAddSheet(it) },
                                    onSaveLedgerEntry = { viewModel.saveLedgerEntry(it, null) },
                                    onDeleteLedgerEntry = { viewModel.deleteLedgerEntry(it) }
                                )
                            }

                            composable(XRoutes.PLAN) {
                                PlanScreen(
                                    state = state,
                                    initialTab = planInitialTab,
                                    onOpenAdd = { viewModel.openAddSheet(it) },
                                    onToggleBuy = { viewModel.toggleBuyItem(it) },
                                    onDeleteBuy = { viewModel.deleteBuyItem(it) },
                                    onQuickAddBuy = { name, dueType -> viewModel.quickAddBuyItem(name, dueType) },
                                    onToggleTodo = { viewModel.toggleTodo(it) },
                                    onDeleteTodo = { viewModel.deleteTodo(it) },
                                    onQuickAddTodo = { title, dueDay -> viewModel.quickAddTodo(title, dueDay) },
                                    onToggleReminder = { viewModel.toggleReminder(it) },
                                    onDeleteReminder = { viewModel.deleteReminder(it) },
                                    rewardsState = rewardsState,
                                    rewardsOverlay = rewardsOverlay,
                                    onSelectRewardFilter = { rewardsViewModel.setFilter(it) },
                                    onMoveRewardAccount = { id, delta -> rewardsViewModel.moveAccount(id, delta) },
                                    onDecryptRewardCode = { rewardsViewModel.decryptCode(it) },
                                    onToggleRewardCodeUsed = { r, used -> rewardsViewModel.setCodeUsed(r, used) },
                                    onRewardToast = { rewardsViewModel.emitToast(it) },
                                    onTabChanged = { planActiveTab = it }
                                )
                            }

                            composable(XRoutes.SETTINGS) {
                                SettingsScreen(
                                    state = state,
                                    hasNotificationPermission = viewModel.hasNotificationPermission(),
                                    canScheduleExactAlarms = viewModel.canScheduleExactAlarms(),
                                    onSetThemeMode = { viewModel.setThemeMode(it) },
                                    onSetAppFont = { viewModel.setAppFont(it) },
                                    onSetAppFontSize = { viewModel.setAppFontSize(it) },
                                    onSetAppLockEnabled = { viewModel.setAppLockEnabled(it) },
                                    onSetLockTimeout = { viewModel.setLockTimeout(it) },
                                    onSetReminderTime = { viewModel.setDefaultReminderTime(it) },
                                    onSetNotifyDayBefore = { viewModel.setDefaultNotifyDayBefore(it) },
                                    onSetBudgetAlerts = { viewModel.setBudgetAlertsEnabled(it) },
                                    onSetTimeZoneMode = { viewModel.setTimeZoneMode(it) },
                                    onSetRepeatPendingAlerts = { viewModel.setRepeatPendingAlertsEnabled(it) },
                                    onSetCustomGeminiApiKey = { viewModel.setCustomGeminiApiKey(it) },
                                    onSetAiQuickSave = { viewModel.setAiQuickSaveEnabled(it) },
                                    onSetAiHybridLocal = { viewModel.setAiHybridLocalEnabled(it) },
                                    onSetAiModelTier = { viewModel.setAiModelTier(it) },
                                    onSetCustomAiModelId = { viewModel.setCustomAiModelId(it) },
                                    onTestGeminiApiKey = { viewModel.testGeminiApiKey(it) },
                                    onClearApiKeyTestResult = { viewModel.clearApiKeyTestResult() },
                                    onRetryWaiting = { viewModel.retryAllWaiting() },
                                    onOpenExportExcel = { viewModel.openExportSheet(true) },
                                    onExportJson = { includeCodes -> viewModel.exportJsonBackup(includeCodes) },
                                    onImportJson = { raw, replace -> viewModel.importJsonBackup(raw, replace) },
                                    onSaveAccount = { viewModel.saveAccount(it) },
                                    onArchiveOrDeleteAccount = { viewModel.archiveOrDeleteAccount(it) },
                                    onSaveCategory = { viewModel.saveCategory(it) },
                                    onDeleteCategory = { cat, reassign -> viewModel.deleteOrReassignCategory(cat, reassign) },
                                    onToggleRecurringRule = { viewModel.toggleRecurringRule(it) },
                                    onDeleteRecurringRule = { viewModel.deleteRecurringRule(it) },
                                    onToast = { viewModel.emitToast(it) }
                                )
                            }
                        }
                    }
                }

                // Floating Sonner-style Toast host above bottom bar (or bottom edge on tablet rail layout)
                XToastHost(
                    toastState = toastState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = if (!isWideScreen && showNavChrome) 80.dp else 20.dp)
                )

                // Universal Search Sheet (P2-4)
                if (showUniversalSearch) {
                    UniversalSearchSheet(
                        state = state,
                        rewardOffers = rewardsState.allOffersUi,
                        onDismiss = { showUniversalSearch = false },
                        onOpenTransaction = { tx ->
                            showUniversalSearch = false
                            val items = state.expenseItems.filter { it.transactionId == tx.id }
                            viewModel.openAddSheet(
                                AddSheetRequest(
                                    editTransaction = tx,
                                    editTransactionItems = items
                                )
                            )
                        },
                        onOpenPerson = { person ->
                            showUniversalSearch = false
                            viewModel.selectPerson(person.id)
                            navController.navigate(XRoutes.PEOPLE) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                            }
                        },
                        onOpenBuy = { buy ->
                            showUniversalSearch = false
                            viewModel.openAddSheet(
                                AddSheetRequest(RuleParser.ManualTab.BUY, editBuyItem = buy)
                            )
                        },
                        onOpenTodo = { todo ->
                            showUniversalSearch = false
                            viewModel.openAddSheet(
                                AddSheetRequest(RuleParser.ManualTab.TODO, editTodo = todo)
                            )
                        },
                        onOpenReminder = { rem ->
                            showUniversalSearch = false
                            viewModel.openAddSheet(
                                AddSheetRequest(RuleParser.ManualTab.REMINDER, editReminder = rem)
                            )
                        },
                        onOpenReward = { offerUi ->
                            showUniversalSearch = false
                            planInitialTab = 3
                            planActiveTab = 3
                            rewardsOverlay.detailOfferId = offerUi.offer.id
                            navController.navigate(XRoutes.PLAN) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                            }
                        },
                        onAskAi = { q ->
                            showUniversalSearch = false
                            viewModel.openAskDataSheet(initialQuery = q, fromComposer = false)
                            viewModel.askYourData(q)
                        }
                    )
                }

                // Global Review Sheet
                state.activeReview?.let { session ->
                    ReviewSheet(
                        session = session,
                        state = state,
                        rewardOffers = rewardsState.allOffersUi,
                        onRefineWithAi = { viewModel.forceRefineReviewWithAi() },
                        onUpdateCommands = { viewModel.updateReviewCommands(it) },
                        onConfirm = { viewModel.confirmReview() },
                        onDiscardAll = { viewModel.discardReviewAll() },
                        onKeepForLater = { viewModel.dismissReviewKeepForLater() },
                        onFileManually = { viewModel.fileInboxManually(session.inboxItem) },
                        onEditAndRetry = { newText -> viewModel.retryInboxItem(session.inboxItem.id, newText) },
                        onCreateCategoryQuick = { name, kind, cb -> viewModel.createCategoryQuick(name, kind, onCreated = cb) },
                        onCreatePersonQuick = { name, cb -> viewModel.createPerson(name, onCreated = cb) }
                    )
                }

                // Global Ask Your Data AI Sheet (AI-06)
                if (state.showAskDataSheet) {
                    AskYourDataSheet(
                        initialQuery = state.askDataInitialQuery,
                        fromComposer = state.askDataFromComposer,
                        isLoading = state.askDataLoading,
                        answer = state.askDataAnswer,
                        errorMessage = state.askDataError,
                        onAsk = { q -> viewModel.askYourData(q) },
                        onNavigateRoute = { route ->
                            viewModel.closeAskDataSheet()
                            val target = when (route.lowercase()) {
                                "money" -> XRoutes.MONEY
                                "people" -> XRoutes.PEOPLE
                                "rewards" -> {
                                    planInitialTab = 3
                                    planActiveTab = 3
                                    XRoutes.PLAN
                                }
                                "plan" -> {
                                    planInitialTab = 0
                                    XRoutes.PLAN
                                }
                                else -> XRoutes.HOME
                            }
                            navController.navigate(target) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                            }
                        },
                        onLogAsEntry = { raw -> viewModel.submitQuestionAsEntry(raw) },
                        onDismiss = { viewModel.closeAskDataSheet() }
                    )
                }

                // Global Manual Add / Edit Sheet
                state.activeAddRequest?.let { req ->
                    AddSheet(
                        request = req,
                        state = state,
                        onDismiss = { viewModel.closeAddSheet() },
                        onSaveTransaction = { tx, items, inboxId -> viewModel.saveManualTransaction(tx, items, inboxId) },
                        onSaveLedger = { le, inboxId -> viewModel.saveLedgerEntry(le, inboxId) },
                        onSaveBuy = { buy, inboxId -> viewModel.saveBuyItem(buy, inboxId) },
                        onSaveTodo = { todo, inboxId -> viewModel.saveTodo(todo, inboxId) },
                        onSaveReminder = { rem, inboxId -> viewModel.saveReminder(rem, inboxId) },
                        onCreateCategoryQuick = { name, kind, cb -> viewModel.createCategoryQuick(name, kind, onCreated = cb) },
                        onCreatePersonQuick = { name, cb -> viewModel.createPerson(name, onCreated = cb) }
                    )
                }

                // Global Excel Export Sheet
                if (state.showExportSheet) {
                    ExportExcelSheet(
                        todayEpochDay = state.todayEpochDay,
                        isExporting = state.isExporting,
                        onExport = { s, e -> viewModel.exportExcel(s, e) },
                        onDismiss = { viewModel.openExportSheet(false) }
                    )
                }

                // Global Recurring Reminder Completion Verification Sheet
                state.pendingCompleteReminder?.let { pendingRem ->
                    CompleteRecurringReminderSheet(
                        reminder = pendingRem,
                        onConfirm = { scheduleNext -> viewModel.confirmCompleteRecurringReminder(scheduleNext) },
                        onDismiss = { viewModel.dismissCompleteRecurringReminder() }
                    )
                }

                // Rewards Sheets & Confirmation Dialogs
                RewardsOverlaysHost(
                    controller = rewardsOverlay,
                    state = rewardsState,
                    viewModel = rewardsViewModel
                )

                // First-launch Permissions Setup Sheet
                if (showPermissionsOnboarding &&
                    state.activeReview == null &&
                    state.activeAddRequest == null &&
                    state.pendingCompleteReminder == null &&
                    !state.showExportSheet
                ) {
                    PermissionsOnboardingSheet(
                        onDone = {
                            showPermissionsOnboarding = false
                            viewModel.markPermissionsPromptShown()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun XNavigationRail(
    currentRoute: String,
    onSelect: (String) -> Unit
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .background(if (colors.isGlass) Color(0x88081428) else colors.navBarBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .width(88.dp)
                .fillMaxHeight()
                .padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "xTrack",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = colors.primary,
                modifier = Modifier.padding(bottom = 10.dp)
            )
            bottomTabs.forEach { tab ->
                val selected = currentRoute == tab.route
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            when {
                                selected && colors.isGlass -> Color(0x33FFFFFF)
                                selected -> colors.muted
                                else -> Color.Transparent
                            }
                        )
                        .then(
                            if (selected) Modifier.border(
                                1.dp,
                                if (colors.isGlass) Color(0x88FFFFFF) else colors.border,
                                RoundedCornerShape(14.dp)
                            ) else Modifier
                        )
                        .clickable { onSelect(tab.route) }
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                        .testTag("rail_${tab.route}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = if (selected) tab.filledIcon else tab.outlinedIcon,
                        contentDescription = tab.label,
                        tint = if (selected) colors.foreground else colors.mutedForeground,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) colors.foreground else colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.weight(1f))
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(colors.border)
        )
    }
}

@Composable
private fun XBottomNavBar(
    currentRoute: String,
    onSelect: (String) -> Unit
) {
    val colors = XTheme.colors
    val haptics = LocalHapticFeedback.current
    if (colors.isGlass) {
        val pillShape = RoundedCornerShape(30.dp)
        val glassBarBrush = remember(colors) {
            Brush.linearGradient(
                colors = listOf(
                    Color(0x45FFFFFF),
                    Color(0x24FFFFFF),
                    Color(0x337DD3FC)
                )
            )
        }
        val glassBarBorder = remember(colors) {
            colors.cardBorderBrush ?: Brush.linearGradient(
                listOf(Color(0xB8FFFFFF), Color(0x33FFFFFF))
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(pillShape)
                    .background(Color(0x99081428))
                    .background(glassBarBrush)
                    .border(1.dp, glassBarBorder, pillShape)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                bottomTabs.forEach { tab ->
                    val selected = currentRoute == tab.route
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) Color(0x33FFFFFF) else Color.Transparent,
                        animationSpec = tween(180),
                        label = "nav_glass_pill"
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.08f else 1f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 480f),
                        label = "nav_glass_scale"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(CircleShape)
                            .background(pillColor)
                            .then(
                                if (selected) Modifier.border(0.75.dp, Color(0x88FFFFFF), CircleShape)
                                else Modifier
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(bounded = false, radius = 34.dp),
                                onClick = {
                                    if (!selected) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    onSelect(tab.route)
                                }
                            )
                            .padding(vertical = 4.dp)
                            .testTag("nav_${tab.route}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = if (selected) tab.filledIcon else tab.outlinedIcon,
                            contentDescription = tab.label,
                            tint = if (selected) colors.foreground else colors.mutedForeground,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                        )
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) colors.foreground else colors.mutedForeground,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.navBarBackground)
            .navigationBarsPadding()
    ) {
        XSeparator()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            bottomTabs.forEach { tab ->
                val selected = currentRoute == tab.route
                val pillBg by animateColorAsState(
                    targetValue = if (selected) colors.muted else Color.Transparent,
                    animationSpec = tween(180),
                    label = "nav_pill"
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.08f else 1f,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 480f),
                    label = "nav_scale"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = false, radius = 34.dp),
                            onClick = {
                                if (!selected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onSelect(tab.route)
                            }
                        )
                        .padding(vertical = 4.dp)
                        .testTag("nav_${tab.route}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(pillBg)
                            .then(
                                if (selected) Modifier.border(1.dp, colors.border, CircleShape) else Modifier
                            )
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (selected) tab.filledIcon else tab.outlinedIcon,
                            contentDescription = tab.label,
                            tint = if (selected) colors.foreground else colors.mutedForeground,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                        )
                    }
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) colors.foreground else colors.mutedForeground,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
