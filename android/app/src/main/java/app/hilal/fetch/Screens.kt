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
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val White70 = Color.White.copy(alpha = 0.7f)

@Composable
fun DownloadsScreen(vm: FetchVM) {
    var url by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            vm.refresh()
            delay(1000)
        }
    }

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
                    onClick = { vm.add(url); url = "" },
                    enabled = url.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Download") }
                if (vm.message.isNotBlank()) Text(vm.message, color = White70, fontSize = 12.sp)
            }
        }
        if (!vm.running) {
            item {
                Text(
                    "Engine is stopped. Start it in Settings.",
                    color = White70,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        if (vm.running && vm.tasks.isEmpty()) {
            item { Text("No downloads yet.", color = White70, modifier = Modifier.padding(horizontal = 4.dp)) }
        }
        items(vm.tasks, key = { it.gid }) { task -> TaskCard(task, vm) }
    }
}

@Composable
private fun TaskCard(t: Task, vm: FetchVM) {
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(t.name, color = Color.White, style = MaterialTheme.typography.titleMedium)
        LinearProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth())
        Text(
            "${t.status} · ${formatBytes(t.done)} / ${formatBytes(t.total)} · ${formatBytes(t.speed)}/s",
            color = White70,
            fontSize = 12.sp,
        )
        if (t.error.isNotBlank()) Text(t.error, color = Color(0xFFFF8A8A), fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (t.status) {
                "active", "waiting" -> OutlinedButton(onClick = { vm.pause(t.gid) }) { Text("Pause") }
                "paused" -> OutlinedButton(onClick = { vm.resume(t.gid) }) { Text("Resume") }
            }
            TextButton(onClick = { vm.remove(t.gid) }) { Text("Remove") }
        }
    }
}

@Composable
fun SettingsScreen(vm: FetchVM) {
    val ctx = LocalContext.current
    val address = remember { "http://${Aria2Engine.lanAddress()}:${Aria2Engine.PORT}/jsonrpc" }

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
                Text("Engine: ${if (vm.running) "running" else "stopped"}", color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { FetchService.start(ctx); vm.message = "Starting…" }) { Text("Start") }
                    OutlinedButton(onClick = { FetchService.stop(ctx) }) { Text("Stop") }
                }
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Firefox extension", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text("Enter these in the extension's settings:", color = White70, fontSize = 12.sp)
                SelectionContainer { Text("RPC address: $address", color = Color.White) }
                SelectionContainer { Text("Secret: ${vm.secret}", color = Color.White) }
                OutlinedButton(onClick = { vm.regenerateSecret() }) { Text("New secret") }
            }
        }
    }
}

private fun formatBytes(b: Long): String {
    val units = listOf("B", "KB", "MB", "GB")
    var v = b.toDouble()
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return if (i == 0) "$b B" else "%.1f %s".format(v, units[i])
}

