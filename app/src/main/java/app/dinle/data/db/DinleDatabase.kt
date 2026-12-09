package app.dinle.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        BookEntity::class, ChapterEntity::class, PositionEntity::class, InstalledModelEntity::class,
        ReadingSessionEntity::class, ShelfEntity::class, BookShelfCrossRef::class,
    ],
    // v1.1: 1 → 2 by MIGRATION_1_2, never destructively. The schema is exported to app/schemas/ for the migration test.
    version = 2,
    exportSchema = true,
)
abstract class DinleDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun positionDao(): PositionDao
    abstract fun modelDao(): ModelDao
    abstract fun shelfDao(): ShelfDao
    abstract fun readingSessionDao(): ReadingSessionDao

    companion object {
        const val NAME: String = "dinle.db"
    }
}
