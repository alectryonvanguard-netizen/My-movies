@file:OptIn(ExperimentalFoundationApi::class)

package com.mymovie.app.ui.screens

import android.text.format.DateUtils
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.launch as launchCo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.mymovie.app.ai.Briefing
import com.mymovie.app.data.local.SavedArticleEntity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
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
    val saved = c.db.dao().savedArticles().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val briefing = MutableStateFlow<UiState<String>?>(null)
    val hasGroq get() = c.prefs.groqKey.isNotBlank()

    fun toggleSave(n: NewsItem, isSaved: Boolean) {
        viewModelScope.launch {
            if (isSaved) c.db.dao().deleteSaved(n.link)
            else c.db.dao().upsertSaved(SavedArticleEntity(n.link, n.title, n.source, n.category, n.image, n.published, System.currentTimeMillis()))
        }
    }

    fun brief() {
        briefing.value = UiState.Loading
        viewModelScope.launch {
            val heads = items.value.take(15).map { "${it.source}: ${it.title}" }
            briefing.value = if (heads.isEmpty()) UiState.Error("No headlines to summarise yet.")
            else Briefing.create(c.httpClient, c.prefs.groqKey, heads).fold(
                { s -> UiState.Success(s) as UiState<String> },
                { e -> UiState.Error(e.message ?: "Could not create the briefing.") }
            )
        }
    }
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

// Fresh, non-purple palette: teal-to-blue accent on true black.
private val Teal = Color(0xFF22D3EE)
private val Blue = Color(0xFF3B82F6)
private val AccentBrush = Brush.horizontalGradient(listOf(Teal, Blue))
private val CardBg = Color(0xFF12151C)
private val Stroke = Color(0xFF232833)

private fun styleFor(category: String): Pair<ImageVector, List<Color>> = when (category) {
    "Movies" -> Icons.Filled.Movie to listOf(Color(0xFFB45309), Color(0xFF7F1D1D))
    "Football" -> Icons.Filled.SportsSoccer to listOf(Color(0xFF047857), Color(0xFF064E3B))
    "Cricket" -> Icons.Filled.SportsCricket to listOf(Color(0xFF0E7490), Color(0xFF164E63))
    "Tennis" -> Icons.Filled.SportsTennis to listOf(Color(0xFF65A30D), Color(0xFF365314))
    "Golf" -> Icons.Filled.SportsGolf to listOf(Color(0xFF15803D), Color(0xFF14532D))
    "Rugby" -> Icons.Filled.SportsRugby to listOf(Color(0xFF9A3412), Color(0xFF431407))
    "Formula 1" -> Icons.Filled.SportsMotorsports to listOf(Color(0xFFB91C1C), Color(0xFF450A0A))
    "Reddit" -> Icons.Filled.Forum to listOf(Color(0xFFEA580C), Color(0xFF7C2D12))
    "Sports" -> Icons.Filled.EmojiEvents to listOf(Color(0xFF0369A1), Color(0xFF0C4A6E))
    "Following" -> Icons.Filled.Favorite to listOf(Color(0xFFBE123C), Color(0xFF4C0519))
    "Telegram" -> Icons.Filled.Send to listOf(Color(0xFF0284C7), Color(0xFF075985))
    else -> Icons.Filled.GridView to listOf(Color(0xFF334155), Color(0xFF0F172A))
}

