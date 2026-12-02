package com.mymovie.app.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.mymovie.app.AppContainer
import com.mymovie.app.data.NewsItem
import com.mymovie.app.ui.*
import com.mymovie.app.ui.theme.*
import com.mymovie.app.web.WebActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class NewsViewModel(private val c: AppContainer) : ViewModel() {
    var category by mutableStateOf("All"); private set
    /** Starts with last time's headlines, so the screen is never empty on open. */
    val items = MutableStateFlow(c.news.cached("All"))
    val refreshing = MutableStateFlow(false)
    var failed by mutableStateOf(false); private set
    var updatedAt by mutableLongStateOf(0L); private set
    val categories get() = c.news.categories
    fun channels() = c.prefs.telegramChannels
    private var job: Job? = null

    init { refresh() }

    fun select(cat: String) { category = cat; items.value = c.news.cached(cat); refresh() }

    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            refreshing.value = true
            var got = false
            try { c.news.refresh(category).collect { items.value = it; got = true } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { }
            failed = !got && items.value.isEmpty()
            updatedAt = System.currentTimeMillis()
            refreshing.value = false
        }
    }
}

@Composable
fun NewsScreen() {
    val vm = appViewModel { NewsViewModel(it) }
    val items by vm.items.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { while (true) { delay(60_000); vm.refresh() } } // keeps itself fresh while open

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("News & Updates", style = MaterialTheme.typography.headlineMedium)
                if (vm.updatedAt > 0) Text(
                    if (refreshing) "Updating…" else "Updated " + DateUtils.getRelativeTimeSpanString(vm.updatedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
                    style = MaterialTheme.typography.labelSmall, color = TextDim
                )
            }
            IconButton(onClick = { vm.refresh() }) { Icon(Icons.Filled.Refresh, "Refresh") }
        }
        if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Violet)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.categories) { c -> FilterChip(vm.category == c, { vm.select(c) }, { Text(c) }) }
        }
        if (vm.category == "Telegram") TelegramChannels(vm.channels())
        else if (items.isEmpty()) Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(if (refreshing) "Fetching headlines…" else "No headlines could be loaded. Check your connection and refresh.", color = TextDim)
        } else LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { it.link }) { n ->
                val fresh = (n.published ?: 0L) > System.currentTimeMillis() - 2 * 3600_000L
                Surface(shape = RoundedCornerShape(16.dp), color = CardColor, modifier = Modifier.fillMaxWidth().clickable { WebActivity.open(ctx, n.link, n.source) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (n.image != null) AsyncImage(n.image, null, Modifier.width(104.dp).height(70.dp).clip(RoundedCornerShape(10.dp)).background(Charcoal), contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f).padding(start = if (n.image != null) 12.dp else 0.dp)) {
                            Text(n.title, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (fresh) Text("NEW", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(end = 6.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFDC2626)).padding(horizontal = 5.dp, vertical = 1.dp))
                                Text(
                                    listOfNotNull(n.source, n.published?.let { DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString() }).joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall, color = VioletSoft
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelegramChannels(channels: List<String>) {
    val ctx = LocalContext.current
    if (channels.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text("Add public Telegram channels in Settings → Reddit & Telegram. They open inside the app.", color = TextDim)
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Public channels open as web pages inside the app. Private channels and logins aren't supported.", style = MaterialTheme.typography.bodySmall, color = TextDim) }
        items(channels, key = { it }) { name ->
            Surface(shape = RoundedCornerShape(16.dp), color = CardColor, modifier = Modifier.fillMaxWidth().clickable { WebActivity.open(ctx, "https://t.me/s/$name", "Telegram · $name") }) {
                Column(Modifier.padding(16.dp)) {
                    Text("@$name", style = MaterialTheme.typography.titleMedium)
                    Text("Open latest posts", style = MaterialTheme.typography.labelSmall, color = VioletSoft)
                }
            }
        }
    }
}
