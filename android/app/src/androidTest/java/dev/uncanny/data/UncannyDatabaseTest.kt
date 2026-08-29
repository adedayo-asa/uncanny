package dev.uncanny.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * On-device checks for E2.3: a full night's worth of epochs round-trips, and
 * the file on disk is not a readable SQLite database.
 */
@RunWith(AndroidJUnit4::class)
class UncannyDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var dao: SleepDao

    @Before
    fun setUp() {
        dao = UncannyDatabase.get(context).sleepDao()
    }

    @Test
    fun storesAFullNightOfEpochs() =
        runBlocking {
            val startedAt = System.currentTimeMillis()
            val sessionId = dao.insertSession(SessionEntity(startedAt = startedAt))

            val epochs =
                (0 until EPOCHS_PER_NIGHT).map { index ->
                    epoch(sessionId, startedAt + index * 30_000L, index)
                }
            epochs.chunked(120).forEach { dao.insertEpochs(it) }
            dao.closeSession(sessionId, startedAt + EPOCHS_PER_NIGHT * 30_000L)

            assertEquals(EPOCHS_PER_NIGHT, dao.epochCount(sessionId))
            val stored = dao.epochs(sessionId)
            assertEquals(14.0, stored.first().rateBpm, 1e-9)
            assertEquals(EPOCHS_PER_NIGHT - 1, stored.count { it.motionEnergy > 0.0 })
        }

    @Test
    fun killedSessionIsMarkedTruncatedRatherThanDeleted() =
        runBlocking {
            val startedAt = System.currentTimeMillis()
            val sessionId = dao.insertSession(SessionEntity(startedAt = startedAt))
            dao.insertEpochs(listOf(epoch(sessionId, startedAt, 0)))

            SessionRecovery.reconcile(context, dao)

            val session = dao.latestSession()
            assertNotNull(session)
            assertTrue(session!!.truncated)
            assertEquals(1, dao.epochCount(sessionId))
        }

    @Test
    fun databaseFileIsNotReadableWithoutTheKey() =
        runBlocking {
            dao.insertSession(SessionEntity(startedAt = System.currentTimeMillis()))
            val file = File(context.getDatabasePath("uncanny.db").absolutePath)
            assertTrue(file.exists())

            val header = ByteArray(SQLITE_HEADER.size)
            file.inputStream().use { it.read(header) }
            assertTrue(
                "plaintext SQLite header found",
                !header.contentEquals(SQLITE_HEADER),
            )

            val opened =
                runCatching {
                    SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
                }
            assertTrue("platform SQLite opened the encrypted file", opened.isFailure)
        }

    private fun epoch(
        sessionId: Long,
        startedAt: Long,
        index: Int,
    ) = EpochEntity(
        sessionId = sessionId,
        startedAt = startedAt,
        rateBpm = 14.0,
        confidence = 0.8,
        variability = 0.1,
        envelopeEntropy = 0.5,
        ambientDbfs = -50.0,
        movementEnergy = 0.01,
        motionEnergy = if (index == 0) 0.0 else 0.02,
        snoreDensity = 0.0,
        snore = false,
        disturbance = false,
    )

    private companion object {
        const val EPOCHS_PER_NIGHT = 960
        val SQLITE_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
    }
}