private fun ago(ms: Long) = DateUtils.getRelativeTimeSpanString(ms, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

@Composable
fun NewsScreen(showMenu: Boolean, onMenu: () -> Unit, onSearch: (String) -> Unit) {
    val vm = appViewModel { NewsViewModel(it) }
    val items by vm.items.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { while (true) { delay(60_000); vm.refresh() } } // stays fresh while open

    // Voice search: speak, then the normal Search screen opens with the result.
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) onSearch(text)
    }
    fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say what to search for")
        try { voice.launch(i) } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "Voice search isn't available on this device", Toast.LENGTH_SHORT).show()
        }
    }

    val stories = remember(items, vm.category) { items.filter { it.image != null }.take(5) }
    val rest = remember(items, stories) { items.filter { it !in stories } }
    val savedList by vm.saved.collectAsStateWithLifecycle()
    val savedLinks = remember(savedList) { savedList.map { it.link }.toSet() }
    var showBrief by remember { mutableStateOf(false) }
    var noKey by remember { mutableStateOf(false) }
    val showTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // Header
            Row(Modifier.fillMaxWidth().padding(start = if (showMenu) 4.dp else 16.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (showMenu) IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, "Menu") }
                Column(Modifier.weight(1f).padding(start = if (showMenu) 4.dp else 0.dp)) {
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = Color.White)) { append("News & ") }
                            withStyle(SpanStyle(brush = AccentBrush)) { append("Updates") }
                        },
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        if (refreshing) "Updating…" else if (vm.updatedAt > 0) "Stay informed · updated " + ago(vm.updatedAt) else "Stay informed. Always.",
                        style = MaterialTheme.typography.labelSmall, color = TextDim
                    )
                }
                Box(Modifier.size(46.dp).clip(CircleShape).border(1.5.dp, Teal.copy(alpha = 0.7f), CircleShape)
                    .clickable { if (vm.hasGroq) { showBrief = true; vm.brief() } else noKey = true }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.AutoAwesome, "AI briefing", tint = Teal)
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(46.dp).clip(CircleShape).border(1.5.dp, Teal.copy(alpha = 0.7f), CircleShape).clickable { vm.refresh() }, contentAlignment = Alignment.Center) {
                    if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Teal)
                    else Icon(Icons.Filled.Refresh, "Refresh", tint = Teal)
                }
            }
            // Search (opens the normal Search screen) + microphone
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(26.dp)).background(CardBg).border(1.dp, Stroke, RoundedCornerShape(26.dp))
                        .clickable { onSearch("") }.padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Search, null, tint = TextDim)
                    Spacer(Modifier.width(12.dp))
                    Text("Search movies, TV, sports…", color = TextDim, maxLines = 1)
                }
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(52.dp).clip(CircleShape).background(AccentBrush).clickable { startVoice() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Mic, "Voice search", tint = Color.Black)
                }
            }
            if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = Teal, trackColor = Color.Transparent)
            // Categories
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(vm.categories) { c -> NewsChip(c, vm.category == c) { vm.select(c) } }
            }
            Spacer(Modifier.height(6.dp))

            if (vm.category == "Telegram") TelegramChannels(vm.channels())
            else if (items.isEmpty()) Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(if (refreshing) "Fetching headlines…" else "No headlines could be loaded. Check your connection and refresh.", color = TextDim)
            } else LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (stories.isNotEmpty()) item(key = "hero") { TopStories(stories) { WebActivity.open(ctx, it.link, it.source) } }
                items(rest, key = { it.link }) { n ->
                    NewsCard(n, n.link in savedLinks, { vm.toggleSave(n, n.link in savedLinks) }) { WebActivity.open(ctx, n.link, n.source) }
                }
            }
        }
        if (noKey) AlertDialog(
            onDismissRequest = { noKey = false }, title = { Text("AI briefing") },
            text = { Text("Add a free Groq API key in Settings → AI briefing to get a short summary of today's headlines.") },
            confirmButton = { TextButton({ noKey = false }) { Text("OK") } }
        )
        if (showBrief) {
            val b by vm.briefing.collectAsStateWithLifecycle()
            AlertDialog(
                onDismissRequest = { showBrief = false }, title = { Text("Today's briefing") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        when (val x = b) {
                            null, UiState.Loading -> CircularProgressIndicator(color = Teal)
                            is UiState.Error -> Text(x.message)
                            is UiState.Success -> Text(x.data)
                        }
                        Text("Written by AI from headlines only, so it can be wrong. Open the stories for details.", style = MaterialTheme.typography.labelSmall, color = TextDim)
                    }
                },
                confirmButton = { TextButton({ showBrief = false }) { Text("Close") } }
            )
        }
        if (showTop) Box(
            Modifier.align(Alignment.BottomEnd).padding(20.dp).size(48.dp).clip(CircleShape).background(AccentBrush)
                .clickable { scope.launchCo { listState.animateScrollToItem(0) } },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Filled.ArrowUpward, "Back to top", tint = Color.Black) }
    }
}

