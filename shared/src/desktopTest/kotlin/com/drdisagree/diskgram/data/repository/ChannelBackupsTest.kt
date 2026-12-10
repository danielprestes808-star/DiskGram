package com.drdisagree.diskgram.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.telegram.*
import com.drdisagree.diskgram.domain.repository.SyncRepository
import com.drdisagree.diskgram.domain.repository.SyncStats
import com.drdisagree.diskgram.testing.unused
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ChannelBackupsTest {
    @Test fun paginatesResumesLinksHomonymsAndRetainsDeselectedChannels() = runBlocking {
        SyncHarness().use { h ->
            val store = object : DataStore<Preferences> {
                override val data = MutableStateFlow(emptyPreferences())
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                    transform(data.value).also { data.value = it }
            }
            val a = BackupChannel(10, "Cinema", false)
            val b = BackupChannel(20, "Cinema", false)
            val titles = mutableMapOf(55L to "Cinema")
            val sent = mutableMapOf<Pair<Long,Long>,Long>()
            val markers = mutableSetOf<Pair<Long,String>>()
            var fail = true
            var renamed = false
            var newMedia = false
            val telegram = object : TelegramClient by unused() {
                override val authState = MutableStateFlow<TelegramAuthState>(TelegramAuthState.Ready)
                override suspend fun getCurrentUser() = TelegramUser(1, "A", "",null,"",false)
                override suspend fun backupChannels() = listOf(if (renamed) a.copy(title="Filmes") else a,b)
                override suspend fun listTopics(chatId: Long, enableForum: Boolean) = titles.map { TopicInfo(it.key, it.value) }
                override suspend fun createTopic(chatId: Long, name: String): Long = (titles.keys.max()+1).also { titles[it]=name }
                override suspend fun renameTopic(chatId: Long, topicId: Long, title: String) { titles[topicId]=title }
                override suspend fun channelMediaPage(source: Long, cursor: Long): RemoteDocumentPage {
                    fun media(id: Long, name: String) = document(id,"").copy(chatId=source,fileName=name)
                    return when (cursor) {
                        0L -> RemoteDocumentPage(buildList {
                            if (newMedia) add(media(8,"new.jpg"))
                            add(media(6,"picture.jpg")); add(media(5,"skip.pdf"))
                        },5)
                        5L -> RemoteDocumentPage(listOf(media(3,"original.mp4"),media(2,"original.png")),0)
                        else -> error("unexpected cursor")
                    }
                }
                override suspend fun backupMarkerExists(destination: Long, topic: Long, source: RemoteDocument, marker: String) = topic to marker in markers
                override suspend fun copyChannelMedia(source: RemoteDocument, destination: Long, topic: Long, marker: String) {
                    val key = source.chatId to source.messageId
                    check(sent.put(key,topic) == null) { "duplicate" }
                    markers += topic to marker
                    if (fail && key == (10L to 3L)) { fail=false; error("interrupted after send") }
                }
            }
            val index = object : SyncRepository by unused() {
                override suspend fun incrementalSync() = AppResult.Success(SyncStats(0,0,0))
            }
            fun service() = ChannelBackups(telegram,TopicImporter(telegram,h.database.folderDao()), h.settings,index,store)
            val first = service()
            first.select(TEST_CHAT,a,true); first.select(TEST_CHAT,b,true)
            first.run(TEST_CHAT)
            assertTrue(first.status.value.text.contains("interrupted"))
            assertEquals(5L,first.selected(TEST_CHAT).first { it.id == a.id }.media.page)
            val next = service()
            next.run(TEST_CHAT)
            assertEquals(6,sent.size)
            assertEquals(2,titles.size)
            assertEquals(55L,sent[10L to 2L])
            assertEquals(56L,sent[20L to 2L])
            next.select(TEST_CHAT,b,false)
            newMedia=true; renamed=true
            repeat(2) { next.run(TEST_CHAT) }
            assertEquals(7,sent.size)
            assertEquals("Filmes",titles[55L])
            assertFalse(sent.containsKey(20L to 8L))
            next.select(TEST_CHAT,b,true)
            next.run(TEST_CHAT)
            assertEquals(8,sent.size)
            assertEquals(0,next.selected(TEST_CHAT+1).size)
            assertEquals(2,h.database.folderDao().childrenOf(null,TEST_CHAT).size)
        }
    }
}
