package xuganquan.app.fastman.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SiteDao {
    @Query("SELECT * FROM sites ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<SiteEntity>>

    @Query("SELECT * FROM sites ORDER BY sortOrder ASC")
    suspend fun getAll(): List<SiteEntity>

    @Query("SELECT COUNT(*) FROM sites")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<SiteEntity>)

    @Query("DELETE FROM sites WHERE id NOT IN (:siteIds)")
    suspend fun deleteNotIn(siteIds: List<String>)
}

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions WHERE siteId = :siteId ORDER BY name COLLATE NOCASE ASC")
    fun observeBySite(siteId: String): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions WHERE siteId = :siteId ORDER BY name COLLATE NOCASE ASC")
    suspend fun getBySite(siteId: String): List<SubscriptionEntity>

    @Query("SELECT * FROM subscriptions ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<SubscriptionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(item: SubscriptionEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(items: List<SubscriptionEntity>): List<Long>

    @Query("DELETE FROM subscriptions WHERE siteId = :siteId AND channelKey = :channelKey")
    suspend fun delete(siteId: String, channelKey: String)

    @Query("DELETE FROM subscriptions WHERE siteId = :siteId")
    suspend fun clearSite(siteId: String)

    @Query("DELETE FROM subscriptions")
    suspend fun clearAll()

    @Query("UPDATE subscriptions SET lastFetchedAt = :timestamp WHERE siteId = :siteId AND channelKey = :channelKey")
    suspend fun markFetched(siteId: String, channelKey: String, timestamp: Long)

    @Query("UPDATE subscriptions SET name = :name WHERE siteId = :siteId AND channelKey = :channelKey")
    suspend fun updateName(siteId: String, channelKey: String, name: String)

    /** 导入订阅：已存在的跳过，返回新增数量。 */
    @Transaction
    suspend fun importMerge(items: List<SubscriptionEntity>): Int {
        val result = insertAllIgnore(items)
        return result.count { it != -1L }
    }
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY savedAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites WHERE siteId = :siteId ORDER BY savedAt DESC")
    fun observeBySite(siteId: String): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites ORDER BY savedAt DESC")
    suspend fun getAll(): List<FavoriteEntity>

    @Query("SELECT COUNT(*) FROM favorites WHERE videoKey = :videoKey")
    suspend fun exists(videoKey: String): Int

    @Upsert
    suspend fun upsert(item: FavoriteEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(items: List<FavoriteEntity>): List<Long>

    @Query("DELETE FROM favorites WHERE videoKey = :videoKey")
    suspend fun delete(videoKey: String)

    @Query("DELETE FROM favorites")
    suspend fun clear()
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY watchedAt DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history ORDER BY watchedAt DESC")
    suspend fun getAll(): List<HistoryEntity>

    @Upsert
    suspend fun upsert(item: HistoryEntity)

    @Query("SELECT * FROM history WHERE videoKey = :videoKey LIMIT 1")
    suspend fun findByKey(videoKey: String): HistoryEntity?

    /** 清理历史中的重复记录（按 videoKey 只保留最新一条）。 */
    @Query("DELETE FROM history WHERE rowid NOT IN (SELECT MAX(rowid) FROM history GROUP BY videoKey)")
    suspend fun deleteDuplicates()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(items: List<HistoryEntity>): List<Long>

    @Query("DELETE FROM history WHERE videoKey = :videoKey")
    suspend fun delete(videoKey: String)

    @Query("DELETE FROM history")
    suspend fun clear()
}

@Dao
interface QueueDao {
    @Query("SELECT * FROM queue_items ORDER BY sortIndex ASC, id ASC")
    fun observeAll(): Flow<List<QueueEntity>>

    @Query("SELECT * FROM queue_items ORDER BY sortIndex ASC, id ASC")
    suspend fun getAll(): List<QueueEntity>

    @Query("SELECT MIN(sortIndex) FROM queue_items")
    suspend fun minSortIndex(): Int?

    @Query("SELECT MAX(sortIndex) FROM queue_items")
    suspend fun maxSortIndex(): Int?

    @Query("SELECT COUNT(*) FROM queue_items")
    suspend fun count(): Int

    @Query("SELECT * FROM queue_items WHERE videoKey = :videoKey LIMIT 1")
    suspend fun findByVideoKey(videoKey: String): QueueEntity?

    @Insert
    suspend fun insert(item: QueueEntity): Long

    @Insert
    suspend fun insertAll(items: List<QueueEntity>): List<Long>

    @Query("DELETE FROM queue_items WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM queue_items")
    suspend fun clear()
}
