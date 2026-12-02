package com.mymovie.app.ui.screens

import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.mymovie.app.AppContainer
import com.mymovie.app.data.MediaItem
import com.mymovie.app.ui.*
import com.mymovie.app.ui.components.CenteredLoading
import com.mymovie.app.ui.components.ErrorView
import com.mymovie.app.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class CalendarViewModel(private val c: AppContainer) : ViewModel() {
    val state = MutableStateFlow<UiState<List<MediaItem>>>(UiState.Loading)
    init { load() }
    fun load() { state.value = UiState.Loading; viewModelScope.launch { state.value = runUi { c.repo.upcomingMovies() } } }
}

private fun parseDay(d: String): Long? = runCatching {
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(d)?.time
}.getOrNull()

private fun prettyDay(d: String): String = runCatching {
    SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(d)!!)
}.getOrDefault(d)

@Composable
fun CalendarScreen(onItem: (MediaItem) -> Unit) {
    val vm = appViewModel { CalendarViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        Text("Release calendar", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
        Text("The most popular movies coming in the next 4 months.", style = MaterialTheme.typography.bodySmall, color = TextDim, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        when (val s = state) {
            UiState.Loading -> CenteredLoading()
            is UiState.Error -> ErrorView(s, { vm.load() }, {})
            is UiState.Success -> {
                val groups = s.data.groupBy { it.releaseDate }.toSortedMap()
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    groups.forEach { (day, movies) ->
                        item(key = "h$day") { Text(prettyDay(day), style = MaterialTheme.typography.titleMedium, color = VioletSoft, modifier = Modifier.padding(top = 8.dp)) }
                        items(movies, key = { it.key }) { m ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardColor).clickable { onItem(m) }.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(m.posterUrl, m.title, Modifier.width(52.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(Charcoal), contentScale = ContentScale.Crop)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(m.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                                    if (m.overview.isNotBlank()) Text(m.overview, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = TextDim)
                                }
                                IconButton(onClick = {
                                    val t = parseDay(m.releaseDate) ?: return@IconButton
                                    val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                                        .putExtra(CalendarContract.Events.TITLE, "${m.title} (release)")
                                        .putExtra(CalendarContract.Events.ALL_DAY, true)
                                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, t)
                                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, t)
                                    runCatching { ctx.startActivity(i) }
                                }) { Icon(Icons.Filled.EventAvailable, "Add to my calendar", tint = VioletSoft) }
                            }
                        }
                    }
                }
            }
        }
    }
}
