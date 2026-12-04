package com.example.data

import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.flow.Flow

class TransferHistoryRepository(private val dao: TransferHistoryDao) {

    val allHistory: Flow<List<TransferHistoryEntity>> = dao.getAllHistory()
    val sentHistory: Flow<List<TransferHistoryEntity>> = dao.getSentHistory()
    val receivedHistory: Flow<List<TransferHistoryEntity>> = dao.getReceivedHistory()
    val totalSentBytes: Flow<Long?> = dao.getTotalSentBytes()
    val totalReceivedBytes: Flow<Long?> = dao.getTotalReceivedBytes()
    val maxSpeedBps: Flow<Long?> = dao.getMaxSpeedBps()

    suspend fun addHistory(item: TransferHistoryEntity): Long {
        return dao.insertHistory(item)
    }

    suspend fun addHistories(items: List<TransferHistoryEntity>) {
        dao.insertHistories(items)
    }

    suspend fun deleteHistory(id: Long) {
        dao.deleteById(id)
    }

    suspend fun clearAll() {
        dao.clearAllHistory()
    }

    companion object {
        @Volatile
        private var INSTANCE: TransferHistoryRepository? = null

        fun getInstance(context: Context): TransferHistoryRepository {
            return INSTANCE ?: synchronized(this) {
                val db = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "boltshare_db"
                ).build()
                val repository = TransferHistoryRepository(db.transferHistoryDao())
                INSTANCE = repository
                repository
            }
        }
    }
}
