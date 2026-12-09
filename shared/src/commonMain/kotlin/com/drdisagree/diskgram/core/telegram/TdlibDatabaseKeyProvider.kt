package com.drdisagree.diskgram.core.telegram

interface TdlibDatabaseKeyProvider {
    fun databaseKey(): ByteArray
}
