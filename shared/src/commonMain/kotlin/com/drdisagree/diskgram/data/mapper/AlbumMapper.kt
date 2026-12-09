package com.drdisagree.diskgram.data.mapper

import com.drdisagree.diskgram.data.local.entity.AlbumSummary
import com.drdisagree.diskgram.domain.model.MediaAlbum

fun AlbumSummary.toDomain(): MediaAlbum = MediaAlbum(
    folderId = folderId,
    name = name,
    itemCount = itemCount,
    coverFileId = coverFileId,
    latestAt = latestAt
)
