package com.mymovie.app.data

import android.text.Html
import android.util.Xml
import com.mymovie.app.data.remote.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

@Serializable
data class NewsItem(val title: String, val link: String, val source: String, val category: String, val published: Long?, val image: String?)
data class Feed(val source: String, val url: String, val category: String)

/**
 * Headlines from publishers' public RSS feeds and subreddits. Fast by design: every feed is fetched in parallel with a
 * 7-second limit, results appear as each feed finishes, and everything is cached on disk so the screen opens instantly.
 * Only the headline, picture and link are kept; articles open on the publisher's page.
 */
class NewsRepository(client: OkHttpClient, private val prefs: Prefs, private val cacheFile: File) {
    private val fast = client.newBuilder().callTimeout(7, TimeUnit.SECONDS).build()
    private val store = LinkedHashMap<String, NewsItem>()
    private val lock = Any()
    private var loaded = false

    private val baseFeeds = listOf(
        Feed("Variety", "https://variety.com/feed/", "Movies"),
        Feed("Deadline", "https://deadline.com/feed/", "Movies"),
        Feed("The Hollywood Reporter", "https://www.hollywoodreporter.com/feed/", "Movies"),
        Feed("BBC Sport", "https://feeds.bbci.co.uk/sport/rss.xml", "Sports"),
        Feed("BBC Football", "https://feeds.bbci.co.uk/sport/football/rss.xml", "Football"),
        Feed("BBC Cricket", "https://feeds.bbci.co.uk/sport/cricket/rss.xml", "Cricket"),
        Feed("BBC Tennis", "https://feeds.bbci.co.uk/sport/tennis/rss.xml", "Tennis"),
        Feed("BBC Golf", "https://feeds.bbci.co.uk/sport/golf/rss.xml", "Golf"),
        Feed("BBC Rugby Union", "https://feeds.bbci.co.uk/sport/rugby-union/rss.xml", "Rugby"),
        Feed("BBC Formula 1", "https://feeds.bbci.co.uk/sport/formula1/rss.xml", "Formula 1")
    )
    val feeds: List<Feed> get() = baseFeeds + prefs.subreddits.map { Feed("r/$it", "https://www.reddit.com/r/$it/.rss?limit=20", "Reddit") }
    private val sportsCats = setOf("Sports", "Football", "Cricket", "Tennis", "Golf", "Rugby", "Formula 1")
    val categories = listOf("All", "Following", "Movies", "Sports", "Football", "Cricket", "Tennis", "Golf", "Rugby", "Formula 1", "Reddit", "Telegram")

    private fun feedMatches(category: String, feedCategory: String) =
        when (category) { "All", "Following" -> true; "Sports" -> feedCategory in sportsCats; else -> feedCategory == category }

    private fun itemMatches(category: String, item: NewsItem) = when (category) {
        "All" -> true
        "Sports" -> item.category in sportsCats
        "Following" -> prefs.followTopics.any { item.title.contains(it, ignoreCase = true) }
        else -> item.category == category
    }

    private fun loadDisk() {
        if (loaded) return
        loaded = true
        runCatching {
            Network.json.decodeFromString(ListSerializer(NewsItem.serializer()), cacheFile.readText()).forEach { store[it.link] = it }
        }
    }

    /** Instant: whatever was fetched last time. */
    fun cached(category: String): List<NewsItem> = synchronized(lock) {
        loadDisk()
        store.values.filter { itemMatches(category, it) }.sortedByDescending { it.published ?: 0L }.take(120)
    }

    /** Emits the growing list each time a feed answers, newest first. */
    fun refresh(category: String): Flow<List<NewsItem>> = channelFlow {
        val chosen = feeds.filter { feedMatches(category, it.category) }
        chosen.map { f ->
            launch(Dispatchers.IO) {
                val got = runCatching { fetch(f) }.getOrDefault(emptyList())
                if (got.isNotEmpty()) {
                    synchronized(lock) { loadDisk(); got.forEach { store[it.link] = it } }
                    send(cached(category))
                }
            }
        }.joinAll()
        withContext(Dispatchers.IO + NonCancellable) {
            synchronized(lock) {
                val cutoff = System.currentTimeMillis() - 3 * 86_400_000L
                store.values.removeAll { (it.published ?: Long.MAX_VALUE) < cutoff }
                while (store.size > 500) store.remove(store.keys.first())
                runCatching { cacheFile.writeText(Network.json.encodeToString(ListSerializer(NewsItem.serializer()), store.values.toList())) }
            }
        }
    }

    suspend fun load(category: String): List<NewsItem> {
        var last = cached(category)
        refresh(category).collect { last = it }
        return last.take(80)
    }

    private fun fetch(feed: Feed): List<NewsItem> {
        val req = Request.Builder().url(feed.url).header("User-Agent", "android:com.mymovie.app:1.0 (personal news reader)").build()
        fast.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return emptyList()
            return parse(r.body?.byteStream() ?: return emptyList(), feed)
        }
    }

    private val dateFormats = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss'Z'"
    )

    private fun parseDate(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        for (f in dateFormats) runCatching { SimpleDateFormat(f, Locale.US).parse(s.trim())?.time }.getOrNull()?.let { return it }
        return null
    }

    private fun https(u: String?) = u?.replaceFirst("http://", "https://")

    private fun parse(input: InputStream, feed: Feed): List<NewsItem> {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null)
        val out = ArrayList<NewsItem>()
        var inItem = false
        var title: String? = null; var link: String? = null; var date: String? = null; var img: String? = null
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "item", "entry" -> { inItem = true; title = null; link = null; date = null; img = null }
                    "title" -> if (inItem) title = p.nextText()
                    "link" -> if (inItem) { val href = p.getAttributeValue(null, "href"); link = p.nextText().trim().ifBlank { href } }
                    "pubDate", "published", "updated", "dc:date" -> if (inItem && date == null) date = p.nextText()
                    "media:thumbnail", "media:content", "enclosure" -> if (inItem && img == null) {
                        val u = p.getAttributeValue(null, "url")
                        val type = p.getAttributeValue(null, "type").orEmpty()
                        val looksImage = p.name == "media:thumbnail" || type.startsWith("image") || Regex("\\.(jpe?g|png|webp)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(u.orEmpty())
                        if (u != null && looksImage) img = u
                    }
                }
                XmlPullParser.END_TAG -> if ((p.name == "item" || p.name == "entry") && inItem) {
                    inItem = false
                    val t = title; val l = https(link)
                    if (!t.isNullOrBlank() && !l.isNullOrBlank())
                        out += NewsItem(Html.fromHtml(t, Html.FROM_HTML_MODE_LEGACY).toString().trim(), l, feed.source, feed.category, parseDate(date), https(img))
                }
            }
            ev = p.next()
        }
        return out
    }
}
