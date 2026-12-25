package com.putyscale.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ClipDao {
    @Query("SELECT * FROM completed_clips ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<ClipEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ClipEntity)

    @Query("DELETE FROM completed_clips WHERE id = :clipId")
    suspend fun deleteById(clipId: String)

    @Query("SELECT * FROM completed_clips WHERE id = :clipId LIMIT 1")
    suspend fun getById(clipId: String): ClipEntity?
}
