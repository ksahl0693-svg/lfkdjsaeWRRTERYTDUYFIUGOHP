package com.example.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "transfer_history")
data class TransferHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val sessionId: String,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val category: String,
    val isSender: Boolean,
    val peerName: String,
    val peerIp: String,
    val timestamp: Long = System.currentTimeMillis(),
    val durationMillis: Long = 0L,
    val avgSpeedBps: Long = 0L,
    val peakSpeedBps: Long = 0L,
    val isSuccess: Boolean = true,
    val localFilePath: String? = null,
    val checksum: String = "",
    val checksumVerified: Boolean = true
)

@Dao
interface TransferHistoryDao {
    @Query("SELECT * FROM transfer_history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<TransferHistoryEntity>>

    @Query("SELECT * FROM transfer_history WHERE isSender = 1 ORDER BY timestamp DESC")
    fun getSentHistory(): Flow<List<TransferHistoryEntity>>

    @Query("SELECT * FROM transfer_history WHERE isSender = 0 ORDER BY timestamp DESC")
    fun getReceivedHistory(): Flow<List<TransferHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(item: TransferHistoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistories(items: List<TransferHistoryEntity>)

    @Query("DELETE FROM transfer_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM transfer_history")
    suspend fun clearAllHistory()

    @Query("SELECT SUM(fileSize) FROM transfer_history WHERE isSuccess = 1 AND isSender = 1")
    fun getTotalSentBytes(): Flow<Long?>

    @Query("SELECT SUM(fileSize) FROM transfer_history WHERE isSuccess = 1 AND isSender = 0")
    fun getTotalReceivedBytes(): Flow<Long?>

    @Query("SELECT MAX(peakSpeedBps) FROM transfer_history WHERE isSuccess = 1")
    fun getMaxSpeedBps(): Flow<Long?>
}

@Database(entities = [TransferHistoryEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transferHistoryDao(): TransferHistoryDao
}
