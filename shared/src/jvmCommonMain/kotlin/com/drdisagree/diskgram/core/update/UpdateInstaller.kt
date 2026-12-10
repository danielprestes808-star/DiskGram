package com.drdisagree.diskgram.core.update

import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

enum class UpdateProgress { IDLE, DOWNLOADING, INSTALL_ON_EXIT, SENT_TO_SYSTEM }

interface UpdateInstaller {
    val acceptedState get() = UpdateProgress.SENT_TO_SYSTEM
    val directory: File
    fun names(version: String): List<String>
    fun install(file: File, asset: UpdateAsset, manual: Boolean): Boolean
    fun cancelAutomatic() {}
}

private fun digest(file: File): String {
    val hash = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            hash.update(buffer, 0, n)
        }
    }
    return hash.digest().joinToString("") { "%02x".format(it) }
}

internal fun matchesAsset(file: File, asset: UpdateAsset) =
    file.isFile && file.length() == asset.size && digest(file) == asset.sha256

internal suspend fun downloadVerified(asset: UpdateAsset, dir: File): File {
    require(asset.name.matches(Regex("[A-Za-z0-9._-]+")) && asset.name.startsWith("DiskGram-"))
    require(asset.url.startsWith(AppLinks.RELEASES + "/download/"))
    dir.mkdirs()
    val target = File(dir, asset.name)
    if (matchesAsset(target, asset)) return target
    val temp = File.createTempFile("download-", ".part", dir)
    try {
        var uri = URI(asset.url)
        repeat(5) {
            require(uri.scheme == "https" && uri.userInfo == null && uri.port == -1 &&
                uri.host in setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
            val conn = uri.toURL().openConnection() as HttpURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15000
                conn.readTimeout = 60000
                conn.setRequestProperty("User-Agent", "DiskGram")
                if (conn.responseCode in listOf(301,302,303,307,308)) {
                    uri = uri.resolve(requireNotNull(conn.getHeaderField("Location")))
                    return@repeat
                }
                check(conn.responseCode == 200)
                conn.inputStream.buffered().use { input ->
                    temp.outputStream().buffered().use { out ->
                        val buf = ByteArray(65536)
                        var total = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            check(total <= asset.size)
                            out.write(buf,0,n)
                        }
                    }
                }
                check(matchesAsset(temp, asset)) { "Invalid update digest or size" }
                if (target.exists()) check(target.delete())
                check(temp.renameTo(target))
                return target
            } finally { conn.disconnect() }
        }
        error("Too many release redirects")
    } finally { temp.delete() }
}
