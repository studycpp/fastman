package xuganquan.app.fastman.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SiteEntity::class,
        SubscriptionEntity::class,
        FavoriteEntity::class,
        HistoryEntity::class,
        QueueEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class FastmanDatabase : RoomDatabase() {
    abstract fun siteDao(): SiteDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun historyDao(): HistoryDao
    abstract fun queueDao(): QueueDao

    companion object {
        @Volatile
        private var instance: FastmanDatabase? = null

        fun get(context: Context): FastmanDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FastmanDatabase::class.java,
                    "fastman.db",
                ).build().also { instance = it }
            }
    }
}
