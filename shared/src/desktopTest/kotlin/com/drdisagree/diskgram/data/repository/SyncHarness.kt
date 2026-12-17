package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.files.MergedFolders
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.drdisagree.diskgram.core.crypto.StreamCrypto
import com.drdisagree.diskgram.core.crypto.WrappedKeyRepository
import com.drdisagree.diskgram.core.files.NoteStore
import com.drdisagree.diskgram.data.local.database.DiskGramDatabase
import com.drdisagree.diskgram.data.remote.telegram.ManifestCodec
import com.drdisagree.diskgram.data.remote.telegram.RemoteFileManifest
import com.drdisagree.diskgram.domain.model.UserPreferences
import com.drdisagree.diskgram.testing.unused
import java.io.File
import kotlinx.coroutines.Dispatchers

internal class SyncHarness : AutoCloseable {
    private val dbFile = File.createTempFile("diskgram-sync", ".db")
    val database: DiskGramDatabase = Room.databaseBuilder<DiskGramDatabase>(name = dbFile.absolutePath)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()

    val settings = FakeSettings(UserPreferences(storageChatId = TEST_CHAT))
    val telegram = FakeTelegram()
    val scheduler = CountingScheduler()
    val codec = ManifestCodec(
        StreamCrypto(),
        object : WrappedKeyRepository by unused() {
            override fun exists(name: String): Boolean = false
        }
    )
    val activeChannel = ActiveChannel(settings)
    val folderPaths = FolderPathResolver(
        database.folderDao(),
        activeChannel,
        database.folderTombstoneDao()
    )
    val storagePaths = FakeStoragePaths()
    val folderMerger = FolderMerger(
        database.folderDao(),
        database.fileDao(),
        database.folderTombstoneDao(),
        database,
        MergedFolders()
    )
    val folderState = FolderStateSynchronizer(
        storagePaths,
        telegram,
        database.folderDao(),
        database.folderTombstoneDao(),
        settings,
        StreamCrypto(),
        unused<WrappedKeyRepository>(),
        folderMerger,
        database.fileDao()
    )
    val indexSnapshot = IndexSnapshot(storagePaths, telegram, folderState)
    val noteStore = NoteStore(storagePaths)

    fun newSync() = SyncRepositoryImpl(
        telegramClient = telegram,
        fileDao = database.fileDao(),
        manifestCodec = codec,
        pendingDeleteDao = database.pendingDeleteDao(),
        filePartDao = database.filePartDao(),
        folderDao = database.folderDao(),
        folderPathResolver = folderPaths,
        activeChannel = activeChannel,
        channelOwnership = ChannelOwnership(
            database.fileDao(),
            database.folderDao(),
            database.exclusionDao()
        ),
        folderStateSynchronizer = folderState,
        folderMerger = folderMerger,
        indexSnapshot = indexSnapshot,
        publishScheduler = scheduler,
        settingsRepository = settings,
        noteStore = noteStore,
        transferDao = database.transferDao(),
        database = database
    )

    fun caption(manifest: RemoteFileManifest) = codec.encode(manifest, encrypt = false)

    override fun close() {
        database.close()
        dbFile.delete()
        telegram.cleanUp()
        storagePaths.cacheDir.deleteRecursively()
        storagePaths.filesDir.deleteRecursively()
    }
}
