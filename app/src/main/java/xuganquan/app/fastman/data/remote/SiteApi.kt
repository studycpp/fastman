package xuganquan.app.fastman.data.remote

import xuganquan.app.fastman.data.model.ChannelFeed
import xuganquan.app.fastman.data.model.FeedResult
import xuganquan.app.fastman.data.model.StreamInfo
import xuganquan.app.fastman.data.model.Video
import xuganquan.app.fastman.data.model.ChannelInfo
import xuganquan.app.fastman.data.prefs.StreamFormat

/**
 * 匿名数据源接口。三个站点各自实现搜索、频道订阅抓取、直链解析。
 */
interface SiteApi {
    val siteId: String

    suspend fun search(query: String): FeedResult

    suspend fun fetchChannel(channelKey: String): ChannelFeed

    suspend fun resolveChannel(input: String): ChannelInfo

    suspend fun resolveStream(video: Video, maxQuality: Int, format: StreamFormat): StreamInfo?
}

internal const val PUBLIC_INSTANCE_TIMEOUT = 9L

internal fun qualityOf(label: String): Int =
    Regex("(\\d{3,4})").find(label)?.groupValues?.get(1)?.toIntOrNull() ?: 0
