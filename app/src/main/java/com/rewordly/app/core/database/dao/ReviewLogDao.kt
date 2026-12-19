package com.rewordly.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.rewordly.app.core.database.entity.ReviewLogEntity
import com.rewordly.app.core.database.entity.WordProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReviewLogDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLog(log: ReviewLogEntity): Long

    @Upsert
    suspend fun upsertProgress(progress: WordProgressEntity)

    @Query("SELECT * FROM word_progress WHERE word_id = :id")
    suspend fun currentProgress(id: String): WordProgressEntity?

    @Transaction
    suspend fun record(
        log: ReviewLogEntity,
        restoreOnDuplicate: Boolean,
        update: (WordProgressEntity?) -> WordProgressEntity,
    ): Boolean {
        val current = currentProgress(log.wordId)
        val entry = if (restoreOnDuplicate) log.copy(intervalBefore = current?.intervalDays ?: 0) else log
        val inserted = insertLog(entry) != -1L
        if (inserted || restoreOnDuplicate) upsertProgress(update(current))
        return inserted
    }

    // Older entries contribute only active dates to the streak. Read just the indexed timestamp.
    @Query("SELECT reviewed_at FROM review_log WHERE reviewed_at >= 0 AND reviewed_at < :before")
    fun observeOlderTimes(before: Long): Flow<List<Long>>

    @Query("SELECT * FROM review_log WHERE reviewed_at >= :sinceMillis ORDER BY reviewed_at ASC")
    fun observeSince(sinceMillis: Long): Flow<List<ReviewLogEntity>>

    @Query(
        """
        SELECT COUNT(*) AS total,
            COALESCE(SUM(CASE WHEN quality >= 3 THEN 1 ELSE 0 END), 0) AS correct,
            COALESCE(SUM(quality), 0) AS qualitySum
        FROM review_log WHERE kind = 'REVIEW'
        """,
    )
    fun observeTotals(): Flow<ReviewLogTotals>
}

data class ReviewLogTotals(val total: Int, val correct: Int, val qualitySum: Int)
