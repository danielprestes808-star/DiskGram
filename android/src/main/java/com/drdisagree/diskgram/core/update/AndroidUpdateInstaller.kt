package com.drdisagree.diskgram.core.update

import android.app.ActivityManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.drdisagree.diskgram.BuildConfig
import com.drdisagree.diskgram.R
import java.io.File

class AndroidUpdateInstaller(private val context: Context) : UpdateInstaller {
    override val directory = File(context.cacheDir, "updates")
    override fun names(version: String): List<String> {
        val types = if (BuildConfig.DEBUG) listOf("debug", "release") else listOf("release")
        return types.flatMap { type -> (Build.SUPPORTED_ABIS.toList() + "universal").map { "DiskGram-$version-$it-$type.apk" } }
    }

    @Suppress("DEPRECATION")
    override fun install(file: File, asset: UpdateAsset, manual: Boolean): Boolean {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val candidate = pm.getPackageArchiveInfo(file.path, flags) ?: return false
        val current = pm.getPackageInfo(context.packageName, flags)
        if (candidate.packageName != current.packageName) return false
        if (Build.VERSION.SDK_INT >= 28) {
            if (candidate.longVersionCode <= current.longVersionCode) return false
            val installed = current.signingInfo?.apkContentsSigners?.toSet() ?: return false
            val signers = candidate.signingInfo ?: return false
            if (signers.hasMultipleSigners()) {
                if (installed != signers.apkContentsSigners.toSet()) return false
            } else if (!signers.signingCertificateHistory.toSet().containsAll(installed)) return false
        } else if (candidate.versionCode <= current.versionCode || candidate.signatures?.toSet() != current.signatures?.toSet()) return false

        if (!pm.canRequestPackageInstalls()) {
            if (!manual) return false
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            return true
        }
        val manager = pm.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = manager.createSession(params)
        try {
            manager.openSession(id).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { output ->
                    file.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val result = PendingIntent.getBroadcast(context, id, Intent(context, UpdateInstallReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or mutable)
                session.commit(result.intentSender)
            }
        } catch (e: Exception) { manager.abandonSession(id); throw e }
        return true
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val notifications = context.getSystemService(NotificationManager::class.java)
        if (status == PackageInstaller.STATUS_SUCCESS) { notifications.cancel(UPDATE_ID); return }
        if (status == PackageInstaller.STATUS_FAILURE_ABORTED) { notifications.cancel(UPDATE_ID); return }
        val next = if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
        } else context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        val action = PendingIntent.getActivity(context, UPDATE_ID, next, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val message = if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) R.string.update_confirm_install else R.string.update_install_failed
        val notification = NotificationCompat.Builder(context, "updates").setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.app_name)).setContentText(context.getString(message))
            .setAutoCancel(true).setContentIntent(action).build()
        notifications.notify(UPDATE_ID, notification)
        val process = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND)
            context.startActivity(next)
    }
    private companion object { const val UPDATE_ID = 34507 }
}
