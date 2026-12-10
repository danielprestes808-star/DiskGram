package com.drdisagree.diskgram.presentation.onboarding

import com.drdisagree.diskgram.core.common.AppError
import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.telegram.StorageChannel
import com.drdisagree.diskgram.core.telegram.TelegramAuthState
import com.drdisagree.diskgram.domain.model.DriveChannel
import com.drdisagree.diskgram.domain.repository.ChannelRepository
import com.drdisagree.diskgram.domain.repository.TelegramAuthRepository
import com.drdisagree.diskgram.presentation.platform.StandardFolderPaths
import com.drdisagree.diskgram.presentation.platform.PlatformCapabilities
import com.drdisagree.diskgram.testing.unused
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a failed group lookup is shown instead of creating a duplicate drive`() = runTest(dispatcher) {
        val auth = FakeAuth()
        val channels = FakeChannels(
            choices = AppResult.Failure(
                AppError.TelegramError(408, "Telegram did not respond")
            )
        )
        val viewModel = model(auth, channels)

        auth.state.value = TelegramAuthState.Ready
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.error)
        assertEquals(0, channels.createCalls)
    }

    private fun model(auth: FakeAuth, channels: FakeChannels) = OnboardingViewModel(
        telegramAuthRepository = auth,
        settingsRepository = unused(),
        syncRepository = unused(),
        maintenanceScheduler = unused(),
        channelRepository = channels,
        standardFolderPaths = object : StandardFolderPaths by unused() { override val camera: String? = null },
        platformCapabilities = FakeCapabilities
    )

    @Test
    fun `empty list waits for explicit creation and ignores a second click while creating`() = runTest(dispatcher) {
        val auth = FakeAuth()
        val channels = FakeChannels(AppResult.Success(emptyList()))
        val vm = model(auth, channels)
        auth.state.value = TelegramAuthState.Ready
        advanceUntilIdle()
        assertEquals(OnboardingStep.DISC_SELECTION, vm.uiState.value.step)
        vm.connectToDisc()
        assertEquals(0, channels.createCalls)
        vm.createNewDisc("Photos")
        vm.createNewDisc("Photos")
        advanceUntilIdle()
        assertEquals(1, channels.createCalls)
        assertEquals(44L, channels.opened)
        assertEquals(OnboardingStep.BACKUP_SETUP, vm.uiState.value.step)
    }

    @Test
    fun `choosing an existing group opens only the selected id`() = runTest(dispatcher) {
        val auth = FakeAuth()
        val group = StorageChannel(123L, "Family", 0)
        val channels = FakeChannels(AppResult.Success(listOf(group)))
        val vm = model(auth, channels)
        auth.state.value = TelegramAuthState.Ready
        advanceUntilIdle()
        vm.connectToDisc()
        advanceUntilIdle()
        assertEquals(null, channels.opened)
        vm.selectDisc(group)
        vm.connectToDisc()
        advanceUntilIdle()
        assertEquals(group.chatId, channels.opened)
        assertEquals(OnboardingStep.BACKUP_SETUP, vm.uiState.value.step)
        assertEquals(0, channels.createCalls)
    }

    private class FakeAuth : TelegramAuthRepository by unused() {
        override suspend fun start() = AppResult.Success(true)
        override suspend fun requestQrCodeAuthentication() = AppResult.Success(Unit)
        val state = MutableStateFlow<TelegramAuthState>(TelegramAuthState.Initializing)
        override val authState: StateFlow<TelegramAuthState> = state
    }

    private class FakeChannels(
        private val choices: AppResult<List<StorageChannel>>
    ) : ChannelRepository by unused() {
        var createCalls = 0

        var opened: Long? = null
        override suspend fun listPossibleDiscos() = choices
        override suspend fun adoptDrive(disco: StorageChannel) = AppResult.Success(Unit)
        override suspend fun switchTo(chatId: Long, index: Boolean): AppResult<Unit> {
            opened = chatId
            return AppResult.Success(Unit)
        }

        override suspend fun create(label: String): AppResult<DriveChannel> {
            createCalls++
            return AppResult.Success(DriveChannel(44L, label, 0, 0, 0, emptySet(), photoPath = null,
                isActive = false, isIndexed = false, lastOpenedAt = 0))
        }
    }

    private object FakeCapabilities : PlatformCapabilities {
        override val supportsAutoBackup = true
        override val supportsBackupConditions = false
        override val supportsStartWithComputer = false
        override val requiresPermissions = false
        override val supportsPullToRefresh = false
        override val supportsAppLock = false
        override val usesRemoteControl = false
        override val supportsScreenCaptureBlocking = false
        override val supportsDynamicColor = false
        override val usesPointerSelection = false
    }
}
