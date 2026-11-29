package xuganquan.app.fastman.data.remote

import org.json.JSONArray
import org.json.JSONObject
import xuganquan.app.fastman.data.model.ChannelFeed
import xuganquan.app.fastman.data.model.ChannelInfo
import xuganquan.app.fastman.data.model.FeedResult
import xuganquan.app.fastman.data.model.SiteKind
import xuganquan.app.fastman.data.model.StreamInfo
import xuganquan.app.fastman.data.model.Video
import xuganquan.app.fastman.data.prefs.StreamFormat

/**
 * TikTok 匿名数据源。TikTok 没有公开搜索 API，这里解析公开主页 / 搜索页内嵌的
 * __UNIVERSAL_DATA_FOR_REHYDRATION__ JSON，并用 RSSHub 作为主页回退。
 * 遇到风控时返回明确错误，不做登录绕过。
 */
class TikTokApi(private val http: HttpClient) : SiteApi {

    override val siteId: String = SiteKind.TIKTOK.id

    override suspend fun search(query: String): FeedResult {
        val errors = mutableListOf<String>()
        runCatching { searchPage(query) }
            .onSuccess { return FeedResult(it) }
            .onFailure { errors += it.message.orEmpty() }
        return FeedResult(
            error = errors.firstOrNull { it.isNotBlank() }
                ?: "TikTok 搜索页没有公开数据，可复制视频链接后使用浏览器打开",
        )
    }

    override suspend fun resolveChannel(input: String): ChannelInfo {
        val username = extractUsername(input)
            ?: throw IllegalArgumentException("请输入 TikTok 用户名或主页地址")
        return ChannelInfo(channelKey = username, name = "@$username")
    }

    override suspend fun fetchChannel(channelKey: String): ChannelFeed {
        val username = extractUsername(channelKey)
            ?: return ChannelFeed(channelKey, channelKey, emptyList(), "无法识别 TikTok 用户名")

        val pageResult = runCatching { fetchProfilePage(username) }
        pageResult.getOrNull()?.let { (name, videos) ->
            if (videos.isNotEmpty()) return ChannelFeed(username, name, videos)
        }

        val rssResult = runCatching { fetchProfileRss(username) }
        rssResult.getOrNull()?.let { if (it.videos.isNotEmpty()) return it }

        val error = pageResult.exceptionOrNull()?.message
            ?: rssResult.exceptionOrNull()?.message
            ?: "TikTok 主页需要登录或风控验证，无法匿名读取"
        return ChannelFeed(username, "@$username", emptyList(), error)
    }

    override suspend fun resolveStream(
        video: Video,
        maxQuality: Int,
        format: StreamFormat,
    ): StreamInfo? {
        val pageUrl = video.pageUrl.ifBlank { "https://www.tiktok.com/video/${video.videoId}" }
        val html = http.getText(
            pageUrl,
            headers = mapOf("User-Agent" to HttpClient.MOBILE_UA),
            accept = "text/html",
            timeoutSeconds = 20,
        )

        val candidates = mutableListOf<String>()
        PLAY_ADDR_REGEX.findAll(html).forEach { match ->
            candidates += RemoteText.unescapeJs(match.groupValues[1])
        }
        universalJson(html)?.let { json ->
            collectPlayUrls(json, candidates)
        }

        val url = candidates.firstOrNull { it.startsWith("http") && it.contains(".mp4") }
            ?: candidates.firstOrNull { it.startsWith("http") }
            ?: throw IllegalStateException("TikTok 需要签名校验，无法匿名解析播放地址，可在浏览器中打开")

        return StreamInfo(
            url = url,
            headers = mapOf(
                "Referer" to "https://www.tiktok.com/",
                "User-Agent" to HttpClient.MOBILE_UA,
            ),
        )
    }

    // ---------------- 页面解析 ----------------

    private suspend fun searchPage(query: String): List<Video> {
        val url = "https://www.tiktok.com/search?q=${RemoteText.urlEncode(query)}"
        val html = http.getText(
            url,
            headers = mapOf("User-Agent" to HttpClient.MOBILE_UA),
            accept = "text/html",
            timeoutSeconds = 20,
        )
        val json = universalJson(html)
            ?: throw IllegalStateException("TikTok 搜索页没有内嵌数据")
        val videos = collectVideos(json, fallbackUser = "")
        if (videos.isEmpty()) throw IllegalStateException("TikTok 搜索页没有解析到视频")
        return videos
    }

    private suspend fun fetchProfilePage(username: String): Pair<String, List<Video>> {
        val html = http.getText(
            "https://www.tiktok.com/@$username",
            headers = mapOf("User-Agent" to HttpClient.MOBILE_UA),
            accept = "text/html",
            timeoutSeconds = 20,
        )
        val json = universalJson(html)
            ?: throw IllegalStateException("TikTok 主页没有内嵌数据（可能需要登录或验证）")
        val nickname = findNickname(json).ifBlank { "@$username" }
        val videos = collectVideos(json, fallbackUser = username)
        if (videos.isEmpty()) throw IllegalStateException("该主页没有公开视频")
        return nickname to videos
    }

