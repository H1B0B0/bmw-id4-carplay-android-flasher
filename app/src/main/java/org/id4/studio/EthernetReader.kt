// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.NetworkCapabilities.*
import android.os.SystemClock
import android.util.Base64
import com.jcraft.jsch.*
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.FilterInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest

internal class LinkIssue(val reason: Int) : IOException()
internal interface Diagnostics {
    fun discover(): String = throw IOException()
    fun identify(gateway: String): EnetIdentity
    fun checkLocalLink()
    fun available()
    fun inspect(pin: String, password: ByteArray)
}

internal class EthernetReader(
    private val cm: ConnectivityManager,
    private val evidence: Evidence,
    private val call: EthernetCall? = null,
    private val manualIdentity: ((Inet4Address) -> android.net.Network?)? = null,
    private val acceptsNetwork: ((android.net.Network) -> Boolean)? = null,
) : Diagnostics {
    private val address = InetAddress.getByAddress(byteArrayOf(169.toByte(), 254.toByte(), 199.toByte(), 99))

    @Suppress("DEPRECATION")
    private fun ethernet(target: InetAddress = address): android.net.Network {
        val wired = cm.allNetworks.filter { cm.getNetworkCapabilities(it)?.hasTransport(TRANSPORT_ETHERNET) == true }
        if (wired.isEmpty()) throw LinkIssue(R.string.no_adapter)
        // An optional screen-owned request must never fall back to another adapter.
        if (acceptsNetwork != null && wired.singleOrNull()?.let(acceptsNetwork) != true)
            throw LinkIssue(R.string.bad_link)
        if (wired.none { n -> cm.getLinkProperties(n)?.linkAddresses?.any { it.address is Inet4Address && it.address.isLinkLocalAddress && it.prefixLength == 16 } == true }) throw LinkIssue(R.string.no_ip)
        return wired.singleOrNull { network ->
        val caps = cm.getNetworkCapabilities(network) ?: return@singleOrNull false
        val link = cm.getLinkProperties(network) ?: return@singleOrNull false
        caps.hasTransport(TRANSPORT_ETHERNET) && caps.hasCapability(NET_CAPABILITY_NOT_VPN) &&
            !caps.hasTransport(TRANSPORT_WIFI) && !caps.hasTransport(TRANSPORT_CELLULAR) &&
            link.linkAddresses.any { it.address is Inet4Address && it.address.isLinkLocalAddress &&
                it.prefixLength == 16 } && link.linkAddresses.none { it.address == target } &&
            link.routes.none { it.isDefaultRoute } &&
            link.routes.any { !it.hasGateway() && it.destination.contains(target) }
        } ?: throw LinkIssue(R.string.bad_link)
    }

    // Discovery is more restrictive than a manually selected endpoint.
    // Reject shared, routed or ambiguous networks and any second wired adapter.
    @Suppress("DEPRECATION")
    private fun isolatedLink(): Pair<android.net.Network, Inet4Address> {
        val network = ethernet()
        if (cm.allNetworks.count {
                cm.getNetworkCapabilities(it)?.hasTransport(TRANSPORT_ETHERNET) == true
            } != 1) throw LinkIssue(R.string.bad_link)
        val caps = cm.getNetworkCapabilities(network) ?: throw LinkIssue(R.string.bad_link)
        val link = cm.getLinkProperties(network) ?: throw LinkIssue(R.string.bad_link)
        val only = link.linkAddresses.singleOrNull { it.address is Inet4Address }
            ?: throw LinkIssue(R.string.bad_link)
        val ip = only.address as Inet4Address
        if (!ip.isLinkLocalAddress || only.prefixLength != 16 ||
            caps.hasCapability(NET_CAPABILITY_INTERNET) || caps.hasTransport(TRANSPORT_VPN) ||
            link.routes.any { it.hasGateway() || it.isDefaultRoute } ||
            link.routes.none { it.destination.prefixLength == 16 && it.destination.contains(ip) })
            throw LinkIssue(R.string.bad_link)
        return network to ip
    }

    override fun discover(): String {
        call?.requireOpen()
        val expected = isolatedLink()
        val (network, local) = expected
        return withDiagnosticSocket(DatagramSocket(null)) { socket ->
            network.bindSocket(socket)
            socket.bind(InetSocketAddress(local, 0))
            socket.broadcast = true
            val candidate = GatewayDiscovery.discover(local, object : GatewayDiscovery.Link {
                override fun send(request: DatagramPacket) {
                    if (isolatedLink() != expected) throw LinkIssue(R.string.bad_link)
                    call?.requireOpen()
                    socket.send(request)
                }

                override fun receive(reply: DatagramPacket, timeoutMs: Int) {
                    call?.requireOpen()
                    socket.soTimeout = timeoutMs
                    socket.receive(reply)
                }
            })
            if (isolatedLink() != expected || ethernet(EnetIdentity.gateway(candidate)) != network)
                throw LinkIssue(R.string.bad_link)
            candidate
        }
    }

    override fun identify(gateway: String): EnetIdentity {
        call?.requireOpen()
        val target = EnetIdentity.gateway(gateway)
        // A manual gateway can use only its explicitly verified, directly attached network.
        // The resolver is never consulted for discovery, the HU, or any other operation.
        fun identityNetwork(): android.net.Network {
            val resolver = manualIdentity ?: return ethernet(target)
            val candidate = resolver(target as Inet4Address) ?: throw LinkIssue(R.string.bad_link)
            if (call == null || acceptsNetwork?.invoke(candidate) != true) throw LinkIssue(R.string.bad_link)
            return candidate
        }
        val network = identityNetwork()
        fun verifyNetwork() {
            if (network != identityNetwork()) throw LinkIssue(R.string.bad_link)
            call?.requireOpen()
        }
        return withDiagnosticSocket(network.socketFactory.createSocket()) { socket ->
            readHeadUnit(socket, target, call, ::verifyNetwork)
        }
    }

    companion object {
        /** The caller owns the socket and revalidates the selected cable before each write. */
        internal fun readHeadUnit(socket: Socket, target: InetAddress, call: EthernetCall?,
                                  verifyNetwork: () -> Unit): EnetIdentity {
            verifyNetwork()
            socket.connect(InetSocketAddress(target, 6801), 3000)
            socket.soTimeout = 2000
            val deadline = SystemClock.elapsedRealtime() + 6500
            val input = object : FilterInputStream(socket.getInputStream()) {
                private fun limit() {
                    call?.requireOpen()
                    if (SystemClock.elapsedRealtime() >= deadline) throw IOException()
                }
                override fun read(): Int { limit(); return super.read() }
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    limit()
                    return super.read(b, off, len)
                }
            }
            val stream = socket.getOutputStream()
            val output = object : OutputStream() {
                override fun write(value: Int) {
                    verifyNetwork()
                    stream.write(value)
                }
                override fun write(bytes: ByteArray, offset: Int, length: Int) {
                    verifyNetwork()
                    stream.write(bytes, offset, length)
                }
                override fun flush() {
                    call?.requireOpen()
                    stream.flush()
                }
            }
            val identity = EnetIdentity.identify(input, output)
            // A lost connection during the optional Evo version read may be reported as a partial identity.
            verifyNetwork()
            return identity
        }
    }

    private fun <S : Closeable, T> withDiagnosticSocket(socket: S, work: (S) -> T): T =
        if (call == null) socket.use(work) else call.withSocket(socket, work)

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
        evidence.route = true
        evidence.ethernet = true
        val library = JSch()
        library.setHostKeyRepository(object : HostKeyRepository {
            override fun check(host: String, key: ByteArray): Int {
                val hash = MessageDigest.getInstance("SHA-256").digest(key)
                val seen = "SHA256:" + Base64.encodeToString(hash, Base64.NO_WRAP or Base64.NO_PADDING)
                evidence.key = host == Probe.HOST && Probe.accepts(pin, seen)
                return if (evidence.key == true) HostKeyRepository.OK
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
            evidence.authenticated = true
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
                    output.toString("UTF-8").also { evidence.record(query, it) }
                } finally { channel.disconnect() }
            }
        } finally { session.disconnect() }
    }
}
