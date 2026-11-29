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
 * YouTube 匿名数据源：
 * 1. Piped 公共 API（搜索 / 频道 / 播放地址）
 * 2. Invidious 公共 API（回退）
 * 3. YouTube 公开 RSS 与搜索页静态 JSON（最后回退）
 */
class YouTubeApi(private val http: HttpClient) : SiteApi {

    override val siteId: String = SiteKind.YOUTUBE.id

    @Volatile
    private var lastPipedBase: String? = null

    // ---------------- 搜索 ----------------

    override suspend fun search(query: String): FeedResult {
        val errors = mutableListOf<String>()

        runCatching { searchPiped(query) }
            .onSuccess { return FeedResult(it) }
            .onFailure { errors += it.message.orEmpty() }

        runCatching { searchInvidious(query) }
            .onSuccess { return FeedResult(it) }
            .onFailure { errors += it.message.orEmpty() }

        runCatching { searchHtml(query) }
            .onSuccess { return FeedResult(it) }
            .onFailure { errors += it.message.orEmpty() }

        return FeedResult(error = errors.firstOrNull { it.isNotBlank() } ?: "搜索失败")
    }

    private suspend fun searchPiped(query: String): List<Video> {
        val body = pipedText(
            "/search?q=${RemoteText.urlEncode(query)}&filter=videos",
        )
        val items = JSONObject(body).optJSONArray("items") ?: return emptyList()
        return buildList {
            for (index in 0 until items.length()) {
                items.optJSONObject(index)?.let { item ->
                    pipedStreamToVideo(item)?.let(::add)
                }
            }
        }
    }

