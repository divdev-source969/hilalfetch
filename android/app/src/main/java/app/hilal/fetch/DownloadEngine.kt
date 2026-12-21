package app.hilal.fetch

import android.content.Context
import android.net.Uri
import android.os.Environment
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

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

/**
 * Downloads files over 10 to 40 HTTP connections at once (byte ranges), resumes paused or failed
 * downloads, and can stream a download to a client while it is still arriving.
 * Servers without range support get one connection.
 */
object DownloadEngine {
    private const val MIN_CONNECTIONS = 10
    private const val MAX_CONNECTIONS = 40
    private const val MIN_SEGMENT = 512L * 1024 // no part smaller than 512 KB
    private const val MAX_FAILURES = 5

    private val jobs = LinkedHashMap<Int, Job>()
    private val nextId = AtomicInteger(1)
    private val pool = Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }
    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items.asStateFlow()
    private lateinit var dir: File
    private var started = false

    @Synchronized
    fun init(ctx: Context) {
        if (started) return
        started = true
        dir = (ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(ctx.filesDir, "downloads"))
            .apply { mkdirs() }
        // The UI reads snapshots; refresh them twice a second instead of on every write.
        Executors.newSingleThreadScheduledExecutor { r -> Thread(r).apply { isDaemon = true } }
            .scheduleAtFixedRate({ publish() }, 0, 500, TimeUnit.MILLISECONDS)
    }

    fun add(ctx: Context, url: String, referer: String? = null, cookie: String? = null): Int {
        init(ctx)
        val id = nextId.getAndIncrement()
        val name = uniqueName(fileNameFrom(url))
        val file = File(dir, name)
        file.createNewFile()
        val job = Job(
            id, url, name, file,
            referer?.takeIf { it.isNotBlank() },
            cookie?.takeIf { it.isNotBlank() },
        )
        synchronized(jobs) { jobs[id] = job }
        if (job.started.compareAndSet(false, true)) pool.execute { startJob(job) }
        publish()
        return id
    }

    fun pause(id: Int) {
        find(id)?.let { if (it.state == State.RUNNING) it.state = State.PAUSED }
        publish()
    }

    fun resume(id: Int) {
        val job = find(id) ?: return
        if (job.state != State.PAUSED && job.state != State.FAILED) return
        job.error = ""
        job.state = State.RUNNING
        if (job.segments.isEmpty()) job.started.set(false)
        if (job.started.compareAndSet(false, true)) {
            pool.execute { startJob(job) }
        } else {
            pool.execute { launch(job) }
        }
        publish()
    }

    fun cancel(id: Int) {
        find(id)?.let {
            it.state = State.CANCELED
            it.file.delete()
        }
        publish()
    }

    fun remove(id: Int) {
        cancel(id)
        synchronized(jobs) { jobs.remove(id) }
        publish()
    }

    // ---- what the HTTP server needs ----

    data class Info(val id: Int, val name: String, val total: Long, val token: String, val state: State)

    /** Waits up to [waitMs] for the file size to be known, then returns the job's details. */
    fun info(id: Int, waitMs: Long = 0): Info? {
        val job = find(id) ?: return null
        if (waitMs > 0) job.probed.await(waitMs, TimeUnit.MILLISECONDS)
        return Info(job.id, job.name, if (job.total > 0) job.total else -1L, job.token, job.state)
    }

    class Relay(val name: String, val total: Long, val input: InputStream)

    /**
     * A stream of the file as it grows. Bytes are sent in order; the stream waits for the next
     * bytes when the download is still running and ends when it is done.
     */
    fun relay(id: Int, token: String): Relay? {
        val job = find(id) ?: return null
        if (job.token != token) return null
        val input = object : InputStream() {
            private var pos = 0L
            private var raf: RandomAccessFile? = null

            override fun read(): Int {
                val one = ByteArray(1)
                return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xff
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                while (true) {
                    val avail = job.frontier()
                    if (avail > pos) {
                        val handle = raf ?: RandomAccessFile(job.file, "r").also { raf = it }
                        handle.seek(pos)
                        val n = handle.read(b, off, min(len.toLong(), avail - pos).toInt())
                        if (n > 0) {
                            pos += n
                            return n
                        }
                    }
                    when (job.state) {
                        State.DONE -> if (job.frontier() <= pos) return -1
                        State.FAILED, State.CANCELED -> throw IOException("Download stopped on the phone")
                        else -> Unit
                    }
                    Thread.sleep(150)
                }
            }

            override fun close() {
                raf?.close()
                raf = null
            }
        }
        return Relay(job.name, if (job.total > 0) job.total else -1L, input)
    }

    private fun find(id: Int): Job? = synchronized(jobs) { jobs[id] }

    private fun publish() {
        _items.value = synchronized(jobs) { jobs.values.map { it.toItem() }.asReversed() }
    }

    // ---- planning ----

    private fun startJob(job: Job) {
        try {
            probe(job)
            plan(job)
        } catch (e: Exception) {
            job.error = e.message ?: "Could not reach the server"
            job.state = State.FAILED
        } finally {
            job.probed.countDown()
        }
        if (job.state == State.RUNNING) launch(job)
    }

    /** Asks for the first byte to learn the file size and whether the server supports ranges. */
    private fun probe(job: Job) {
        val conn = open(job, "bytes=0-0")
        try {
            when (val code = conn.responseCode) {
                206 -> {
                    job.ranged = true
                    job.total = conn.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: -1L
                }
                in 200..299 -> {
                    job.ranged = false
                    job.total = conn.contentLengthLong
                }
                else -> throw IOException("Server replied HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun plan(job: Job) {
        job.segments = if (job.ranged && job.total > 0) {
            // At least 10 connections, at most 40, never more parts than bytes.
            val wanted = max(MIN_CONNECTIONS.toLong(), min(MAX_CONNECTIONS.toLong(), job.total / MIN_SEGMENT))
            val n = min(wanted, job.total).toInt()
            val size = job.total / n
            (0 until n).map { i ->
                val s = i * size
                val e = if (i == n - 1) job.total - 1 else s + size - 1
                Segment(s, e)
            }
        } else {
            listOf(Segment(0L, if (job.total > 0) job.total - 1 else -1L))
        }
    }

    // ---- transfer ----

    private fun launch(job: Job) {
        for (seg in job.segments) {
            if (seg.finished || complete(seg)) {
                seg.finished = true
                continue
            }
            val gen = seg.gen.incrementAndGet()
            job.active.incrementAndGet()
            pool.execute {
                try {
                    worker(job, seg, gen)
                } finally {
                    if (job.active.decrementAndGet() == 0) settle(job)
                }
            }
        }
        if (job.active.get() == 0) settle(job)
    }

    private fun worker(job: Job, seg: Segment, gen: Int) {
        var failures = 0
        while (job.state == State.RUNNING && seg.gen.get() == gen && !complete(seg)) {
            val before = seg.pos.get()
            try {
                transfer(job, seg, gen)
            } catch (e: IOException) {
                job.error = e.message ?: "Connection lost"
                failures++
                if (failures >= MAX_FAILURES) {
                    if (job.state == State.RUNNING) job.state = State.FAILED
                    return
                }
                Thread.sleep(1000L * failures)
                continue
            }
            if (seg.end < 0) {
                // Unknown length: the server closed the stream, so this segment is finished.
                seg.finished = true
                return
            }
            if (seg.pos.get() == before) failures++ else failures = 0
            if (failures >= MAX_FAILURES) {
                job.error = "Server stopped sending data"
                if (job.state == State.RUNNING) job.state = State.FAILED
                return
            }
        }
        if (complete(seg)) seg.finished = true
    }

    private fun transfer(job: Job, seg: Segment, gen: Int) {
        // A plain stream always starts at byte 0, so the write position has to start there too.
        if (!job.ranged) seg.pos.set(seg.start)
        val from = seg.pos.get()
        val range = if (job.ranged) "bytes=$from-${if (seg.end >= 0) seg.end else ""}" else null

        val conn = open(job, range)
        try {
            val code = conn.responseCode
            if (job.ranged && code != 206) throw IOException("Server ignored the range request (HTTP $code)")
            if (!job.ranged && code !in 200..299) throw IOException("Server replied HTTP $code")
            conn.inputStream.use { input ->
                RandomAccessFile(job.file, "rw").use { raf ->
                    val buf = ByteArray(64 * 1024)
                    while (job.state == State.RUNNING && seg.gen.get() == gen) {
                        val p = seg.pos.get()
                        if (seg.end >= 0 && p > seg.end) return
                        val want = if (seg.end >= 0) min(buf.size.toLong(), seg.end - p + 1).toInt() else buf.size
                        val n = input.read(buf, 0, want)
                        if (n < 0) return
                        raf.seek(p)
                        raf.write(buf, 0, n)
                        seg.pos.addAndGet(n.toLong())
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun settle(job: Job) {
        if (job.state != State.RUNNING) return
        if (job.segments.all { complete(it) }) {
            if (job.total <= 0) job.total = job.done()
            job.state = State.DONE
        } else if (job.error.isNotBlank()) {
            job.state = State.FAILED
        }
    }

    private fun complete(seg: Segment): Boolean =
        seg.finished || (seg.end >= 0 && seg.pos.get() > seg.end)

    private fun open(job: Job, range: String?): HttpURLConnection =
        (URL(job.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android) HilalFetch/2.0")
            job.referer?.let { setRequestProperty("Referer", it) }
            job.cookie?.let { setRequestProperty("Cookie", it) }
            if (range != null) setRequestProperty("Range", range)
        }

    // ---- names ----

    private fun fileNameFrom(url: String): String {
        val raw = Uri.parse(url).lastPathSegment?.takeIf { it.isNotBlank() } ?: "download"
        return raw.replace(Regex("[\\\\/:*?\"<>|]"), "_")
    }

    private fun uniqueName(raw: String): String {
        fun taken(n: String): Boolean =
            File(dir, n).exists() || synchronized(jobs) { jobs.values.any { it.name == n } }

        if (!taken(raw)) return raw
        val dot = raw.lastIndexOf('.').takeIf { it > 0 } ?: raw.length
        val stem = raw.substring(0, dot)
        val ext = raw.substring(dot)
        var i = 1
        while (taken("$stem ($i)$ext")) i++
        return "$stem ($i)$ext"
    }

    // ---- state ----

    private class Segment(val start: Long, val end: Long) {
        val pos = AtomicLong(start)
        val gen = AtomicInteger(0)
        @Volatile var finished = false
    }

    private class Job(
        val id: Int,
        val url: String,
        val name: String,
        val file: File,
        val referer: String?,
        val cookie: String?,
    ) {
        @Volatile var state = State.RUNNING
        @Volatile var total = -1L
        @Volatile var ranged = false
        @Volatile var error = ""
        @Volatile var segments: List<Segment> = emptyList()
        val token: String = UUID.randomUUID().toString().replace("-", "")
        val probed = CountDownLatch(1)
        val started = AtomicBoolean(false)
        val active = AtomicInteger(0)

        fun done(): Long = segments.sumOf { it.pos.get() - it.start }

        /** Bytes [0, frontier) are on disk in order, so they can be streamed. */
        fun frontier(): Long {
            val segs = segments
            if (segs.isEmpty()) return 0L
            for (seg in segs) {
                val p = seg.pos.get()
                if (seg.end >= 0 && p > seg.end) continue
                if (seg.end < 0 && seg.finished) continue
                return p
            }
            return if (total > 0) total else done()
        }

        fun toItem(): Item {
            val d = done()
            return Item(id, name, url, state, d, if (total > 0) total else d, error)
        }
    }
}
