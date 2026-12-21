package app.hilal.fetch

import android.content.Context
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response
import org.json.JSONArray
import org.json.JSONObject

/**
 * HTTP API for the Firefox extension. Requests must send the secret in X-Hilal-Token, except the
 * relay route, which Firefox downloads from and which uses a per-download token in the URL.
 *   GET  /api/downloads               list downloads
 *   POST /api/add                     {url, referer?, cookie?} -> {id, token, name, total}
 *   POST /api/control                 {id, action: pause|resume|cancel|remove}
 *   GET  /api/stream/{id}?t={token}   the file as it downloads (for Firefox's own Downloads panel)
 */
class LocalServer(private val ctx: Context, private val secret: String) : NanoHTTPD(SERVER_PORT) {

    override fun serve(session: IHTTPSession): Response {
        if (session.method == Method.GET && session.uri.startsWith("/api/stream/")) {
            return stream(session)
        }
        if (session.headers["x-hilal-token"] != secret) {
            return json(Response.Status.UNAUTHORIZED, JSONObject().put("error", "Wrong or missing secret"))
        }
        return try {
            when {
                session.method == Method.GET && session.uri == "/api/downloads" ->
                    json(Response.Status.OK, toJson())

                session.method == Method.POST && session.uri == "/api/add" -> {
                    val body = JSONObject(readBody(session))
                    val id = DownloadEngine.add(
                        ctx,
                        body.getString("url"),
                        body.optString("referer"),
                        body.optString("cookie"),
                    )
                    // Wait briefly for the file size, so Firefox can show a real percentage.
                    val info = DownloadEngine.info(id, waitMs = 8_000)
                        ?: return json(Response.Status.NOT_FOUND, JSONObject().put("error", "Not found"))
                    json(
                        Response.Status.OK,
                        JSONObject()
                            .put("id", info.id)
                            .put("token", info.token)
                            .put("name", info.name)
                            .put("total", info.total),
                    )
                }

                session.method == Method.POST && session.uri == "/api/control" -> {
                    val body = JSONObject(readBody(session))
                    val id = body.getInt("id")
                    when (body.getString("action")) {
                        "pause" -> DownloadEngine.pause(id)
                        "resume" -> DownloadEngine.resume(id)
                        "cancel" -> DownloadEngine.cancel(id)
                        "remove" -> DownloadEngine.remove(id)
                        else -> return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "Unknown action"))
                    }
                    json(Response.Status.OK, JSONObject().put("ok", true))
                }

                else -> json(Response.Status.NOT_FOUND, JSONObject().put("error", "Not found"))
            }
        } catch (e: Exception) {
            json(Response.Status.BAD_REQUEST, JSONObject().put("error", e.message ?: "Bad request"))
        }
    }

    private fun stream(session: IHTTPSession): Response {
        val id = session.uri.removePrefix("/api/stream/").toIntOrNull()
        val token = session.parameters["t"]?.firstOrNull()
        val relay = if (id != null && token != null) DownloadEngine.relay(id, token) else null
        if (relay == null) return json(Response.Status.NOT_FOUND, JSONObject().put("error", "Not found"))

        val response = if (relay.total > 0) {
            newFixedLengthResponse(Response.Status.OK, "application/octet-stream", relay.input, relay.total)
        } else {
            newChunkedResponse(Response.Status.OK, "application/octet-stream", relay.input)
        }
        response.addHeader("Content-Disposition", "attachment; filename=\"${relay.name}\"")
        return response
    }

    private fun readBody(session: IHTTPSession): String {
        val files = HashMap<String, String>()
        session.parseBody(files)
        return files["postData"].orEmpty()
    }

    private fun toJson(): JSONArray {
        val arr = JSONArray()
        for (i in DownloadEngine.items.value) {
            arr.put(
                JSONObject()
                    .put("id", i.id)
                    .put("name", i.name)
                    .put("url", i.url)
                    .put("state", i.state.name.lowercase())
                    .put("done", i.done)
                    .put("total", i.total)
                    .put("error", i.error)
            )
        }
        return arr
    }

    private fun json(status: Response.Status, body: Any): Response =
        newFixedLengthResponse(status, "application/json", body.toString())
}
