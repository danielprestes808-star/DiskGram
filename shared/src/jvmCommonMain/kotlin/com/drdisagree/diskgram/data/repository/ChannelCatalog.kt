package com.drdisagree.diskgram.data.repository

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.drdisagree.diskgram.core.telegram.RemoteDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ChannelEntry(
    val chat: Long, val message: Long, val name: String, val mime: String,
    val date: Long, val thumb: ByteArray?, val kind: String,
    val bytes: Long = 0, val duration: Long = 0, val height: Long = 0,
    val favorite: Boolean = false, val later: Boolean = false, val hidden: Boolean = false,
    val album: String = "", val position: Long = 0, val played: Long = 0, val scope: String = "",
    val indexedAt: Long = 0
)

enum class Shelf { ALL, FAVORITES, LATER, HISTORY, RESUME, DUPLICATES, HIDDEN }

data class MediaFilter(
    val shelf: Shelf = Shelf.ALL, val album: String = "", val since: Long = 0,
    val minBytes: Long = 0, val minDuration: Long = 0, val minHeight: Long = 0,
    val arrivals: Boolean = false, val arrivalLimit: Int = 61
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
data class ChannelSummary(val count: Long, val photos: Long, val videos: Long, val bytes: Long, val first: Long, val last: Long)

open class ChannelCatalog(private val file: File) {
    private val db by lazy {
        file.parentFile?.mkdirs()
        BundledSQLiteDriver().open(file.absolutePath).also { connection ->
            connection.prepare("CREATE TABLE IF NOT EXISTS media(scope TEXT,chat INTEGER,msg INTEGER,name TEXT,mime TEXT,date INTEGER,thumb BLOB,kind TEXT,PRIMARY KEY(scope,chat,msg))").use { it.step() }
            val columns = connection.prepare("PRAGMA table_info(media)").use { q ->
                buildSet { while (q.step()) add(q.getText(1)) }
            }
            val extra = listOf("bytes", "duration", "height", "favorite", "later", "hidden", "position", "played", "indexedAt", "editedAt", "topicExcluded", "forumTopic")
                .associateWith { "INTEGER NOT NULL DEFAULT 0" } +
                listOf("album", "identity", "caption").associateWith { "TEXT NOT NULL DEFAULT ''" }
            for ((column, type) in extra) if (column !in columns) {
                connection.prepare("ALTER TABLE media ADD COLUMN $column $type").use { it.step() }
            }
            connection.prepare("CREATE INDEX IF NOT EXISTS identities ON media(scope,identity)").use { it.step() }
            connection.prepare("CREATE INDEX IF NOT EXISTS arrivals ON media(scope,indexedAt DESC,chat,msg DESC)").use { it.step() }
            // Catalogs created before kinds existed only stored media MIME types.
            if ("kind" !in columns) connection.prepare("ALTER TABLE media ADD COLUMN kind TEXT").use { it.step() }
            connection.prepare("UPDATE media SET kind = CASE WHEN kind IS NULL OR kind = '' THEN CASE WHEN mime LIKE 'image/%' THEN 'image' WHEN mime LIKE 'video/%' THEN 'video' WHEN mime LIKE 'audio/%' THEN 'audio' ELSE 'file' END ELSE kind END WHERE kind IS NULL OR kind = ''").use { it.step() }
            connection.prepare("CREATE INDEX IF NOT EXISTS timeline ON media(scope,date DESC,chat,msg DESC)").use { it.step() }
            connection.prepare("CREATE INDEX IF NOT EXISTS kinded ON media(scope,kind,date DESC)").use { it.step() }
        }
    }

    suspend fun summary(scope: String, chat: Long) = withContext(Dispatchers.IO) {
        synchronized(this@ChannelCatalog) {
            db.prepare("""SELECT count(*), coalesce(sum(kind='image'),0), coalesce(sum(kind='video'),0),
                coalesce(sum(bytes),0), coalesce(min(date),0), coalesce(max(date),0) FROM media
                WHERE scope=? AND chat=? AND hidden=0 AND topicExcluded=0""").use {
                it.bindText(1, scope)
                it.bindLong(2, chat)
                check(it.step())
                ChannelSummary(it.getLong(0), it.getLong(1), it.getLong(2), it.getLong(3), it.getLong(4), it.getLong(5))
            }
        }
    }

    internal suspend fun filterTopics(scope: String, chat: Long, topics: Set<Long>) = withContext(Dispatchers.IO) {
        synchronized(this@ChannelCatalog) {
            val expression = if (topics.isEmpty()) "0" else "forumTopic NOT IN (${topics.joinToString()})"
            db.prepare("UPDATE media SET topicExcluded=($expression) WHERE scope=? AND chat=?").use {
                it.bindText(1, scope)
                it.bindLong(2, chat)
                it.step()
            }
        }
    }

    open suspend fun add(
        scope: String, item: RemoteDocument, mime: String, kind: String = ChannelKind.of(mime)
    ) = withContext(Dispatchers.IO) {
        synchronized(this@ChannelCatalog) {
            db.prepare("INSERT OR IGNORE INTO media(scope,chat,msg,name,mime,date,thumb,kind,bytes,duration,height,identity,caption,indexedAt,forumTopic) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)").use {
                it.bindText(1, scope)
                it.bindLong(2, item.chatId)
                it.bindLong(3, item.messageId)
                it.bindText(4, item.fileName)
                it.bindText(5, mime)
                it.bindLong(6, item.dateSeconds.toLong())
                val thumb = item.miniThumbnail
                if (thumb == null) it.bindNull(7) else it.bindBlob(7, thumb)
                it.bindText(8, kind)
                it.bindLong(9, item.sizeBytes)
                it.bindLong(10, item.duration.toLong())
                it.bindLong(11, item.height.toLong())
                it.bindText(12, item.uniqueFileId)
                it.bindText(13, item.caption.lowercase())
                it.bindLong(14, System.currentTimeMillis())
                it.bindLong(15, item.forumTopicId ?: 0L)
                it.step()
            }
            val inserted = db.prepare("SELECT changes()").use { it.step() && it.getLong(0) == 1L }
            if (!inserted) db.prepare("UPDATE media SET name=?,mime=?,kind=?,bytes=?,duration=?,height=?,identity=?,caption=?,thumb=?,topicExcluded=0,forumTopic=?13 WHERE scope=?10 AND chat=?11 AND msg=?12").use {
                it.bindText(1, item.fileName)
                it.bindText(2, mime)
                it.bindText(3, kind)
                it.bindLong(4, item.sizeBytes)
                it.bindLong(5, item.duration.toLong())
                it.bindLong(6, item.height.toLong())
                it.bindText(7, item.uniqueFileId)
                it.bindText(8, item.caption.lowercase())
                item.miniThumbnail?.let { bytes -> it.bindBlob(9, bytes) } ?: it.bindNull(9)
                it.bindText(10, scope)
                it.bindLong(11, item.chatId)
                it.bindLong(12, item.messageId)
                it.bindLong(13, item.forumTopicId ?: 0L)
                it.step()
            }
            inserted
        }
    }

    suspend fun save(item: ChannelEntry, playback: Boolean) = withContext(Dispatchers.IO) {
        synchronized(this@ChannelCatalog) {
            val fields = if (playback) "position=?,played=?" else "favorite=?,later=?,hidden=?,album=?,editedAt=?"
            db.prepare("UPDATE media SET $fields WHERE scope=? AND chat=? AND msg=?"+ if (playback) " AND played<=${item.played}" else "").use { q ->
                var i = 1
                if (playback) {
                    q.bindLong(i++, item.position)
                    q.bindLong(i++, item.played)
                } else {
                    q.bindLong(i++, if (item.favorite) 1 else 0)
                    q.bindLong(i++, if (item.later) 1 else 0)
                    q.bindLong(i++, if (item.hidden) 1 else 0)
                    q.bindText(i++, item.album)
                    q.bindLong(i++, System.currentTimeMillis())
                }
                q.bindText(i++, item.scope)
                q.bindLong(i++, item.chat)
                q.bindLong(i, item.message)
                q.step()
            }
        }
    }

    internal suspend fun history(scope: String, chats: List<Long>) = withContext(Dispatchers.IO) {
        if (chats.isEmpty()) return@withContext emptyList<HistoryPoint>()
        synchronized(this@ChannelCatalog) {
            db.prepare("""SELECT chat,msg,position,played,favorite,later,album,editedAt FROM media
                WHERE scope=? AND topicExcluded=0 AND hidden=0 AND chat IN (${chats.joinToString()})
                AND (played>0 OR editedAt>0 OR favorite=1 OR later=1 OR album<>'')
                ORDER BY max(played,editedAt) DESC,chat,msg LIMIT 2000""").use { q ->
                q.bindText(1, scope)
                buildList {
                    while (q.step()) add(HistoryPoint(q.getLong(0), q.getLong(1), q.getLong(2),
                        q.getLong(3), q.getLong(4) != 0L, q.getLong(5) != 0L, q.getText(6),
                        q.getLong(7).coerceAtLeast(1L)))
                }
            }
        }
    }

    internal suspend fun restoreHistory(scope: String, points: List<HistoryPoint>): Boolean = withContext(Dispatchers.IO) {
        synchronized(this@ChannelCatalog) {
            var changed = false
            db.prepare("BEGIN IMMEDIATE").use { it.step() }
            try {
                db.prepare("SELECT total_changes()").use { count ->
                    count.step()
                    val before = count.getLong(0)
                    count.reset()
                    db.prepare("UPDATE media SET position=?,played=? WHERE scope=? AND chat=? AND msg=? AND topicExcluded=0 AND hidden=0 AND played<?").use { play ->
                        db.prepare("UPDATE media SET favorite=?,later=?,album=?,editedAt=? WHERE scope=? AND chat=? AND msg=? AND topicExcluded=0 AND hidden=0 AND editedAt<?").use { edit ->
                            for (p in points) {
                                if (p.played > 0) {
                                    play.bindLong(1, p.position)
                                    play.bindLong(2, p.played)
                                    play.bindText(3, scope)
                                    play.bindLong(4, p.chat)
                                    play.bindLong(5, p.message)
                                    play.bindLong(6, p.played)
                                    play.step()
                                    play.reset()
                                }
                                if (p.edited > 0) {
                                    edit.bindLong(1, if (p.favorite) 1 else 0)
                                    edit.bindLong(2, if (p.later) 1 else 0)
                                    edit.bindText(3, p.album)
                                    edit.bindLong(4, p.edited)
                                    edit.bindText(5, scope)
                                    edit.bindLong(6, p.chat)
                                    edit.bindLong(7, p.message)
                                    edit.bindLong(8, p.edited)
                                    edit.step()
                                    edit.reset()
                                }
                            }
                        }
                    }
                    count.step()
                    changed = count.getLong(0) > before
                }
                db.prepare("COMMIT").use { it.step() }
            } catch (error: Throwable) {
                db.prepare("ROLLBACK").use { it.step() }
                throw error
            }
            changed
        }
    }

    suspend fun remove(scope: String, chat: Long, messages: List<Long>) = withContext(Dispatchers.IO) {
        synchronized(this@ChannelCatalog) {
            if (messages.isNotEmpty()) db.prepare("DELETE FROM media WHERE scope=? AND chat=? AND msg IN (${messages.joinToString()})").use {
                it.bindText(1, scope)
                it.bindLong(2, chat)
                it.step()
            }
        }
    }

    suspend fun albumVisibility(scope: String, album: String, hidden: Boolean) = withContext(Dispatchers.IO) {
        require(album.isNotBlank())
        synchronized(this@ChannelCatalog) {
            db.prepare("UPDATE media SET hidden=? WHERE scope=? AND album=?").use {
                it.bindLong(1, if (hidden) 1 else 0)
                it.bindText(2, scope)
                it.bindText(3, album)
                it.step()
            }
        }
    }

    /** Explorer enumerates metadata without retaining thumbnails or downloading file contents. */
    suspend fun visible(item: ChannelEntry) = withContext(Dispatchers.IO) {
        synchronized(this@ChannelCatalog) {
            db.prepare("SELECT 1 FROM media WHERE scope=? AND chat=? AND msg=? AND topicExcluded=0 AND hidden=0").use {
                it.bindText(1, item.scope)
                it.bindLong(2, item.chat)
                it.bindLong(3, item.message)
                it.step()
            }
        }
    }

    suspend fun explorer(scope: String, chats: List<Long>) = withContext(Dispatchers.IO) {
        if (chats.isEmpty()) return@withContext emptyList<ChannelEntry>()
        synchronized(this@ChannelCatalog) {
            db.prepare("SELECT chat,msg,name,mime,date,kind,bytes,duration,height,favorite,album,played FROM media " +
                "WHERE scope=? AND topicExcluded=0 AND hidden=0 AND chat IN (${chats.joinToString()}) ORDER BY date DESC,chat,msg DESC").use { q ->
                q.bindText(1, scope)
                buildList {
                    while (q.step()) add(ChannelEntry(q.getLong(0), q.getLong(1), q.getText(2), q.getText(3),
                        q.getLong(4), null, q.getText(5), q.getLong(6), q.getLong(7), q.getLong(8),
                        favorite = q.getLong(9) != 0L, album = q.getText(10), played = q.getLong(11), scope = scope))
                }
            }
        }
    }

    suspend fun cover(scope: String, chat: Long, message: Long) = withContext(Dispatchers.IO) {
        synchronized(this@ChannelCatalog) {
            db.prepare("SELECT thumb FROM media WHERE scope=? AND chat=? AND msg=? AND topicExcluded=0 AND hidden=0").use {
                it.bindText(1, scope)
                it.bindLong(2, chat)
                it.bindLong(3, message)
                if (it.step() && !it.isNull(0)) it.getBlob(0) else null
            }
        }
    }

    suspend fun list(scope: String, ids: List<Long>, kind: String, search: String, offset: Int,
        filter: MediaFilter = MediaFilter(), after: ChannelEntry? = null
    ) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList<ChannelEntry>()
        synchronized(this@ChannelCatalog) {
            val chats = ids.joinToString()
            val shelf = when (filter.shelf) {
                Shelf.FAVORITES -> "favorite=1"
                Shelf.LATER -> "later=1"
                Shelf.HISTORY -> "played>0"
                Shelf.RESUME -> "position>0"
                Shelf.DUPLICATES -> "identity<>'' AND EXISTS (SELECT 1 FROM media d WHERE d.scope=m.scope AND d.identity=m.identity AND d.topicExcluded=0 AND d.hidden=0 AND d.chat IN ($chats) AND (d.chat<>m.chat OR d.msg<>m.msg))"
                else -> "1"
            }
            val order = if (filter.arrivals) "indexedAt" else if (filter.shelf in listOf(Shelf.HISTORY, Shelf.RESUME)) "played" else "date"
            val cursor = if (after == null) "" else {
                val value = if (filter.arrivals) after.indexedAt else if (order == "played") after.played else after.date
                "AND ($order < $value OR ($order=$value AND (chat>${after.chat} OR (chat=${after.chat} AND msg<${after.message})))) "
            }
            val sql = "SELECT chat,msg,name,mime,date,thumb,kind,bytes,duration,height,favorite,later,hidden,album,position,played,indexedAt FROM media m WHERE scope=? AND topicExcluded=0 AND chat IN ($chats) " +
                "AND (? = '' OR kind = ?) AND (instr(lower(name),lower(?))>0 OR instr(caption,?)>0 OR instr(lower(album),lower(?))>0) " +
                "AND hidden=${if (filter.shelf == Shelf.HIDDEN) 1 else 0} AND ($shelf) AND (?='' OR album=?) " +
                "AND date>=${filter.since} AND bytes>=${filter.minBytes} AND duration>=${filter.minDuration} AND height>=${filter.minHeight} " +
                (if (filter.arrivals) "AND indexedAt>0 AND kind!='file' " else "") +
                cursor + "ORDER BY $order DESC,chat,msg DESC LIMIT ${filter.arrivalLimit.coerceIn(1, 5000)} OFFSET ?"
            db.prepare(sql).use { q ->
                q.bindText(1, scope)
                q.bindText(2, kind)
                q.bindText(3, kind)
                for (i in 4..6) q.bindText(i, search.lowercase())
                q.bindText(7, filter.album)
                q.bindText(8, filter.album)
                q.bindLong(9, offset.toLong())
                buildList {
                    while (q.step()) add(ChannelEntry(q.getLong(0), q.getLong(1), q.getText(2), q.getText(3),
                        q.getLong(4), if (q.isNull(5)) null else q.getBlob(5), q.getText(6),
                        q.getLong(7), q.getLong(8), q.getLong(9), q.getLong(10) == 1L, q.getLong(11) == 1L,
                        q.getLong(12) == 1L, q.getText(13), q.getLong(14), q.getLong(15), scope, q.getLong(16)))
                }
            }
        }
    }
}
