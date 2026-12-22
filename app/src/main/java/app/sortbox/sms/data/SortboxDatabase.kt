package app.sortbox.sms.data

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.ColumnTypeConverters
import androidx.sqlite.driver.AndroidSQLiteDriver
import kotlinx.coroutines.Dispatchers

@Database(
    entities = [
        ThreadStateEntity::class,
        SenderRuleEntity::class,
        BlockedSenderEntity::class,
        BlockedKeywordEntity::class,
        ArchivedThreadEntity::class,
        DraftEntity::class,
        InsightStateEntity::class,
        StarredMessageEntity::class,
        ScheduledMessageEntity::class,
        ThreadFlagsEntity::class,
        FolderEntity::class,
        FolderRuleEntity::class,
    ],
    version = 7,
    // Schema export needs the Room Gradle plugin's schemaDirectory() config, which we dropped
    // (see app/build.gradle.kts history) to avoid a fragile accessor issue. Revisit once the
    // schema needs to be migration-tested.
    exportSchema = false,
)
@ColumnTypeConverters(Converters::class)
abstract class SortboxDatabase : RoomDatabase() {
    abstract fun threadStateDao(): ThreadStateDao
    abstract fun senderRuleDao(): SenderRuleDao
    abstract fun blockDao(): BlockDao
    abstract fun archiveDao(): ArchiveDao
    abstract fun draftDao(): DraftDao
    abstract fun insightStateDao(): InsightStateDao
    abstract fun starredDao(): StarredDao
    abstract fun scheduledDao(): ScheduledDao
    abstract fun threadFlagsDao(): ThreadFlagsDao
    abstract fun folderDao(): FolderDao

    companion object {
        @Volatile private var instance: SortboxDatabase? = null

        fun get(context: Context): SortboxDatabase =
            instance ?: synchronized(this) {
                // Room 3 requires an explicit SQLiteDriver. AndroidSQLiteDriver uses the
                // platform's SQLite, so we don't ship a bundled native library.
                instance ?: Room.databaseBuilder<SortboxDatabase>(
                    context.applicationContext,
                    "sortbox.db",
                )
                    .setDriver(AndroidSQLiteDriver())
                    .setQueryCoroutineContext(Dispatchers.IO)
                    // Pre-release: schema changes reset our own small tables (rules, blocks,
                    // drafts). Messages live in the system provider and are never touched.
                    // Add real migrations before the first public release.
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
    }
}
