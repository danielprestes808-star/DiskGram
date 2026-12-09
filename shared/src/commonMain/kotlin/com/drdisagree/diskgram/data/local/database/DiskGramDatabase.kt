package com.drdisagree.diskgram.data.local.database

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import com.drdisagree.diskgram.data.local.dao.BackupDao
import com.drdisagree.diskgram.data.local.dao.CacheDao
import com.drdisagree.diskgram.data.local.dao.ExclusionDao
import com.drdisagree.diskgram.data.local.dao.FileDao
import com.drdisagree.diskgram.data.local.dao.FilePartDao
import com.drdisagree.diskgram.data.local.dao.ProxyDao
import com.drdisagree.diskgram.data.local.dao.FolderDao
import com.drdisagree.diskgram.data.local.dao.FolderTombstoneDao
import com.drdisagree.diskgram.data.local.dao.PendingDeleteDao
import com.drdisagree.diskgram.data.local.dao.StorageChannelDao
import com.drdisagree.diskgram.data.local.dao.ThumbnailDao
import com.drdisagree.diskgram.data.local.dao.TransferDao
import com.drdisagree.diskgram.data.local.entity.BackupRecordEntity
import com.drdisagree.diskgram.data.local.entity.BackupSessionEntity
import com.drdisagree.diskgram.data.local.entity.CacheEntryEntity
import com.drdisagree.diskgram.data.local.entity.ExclusionEntity
import com.drdisagree.diskgram.data.local.entity.FileEntity
import com.drdisagree.diskgram.data.local.entity.FilePartEntity
import com.drdisagree.diskgram.data.local.entity.ProxyEntity
import com.drdisagree.diskgram.data.local.entity.FolderEntity
import com.drdisagree.diskgram.data.local.entity.FolderTombstoneEntity
import com.drdisagree.diskgram.data.local.entity.PendingDeleteEntity
import com.drdisagree.diskgram.data.local.entity.StorageChannelEntity
import com.drdisagree.diskgram.data.local.entity.ThumbnailEntity
import com.drdisagree.diskgram.data.local.entity.TransferEntity

@Database(
    entities = [
        FileEntity::class,
        FolderEntity::class,
        TransferEntity::class,
        BackupSessionEntity::class,
        BackupRecordEntity::class,
        ExclusionEntity::class,
        ThumbnailEntity::class,
        CacheEntryEntity::class,
        StorageChannelEntity::class,
        PendingDeleteEntity::class,
        FilePartEntity::class,
        ProxyEntity::class,
        FolderTombstoneEntity::class
    ],
    version = 19,
    exportSchema = true
)
@ConstructedBy(DiskGramDatabaseConstructor::class)
abstract class DiskGramDatabase : RoomDatabase() {
    abstract fun fileDao(): FileDao
    abstract fun folderDao(): FolderDao
    abstract fun transferDao(): TransferDao
    abstract fun backupDao(): BackupDao
    abstract fun exclusionDao(): ExclusionDao
    abstract fun thumbnailDao(): ThumbnailDao
    abstract fun cacheDao(): CacheDao
    abstract fun storageChannelDao(): StorageChannelDao
    abstract fun pendingDeleteDao(): PendingDeleteDao
    abstract fun filePartDao(): FilePartDao
    abstract fun proxyDao(): ProxyDao
    abstract fun folderTombstoneDao(): FolderTombstoneDao

    companion object {
        const val NAME = "diskgram.db"
    }
}
