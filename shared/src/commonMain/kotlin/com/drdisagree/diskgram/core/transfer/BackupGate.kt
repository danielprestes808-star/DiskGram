package com.drdisagree.diskgram.core.transfer

import com.drdisagree.diskgram.core.network.NetworkStatus
import com.drdisagree.diskgram.domain.model.BackupHold
import com.drdisagree.diskgram.domain.model.UserPreferences

/** Applies to backup transfers only; uploads and downloads the user starts are never held. */
object BackupGate {

    fun hold(prefs: UserPreferences, network: NetworkStatus, charging: Boolean): BackupHold? = when {
        prefs.backupChargingOnly && !charging -> BackupHold.CHARGER
        prefs.backupWifiOnly && network != NetworkStatus.UNMETERED -> BackupHold.WIFI
        else -> null
    }
}
