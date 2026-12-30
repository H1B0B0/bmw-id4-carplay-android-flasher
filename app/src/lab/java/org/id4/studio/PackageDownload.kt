// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET
import android.net.NetworkCapabilities.NET_CAPABILITY_NOT_VPN
import android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED
import android.net.NetworkCapabilities.TRANSPORT_CELLULAR
import android.net.NetworkCapabilities.TRANSPORT_ETHERNET
import android.net.NetworkCapabilities.TRANSPORT_VPN
import android.net.NetworkCapabilities.TRANSPORT_WIFI
import org.id4.studio.modules.NbtClassicModule
import org.id4.studio.modules.ProjectionModule
import java.io.IOException
import java.io.InputStream
import java.net.CookieHandler
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal object PackageDownload {
    private const val RELEASE =
        "https://github.com/valinet/nbt-aacp/releases/download/v2026.12.25.154-0d6c4616/"
    private const val FILENAME = "NBT-AndroidAuto-Installer-2026.12.25.154-0d6c4616-python.zip"
    private const val SIZE = 5_694_003L
    private const val HASH = "f8a397a5ad32abea1086c9c0bcce84035cc0093f1bfc6d5bfe4f18593c0bb464"
    private val cdnPath = Regex("/github-production-release-asset/1461523192/[0-9a-f]{8}" +
        "-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    /**
     * Call following explicit consent. The consumer must fully verify the declared pin before it
     * commits any local copy. The response stream is available only within [save].
     */
    fun fetch(context: Context, module: ProjectionModule, save: (InputStream) -> Unit) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
            ?: throw IOException("Internet network unavailable")
        val active = manager.activeNetwork ?: throw IOException("Internet network unavailable")
        fun allowed() = manager.activeNetwork == active &&
            networkAllowed(manager.getNetworkCapabilities(active),
                manager.allNetworks.mapNotNull(manager::getNetworkCapabilities))

        transfer(module, ::allowed, { url ->
            // This client uses no login, cookies, or app-provided proxy on either host.
            if (CookieHandler.getDefault() != null) throw IOException("Anonymous download unavailable")
            active.openConnection(url, Proxy.NO_PROXY) as HttpsURLConnection
        }, save)
    }

    private fun unsuitable(capabilities: NetworkCapabilities) =
        capabilities.hasTransport(TRANSPORT_ETHERNET) || capabilities.hasTransport(TRANSPORT_VPN)

    internal fun networkAllowed(active: NetworkCapabilities?, visible: List<NetworkCapabilities>) =
        active != null && !unsuitable(active) && visible.none(::unsuitable) &&
            active.hasCapability(NET_CAPABILITY_INTERNET) &&
            active.hasCapability(NET_CAPABILITY_VALIDATED) &&
            active.hasCapability(NET_CAPABILITY_NOT_VPN) &&
            (active.hasTransport(TRANSPORT_WIFI) || active.hasTransport(TRANSPORT_CELLULAR))

    internal fun allowedRedirect(location: String?): URL {
        if (location == null || location.length > 4096) throw IOException("Invalid download redirect")
        val uri = try {
            URI(location)
        } catch (_: URISyntaxException) {
            throw IOException("Invalid download redirect")
        }
        if (uri.scheme != "https" || uri.rawAuthority != "release-assets.githubusercontent.com" ||
            uri.rawFragment != null || !cdnPath.matches(uri.rawPath.orEmpty()) ||
            uri.rawQuery.isNullOrEmpty()) {
            throw IOException("Invalid download redirect")
        }
        return uri.toURL()
    }

    internal fun transfer(
        module: ProjectionModule,
        allowed: () -> Boolean,
        connection: (URL) -> HttpsURLConnection,
        save: (InputStream) -> Unit
    ) {
        val pin = module.archive()
        if (module !is NbtClassicModule || module.target() != ProjectionModule.Target.NBT_CLASSIC ||
            pin == null || pin.filename != FILENAME || pin.size != SIZE || pin.sha256 != HASH) {
            throw IOException("Package not available for download")
        }
        var destination = URI(RELEASE + FILENAME).toURL()
        repeat(2) { hop ->
            if (!allowed()) throw IOException("Validated Wi-Fi or mobile network required")
            val response = connection(destination)
            try {
                response.requestMethod = "GET"
                response.instanceFollowRedirects = false
                response.connectTimeout = 8_000
                response.readTimeout = 12_000
                response.useCaches = false
                response.setRequestProperty("Accept-Encoding", "identity")
                when (response.responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        val encoding = response.contentEncoding
                        if (response.contentLengthLong != pin.size ||
                            (encoding != null && !encoding.equals("identity", ignoreCase = true))) {
                            throw IOException("Unexpected archive response")
                        }
                        if (!allowed()) throw IOException("Download network changed")
                        response.inputStream.use(save)
                        return
                    }
                    302, 303, 307, 308 -> {
                        if (hop != 0) throw IOException("Unexpected download redirect")
                        destination = allowedRedirect(response.getHeaderField("Location"))
                    }
                    else -> throw IOException("Package download failed")
                }
            } finally {
                response.disconnect()
            }
        }
        throw IOException("Package download failed")
    }
}
