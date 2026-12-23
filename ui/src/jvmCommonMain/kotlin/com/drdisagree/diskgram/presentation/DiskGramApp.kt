package com.drdisagree.diskgram.presentation

import com.drdisagree.diskgram.presentation.navigation.TabSwitch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocaleList
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.window.core.layout.WindowSizeClass
import com.drdisagree.diskgram.core.common.NotificationDestinations
import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.files.PendingShare
import com.drdisagree.diskgram.domain.model.AppLanguage
import com.drdisagree.diskgram.domain.model.AppTheme
import com.drdisagree.diskgram.domain.model.DriveChannel
import com.drdisagree.diskgram.domain.repository.ChannelRepository
import com.drdisagree.diskgram.presentation.applock.LockScreen
import com.drdisagree.diskgram.presentation.common.UiText
import com.drdisagree.diskgram.presentation.common.toUiText
import com.drdisagree.diskgram.presentation.components.LocalCompactLayout
import com.drdisagree.diskgram.presentation.components.glass.GlassBackdrop
import com.drdisagree.diskgram.presentation.components.glass.GlassStyles
import com.drdisagree.diskgram.presentation.components.glass.LocalLiquidGlass
import com.drdisagree.diskgram.presentation.components.glass.liquidGlass
import com.drdisagree.diskgram.presentation.components.glass.glassSource
import com.drdisagree.diskgram.presentation.components.glass.liquidGlassSupported
import com.drdisagree.diskgram.presentation.components.glass.rememberGlassBackdrop
import com.drdisagree.diskgram.presentation.components.SessionBrokenDialog
import com.drdisagree.diskgram.presentation.components.DamagedUploadsDialog
import com.drdisagree.diskgram.presentation.components.UpdateDialog
import com.drdisagree.diskgram.presentation.components.enterFromSideOnly
import com.drdisagree.diskgram.presentation.navigation.AppNavHost
import com.drdisagree.diskgram.presentation.navigation.BottomBarHeight
import com.drdisagree.diskgram.presentation.navigation.LocalBottomBarHeight
import com.drdisagree.diskgram.presentation.navigation.Route
import com.drdisagree.diskgram.presentation.navigation.navigateOnce
import com.drdisagree.diskgram.presentation.navigation.TopLevelDestination
import com.drdisagree.diskgram.presentation.platform.LocalAppVersion
import com.drdisagree.diskgram.presentation.platform.LocalPlatformCapabilities
import com.drdisagree.diskgram.presentation.platform.LocalUrlOpener
import com.drdisagree.diskgram.presentation.theme.DiskGramTheme
import com.drdisagree.diskgram.presentation.theme.systemDarkTheme
import com.drdisagree.diskgram.resources.Res
import androidx.compose.ui.graphics.Brush
import com.drdisagree.diskgram.resources.app_name
import com.drdisagree.diskgram.resources.desktop_sidebar_footer
import com.drdisagree.diskgram.resources.desktop_sidebar_tagline
import com.drdisagree.diskgram.resources.home_switched_drive
import com.drdisagree.diskgram.resources.sidebar_manage_channels
import com.drdisagree.diskgram.resources.sidebar_no_channels
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import com.drdisagree.diskgram.presentation.common.CollectSnackbarMessages
import com.drdisagree.diskgram.presentation.common.UserNotices
import org.koin.compose.koinInject
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import com.drdisagree.diskgram.presentation.common.platformConfiguration

