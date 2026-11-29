package xuganquan.app.fastman.data.model

/** 内置支持的视频站点。数据库中的站点记录由这里初始化。 */
enum class SiteKind(
    val id: String,
    val displayName: String,
    val logo: String,
    val homeUrl: String,
) {
    YOUTUBE("youtube", "YouTube", "youtube", "https://www.youtube.com"),
    BILIBILI("bilibili", "Bilibili", "bilibili", "https://www.bilibili.com"),
    TIKTOK("tiktok", "TikTok", "tiktok", "https://www.tiktok.com"),
    ;

    companion object {
        fun fromId(id: String?): SiteKind? = entries.firstOrNull { it.id == id }
    }
}

/** 与站点无关的视频模型，用于网络层和界面层。 */
data class Video(
    val siteId: String,
    val videoId: String,
    val title: String,
    val channelName: String,
    val channelKey: String,
    val thumbnailUrl: String,
    val durationSeconds: Long,
    val publishedAt: Long,
    val pageUrl: String,
) {
    val videoKey: String get() = "$siteId:$videoId"
}

/** 单个频道的抓取结果，首页按频道分组展示。 */
data class ChannelFeed(
    val channelKey: String,
    val channelName: String,
    val videos: List<Video>,
    val error: String? = null,
)

data class FeedResult(
    val videos: List<Video> = emptyList(),
    val error: String? = null,
)

/** 解析后的可播放流。headers 会附带到播放器请求上（Bilibili 需要 Referer）。 */
data class StreamInfo(
    val url: String,
    val isHls: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
)

data class ChannelInfo(
    val channelKey: String,
    val name: String,
    val avatarUrl: String = "",
)
