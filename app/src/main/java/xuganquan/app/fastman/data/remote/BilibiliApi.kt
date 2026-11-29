package xuganquan.app.fastman.data.remote

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import xuganquan.app.fastman.data.model.ChannelFeed
import xuganquan.app.fastman.data.model.ChannelInfo
import xuganquan.app.fastman.data.model.FeedResult
import xuganquan.app.fastman.data.model.SiteKind
import xuganquan.app.fastman.data.model.StreamInfo
import xuganquan.app.fastman.data.model.Video
import xuganquan.app.fastman.data.prefs.StreamFormat

/**
 * Bilibili 匿名数据源：使用公开 Web API + WBI 签名。
 * 不需要账号 Cookie；部分高画质或受限视频需要登录，此时会明确报错。
 */
class BilibiliApi(private val http: HttpClient) : SiteApi {

    override val siteId: String = SiteKind.BILIBILI.id

    private val mutex = Mutex()

    @Volatile
    private var mixinKey: String? = null

    @Volatile
    private var mixinKeyAt: Long = 0L

    // ---------------- 搜索 ----------------

    override suspend fun search(query: String): FeedResult {
        val data = apiWithFallback(
            path = "/x/web-interface/wbi/search/type",
            plainPath = "/x/web-interface/search/type",
            params = mapOf(
                "search_type" to "video",
                "keyword" to query,
                "page" to "1",
                "page_size" to "30",
            ),
        )
        val result = data.optJSONArray("result") ?: throw IllegalStateException("Bilibili 没有返回搜索结果")
        val videos = buildList {
            for (index in 0 until result.length()) {
                val item = result.optJSONObject(index) ?: continue
                val bvid = item.optString("bvid")
                if (bvid.isBlank()) continue
                add(
                    Video(
                        siteId = siteId,
                        videoId = bvid,
                        title = RemoteText.stripTags(item.optString("title")),
                        channelName = item.optString("author"),
                        channelKey = item.optLong("mid").takeIf { it > 0 }?.toString().orEmpty(),
                        thumbnailUrl = RemoteText.httpsUrl(item.optString("pic")),
                        durationSeconds = RemoteText.parseDuration(item.optString("duration")),
                        publishedAt = fixedEpoch(item.optLong("pubdate")),
                        pageUrl = "https://www.bilibili.com/video/$bvid",
                    ),
                )
            }
        }
        return FeedResult(videos)
    }

    // ---------------- 频道 ----------------

    override suspend fun resolveChannel(input: String): ChannelInfo {
        val mid = extractMid(input)
            ?: throw IllegalArgumentException("请输入 UP 主空间地址（space.bilibili.com/UID）或纯数字 UID")
        val info = runCatching {
            val data = apiWithFallback(
                path = "/x/space/wbi/acc/info",
                plainPath = "/x/space/acc/info",
                params = mapOf("mid" to mid),
            )
            ChannelInfo(
                channelKey = mid,
                name = data.optString("name").ifBlank { "UID $mid" },
                avatarUrl = RemoteText.httpsUrl(data.optString("face")),
            )
        }
        return info.getOrElse {
            ChannelInfo(channelKey = mid, name = "UID $mid")
        }
    }

    override suspend fun fetchChannel(channelKey: String): ChannelFeed {
        val mid = extractMid(channelKey)
            ?: return ChannelFeed(channelKey, channelKey, emptyList(), "无法识别 Bilibili UID")

        val apiResult = runCatching { fetchChannelApi(mid) }
        apiResult.getOrNull()?.let { if (it.videos.isNotEmpty()) return it }

        val rssResult = runCatching { fetchChannelRss(mid) }
        rssResult.getOrNull()?.let { if (it.videos.isNotEmpty()) return it }

        val error = apiResult.exceptionOrNull()?.message
            ?: rssResult.exceptionOrNull()?.message
            ?: "无法读取该 UP 主的视频"
        return ChannelFeed(mid, "UID $mid", emptyList(), error)
    }

