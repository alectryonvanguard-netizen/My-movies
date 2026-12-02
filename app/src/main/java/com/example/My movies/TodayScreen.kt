package com.mymovie.app.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mymovie.app.AppContainer
import com.mymovie.app.data.*
import com.mymovie.app.ui.*
import com.mymovie.app.ui.components.MediaRow
import com.mymovie.app.ui.components.SectionHeader
import com.mymovie.app.ui.theme.*
import com.mymovie.app.web.WebActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TodayViewModel(private val c: AppContainer) : ViewModel() {
    val headlines = MutableStateFlow(c.news.cached("All").take(4))
    val events = MutableStateFlow<List<SportEvent>>(emptyList())
    val releases = MutableStateFlow<UiState<List<MediaItem>>>(UiState.Loading)
    val watchlist = c.db.dao().watchlist().map { l -> l.map { it.toItem() } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val followsAny get() = c.prefs.followedLeagues.isNotEmpty()

    init { load() }

    fun load() {
        viewModelScope.launch {
            launch { runCatching { c.news.load("All") }.onSuccess { headlines.value = it.take(4) } }
            launch { events.value = runCatching { upcoming() }.getOrDefault(emptyList()) }
            launch {
                val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                releases.value = runUi {
                    c.repo.discover(MediaType.MOVIE, 1, mapOf("sort_by" to "popularity.desc", "primary_release_date.gte" to today, "primary_release_date.lte" to today)).items.take(10)
                }
            }
        }
    }

    private suspend fun upcoming(): List<SportEvent> {
        val now = System.currentTimeMillis()
        return c.prefs.followedLeagues.take(4).mapNotNull { raw ->
            raw.split("|").takeIf { it.size >= 4 }?.let { SportLeague(it[1], it[3], it[2], it[0]) }
        }.flatMap { l -> runCatching { c.sports.fixtures(l) }.getOrDefault(emptyList()) }
            .filter { (it.startMillis ?: 0L) > now - 2 * 3600_000L }.sortedBy { it.startMillis }.take(4)
    }
}

@Composable
fun TodayScreen(onItem: (MediaItem) -> Unit, onNews: () -> Unit, onSports: () -> Unit) {
    val vm = appViewModel { TodayViewModel(it) }
    val heads by vm.headlines.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val releases by vm.releases.collectAsStateWithLifecycle()
    val watch by vm.watchlist.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    LazyColumn(contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("Today", style = MaterialTheme.typography.headlineLarge)
                Text(SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date()), color = TextDim)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader("Top headlines", onSeeAll = onNews)
                if (heads.isEmpty()) Text("Loading headlines…", color = TextDim, modifier = Modifier.padding(horizontal = 16.dp))
                heads.forEach { n ->
                    Surface(shape = RoundedCornerShape(16.dp), color = CardColor, modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().clickable { WebActivity.open(ctx, n.link, n.source) }) {
                        Column(Modifier.padding(14.dp)) {
                            Text(n.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                            Text(
                                listOfNotNull(n.source, n.published?.let { DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString() }).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall, color = VioletSoft
                            )
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader("Your next matches", onSeeAll = onSports)
                if (events.isEmpty()) Text(
                    if (vm.followsAny) "No upcoming matches found for your followed competitions." else "Tap the star in Live Sports to follow a competition and see its next matches here.",
                    color = TextDim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)
                )
                events.forEach { e -> Box(Modifier.padding(horizontal = 16.dp)) { EventRow(e) { onSports() } } }
            }
        }
        (releases as? UiState.Success)?.data?.takeIf { it.isNotEmpty() }?.let { r -> item { MediaRow("Releasing today", r, onItem) } }
        if (watch.isNotEmpty()) item { MediaRow("Your watchlist", watch, onItem) }
    }
}
