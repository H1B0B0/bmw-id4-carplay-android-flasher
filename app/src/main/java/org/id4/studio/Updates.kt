package org.id4.studio

import android.content.Context
import android.content.pm.ApplicationInfo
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

    enum class Channel(val id: String) {
        PRODUCTION("org.id4.studio"), LAB("org.id4.studio.lab");

        fun version(tag: String): Long? = when (this) {
            PRODUCTION -> code(tag)
            LAB -> if (tag.startsWith("lab-v") && tag.contains("-beta."))
                code(tag.removePrefix("lab-"))?.takeIf { it > 100004L } else null
        }

        fun versionName(tag: String) = when (this) {
            PRODUCTION -> tag.removePrefix("v")
            LAB -> tag.removePrefix("lab-v") + "-lab"
        }

        fun asset(tag: String) = when (this) {
            PRODUCTION -> "ID4-Studio-$tag.apk"
            LAB -> "ID4-Studio-Lab-" + tag.removePrefix("lab-v") + ".apk"
        }

        fun url(tag: String) = "$SITE/download/$tag/" + asset(tag)
    }

    // Debug and Lab share an application ID. Never infer the channel from an offer.
    fun channel(id: String, flags: Int, name: String?, current: Long): Channel? {
        if (flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) return null
        if (id == Channel.PRODUCTION.id) return Channel.PRODUCTION
        if (id != Channel.LAB.id || name == null || !name.endsWith("-lab")) return null
        val tag = "lab-v" + name.removeSuffix("-lab")
        return Channel.LAB.takeIf { it.version(tag) == current }
    }

    fun select(current: Long, beta: Boolean, channel: Channel = Channel.PRODUCTION,
               fetch: () -> String): Offer? {
        val list = JSONArray(fetch())
        var best: Offer? = null
        for (index in 0 until list.length()) {
            val release = list.getJSONObject(index)
            val tag = release.getString("tag_name")
            val version = channel.version(tag) ?: continue
            if (version <= current || version <= (best?.code ?: 0)) continue
            if (release.getBoolean("draft") || release.getString("html_url") != "$SITE/tag/$tag") continue
            val preview = tag.contains("-beta.")
            if (preview != release.getBoolean("prerelease") || (preview && !beta)) continue
            val url = channel.url(tag)
            val assets = release.getJSONArray("assets")
            val asset = (0 until assets.length()).map { assets.getJSONObject(it) }
                .singleOrNull { it.getString("browser_download_url") == url } ?: continue
            if (channel == Channel.LAB && asset.optString("name") != channel.asset(tag)) continue
            val digest = asset.getString("digest")
            val size = asset.getLong("size")
            if (digest.matches(Regex("sha256:[a-f0-9]{64}")) && size in 1..LIMIT.toLong())
                best = Offer(tag, version, url, digest.substring(7), size)
        }
        return best
    }

    private fun request(context: Context, url: String, read: (InputStream) -> Unit) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val net = cm.activeNetwork ?: throw IOException()
        val caps = cm.getNetworkCapabilities(net) ?: throw IOException()
        check(caps.hasCapability(NET_CAPABILITY_VALIDATED) && !caps.hasTransport(TRANSPORT_ETHERNET))
        var destination = URL(url)
        repeat(3) {
            check(destination.protocol == "https" && destination.userInfo == null && destination.port == -1)
            val connection = net.openConnection(destination) as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 8000
                connection.readTimeout = 12000
                connection.useCaches = false
                connection.setRequestProperty("User-Agent", "ID4-Studio")
                when (connection.responseCode) {
                    200 -> { connection.inputStream.use(read); return }
                    301, 302, 307, 308 -> {
                        destination = URL(connection.getHeaderField("Location"))
                        check(url != API && destination.host == "release-assets.githubusercontent.com")
                    }
                    else -> throw IOException()
                }
            } finally { connection.disconnect() }
        }
        throw IOException()
    }

    private fun installed(context: Context) = context.packageManager.getPackageInfo(
        context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)

    private fun installedChannel(context: Context, current: PackageInfo) = checkNotNull(
        channel(context.packageName, context.applicationInfo.flags, current.versionName, current.longVersionCode))

    fun query(context: Context): Offer? {
        val current = installed(context)
        val channel = installedChannel(context, current)
        return select(current.longVersionCode, current.versionName.orEmpty().contains("-beta."), channel) {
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

    private fun validateOffer(offer: Offer, current: Long, channel: Channel) {
        check(channel.version(offer.tag) == offer.code && offer.code > current)
        check(channel.url(offer.tag) == offer.url && offer.size in 1..LIMIT.toLong())
        check(offer.hash.matches(Regex("[a-f0-9]{64}")))
    }

    fun verify(offer: Offer, digest: String, current: Long, version: Long, name: String?,
               id: String, trusted: ByteArray, received: ByteArray,
               channel: Channel = Channel.PRODUCTION, flags: Int = 0) {
        validateOffer(offer, current, channel)
        check(flags and ApplicationInfo.FLAG_DEBUGGABLE == 0)
        check(offer.hash == digest && offer.code == version && id == channel.id &&
            name == channel.versionName(offer.tag))
        check(trusted.isNotEmpty() && trusted.contentEquals(received))
    }

    fun download(context: Context, offer: Offer): File {
        val current = installed(context)
        val channel = installedChannel(context, current)
        validateOffer(offer, current.longVersionCode, channel)
        check(!offer.tag.contains("-beta.") || current.versionName.orEmpty().contains("-beta."))
        val trusted = cert(current)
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
            verify(offer, hash, current.longVersionCode, info.longVersionCode, info.versionName,
                info.packageName, trusted, cert(info), channel, requireNotNull(info.applicationInfo).flags)
            // CI checks v1, v2 and v3. Android verifies the strongest supported scheme.
            // Additionally require the v1 signature of each payload entry to match the installed signer.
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
