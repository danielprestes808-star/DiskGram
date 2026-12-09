package com.drdisagree.diskgram.data.local.dao

import com.drdisagree.diskgram.domain.model.FileCategory

data class CategoryUsage(
    val category: FileCategory,
    val fileCount: Int,
    val totalBytes: Long
)