@Composable
private fun NewsChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val (icon, _) = styleFor(label)
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.height(44.dp).clip(shape)
            .then(if (selected) Modifier.background(AccentBrush) else Modifier.background(CardBg).border(1.dp, Stroke, shape))
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (selected) Color.Black else Color(0xFFE5E7EB), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (selected) Color.Black else Color(0xFFE5E7EB), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
private fun TopStories(stories: List<NewsItem>, onOpen: (NewsItem) -> Unit) {
    val pager = rememberPagerState { stories.size }
    LaunchedEffect(pager.settledPage, stories.size) {
        if (stories.size > 1) { delay(6000); pager.animateScrollToPage((pager.currentPage + 1) % stories.size) }
    }
    val shape = RoundedCornerShape(26.dp)
    Box(Modifier.fillMaxWidth().height(240.dp).clip(shape).border(1.dp, Stroke, shape)) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
            val s = stories[i]
            Box(Modifier.fillMaxSize().clickable { onOpen(s) }) {
                AsyncImage(s.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x22000000), Color(0xDD000000)))))
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xAA000000), Color.Transparent))))
                Column(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.clip(RoundedCornerShape(10.dp)).background(AccentBrush).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Star, null, tint = Color.Black, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Top story", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(s.title, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text(listOfNotNull(s.source, s.published?.let { ago(it) }).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = Color(0xFFD1D5DB))
                    Row(Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x33FFFFFF)).border(1.dp, Teal.copy(alpha = 0.8f), RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Read more", color = Teal, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Filled.ArrowForward, null, tint = Teal, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        if (stories.size > 1) Row(Modifier.align(Alignment.BottomEnd).padding(18.dp)) {
            repeat(stories.size) { i ->
                Box(Modifier.padding(3.dp).size(if (pager.currentPage == i) 9.dp else 6.dp).clip(CircleShape).background(if (pager.currentPage == i) Teal else Color(0x66FFFFFF)))
            }
        }
    }
}

@Composable
private fun NewsCard(n: NewsItem, saved: Boolean, onSave: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val (icon, colors) = styleFor(n.category)
    val fresh = (n.published ?: 0L) > System.currentTimeMillis() - 2 * 3600_000L
    Row(
        Modifier.fillMaxWidth().clip(shape).background(CardBg).border(1.dp, Stroke, shape).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val thumb = Modifier.width(112.dp).height(92.dp).clip(RoundedCornerShape(16.dp))
        if (n.image != null) AsyncImage(n.image, null, thumb.background(Charcoal), contentScale = ContentScale.Crop)
        else Box(thumb.background(Brush.linearGradient(colors)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color(0x99FFFFFF), modifier = Modifier.size(34.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(n.title, maxLines = 3, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (fresh) {
                    Text("NEW", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFDC2626)).padding(horizontal = 6.dp, vertical = 2.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Icon(icon, null, tint = Teal, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(n.source, color = Teal, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                n.published?.let { Text("  •  " + ago(it), color = TextDim, fontSize = 12.sp, maxLines = 1) }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0x1FFFFFFF)).clickable(onClick = onSave), contentAlignment = Alignment.Center) {
                Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, if (saved) "Remove from saved" else "Save for later",
                    tint = if (saved) Teal else Color(0xFFE5E7EB), modifier = Modifier.size(18.dp))
            }
            Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0x1FFFFFFF)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.ChevronRight, null, tint = Color(0xFFE5E7EB), modifier = Modifier.size(20.dp))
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
