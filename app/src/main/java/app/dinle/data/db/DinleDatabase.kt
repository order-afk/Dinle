package app.dinle.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [BookEntity::class, ChapterEntity::class, PositionEntity::class, InstalledModelEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class DinleDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun positionDao(): PositionDao
    abstract fun modelDao(): ModelDao

    companion object {
        const val NAME: String = "dinle.db"
    }
}