@Composable
fun DiskGramApp(
    pendingShare: PendingShare,
    notificationDestination: String? = null,
    onDestinationHandled: () -> Unit = {},
    viewModel: AppViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onAppStopped()
                Lifecycle.Event.ON_START -> viewModel.onAppStarted()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val darkTheme = when (state.theme) {
        AppTheme.LIGHT -> false
        AppTheme.DARK, AppTheme.AMOLED -> true
        AppTheme.SYSTEM -> systemDarkTheme()
    }

    val pendingUpdate by viewModel.pendingUpdate.collectAsStateWithLifecycle()
    val sessionBroken by viewModel.sessionBroken.collectAsStateWithLifecycle()
    val sessionRevoked by viewModel.sessionRevoked.collectAsStateWithLifecycle()
    val damagedUploadNames by viewModel.damagedUploadNames.collectAsStateWithLifecycle()
    val urlOpener = LocalUrlOpener.current

    val systemLocaleList = LocalLocaleList.current
    val targetLocaleList = remember(state.language, systemLocaleList) {
        when (state.language) {
            AppLanguage.SYSTEM -> systemLocaleList
            AppLanguage.ENGLISH -> LocaleList(Locale("en"))
            AppLanguage.RUSSIAN -> LocaleList(Locale("ru"))
            AppLanguage.PORTUGUESE_BR -> LocaleList(Locale("pt-BR"))
            AppLanguage.CHINESE_SIMPLIFIED -> LocaleList(Locale("zh-CN"))
            AppLanguage.SPANISH -> LocaleList(Locale("es"))
            AppLanguage.INDONESIAN -> LocaleList(Locale("id"))
            AppLanguage.ITALIAN -> LocaleList(Locale("it"))
        }
    }

    val systemDefault = remember { java.util.Locale.getDefault() }
    val configuration = platformConfiguration()
    remember(state.language, configuration) {
        java.util.Locale.setDefault(
            when (state.language) {
                AppLanguage.SYSTEM -> systemDefault
                AppLanguage.ENGLISH -> java.util.Locale.forLanguageTag("en")
                AppLanguage.RUSSIAN -> java.util.Locale.forLanguageTag("ru")
                AppLanguage.PORTUGUESE_BR -> java.util.Locale.forLanguageTag("pt-BR")
                AppLanguage.CHINESE_SIMPLIFIED -> java.util.Locale.forLanguageTag("zh-CN")
                AppLanguage.SPANISH -> java.util.Locale.forLanguageTag("es")
                AppLanguage.INDONESIAN -> java.util.Locale.forLanguageTag("id")
                AppLanguage.ITALIAN -> java.util.Locale.forLanguageTag("it")
            }
        )
        true
    }

    val liquidGlass = state.liquidGlass && liquidGlassSupported

    DiskGramTheme(darkTheme = darkTheme, themeColor = state.themeColor, themeStyle = state.themeStyle, amoled = state.theme == AppTheme.AMOLED) {
        CompositionLocalProvider(
            (LocalLocaleList as ProvidableCompositionLocal<LocaleList>) provides targetLocaleList,
            LocalCompactLayout provides state.compactLayout,
            LocalLiquidGlass provides liquidGlass
        ) {
            when {
                state.loading -> Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) { BrandMark(Modifier.size(88.dp)) }
                state.locked -> LockScreen(onUnlocked = viewModel::unlock)
                else -> com.drdisagree.diskgram.presentation.gallery.ChannelViewerHost {
                    MainScaffold(
                    startTab = state.startTab, galleryFirst = state.galleryFirst,
                    pendingShare = pendingShare,
                    onboardingComplete = state.onboardingComplete,
                    notificationDestination = notificationDestination,
                    onDestinationHandled = onDestinationHandled,
                    onUpdateRequested = { viewModel.checkForUpdate(force = true) },
                    driveMissing = viewModel.driveMissing
                    )
                }
            }
            if (sessionBroken || sessionRevoked) {
                SessionBrokenDialog(
                    revoked = sessionRevoked && !sessionBroken,
                    onSignInAgain = viewModel::resetSession
                )
            }
            if (damagedUploadNames.isNotEmpty() && !state.loading && !state.locked) {
                DamagedUploadsDialog(
                    fileNames = damagedUploadNames,
                    onDismiss = viewModel::dismissDamagedUploads
                )
            }
            pendingUpdate?.takeIf { !state.loading && !state.locked }?.let { release ->
                UpdateDialog(
                    currentVersion = LocalAppVersion.current,
                    onOpenUrl = urlOpener::open,
                    release = release,
                    onDownload = {
                        viewModel.installUpdate(release) { urlOpener.open(release.pageUrl) }
                    },
                    onDismiss = viewModel::dismissUpdate
                )
            }
        }
    }
}

