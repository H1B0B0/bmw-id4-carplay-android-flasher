// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.NetworkCapabilities.*
import android.os.SystemClock
import android.util.Base64
import com.jcraft.jsch.*
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest

internal interface Diagnostics {
    fun checkLocalLink()
    fun available()
    fun inspect(pin: String, password: ByteArray)
}

internal class EthernetReader(private val cm: ConnectivityManager) : Diagnostics {
    private val address = InetAddress.getByAddress(byteArrayOf(169.toByte(), 254.toByte(), 199.toByte(), 99))

    @Suppress("DEPRECATION")
    private fun ethernet() = cm.allNetworks.single { network ->
        val caps = cm.getNetworkCapabilities(network) ?: return@single false
        val link = cm.getLinkProperties(network) ?: return@single false
        caps.hasTransport(TRANSPORT_ETHERNET) && caps.hasCapability(NET_CAPABILITY_NOT_VPN) &&
            !caps.hasTransport(TRANSPORT_WIFI) && !caps.hasTransport(TRANSPORT_CELLULAR) &&
            link.linkAddresses.any { it.address is Inet4Address && it.address.isLinkLocalAddress &&
                it.prefixLength == 16 && it.address != address } &&
            link.routes.none { it.isDefaultRoute } &&
            link.routes.any { !it.hasGateway() && it.destination.contains(address) }
    }

    override fun checkLocalLink() { ethernet() }

    override fun available() {
        val network = ethernet()
        network.socketFactory.createSocket().use { socket ->
            check(network == ethernet())
            socket.connect(InetSocketAddress(address, 22), 4000)
            socket.soTimeout = 1500
            Probe.greeting(socket.getInputStream())
        }
    }

    override fun inspect(pin: String, password: ByteArray) {
        require(Probe.accepts(pin, pin) && password.isNotEmpty())
        val network = ethernet()
        val library = JSch()
        library.setHostKeyRepository(object : HostKeyRepository {
            override fun check(host: String, key: ByteArray): Int {
                val hash = MessageDigest.getInstance("SHA-256").digest(key)
                val seen = "SHA256:" + Base64.encodeToString(hash, Base64.NO_WRAP or Base64.NO_PADDING)
                return if (host == Probe.HOST && Probe.accepts(pin, seen)) HostKeyRepository.OK
                else HostKeyRepository.CHANGED
            }
            override fun add(key: HostKey?, ui: UserInfo?) = throw IOException()
            override fun remove(host: String?, type: String?) = throw IOException()
            override fun remove(host: String?, type: String?, key: ByteArray?) = throw IOException()
            override fun getHostKey() = emptyArray<HostKey>()
            override fun getHostKey(host: String?, type: String?) = getHostKey()
            override fun getKnownHostsRepositoryID() = "ID4"
        })
        val session = library.getSession("root", Probe.HOST, 22)
        try {
            session.setSocketFactory(object : SocketFactory {
                override fun createSocket(host: String, port: Int): Socket {
                    require(host == Probe.HOST && port == 22 && network == ethernet())
                    val socket = network.socketFactory.createSocket()
                    try {
                        socket.connect(InetSocketAddress(address, 22), 6000)
                        return socket
                    } catch (e: Exception) {
                        socket.close()
                        throw e
                    }
                }
                override fun getInputStream(socket: Socket) = socket.getInputStream()
                override fun getOutputStream(socket: Socket) = socket.getOutputStream()
            })
            session.setConfig("StrictHostKeyChecking", "yes")
            session.setConfig("PreferredAuthentications", "password")
            session.setConfig("MaxAuthTries", "1")
            session.setPassword(password)
            session.connect(8000)
            session.timeout = 8000
            Probe.inspect { query ->
                check(ethernet() == network)
                val channel = session.openChannel("exec") as ChannelExec
                try {
                    channel.setCommand(query.command)
                    channel.setInputStream(null)
                    val input = channel.inputStream
                    channel.connect(5000)
                    val output = ByteArrayOutputStream()
                    val limit = SystemClock.elapsedRealtime() + 5000
                    while (true) {
                        if (SystemClock.elapsedRealtime() >= limit || output.size() > 4096) throw IOException()
                        if (input.available() > 0) {
                            val byte = input.read()
                            if (byte < 0) throw IOException()
                            output.write(byte)
                        } else if (channel.isClosed) break
                        else Thread.sleep(25)
                    }
                    if (channel.exitStatus != 0) throw IOException()
                    output.toString("UTF-8")
                } finally { channel.disconnect() }
            }
        } finally { session.disconnect() }
    }
}