    private suspend fun fetchProfileRss(username: String): ChannelFeed {
        var last: Throwable? = null
        for (base in RSSHUB_INSTANCES) {
            try {
                val xml = http.getText(
                    "$base/tiktok/user/$username",
                    accept = "application/rss+xml",
                    timeoutSeconds = PUBLIC_INSTANCE_TIMEOUT,
                )
                val feed = RssParser.parse(xml)
                val videos = feed.entries.mapNotNull { entry ->
                    val videoId = VIDEO_ID_REGEX.find(entry.link)?.groupValues?.get(1)
                        ?: return@mapNotNull null
                    Video(
                        siteId = siteId,
                        videoId = videoId,
                        title = entry.title,
                        channelName = feed.title.ifBlank { "@$username" },
                        channelKey = username,
                        thumbnailUrl = entry.thumbnail,
                        durationSeconds = entry.durationSeconds,
                        publishedAt = entry.publishedAt,
                        pageUrl = "https://www.tiktok.com/@$username/video/$videoId",
                    )
                }
                if (videos.isNotEmpty()) {
                    return ChannelFeed(username, feed.title.ifBlank { "@$username" }, videos)
                }
            } catch (error: Throwable) {
                last = error
            }
        }
        throw last ?: IllegalStateException("RSSHub 不可用")
    }

    private fun universalJson(html: String): JSONObject? {
        val marker = html.indexOf("__UNIVERSAL_DATA_FOR_REHYDRATION__")
        if (marker < 0) return null
        val contentStart = html.indexOf('>', marker)
        if (contentStart < 0) return null
        val end = html.indexOf("</script>", contentStart)
        if (end <= contentStart) return null
        val raw = RemoteText.decodeEntities(html.substring(contentStart + 1, end))
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun collectVideos(root: JSONObject, fallbackUser: String): List<Video> {
        val objects = mutableListOf<JSONObject>()
        collectItemObjects(root, objects)
        val seen = mutableSetOf<String>()
        return objects.mapNotNull { item ->
            val video = item.optJSONObject("video") ?: return@mapNotNull null
            val videoId = item.optString("id")
            if (videoId.isBlank() || !seen.add(videoId)) return@mapNotNull null
            val author = item.optJSONObject("author")?.optString("uniqueId").orEmpty()
                .ifBlank { fallbackUser }
            val cover = video.optString("cover")
                .ifBlank { video.optString("dynamicCover") }
                .ifBlank { video.optString("originCover") }
            val created = item.optLong("createTime").let { if (it > 0) it * 1000 else 0L }
            Video(
                siteId = siteId,
                videoId = videoId,
                title = item.optString("desc").ifBlank { "TikTok $videoId" },
                channelName = author.ifBlank { "TikTok" },
                channelKey = author.ifBlank { fallbackUser },
                thumbnailUrl = RemoteText.httpsUrl(cover),
                durationSeconds = video.optLong("duration").takeIf { it in 1..86_400 } ?: 0L,
                publishedAt = created,
                pageUrl = if (author.isBlank()) {
                    "https://www.tiktok.com/video/$videoId"
                } else {
                    "https://www.tiktok.com/@$author/video/$videoId"
                },
            )
        }.take(30)
    }

    private fun collectItemObjects(element: Any?, out: MutableList<JSONObject>) {
        when (element) {
            is JSONObject -> {
                if (element.optString("id").isNotBlank() && element.optJSONObject("video") != null) {
                    out += element
                }
                val keys = element.keys()
                while (keys.hasNext()) {
                    collectItemObjects(element.opt(keys.next()), out)
                }
            }

            is JSONArray -> {
                for (index in 0 until element.length()) {
                    collectItemObjects(element.opt(index), out)
                }
            }
        }
    }

    private fun findNickname(root: JSONObject): String {
        val queue = ArrayDeque<Any?>()
        queue += root
        while (queue.isNotEmpty()) {
            when (val current = queue.removeFirst()) {
                is JSONObject -> {
                    val nickname = current.optString("nickname")
                    if (nickname.isNotBlank()) return nickname
                    val keys = current.keys()
                    while (keys.hasNext()) queue += current.opt(keys.next())
                }

                is JSONArray -> {
                    for (index in 0 until current.length()) queue += current.opt(index)
                }
            }
        }
        return ""
    }

    private fun collectPlayUrls(element: Any?, out: MutableList<String>) {
        when (element) {
            is JSONObject -> {
                val keys = element.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = element.opt(key)
                    if (value is String && key in PLAY_KEYS && value.startsWith("http")) {
                        out += RemoteText.unescapeJs(value)
                    } else {
                        collectPlayUrls(value, out)
                    }
                }
            }

            is JSONArray -> {
                for (index in 0 until element.length()) {
                    collectPlayUrls(element.opt(index), out)
                }
            }
        }
    }

    private fun extractUsername(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return null
        val fromUrl = Regex("tiktok\\.com/@([\\w.]+)").find(trimmed)?.groupValues?.get(1)
        if (fromUrl != null) return fromUrl
        return trimmed.removePrefix("@").takeIf { it.matches(Regex("[\\w.]{2,64}")) }
    }

    private companion object {
        val PLAY_ADDR_REGEX = Regex("\"playAddr\"\\s*:\\s*\"([^\"]+)\"")
        val VIDEO_ID_REGEX = Regex("/video/(\\d+)")
        val PLAY_KEYS = setOf("playAddr", "downloadAddr", "playApi", "playUrl")
        val RSSHUB_INSTANCES = listOf(
            "https://rsshub.app",
            "https://rsshub.rssforever.com",
        )
    }
}
