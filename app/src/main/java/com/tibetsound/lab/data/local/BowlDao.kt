package com.tibetsound.lab.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface BowlDao {
    @Query("SELECT * FROM singing_bowls ORDER BY createdAtTimestamp DESC")
    fun observeAllBowls(): Flow<List<SingingBowlEntity>>

    @Query("SELECT * FROM singing_bowls ORDER BY totalQualityScore DESC")
    fun observeBowlsByQuality(): Flow<List<SingingBowlEntity>>

    @Query("""
        SELECT * FROM singing_bowls 
        WHERE name LIKE '%' || :query || '%' 
           OR catalogCode LIKE '%' || :query || '%' 
           OR originRegion LIKE '%' || :query || '%'
           OR bowlTypology LIKE '%' || :query || '%'
        ORDER BY createdAtTimestamp DESC
    """)
    fun searchBowls(query: String): Flow<List<SingingBowlEntity>>

    @Query("SELECT * FROM singing_bowls WHERE id = :id")
    suspend fun getBowlById(id: Long): SingingBowlEntity?

    @Query("SELECT * FROM singing_bowls")
    suspend fun getAllBowlsSnapshot(): List<SingingBowlEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(bowl: SingingBowlEntity): Long

    @Delete
    suspend fun deleteBowl(bowl: SingingBowlEntity)
}

@Database(entities = [SingingBowlEntity::class], version = 2, exportSchema = false)
@TypeConverters(BowlTypeConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bowlDao(): BowlDao
}
