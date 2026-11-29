package xuganquan.app.fastman.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/** 站点列表。logo 保存的是本地图标标识，而不是网络图片。 */
@Entity(tableName = "sites")
data class SiteEntity(
    @PrimaryKey val id: String,
    val name: String,
    val logo: String,
    val homeUrl: String,
    val sortOrder: Int = 0,
)

/** 订阅的频道。同一站点内 channelKey 唯一。 */
@Entity(tableName = "subscriptions", primaryKeys = ["siteId", "channelKey"])
data class SubscriptionEntity(
    val siteId: String,
    val channelKey: String,
    val name: String,
    val avatarUrl: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    val lastFetchedAt: Long = 0L,
)

/** 收藏的视频。videoKey = "$siteId:$videoId"。 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val videoKey: String,
    val siteId: String,
    val videoId: String,
    val title: String,
    val channelName: String,
    val channelKey: String,
    val thumbnailUrl: String,
    val durationSeconds: Long,
    val pageUrl: String,
    val savedAt: Long = System.currentTimeMillis(),
)

/** 播放历史，一个视频一条，重复播放只更新时间。 */
@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey val videoKey: String,
    val siteId: String,
    val videoId: String,
    val title: String,
    val channelName: String,
    val channelKey: String,
    val thumbnailUrl: String,
    val durationSeconds: Long,
    val pageUrl: String,
    val positionMs: Long = 0L,
    val watchedAt: Long = System.currentTimeMillis(),
)

/** 播放队列。sortIndex 越小越靠前。 */
@Entity(tableName = "queue_items")
data class QueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val videoKey: String,
    val siteId: String,
    val videoId: String,
    val title: String,
    val channelName: String,
    val channelKey: String,
    val thumbnailUrl: String,
    val durationSeconds: Long,
    val pageUrl: String,
    val sortIndex: Int,
    val addedAt: Long = System.currentTimeMillis(),
)
