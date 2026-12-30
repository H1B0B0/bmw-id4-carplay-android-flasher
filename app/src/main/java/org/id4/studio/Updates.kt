package org.id4.studio

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities.*
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.util.jar.JarFile
import javax.net.ssl.HttpsURLConnection

internal object Updates {
    const val REPO = "H1B0B0/bmw-id4-carplay-android-flasher"
    const val SITE = "https://github.com/$REPO/releases"
    private const val API = "https://api.github.com/repos/$REPO/releases?per_page=50"
    private const val LIMIT = 32 * 1024 * 1024
    data class Offer(val tag: String, val code: Long, val url: String, val hash: String, val size: Long)

    fun code(tag: String): Long? {
        val parts = Regex("""v(0|[1-9]\d?)[.](0|[1-9]\d?)[.](0|[1-9]\d{0,2})(?:-beta[.]([1-9]\d?))?""")
            .matchEntire(tag)?.groupValues ?: return null
        val beta = parts[4].toLongOrNull() ?: 99L
        if (parts[4] == "99") return null
        return parts[1].toLong() * 10000000 + parts[2].toLong() * 100000 + parts[3].toLong() * 100 + beta
    }

    fun select(current: Long, beta: Boolean, fetch: () -> String): Offer? {
        val list = JSONArray(fetch())
        var best: Offer? = null
        for (index in 0 until list.length()) {
            val release = list.getJSONObject(index)
            val tag = release.getString("tag_name")
            val version = code(tag) ?: continue
            if (version <= current || version <= (best?.code ?: 0)) continue
            if (release.getBoolean("draft") || release.getString("html_url") != "$SITE/tag/$tag") continue
            val preview = tag.contains("-beta.")
            if (preview != release.getBoolean("prerelease") || (preview && !beta)) continue
            val url = "$SITE/download/$tag/ID4-Studio-$tag.apk"
            val assets = release.getJSONArray("assets")
            val asset = (0 until assets.length()).map { assets.getJSONObject(it) }
                .singleOrNull { it.getString("browser_download_url") == url } ?: continue
            val digest = asset.getString("digest")
            val size = asset.getLong("size")
            if (digest.matches(Regex("sha256:[a-f0-9]{64}")) && size in 1..LIMIT.toLong())
                best = Offer(tag, version, url, digest.substring(7), size)
        }
        return best
    }

    class NoInternet : IOException()

    internal fun allowed(caps: android.net.NetworkCapabilities): Boolean =
        caps.hasCapability(NET_CAPABILITY_VALIDATED) && caps.hasCapability(NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NET_CAPABILITY_NOT_VPN) && !caps.hasTransport(TRANSPORT_VPN) &&
        !caps.hasTransport(TRANSPORT_ETHERNET) &&
        (caps.hasTransport(TRANSPORT_WIFI) || caps.hasTransport(TRANSPORT_CELLULAR))

    internal fun redirect(origin: String, location: String): URL {
        val url = URL(location)
        check(origin != API && url.protocol == "https" && url.port == -1 && url.userInfo == null &&
            url.host == "release-assets.githubusercontent.com" && url.ref == null)
        return url
    }

    fun module(context: Context, read: (InputStream) -> Unit) =
        request(context, ModuleAudit.URL, read)

    private fun request(context: Context, url: String, read: (InputStream) -> Unit) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val net = cm.activeNetwork ?: throw NoInternet()
        fun guard() {
            if (net != cm.activeNetwork || cm.getNetworkCapabilities(net)?.let(::allowed) != true)
                throw NoInternet()
        }
        guard()
        var destination = URL(url)
        repeat(3) {
            guard()
            check(destination.protocol == "https" && destination.userInfo == null && destination.port == -1)
            val connection = net.openConnection(destination) as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 8000
                connection.readTimeout = 12000
                connection.useCaches = false
                connection.setRequestProperty("User-Agent", "ID4-Studio")
                when (connection.responseCode) {
                    200 -> {
                        guard()
                        if (url == ModuleAudit.URL)
                            check(connection.contentLengthLong in listOf(-1L, ModuleAudit.SIZE))
                        connection.inputStream.use(read)
                        guard()
                        return
                    }
                    301, 302, 307, 308 -> {
                        destination = redirect(url, connection.getHeaderField("Location") ?: throw IOException())
                    }
                    else -> throw IOException()
                }
            } finally { connection.disconnect() }
        }
        throw IOException()
    }

    private fun installed(context: Context) = context.packageManager.getPackageInfo(
        context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)

    fun query(context: Context): Offer? {
        val current = installed(context)
        return select(current.longVersionCode, current.versionName.orEmpty().contains("-beta.")) {
            val buffer = java.io.ByteArrayOutputStream()
            request(context, API) { copy(it, buffer, 2_000_000) }
            buffer.toString("UTF-8")
        }
    }

    private fun copy(input: InputStream, out: java.io.OutputStream, max: Long): Long {
        var total = 0L
        val buffer = ByteArray(32768)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) return total
            total += count
            check(count > 0 && total <= max)
            out.write(buffer, 0, count)
        }
    }

    private fun cert(info: PackageInfo) = requireNotNull(info.signingInfo)
        .apkContentsSigners.single().toByteArray()

    fun verify(offer: Offer, digest: String, current: Long, version: Long, name: String?,
               id: String, trusted: ByteArray, received: ByteArray) {
        check(offer.hash == digest && offer.code == version && version > current &&
            offer.tag == "v$name" && code(offer.tag) == version && id == "org.id4.studio")
        check(trusted.isNotEmpty() && trusted.contentEquals(received))
    }

    fun download(context: Context, offer: Offer): File {
        val current = installed(context)
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val apk = File.createTempFile("verified-", ".apk", dir)
        try {
            request(context, offer.url) { input ->
                apk.outputStream().use { check(copy(input, it, offer.size) == offer.size) }
            }
            check(apk.setReadOnly())
            val hash = apk.inputStream().use { Catalog.hash(it) }
            check(hash == offer.hash)
            val info = requireNotNull(context.packageManager.getPackageArchiveInfo(
                apk.path, PackageManager.GET_SIGNING_CERTIFICATES))
            val trusted = cert(current)
            verify(offer, hash, current.longVersionCode, info.longVersionCode, info.versionName,
                info.packageName, trusted, cert(info))
            // Releases are signed v1 + v2/v3. Verify signed entries before Android's installer.
            JarFile(apk, true).use { jar ->
                var manifest = false
                var remaining = 128L * 1024 * 1024
                val discard = object : java.io.OutputStream() {
                    override fun write(b: Int) {}
                    override fun write(b: ByteArray, off: Int, len: Int) {}
                }
                for (entry in jar.entries()) {
                    if (entry.isDirectory || entry.name.startsWith("META-INF/")) continue
                    remaining -= jar.getInputStream(entry).use { copy(it, discard, remaining) }
                    check(entry.certificates?.single()?.encoded?.contentEquals(trusted) == true)
                    if (entry.name == "AndroidManifest.xml") manifest = true
                }
                check(manifest)
            }
            return apk
        } catch (e: Exception) { apk.delete(); throw e }
    }
}
