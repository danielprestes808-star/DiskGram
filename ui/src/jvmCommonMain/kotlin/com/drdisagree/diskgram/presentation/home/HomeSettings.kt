package com.drdisagree.diskgram.presentation.home

import com.drdisagree.diskgram.domain.model.DriveChannel
import com.drdisagree.diskgram.domain.model.UserPreferences

internal data class HomeSettings(
    val prefs: UserPreferences,
    val syncing: Boolean,
    val activeDrive: DriveChannel?,
    val charging: Boolean
)
