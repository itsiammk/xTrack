package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PeopleOutline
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
import com.example.R
import com.example.ai.RuleParser
import com.example.domain.SmartNudgeKind
import com.example.domain.util.MoneyUtils
import com.example.platform.SmsCatchUpWorker
import com.example.platform.SmsPermissionHelper
import com.example.rewards.RewardToastEvent
import com.example.rewards.RewardsOverlaysHost
import com.example.rewards.RewardsViewModel
import com.example.rewards.rememberRewardsOverlayController
import com.example.ui.components.LocalHostImeBottomPx
import com.example.ui.components.LocalHostNavBarBottomPx
import com.example.ui.components.UniversalSearchSheet
import com.example.ui.components.XSeparator
import com.example.ui.components.XToastHost
import com.example.ui.components.XToastState
import com.example.ui.components.rememberEffectiveOverlayBottomInsets
import com.example.ui.screens.AddSheet
import com.example.ui.screens.AskYourDataSheet
import com.example.ui.screens.AutoCaptureScreen
import com.example.ui.screens.CompleteRecurringReminderSheet
import com.example.ui.screens.CooldownActionDialog
import com.example.ui.screens.ExportExcelSheet
import com.example.ui.screens.HistoricalSmsImportSheet
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InboxScreen
import com.example.ui.screens.LockScreen
import com.example.ui.screens.MoneyScreen
import com.example.ui.screens.PeopleScreen
import com.example.ui.screens.PerksScreen
import com.example.ui.screens.PermissionsOnboardingSheet
import com.example.ui.screens.PlanScreen
import com.example.ui.screens.ReviewSheet
import com.example.ui.screens.SalaryResetModal
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SourceSmsViewerSheet
import com.example.ui.screens.SubscriptionRadarSheet
import com.example.ui.screens.WeeklyResetSheet
import com.example.ui.screens.rememberLivePermissionStatus
import androidx.compose.runtime.CompositionLocalProvider
import com.example.ui.components.rememberXHaptics
import com.example.ui.theme.LocalPrivacyMasked
import com.example.ui.theme.LocalTogglePrivacyMasked
import com.example.ui.theme.XTheme
import com.example.ui.theme.XThemeBackdrop
import com.example.ui.theme.XTrackTheme

private fun tabIndexForRoute(route: String?): Int? = when (route) {
    XRoutes.HOME -> 0
    XRoutes.MONEY -> 1
    XRoutes.PEOPLE -> 2
    XRoutes.PERKS -> 3
    else -> null
}

object XRoutes {
    const val HOME = "home"
    const val MONEY = "money"
    const val PEOPLE = "people"
    const val PERKS = "perks"
    const val PLAN = "plan"
    const val SETTINGS = "settings"
    const val INBOX = "inbox"
    const val AUTO_CAPTURE = "auto_capture"
}

private data class BottomTab(
    val route: String,
    val label: String,
    val outlinedIcon: ImageVector,
    val filledIcon: ImageVector
)

