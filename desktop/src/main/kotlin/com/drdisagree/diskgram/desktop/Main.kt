package com.drdisagree.diskgram.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.key.Keyer
import coil3.request.Options
import coil3.request.crossfade
import com.drdisagree.diskgram.core.common.SafeLog
import com.drdisagree.diskgram.core.files.AppStoragePaths
import com.drdisagree.diskgram.core.files.PendingShare
import com.drdisagree.diskgram.core.logging.DebugLogController
import com.drdisagree.diskgram.core.media.ThumbnailFetcherFactory
import com.drdisagree.diskgram.core.media.ThumbnailModel
import com.drdisagree.diskgram.core.media.ThumbnailStore
import com.drdisagree.diskgram.core.media.thumbnailCacheKey
import com.drdisagree.diskgram.core.publish.PublishScheduler
import com.drdisagree.diskgram.core.transfer.MaintenanceScheduler
import com.drdisagree.diskgram.data.repository.FolderOwnershipRepair
import com.drdisagree.diskgram.desktop.di.desktopModule
import com.drdisagree.diskgram.desktop.resources.Res as DesktopRes
import com.drdisagree.diskgram.desktop.resources.app_already_running
import com.drdisagree.diskgram.desktop.resources.tray_back_up_now
import com.drdisagree.diskgram.desktop.resources.tray_open
import com.drdisagree.diskgram.desktop.resources.tray_quit
import com.drdisagree.diskgram.desktop.resources.tray_running_message
import com.drdisagree.diskgram.desktop.resources.tray_running_title
import com.drdisagree.diskgram.desktop.startup.DesktopAutoStart
import com.drdisagree.diskgram.desktop.tray.DesktopBackgroundPolicy
import com.drdisagree.diskgram.desktop.tray.TrayHint
import com.drdisagree.diskgram.desktop.ui.FullscreenController
import com.drdisagree.diskgram.desktop.ui.LocalFullscreenController
import com.drdisagree.diskgram.desktop.ui.ProvideDesktopPlatformActions
import com.drdisagree.diskgram.desktop.ui.drawable
import com.drdisagree.diskgram.desktop.window.WindowsTitleBar
import com.drdisagree.diskgram.domain.model.AppTheme
import com.drdisagree.diskgram.domain.model.BackupTrigger
import com.drdisagree.diskgram.domain.model.LauncherIcon
import com.drdisagree.diskgram.domain.repository.BackupRepository
import com.drdisagree.diskgram.domain.repository.FileRepository
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.domain.repository.TransferRepository
import com.drdisagree.diskgram.domain.repository.TrashRepository
import com.drdisagree.diskgram.presentation.DiskGramApp
import com.drdisagree.diskgram.presentation.theme.systemDarkTheme
import com.drdisagree.diskgram.resources.Res as SharedRes
import com.drdisagree.diskgram.resources.app_name
import java.awt.Dimension
import java.awt.Taskbar
import javax.swing.JOptionPane
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.core.context.startKoin
import org.koin.java.KoinJavaComponent.getKoin

