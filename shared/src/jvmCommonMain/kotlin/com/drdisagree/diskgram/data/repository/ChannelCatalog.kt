package com.drdisagree.diskgram.data.repository

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.drdisagree.diskgram.core.telegram.RemoteDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ChannelEntry(
    val chat: Long, val message: Long, val name: String, val mime: String,
    val date: Long, val thumb: ByteArray?, val kind: String
)

/** Kinds stored in the catalog. They drive the gallery filters. */
object ChannelKind {
    const val IMAGE = "image"
    const val VIDEO = "video"
    const val AUDIO = "audio"
    const val GIF = "gif"
    const val FILE = "file"

    fun of(mime: String, animation: Boolean = false): String = when {
        animation -> GIF
        mime.startsWith("image/") -> IMAGE
        mime.startsWith("video/") -> VIDEO
        mime.startsWith("audio/") -> AUDIO
        else -> FILE
    }
}

/**
 * Local index of channel media metadata. Nothing is copied or downloaded: entries only keep what
 * Telegram already reports, so protected channels can be indexed too.
 */
open class ChannelCatalog(private val file: File) {
    private val db by lazy {
        file.parentFile?.mkdirs()
        BundledSQLiteDriver().open(file.absolutePath).also { connection ->
            connection.prepare("CREATE TABLE IF NOT EXISTS media(scope TEXT,chat INTEGER,msg INTEGER,name TEXT,mime TEXT,date INTEGER,thumb BLOB,kind TEXT,PRIMARY KEY(scope,chat,msg))").use { it.step() }
            // Catalogs created before kinds existed only stored media MIME types.
            runCatching {
                connection.prepare("ALTER TABLE media ADD COLUMN kind TEXT").use { it.step() }
            }
            connection.prepare("UPDATE media SET kind = CASE WHEN kind IS NULL OR kind = '' THEN CASE WHEN mime LIKE 'image/%' THEN 'image' WHEN mime LIKE 'video/%' THEN 'video' WHEN mime LIKE 'audio/%' THEN 'audio' ELSE 'file' END ELSE kind END").use { it.step() }
            connection.prepare("CREATE INDEX IF NOT EXISTS timeline ON media(scope,date DESC,chat,msg DESC)").use { it.step() }
            connection.prepare("CREATE INDEX IF NOT EXISTS kinded ON media(scope,kind,date DESC)").use { it.step() }
        }
    }

    open suspend fun add(
        scope: String, item: RemoteDocument, mime: String, kind: String = ChannelKind.of(mime)
    ) = withContext(Dispatchers.IO) {
        synchronized(this@ChannelCatalog) {
            db.prepare("INSERT OR IGNORE INTO media(scope,chat,msg,name,mime,date,thumb,kind) VALUES(?,?,?,?,?,?,?,?)").use {
                it.bindText(1, scope)
                it.bindLong(2, item.chatId)
                it.bindLong(3, item.messageId)
                it.bindText(4, item.fileName)
                it.bindText(5, mime)
                it.bindLong(6, item.dateSeconds.toLong())
                val thumb = item.miniThumbnail
                if (thumb == null) it.bindNull(7) else it.bindBlob(7, thumb)
                it.bindText(8, kind)
                it.step()
            }
            db.prepare("SELECT changes()").use { it.step() && it.getLong(0) == 1L }
        }
    }

    suspend fun list(scope: String, ids: List<Long>, kind: String, search: String, offset: Int) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList<ChannelEntry>()
        synchronized(this@ChannelCatalog) {
            val sql = "SELECT chat,msg,name,mime,date,thumb,kind FROM media WHERE scope=? AND chat IN (${ids.joinToString()}) " +
                "AND (? = '' OR kind = ?) AND instr(lower(name),lower(?))>0 " +
                "ORDER BY date DESC,chat,msg DESC LIMIT 61 OFFSET ?"
            db.prepare(sql).use { q ->
                q.bindText(1, scope)
                q.bindText(2, kind)
                q.bindText(3, kind)
                q.bindText(4, search)
                q.bindLong(5, offset.toLong())
                buildList {
                    while (q.step()) add(ChannelEntry(q.getLong(0), q.getLong(1), q.getText(2), q.getText(3),
                        q.getLong(4), if (q.isNull(5)) null else q.getBlob(5), q.getText(6)))
                }
            }
        }
    }
}
