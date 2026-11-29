package xuganquan.app.fastman.data.remote

import xuganquan.app.fastman.data.model.ChannelFeed
import xuganquan.app.fastman.data.model.ChannelInfo
import xuganquan.app.fastman.data.model.FeedResult
import xuganquan.app.fastman.data.model.SiteKind
import xuganquan.app.fastman.data.model.StreamInfo
import xuganquan.app.fastman.data.model.Video
import xuganquan.app.fastman.data.prefs.StreamFormat

/** 按站点分发匿名抓取请求。所有异常都转换成可展示的文案。 */
class VideoRepository(http: HttpClient) {

    private val apis: Map<String, SiteApi> = listOf(
        YouTubeApi(http),
        BilibiliApi(http),
        TikTokApi(http),
    ).associateBy { it.siteId }

    private fun api(siteId: String): SiteApi =
        apis[siteId] ?: throw IllegalArgumentException("不支持的站点：$siteId")

    suspend fun search(siteId: String, query: String): FeedResult {
        if (query.isBlank()) return FeedResult(error = "请输入搜索关键词")
        return runCatching { api(siteId).search(query) }
            .getOrElse { FeedResult(error = it.readable()) }
    }

    suspend fun fetchChannel(siteId: String, channelKey: String): ChannelFeed =
        runCatching { api(siteId).fetchChannel(channelKey) }
            .getOrElse {
                ChannelFeed(
                    channelKey = channelKey,
                    channelName = channelKey,
                    videos = emptyList(),
                    error = it.readable(),
                )
            }

    suspend fun resolveChannel(siteId: String, input: String): Result<ChannelInfo> =
        runCatching { api(siteId).resolveChannel(input) }
            .recoverCatching { throw IllegalStateException(it.readable()) }

    suspend fun resolveStream(
        video: Video,
        maxQuality: Int,
        format: StreamFormat,
    ): Result<StreamInfo> = runCatching {
        api(video.siteId).resolveStream(video, maxQuality, format)
            ?: throw IllegalStateException("无法解析可播放地址，可在浏览器中打开视频页")
    }

    private fun Throwable.readable(): String = when (this) {
        is HttpException -> "网络请求失败（$code）"
        else -> message?.takeIf { it.isNotBlank() } ?: "未知错误"
    }

    fun siteDisplayName(siteId: String): String =
        SiteKind.fromId(siteId)?.displayName ?: siteId
}
