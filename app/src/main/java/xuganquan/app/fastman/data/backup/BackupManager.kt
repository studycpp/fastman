package xuganquan.app.fastman.data.backup

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import xuganquan.app.fastman.data.db.FastmanDatabase
import xuganquan.app.fastman.data.db.FavoriteEntity
import xuganquan.app.fastman.data.db.HistoryEntity
import xuganquan.app.fastman.data.db.SubscriptionEntity
import xuganquan.app.fastman.data.model.SiteKind
import xuganquan.app.fastman.data.prefs.AppSettings
import xuganquan.app.fastman.data.prefs.SettingsRepository

enum class BackupKind { SUBSCRIPTIONS, FAVORITES, HISTORY, SETTINGS, ALL }

/** 使用系统文件选择器读写 JSON，备份订阅、收藏、历史与设置。 */
class BackupManager(
    private val context: Context,
    private val database: FastmanDatabase,
    private val settings: SettingsRepository,
) {

    suspend fun export(kind: BackupKind, uri: Uri): Result<Int> = runCatching {
        val root = JSONObject().apply {
            put("format", "fastman.backup")
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("type", kind.name.lowercase())
        }
        var count = 0

        when (kind) {
            BackupKind.SUBSCRIPTIONS -> {
                val array = JSONArray()
                database.subscriptionDao().getAll().forEach { array.put(it.toJson()) }
                root.put("subscriptions", array)
                count = array.length()
            }

            BackupKind.FAVORITES -> {
                val array = JSONArray()
                database.favoriteDao().getAll().forEach { array.put(it.toJson()) }
                root.put("favorites", array)
                count = array.length()
            }

            BackupKind.HISTORY -> {
                val array = JSONArray()
                database.historyDao().getAll().forEach { array.put(it.toJson()) }
                root.put("history", array)
                count = array.length()
            }

            BackupKind.SETTINGS -> {
                root.put("settings", settings.current().toJson())
            }

            BackupKind.ALL -> {
                val subscriptions = JSONArray()
                database.subscriptionDao().getAll().forEach { subscriptions.put(it.toJson()) }
                val favorites = JSONArray()
                database.favoriteDao().getAll().forEach { favorites.put(it.toJson()) }
                val history = JSONArray()
                database.historyDao().getAll().forEach { history.put(it.toJson()) }
                root.put("subscriptions", subscriptions)
                root.put("favorites", favorites)
                root.put("history", history)
                root.put("settings", settings.current().toJson())
                count = subscriptions.length() + favorites.length() + history.length()
            }
        }

        val text = root.toString(2)
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(text.toByteArray(Charsets.UTF_8))
        } ?: error("无法写入所选文件")
        count
    }

    suspend fun import(kind: BackupKind, uri: Uri): Result<Int> = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.reader(Charsets.UTF_8).readText()
        } ?: error("无法读取所选文件")
        if (kind == BackupKind.SUBSCRIPTIONS && !text.trimStart().startsWith("{")) {
            return@runCatching importYouTubeCsv(text)
        }
        val root = JSONObject(text)
        var count = 0

        suspend fun importSubscriptions() {
            val array = root.optJSONArray("subscriptions") ?: return
            val items = buildList {
                for (index in 0 until array.length()) {
                    array.optJSONObject(index)?.toSubscription()?.let(::add)
                }
            }
            if (items.isNotEmpty()) count += database.subscriptionDao().importMerge(items)
        }

        suspend fun importFavorites() {
            val array = root.optJSONArray("favorites") ?: return
            val items = buildList {
                for (index in 0 until array.length()) {
                    array.optJSONObject(index)?.toFavorite()?.let(::add)
                }
            }
            if (items.isNotEmpty()) {
                count += database.favoriteDao().insertAllIgnore(items).count { it != -1L }
            }
        }

        suspend fun importHistory() {
            val array = root.optJSONArray("history") ?: return
            val items = buildList {
                for (index in 0 until array.length()) {
                    array.optJSONObject(index)?.toHistory()?.let(::add)
                }
            }
            if (items.isNotEmpty()) {
                count += database.historyDao().insertAllIgnore(items).count { it != -1L }
            }
        }

        when (kind) {
            BackupKind.SUBSCRIPTIONS -> importSubscriptions()
            BackupKind.FAVORITES -> importFavorites()
            BackupKind.HISTORY -> importHistory()
            BackupKind.SETTINGS -> {
                val json = root.optJSONObject("settings") ?: root
                settings.save(AppSettings.fromJson(json, settings.current()))
            }

            BackupKind.ALL -> {
                importSubscriptions()
                importFavorites()
                importHistory()
                root.optJSONObject("settings")?.let { json ->
                    settings.save(AppSettings.fromJson(json, settings.current()))
                }
            }
        }
        count
    }

    /**
     * 解析 YouTube 订阅导出 CSV：频道ID,频道网址,频道标题。
     * 首行标题行以及无法识别的行会自动跳过。
     */
    private suspend fun importYouTubeCsv(text: String): Int {
        val items = mutableListOf<SubscriptionEntity>()
        text.removePrefix("\uFEFF").lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            val fields = splitCsvLine(line)
            val channelId = fields.getOrNull(0)?.trim().orEmpty()
            if (!channelId.startsWith("UC")) return@forEach
            val title = fields.getOrNull(2)?.trim().orEmpty().ifBlank { channelId }
            items += SubscriptionEntity(
                siteId = SiteKind.YOUTUBE.id,
                channelKey = channelId,
                name = title,
            )
        }
        if (items.isEmpty()) error("没有解析到 YouTube 订阅")
        return database.subscriptionDao().importMerge(items)
    }

    /** 处理带引号与双引号转义的 CSV 行。 */
    private fun splitCsvLine(line: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var index = 0
        while (index < line.length) {
            val char = line[index]
            when {
                inQuotes && char == '"' && index + 1 < line.length && line[index + 1] == '"' -> {
                    current.append('"')
                    index++
                }

                char == '"' -> inQuotes = !inQuotes
                char == ',' && !inQuotes -> {
                    fields += current.toString()
                    current.clear()
                }

                else -> current.append(char)
            }
            index++
        }
        fields += current.toString()
        return fields
    }

    private fun SubscriptionEntity.toJson(): JSONObject = JSONObject().apply {
        put("siteId", siteId)
        put("channelKey", channelKey)
        put("name", name)
        put("avatarUrl", avatarUrl)
        put("addedAt", addedAt)
        put("lastFetchedAt", lastFetchedAt)
    }

    private fun FavoriteEntity.toJson(): JSONObject = JSONObject().apply {
        put("videoKey", videoKey)
        put("siteId", siteId)
        put("videoId", videoId)
        put("title", title)
        put("channelName", channelName)
        put("channelKey", channelKey)
        put("thumbnailUrl", thumbnailUrl)
        put("durationSeconds", durationSeconds)
        put("pageUrl", pageUrl)
        put("savedAt", savedAt)
    }

    private fun HistoryEntity.toJson(): JSONObject = JSONObject().apply {
        put("videoKey", videoKey)
        put("siteId", siteId)
        put("videoId", videoId)
        put("title", title)
        put("channelName", channelName)
        put("channelKey", channelKey)
        put("thumbnailUrl", thumbnailUrl)
        put("durationSeconds", durationSeconds)
        put("pageUrl", pageUrl)
        put("positionMs", positionMs)
        put("watchedAt", watchedAt)
    }

    private fun JSONObject.toSubscription(): SubscriptionEntity? {
        val siteId = optString("siteId")
        val channelKey = optString("channelKey")
        if (siteId.isBlank() || channelKey.isBlank()) return null
        return SubscriptionEntity(
            siteId = siteId,
            channelKey = channelKey,
            name = optString("name").ifBlank { channelKey },
            avatarUrl = optString("avatarUrl"),
            addedAt = optLong("addedAt", System.currentTimeMillis()),
            lastFetchedAt = optLong("lastFetchedAt", 0L),
        )
    }

    private fun JSONObject.toFavorite(): FavoriteEntity? {
        val siteId = optString("siteId")
        val videoId = optString("videoId")
        if (siteId.isBlank() || videoId.isBlank()) return null
        return FavoriteEntity(
            videoKey = optString("videoKey").ifBlank { "$siteId:$videoId" },
            siteId = siteId,
            videoId = videoId,
            title = optString("title"),
            channelName = optString("channelName"),
            channelKey = optString("channelKey"),
            thumbnailUrl = optString("thumbnailUrl"),
            durationSeconds = optLong("durationSeconds"),
            pageUrl = optString("pageUrl"),
            savedAt = optLong("savedAt", System.currentTimeMillis()),
        )
    }

    private fun JSONObject.toHistory(): HistoryEntity? {
        val siteId = optString("siteId")
        val videoId = optString("videoId")
        if (siteId.isBlank() || videoId.isBlank()) return null
        return HistoryEntity(
            videoKey = optString("videoKey").ifBlank { "$siteId:$videoId" },
            siteId = siteId,
            videoId = videoId,
            title = optString("title"),
            channelName = optString("channelName"),
            channelKey = optString("channelKey"),
            thumbnailUrl = optString("thumbnailUrl"),
            durationSeconds = optLong("durationSeconds"),
            pageUrl = optString("pageUrl"),
            positionMs = optLong("positionMs"),
            watchedAt = optLong("watchedAt", System.currentTimeMillis()),
        )
    }
}
