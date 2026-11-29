package xuganquan.app.fastman.data.model

import xuganquan.app.fastman.data.db.FavoriteEntity
import xuganquan.app.fastman.data.db.HistoryEntity
import xuganquan.app.fastman.data.db.QueueEntity

fun Video.toFavoriteEntity(): FavoriteEntity = FavoriteEntity(
    videoKey = videoKey,
    siteId = siteId,
    videoId = videoId,
    title = title,
    channelName = channelName,
    channelKey = channelKey,
    thumbnailUrl = thumbnailUrl,
    durationSeconds = durationSeconds,
    pageUrl = pageUrl,
)

fun Video.toHistoryEntity(positionMs: Long = 0L): HistoryEntity = HistoryEntity(
    videoKey = videoKey,
    siteId = siteId,
    videoId = videoId,
    title = title,
    channelName = channelName,
    channelKey = channelKey,
    thumbnailUrl = thumbnailUrl,
    durationSeconds = durationSeconds,
    pageUrl = pageUrl,
    positionMs = positionMs,
)

fun Video.toQueueEntity(sortIndex: Int): QueueEntity = QueueEntity(
    videoKey = videoKey,
    siteId = siteId,
    videoId = videoId,
    title = title,
    channelName = channelName,
    channelKey = channelKey,
    thumbnailUrl = thumbnailUrl,
    durationSeconds = durationSeconds,
    pageUrl = pageUrl,
    sortIndex = sortIndex,
)

fun FavoriteEntity.toVideo(): Video = Video(
    siteId = siteId,
    videoId = videoId,
    title = title,
    channelName = channelName,
    channelKey = channelKey,
    thumbnailUrl = thumbnailUrl,
    durationSeconds = durationSeconds,
    publishedAt = savedAt,
    pageUrl = pageUrl,
)

fun HistoryEntity.toVideo(): Video = Video(
    siteId = siteId,
    videoId = videoId,
    title = title,
    channelName = channelName,
    channelKey = channelKey,
    thumbnailUrl = thumbnailUrl,
    durationSeconds = durationSeconds,
    publishedAt = watchedAt,
    pageUrl = pageUrl,
)

fun QueueEntity.toVideo(): Video = Video(
    siteId = siteId,
    videoId = videoId,
    title = title,
    channelName = channelName,
    channelKey = channelKey,
    thumbnailUrl = thumbnailUrl,
    durationSeconds = durationSeconds,
    publishedAt = addedAt,
    pageUrl = pageUrl,
)
