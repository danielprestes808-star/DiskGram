package com.drdisagree.diskgram.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.security.AppLockManager
import com.drdisagree.diskgram.core.telegram.TelegramAuthState
import com.drdisagree.diskgram.core.transfer.DamagedUploads
import com.drdisagree.diskgram.core.update.AppRelease
import com.drdisagree.diskgram.core.update.UpdateChecker
import com.drdisagree.diskgram.data.repository.LocalDataWiper
import com.drdisagree.diskgram.domain.model.BackupTrigger
import com.drdisagree.diskgram.domain.model.LayoutDensity
import com.drdisagree.diskgram.domain.repository.BackupRepository
import com.drdisagree.diskgram.domain.repository.ChannelRepository
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.domain.repository.SyncRepository
import com.drdisagree.diskgram.domain.repository.TelegramAuthRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import com.drdisagree.diskgram.presentation.platform.PowerSaveMonitor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(
    private val settingsRepository: SettingsRepository,
    private val telegramAuthRepository: TelegramAuthRepository,
    private val syncRepository: SyncRepository,
    private val backupRepository: BackupRepository,
    private val channelRepository: ChannelRepository,
    private val appLockManager: AppLockManager,
    private val localDataWiper: LocalDataWiper,
    private val updateChecker: UpdateChecker,
    private val damagedUploads: DamagedUploads,
    private val powerSaveMonitor: PowerSaveMonitor
) : ViewModel() {

    val damagedUploadNames: StateFlow<List<String>> = damagedUploads.pending

    private val _sessionBroken = MutableStateFlow(false)
    val sessionBroken: StateFlow<Boolean> = _sessionBroken.asStateFlow()

    private val _sessionRevoked = MutableStateFlow(false)
    val sessionRevoked: StateFlow<Boolean> = _sessionRevoked.asStateFlow()

    private val _driveMissing = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val driveMissing = _driveMissing.asSharedFlow()

    private val _pendingUpdate = MutableStateFlow<AppRelease?>(null)
    val pendingUpdate: StateFlow<AppRelease?> = _pendingUpdate.asStateFlow()

    @Volatile
    private var driveReady = false
    private var following: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val glassPaused: Flow<Boolean> = settingsRepository.preferences
        .map { it.liquidGlass && it.liquidGlassBatterySaver }
        .distinctUntilChanged()
        .flatMapLatest { watch -> if (watch) powerSaveMonitor.powerSaving else flowOf(false) }

    val uiState: StateFlow<AppUiState> = combine(
        settingsRepository.preferences,
        appLockManager.locked,
        glassPaused
    ) { prefs, locked, paused ->
        AppUiState(
            loading = false,
            onboardingComplete = prefs.onboardingComplete,
            theme = prefs.theme,
            language = prefs.language,
            themeColor = prefs.themeColor,
            startTab = prefs.startTab,
            galleryFirst = prefs.galleryFirst,
            themeStyle = prefs.themeStyle,
            liquidGlass = prefs.liquidGlass && !paused,
            compactLayout = prefs.layoutDensity == LayoutDensity.COMPACT,
            locked = locked
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState())

    init {
        viewModelScope.launch {
            appLockManager.onAppStarted()
            backupRepository.refreshActiveSession()
            val started = telegramAuthRepository.startFromStoredCredentials()
            if (started is AppResult.Failure) _sessionBroken.value = true
        }
        viewModelScope.launch {
            while (true) {
                checkForUpdate()
                kotlinx.coroutines.delay(60L * 60 * 1000)
            }
        }
        // Catch messages missed during a network outage without restarting backup.
        viewModelScope.launch {
            var disconnected = false
            telegramAuthRepository.connectionState.collect { connection ->
                if (connection != com.drdisagree.diskgram.core.telegram.TelegramConnectionState.READY) {
                    disconnected = driveReady
                } else if (disconnected && driveReady && following?.isActive == true) {
                    disconnected = false
                    try {
                        if (!syncRepository.syncing.first()) syncRepository.incrementalSync()
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { /* The foreground listener continues independently. */ }
                }
            }
        }
        telegramAuthRepository.sessionRevoked
            .onEach { if (uiState.value.onboardingComplete) _sessionRevoked.value = true }
            .launchIn(viewModelScope)
        combine(telegramAuthRepository.authState, uiState) { auth, ui ->
            !ui.loading && ui.onboardingComplete && auth == TelegramAuthState.WaitingForPhoneNumber
        }
            .filter { it }
            .onEach { _sessionRevoked.value = true }
            .launchIn(viewModelScope)
        combine(
            telegramAuthRepository.authState,
            settingsRepository.preferences,
            telegramAuthRepository.connectionState
        ) { auth, prefs, connection ->
            val ready = auth == TelegramAuthState.Ready && prefs.onboardingComplete
            val waiting = prefs.storageChatId == null &&
                connection != com.drdisagree.diskgram.core.telegram.TelegramConnectionState.READY
            (ready && !waiting) to (prefs.storageChatId != null)
        }
            .distinctUntilChanged()
            .onEach { (ready, hasDrive) ->
                if (!ready || !hasDrive) {
                    driveReady = false
                    stopFollowing()
                }
                if (!ready) return@onEach
                channelRepository.refreshKnown()
                // A recovered selection emits a second event. Only that event starts indexing.
                if (!hasDrive && settingsRepository.preferences.first().storageChatId != null) return@onEach
                if (channelRepository.activeDriveMissing()) {
                    _driveMissing.tryEmit(Unit)
                    return@onEach
                }
                driveReady = true
                syncRepository.syncOnStart()
                catchUpBackup()
                viewModelScope.launch { syncRepository.catchUpWithRemote() }
                startFollowing()
            }
            .launchIn(viewModelScope)
    }

    /** Folders live with the active drive, so the check has to ask the channel. */
    private suspend fun catchUpBackup() {
        val chatId = settingsRepository.preferences.first().storageChatId ?: return
        if (channelRepository.activeBackupFolders(chatId).isEmpty()) return
        backupRepository.startBackup(BackupTrigger.SCHEDULED)
    }

    fun onAppStopped() {
        appLockManager.onAppStopped()
        stopFollowing()
    }

    fun onAppStarted() {
        viewModelScope.launch { appLockManager.onAppStarted() }
        if (driveReady) {
            viewModelScope.launch { syncRepository.catchUpWithRemote() }
            startFollowing()
        }
    }

    private fun startFollowing() {
        if (following?.isActive == true) return
        following = viewModelScope.launch { syncRepository.followRemoteChanges() }
    }

    private fun stopFollowing() {
        following?.cancel()
        following = null
    }

    fun checkForUpdate(force: Boolean = false) {
        viewModelScope.launch {
            val prefs = settingsRepository.preferences.first()
            if (!force && !prefs.updateCheckEnabled) return@launch
            val now = System.currentTimeMillis()
            if (!force && now - prefs.lastUpdateCheckAt in 0 until UPDATE_CHECK_INTERVAL_MS) return@launch
            val release = try { updateChecker.newerRelease() }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { return@launch }
            settingsRepository.update { it.copy(lastUpdateCheckAt = now) }
            if (release == null || (!force && release.version == prefs.skippedUpdateVersion)) return@launch
            if (!force && updateChecker.install(release, manual = false) { settingsRepository.preferences.first().updateCheckEnabled }) return@launch
            if (force || settingsRepository.preferences.first().updateCheckEnabled) _pendingUpdate.value = release
        }
    }

    fun installUpdate(release: AppRelease, fallback: () -> Unit) {
        dismissUpdate()
        viewModelScope.launch { if (!updateChecker.install(release, manual = true)) fallback() }
    }

    fun resetSession() {
        viewModelScope.launch {
            withContext(NonCancellable) {
                telegramAuthRepository.logout()
                localDataWiper.wipe()
                settingsRepository.clearTelegramCredentials()
                settingsRepository.update {
                    it.copy(
                        onboardingComplete = false,
                        storageChatId = null,
                        backupFolders = emptySet()
                    )
                }
            }
            _sessionBroken.value = false
            _sessionRevoked.value = false
        }
    }

    fun dismissUpdate() {
        _pendingUpdate.value = null
    }

    fun dismissDamagedUploads() = damagedUploads.dismiss()

    fun unlock() = appLockManager.unlock()

    private companion object {
        const val UPDATE_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000
    }
}
