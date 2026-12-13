package com.drdisagree.diskgram.data.repository

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.drdisagree.diskgram.core.telegram.RemoteDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ChannelEntry(val chat: Long, val message: Long, val name: String, val mime: String, val date: Long, val thumb: ByteArray?)

open class ChannelCatalog(private val file: File) {
    private val db by lazy {
        file.parentFile?.mkdirs()
        BundledSQLiteDriver().open(file.absolutePath).also {
            it.prepare("CREATE TABLE IF NOT EXISTS media(scope TEXT,chat INTEGER,msg INTEGER,name TEXT,mime TEXT,date INTEGER,thumb BLOB,PRIMARY KEY(scope,chat,msg))").use { it.step() }
            it.prepare("CREATE INDEX IF NOT EXISTS timeline ON media(scope,date DESC,chat,msg DESC)").use { it.step() }
        }
    }

    open suspend fun add(scope: String, item: RemoteDocument, mime: String) = withContext(Dispatchers.IO) {
        synchronized(this@ChannelCatalog) {
            db.prepare("INSERT OR IGNORE INTO media VALUES(?,?,?,?,?,?,?)").use {
                it.bindText(1, scope)
                it.bindLong(2, item.chatId)
                it.bindLong(3, item.messageId)
                it.bindText(4, item.fileName)
                it.bindText(5, mime)
                it.bindLong(6, item.dateSeconds.toLong())
                val thumb = item.miniThumbnail
                if (thumb == null) it.bindNull(7) else it.bindBlob(7, thumb)
                it.step()
            }
            db.prepare("SELECT changes()").use { it.step() && it.getLong(0) == 1L }
        }
    }

    suspend fun list(scope: String, ids: List<Long>, type: String, search: String, offset: Int) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList<ChannelEntry>()
        synchronized(this@ChannelCatalog) {
            val sql = "SELECT chat,msg,name,mime,date,thumb FROM media WHERE scope=? AND chat IN (${ids.joinToString()}) " +
                "AND mime LIKE ? AND instr(lower(name),lower(?))>0 ORDER BY date DESC,chat,msg DESC LIMIT 61 OFFSET ?"
            db.prepare(sql).use { q ->
                q.bindText(1, scope)
                q.bindText(2, type + "%")
                q.bindText(3, search)
                q.bindLong(4, offset.toLong())
                buildList {
                    while (q.step()) add(ChannelEntry(q.getLong(0), q.getLong(1), q.getText(2), q.getText(3),
                        q.getLong(4), if (q.isNull(5)) null else q.getBlob(5)))
                }
            }
        }
    }
}
