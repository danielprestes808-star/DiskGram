package com.drdisagree.diskgram.presentation.onboarding

import com.drdisagree.diskgram.presentation.common.UiText

import com.drdisagree.diskgram.core.telegram.CodeDeliveryChannel
import com.drdisagree.diskgram.core.telegram.StorageChannel
import com.drdisagree.diskgram.domain.model.Country

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val working: Boolean = false,
    val error: UiText? = null,
    val codePhoneNumber: String = "",
    val codeChannel: CodeDeliveryChannel = CodeDeliveryChannel.TELEGRAM_APP,
    val codeLength: Int? = null,
    val passwordHint: String? = null,
    val registrationRequired: Boolean = false,
    val qrLink: String? = null,
    val qrMode: Boolean = false,
    val qrRequested: Boolean = false,
    val countries: List<Country> = emptyList(),
    val countryLoadState: CountryLoadState = CountryLoadState.LOADING,
    val selectedCountry: Country? = null,
    val selectedChatId: Long? = null,
    val possibleDiscos: List<StorageChannel> = emptyList(),
    val backupDcim: Boolean = true,
    val cameraFolderAvailable: Boolean = true,
    val backupConditionsAvailable: Boolean = true,
    val backupPictures: Boolean = true,
    val backupMovies: Boolean = false,
    val backupDesktop: Boolean = true,
    val backupDocuments: Boolean = true,
    val backupDownloads: Boolean = true,
    val backupMusic: Boolean = true,
    val desktopFolderAvailable: Boolean = false,
    val documentsFolderAvailable: Boolean = false,
    val downloadsFolderAvailable: Boolean = false,
    val musicFolderAvailable: Boolean = false,
    val autoBackupEnabled: Boolean = true,
    val wifiOnly: Boolean = false,
    val finishing: Boolean = false
)
