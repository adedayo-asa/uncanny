package dev.uncanny.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [SessionEntity::class, EpochEntity::class, FeedbackEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class UncannyDatabase : RoomDatabase() {
    abstract fun sleepDao(): SleepDao

    companion object {
        private const val FILE = "uncanny.db"

        @Volatile
        private var instance: UncannyDatabase? = null

        fun get(context: Context): UncannyDatabase =
            instance ?: synchronized(this) {
                instance ?: build(context.applicationContext).also { instance = it }
            }

        private fun build(context: Context): UncannyDatabase {
            System.loadLibrary("sqlcipher")
            return Room
                .databaseBuilder(context, UncannyDatabase::class.java, FILE)
                .openHelperFactory(SupportOpenHelperFactory(DatabaseKey.passphrase(context)))
                .build()
        }
    }
}
