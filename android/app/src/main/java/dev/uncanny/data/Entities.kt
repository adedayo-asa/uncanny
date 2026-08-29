package dev.uncanny.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long? = null,
    /** True when the service died before it could close the session. */
    @ColumnInfo(name = "truncated") val truncated: Boolean = false,
)

@Entity(
    tableName = "epochs",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("session_id")],
)
data class EpochEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "rate_bpm") val rateBpm: Double,
    @ColumnInfo(name = "confidence") val confidence: Double,
    @ColumnInfo(name = "variability") val variability: Double,
    @ColumnInfo(name = "envelope_entropy") val envelopeEntropy: Double,
    @ColumnInfo(name = "ambient_dbfs") val ambientDbfs: Double,
    /** Loudness variability from the audio path. */
    @ColumnInfo(name = "movement_energy") val movementEnergy: Double,
    /** Accelerometer energy over the same epoch; -1 when there is no sensor. */
    @ColumnInfo(name = "motion_energy") val motionEnergy: Double,
    @ColumnInfo(name = "snore_density") val snoreDensity: Double,
    @ColumnInfo(name = "snore") val snore: Boolean,
    @ColumnInfo(name = "disturbance") val disturbance: Boolean,
)

@Entity(
    tableName = "feedback",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("session_id")],
)
data class FeedbackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long,
    @ColumnInfo(name = "recorded_at") val recordedAt: Long,
    /** How rested the morning felt, 1-5. */
    @ColumnInfo(name = "rested_score") val restedScore: Int,
    @ColumnInfo(name = "note") val note: String? = null,
)
