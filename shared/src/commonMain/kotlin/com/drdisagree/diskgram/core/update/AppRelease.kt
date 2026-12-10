package com.drdisagree.diskgram.core.update

data class AppRelease(
    val version: String,
    val notes: String,
    val pageUrl: String,
    val assets: List<UpdateAsset> = emptyList()
)

data class UpdateAsset(val name: String, val url: String, val size: Long, val sha256: String)
