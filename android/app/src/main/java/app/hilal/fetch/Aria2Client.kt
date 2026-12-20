package app.hilal.fetch

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Minimal JSON-RPC client for the aria2c running on this phone. */
class Aria2Client(private val secret: String) {
    private val endpoint = "http://127.0.0.1:${Aria2Engine.PORT}/jsonrpc"
    private var nextId = 1

    private fun call(method: String, params: JSONArray): Any? {
        val body = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", (nextId++).toString())
            .put("method", "aria2.$method")
            .put("params", params)
            .toString()
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 2000
            readTimeout = 5000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val json = JSONObject(stream.bufferedReader().use { it.readText() })
            if (json.has("error")) error(json.getJSONObject("error").optString("message", "aria2 error"))
            return json.get("result")
        } finally {
            conn.disconnect()
        }
    }

    /** aria2 wants the secret as the first parameter: "token:<secret>". */
    private fun params(vararg rest: Any): JSONArray {
        val arr = JSONArray().put("token:$secret")
        rest.forEach { arr.put(it) }
        return arr
    }

    fun addUri(url: String, headers: List<String> = emptyList(), referer: String? = null): String {
        val opts = JSONObject()
        if (headers.isNotEmpty()) opts.put("header", JSONArray(headers))
        if (referer != null) opts.put("referer", referer)
        return call("addUri", params(JSONArray().put(url), opts)) as String
    }

    fun list(): List<Task> {
        val keys = JSONArray(listOf("gid", "status", "totalLength", "completedLength", "downloadSpeed", "files", "errorMessage"))
        val out = ArrayList<Task>()
        val groups = listOf(
            "tellActive" to params(keys),
            "tellWaiting" to params(0, 100, keys),
            "tellStopped" to params(0, 50, keys),
        )
        for ((method, p) in groups) {
            val arr = call(method, p) as JSONArray
            for (i in 0 until arr.length()) out += Task.from(arr.getJSONObject(i))
        }
        return out
    }

    fun pause(gid: String) { call("pause", params(gid)) }
    fun unpause(gid: String) { call("unpause", params(gid)) }
    fun remove(gid: String) { call("forceRemove", params(gid)) }
}

data class Task(
    val gid: String,
    val status: String,
    val name: String,
    val total: Long,
    val done: Long,
    val speed: Long,
    val error: String,
) {
    val progress: Float get() = if (total > 0) done.toFloat() / total else 0f

    companion object {
        fun from(o: JSONObject): Task {
            val file = o.optJSONArray("files")?.optJSONObject(0)
            val path = file?.optString("path").orEmpty()
            val uri = file?.optJSONArray("uris")?.optJSONObject(0)?.optString("uri").orEmpty()
            val name = path.substringAfterLast('/')
                .ifBlank { uri.substringBefore('?').substringAfterLast('/') }
                .ifBlank { o.getString("gid") }
            return Task(
                gid = o.getString("gid"),
                status = o.getString("status"),
                name = name,
                total = o.optString("totalLength", "0").toLongOrNull() ?: 0L,
                done = o.optString("completedLength", "0").toLongOrNull() ?: 0L,
                speed = o.optString("downloadSpeed", "0").toLongOrNull() ?: 0L,
                error = o.optString("errorMessage"),
            )
        }
    }
}
