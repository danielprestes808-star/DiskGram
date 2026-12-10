package com.drdisagree.diskgram.core.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class GitHubRelease(
    @SerialName("tag_name") val tag: String,
    @SerialName("html_url") val pageUrl: String,
    val body: String? = null,
    val assets: List<GitHubAsset> = emptyList(),
    val draft: Boolean = false,
    @SerialName("prerelease") val preRelease: Boolean = false
)

@Serializable
internal data class GitHubAsset(
    val name: String,
    @SerialName("browser_download_url") val url: String,
    val size: Long,
    val digest: String? = null
)
