package com.drdisagree.diskgram.data.local.dao

import androidx.room.Embedded
import com.drdisagree.diskgram.data.local.entity.FolderEntity

data class FolderWithCount(
    @Embedded val folder: FolderEntity,
    val fileCount: Int,
    val folderCount: Int
)
