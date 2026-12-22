package com.karanavi.app.data.repository

import com.karanavi.app.data.db.AppDatabase
import com.karanavi.app.data.db.model.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 点歌播放历史仓储。
 */
class PlayHistoryRepository(
    db: AppDatabase
) {
    private val playHistoryDao = db.playHistoryDao()

    fun getRecentHistory(limit: Int = 100): Flow<List<SongItem>> =
        playHistoryDao.getRecentPlayedSongs(limit).distinctUntilChanged()

    fun getRecentPlayedAtMap(limit: Int = 100): Flow<Map<Long, Long>> =
        playHistoryDao.getRecentPlayedTimestamps(limit)
            .map { rows -> rows.associate { it.songId to it.playedAt } }
            .distinctUntilChanged()

    suspend fun recordPlayHistory(songId: Long) = withContext(Dispatchers.IO) {
        playHistoryDao.recordPlayDedup(songId)
    }

    suspend fun deletePlayHistory(songId: Long) = withContext(Dispatchers.IO) {
        playHistoryDao.deleteBySongId(songId)
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        playHistoryDao.clearHistory()
    }
}
