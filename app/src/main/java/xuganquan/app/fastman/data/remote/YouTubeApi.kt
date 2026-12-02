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

/** 直接请求 YouTube 公开网页，并解析页面内嵌的初始数据。 */
class YouTubeApi(private val http: HttpClient) : SiteApi {

    override val siteId: String = SiteKind.YOUTUBE.id

    // ---------------- 搜索 ----------------

    override suspend fun search(query: String): FeedResult {
        val url = "$BASE_URL/results?search_query=${RemoteText.urlEncode(query)}"
        val root = initialData(getPage(url))
        val videos = videosFrom(root)
        if (videos.isEmpty()) throw IllegalStateException("YouTube 搜索页没有解析到视频")
        return FeedResult(videos)
    }

    // ---------------- 频道 ----------------

    override suspend fun resolveChannel(input: String): ChannelInfo {
        val trimmed = input.trim()
        val directId = CHANNEL_ID_REGEX.find(trimmed)?.value
        val pageUrl = if (directId != null) {
            channelUrl(directId)
        } else {
            val handle = when {
                trimmed.startsWith("http") -> HANDLE_IN_URL.find(trimmed)?.groupValues?.get(1)
                trimmed.startsWith("@") -> trimmed.removePrefix("@")
                else -> trimmed
            }?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("请输入频道地址、@handle 或 UC 开头的频道 ID")
            "$BASE_URL/@${RemoteText.urlEncode(handle)}"
        }

        val html = getPage(pageUrl)
        val root = initialData(html)
        val channelId = directId ?: channelIdFrom(html, root)
        val name = channelNameFrom(html, root, channelId)
        return ChannelInfo(
            channelKey = channelId,
            name = name,
            avatarUrl = metaContent(html, "og:image").orEmpty(),
        )
    }

    override suspend fun fetchChannel(channelKey: String): ChannelFeed {
        val channelId = if (CHANNEL_ID_REGEX.matches(channelKey)) {
            channelKey
        } else {
            resolveChannel(channelKey).channelKey
        }
        val html = getPage(channelUrl(channelId))
        val root = initialData(html)
        val name = channelNameFrom(html, root, channelId)
        val videos = videosFrom(root, channelId, name)
        if (videos.isEmpty()) throw IllegalStateException("该频道没有解析到公开视频")
        return ChannelFeed(channelId, name, videos)
    }

    // ---------------- 播放地址 ----------------

    override suspend fun resolveStream(
        video: Video,
        maxQuality: Int,
        format: StreamFormat,
    ): StreamInfo? {
        val watchUrl = video.pageUrl.takeIf { it.startsWith("http") }
            ?: "$BASE_URL/watch?v=${video.videoId}"
        val player = embeddedJson(getPage(watchUrl), "ytInitialPlayerResponse")
        val playability = player.optJSONObject("playabilityStatus")
        val status = playability?.optString("status").orEmpty()
        if (status.isNotBlank() && status != "OK") {
            val reason = playability?.optString("reason").orEmpty()
            throw IllegalStateException(reason.ifBlank { "YouTube 视频当前不可播放" })
        }

        val streaming = player.optJSONObject("streamingData") ?: return null
        val hls = streaming.optString("hlsManifestUrl")
            .takeIf { it.startsWith("http") && it.contains(".m3u8") }
        val candidates = mutableListOf<Pair<Int, String>>()
        streaming.optJSONArray("formats")?.let { formats ->
            for (index in 0 until formats.length()) {
                val item = formats.optJSONObject(index) ?: continue
                val url = item.optString("url")
                if (!url.startsWith("http")) continue
                val quality = qualityOf(item.optString("qualityLabel"))
                    .takeIf { it > 0 }
                    ?: item.optInt("height")
                candidates += quality to url
            }
        }
        return pick(candidates, hls, maxQuality, format)
    }

    private fun pick(
        candidates: List<Pair<Int, String>>,
        hls: String?,
        maxQuality: Int,
        format: StreamFormat,
    ): StreamInfo? {
        if (format == StreamFormat.HLS) {
            return hls?.let { StreamInfo(it, isHls = true, headers = STREAM_HEADERS) }
        }
        val cap = if (maxQuality <= 0) Int.MAX_VALUE else maxQuality
        val chosen = candidates
            .filter { it.first == 0 || it.first <= cap }
            .maxByOrNull { it.first }
        if (chosen != null) return StreamInfo(chosen.second, headers = STREAM_HEADERS)
        if (format == StreamFormat.MP4) return null
        return hls?.let { StreamInfo(it, isHls = true, headers = STREAM_HEADERS) }
    }

    // ---------------- 页面解析 ----------------

    private suspend fun getPage(url: String): String = http.getText(
        url,
        headers = PAGE_HEADERS,
        accept = "text/html",
        timeoutSeconds = 20,
    )

    private fun channelUrl(channelId: String): String = "$BASE_URL/channel/$channelId/videos"

    private fun initialData(html: String): JSONObject = embeddedJson(html, "ytInitialData")

