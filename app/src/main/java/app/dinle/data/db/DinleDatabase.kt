package app.dinle.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        BookEntity::class, ChapterEntity::class, PositionEntity::class, InstalledModelEntity::class,
        ReadingSessionEntity::class, ShelfEntity::class, BookShelfCrossRef::class,
        BookmarkEntity::class, PronunciationRuleEntity::class,
        BookCharacterEntity::class, SpeakerSpanEntity::class,
    ],
    // v1.1: 1 → 2 by MIGRATION_1_2; v1.2: 2 → 3 by MIGRATION_2_3; v1.3: 3 → 4 by MIGRATION_3_4;
    // v1.5: 4 → 5 by MIGRATION_4_5. Never destructive. Schemas go to app/schemas/.
    version = 5,
    exportSchema = true,
)
abstract class DinleDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun positionDao(): PositionDao
    abstract fun modelDao(): ModelDao
    abstract fun shelfDao(): ShelfDao
    abstract fun readingSessionDao(): ReadingSessionDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun pronunciationRuleDao(): PronunciationRuleDao

    /** v1.3: backup snapshot reads and restore writes. */
    abstract fun backupDao(): BackupDao

    /** v1.5: the voice cast. */
    abstract fun castDao(): CastDao

    companion object {
        const val NAME: String = "dinle.db"
    }
}