    private suspend fun fetchChannelApi(mid: String): ChannelFeed {
        val data = apiWithFallback(
            path = "/x/space/wbi/arc/search",
            plainPath = "/x/space/arc/search",
            params = mapOf(
                "mid" to mid,
                "ps" to "30",
                "pn" to "1",
                "order" to "pubdate",
                "platform" to "web",
            ),
        )
        val list = data.optJSONObject("list") ?: throw IllegalStateException("Bilibili 频道数据为空")
        val vlist = list.optJSONArray("vlist") ?: throw IllegalStateException("Bilibili 频道数据为空")
        val videos = buildList {
            for (index in 0 until vlist.length()) {
                val item = vlist.optJSONObject(index) ?: continue
                val bvid = item.optString("bvid")
                if (bvid.isBlank()) continue
                add(
                    Video(
                        siteId = siteId,
                        videoId = bvid,
                        title = RemoteText.stripTags(item.optString("title")),
                        channelName = item.optString("author"),
                        channelKey = mid,
                        thumbnailUrl = RemoteText.httpsUrl(item.optString("pic")),
                        durationSeconds = RemoteText.parseDuration(item.optString("length")),
                        publishedAt = fixedEpoch(item.optLong("created")),
                        pageUrl = "https://www.bilibili.com/video/$bvid",
                    ),
                )
            }
        }
        if (videos.isEmpty()) throw IllegalStateException("该 UP 主暂时没有公开视频")
        val name = videos.firstOrNull()?.channelName?.takeIf { it.isNotBlank() }
            ?: runCatching {
                apiWithFallback(
                    path = "/x/space/wbi/acc/info",
                    plainPath = "/x/space/acc/info",
                    params = mapOf("mid" to mid),
                ).optString("name")
            }.getOrNull().orEmpty()
            .ifBlank { "UID $mid" }
        return ChannelFeed(mid, name, videos)
    }

    private suspend fun fetchChannelRss(mid: String): ChannelFeed {
        var last: Throwable? = null
        for (base in RSSHUB_INSTANCES) {
            try {
                val xml = http.getText(
                    "$base/bilibili/user/video/$mid",
                    accept = "application/rss+xml",
                    timeoutSeconds = PUBLIC_INSTANCE_TIMEOUT,
                )
                val feed = RssParser.parse(xml)
                val videos = feed.entries.mapNotNull { entry ->
                    val bvid = BV_REGEX.find(entry.link)?.value
                        ?: entry.link.substringAfterLast('/').takeIf { it.startsWith("BV") }
                        ?: return@mapNotNull null
                    Video(
                        siteId = siteId,
                        videoId = bvid,
                        title = entry.title,
                        channelName = feed.title.ifBlank { "UID $mid" },
                        channelKey = mid,
                        thumbnailUrl = entry.thumbnail,
                        durationSeconds = entry.durationSeconds,
                        publishedAt = entry.publishedAt,
                        pageUrl = "https://www.bilibili.com/video/$bvid",
                    )
                }
                if (videos.isNotEmpty()) {
                    return ChannelFeed(mid, feed.title.ifBlank { "UID $mid" }, videos)
                }
            } catch (error: Throwable) {
                last = error
            }
        }
        throw last ?: IllegalStateException("RSSHub 不可用")
    }

    // ---------------- 播放地址 ----------------

    override suspend fun resolveStream(
        video: Video,
        maxQuality: Int,
        format: StreamFormat,
    ): StreamInfo? {
        val bvid = video.videoId
        val view = JSONObject(
            http.getText(
                "https://api.bilibili.com/x/web-interface/view?bvid=$bvid",
                headers = API_HEADERS,
                accept = "application/json",
                timeoutSeconds = 20,
            ),
        )
        checkCode(view)
        val data = view.optJSONObject("data") ?: throw IllegalStateException("无法读取视频信息")
        val cid = data.optLong("cid").takeIf { it > 0 }
            ?: data.optJSONArray("pages")?.optJSONObject(0)?.optLong("cid")
            ?: 0L
        if (cid <= 0L) throw IllegalStateException("无法读取视频分P信息")

        val playUrl = "https://api.bilibili.com/x/player/playurl" +
            "?bvid=$bvid&cid=$cid&qn=64&fnval=1&fnver=0&fourk=0"
        val play = JSONObject(
            http.getText(
                playUrl,
                headers = API_HEADERS,
                accept = "application/json",
                timeoutSeconds = 20,
            ),
        )
        checkCode(play)
        val durl = play.optJSONObject("data")?.optJSONArray("durl")
        val url = durl?.optJSONObject(0)?.optString("url").orEmpty()
        if (url.isBlank()) {
            throw IllegalStateException("该视频需要登录才能播放，可尝试在浏览器中打开")
        }
        return StreamInfo(
            url = url,
            headers = mapOf(
                "Referer" to "https://www.bilibili.com/",
                "Origin" to "https://www.bilibili.com",
                "User-Agent" to HttpClient.DESKTOP_UA,
            ),
        )
    }

    // ---------------- WBI 签名 ----------------