    private suspend fun searchInvidious(query: String): List<Video> {
        val body = invidiousText(
            "/api/v1/search?q=${RemoteText.urlEncode(query)}&type=video&region=US",
        )
        val items = JSONArray(body)
        return buildList {
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue
                val videoId = item.optString("videoId")
                if (videoId.isBlank()) continue
                add(
                    Video(
                        siteId = siteId,
                        videoId = videoId,
                        title = item.optString("title"),
                        channelName = item.optString("author"),
                        channelKey = item.optString("authorId"),
                        thumbnailUrl = invidiousThumbnail(item),
                        durationSeconds = item.optLong("lengthSeconds"),
                        publishedAt = fixedEpoch(item.optLong("published")),
                        pageUrl = "https://www.youtube.com/watch?v=$videoId",
                    ),
                )
            }
        }.ifEmpty { throw IllegalStateException("Invidious 搜索无结果") }
    }

    private suspend fun searchHtml(query: String): List<Video> {
        val url = "https://www.youtube.com/results?search_query=${RemoteText.urlEncode(query)}"
        val html = http.getText(
            url,
            headers = mapOf("User-Agent" to HttpClient.DESKTOP_UA),
            accept = "text/html",
            timeoutSeconds = 20,
        )
        val marker = html.indexOf("ytInitialData")
        val brace = if (marker >= 0) html.indexOf('{', marker) else -1
        val jsonText = if (brace >= 0) RemoteText.balancedJson(html, brace) else null
            ?: throw IllegalStateException("无法解析 YouTube 搜索页")
        val renderers = mutableListOf<JSONObject>()
        collectObjects(JSONObject(jsonText), "videoRenderer", renderers)
        val videos = renderers.mapNotNull { renderer ->
            val videoId = renderer.optString("videoId")
            if (videoId.isBlank()) return@mapNotNull null
            val thumbnail = renderer.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
                ?.let { thumbs -> thumbs.optJSONObject(thumbs.length() - 1)?.optString("url") }
                .orEmpty()
            Video(
                siteId = siteId,
                videoId = videoId,
                title = nestedText(renderer.optJSONObject("title")),
                channelName = nestedText(renderer.optJSONObject("ownerText")),
                channelKey = renderer.optJSONObject("ownerText")
                    ?.optJSONArray("runs")
                    ?.optJSONObject(0)
                    ?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId")
                    .orEmpty(),
                thumbnailUrl = thumbnail,
                durationSeconds = RemoteText.parseDuration(
                    renderer.optJSONObject("lengthText")?.optString("simpleText"),
                ),
                publishedAt = 0L,
                pageUrl = "https://www.youtube.com/watch?v=$videoId",
            )
        }
        return videos.ifEmpty { throw IllegalStateException("YouTube 搜索页没有解析到视频") }
    }

    // ---------------- 频道 ----------------

    override suspend fun resolveChannel(input: String): ChannelInfo {
        val trimmed = input.trim()
        val direct = CHANNEL_ID_REGEX.find(trimmed)?.value
        if (direct != null) {
            val name = runCatching { fetchRss(direct).first }.getOrNull()
            return ChannelInfo(channelKey = direct, name = name?.takeIf { it.isNotBlank() } ?: direct)
        }

        val handle = when {
            trimmed.startsWith("http") -> HANDLE_IN_URL.find(trimmed)?.groupValues?.get(1)
            trimmed.startsWith("@") -> trimmed.removePrefix("@")
            else -> trimmed
        }?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("请输入频道地址、@handle 或 UC 开头的频道 ID")

        val html = http.getText(
            "https://www.youtube.com/@${RemoteText.urlEncode(handle)}/videos",
            headers = mapOf("User-Agent" to HttpClient.DESKTOP_UA),
            accept = "text/html",
            timeoutSeconds = 20,
        )
        val channelId = CHANNEL_ID_REGEX.find(html)?.value
            ?: throw IllegalStateException("无法解析该频道，请改用 UC 开头的频道 ID")
        val name = metaContent(html, "og:title")?.takeIf { it.isNotBlank() } ?: "@$handle"
        val avatar = metaContent(html, "og:image").orEmpty()
        return ChannelInfo(channelKey = channelId, name = name, avatarUrl = avatar)
    }

    override suspend fun fetchChannel(channelKey: String): ChannelFeed {
        val channelId = if (CHANNEL_ID_REGEX.matches(channelKey)) {
            channelKey
        } else {
            runCatching { resolveChannel(channelKey).channelKey }.getOrElse { channelKey }
        }

        var lastError: String? = null

        runCatching { fetchPipedChannel(channelId) }
            .onSuccess { (name, videos) ->
                if (videos.isNotEmpty()) return ChannelFeed(channelId, name, videos)
                lastError = "该频道暂时没有可用的公开视频"
            }
            .onFailure { lastError = it.message }

        runCatching { fetchInvidiousChannel(channelId) }
            .onSuccess { (name, videos) ->
                if (videos.isNotEmpty()) return ChannelFeed(channelId, name, videos)
            }
            .onFailure { if (lastError.isNullOrBlank()) lastError = it.message }

        runCatching { fetchRss(channelId) }
            .onSuccess { (name, videos) -> return ChannelFeed(channelId, name, videos) }
            .onFailure { if (lastError.isNullOrBlank()) lastError = it.message }

        return ChannelFeed(
            channelKey = channelId,
            channelName = channelKey,
            videos = emptyList(),
            error = lastError ?: "无法匿名读取该频道的视频",
        )
    }

    private suspend fun fetchPipedChannel(channelId: String): Pair<String, List<Video>> {
        val body = pipedText("/channel/$channelId")
        val json = JSONObject(body)
        val name = json.optString("name").ifBlank { channelId }
        val streams = json.optJSONArray("relatedStreams") ?: JSONArray()
        val videos = buildList {
            for (index in 0 until streams.length()) {
                streams.optJSONObject(index)?.let { item ->
                    pipedStreamToVideo(item)?.let(::add)
                }
            }
        }
        if (videos.isEmpty()) throw IllegalStateException("Piped 频道数据为空")
        return name to videos
    }

    private suspend fun fetchInvidiousChannel(channelId: String): Pair<String, List<Video>> {
        val body = invidiousText("/api/v1/channels/$channelId")
        val json = JSONObject(body)
        val name = json.optString("author").ifBlank { channelId }
        val latest = json.optJSONArray("latestVideos") ?: json.optJSONArray("videos")
            ?: throw IllegalStateException("Invidious 频道数据为空")
        val videos = buildList {
            for (index in 0 until latest.length()) {
                val item = latest.optJSONObject(index) ?: continue
                val videoId = item.optString("videoId")
                if (videoId.isBlank()) continue
                add(
                    Video(
                        siteId = siteId,
                        videoId = videoId,
                        title = item.optString("title"),
                        channelName = item.optString("author").ifBlank { name },
                        channelKey = channelId,
                        thumbnailUrl = invidiousThumbnail(item),
                        durationSeconds = item.optLong("lengthSeconds"),
                        publishedAt = fixedEpoch(item.optLong("published")),
                        pageUrl = "https://www.youtube.com/watch?v=$videoId",
                    ),
                )
            }
        }
        return name to videos
    }

    private suspend fun fetchRss(channelId: String): Pair<String, List<Video>> {
        val xml = http.getText(
            "https://www.youtube.com/feeds/videos.xml?channel_id=$channelId",
            accept = "application/xml",
            timeoutSeconds = 20,
        )
        val feed = RssParser.parse(xml)
        val videos = feed.entries.mapNotNull { entry ->
            val videoId = YOUTUBE_ID_REGEX.find(entry.link)?.groupValues?.get(1)
                ?: entry.id.takeIf { it.length == 11 }
                ?: return@mapNotNull null
            Video(
                siteId = siteId,
                videoId = videoId,
                title = entry.title,
                channelName = feed.title.ifBlank { channelId },
                channelKey = channelId,
                thumbnailUrl = entry.thumbnail.ifBlank {
                    "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                },
                durationSeconds = entry.durationSeconds,
                publishedAt = entry.publishedAt,
                pageUrl = "https://www.youtube.com/watch?v=$videoId",
            )
        }
        if (videos.isEmpty()) throw IllegalStateException("该频道没有公开的 RSS 视频")
        return feed.title to videos
    }

    // ---------------- 播放地址 ----------------

    override suspend fun resolveStream(
        video: Video,
        maxQuality: Int,
        format: StreamFormat,
    ): StreamInfo? {
        runCatching { streamPiped(video.videoId, maxQuality, format) }
            .onSuccess { if (it != null) return it }

        runCatching { streamInvidious(video.videoId, maxQuality, format) }
            .onSuccess { if (it != null) return it }

        val base = lastPipedBase
        if (base != null && format != StreamFormat.HLS) {
            return StreamInfo("$base/latest_version?id=${video.videoId}&itag=18")
        }
        return null
    }

    private suspend fun streamPiped(
        videoId: String,
        maxQuality: Int,
        format: StreamFormat,
    ): StreamInfo? {
        val json = JSONObject(pipedText("/streams/$videoId"))
        val hls = json.optString("hls")
            .takeIf { it.startsWith("http") && it.contains(".m3u8") }
        val candidates = mutableListOf<Pair<Int, JSONObject>>()
        json.optJSONArray("videoStreams")?.let { streams ->
            for (index in 0 until streams.length()) {
                val stream = streams.optJSONObject(index) ?: continue
                if (stream.optBoolean("videoOnly", false)) continue
                if (stream.optString("url").isBlank()) continue
                candidates += qualityOf(stream.optString("quality")) to stream
            }
        }
        return pick(candidates, hls, maxQuality, format) { stream ->
            stream.optString("url")
        }
    }

    private suspend fun streamInvidious(
        videoId: String,
        maxQuality: Int,
        format: StreamFormat,
    ): StreamInfo? {
        val json = JSONObject(invidiousText("/api/v1/videos/$videoId"))
        val hls = json.optString("hlsUrl")
            .takeIf { it.startsWith("http") && it.contains(".m3u8") }
        val candidates = mutableListOf<Pair<Int, JSONObject>>()
        json.optJSONArray("formatStreams")?.let { streams ->
            for (index in 0 until streams.length()) {
                val stream = streams.optJSONObject(index) ?: continue
                if (stream.optString("url").isBlank()) continue
                candidates += qualityOf(stream.optString("qualityLabel")) to stream
            }
        }
        return pick(candidates, hls, maxQuality, format) { stream ->
            stream.optString("url")
        }
    }

    private fun pick(
        candidates: List<Pair<Int, JSONObject>>,
        hls: String?,
        maxQuality: Int,
        format: StreamFormat,
        urlOf: (JSONObject) -> String,
    ): StreamInfo? {
        if (format == StreamFormat.HLS) {
            return hls?.let { StreamInfo(it, isHls = true) }
        }
        val cap = if (maxQuality <= 0) Int.MAX_VALUE else maxQuality
        val progressive = candidates
            .filter { it.first == 0 || it.first <= cap }
            .sortedByDescending { it.first }
            .mapNotNull { (quality, stream) ->
                val url = urlOf(stream)
                if (url.isBlank()) null else quality to url
            }
        val chosen = progressive.firstOrNull()
        if (chosen != null) {
            return if (format == StreamFormat.MP4 || !chosen.second.contains("m3u8")) {
                StreamInfo(chosen.second)
            } else {
                StreamInfo(chosen.second, isHls = true)
            }
        }
        if (format == StreamFormat.MP4) return null
        return hls?.let { StreamInfo(it, isHls = true) }
    }

    // ---------------- 工具 ----------------

    private suspend fun pipedText(path: String): String {
        var last: Throwable? = null
        for (base in PIPED_INSTANCES) {
            try {
                val body = http.getText(
                    "$base$path",
                    accept = "application/json",
                    timeoutSeconds = PUBLIC_INSTANCE_TIMEOUT,
                )
                if (!body.trimStart().startsWith("{") && !body.trimStart().startsWith("[")) {
                    throw IllegalStateException("Piped 返回了非 JSON 内容")
                }
                lastPipedBase = base
                return body
            } catch (error: Throwable) {
                last = error
            }
        }
        throw last ?: IllegalStateException("Piped 不可用")
    }

    private suspend fun invidiousText(path: String): String {
        var last: Throwable? = null
        for (base in INVIDIOUS_INSTANCES) {
            try {
                val body = http.getText(
                    "$base$path",
                    accept = "application/json",
                    timeoutSeconds = PUBLIC_INSTANCE_TIMEOUT,
                )
                val trimmed = body.trimStart()
                if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
                    throw IllegalStateException("Invidious 返回了非 JSON 内容")
                }
                return body
            } catch (error: Throwable) {
                last = error
            }
        }
        throw last ?: IllegalStateException("Invidious 不可用")
    }

    private fun pipedStreamToVideo(item: JSONObject): Video? {
        val path = item.optString("url")
        val videoId = YOUTUBE_ID_REGEX.find(path)?.groupValues?.get(1)
            ?: path.substringAfterLast('/').takeIf { it.length == 11 }
            ?: return null
        val channelKey = item.optString("uploaderUrl").substringAfter("/channel/", "")
        return Video(
            siteId = siteId,
            videoId = videoId,
            title = item.optString("title"),
            channelName = item.optString("uploaderName"),
            channelKey = channelKey,
            thumbnailUrl = item.optString("thumbnail"),
            durationSeconds = item.optLong("duration"),
            publishedAt = fixedEpoch(item.optLong("uploaded")),
            pageUrl = "https://www.youtube.com/watch?v=$videoId",
        )
    }

    private fun invidiousThumbnail(item: JSONObject): String {
        val thumbs = item.optJSONArray("videoThumbnails") ?: return ""
        return thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
    }

    /** 秒级时间戳统一成毫秒。 */
    private fun fixedEpoch(value: Long): Long = when {
        value <= 0L -> 0L
        value < 10_000_000_000L -> value * 1000
        else -> value
    }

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
        val PIPED_INSTANCES = listOf(
            "https://pipedapi.kavin.rocks",
            "https://pipedapi.adminforge.de",
            "https://pipedapi.reallyaweso.me",
            "https://pipedapi.ducks.party",
        )
        val INVIDIOUS_INSTANCES = listOf(
            "https://inv.nadeko.net",
            "https://invidious.nerdvpn.de",
            "https://inv.tux.pizza",
        )
        val CHANNEL_ID_REGEX = Regex("UC[\\w-]{22}")
        val HANDLE_IN_URL = Regex("@([\\w.-]+)")
        val YOUTUBE_ID_REGEX = Regex("[?&]v=([A-Za-z0-9_-]{6,})")
    }
}
