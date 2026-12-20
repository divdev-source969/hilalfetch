package app.hilal.fetch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val White70 = Color.White.copy(alpha = 0.7f)

@Composable
fun DownloadsScreen() {
    val ctx = LocalContext.current
    val downloads by DownloadEngine.items.collectAsState()
    val running by FetchService.running.collectAsState()
    var url by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 24.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Downloads", style = MaterialTheme.typography.headlineMedium, color = Color.White)
        }
        item {
            Column(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Link") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        DownloadEngine.add(ctx, url.trim())
                        message = "Started"
                        url = ""
                    },
                    enabled = url.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Download") }
                if (message.isNotBlank()) Text(message, color = White70, fontSize = 12.sp)
            }
        }
        if (downloads.isEmpty()) {
            item { Text("No downloads yet.", color = White70, modifier = Modifier.padding(horizontal = 4.dp)) }
        }
        if (!running) {
            item {
                Text(
                    "The server is off, so Firefox cannot send downloads. Start it in Settings.",
                    color = White70,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        items(downloads, key = { it.id }) { item -> DownloadCard(item) }
    }
}

@Composable
private fun DownloadCard(item: Item) {
    val progress = if (item.total > 0) item.done.toFloat() / item.total else 0f
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(item.name, color = Color.White, style = MaterialTheme.typography.titleMedium)
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        Text(
            "${item.state.name.lowercase()} · ${formatBytes(item.done)} / ${formatBytes(item.total)}",
            color = White70,
            fontSize = 12.sp,
        )
        if (item.error.isNotBlank()) Text(item.error, color = Color(0xFFFF8A8A), fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (item.state) {
                State.RUNNING -> OutlinedButton(onClick = { DownloadEngine.pause(item.id) }) { Text("Pause") }
                State.PAUSED, State.FAILED, State.CANCELED ->
                    OutlinedButton(onClick = { DownloadEngine.resume(item.id) }) { Text("Resume") }
                State.DONE -> {}
            }
            TextButton(onClick = { DownloadEngine.remove(item.id) }) { Text("Remove") }
        }
    }
}

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val running by FetchService.running.collectAsState()
    var secret by remember { mutableStateOf(Prefs.secret(ctx)) }
    var message by remember { mutableStateOf("") }
    val address = remember { "http://${Prefs.lanAddress()}:$SERVER_PORT" }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 24.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, color = Color.White)
        }
        item {
            Column(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Server: ${if (running) "running" else "stopped"}", color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { FetchService.start(ctx); message = "Starting…" }) { Text("Start") }
                    OutlinedButton(onClick = { FetchService.stop(ctx); message = "Stopped" }) { Text("Stop") }
                }
                if (message.isNotBlank()) Text(message, color = White70, fontSize = 12.sp)
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Firefox extension", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text("Enter these in the extension's settings:", color = White70, fontSize = 12.sp)
                SelectionContainer { Text("Server address: $address", color = Color.White) }
                SelectionContainer { Text("Secret: $secret", color = Color.White) }
                OutlinedButton(onClick = {
                    secret = Prefs.regenerate(ctx)
                    FetchService.stop(ctx)
                    message = "New secret saved. Copy it into Firefox, then start the server again."
                }) { Text("New secret") }
            }
        }
    }
}

private fun formatBytes(b: Long): String {
    if (b <= 0) return "—"
    val units = listOf("B", "KB", "MB", "GB")
    var v = b.toDouble()
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return if (i == 0) "$b B" else "%.1f %s".format(v, units[i])
}
