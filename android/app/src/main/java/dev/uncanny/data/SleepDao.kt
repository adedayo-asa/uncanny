package dev.uncanny.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface SleepDao {
    @Insert
    suspend fun insertSession(session: SessionEntity): Long

    @Insert
    suspend fun insertEpochs(epochs: List<EpochEntity>)

    @Insert
    suspend fun insertFeedback(feedback: FeedbackEntity)

    @Query("UPDATE sessions SET ended_at = :endedAt WHERE id = :sessionId")
    suspend fun closeSession(
        sessionId: Long,
        endedAt: Long,
    )

    /**
     * A session with no end timestamp means the service was killed before it
     * could close it. Called at launch, when nothing is capturing.
     */
    @Query("UPDATE sessions SET truncated = 1, ended_at = started_at WHERE ended_at IS NULL")
    suspend fun markOpenSessionsTruncated(): Int

    @Query("SELECT * FROM sessions ORDER BY started_at DESC LIMIT 1")
    suspend fun latestSession(): SessionEntity?

    @Query("SELECT COUNT(*) FROM epochs WHERE session_id = :sessionId")
    suspend fun epochCount(sessionId: Long): Int

    @Query("SELECT * FROM epochs WHERE session_id = :sessionId ORDER BY started_at")
    suspend fun epochs(sessionId: Long): List<EpochEntity>
}
