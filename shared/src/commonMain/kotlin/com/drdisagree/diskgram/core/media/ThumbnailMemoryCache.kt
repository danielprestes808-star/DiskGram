package com.drdisagree.diskgram.core.media

interface ThumbnailMemoryCache {

    fun remove(fileId: String)

    fun clear()
}
