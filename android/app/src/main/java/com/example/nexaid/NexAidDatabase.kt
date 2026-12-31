package com.example.nexaid

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [IncidentEntity::class],
    version = 1,
    exportSchema = false
)
abstract class NexAidDatabase : RoomDatabase() {

    abstract fun incidentDao(): IncidentDao

    companion object {
        private const val DB_NAME = "nexaid_database"

        @Volatile
        private var INSTANCE: NexAidDatabase? = null

        fun getInstance(context: Context): NexAidDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NexAidDatabase::class.java,
                    DB_NAME
                ).build().also { INSTANCE = it }
            }
        }
    }
}