package com.drdisagree.diskgram.desktop

import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.files.AppStoragePaths
import com.drdisagree.diskgram.core.media.MediaSourceFactory
import com.drdisagree.diskgram.domain.model.DriveFile
import com.drdisagree.diskgram.domain.model.FileQuerySpec
import com.drdisagree.diskgram.domain.repository.FileRepository
import com.drdisagree.diskgram.domain.repository.TransferRepository
import com.drdisagree.diskgram.domain.repository.TrashRepository
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.drdisagree.diskgram.data.repository.ChannelEntry
import java.io.File
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.URI
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class DavFailure(val status: Int) : Exception()
private fun <T> AppResult<T>.value(): T = when (this) {
    is AppResult.Success -> value
    is AppResult.Failure -> throw DavFailure(409)
}

internal class ExplorerBandwidth(private val megabytes: Int) {
    private var next: Long? = null

    @Synchronized fun reserve(bytes: Int, now: Long): Long {
        if (megabytes <= 0 || bytes <= 0) return 0L
        val backlog = next?.let { (it - now).coerceAtLeast(0L) } ?: 0L
        val duration = bytes * 1_000_000_000L / (megabytes * 1_048_576L)
        next = now + backlog + duration
        return backlog
    }

    suspend fun pace(bytes: Int) {
        val nanos = reserve(bytes, System.nanoTime())
        if (nanos > 0) kotlinx.coroutines.delay((nanos + 999_999) / 1_000_000)
    }
}

