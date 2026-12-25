package com.putyscale.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ClipEntity::class],
    version = 1,
    exportSchema = false
)
abstract class PutyScaleDatabase : RoomDatabase() {
    abstract fun clipDao(): ClipDao

    companion object {
        private const val DB_NAME = "putyscale.db"

        @Volatile
        private var instance: PutyScaleDatabase? = null

        fun getInstance(context: Context): PutyScaleDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PutyScaleDatabase::class.java,
                    DB_NAME
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
