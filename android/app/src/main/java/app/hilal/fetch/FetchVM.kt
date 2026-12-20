package app.hilal.fetch

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FetchVM(app: Application) : AndroidViewModel(app) {
    var secret by mutableStateOf(Prefs.secret(app))
        private set
    var running by mutableStateOf(false)
        private set
    var tasks by mutableStateOf<List<Task>>(emptyList())
        private set
    var message by mutableStateOf("")

    private val client get() = Aria2Client(secret)

    suspend fun refresh() {
        val result = withContext(Dispatchers.IO) { runCatching { client.list() } }
        result.onSuccess {
            tasks = it
            running = true
        }.onFailure {
            tasks = emptyList()
            running = false
        }
    }

    fun add(url: String) = viewModelScope.launch {
        val r = withContext(Dispatchers.IO) { runCatching { client.addUri(url.trim()) } }
        message = r.exceptionOrNull()?.message ?: "Added"
        refresh()
    }

    fun pause(gid: String) = act { client.pause(gid) }
    fun resume(gid: String) = act { client.unpause(gid) }
    fun remove(gid: String) = act { client.remove(gid) }

    private fun act(block: () -> Unit) = viewModelScope.launch {
        withContext(Dispatchers.IO) { runCatching { block() } }
        refresh()
    }

    /** Changing the secret only takes effect after the engine restarts. */
    fun regenerateSecret() {
        secret = Prefs.regenerate(getApplication())
        FetchService.stop(getApplication())
        message = "New secret saved. Start the engine again."
    }
}
