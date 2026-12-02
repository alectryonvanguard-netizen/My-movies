package com.mymovie.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mymovie.app.AppContainer
import com.mymovie.app.appContainer
import com.mymovie.app.data.EventState
import com.mymovie.app.data.MediaType
import com.mymovie.app.data.SportLeague
import com.mymovie.app.notify.Notifier
import com.mymovie.app.data.NewsItem
import com.mymovie.app.widget.HeadlinesWidget
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Runs about every 30 minutes (Android may delay it to save battery) and sends:
 *  - important: watchlist movie releasing today/soon, followed match starting within 45 min, final score of followed matches
 *  - normal: popular movies releasing today, daily headline digest (opt-in)
 * This polls free data providers; it is not a real-time push service.
 */
class AlertsWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = ctx.appContainer
        val p = c.prefs
        if (!Notifier.enabled(ctx)) return Result.success()
        if (p.inQuietHours()) return Result.success()
        if (p.alertSports) runCatching { sports(c) }
        if ((p.alertMovies || p.alertStreaming) && p.due("movies_check", 3 * 3600_000L)) runCatching { movies(c) }
        if (p.alertNewsFlash || p.followTopics.isNotEmpty()) runCatching { newsFlash(c) }
        else if (p.due("news_warm", 20 * 60_000L)) runCatching { c.news.load("All") }
        if (p.alertNews && p.due("news_digest", 24 * 3600_000L)) runCatching { digest(c) }
        runCatching { HeadlinesWidget.refreshAll(ctx) }
        return Result.success()
    }

    private fun today(offset: Int = 0): String {
        val c = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, offset) }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
    }

    private suspend fun movies(c: AppContainer) {
        if (!c.prefs.hasKey) return
        val t = today()
        // Watchlist movies: release day and "this week"
        c.db.dao().watchlist().first().filter { it.type == "movie" }.take(20).forEach { w ->
            val d = runCatching { c.repo.details(MediaType.MOVIE, w.tmdbId) }.getOrNull() ?: return@forEach
            if (c.prefs.alertStreaming) {
                val seen = !c.prefs.markNotified("streamseed:${w.uid}") // false the first time: just record what is already available
                val newFree = ArrayList<String>(); val newSub = ArrayList<String>()
                d.providers?.free?.forEach { if (c.prefs.markNotified("stream:${w.uid}:free:$it")) newFree += it }
                d.providers?.subscription?.forEach { if (c.prefs.markNotified("stream:${w.uid}:sub:$it")) newSub += it }
                if (seen && (newFree.isNotEmpty() || newSub.isNotEmpty())) {
                    val text = listOfNotNull(
                        newFree.takeIf { it.isNotEmpty() }?.let { "Free with ads on " + it.joinToString() },
                        newSub.takeIf { it.isNotEmpty() }?.let { "Included with " + it.joinToString() }
                    ).joinToString(". ")
                    Notifier.send(ctx, w.uid + "stream" + text.hashCode(), Notifier.HIGH, "${w.title} is now streaming", text)
                }
            }
            val date = d.releaseDate
            when {
                c.prefs.alertMovies && date == t && c.prefs.markNotified("rel:${w.uid}:$date:today") ->
                    Notifier.send(ctx, w.uid + "today", Notifier.HIGH, "${w.title} is out today", "A title on your watchlist releases today. Check where to watch.")
                c.prefs.alertMovies && date > t && date <= today(3) && c.prefs.markNotified("rel:${w.uid}:$date:soon") ->
                    Notifier.send(ctx, w.uid + "soon", Notifier.HIGH, "${w.title} is coming soon", "Releases on $date.")
            }
        }
        // New popular releases today
        if (!c.prefs.alertMovies) return
        val fresh = c.repo.discover(MediaType.MOVIE, 1, mapOf("sort_by" to "popularity.desc", "primary_release_date.gte" to t, "primary_release_date.lte" to t)).items.take(3)
        if (fresh.isNotEmpty() && c.prefs.markNotified("new:$t"))
            Notifier.send(ctx, "new$t", Notifier.NORMAL, "New releases today", fresh.joinToString(" • ") { it.title })
    }

    private suspend fun sports(c: AppContainer) {
        val now = System.currentTimeMillis()
        val time = SimpleDateFormat("HH:mm", Locale.getDefault())
        c.prefs.followedLeagues.take(6).forEach { raw ->
            val parts = raw.split("|")
            if (parts.size < 4) return@forEach
            val l = SportLeague(parts[1], parts[3], parts[2], parts[0])
            runCatching {
                c.sports.fixtures(l).filter { (it.startMillis ?: 0L) in now..(now + 45 * 60_000L) }.forEach { e ->
                    if (c.prefs.markNotified("ko:${e.key}"))
                        Notifier.send(ctx, "ko${e.key}", Notifier.HIGH, "Starting soon · ${l.name}", "${e.title} at ${time.format(Date(e.startMillis!!))}")
                }
            }
            runCatching {
                c.sports.results(l).filter { it.state == EventState.FINISHED && it.homeScore != null && it.awayScore != null && (it.startMillis ?: 0L) > now - 6 * 3600_000L }.forEach { e ->
                    if (c.prefs.markNotified("ft:${e.key}"))
                        Notifier.send(ctx, "ft${e.key}", Notifier.HIGH, "Full time · ${l.name}", "${e.home} ${e.homeScore} - ${e.awayScore} ${e.away}")
                }
            }
        }
    }

    /** Fresh headlines: followed topics are important alerts; other headlines follow your category choices. */
    private suspend fun newsFlash(c: AppContainer) {
        val first = c.prefs.markNotified("news_seeded")
        val cutoff = System.currentTimeMillis() - 3 * 3600_000L
        val topics = c.prefs.followTopics
        val cats = c.prefs.flashCats
        val flashOn = c.prefs.alertNewsFlash
        val sportCats = setOf("Football", "Cricket", "Tennis", "Golf", "Rugby", "Formula 1")
        fun wanted(n: NewsItem) = n.category in cats || (n.category in sportCats && "Sports" in cats)
        var sent = 0
        c.news.load("All").filter { (it.published ?: 0L) > cutoff }.sortedByDescending { it.published }.forEach { n ->
            val topic = topics.firstOrNull { n.title.contains(it, ignoreCase = true) }
            if ((topic != null || (flashOn && wanted(n))) && c.prefs.markNotified("n:${n.link}") && !first && sent < 4) {
                if (topic != null) Notifier.send(ctx, "n" + n.link, Notifier.HIGH, "Following: $topic", "${n.source}: ${n.title}")
                else Notifier.send(ctx, "n" + n.link, Notifier.NORMAL, n.source, n.title)
                sent++
            }
        }
    }

    private suspend fun digest(c: AppContainer) {
        val m = c.news.load("Movies").firstOrNull()
        val s = c.news.load("Sports").firstOrNull()
        val lines = listOfNotNull(m?.let { "Movies: ${it.title}" }, s?.let { "Sports: ${it.title}" })
        if (lines.isNotEmpty()) Notifier.send(ctx, "digest" + today(), Notifier.NORMAL, "Today's headlines", lines.joinToString("\n"))
    }
}
