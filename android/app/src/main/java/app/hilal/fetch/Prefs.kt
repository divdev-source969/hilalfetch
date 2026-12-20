package app.hilal.fetch

import android.content.Context
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID

/** Port the phone listens on for the Firefox extension. */
const val SERVER_PORT = 6800

/** The shared secret the extension must send. Generated once, kept on the phone. */
object Prefs {
    private const val FILE = "hilal_fetch"

    fun secret(ctx: Context): String {
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return p.getString("secret", null) ?: regenerate(ctx)
    }

    fun regenerate(ctx: Context): String {
        val s = UUID.randomUUID().toString().replace("-", "")
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("secret", s).apply()
        return s
    }

    /** The phone's Wi-Fi address, so the extension can reach it. */
    fun lanAddress(): String =
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress ?: "unknown"
}
