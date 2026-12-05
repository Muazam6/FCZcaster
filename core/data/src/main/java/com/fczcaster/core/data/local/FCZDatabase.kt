package com.fczcaster.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.fczcaster.core.data.local.dao.LogDao
import com.fczcaster.core.data.local.dao.TrackDao
import com.fczcaster.core.data.local.entity.LogEntryEntity
import com.fczcaster.core.data.local.entity.PlaylistEntity
import com.fczcaster.core.data.local.entity.TrackEntity

@Database(
    entities = [TrackEntity::class, PlaylistEntity::class, LogEntryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class FCZDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun logDao(): LogDao
}