@Composable
private fun MainScaffold(
    startTab: String, galleryFirst: Boolean,
    pendingShare: PendingShare,
    onboardingComplete: Boolean,
    notificationDestination: String?,
    onDestinationHandled: () -> Unit,
    onUpdateRequested: () -> Unit,
    driveMissing: Flow<Unit>
) {
    val navController = rememberNavController()
    val tabSwitch = remember { TabSwitch() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val windowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    val useRail = windowSizeClass.isWidthAtLeastBreakpoint(
        WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND
    )
    val desktopNavigation = LocalPlatformCapabilities.current.supportsStartWithComputer
    var collapsed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val standard = if (desktopNavigation) {
        TopLevelDestination.desktopEntries
    } else {
        TopLevelDestination.mobileEntries
    }
    val destinations = if (galleryFirst) standard.toMutableList().apply {
        remove(TopLevelDestination.GALLERY)
        add(1, TopLevelDestination.GALLERY)
    } else standard
    val tabs = remember { androidx.compose.runtime.mutableStateListOf<Pair<String, String>>() }
    val channelRepository = koinInject<ChannelRepository>()
    val channelsFlow = remember(channelRepository) { channelRepository.observeChannels() }
    val channels by channelsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeDrive = channels.firstOrNull { it.isActive }?.chatId
    LaunchedEffect(activeDrive) { tabs.clear() }
    val notices = koinInject<UserNotices>()
    val coroutineScope = rememberCoroutineScope()
    var switchingChannelId by remember { mutableStateOf<Long?>(null) }
    val isTopLevel = destinations.any { destination ->
        currentDestination.belongsTo(destination, useRail)
    }

    val startDestination: Route = if (onboardingComplete) Route.Home else Route.Onboarding

    var launched by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(currentDestination) {
        if (!launched && currentDestination != null) {
            launched = true
            val tab = destinations.firstOrNull { it.name == startTab }
            if (onboardingComplete && currentDestination.hasRoute(Route.Home::class) &&
                tab != null && tab != TopLevelDestination.HOME && notificationDestination == null) {
                navController.navigate(tab.route) { launchSingleTop = true }
            }
        }
    }
    LaunchedEffect(Unit) {
        driveMissing.collect {
            val graphReady = withTimeoutOrNull(NAV_READY_TIMEOUT_MS.milliseconds) {
                while (navController.currentBackStackEntry == null) delay(NAV_READY_POLL_MS.milliseconds)
                true
            } == true
            if (graphReady) navController.navigate(Route.Channels)
        }
    }

    LaunchedEffect(onboardingComplete) {
        if (onboardingComplete) return@LaunchedEffect
        val graphReady = withTimeoutOrNull(NAV_READY_TIMEOUT_MS.milliseconds) {
            while (navController.currentBackStackEntry == null) delay(NAV_READY_POLL_MS.milliseconds)
            true
        } == true
        if (!graphReady) return@LaunchedEffect
        if (navController.currentDestination?.hasRoute(Route.Onboarding::class) == true) {
            return@LaunchedEffect
        }
        navController.navigate(Route.Onboarding) { popUpTo(0) { inclusive = true } }
    }

    LaunchedEffect(notificationDestination, onboardingComplete) {
        val target = notificationDestination ?: return@LaunchedEffect
        if (!onboardingComplete) return@LaunchedEffect

        val graphReady = withTimeoutOrNull(NAV_READY_TIMEOUT_MS.milliseconds) {
            while (navController.currentBackStackEntry == null) delay(NAV_READY_POLL_MS.milliseconds)
            true
        } == true
        if (!graphReady) return@LaunchedEffect

        when (target) {
            NotificationDestinations.TRANSFERS -> navController.navigate(Route.Transfers)
            NotificationDestinations.ARRIVALS -> navController.navigate(Route.Arrivals)
            NotificationDestinations.FILES -> navController.navigate(Route.Files())
            NotificationDestinations.NOTE -> navController.navigate(
                Route.NoteEditor(sharedText = pendingShare.text.value)
            )

            NotificationDestinations.UPDATE -> onUpdateRequested()

            else -> Unit
        }
        onDestinationHandled()
    }

    val showRail = useRail && (
            isTopLevel ||
                    (desktopNavigation &&
                            currentDestination?.hasRoute(Route.Onboarding::class) == true)
            )
    val sidebarDestinations = if (currentDestination?.hasRoute(Route.Onboarding::class) == true) {
        emptyList()
    } else {
        destinations
    }
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AnimatedVisibility(
            visible = showRail,
            enter = expandHorizontally(railSizeSpec(), expandFrom = Alignment.Start) +
                    slideInHorizontally(barSlideSpec()) { width -> -width },
            exit = shrinkHorizontally(railSizeSpec(), shrinkTowards = Alignment.Start) +
                    slideOutHorizontally(barSlideSpec()) { width -> -width }
        ) {
            if (desktopNavigation && !collapsed) {
                DesktopSidebar(
                    collapse = { collapsed = true },
                    destinations = sidebarDestinations,
                    selectedDestination = currentDestination,
                    onNavigate = { destination ->
                        if (navController.currentDestination?.hasRoute(destination.route::class) != true) {
                            val from = destinations.indexOfFirst {
                                currentDestination.belongsTo(it, useRail)
                            }
                            navigateTopLevel(
                                navController,
                                tabSwitch,
                                from,
                                destination,
                                destinations
                            )
                        }
                    },
                    channels = channels,
                    switchingChannelId = switchingChannelId,
                    onSelectChannel = { channel ->
                        if (switchingChannelId == null) {
                            switchingChannelId = channel.chatId
                            coroutineScope.launch {
                                try {
                                    if (channel.isActive) {
                                        val from = destinations.indexOfFirst {
                                            currentDestination.belongsTo(it, useRail)
                                        }
                                        navigateTopLevel(
                                            navController,
                                            tabSwitch,
                                            from,
                                            TopLevelDestination.FILES,
                                            destinations
                                        )
                                    } else {
                                        when (val result = channelRepository.switchTo(channel.chatId)) {
                                            is AppResult.Success -> {
                                                notices.post(
                                                    UiText.Resource(
                                                        Res.string.home_switched_drive,
                                                        channel.displayName
                                                    )
                                                )
                                                val from = destinations.indexOfFirst {
                                                    currentDestination.belongsTo(it, useRail)
                                                }
                                                navigateTopLevel(
                                                    navController,
                                                    tabSwitch,
                                                    from,
                                                    TopLevelDestination.FILES,
                                                    destinations
                                                )
                                            }

                                            is AppResult.Failure -> notices.post(result.error.toUiText())
                                        }
                                    }
                                } finally {
                                    switchingChannelId = null
                                }
                            }
                        }
                    },
                    modifier = Modifier.enterFromSideOnly()
                )
            } else {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.enterFromSideOnly()
                ) {
                    if (desktopNavigation) TextButton({ collapsed = false }) { Text("Expandir") }
                    destinations.forEach { destination ->
                        val selected = currentDestination.belongsTo(destination, useRail)
                        NavigationRailItem(
                            selected = selected,
                            onClick = {
                                if (navController.currentDestination?.hasRoute(destination.route::class) != true) {
                                    val from = destinations.indexOfFirst {
                                        currentDestination.belongsTo(it, useRail)
                                    }
                                    navigateTopLevel(
                                        navController,
                                        tabSwitch,
                                        from,
                                        destination,
                                        destinations
                                    )
                                }
                            },
                            icon = {
                                Icon(
                                    if (selected) destination.selectedIcon else destination.icon,
                                    contentDescription = stringResource(destination.labelRes)
                                )
                            },
                            label = { Text(stringResource(destination.labelRes)) }
                        )
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            val navBackdrop = if (LocalLiquidGlass.current) rememberGlassBackdrop() else null
            CompositionLocalProvider(
                com.drdisagree.diskgram.presentation.settings.LocalSettingsShortcut provides { navController.navigateOnce(Route.Settings) },
                com.drdisagree.diskgram.presentation.gallery.LocalFolderTabs provides tabs,
                LocalBottomBarHeight provides if (showRail) 0.dp else BottomBarHeight
            ) {
                AppNavHost(
                    navController = navController,
                    startDestination = startDestination,
                    tabSwitch = tabSwitch,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (showRail) {
                                Modifier.consumeWindowInsets(
                                    WindowInsets.systemBars.union(WindowInsets.displayCutout)
                                        .only(WindowInsetsSides.Start)
                                )
                            } else {
                                Modifier.glassSource(navBackdrop)
                            }
                        ),
                    verticalTabMotion = useRail
                )
            }
            if (!useRail) {
                var navSlots by remember { mutableStateOf(emptyMap<Int, DpRect>()) }
                val topLevelIndex = destinations.indexOfFirst { destination ->
                    currentDestination.belongsTo(destination, useRail)
                }
                var lastVisibleIndex by remember { mutableIntStateOf(0) }
                val selectedNavIndex = topLevelIndex.takeIf { it >= 0 } ?: lastVisibleIndex
                androidx.compose.runtime.SideEffect { lastVisibleIndex = selectedNavIndex }
                androidx.compose.animation.AnimatedVisibility(
                    visible = isTopLevel,
                    enter = slideInVertically(barSlideSpec()) { height -> height } +
                            fadeIn(tween(BAR_SLIDE_MS)),
                    exit = slideOutVertically(barSlideSpec()) { height -> height } +
                            fadeOut(tween(BAR_SLIDE_MS)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    FloatingNavigationBar(
                        backdrop = navBackdrop,
                        destinations = destinations,
                        selectedIndex = selectedNavIndex,
                        onNavigate = {
                            navigateTopLevel(
                                navController,
                                tabSwitch,
                                selectedNavIndex,
                                it,
                                destinations
                            )
                        },
                        slots = navSlots,
                        onSlotMeasured = { index, slot ->
                            if (navSlots[index] != slot) navSlots = navSlots + (index to slot)
                        }
                    )
                }
            }
            NoticeHost(
                bottomInset = if (!useRail && isTopLevel) BottomBarHeight else 0.dp,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
private fun DesktopSidebar(
    collapse: () -> Unit,
    destinations: List<TopLevelDestination>,
    selectedDestination: NavDestination?,
    channels: List<DriveChannel>,
    switchingChannelId: Long?,
    onNavigate: (TopLevelDestination) -> Unit,
    onSelectChannel: (DriveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    var channelsExpanded by remember { mutableStateOf(true) }
    Column(
        modifier = modifier
            .width(248.dp)
            .fillMaxHeight()
            .background(Brush.verticalGradient(listOf(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.colorScheme.surfaceContainerLow,
                MaterialTheme.colorScheme.surfaceContainer
            )))
            .padding(horizontal = 12.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrandMark(Modifier.size(42.dp))
            Column(Modifier.padding(start = 10.dp)) {
                Text(
                    text = stringResource(Res.string.app_name),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = stringResource(Res.string.desktop_sidebar_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        TextButton(collapse) { Text("Recolher menu") }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            destinations
                .filter { it != TopLevelDestination.LOG && it != TopLevelDestination.OPTIONS }
                .forEach { destination ->
                    if (destination == TopLevelDestination.CHANNELS) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SidebarDestinationItem(
                                destination = destination,
                                selected = selectedDestination.belongsTo(destination, rail = true),
                                onClick = { onNavigate(destination) },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { channelsExpanded = !channelsExpanded },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (channelsExpanded) {
                                        Icons.Filled.ExpandLess
                                    } else {
                                        Icons.Filled.ExpandMore
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        AnimatedVisibility(visible = channelsExpanded) {
                            Column {
                                if (channels.isEmpty()) {
                                    Text(
                                        text = stringResource(Res.string.sidebar_no_channels),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(
                                            start = 40.dp,
                                            top = 4.dp,
                                            end = 8.dp
                                        )
                                    )
                                } else {
                                    channels.forEach { channel ->
                                        SidebarChannelItem(
                                            channel = channel,
                                            switching = switchingChannelId != null,
                                            onClick = { onSelectChannel(channel) }
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = { onNavigate(TopLevelDestination.CHANNELS) },
                                    modifier = Modifier.padding(start = 28.dp)
                                ) {
                                    Text(
                                        text = stringResource(Res.string.sidebar_manage_channels),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    } else {
                        SidebarDestinationItem(
                            destination = destination,
                            selected = selectedDestination.belongsTo(destination, rail = true),
                            onClick = { onNavigate(destination) }
                        )
                    }
                    Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(16.dp))
            destinations
                .filter { it == TopLevelDestination.LOG }
                .forEach { destination ->
                    SidebarDestinationItem(
                        destination = destination,
                        selected = selectedDestination.belongsTo(destination, rail = true),
                        onClick = { onNavigate(destination) }
                    )
                    Spacer(Modifier.height(4.dp))
                }
        }
        if (TopLevelDestination.OPTIONS in destinations) {
            SidebarDestinationItem(TopLevelDestination.OPTIONS,
                selected = selectedDestination.belongsTo(TopLevelDestination.OPTIONS, rail = true),
                onClick = { onNavigate(TopLevelDestination.OPTIONS) })
        }
        Text(
            text = stringResource(Res.string.desktop_sidebar_footer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun SidebarDestinationItem(
    destination: TopLevelDestination,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .then(if (selected) Modifier.background(Brush.horizontalGradient(listOf(
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.tertiaryContainer
            ))) else Modifier)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = { if (!selected) onClick() }
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (selected) destination.selectedIcon else destination.icon,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = stringResource(destination.labelRes),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

@Composable
private fun SidebarChannelItem(
    channel: DriveChannel,
    switching: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 26.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (channel.isActive) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f)
                } else {
                    Color.Transparent
                }
            )
            .clickable(
                enabled = !switching,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(
                    if (channel.isActive) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.outline
                )
        )
        Text(
            text = channel.displayName,
            style = MaterialTheme.typography.bodySmall,
            color = if (channel.isActive) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 9.dp)
        )
    }
}

@Composable
private fun NoticeHost(bottomInset: Dp, modifier: Modifier = Modifier) {
    val notices = koinInject<UserNotices>()
    val hostState = remember { SnackbarHostState() }
    CollectSnackbarMessages(notices.messages, hostState)
    val inset by animateDpAsState(targetValue = bottomInset, label = "noticeInset")
    SnackbarHost(
        hostState = hostState,
        modifier = modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = inset)
    )
}

/** A single pill slides between items instead of each item drawing its own indicator. */
@Composable
private fun FloatingNavigationBar(
    backdrop: GlassBackdrop?,
    destinations: List<TopLevelDestination>,
    selectedIndex: Int,
    onNavigate: (TopLevelDestination) -> Unit,
    slots: Map<Int, DpRect>,
    onSlotMeasured: (Int, DpRect) -> Unit
) {
    val density = LocalDensity.current
    val selectedSlot = slots[selectedIndex]

    val pillX by animateDpAsState(
        targetValue = selectedSlot?.left ?: 0.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "pillX"
    )
    val pillWidth by animateDpAsState(
        targetValue = selectedSlot?.width ?: 0.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "pillWidth"
    )

    NavigationBarContainer(backdrop) {
        Box(
            modifier = Modifier
                .height(BAR_HEIGHT)
                .padding(horizontal = BAR_PADDING),
            contentAlignment = Alignment.CenterStart
        ) {
            if (selectedSlot != null) {
                Box(
                    modifier = Modifier
                        .offset(x = pillX)
                        .width(pillWidth)
                        .height(PILL_HEIGHT)
                        .then(
                            if (backdrop != null) {
                                Modifier.liquidGlass(
                                    backdrop,
                                    GlassStyles.indicator(MaterialTheme.colorScheme.secondaryContainer)
                                )
                            } else {
                                Modifier.background(
                                    brush = Brush.horizontalGradient(listOf(
                                        MaterialTheme.colorScheme.secondaryContainer,
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                                    )),
                                    shape = CircleShape
                                )
                            }
                        )
                )
            }
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                destinations.forEachIndexed { index, destination ->
                    NavigationPillItem(
                        destination = destination,
                        selected = index == selectedIndex,
                        onClick = { onNavigate(destination) },
                        modifier = Modifier.weight(1f).onGloballyPositioned { coordinates ->
                            val left = with(density) {
                                coordinates.positionInParent().x.toDp()
                            }
                            val width = with(density) { coordinates.size.width.toDp() }
                            onSlotMeasured(index, DpRect(left, width))
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun NavigationBarContainer(backdrop: GlassBackdrop?, content: @Composable () -> Unit) {
    val placement = Modifier
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(horizontal = BAR_MARGIN, vertical = BAR_MARGIN)
    if (backdrop == null) {
        Surface(
            shape = RoundedCornerShape(BAR_CORNER),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            modifier = placement,
            content = content
        )
        return
    }
    Box(
        modifier = placement.liquidGlass(
            backdrop,
            GlassStyles.bar(BAR_CORNER, MaterialTheme.colorScheme.surfaceContainerHighest)
        )
    ) {
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onSurface,
            content = content
        )
    }
}

@Composable
private fun NavigationPillItem(
    destination: TopLevelDestination,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "navItemColor"
    )
    Column(
        modifier = modifier.height(BAR_HEIGHT)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (selected) destination.selectedIcon else destination.icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = stringResource(destination.labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

/** One spec for both directions so the bar leaves exactly the way it arrives. */
private fun railSizeSpec() = tween<IntSize>(
    durationMillis = BAR_SLIDE_MS,
    easing = FastOutSlowInEasing
)

private fun barSlideSpec() = tween<IntOffset>(
    durationMillis = BAR_SLIDE_MS,
    easing = FastOutSlowInEasing
)

private val BAR_CORNER = 25.dp
private val BAR_MARGIN = 12.dp
private val BAR_HEIGHT = 64.dp
private val PILL_HEIGHT = 52.dp
private val BAR_PADDING = (BAR_HEIGHT - PILL_HEIGHT) / 2

private fun NavDestination?.belongsTo(destination: TopLevelDestination, rail: Boolean): Boolean {
    if (this == null) return false
    if (hasRoute(destination.route::class)) return true
    return when (destination) {
        TopLevelDestination.SYNC -> !rail && hasRoute(Route.SyncLogs::class)
        TopLevelDestination.GALLERY -> hasRoute(Route.GalleryAlbum::class)
        TopLevelDestination.SETTINGS, TopLevelDestination.OPTIONS -> rail && (
                hasRoute(Route.SettingsSection::class) ||
                        hasRoute(Route.Exclusions::class) ||
                        hasRoute(Route.Proxy::class)
                )

        else -> false
    }
}

internal fun navigateTopLevel(
    navController: NavHostController,
    tabSwitch: TabSwitch,
    from: Int,
    destination: TopLevelDestination,
    destinations: List<TopLevelDestination>
) {
    // The tab bar outlives individual screens. A tap is valid even while the
    // current entry is animating in and has not reached RESUMED yet.
    val current = navController.currentDestination ?: return
    if (current.hasRoute(Route.Onboarding::class) || current.hasRoute(destination.route::class)) return
    tabSwitch.begin(from, destinations.indexOf(destination))
    while (navController.previousBackStackEntry?.destination?.hasRoute(Route.Home::class) == false) {
        if (!navController.popBackStack()) break
    }
    // Home already anchors the stack. Restoring a saved tab here can reopen it.
    if (destination.route == Route.Home &&
        navController.popBackStack(Route.Home, inclusive = false, saveState = true)
    ) return
    navController.navigate(destination.route) {
        popUpTo(Route.Home) { saveState = true }
        launchSingleTop = true
        restoreState = destination.route != Route.Home
    }
}

private const val BAR_SLIDE_MS = 450

private const val NAV_READY_TIMEOUT_MS = 5_000L
private const val NAV_READY_POLL_MS = 50L

@Composable
internal fun BrandMark(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val u = size.minDimension / 48f
        val mark = androidx.compose.ui.graphics.Path().apply {
            fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            moveTo(5*u, 8*u)
            quadraticTo(5*u, 3*u, 10*u, 3*u)
            lineTo(22*u, 3*u)
            cubicTo(51*u, 3*u, 51*u, 45*u, 22*u, 45*u)
            lineTo(10*u, 45*u)
            quadraticTo(5*u, 45*u, 5*u, 40*u)
            close()
            moveTo(17*u, 14*u)
            lineTo(33*u, 24*u)
            lineTo(17*u, 34*u)
            close()
        }
        drawPath(mark, Brush.linearGradient(listOf(Color(0xFF8965FF), Color(0xFF3478FF), Color(0xFF25E5C1))))
        drawLine(Color(0xFF25E5C1), androidx.compose.ui.geometry.Offset(31*u, 29*u),
            androidx.compose.ui.geometry.Offset(43*u, 29*u), 4*u, androidx.compose.ui.graphics.StrokeCap.Round)
    }
}