    private fun embeddedJson(html: String, marker: String): JSONObject {
        val markerIndex = html.indexOf(marker)
        val start = if (markerIndex >= 0) html.indexOf('{', markerIndex) else -1
        val json = if (start >= 0) {
            RemoteText.balancedJson(html, start)
        } else {
            null
        } ?: throw IllegalStateException("无法解析 YouTube 页面数据")
        return JSONObject(json)
    }

    private fun videosFrom(
        root: JSONObject,
        defaultChannelKey: String = "",
        defaultChannelName: String = "",
    ): List<Video> {
        val renderers = mutableListOf<JSONObject>()
        RENDERER_KEYS.forEach { key -> collectObjects(root, key, renderers) }
        val seen = mutableSetOf<String>()
        return renderers.mapNotNull { renderer ->
            val videoId = renderer.optString("videoId")
            if (videoId.isBlank() || !seen.add(videoId)) return@mapNotNull null

            val owner = renderer.optJSONObject("ownerText")
                ?: renderer.optJSONObject("longBylineText")
                ?: renderer.optJSONObject("shortBylineText")
            val channelKey = owner?.optJSONArray("runs")
                ?.optJSONObject(0)
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optString("browseId")
                .orEmpty()
                .ifBlank { defaultChannelKey }
            val rawThumbnail = renderer.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
                ?.let { thumbs -> thumbs.optJSONObject(thumbs.length() - 1)?.optString("url") }
                .orEmpty()
            val thumbnail = when {
                rawThumbnail.startsWith("//") -> "https:$rawThumbnail"
                rawThumbnail.startsWith("http") -> rawThumbnail
                else -> "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
            }

            Video(
                siteId = siteId,
                videoId = videoId,
                title = nestedText(renderer.optJSONObject("title"))
                    .ifBlank { nestedText(renderer.optJSONObject("headline")) },
                channelName = nestedText(owner).ifBlank { defaultChannelName },
                channelKey = channelKey,
                thumbnailUrl = thumbnail,
                durationSeconds = RemoteText.parseDuration(
                    nestedText(renderer.optJSONObject("lengthText")),
                ),
                publishedAt = 0L,
                pageUrl = "$BASE_URL/watch?v=$videoId",
            )
        }
    }

    private fun channelIdFrom(html: String, root: JSONObject): String {
        val fromData = root.optJSONObject("metadata")
            ?.optJSONObject("channelMetadataRenderer")
            ?.optString("externalId")
            .orEmpty()
        return fromData.takeIf { CHANNEL_ID_REGEX.matches(it) }
            ?: CHANNEL_ID_REGEX.find(html)?.value
            ?: throw IllegalStateException("无法从频道页解析频道 ID")
    }

    private fun channelNameFrom(html: String, root: JSONObject, fallback: String): String =
        root.optJSONObject("metadata")
            ?.optJSONObject("channelMetadataRenderer")
            ?.optString("title")
            ?.takeIf { it.isNotBlank() }
            ?: metaContent(html, "og:title")?.takeIf { it.isNotBlank() }
            ?: fallback

    private fun nestedText(obj: JSONObject?): String {
        if (obj == null) return ""
        obj.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
        val runs = obj.optJSONArray("runs") ?: return ""
        return buildString {
            for (index in 0 until runs.length()) {
                append(runs.optJSONObject(index)?.optString("text").orEmpty())
            }
        }
    }

    private fun collectObjects(element: Any?, key: String, out: MutableList<JSONObject>) {
        when (element) {
            is JSONObject -> {
                element.optJSONObject(key)?.let(out::add)
                val keys = element.keys()
                while (keys.hasNext()) {
                    collectObjects(element.opt(keys.next()), key, out)
                }
            }

            is JSONArray -> {
                for (index in 0 until element.length()) {
                    collectObjects(element.opt(index), key, out)
                }
            }
        }
    }

    private fun metaContent(html: String, property: String): String? {
        val patterns = listOf(
            Regex(
                "<meta[^>]+(?:property|name)=[\"']$property[\"'][^>]*content=[\"']([^\"']*)[\"']",
                RegexOption.IGNORE_CASE,
            ),
            Regex(
                "<meta[^>]+content=[\"']([^\"']*)[\"'][^>]*(?:property|name)=[\"']$property[\"']",
                RegexOption.IGNORE_CASE,
            ),
        )
        return patterns.firstNotNullOfOrNull { pattern ->
            pattern.find(html)?.groupValues?.getOrNull(1)
        }
    }

    private companion object {
        /** 桌面版站点，返回完整的 ytInitialData 结构。 */
        const val BASE_URL = "https://www.youtube.com"
        val RENDERER_KEYS = listOf(
            "videoRenderer",
            "compactVideoRenderer",
            "videoWithContextRenderer",
            "gridVideoRenderer",
        )
        val PAGE_HEADERS = mapOf(
            "User-Agent" to HttpClient.DESKTOP_UA,
            "Accept-Language" to "en-US,en;q=0.9",
        )
        val STREAM_HEADERS = mapOf(
            "User-Agent" to HttpClient.DESKTOP_UA,
            "Referer" to "$BASE_URL/",
        )
        val CHANNEL_ID_REGEX = Regex("UC[\\w-]{22}")
        val HANDLE_IN_URL = Regex("@([\\w.-]+)")
    }
}
