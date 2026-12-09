package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.publish.PublishScheduler

internal class CountingScheduler : PublishScheduler {
    var kicks = 0
    override fun kick() {
        kicks++
    }
}
