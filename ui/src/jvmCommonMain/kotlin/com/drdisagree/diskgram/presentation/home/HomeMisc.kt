package com.drdisagree.diskgram.presentation.home

import com.drdisagree.diskgram.core.network.NetworkStatus
import com.drdisagree.diskgram.core.permissions.AppPermission
import com.drdisagree.diskgram.core.telegram.TelegramConnectionState
import com.drdisagree.diskgram.domain.model.BackupHold
import com.drdisagree.diskgram.domain.model.BackupSession
import com.drdisagree.diskgram.domain.model.DriveChannel

internal data class HomeMisc(
    val syncing: Boolean,
    val session: BackupSession?,
    val connection: TelegramConnectionState,
    val network: NetworkStatus,
    val missing: List<AppPermission>,
    val activeDrive: DriveChannel?,
    val autoBackupEnabled: Boolean,
    val appLockEnabled: Boolean,
    val showArchivedSection: Boolean,
    val showHiddenSection: Boolean,
    val showRecentSection: Boolean,
    val backupHold: BackupHold?
)