fun main(args: Array<String>) {
    args.firstOrNull { it.startsWith("--dg-profile=") }?.substringAfter('=')?.let {
        require(it.matches(Regex("[a-z0-9_-]{1,24}")))
        System.setProperty("diskgram.profile",it)
    }
    SafeLog.verbose = true
    startKoin {
        modules(desktopModule)
    }
    val storagePaths = getKoin().get<AppStoragePaths>()
    val instanceSignal = InstanceSignal(storagePaths.filesDir)
    if (!SingleInstanceLock(storagePaths.filesDir).acquire()) {
        if (!instanceSignal.requestShow()) {
            JOptionPane.showMessageDialog(
                null,
                runBlocking { getString(DesktopRes.string.app_already_running) },
                runBlocking { getString(SharedRes.string.app_name) },
                JOptionPane.INFORMATION_MESSAGE
            )
        }
        exitProcess(0)
    }
    val updates = getKoin().getOrNull<WindowsUpdateInstaller>()
    val settingsRepository = getKoin().get<SettingsRepository>()
    val startHidden = DesktopAutoStart.BACKGROUND_ARG in args && runBlocking {
        settingsRepository.preferences.first().let { it.onboardingComplete && it.autoBackupEnabled }
    }
    val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val explorerDrive = if (System.getProperty("os.name").startsWith("Windows", true)) {
        val di = getKoin()
        WindowsExplorerDrive(di.get(), settingsRepository, di.get(), di.get()) { library, accessible ->
            ExplorerWebDav(di.get(), di.get(), di.get(), di.get(), storagePaths, library, accessible)
        }.also { it.start(backgroundScope) }
    } else null
    getKoin().get<com.drdisagree.diskgram.data.repository.ChannelBackups>().start(backgroundScope)
    getKoin().get<com.drdisagree.diskgram.data.repository.Continuity>().start(backgroundScope)
    getKoin().get<DebugLogController>().start(backgroundScope, alwaysVerbose = true)
    backgroundScope.launch {
        runCatching { getKoin().get<TransferRepository>().recoverOrphanedTransfers() }
        runCatching { getKoin().get<FileRepository>().sweepImportOrphans() }
        runCatching { getKoin().get<FolderOwnershipRepair>().refileStrayFiles() }
        getKoin().get<PublishScheduler>().kick()
        runCatching { getKoin().get<TrashRepository>().repairTrashTree() }
        val prefs = settingsRepository.preferences.first()
        getKoin().get<MaintenanceScheduler>().scheduleAll(
            backupEnabled = prefs.autoBackupEnabled && prefs.backupIntervalHours > 0,
            backupIntervalHours = prefs.backupIntervalHours,
            wifiOnly = prefs.backupWifiOnly,
            chargingOnly = prefs.backupChargingOnly,
            instantBackup = prefs.instantBackupEnabled,
            updateChecks = prefs.updateCheckEnabled
        )
    }
    val autoStart = getKoin().get<DesktopAutoStart>()
    settingsRepository.preferences
        .map { it.onboardingComplete && it.autoBackupEnabled && it.startWithComputer }
        .distinctUntilChanged()
        .onEach { autoStart.apply(it) }
        .launchIn(backgroundScope)
    val backgroundPolicy = getKoin().get<DesktopBackgroundPolicy>()
    val trayHint = TrayHint(storagePaths.filesDir)
    application {
        val windowState = rememberWindowState(width = 1200.dp, height = 800.dp)
        var windowVisible by remember { mutableStateOf(!startHidden) }
        var focusRequests by remember { mutableIntStateOf(0) }
        val policyRunning by remember { backgroundPolicy.keepRunning }
            .collectAsState(initial = null)
        val mount = explorerDrive?.state?.collectAsState()?.value
        val keepRunning = if (mount?.mounted == true) true else policyRunning
        val trayState = rememberTrayState()
        val ready = updates?.ready?.collectAsState()?.value
        val restart = updates?.exitRequested?.collectAsState()?.value
        LaunchedEffect(restart) { if (restart == true) exitApplication() }
        var showReady by remember(ready) { mutableStateOf(true) }
        LaunchedEffect(trayState) {
            val services = getKoin()
            services.get<com.drdisagree.diskgram.data.repository.ChannelBackups>().monitorSummaries(services.get()) {
                trayState.sendNotification(Notification("Novidades de hoje", it))
            }
        }
        val showWindow: () -> Unit = {
            windowVisible = true
            windowState.isMinimized = false
            focusRequests += 1
        }
        LaunchedEffect(Unit) {
            instanceSignal.showRequests().collect { showWindow() }
        }
        LaunchedEffect(windowVisible, keepRunning) {
            if (!windowVisible && keepRunning == false) exitApplication()
        }
        val launcherIcon by remember {
            settingsRepository.preferences.map { it.launcherIcon }.distinctUntilChanged()
        }.collectAsState(initial = LauncherIcon.CLASSIC)
        val appIcon = painterResource(launcherIcon.drawable)
        LaunchedEffect(appIcon) {
            if (Taskbar.isTaskbarSupported() &&
                Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)
            ) {
                runCatching {
                    Taskbar.getTaskbar().iconImage =
                        appIcon.toAwtImage(Density(1f), LayoutDirection.Ltr, Size(512f, 512f))
                }
            }
        }
        val hintTitle = stringResource(DesktopRes.string.tray_running_title)
        val hintMessage = stringResource(DesktopRes.string.tray_running_message)
        if (keepRunning == true || !windowVisible) {
            Tray(
                icon = appIcon,
                state = trayState,
                tooltip = stringResource(SharedRes.string.app_name),
                onAction = showWindow,
                menu = {
                    Item(stringResource(DesktopRes.string.tray_open), onClick = showWindow)
                    if (explorerDrive != null && mount != null) {
                        Item(if (mount.mounted) "Abrir ${mount.letter}: · ${mount.backend}" else "Montar ${mount.letter}:",
                            onClick = { if (mount.mounted) explorerDrive.open() else backgroundScope.launch { explorerDrive.toggle() } })
                        if (mount.mounted) {
                            if (mount.stats.isNotEmpty()) Item(mount.stats, enabled = false, onClick = {})
                            Item(if (mount.paused) "Retomar unidade" else "Pausar unidade", onClick = explorerDrive::pause)
                            Item("Sincronizar agora", onClick = { backgroundScope.launch {
                                explorerDrive.library.value?.let { explorerDrive.backups.run(it.drive) }
                                explorerDrive.refresh()
                            } })
                            Item("Desmontar", onClick = { backgroundScope.launch { explorerDrive.toggle() } })
                        }
                        Separator()
                    }
                    Item(stringResource(DesktopRes.string.tray_back_up_now), onClick = {
                        backgroundScope.launch {
                            getKoin().get<BackupRepository>().startBackup(BackupTrigger.MANUAL)
                        }
                    })
                    Separator()
                    if (ready != null) Item("Atualização pronta", onClick = {
                        showReady = true
                        showWindow()
                    })
                    Item(stringResource(DesktopRes.string.tray_quit), onClick = ::exitApplication)
                }
            )
        }
        val fullscreenController = remember {
            FullscreenController(
                isFullscreen = { windowState.placement == WindowPlacement.Fullscreen },
                toggle = {
                    windowState.placement =
                        if (windowState.placement == WindowPlacement.Fullscreen) {
                            WindowPlacement.Floating
                        } else {
                            WindowPlacement.Fullscreen
                        }
                }
            )
        }
        Window(
            onCloseRequest = {
                if (keepRunning == true) {
                    windowVisible = false
                    if (trayHint.claimFirstTime()) {
                        trayState.sendNotification(Notification(hintTitle, hintMessage))
                    }
                } else {
                    exitApplication()
                }
            },
            visible = windowVisible,
            title = stringResource(SharedRes.string.app_name) + (System.getProperty("diskgram.profile")?.let { " · $it" } ?: ""),
            icon = appIcon,
            state = windowState
        ) {
            window.minimumSize = Dimension(MIN_WINDOW_WIDTH, MIN_WINDOW_HEIGHT)
            LaunchedEffect(focusRequests) {
                if (focusRequests > 0) window.toFront()
            }
            setSingletonImageLoaderFactory { context ->
                ImageLoader.Builder(context)
                    .components {
                        add(ThumbnailFetcherFactory(getKoin().get<ThumbnailStore>()))
                        add(Keyer<ThumbnailModel> { data, _: Options ->
                            thumbnailCacheKey(data.fileId)
                        })
                    }
                    .crossfade(true)
                    .build()
            }
            val theme by remember {
                settingsRepository.preferences.map { it.theme }.distinctUntilChanged()
            }.collectAsState(initial = AppTheme.SYSTEM)
            val systemDark = systemDarkTheme()
            val darkTitleBar = when (theme) {
                AppTheme.LIGHT -> false
                AppTheme.DARK, AppTheme.AMOLED -> true
                AppTheme.SYSTEM -> systemDark
            }
            LaunchedEffect(darkTitleBar) { WindowsTitleBar.setDark(window, darkTitleBar) }
            CompositionLocalProvider(LocalFullscreenController provides fullscreenController,
                com.drdisagree.diskgram.presentation.channels.LocalExplorerDriveControls provides { explorerDrive?.let { ExplorerDriveButton(it) } }) {
                androidx.compose.foundation.layout.Column {
                    if (updates != null && windowVisible) {
                        com.drdisagree.diskgram.presentation.theme.DiskGramTheme(darkTheme = darkTitleBar) {
                            WindowsUpdateBanner(updates, ready, showReady, mount,
                                later = { showReady = false })
                        }
                    }
                    CompositionLocalProvider(
                        com.drdisagree.diskgram.presentation.settings.LocalShowReadyUpdate provides
                            if (ready != null) ({ showReady = true }) else null
                    ) {
                        ProvideDesktopPlatformActions {
                            DiskGramApp(
                                pendingShare = getKoin().get<PendingShare>(),
                                notificationDestination = null,
                                onDestinationHandled = {}
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val MIN_WINDOW_WIDTH = 480
private const val MIN_WINDOW_HEIGHT = 600
