package xuganquan.app.fastman.data.remote

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

data class RssEntry(
    val title: String,
    val link: String,
    val thumbnail: String,
    val publishedAt: Long,
    val durationSeconds: Long,
    val id: String = "",
)

data class RssFeed(
    val title: String,
    val entries: List<RssEntry>,
)

/** 轻量 RSS 2.0 / Atom / Media RSS 解析器，用于匿名读取公开订阅源。 */
object RssParser {

    fun parse(xml: String): RssFeed {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))

        var feedTitle = ""
        var current: EntryBuilder? = null
        val entries = mutableListOf<RssEntry>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "item", "entry" -> current = EntryBuilder()

                    "title" -> {
                        val text = parser.nextTextOrEmpty()
                        val builder = current
                        if (builder != null) {
                            builder.title = text
                        } else {
                            feedTitle = text
                        }
                    }

                    "link" -> current?.let { builder ->
                        if (builder.link.isBlank()) {
                            val href = parser.getAttributeValue(null, "href")
                            builder.link = if (href.isNullOrBlank()) parser.nextTextOrEmpty() else href
                        }
                    }

                    "enclosure" -> current?.let { builder ->
                        if (builder.thumbnail.isBlank()) {
                            builder.thumbnail = parser.getAttributeValue(null, "url").orEmpty()
                        }
                    }

                    "thumbnail" -> current?.let { builder ->
                        if (builder.thumbnail.isBlank()) {
                            builder.thumbnail = parser.getAttributeValue(null, "url").orEmpty()
                        }
                    }

                    "content", "description", "summary" -> {
                        val text = parser.nextTextOrEmpty()
                        current?.let { builder ->
                            if (builder.thumbnail.isBlank()) {
                                builder.thumbnail = IMG_REGEX.find(text)
                                    ?.groupValues?.getOrNull(1)
                                    .orEmpty()
                            }
                        }
                    }

                    "pubDate", "published", "updated" -> {
                        val value = parser.nextTextOrEmpty()
                        current?.let { builder ->
                            if (builder.publishedAt == 0L) {
                                builder.publishedAt = RemoteText.parseDate(value)
                            }
                        }
                    }

                    "duration" -> {
                        val value = parser.nextTextOrEmpty()
                        current?.let { builder ->
                            if (builder.durationSeconds == 0L) {
                                builder.durationSeconds = RemoteText.parseDuration(value)
                            }
                        }
                    }

                    "videoId" -> {
                        val value = parser.nextTextOrEmpty()
                        current?.let { builder ->
                            if (builder.id.isBlank()) builder.id = value
                        }
                    }
                }

                XmlPullParser.END_TAG -> if (parser.name == "item" || parser.name == "entry") {
                    current?.let { builder ->
                        if (builder.link.isNotBlank() || builder.title.isNotBlank()) {
                            entries += RssEntry(
                                title = RemoteText.stripTags(builder.title),
                                link = builder.link,
                                thumbnail = RemoteText.httpsUrl(builder.thumbnail),
                                publishedAt = builder.publishedAt,
                                durationSeconds = builder.durationSeconds,
                                id = builder.id,
                            )
                        }
                    }
                    current = null
                }
            }
            event = parser.next()
        }

        return RssFeed(
            title = RemoteText.stripTags(feedTitle),
            entries = entries,
        )
    }

    private fun XmlPullParser.nextTextOrEmpty(): String =
        runCatching { nextText() }.getOrDefault("")

    private class EntryBuilder {
        var title: String = ""
        var link: String = ""
        var thumbnail: String = ""
        var publishedAt: Long = 0L
        var durationSeconds: Long = 0L
        var id: String = ""
    }

    private val IMG_REGEX = Regex("<img[^>]+src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
}
