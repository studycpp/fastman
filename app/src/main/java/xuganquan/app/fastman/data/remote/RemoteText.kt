package xuganquan.app.fastman.data.remote

import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal object RemoteText {

    fun urlEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    fun md5(value: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun stripTags(input: String): String =
        decodeEntities(input.replace(Regex("<[^>]*>"), " ")).trim()

    fun decodeEntities(input: String): String {
        var text = input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
        text = Regex("&#(\\d+);").replace(text) { match ->
            match.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: match.value
        }
        return text
    }

    /** 支持 "1:02:03"、"12:34" 和纯秒数。 */
    fun parseDuration(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        val cleaned = text.trim()
        if (!cleaned.contains(':')) return cleaned.toLongOrNull() ?: 0L
        val parts = cleaned.split(':').mapNotNull { it.trim().toLongOrNull() }
        if (parts.isEmpty()) return 0L
        return parts.fold(0L) { acc, part -> acc * 60 + part }
    }

    fun parseDate(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        val cleaned = text.trim()
        return runCatching { OffsetDateTime.parse(cleaned).toInstant().toEpochMilli() }
            .recoverCatching {
                ZonedDateTime.parse(cleaned, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant().toEpochMilli()
            }
            .recoverCatching { Instant.parse(cleaned).toEpochMilli() }
            .getOrDefault(0L)
    }

    /** 从 startIndex 处的 '{' 开始，按括号配对截取完整 JSON。 */
    fun balancedJson(text: String, startIndex: Int): String? {
        if (startIndex !in text.indices || text[startIndex] != '{') return null
        var depth = 0
        var inString = false
        var escaped = false
        for (index in startIndex until text.length) {
            val char = text[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
            } else {
                when (char) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return text.substring(startIndex, index + 1)
                    }
                }
            }
        }
        return null
    }

    fun unescapeJs(input: String): String {
        var text = input
            .replace("\\u002F", "/")
            .replace("\\u0026", "&")
            .replace("\\u003D", "=")
            .replace("\\/", "/")
        text = Regex("\\\\u([0-9a-fA-F]{4})").replace(text) { match ->
            match.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: match.value
        }
        return decodeEntities(text)
    }

    fun httpsUrl(value: String): String = when {
        value.startsWith("//") -> "https:$value"
        value.startsWith("http") -> value
        value.isBlank() -> ""
        else -> "https://$value"
    }
}