private val bottomTabs = listOf(
    BottomTab(XRoutes.HOME, "Today", Icons.Outlined.Home, Icons.Filled.Home),
    BottomTab(XRoutes.MONEY, "Money", Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet),
    BottomTab(XRoutes.PEOPLE, "People", Icons.Outlined.PeopleOutline, Icons.Filled.People),
    BottomTab(XRoutes.PERKS, "Perks", Icons.Outlined.CardGiftcard, Icons.Filled.CardGiftcard)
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
    pendingDeepLinkAutoCapture: Boolean = false,
    pendingDeepLinkReminderId: Long?,
    pendingSharedText: String? = null,
    pendingSharedImageUri: Uri? = null,
    pendingSharedImageHint: String? = null,
    pendingTriggerVoiceBrainDump: Boolean = false,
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
    var triggerVoiceNonce by remember { mutableIntStateOf(0) }
    val (permStatus, _) = rememberLivePermissionStatus()
    var showPermissionsOnboarding by rememberSaveable { mutableStateOf(false) }

    val receiptPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.submitReceiptImage(uri)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val lastCatchUpAtRef = remember { mutableStateOf(0L) }
    DisposableEffect(lifecycleOwner, rewardsViewModel, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                rewardsViewModel.refreshToday()
                viewModel.onAppResume()
                val now = System.currentTimeMillis()
                if (state.prefs.smsAutoCaptureEnabled &&
                    now - lastCatchUpAtRef.value > 5 * 60_000L &&
                    SmsPermissionHelper.readStatus(context).readSms
                ) {
                    lastCatchUpAtRef.value = now
                    SmsCatchUpWorker.enqueueNow(context)
                }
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
        pendingDeepLinkAutoCapture,
        pendingDeepLinkReminderId,
        pendingSharedText,
        pendingSharedImageUri,
        pendingTriggerVoiceBrainDump,
        isLocked
    ) {
        if (!isLocked) {
            if (pendingSharedImageUri != null) {
                viewModel.submitReceiptImage(pendingSharedImageUri, pendingSharedImageHint.orEmpty())
                onDeepLinksConsumed()
            } else if (!pendingSharedText.isNullOrBlank()) {
                viewModel.submitSharedTextOrLink(pendingSharedText)
                onDeepLinksConsumed()
            } else if (pendingTriggerVoiceBrainDump) {
                navController.navigate(XRoutes.HOME) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                }
                triggerVoiceNonce++
                onDeepLinksConsumed()
            } else if (pendingDeepLinkInbox) {
                navController.navigate(XRoutes.INBOX) { launchSingleTop = true }
                onDeepLinksConsumed()
            } else if (pendingDeepLinkAutoCapture) {
                navController.navigate(XRoutes.AUTO_CAPTURE) { launchSingleTop = true }
                onDeepLinksConsumed()
            } else if (pendingDeepLinkRewards) {
                navController.navigate(XRoutes.PERKS) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                }
                onDeepLinksConsumed()
            } else if (pendingDeepLinkPlan) {
                planInitialTab = 2
                planActiveTab = 2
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
        appColorTheme = state.prefs.appColorTheme,
        colorThemeMode = state.prefs.colorThemeMode,
        appFont = state.prefs.appFont,
        appFontSize = state.prefs.appFontSize
    ) {
        if (isLocked) {
            LockScreen(errorMessage = lockError, onUnlockClick = onRequestUnlock)
            return@XTrackTheme
        }

        val colors = XTheme.colors
        val dimens = XTheme.dimens
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: XRoutes.HOME
        val showNavChrome = currentRoute !in setOf(XRoutes.INBOX, XRoutes.AUTO_CAPTURE, XRoutes.SETTINGS)
        val showFab = currentRoute in setOf(XRoutes.HOME, XRoutes.MONEY, XRoutes.PEOPLE, XRoutes.PLAN, XRoutes.PERKS)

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

        val openSettings: () -> Unit = {
            navController.navigate(XRoutes.SETTINGS) { launchSingleTop = true }
        }

        var privacyMasked by rememberSaveable { mutableStateOf(false) }

        CompositionLocalProvider(
            LocalPrivacyMasked provides privacyMasked,
            LocalTogglePrivacyMasked provides { privacyMasked = !privacyMasked }
        ) {
        XThemeBackdrop {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWideScreen = maxWidth >= 600.dp
                val density = LocalDensity.current
                val hostComposeImePx = WindowInsets.ime.getBottom(density)
                val hostComposeNavPx = WindowInsets.navigationBars.getBottom(density)
                val (effectiveHostBottomPx, isImeVisible) = rememberEffectiveOverlayBottomInsets()
                val fallbackHostExtraBottomDp = with(density) {
                    (effectiveHostBottomPx - maxOf(hostComposeImePx, hostComposeNavPx)).coerceAtLeast(0).toDp()
                }

                CompositionLocalProvider(
                    LocalHostImeBottomPx provides hostComposeImePx,
                    LocalHostNavBarBottomPx provides hostComposeNavPx
                ) {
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
                            if (!isWideScreen && showNavChrome && !isImeVisible) {
                                XBottomNavBar(
                                    currentRoute = currentRoute,
                                    onSelect = ::navigateTopLevel
                                )
                            }
                        },
                        floatingActionButton = {
                            if (showFab && !isImeVisible) {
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
                                            XRoutes.PERKS -> {
                                                rewardsOverlay.showFabMenu = true
                                            }
                                            XRoutes.PLAN -> {
                                                val tab = when (planActiveTab) {
                                                    1 -> RuleParser.ManualTab.TODO
                                                    2 -> RuleParser.ManualTab.REMINDER
                                                    else -> RuleParser.ManualTab.BUY
                                                }
                                                viewModel.openAddSheet(AddSheetRequest(initialTab = tab))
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
                                    modifier = Modifier
                                        .size(dimens.fabSize)
                                        .testTag("fab_add")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "Add entry",
                                        modifier = Modifier.size(dimens.iconLg)
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        NavHost(
                            navController = navController,
                            startDestination = XRoutes.HOME,
                            enterTransition = {
                                val fromIdx = tabIndexForRoute(initialState.destination.route)
                                val toIdx = tabIndexForRoute(targetState.destination.route)
                                if (fromIdx != null && toIdx != null && fromIdx != toIdx) {
                                    val dir = if (toIdx > fromIdx) 1 else -1
                                    slideInHorizontally(tween(240)) { it / 14 * dir } + fadeIn(tween(220))
                                } else {
                                    fadeIn(tween(180)) + scaleIn(initialScale = 0.985f, animationSpec = tween(180))
                                }
                            },
                            exitTransition = {
                                val fromIdx = tabIndexForRoute(initialState.destination.route)
                                val toIdx = tabIndexForRoute(targetState.destination.route)
                                if (fromIdx != null && toIdx != null && fromIdx != toIdx) {
                                    val dir = if (toIdx > fromIdx) -1 else 1
                                    slideOutHorizontally(tween(200)) { it / 18 * dir } + fadeOut(tween(160))
                                } else {
                                    fadeOut(tween(150))
                                }
                            },
                            popEnterTransition = {
                                val fromIdx = tabIndexForRoute(initialState.destination.route)
                                val toIdx = tabIndexForRoute(targetState.destination.route)
                                if (fromIdx != null && toIdx != null && fromIdx != toIdx) {
                                    val dir = if (toIdx > fromIdx) 1 else -1
                                    slideInHorizontally(tween(240)) { it / 14 * dir } + fadeIn(tween(220))
                                } else {
                                    fadeIn(tween(180)) + scaleIn(initialScale = 0.985f, animationSpec = tween(180))
                                }
                            },
                            popExitTransition = {
                                val fromIdx = tabIndexForRoute(initialState.destination.route)
                                val toIdx = tabIndexForRoute(targetState.destination.route)
                                if (fromIdx != null && toIdx != null && fromIdx != toIdx) {
                                    val dir = if (toIdx > fromIdx) -1 else 1
                                    slideOutHorizontally(tween(200)) { it / 18 * dir } + fadeOut(tween(160))
                                } else {
                                    fadeOut(tween(150))
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(innerPadding)
                                .consumeWindowInsets(innerPadding)
                                .imePadding()
                                .padding(bottom = fallbackHostExtraBottomDp)
                        ) {
                            composable(XRoutes.HOME) {
                                HomeScreen(
                                    state = state,
                                    onOpenInbox = { navController.navigate(XRoutes.INBOX) { launchSingleTop = true } },
                                    onOpenSearch = { showUniversalSearch = true },
                                    onOpenSettings = openSettings,
                                    onSubmitComposer = { txt, isVoice -> viewModel.submitComposer(txt, isVoice) },
                                    onAskAiDirect = { q ->
                                        viewModel.openAskDataSheet(initialQuery = q, fromComposer = true)
                                        viewModel.askYourData(q)
                                    },
                                    onPickReceiptImage = {
                                        receiptPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onToggleVoiceLanguage = { viewModel.setVoiceLanguageTag(it) },
                                    triggerVoiceNonce = triggerVoiceNonce,
                                    onOpenAskAi = { viewModel.openAskDataSheet() },
                                    onOpenAdd = { viewModel.openAddSheet(it) },
                                    onToggleReminder = { viewModel.toggleReminder(it) },
                                    onSnoozeReminder = { rem, day, time24h ->
                                        viewModel.snoozeReminderQuick(rem, day, time24h)
                                    },
                                    onToggleTodo = { viewModel.toggleTodo(it) },
                                    onToggleBuy = { viewModel.toggleBuyItem(it) },
                                    onOpenCooldownDialog = { viewModel.openCooldownDialog(it) },
                                    onNudgeAction = { nudge ->
                                        when (nudge.kind) {
                                            SmartNudgeKind.SALARY_RESET -> viewModel.openSalaryResetModal()
                                            SmartNudgeKind.WEEKLY_RESET -> viewModel.openWeeklyResetSheet()
                                            SmartNudgeKind.SUBSCRIPTION_RADAR -> viewModel.openSubscriptionRadarSheet()
                                            SmartNudgeKind.EXPIRY_RESCUE -> {
                                                nudge.relatedId?.let { rewardsOverlay.detailOfferId = it }
                                                navigateTopLevel(XRoutes.PERKS)
                                            }
                                            SmartNudgeKind.SMS_INBOX_READY -> {
                                                navController.navigate(XRoutes.INBOX) { launchSingleTop = true }
                                            }
                                            SmartNudgeKind.GHOST_MONEY_PAYDAY -> {
                                                viewModel.selectPerson(nudge.relatedId)
                                                navigateTopLevel(XRoutes.PEOPLE)
                                            }
                                            SmartNudgeKind.COOLING_OFF_READY -> {
                                                state.buyItems.firstOrNull { it.id == nudge.relatedId }
                                                    ?.let { viewModel.openCooldownDialog(it) }
                                            }
                                        }
                                    },
                                    onDismissNudge = { viewModel.dismissSmartNudge(it) },
                                    canScheduleExactAlarms = viewModel.canScheduleExactAlarms(),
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
                                    onOpenMoney = { navigateTopLevel(XRoutes.MONEY) },
                                    onOpenMoneyDrilldown = { subTab, dayFilter, typeFilter ->
                                        viewModel.requestMoneyView(
                                            subTab = subTab,
                                            dayFilter = dayFilter,
                                            typeFilter = typeFilter
                                        )
                                        navigateTopLevel(XRoutes.MONEY)
                                    },
                                    onDuplicateTransaction = { tx, items -> viewModel.duplicateTransaction(tx, items) },
                                    onDeleteTransaction = { txId -> viewModel.deleteTransaction(txId) },
                                    onViewSourceSms = { smsId -> viewModel.openSourceSmsById(smsId) },
                                    onSaveMinBalanceBuffer = { viewModel.setMinBalanceBufferPaise(it) },
                                    onUpdateHomeLayoutOrder = { viewModel.setHomeLayoutOrder(it) },
                                    onToggleHomeSectionVisible = { section, visible -> viewModel.toggleHomeSectionVisibility(section, visible) },
                                    onSelectHomeSummaryMetric = { viewModel.setHomePreferredSummaryMetric(it) },
                                    onSelectHomeRecentTxCount = { viewModel.setHomeRecentTxCount(it) },
                                    onResetHomeLayout = { viewModel.resetHomeLayoutToDefault() },
                                    onToast = { viewModel.emitToast(it) },
                                    expiringRewards = rewardsState.homeExpiringSummaries,
                                    onOpenRewards = { navigateTopLevel(XRoutes.PERKS) }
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
                                    onConfirmSmsQuick = { viewModel.confirmSmsInboxQuick(it.id) },
                                    onBulkApproveSms = { viewModel.bulkApproveSmsInbox(it) },
                                    onNetRefundSms = { item, origTxId -> viewModel.netRefundInboxItem(item.id, origTxId) },
                                    onResolveSmsP2p = { item, choice -> viewModel.resolveSmsP2pChoice(item.id, choice) },
                                    onLinkUnknownSmsAccount = { item, accId, newName, newType, last4 ->
                                        viewModel.resolveSmsUnknownAccount(item.id, accId, newName, newType, last4)
                                    },
                                    onRetryItem = { viewModel.retryInboxItem(it) },
                                    onRetryAll = { viewModel.retryAllWaiting() },
                                    onFileManually = { viewModel.fileInboxManually(it) },
                                    onDeleteItem = { viewModel.deleteInboxItem(it) },
                                    onDeleteItemsBulk = { viewModel.deleteInboxItems(it) }
                                )
                            }

                            composable(XRoutes.MONEY) {
                                MoneyScreen(
                                    state = state,
                                    onOpenExport = { viewModel.openExportSheet(true) },
                                    onOpenSettings = openSettings,
                                    onOpenSubscriptionRadar = { viewModel.openSubscriptionRadarSheet() },
                                    onRefreshMonthlyBrief = { viewModel.refreshMonthlyBrief() },
                                    onOpenAdd = { viewModel.openAddSheet(it) },
                                    onDeleteTransaction = { viewModel.deleteTransaction(it) },
                                    onDuplicateTransaction = { tx, items -> viewModel.duplicateTransaction(tx, items) },
                                    onSetBudget = { cid, limit -> viewModel.setBudget(cid, limit) },
                                    onSaveAccount = { viewModel.saveAccount(it) },
                                    onClearExternalAccountFilter = { viewModel.setMoneyAccountFilter(null) },
                                    onClearMoneyNavRequest = { viewModel.clearMoneyNavRequest() },
                                    onViewSourceSms = { viewModel.openSourceSmsById(it) }
                                )
                            }

                            composable(XRoutes.PEOPLE) {
                                PeopleScreen(
                                    state = state,
                                    showAddPersonTrigger = showAddPersonSheet,
                                    onDismissAddPerson = { showAddPersonSheet = false },
                                    onOpenSettings = openSettings,
                                    onSelectPerson = { viewModel.selectPerson(it) },
                                    onCreatePerson = { name, aliases -> viewModel.createPerson(name, aliases) },
                                    onUpdatePerson = { person, name, aliases -> viewModel.updatePerson(person, name, aliases) },
                                    onDeletePerson = { person -> viewModel.deletePerson(person) },
                                    onOpenAddLedger = { viewModel.openAddSheet(it) },
                                    onSaveLedgerEntry = { viewModel.saveLedgerEntry(it, null) },
                                    onDeleteLedgerEntry = { viewModel.deleteLedgerEntry(it) }
                                )
                            }

                            composable(XRoutes.PERKS) {
                                PerksScreen(
                                    rewardsState = rewardsState,
                                    rewardsOverlay = rewardsOverlay,
                                    milestoneHints = state.cardMilestoneHints,
                                    onSelectRewardFilter = { rewardsViewModel.setFilter(it) },
                                    onMoveRewardAccount = { id, delta -> rewardsViewModel.moveAccount(id, delta) },
                                    onDecryptRewardCode = { rewardsViewModel.decryptCode(it) },
                                    onToggleRewardCodeUsed = { r, used -> rewardsViewModel.setCodeUsed(r, used) },
                                    onRewardToast = { rewardsViewModel.emitToast(it) },
                                    onOpenSettings = openSettings
                                )
                            }

                            composable(XRoutes.PLAN) {
                                PlanScreen(
                                    state = state,
                                    initialTab = planInitialTab,
                                    canScheduleExactAlarms = viewModel.canScheduleExactAlarms(),
                                    onOpenSettings = openSettings,
                                    onOpenPerks = { navigateTopLevel(XRoutes.PERKS) },
                                    onOpenCooldownDialog = { viewModel.openCooldownDialog(it) },
                                    onOpenAdd = { viewModel.openAddSheet(it) },
                                    onToggleBuy = { viewModel.toggleBuyItem(it) },
                                    onDeleteBuy = { viewModel.deleteBuyItem(it) },
                                    onQuickAddBuy = { name, dueType -> viewModel.quickAddBuyItem(name, dueType) },
                                    onToggleTodo = { viewModel.toggleTodo(it) },
                                    onDeleteTodo = { viewModel.deleteTodo(it) },
                                    onQuickAddTodo = { title, dueDay -> viewModel.quickAddTodo(title, dueDay) },
                                    onToggleReminder = { viewModel.toggleReminder(it) },
                                    onDeleteReminder = { viewModel.deleteReminder(it) },
                                    onTabChanged = { planActiveTab = it }
                                )
                            }

                            composable(XRoutes.SETTINGS) {
                                SettingsScreen(
                                    state = state,
                                    hasNotificationPermission = viewModel.hasNotificationPermission(),
                                    canScheduleExactAlarms = viewModel.canScheduleExactAlarms(),
                                    onBack = { navController.popBackStack() },
                                    onSetThemeMode = { viewModel.setThemeMode(it) },
                                    onSetAppColorTheme = { viewModel.setAppColorTheme(it) },
                                    onSetColorThemeMode = { viewModel.setColorThemeMode(it) },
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
                                    onSetOfflineOnlyMode = { viewModel.setOfflineOnlyMode(it) },
                                    onSetMonthlyIncomeHintPaise = { viewModel.setMonthlyIncomeHintPaise(it) },
                                    onSetAiModelTier = { viewModel.setAiModelTier(it) },
                                    onSetCustomAiModelId = { viewModel.setCustomAiModelId(it) },
                                    onTestGeminiApiKey = { viewModel.testGeminiApiKey(it) },
                                    onClearApiKeyTestResult = { viewModel.clearApiKeyTestResult() },
                                    onRetryWaiting = { viewModel.retryAllWaiting() },
                                    onOpenExportExcel = { viewModel.openExportSheet(true) },
                                    onExportJson = { includeCodes, passphrase -> viewModel.exportJsonBackup(includeCodes, passphrase) },
                                    onImportJson = { raw, replace, passphrase -> viewModel.importJsonBackup(raw, replace, passphrase) },
                                    onSaveAccount = { viewModel.saveAccount(it) },
                                    onArchiveOrDeleteAccount = { viewModel.archiveOrDeleteAccount(it) },
                                    onSaveCategory = { viewModel.saveCategory(it) },
                                    onDeleteCategory = { cat, reassign -> viewModel.deleteOrReassignCategory(cat, reassign) },
                                    onToggleRecurringRule = { viewModel.toggleRecurringRule(it) },
                                    onDeleteRecurringRule = { viewModel.deleteRecurringRule(it) },
                                    onOpenAutoCapture = {
                                        navController.navigate(XRoutes.AUTO_CAPTURE) { launchSingleTop = true }
                                    },
                                    onToast = { viewModel.emitToast(it) }
                                )
                            }

                            composable(
                                route = XRoutes.AUTO_CAPTURE,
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
                                AutoCaptureScreen(
                                    state = state,
                                    onBack = { navController.popBackStack() },
                                    onSetEnabled = { viewModel.setSmsAutoCaptureEnabled(it) },
                                    onSetThreshold = { viewModel.setSmsAutoSaveThreshold(it) },
                                    onToggleTrackedSender = { viewModel.toggleTrackedSender(it) },
                                    onAddTrackedSender = { pat, lbl -> viewModel.addCustomTrackedSender(pat, lbl) },
                                    onRemoveTrackedSender = { viewModel.removeTrackedSender(it) },
                                    onUndoAutoSaved = { viewModel.undoAutoSavedSmsTx(it) },
                                    onOpenTransaction = { tx ->
                                        val items = state.expenseItems.filter { it.transactionId == tx.id }
                                        viewModel.openAddSheet(
                                            AddSheetRequest(editTransaction = tx, editTransactionItems = items)
                                        )
                                    },
                                    onViewSourceSms = { viewModel.openSourceSmsById(it) },
                                    onOpenInbox = {
                                        navController.navigate(XRoutes.INBOX) { launchSingleTop = true }
                                    },
                                    onOpenHistoricalImport = {
                                        viewModel.openHistoricalSmsScan()
                                     },
                                    onWipeRawSms = { viewModel.wipeRawSmsHistory() },
                                    onDeleteMerchantRule = { viewModel.deleteMerchantMemory(it) },
                                    onDeleteEditRule = { viewModel.deleteSmsEditRule(it) },
                                    onUpdateEditRule = { viewModel.updateSmsEditRule(it) },
                                    onDeleteTransactionsBulk = { viewModel.deleteSmsTransactionsBulk(it) },
                                    onDeleteRulesBulk = { ruleIds, merchantKeys ->
                                        viewModel.deleteSmsRulesBulk(ruleIds, merchantKeys)
                                    },
                                    onRescueDroppedSms = { viewModel.rescueDroppedSms(it) },
                                    onRunCatchUpNow = { viewModel.runSmsCatchUpNow() },
                                    onParsePreviewForTester = { sender, body ->
                                        viewModel.parsePreviewForTester(sender, body)
                                    },
                                    onSetTemplateEnabled = { id, enabled -> viewModel.setTemplateEnabled(id, enabled) },
                                    onDeleteTemplate = { viewModel.deleteTemplate(it) },
                                    onSetNotificationCaptureEnabled = { viewModel.setSmsNotificationCaptureEnabled(it) },
                                    onToggleNotificationAllowlistPackage = { viewModel.toggleNotificationAllowlistPackage(it) }
                                )
                            }
                        }
                    }
                }

                // Floating Sonner-style Toast host above bottom bar / keyboard
                XToastHost(
                    toastState = toastState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                        .padding(
                            bottom = fallbackHostExtraBottomDp + when {
                                isImeVisible -> 12.dp
                                !isWideScreen && showNavChrome -> 82.dp
                                else -> 20.dp
                            }
                        )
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
                            rewardsOverlay.detailOfferId = offerUi.offer.id
                            navigateTopLevel(XRoutes.PERKS)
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
                        onConfirm = { scope -> viewModel.confirmReview(scope) },
                        onNetRefund = { origTxId -> viewModel.netRefundInboxItem(session.inboxItem.id, origTxId) },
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
                                "rewards", "perks" -> XRoutes.PERKS
                                "plan" -> {
                                    planInitialTab = 0
                                    XRoutes.PLAN
                                }
                                else -> XRoutes.HOME
                            }
                            navigateTopLevel(target)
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

                // Source SMS viewer sheet
                state.viewingSourceSms?.let { rawSms ->
                    SourceSmsViewerSheet(
                        sms = rawSms,
                        onDismiss = { viewModel.dismissSourceSmsPreview() }
                    )
                }

                // Historical SMS Import Sheet
                if (state.showHistoricalScanSheet) {
                    HistoricalSmsImportSheet(
                        todayEpochDay = state.todayEpochDay,
                        isOnline = state.isOnline,
                        isScanningPreview = state.isScanningHistoricalPreview,
                        preview = state.historicalScanPreview,
                        progress = state.historicalScanProgress,
                        errorMessage = state.historicalScanError,
                        onPreview = { months -> viewModel.previewHistoricalSms(months) },
                        onPreviewCustomRange = { startDay, endDay ->
                            viewModel.previewHistoricalSmsCustom(startDay, endDay)
                        },
                        onPreviewCustomDateTimeRange = { startMillis, endMillis ->
                            viewModel.previewHistoricalSmsCustomDateTime(startMillis, endMillis)
                        },
                        onStartImport = { allowAi -> viewModel.startHistoricalSmsImport(allowAi) },
                        onCancelScan = { viewModel.cancelHistoricalSmsScan() },
                        onResetPreview = { viewModel.resetHistoricalSmsPreview() },
                        onOpenInbox = {
                            viewModel.closeHistoricalSmsScan()
                            navController.navigate(XRoutes.INBOX) { launchSingleTop = true }
                        },
                        onDismiss = { viewModel.closeHistoricalSmsScan() }
                    )
                }

                // Smart Behavioral Modals & Dialogs
                val salaryCandidate = state.salaryResetCandidate
                if (state.showSalaryResetModal && salaryCandidate != null) {
                    SalaryResetModal(
                        candidate = salaryCandidate,
                        activeAccounts = state.activeAccounts,
                        accountBalances = state.accountBalances,
                        budgets = state.budgets,
                        categories = state.categories,
                        onComplete = { settleAmt, fromId, cardId ->
                            viewModel.completeSalaryReset(settleAmt, fromId, cardId)
                        },
                        onDismiss = { viewModel.dismissSalaryResetModal() }
                    )
                }

                val weeklySummary = state.weeklyResetSummary
                if (state.showWeeklyResetSheet && weeklySummary != null) {
                    WeeklyResetSheet(
                        summary = weeklySummary,
                        onOpenInbox = { navController.navigate(XRoutes.INBOX) { launchSingleTop = true } },
                        onOpenPeople = { navigateTopLevel(XRoutes.PEOPLE) },
                        onOpenPerks = { navigateTopLevel(XRoutes.PERKS) },
                        onOpenPlan = {
                            planInitialTab = 1
                            planActiveTab = 1
                            navController.navigate(XRoutes.PLAN) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                            }
                        },
                        onComplete = { viewModel.completeWeeklyReset() },
                        onDismiss = { viewModel.dismissWeeklyResetSheet() }
                    )
                }

                if (state.showSubscriptionRadarSheet) {
                    SubscriptionRadarSheet(
                        items = state.subscriptionRadar,
                        onOpenTransactionSearch = { _ ->
                            viewModel.requestMoneyView(subTab = 0)
                            navigateTopLevel(XRoutes.MONEY)
                        },
                        onDismiss = { viewModel.dismissSubscriptionRadarSheet() }
                    )
                }

                state.activeCooldownItem?.let { item ->
                    CooldownActionDialog(
                        item = item,
                        monthlyIncomeHintPaise = state.prefs.monthlyIncomeHintPaise,
                        onKeepWaiting = { viewModel.toggleBuyCoolingOff(item, true) },
                        onBoughtNow = {
                            viewModel.dismissCooldownDialog()
                            viewModel.openAddSheet(
                                AddSheetRequest(
                                    initialTab = RuleParser.ManualTab.EXPENSE,
                                    prefill = RuleParser.ManualPrefill(
                                        tab = RuleParser.ManualTab.EXPENSE,
                                        amountText = item.estimatedPricePaise?.takeIf { it > 0L }
                                            ?.let { MoneyUtils.formatRupeesPlain(it) }
                                            .orEmpty(),
                                        titleOrNote = item.name
                                    )
                                )
                            )
                        },
                        onSkipAndSave = {
                            viewModel.dismissCooldownDialog()
                            viewModel.deleteBuyItem(item)
                            val savedStr = item.estimatedPricePaise?.takeIf { it > 0L }
                                ?.let { " " + MoneyUtils.formatInr(it) }
                                .orEmpty()
                            viewModel.emitToast("Skipped! Kept$savedStr in your pocket.")
                        },
                        onDismiss = { viewModel.dismissCooldownDialog() }
                    )
                }

                // First-launch Permissions Setup Sheet
                if (showPermissionsOnboarding &&
                    state.activeReview == null &&
                    state.activeAddRequest == null &&
                    state.pendingCompleteReminder == null &&
                    !state.showExportSheet &&
                    !state.showHistoricalScanSheet &&
                    !state.showSalaryResetModal &&
                    !state.showWeeklyResetSheet &&
                    !state.showSubscriptionRadarSheet &&
                    state.activeCooldownItem == null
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
    }
}

@Composable
private fun XNavigationRail(
    currentRoute: String,
    onSelect: (String) -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val railItemShape = RoundedCornerShape(dimens.cardRadius)
    val logoShape = RoundedCornerShape(dimens.chipRadius)
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .background(if (colors.isGlass) Color(0x88081428) else colors.navBarBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .width(dimens.navRailWidth)
                .fillMaxHeight()
                .padding(vertical = dimens.cardPaddingLg, horizontal = dimens.itemSpacing),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(dimens.itemSpacing)
        ) {
            Box(
                modifier = Modifier
                    .size(dimens.headerLogoSize)
                    .clip(logoShape)
                    .border(1.dp, colors.border, logoShape)
            ) {
                Image(
                    painter = painterResource(R.drawable.xtrack_logo_mark_1796919118629),
                    contentDescription = "xTrack app logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Text(
                text = "xTrack",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = colors.primary,
                maxLines = 1,
                modifier = Modifier.padding(bottom = dimens.tightSpacing)
            )
            val railHaptics = rememberXHaptics()
            bottomTabs.forEach { tab ->
                val selected = currentRoute == tab.route
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = (54f * dimens.scale).coerceAtLeast(48f).dp)
                        .clip(railItemShape)
                        .background(
                            when {
                                selected && colors.isGlass -> Color(0x33FFFFFF)
                                selected && colors.isFlatTheme -> colors.primary.copy(alpha = 0.14f)
                                selected -> colors.muted
                                else -> Color.Transparent
                            }
                        )
                        .then(
                            if (selected) Modifier.border(
                                1.dp,
                                when {
                                    colors.isGlass -> Color(0x88FFFFFF)
                                    colors.isFlatTheme -> colors.primary.copy(alpha = 0.35f)
                                    else -> colors.border
                                },
                                railItemShape
                            ) else Modifier
                        )
                        .clickable {
                            if (!selected) railHaptics.tick()
                            onSelect(tab.route)
                        }
                        .padding(vertical = dimens.itemSpacing, horizontal = dimens.tightSpacing)
                        .testTag("rail_${tab.route}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy((3f * dimens.scale).dp)
                ) {
                    val activeTint = if (colors.isFlatTheme) colors.primary else colors.foreground
                    Icon(
                        imageVector = if (selected) tab.filledIcon else tab.outlinedIcon,
                        contentDescription = tab.label,
                        tint = if (selected) activeTint else colors.mutedForeground,
                        modifier = Modifier.size(dimens.iconMd)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) activeTint else colors.mutedForeground,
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
    val dimens = XTheme.dimens
    val haptics = rememberXHaptics()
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
                .padding(horizontal = dimens.cardPadding, vertical = (6f * dimens.scale).dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dimens.navBarHeight)
                    .clip(pillShape)
                    .background(Color(0x99081428))
                    .background(glassBarBrush)
                    .border(1.dp, glassBarBorder, pillShape)
                    .padding(horizontal = (6f * dimens.scale).dp),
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
                                        haptics.tick()
                                    }
                                    onSelect(tab.route)
                                }
                            )
                            .padding(vertical = dimens.tightSpacing)
                            .testTag("nav_${tab.route}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy((2f * dimens.scale).dp)
                    ) {
                        Icon(
                            imageVector = if (selected) tab.filledIcon else tab.outlinedIcon,
                            contentDescription = tab.label,
                            tint = if (selected) colors.foreground else colors.mutedForeground,
                            modifier = Modifier
                                .size(dimens.iconMd)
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
                .height(dimens.navBarHeight)
                .padding(horizontal = (6f * dimens.scale).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            bottomTabs.forEach { tab ->
                val selected = currentRoute == tab.route
                val pillBg by animateColorAsState(
                    targetValue = when {
                        selected && colors.isFlatTheme -> colors.primary.copy(alpha = 0.14f)
                        selected -> colors.muted
                        else -> Color.Transparent
                    },
                    animationSpec = tween(180),
                    label = "nav_pill"
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.08f else 1f,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 480f),
                    label = "nav_scale"
                )
                val activeTint = if (colors.isFlatTheme) colors.primary else colors.foreground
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
                                    haptics.tick()
                                }
                                onSelect(tab.route)
                            }
                        )
                        .padding(vertical = dimens.tightSpacing)
                        .testTag("nav_${tab.route}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy((2f * dimens.scale).dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(pillBg)
                            .then(
                                when {
                                    selected && colors.isFlatTheme -> Modifier.border(1.dp, colors.primary.copy(alpha = 0.32f), CircleShape)
                                    selected -> Modifier.border(1.dp, colors.border, CircleShape)
                                    else -> Modifier
                                }
                            )
                            .padding(horizontal = dimens.cardPaddingLg, vertical = dimens.tightSpacing),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (selected) tab.filledIcon else tab.outlinedIcon,
                            contentDescription = tab.label,
                            tint = if (selected) activeTint else colors.mutedForeground,
                            modifier = Modifier
                                .size(dimens.iconMd)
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
                        color = if (selected) activeTint else colors.mutedForeground,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
