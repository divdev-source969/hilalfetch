package app.hilal.fetch

import android.content.Context
import android.os.Environment
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/** Starts the bundled aria2c (shipped as libaria2c.so so Android installs it as an executable). */
object Aria2Engine {
    const val PORT = 6800
    private const val CA_FILE = "cacert.pem"

    @Volatile
    var process: Process? = null

    fun isAlive(): Boolean = process?.isAlive == true

    fun downloadsDir(ctx: Context): File =
        (ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(ctx.filesDir, "downloads"))
            .apply { mkdirs() }

    private fun caBundle(ctx: Context): File {
        val out = File(ctx.filesDir, CA_FILE)
        if (!out.exists()) ctx.assets.open(CA_FILE).use { input -> out.outputStream().use { input.copyTo(it) } }
        return out
    }

    fun start(ctx: Context, secret: String) {
        if (isAlive()) return
        val binary = File(ctx.applicationInfo.nativeLibraryDir, "libaria2c.so")
        val session = File(ctx.filesDir, "session.txt").apply { if (!exists()) createNewFile() }
        val args = listOf(
            binary.absolutePath,
            "--enable-rpc=true",
            "--rpc-listen-port=$PORT",
            "--rpc-listen-all=true",
            "--rpc-allow-origin-all=true",
            "--rpc-secret=$secret",
            "--dir=${downloadsDir(ctx).absolutePath}",
            "--continue=true",
            "--split=16",
            "--max-connection-per-server=16",
            "--min-split-size=1M",
            "--max-concurrent-downloads=4",
            "--auto-file-renaming=true",
            "--file-allocation=none",
            "--ca-certificate=${caBundle(ctx).absolutePath}",
            "--input-file=${session.absolutePath}",
            "--save-session=${session.absolutePath}",
            "--save-session-interval=30",
            "--console-log-level=warn",
            "--summary-interval=0",
        )
        val p = ProcessBuilder(args).directory(ctx.filesDir).redirectErrorStream(true).start()
        process = p
        Thread { p.inputStream.bufferedReader().forEachLine { android.util.Log.d("aria2", it) } }
            .apply { isDaemon = true; start() }
    }

    fun stop() {
        process?.destroy()
        process = null
    }

    /** The phone's Wi-Fi address, so the Firefox extension can reach it. */
    fun lanAddress(): String =
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress ?: "unknown"
}

/** The RPC secret is generated once and kept on the phone. */
object Prefs {
    private const val FILE = "hilal_fetch"

    fun secret(ctx: Context): String {
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return p.getString("secret", null) ?: regenerate(ctx)
    }

    fun regenerate(ctx: Context): String {
        val s = java.util.UUID.randomUUID().toString().replace("-", "")
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("secret", s).apply()
        return s
    }
}