internal class ExplorerWebDav(
    private val files: FileRepository, private val transfers: TransferRepository,
    private val trash: TrashRepository, private val media: MediaSourceFactory,
    private val storage: AppStoragePaths, private val conversations: ExplorerConversations,
    private val accessible: suspend () -> Boolean
) : AutoCloseable {
    private data class Node(val id: String?, val parent: String?, val name: String, val time: Long, val file: DriveFile? = null, val library: Boolean = false, val branch: String = "", val entry: ChannelEntry? = null)
    private val root = Node(null, null, "", System.currentTimeMillis())
    @Volatile private var projection: Map<String, Node> = emptyMap()
    private val projectionPath = ".diskgram-" + UUID.randomUUID()
    val projectionUrl get() = URI(url).path + projectionPath + "/"
    val syncActivity = java.util.concurrent.atomic.AtomicLong()
    private val token = UUID.randomUUID().toString()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 16)
    private val pool = Executors.newFixedThreadPool(6) { r -> Thread(r, "DiskGram Explorer").apply { isDaemon = true } }
    private val writes = Mutex()
    var bandwidth = ExplorerBandwidth(0)
    @Volatile var readOnly = false
    @Volatile var paused = false
    private val mutations = java.util.ArrayDeque<Long>()
    private fun limitDestructiveChanges() {
        val now = System.nanoTime()
        while (mutations.isNotEmpty() && now - mutations.first > 60_000_000_000L) mutations.removeFirst()
        if (mutations.size >= 20) throw DavFailure(429)
        mutations.addLast(now)
    }
    val port get() = server.address.port
    val url get() = "http://127.0.0.1:$port/$token/"
    val unc get() = "\\\\127.0.0.1@$port\\DavWWWRoot\\$token"

    fun start() {
        server.executor = pool
        server.createContext("/") { x ->
            try { runBlocking { handle(x) } }
            catch (e: DavFailure) { runCatching { x.sendResponseHeaders(e.status, -1) } }
            catch (_: Exception) { runCatching { x.sendResponseHeaders(500, -1) } }
            finally { x.close() }
        }
        server.start()
    }
    override fun close() { server.stop(0); pool.shutdownNow() }

    private suspend fun children(node: Node): List<Node> {
        if (node.file != null) throw DavFailure(409)
        if (node.library) {
            val view = conversations.index()
            val dirs = view.folders[node.branch].orEmpty().map { name ->
                Node(null, null, name, 0, library = true, branch = listOf(node.branch, name).filter { it.isNotEmpty() }.joinToString("/"))
            }
            return dirs + view.files[node.branch].orEmpty().map { (name, item) ->
                val f = item.file()
                Node(f.id, null, name, f.modifiedAt, f, library = true, entry = item)
            }
        }
        val folders = files.observeFolders(node.id, false, false).first()
        val entries = files.observeFiles(FileQuerySpec(folderId = node.id, filterByFolder = true)).first()
        val regular = folders.map { Node(it.id, node.id, it.name, it.modifiedAt) } +
            entries.map { Node(it.id, node.id, it.name, it.modifiedAt, it) }
        if (node != root || !conversations.hasSources()) return regular
        val label = com.drdisagree.diskgram.core.files.FileNameUtils.uniqueName("Conversas do Telegram") { candidate -> regular.any { it.name.equals(candidate, true) } }
        return regular + Node(null, null, label, 0, library = true)
    }

    suspend fun snapshot(includeGallery: Boolean, onlyGallery: Boolean = false): List<CloudItem> {
        if (!accessible()) throw DavFailure(403)
        val nodes = linkedMapOf<String, Node>()
        val output = mutableListOf<CloudItem>()
        suspend fun visit(folder: Node, path: String, depth: Int) {
            check(depth < 100) { "Estrutura de pastas muito profunda." }
            val entries = children(folder)
            for (node in entries) {
                if (depth == 0 && (node.library && !includeGallery || !node.library && onlyGallery)) continue
                // Project a single canonical copy, not every virtual view.
                if (node.library && depth == 1 && node.branch != "Por conversa") continue
                if (!safeSegment(node.name)) continue
                val next = if (path.isEmpty()) node.name else "$path/${node.name}"
                val f = node.file
                if (f == null) visit(node, next, depth + 1) else {
                    val key = digest("${f.id}:${f.sizeBytes}:${f.modifiedAt}:${f.remoteUniqueId}")
                    nodes[key] = node
                    output += CloudItem(key, next, f.sizeBytes, f.modifiedAt, node.library)
                }
            }
        }
        visit(root, "", 0)
        if (!accessible()) throw DavFailure(403)
        projection = nodes
        return output
    }

    suspend fun libraryName(): String? = children(root).firstOrNull { it.library }?.name

    private suspend fun find(parts: List<String>): Node? {
        var node = root
        for (part in parts) {
            if (node.file != null) return null
            if (!node.library) {
                node = children(node).firstOrNull { it.name.equals(part, true) } ?: return null
                continue
            }
            // Metadata probes for a single file must not materialize all its siblings.
            val view = conversations.index()
            val dir = view.folders[node.branch]?.firstOrNull { it.equals(part, true) }
            if (dir != null) {
                node = Node(null, null, dir, 0, library = true,
                    branch = if (node.branch.isEmpty()) dir else node.branch + "/" + dir)
            } else {
                val entries = view.files[node.branch] ?: return null
                val key = if (part in entries) part else entries.keys.firstOrNull { it.equals(part, true) } ?: return null
                val entry = entries.getValue(key)
                val file = entry.file()
                node = Node(file.id, null, key, file.modifiedAt, file, library = true, entry = entry)
            }
        }
        return node
    }

    private fun path(uri: URI): List<String> {
        val segments = uri.path.trim('/').split('/')
        if (segments.firstOrNull() != token) throw DavFailure(404)
        return segments.drop(1).also { parts ->
            if (parts.any { it.isEmpty() || it == "." || it == ".." || it.any { c -> c.code < 32 || c in "\\:*?\"<>|" } })
                throw DavFailure(400)
        }
    }

    private suspend fun handle(x: HttpExchange) {
        val method = x.requestMethod
        if (x.requestHeaders.getFirst("Origin") != null) throw DavFailure(403)
        if (method == "OPTIONS") {
            x.responseHeaders.set("DAV", "1")
            x.responseHeaders.set("MS-Author-Via", "DAV")
            x.responseHeaders.set("Allow", "OPTIONS, PROPFIND, HEAD, GET, PUT, MKCOL, MOVE, COPY, DELETE")
            x.sendResponseHeaders(200, -1)
            return
        }
        val parts = path(x.requestURI)
        if (!accessible()) throw DavFailure(403)
        if (parts.firstOrNull() == projectionPath) {
            if (method != "GET" || parts.size != 2) throw DavFailure(403)
            val node = projection[parts.last()] ?: throw DavFailure(404)
            if (!node.library) {
                val live = files.getFile(requireNotNull(node.id)) ?: throw DavFailure(404)
                if (live.isHidden || live.isArchived || live.isTrashed || live.modifiedAt != node.time ||
                    live.sizeBytes != node.file?.sizeBytes) throw DavFailure(403)
                read(x, node.copy(file = live))
            } else read(x, node)
            return
        }
        if (method == "PROPFIND" || method == "GET" || method == "HEAD") {
            val node = find(parts) ?: throw DavFailure(404)
            if (method == "PROPFIND") properties(x, parts, node) else read(x, node)
            return
        }
        if (parts.isEmpty() || readOnly || paused) throw DavFailure(403)
        writes.withLock {
            if (!accessible()) throw DavFailure(403)
            val parent = find(parts.dropLast(1)) ?: throw DavFailure(409)
            val old = children(parent).firstOrNull { it.name.equals(parts.last(), true) }
            if (parent.library || old?.library == true) throw DavFailure(403)
            if (method == "DELETE" || method == "MOVE" || method == "PUT" && old != null) limitDestructiveChanges()
            val code = when (method) {
                "MKCOL" -> {
                    if (old != null) throw DavFailure(405)
                    files.createFolder(parent.id, parts.last()).value()
                    201
                }
                "PUT" -> put(x, parent, parts.last(), old)
                "DELETE" -> { remove(old ?: throw DavFailure(404)); 204 }
                "MOVE", "COPY" -> moveOrCopy(x, old ?: throw DavFailure(404), parts)
                else -> throw DavFailure(405)
            }
            syncActivity.incrementAndGet()
            x.sendResponseHeaders(code, -1)
        }
    }

    private suspend fun remove(node: Node) {
        val id = node.id ?: throw DavFailure(403)
        if (node.file == null) trash.moveFolderToTrash(id).value() else trash.moveFilesToTrash(listOf(id)).value()
    }

    private suspend fun moveOrCopy(x: HttpExchange, node: Node, source: List<String>): Int {
        val to = URI(x.requestHeaders.getFirst("Destination") ?: throw DavFailure(400))
        if (to.isAbsolute && (to.host != "127.0.0.1" || to.port != port)) throw DavFailure(403)
        val dest = path(to)
        if (dest.isEmpty() || dest.take(source.size).map { it.lowercase() } == source.map { it.lowercase() }) throw DavFailure(409)
        val parent = find(dest.dropLast(1)) ?: throw DavFailure(409)
        if (parent.library) throw DavFailure(403)
        if (children(parent).any { it.name.equals(dest.last(), true) }) throw DavFailure(412)
        val id = requireNotNull(node.id)
        if (x.requestMethod == "COPY") {
            copyTree(node, parent.id, dest.last())
        } else if (node.file == null) {
            if (parent.id != node.parent) files.moveFolder(id, parent.id).value()
            if (node.name != dest.last()) files.renameFolder(id, dest.last()).value()
        } else {
            if (parent.id != node.parent) files.moveFiles(listOf(id), parent.id).value()
            if (node.name != dest.last()) files.renameFile(id, dest.last()).value()
        }
        return 201
    }

    private suspend fun copyTree(node: Node, parent: String?, name: String) {
        if (node.file == null) {
            val made = files.createFolder(parent, name).value()
            children(node).forEach { copyTree(it, made.id, it.name) }
        } else {
            // The repository can choose a suffix when copying into the same folder.
            val oldIds = files.observeFiles(FileQuerySpec(folderId = parent, filterByFolder = true)).first().map { it.id }.toSet()
            files.copyFiles(listOf(node.file.id), parent).value()
            val copy = files.observeFiles(FileQuerySpec(folderId = parent, filterByFolder = true)).first()
                .singleOrNull { it.id !in oldIds } ?: throw DavFailure(409)
            if (copy.name != name) files.renameFile(copy.id, name).value()
        }
    }

    private suspend fun put(x: HttpExchange, parent: Node, name: String, old: Node?): Int {
        if (old != null && old.file == null) throw DavFailure(409)
        val dir = File(storage.filesDir, "imports").also { it.mkdirs() }
        val stage = File(dir, UUID.randomUUID().toString())
        var registered = false
        try {
            stage.outputStream().use { out ->
                x.requestBody.use { input ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        bandwidth.pace(count)
                        if (paused) throw DavFailure(403)
                        out.write(buffer, 0, count)
                    }
                }
            }
            if (!accessible()) throw DavFailure(403)
            val newFile = files.importLocalFile(stage.path, parent.id, name).value()
            registered = true
            transfers.enqueueUpload(newFile.id).value()
            if (old != null) {
                remove(old)
                if (newFile.name != name) files.renameFile(newFile.id, name).value()
            }
            return if (old == null) 201 else 204
        } finally { if (!registered) stage.delete() }
    }

    private fun escape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    private fun href(parts: List<String>, directory: Boolean): String {
        val path = (listOf(token) + parts).joinToString("/", prefix = "/") + if (directory) "/" else ""
        return escape(URI(null, null, path, null).toASCIIString())
    }
    private suspend fun properties(x: HttpExchange, parts: List<String>, node: Node) {
        val depth = x.requestHeaders.getFirst("Depth") ?: "1"
        if (depth !in listOf("0", "1")) throw DavFailure(403)
        val nodes = mutableListOf(parts to node)
        if (depth == "1" && node.file == null) children(node).forEach { nodes += (parts + it.name) to it }
        val xml = buildString {
            append("""<?xml version="1.0" encoding="utf-8"?><D:multistatus xmlns:D="DAV:">""")
            for ((segments, item) in nodes) {
                val dir = item.file == null
                val time = Instant.ofEpochMilli(item.time)
                append("<D:response><D:href>${href(segments, dir)}</D:href><D:propstat><D:prop>")
                append("<D:displayname>${escape(item.name)}</D:displayname>")
                append("<D:resourcetype>${if (dir) "<D:collection/>" else ""}</D:resourcetype>")
                append("<D:creationdate>$time</D:creationdate>")
                append("<D:getlastmodified>${DateTimeFormatter.RFC_1123_DATE_TIME.format(time.atZone(ZoneOffset.UTC))}</D:getlastmodified>")
                append("<D:getcontentlength>${item.file?.sizeBytes ?: 0}</D:getcontentlength>")
                append("<D:getcontenttype>${escape(item.file?.mimeType ?: "httpd/unix-directory")}</D:getcontenttype>")
                append("</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>")
            }
            append("</D:multistatus>")
        }.toByteArray()
        x.responseHeaders.set("Content-Type", "application/xml; charset=utf-8")
        x.sendResponseHeaders(207, xml.size.toLong())
        x.responseBody.write(xml)
    }

    private suspend fun read(x: HttpExchange, node: Node) {
        if (paused && node.entry != null) throw DavFailure(503)
        val f = if (node.entry != null && x.requestMethod == "GET") conversations.resolve(node.entry)
            else node.file ?: throw DavFailure(405)
        val size = f.sizeBytes
        val range = x.requestHeaders.getFirst("Range")
        var start = 0L
        var end = size - 1
        if (range != null) {
            val m = Regex("""bytes=(\d*)-(\d*)""").matchEntire(range) ?: throw DavFailure(416)
            val left = m.groupValues[1].toLongOrNull()
            val right = m.groupValues[2].toLongOrNull()
            if (left == null && right == null) throw DavFailure(416)
            start = left ?: (size - requireNotNull(right)).coerceAtLeast(0)
            if (left != null && right != null) end = minOf(end, right)
            if (start > end) throw DavFailure(416)
            x.responseHeaders.set("Content-Range", "bytes $start-$end/$size")
        }
        val length = end - start + 1
        x.responseHeaders.set("Accept-Ranges", "bytes")
        x.responseHeaders.set("Content-Type", f.mimeType)
        x.responseHeaders.set("Content-Length", length.toString())
        val code = if (range == null) 200 else 206
        if (x.requestMethod == "HEAD" || length <= 0L) { x.sendResponseHeaders(code, -1); return }
        // Set ETag for cache validation
        val etag = "\"${f.id}-${size}\""
        x.responseHeaders.set("ETag", etag)
        // If-None-Match check for GET (304 Not Modified)
        val ifNoneMatch = x.requestHeaders.getFirst("If-None-Match")
        if (ifNoneMatch != null && ifNoneMatch == etag) {
            x.sendResponseHeaders(304, -1)
            return
        }
        val local = f.localPath?.let(::File)?.takeIf { it.isFile && it.length() == size }
        if (local == null && paused) throw DavFailure(503)
        val remote = if (local == null) media.sourceFor(f) ?: throw DavFailure(503) else null
        try {
            x.sendResponseHeaders(code, length)
            if (local != null) RandomAccessFile(local, "r").use { input ->
                input.seek(start)
                val buf = ByteArray(256 * 1024)
                var left = length
                while (left > 0) {
                    val n = input.read(buf, 0, minOf(left,buf.size.toLong()).toInt())
                    if (n < 0) break
                    bandwidth.pace(n)
                    x.responseBody.write(buf, 0, n)
                    left -= n
                }
            } else {
                var pos = start
                while (pos <= end) {
                    if (paused) break
                    val bytes = requireNotNull(remote).read(pos, minOf(256 * 1024L, end - pos + 1).toInt())
                    if (bytes.isEmpty()) break
                    bandwidth.pace(bytes.size)
                    if (paused) throw DavFailure(403)
                    x.responseBody.write(bytes)
                    pos += bytes.size
                }
            }
        } finally { remote?.close() }
    }
}