    private suspend fun apiWithFallback(
        path: String,
        plainPath: String,
        params: Map<String, String>,
    ): JSONObject {
        val signed = runCatching {
            ensureMixinKey()
            requestSigned(path, params)
        }
        if (signed.isSuccess) return signed.getOrThrow()
        return requestPlain(plainPath, params)
    }

    private suspend fun requestSigned(path: String, params: Map<String, String>): JSONObject {
        val key = mixinKey ?: throw IllegalStateException("Bilibili 签名不可用")
        val wts = System.currentTimeMillis() / 1000
        val sorted = (params + ("wts" to wts.toString())).toSortedMap()
        val query = sorted.entries.joinToString("&") { (name, value) ->
            "$name=${RemoteText.urlEncode(value)}"
        }
        val wRid = RemoteText.md5(query + key)
        val body = http.getText(
            "https://api.bilibili.com$path?$query&w_rid=$wRid",
            headers = API_HEADERS,
            accept = "application/json",
            timeoutSeconds = 20,
        )
        val json = JSONObject(body)
        checkCode(json)
        return json.optJSONObject("data") ?: throw IllegalStateException("Bilibili 返回数据为空")
    }

    private suspend fun requestPlain(path: String, params: Map<String, String>): JSONObject {
        val query = params.entries.joinToString("&") { (name, value) ->
            "$name=${RemoteText.urlEncode(value)}"
        }
        val body = http.getText(
            "https://api.bilibili.com$path?$query",
            headers = API_HEADERS,
            accept = "application/json",
            timeoutSeconds = 20,
        )
        val json = JSONObject(body)
        checkCode(json)
        return json.optJSONObject("data") ?: throw IllegalStateException("Bilibili 返回数据为空")
    }

    private suspend fun ensureMixinKey() {
        if (mixinKey != null && System.currentTimeMillis() - mixinKeyAt < 3_600_000L) return
        mutex.withLock {
            if (mixinKey != null && System.currentTimeMillis() - mixinKeyAt < 3_600_000L) return
            runCatching {
                http.getText(
                    "https://www.bilibili.com",
                    headers = mapOf("User-Agent" to HttpClient.DESKTOP_UA),
                    accept = "text/html",
                    timeoutSeconds = 20,
                )
            }
            val nav = JSONObject(
                http.getText(
                    "https://api.bilibili.com/x/web-interface/nav",
                    headers = API_HEADERS,
                    accept = "application/json",
                    timeoutSeconds = 20,
                ),
            )
            val wbi = nav.optJSONObject("data")?.optJSONObject("wbi_img")
                ?: throw IllegalStateException("Bilibili 签名初始化失败")
            val imgKey = wbi.optString("img_url").substringAfterLast('/').substringBefore('.')
            val subKey = wbi.optString("sub_url").substringAfterLast('/').substringBefore('.')
            val raw = imgKey + subKey
            if (raw.length < 64) throw IllegalStateException("Bilibili 签名初始化失败")
            mixinKey = MIXIN_TABLE.map { raw[it].toString() }.joinToString("").take(32)
            mixinKeyAt = System.currentTimeMillis()
        }
    }

    private fun checkCode(json: JSONObject) {
        val code = json.optInt("code", 0)
        if (code == 0) return
        val message = when (code) {
            -101 -> "需要登录才能访问该内容"
            -352, -412 -> "Bilibili 风控校验失败，请稍后重试"
            -404 -> "内容不存在或已被删除"
            else -> json.optString("message").ifBlank { "Bilibili 请求失败（$code）" }
        }
        throw IllegalStateException(message)
    }

    private fun extractMid(input: String): String? {
        val trimmed = input.trim()
        val fromUrl = Regex("bilibili\\.com/space/(\\d+)").find(trimmed)
            ?.groupValues?.get(1)
        if (fromUrl != null) return fromUrl
        return trimmed.takeIf { it.matches(Regex("\\d{3,}")) }
    }

    private fun fixedEpoch(value: Long): Long = when {
        value <= 0L -> 0L
        value < 10_000_000_000L -> value * 1000
        else -> value
    }

    private companion object {
        val API_HEADERS = mapOf(
            "Referer" to "https://www.bilibili.com/",
            "Origin" to "https://www.bilibili.com",
            "User-Agent" to HttpClient.DESKTOP_UA,
        )
        val RSSHUB_INSTANCES = listOf(
            "https://rsshub.app",
            "https://rsshub.rssforever.com",
        )
        val BV_REGEX = Regex("BV[0-9A-Za-z]{10}")
        val MIXIN_TABLE = intArrayOf(
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
            27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
            37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
            22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
        )
    }
}
