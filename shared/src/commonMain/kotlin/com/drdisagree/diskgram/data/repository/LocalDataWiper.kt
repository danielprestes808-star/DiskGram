package com.drdisagree.diskgram.data.repository

interface LocalDataWiper {

    suspend fun wipe()
}
