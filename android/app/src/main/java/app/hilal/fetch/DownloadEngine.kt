package app.hilal.fetch

import android.content.Context
import android.net.Uri
import com.downloader.Error as DlError
import com.downloader.OnDownloadListener
import com.downloader.PRDownloader
import com.downloader.PRDownloaderConfig
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class State { RUNNING, PAUSED, DONE, FAILED, CANCELED }

data class Item(
    val id: Int,
    val name: String,
    val url: String,
    val state: State,
    val done: Long,
    val total: Long,
    val error: String = "",
)

/** Multi-connection, resumable downloads (PRDownloader). Keeps a live list for the UI and the API. */
object DownloadEngine {
    private var ready = false
    private val map = LinkedHashMap<Int, Item>()
    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items.asStateFlow()

    @Synchronized
    fun init(ctx: Context) {
        if (ready) return
        PRDownloader.initialize(
            ctx.applicationContext,
            PRDownloaderConfig.newBuilder()
                .setDatabaseEnabled(true)
                .setConnectTimeout(30_000)
                .setReadTimeout(30_000)
                .build(),
        )
        ready = true
    }

    fun downloadsDir(ctx: Context): File =
        (ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS) ?: File(ctx.filesDir, "downloads"))
            .apply { mkdirs() }

    fun add(ctx: Context, url: String, referer: String? = null, cookie: String? = null): Int {
        init(ctx)
        val dir = downloadsDir(ctx)
        val name = uniqueName(dir, fileNameFrom(url))
        val request = PRDownloader.download(url, dir.absolutePath, name)
        referer?.takeIf { it.isNotBlank() }?.let { request.setHeader("Referer", it) }
        cookie?.takeIf { it.isNotBlank() }?.let { request.setHeader("Cookie", it) }

        var id = 0
        id = request.build()
            .setOnProgressListener { p ->
                update(id) { it.copy(state = State.RUNNING, done = p.currentBytes, total = p.totalBytes) }
            }
            .start(object : OnDownloadListener {
                override fun onDownloadComplete() = update(id) { it.copy(state = State.DONE, done = it.total) }

                override fun onError(error: DlError?) = update(id) {
                    if (it.state == State.PAUSED || it.state == State.CANCELED) it
                    else it.copy(state = State.FAILED, error = error?.serverErrorMessage ?: "Download failed")
                }
            })

        synchronized(map) { map[id] = Item(id, name, url, State.RUNNING, 0, 0) }
        publish()
        return id
    }

    fun pause(id: Int) {
        PRDownloader.pause(id)
        update(id) { it.copy(state = State.PAUSED) }
    }

    fun resume(id: Int) {
        PRDownloader.resume(id)
        update(id) { it.copy(state = State.RUNNING, error = "") }
    }

    fun cancel(id: Int) {
        PRDownloader.cancel(id)
        update(id) { it.copy(state = State.CANCELED) }
    }

    fun remove(id: Int) {
        PRDownloader.cancel(id)
        synchronized(map) { map.remove(id) }
        publish()
    }

    private fun update(id: Int, transform: (Item) -> Item) {
        synchronized(map) { map[id]?.let { map[id] = transform(it) } }
        publish()
    }

    private fun publish() {
        _items.value = synchronized(map) { map.values.toList().asReversed() }
    }

    private fun fileNameFrom(url: String): String {
        val raw = Uri.parse(url).lastPathSegment?.takeIf { it.isNotBlank() } ?: "download"
        return raw.replace(Regex("[\\\\/:*?\"<>|]"), "_")
    }

    private fun uniqueName(dir: File, name: String): String {
        if (!File(dir, name).exists()) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val stem = name.substring(0, dot)
        val ext = name.substring(dot)
        var i = 1
        while (File(dir, "$stem ($i)$ext").exists()) i++
        return "$stem ($i)$ext"
    }
}
