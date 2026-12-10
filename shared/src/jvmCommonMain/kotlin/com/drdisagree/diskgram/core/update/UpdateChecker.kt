package com.drdisagree.diskgram.core.update

import com.drdisagree.diskgram.core.common.SafeLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

/**
 * An anonymous read of a public endpoint, so a check reveals no more than visiting the releases
 * page.
 */
class UpdateChecker(
    private val currentVersion: String,
    private val installer: UpdateInstaller? = null
) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun newerRelease(): AppRelease? = withContext(Dispatchers.IO) {
        parseRelease(fetchLatest())
    }

    internal fun parseRelease(payload: String): AppRelease? {
        val release = json.decodeFromString(GitHubRelease.serializer(), payload)
        if (release.draft || release.preRelease) return null
        val latest = release.tag.removePrefix("v").trim()
        if (!latest.matches(Regex("[0-9]+(?:[.][0-9]+){1,3}")) || !isNewer(latest, currentVersion)) return null

        return AppRelease(
            version = latest,
            notes = release.body.orEmpty().trim(),
            pageUrl = "${AppLinks.RELEASES}/tag/${release.tag}",
            assets = release.assets.mapNotNull { asset ->
                val digest = asset.digest?.takeIf { it.matches(Regex("sha256:[0-9a-f]{64}")) } ?: return@mapNotNull null
                if (asset.url != "${AppLinks.RELEASES}/download/${release.tag}/${asset.name}" || asset.size <= 0) return@mapNotNull null
                UpdateAsset(asset.name, asset.url, asset.size, digest.removePrefix("sha256:"))
            }
        )
    }

    val progress = kotlinx.coroutines.flow.MutableStateFlow(UpdateProgress.IDLE)
    @Volatile private var scheduled: String? = null
    private val installLock = kotlinx.coroutines.sync.Mutex()

    suspend fun install(release: AppRelease, manual: Boolean, allowed: suspend () -> Boolean = { true }): Boolean =
        withContext(Dispatchers.IO) {
            val target = installer ?: return@withContext false
            installLock.lock()
            try {
                if (scheduled == release.version && !manual) return@withContext true
                val asset = target.names(release.version).firstNotNullOfOrNull { name -> release.assets.singleOrNull { it.name == name } }
                    ?: return@withContext false
                if (!allowed()) return@withContext false
                progress.value = UpdateProgress.DOWNLOADING
                val file = downloadVerified(asset, target.directory)
                val accepted = allowed() && target.install(file, asset, manual)
                if (accepted) {
                    if (target.acceptedState == UpdateProgress.INSTALL_ON_EXIT) scheduled = release.version
                    progress.value = target.acceptedState
                }
                accepted
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { SafeLog.w(TAG, "Update installation failed", e); false }
            finally { if (progress.value == UpdateProgress.DOWNLOADING) progress.value = UpdateProgress.IDLE; installLock.unlock() }
        }

    fun cancelAutomatic() {
        installer?.cancelAutomatic()
        scheduled = null
        progress.value = UpdateProgress.IDLE
    }

    private fun fetchLatest(): String {
        val connection = (URL(RELEASES_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        return try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                error("HTTP ${connection.responseCode}")
            }
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    /** Compares dotted numbers so 1.10 counts as newer than 1.9. */
    private fun isNewer(candidate: String, current: String): Boolean {
        val left = candidate.numbers()
        val right = current.removePrefix("v").numbers()
        if (left.isEmpty()) return false
        for (index in 0 until maxOf(left.size, right.size)) {
            val a = left.getOrElse(index) { 0 }
            val b = right.getOrElse(index) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun String.numbers(): List<Int> = split('.', '-', '_')
        .mapNotNull { part -> part.takeWhile(Char::isDigit).toIntOrNull() }

    private companion object {
        const val TAG = "UpdateChecker"
        const val RELEASES_URL =
            "https://api.github.com/repos/danielprestes808-star/DiskGram/releases/latest"
        const val USER_AGENT = "DiskGram"
        const val TIMEOUT_MS = 15_000
    }
}
