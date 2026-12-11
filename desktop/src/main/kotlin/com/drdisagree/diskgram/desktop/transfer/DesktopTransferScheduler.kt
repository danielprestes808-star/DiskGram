package com.drdisagree.diskgram.desktop.transfer

import com.drdisagree.diskgram.core.dispatchers.DispatcherProvider
import com.drdisagree.diskgram.core.transfer.TransferDrainResult
import com.drdisagree.diskgram.core.transfer.TransferQueueDrainer
import com.drdisagree.diskgram.core.transfer.TransferScheduler
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DesktopTransferScheduler(
    private val drainer: TransferQueueDrainer,
    dispatchers: DispatcherProvider
) : TransferScheduler {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val draining = AtomicBoolean(false)
    private val maxConcurrent = 8
    private var activeDrains = 0

    override fun kick(allowMetered: Boolean) {
        if (activeDrains >= maxConcurrent) return
        activeDrains++
        scope.launch {
            try {
                while (drainer.drain(
                        isStopped = { activeDrains <= 0 },
                        onTerminalFailure = { }
                    ) == TransferDrainResult.INTERRUPTED
                ) {
                    if (activeDrains > 0) delay(15.seconds)
                }
            } finally {
                activeDrains--
            }
            if (activeDrains < maxConcurrent) kick(allowMetered)
        }
    }

    override fun rekick(allowMetered: Boolean) {
        // Trigger immediate re-drain
        kick(allowMetered)
    }

    override fun close() {
        draining.set(true)
    }

    private companion object {
        const val RETRY_DELAY_SECONDS = 15
    }
}
