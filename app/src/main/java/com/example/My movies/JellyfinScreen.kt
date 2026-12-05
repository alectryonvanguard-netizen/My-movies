package com.mymovie.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mymovie.app.data.JellyfinClient
import com.mymovie.app.data.JellyfinItem
import com.mymovie.app.data.JellyfinPrefs
import com.mymovie.app.player.PlayerLauncher
import kotlinx.coroutines.launch

@Composable
fun JellyfinScreen() {
    val context = LocalContext.current
    val prefs = remember { JellyfinPrefs(context) }
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf(prefs.serverUrl) }
    var token by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(if (prefs.configured) "Jellyfin server is configured." else "Connect your own Jellyfin server to search and play your library.") }
    var busy by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<JellyfinItem>>(emptyList()) }
    var connected by remember { mutableStateOf(prefs.configured) }

    fun api() = JellyfinClient.create(server)
    fun doSearch(term: String) {
        if (!connected) { status = "Save and connect to your Jellyfin server first."; return }
        busy = true
        scope.launch {
            runCatching { api().searchItems(prefs.apiKey, term.trim()).items }
                .onSuccess { results = it; status = if (it.isEmpty()) "No matching movies or episodes in your Jellyfin library." else "${it.size} result(s) in your library." }
                .onFailure { status = "Search failed: ${it.message ?: "Check server address, API key, and connection."}" }
            busy = false
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("My Jellyfin library", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(6.dp))
            Text("Search movies and episodes on your personal Jellyfin server, then play compatible streams in this app.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(server, { server = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Jellyfin HTTPS server URL") }, placeholder = { Text("https://media.example.com") })
            OutlinedTextField(token, { token = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(if (prefs.configured) "Jellyfin API key (leave blank to keep saved key)" else "Jellyfin API key") }, visualTransformation = PasswordVisualTransformation())
            Text("Create an API key in the Jellyfin Dashboard → API Keys. Use an HTTPS server address with a trusted certificate.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy && server.isNotBlank() && (token.isNotBlank() || prefs.configured), onClick = {
                    busy = true
                    scope.launch {
                        runCatching {
                            val cleanUrl = server.trim().trimEnd('/')
                            val key = token.ifBlank { prefs.apiKey }
                            JellyfinClient.create(cleanUrl).currentUser(key)
                            prefs.save(cleanUrl, key)
                            server = cleanUrl; token = ""; connected = true
                        }.onSuccess { status = "Connected to Jellyfin. Search your library below." }
                            .onFailure { status = "Connection failed: ${it.message ?: "Check HTTPS URL and API key."}"; connected = false }
                        busy = false
                    }
                }) { Text(if (busy) "Connecting…" else "Save & connect") }
                if (prefs.configured) OutlinedButton(onClick = { prefs.clear(); server = ""; token = ""; connected = false; results = emptyList(); status = "Jellyfin settings removed from this device." }) { Text("Disconnect") }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search your Jellyfin movies") }, trailingIcon = {
                TextButton(enabled = !busy && query.isNotBlank(), onClick = { doSearch(query) }) { Text("Search") }
            })
            Text(status, style = MaterialTheme.typography.bodySmall)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        items(results, key = { it.id }) { item ->
            JellyfinResult(item) {
                val url = "${prefs.serverUrl.trimEnd('/')}/Videos/${item.id}/stream?Static=true"
                PlayerLauncher.play(
                    context = context, url = url, title = item.displayTitle,
                    uid = "jellyfin:${item.id}", mediaKey = "jellyfin:${item.id}",
                    subtitle = "Jellyfin personal library", headers = mapOf("X-Emby-Token" to prefs.apiKey)
                )
            }
        }
    }
}

@Composable
private fun JellyfinResult(item: JellyfinItem, onPlay: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.displayTitle, style = MaterialTheme.typography.titleMedium)
                Text(listOfNotNull(item.productionYear?.toString(), item.type.takeIf { it.isNotBlank() }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                item.overview?.takeIf { it.isNotBlank() }?.let { Text(it, maxLines = 2, style = MaterialTheme.typography.bodySmall) }
            }
            IconButton(onClick = onPlay) { Icon(Icons.Filled.PlayArrow, contentDescription = "Play in app") }
        }
    }
}
