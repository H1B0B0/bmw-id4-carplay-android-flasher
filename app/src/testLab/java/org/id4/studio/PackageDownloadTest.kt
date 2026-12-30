// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.NetworkCapabilities
import org.id4.studio.modules.EvoId4Module
import org.id4.studio.modules.NbtClassicModule
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PackageDownloadTest {
    private val module = NbtClassicModule()
    private val release = "https://github.com/valinet/nbt-aacp/releases/download/" +
        "v2026.12.25.154-0d6c4616/NBT-AndroidAuto-Installer-2026.12.25.154-0d6c4616-python.zip"
    private val cdn = "https://release-assets.githubusercontent.com/github-production-release-asset/" +
        "1461523192/21813362-b535-4fb2-ac93-ef340abd157c?test=1"

    @Test fun requiresValidatedWifiOrMobileAndNoVisibleEthernetOrVpn() {
        val wifi = capabilities(NetworkCapabilities.TRANSPORT_WIFI)
        val mobile = capabilities(NetworkCapabilities.TRANSPORT_CELLULAR)
        val ethernet = capabilities(NetworkCapabilities.TRANSPORT_ETHERNET)
        val vpn = capabilities(NetworkCapabilities.TRANSPORT_VPN)
        val bluetooth = capabilities(NetworkCapabilities.TRANSPORT_BLUETOOTH)
        assertTrue(PackageDownload.networkAllowed(wifi, listOf(wifi)))
        assertTrue(PackageDownload.networkAllowed(mobile, listOf(mobile)))
        assertFalse(PackageDownload.networkAllowed(null, emptyList()))
        assertFalse(PackageDownload.networkAllowed(wifi, listOf(wifi, ethernet)))
        assertFalse(PackageDownload.networkAllowed(mobile, listOf(mobile, vpn)))
        assertFalse(PackageDownload.networkAllowed(ethernet, emptyList()))
        assertFalse(PackageDownload.networkAllowed(vpn, emptyList()))
        assertFalse(PackageDownload.networkAllowed(bluetooth, emptyList()))
        for (required in listOf(
            NetworkCapabilities.NET_CAPABILITY_INTERNET,
            NetworkCapabilities.NET_CAPABILITY_VALIDATED,
            NetworkCapabilities.NET_CAPABILITY_NOT_VPN
        )) {
            val limited = capabilities(NetworkCapabilities.TRANSPORT_WIFI)
            org.robolectric.Shadows.shadowOf(limited).removeCapability(required)
            assertFalse(PackageDownload.networkAllowed(limited, emptyList()))
        }
    }

    @Test fun cannotContactTheNetworkForAnEvoModuleOrDisallowedConnection() {
        assertThrows(IOException::class.java) {
            PackageDownload.transfer(EvoId4Module(), { true }, { error("Opened a connection") }) {
                error("Saved an archive")
            }
        }
        assertThrows(IOException::class.java) {
            PackageDownload.transfer(module, { false }, { error("Opened a connection") }) {
                error("Saved an archive")
            }
        }
    }

    @Test fun acceptsOnlyTheExpectedHttpsAssetHostAndRepositoryPath() {
        assertEquals(cdn, PackageDownload.allowedRedirect(cdn).toString())
        val rejected = listOf(
            null, "", "$cdn#fragment", "/relative/path",
            cdn.replace("https:", "http:"),
            cdn.replace("release-assets.", "user@release-assets."),
            cdn.replace("githubusercontent.com", "githubusercontent.com:443"),
            cdn.replace("githubusercontent.com", "githubusercontent.com.invalid"),
            cdn.replace("1461523192", "123"),
            cdn.substringBefore('?'),
            cdn.replace("/github-production-release-asset/", "/unknown/../github-production-release-asset/"),
            cdn + "x".repeat(4097)
        )
        for (url in rejected) {
            assertThrows(IOException::class.java) { PackageDownload.allowedRedirect(url) }
        }
    }

    @Test fun streamsThePinnedResponseAndDisconnectsBothConnections() {
        val first = Reply(URL(release), 302, -1, cdn)
        val asset = Reply(URL(cdn), 200, module.archive().size)
        val urls = mutableListOf<String>()
        var saved = false
        PackageDownload.transfer(module, { true }, { url ->
            urls.add(url.toString())
            when (url.toString()) {
                release -> first
                cdn -> asset
                else -> error("Unexpected URL")
            }
        }) { input ->
            assertFalse(saved)
            assertSame(asset.payload, input)
            // A correctly sized response is handed to the storage verifier. Those bytes still
            // fail its actual check against the pinned archive.
            assertFalse(module.archive().matches(input))
            saved = true
        }
        assertEquals(listOf(release, cdn), urls)
        assertTrue(saved)
        assertTrue(asset.bodyClosed)
        for (response in listOf(first, asset)) {
            assertTrue(response.disconnected)
            assertFalse(response.instanceFollowRedirects)
            assertFalse(response.useCaches)
            assertEquals("GET", response.requestMethod)
            assertEquals(mapOf("Accept-Encoding" to listOf("identity")), response.requestProperties)
        }
    }

    @Test fun refusesUnexpectedLengthEncodingStatusAndFurtherRedirects() {
        for (second in listOf(
            Reply(URL(cdn), 200, -1),
            Reply(URL(cdn), 200, module.archive().size + 1),
            Reply(URL(cdn), 200, module.archive().size, encoding = "gzip"),
            Reply(URL(cdn), 206, module.archive().size),
            Reply(URL(cdn), 401, module.archive().size),
            Reply(URL(cdn), 302, -1, cdn)
        )) {
            val initial = Reply(URL(release), 302, -1, cdn)
            val replies = listOf(initial, second).iterator()
            assertThrows(IOException::class.java) {
                PackageDownload.transfer(module, { true }, { replies.next() }) {
                    error("Saved an invalid response")
                }
            }
            assertTrue(initial.disconnected)
            assertTrue(second.disconnected)
            assertFalse(second.bodyOpened)
        }
    }

    @Test fun stopsWhenNetworkIsDisallowedAfterTheInitialRequest() {
        val first = Reply(URL(release), 302, -1, cdn)
        var checks = 0
        var opens = 0
        assertThrows(IOException::class.java) {
            PackageDownload.transfer(module, { checks++ == 0 }, {
                assertEquals(0, opens++)
                first
            }) { error("Saved an archive") }
        }
        assertEquals(1, opens)
        assertTrue(first.disconnected)
    }

    private fun capabilities(transport: Int) = ShadowNetworkCapabilities.newInstance().apply {
        org.robolectric.Shadows.shadowOf(this).apply {
            addTransportType(transport)
            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
    }

    private class Reply(
        url: URL,
        private val code: Int,
        private val size: Long,
        private val location: String? = null,
        private val encoding: String? = null
    ) : HttpsURLConnection(url) {
        var disconnected = false
        var bodyOpened = false
        var bodyClosed = false
        val payload = object : ByteArrayInputStream(byteArrayOf(1, 2, 3)) {
            override fun close() { bodyClosed = true }
        }

        override fun connect() = Unit
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun getResponseCode() = code
        override fun getContentLengthLong() = size
        override fun getContentEncoding() = encoding
        override fun getHeaderField(name: String?) = if (name == "Location") location else null
        override fun getCipherSuite(): String = error("No real TLS connection")
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = error("No real TLS connection")
        override fun getInputStream(): InputStream {
            bodyOpened = true
            return payload
        }
    }
}
