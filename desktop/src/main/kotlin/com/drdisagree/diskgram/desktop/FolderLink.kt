package com.drdisagree.diskgram.desktop

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID

internal enum class LinkMode { BACKUP, MIRROR, BOTH }
internal data class FolderLink(val local: String, val remote: String, val mode: LinkMode)
internal data class LinkResult(val sent: Int, val received: Int, val conflicts: Int)

/** Only propagate changes from a known baseline. A missing file is never a delete request. */
internal class FolderReplicator(private val journal: File) {
    private fun entries(root: Path): Map<String, Path> {
        check(Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))
        val result = mutableMapOf<String, Path>()
        Files.walk(root).use { paths ->
            paths.filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }.forEach { path ->
                val relative = root.relativize(path)
                if (relative.none { it.toString().startsWith(".") || !safeSegment(it.toString()) } &&
                    !Files.isHidden(path) && path.toRealPath().startsWith(root.toRealPath())) {
                    result[relative.toString()] = path
                }
            }
        }
        return result
    }

    private fun stamp(file: Path?) = if (file == null) "-" else "${Files.size(file)}:${Files.getLastModifiedTime(file).toMillis()}"
    private fun hash(file: Path): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.toFile().inputStream().use { stream ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                md.update(buffer, 0, read)
            }
        }
        return java.util.HexFormat.of().formatHex(md.digest())
    }

    suspend fun sync(local: Path, remote: Path, mode: LinkMode, permitted: suspend () -> Boolean): LinkResult {
        check(!local.startsWith(remote) && !remote.startsWith(local))
        val previous = Properties()
        if (journal.exists()) journal.inputStream().use(previous::load)
        val left = entries(local)
        val right = entries(remote)
        var sent = 0
        var received = 0
        var conflicts = 0
        for (name in left.keys + right.keys) {
            currentCoroutineContext().ensureActive()
            check(permitted()) { "Vínculo pausado." }
            val a = left[name]
            val b = right[name]
            val key = digest(name)
            val baseline = previous.getProperty(key)?.split('|')
            val localStamp = stamp(a)
            val remoteStamp = stamp(b)
            val signature = "$localStamp|$remoteStamp"
            if (previous.getProperty(key) == signature) continue
            val upload = when {
                a == null -> if (mode == LinkMode.BACKUP) continue else false
                b == null -> if (mode == LinkMode.MIRROR) continue else true
                hash(a) == hash(b) -> { previous.setProperty(key, signature); continue }
                baseline == null -> { conflicts++; continue }
                baseline[1] == remoteStamp && mode != LinkMode.MIRROR -> true
                baseline[0] == localStamp && mode != LinkMode.BACKUP -> false
                else -> { conflicts++; continue }
            }
            val source = requireNotNull(if (upload) a else b)
            val root = if (upload) remote else local
            val dest = root.resolve(name).normalize()
            check(dest.startsWith(root))
            var parent = root
            for (part in root.relativize(dest.parent)) {
                parent = parent.resolve(part)
                if (!Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(parent)
                check(Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS) && parent.toRealPath().startsWith(root.toRealPath()))
            }
            val temp = dest.resolveSibling(".dg-" + UUID.randomUUID())
            val expected = if (upload) remoteStamp else localStamp
            try {
                Files.copy(source, temp)
                if (!permitted() || hash(source) != hash(temp) || Files.isSymbolicLink(dest) ||
                    stamp(dest.takeIf { Files.exists(it) }) != expected) { conflicts++; continue }
                if (expected != "-") {
                    // Keep prior versions outside the replicated set, even if the last move fails.
                    val archive = dest.resolveSibling(".dg-previous-" + UUID.randomUUID())
                    Files.move(dest, archive)
                    try { Files.move(temp, dest) }
                    catch (e: Exception) {
                        if (!Files.exists(dest)) Files.move(archive, dest)
                        throw e
                    }
                } else Files.move(temp, dest)
                if (upload) sent++ else received++
                previous.setProperty(key, stamp(local.resolve(name)) + "|" + stamp(remote.resolve(name)))
            } finally { Files.deleteIfExists(temp) }
        }
        journal.parentFile.mkdirs()
        val temp = File.createTempFile("link-", ".tmp", journal.parentFile)
        temp.outputStream().use { previous.store(it, null) }
        Files.move(temp.toPath(), journal.toPath(), StandardCopyOption.REPLACE_EXISTING)
        return LinkResult(sent, received, conflicts)
    }
}
