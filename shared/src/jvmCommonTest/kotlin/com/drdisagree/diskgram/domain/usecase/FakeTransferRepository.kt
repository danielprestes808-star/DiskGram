package com.drdisagree.diskgram.domain.usecase

import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.domain.repository.TransferRepository
import com.drdisagree.diskgram.testing.unused

internal class FakeTransferRepository : TransferRepository by unused() {
    val downloads = mutableListOf<String>()

    override suspend fun enqueueDownload(fileId: String, priority: Int): AppResult<String> {
        downloads += fileId
        return AppResult.Success(fileId)
    }
}
