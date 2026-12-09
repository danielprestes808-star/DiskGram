package com.drdisagree.diskgram.data.local.database

import androidx.room.RoomDatabaseConstructor

@Suppress("KotlinNoActualForExpect")
expect object DiskGramDatabaseConstructor : RoomDatabaseConstructor<DiskGramDatabase> {
    override fun initialize(): DiskGramDatabase
}
