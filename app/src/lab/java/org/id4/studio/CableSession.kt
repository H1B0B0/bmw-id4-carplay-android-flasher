// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.os.SystemClock
import android.system.ErrnoException
import android.system.OsConstants
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket

/** One tap checks the local link. Only the two subsequent explicit actions may transmit. */
internal interface CablePort {
    fun check(call: EthernetCall): CableInterface?
    fun privateCablePresent(): Boolean
    fun isolationDetail(): LinkSummary.Detail = LinkSummary.Detail.ISOLATION
    fun discover(call: EthernetCall, cable: CableInterface): Inet4Address
    fun identify(call: EthernetCall, cable: CableInterface, gateway: Inet4Address): EnetIdentity
}

internal class CableSession(
    private val cm: ConnectivityManager,
    snapshot: (() -> CableInterface?)? = null,
    private val datagram: () -> DatagramSocket = { DatagramSocket(null) },
    private val stream: () -> Socket = { Socket() },
    private val pin: (CableInterface, Any) -> Unit = CablePin::apply,
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val pause: (Long) -> Unit = Thread::sleep,
    private val waitForPin: Boolean = true,
    private val waiting: (Int) -> Unit = {},
) : CablePort {
    private class PinNotReady : Exception()

    private companion object {
        const val PIN_LIMIT_MS = 20_000L
    }

    private var rejection = LinkSummary.Detail.ISOLATION
    private val snapshot = snapshot ?: {
        CableInterface.inspectWithReason(cm) { rejection = it }
    }

    override fun isolationDetail() = rejection
    override fun privateCablePresent() = CableInterface.privateCablePresent()

    private fun constrain(cable: CableInterface, socket: Any, localCheck: Boolean = false) {
        if (!cable.pinRequired) return
        try {
            pin(cable, socket)
        } catch (issue: LinkIssue) {
            throw issue
        } catch (error: ErrnoException) {
            // Only a temporary failure during the local check can be retried.
            // No call to discover() or identify() ever retries or changes interface.
            throw when (error.errno) {
                OsConstants.EINTR, OsConstants.EAGAIN ->
                    if (localCheck && waitForPin) PinNotReady() else LinkIssue(R.string.cable_pin)
                OsConstants.EACCES, OsConstants.EPERM -> LinkIssue(R.string.cable_pin_denied)
                OsConstants.ENOPROTOOPT, OsConstants.EOPNOTSUPP, OsConstants.ENOSYS ->
                    LinkIssue(R.string.cable_pin_unsupported)
                OsConstants.ENODEV, OsConstants.ENXIO -> LinkIssue(R.string.cable_pin_interface)
                OsConstants.EBADF -> LinkIssue(R.string.cable_pin_descriptor)
                else -> LinkIssue(R.string.cable_pin)
            }
        } catch (_: SecurityException) {
            throw LinkIssue(R.string.cable_pin_denied)
        } catch (_: Exception) {
            throw LinkIssue(R.string.cable_pin)
        }
    }

    private fun verify(call: EthernetCall, cable: CableInterface) {
        call.requireOpen()
        if (snapshot() != cable) throw LinkIssue(R.string.cable_changed)
        call.requireOpen()
    }

    override fun check(call: EthernetCall): CableInterface? {
        call.requireOpen()
        val cable = snapshot() ?: return null
        val deadline = now() + PIN_LIMIT_MS
        while (true) {
            try {
                return checkOnce(call, cable)
            } catch (_: PinNotReady) {
                // withSocket has closed the old socket. Pinning never falls back to
                // an unbound socket, even while Android is configuring Ethernet.
                verify(call, cable)
                val remaining = deadline - now()
                if (remaining <= 0) throw LinkIssue(R.string.cable_pin_timeout)
                waiting(((remaining + 999) / 1000).toInt())
                val next = minOf(deadline, now() + 1_000L)
                while (true) {
                    call.requireOpen()
                    val delay = next - now()
                    if (delay <= 0) break
                    try {
                        pause(minOf(100L, delay))
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw LinkIssue(R.string.cable_changed)
                    }
                }
                verify(call, cable)
                if (now() >= deadline) throw LinkIssue(R.string.cable_pin_timeout)
            }
        }
    }

    private fun checkOnce(call: EthernetCall, cable: CableInterface): CableInterface =
        call.withSocket(datagram()) { socket ->
            bind(call, cable, socket, localCheck = true)
            if (cable.pinRequired) {
                // Ask the kernel to resolve the actual directed broadcast on this
                // disposable UDP socket. No send, no DNS, no discovery packet.
                try {
                    socket.broadcast = true
                    socket.connect(InetSocketAddress(cable.broadcast, GatewayDiscovery.PORT))
                    check(socket.isConnected && socket.localAddress == cable.local &&
                        socket.inetAddress == cable.broadcast)
                } catch (_: Exception) {
                    throw LinkIssue(R.string.cable_route)
                }
                verify(call, cable)
            }
            cable
        }

    private fun bind(call: EthernetCall, cable: CableInterface, socket: DatagramSocket, localCheck: Boolean = false) {
        verify(call, cable)
        cable.network?.bindSocket(socket)
        // Android can expose the downstream port only as a NetworkInterface.
        // Never use a wildcard source, the default Internet network or a fallback socket.
        socket.bind(InetSocketAddress(cable.local, 0))
        if (socket.localAddress != cable.local || socket.isConnected) throw LinkIssue(R.string.cable_bind)
        constrain(cable, socket, localCheck)
        verify(call, cable)
    }

    override fun discover(call: EthernetCall, cable: CableInterface): Inet4Address {
        if (cable.localOnly) throw LinkIssue(R.string.cable_isolate)
        return call.withSocket(datagram()) { socket ->
            bind(call, cable, socket)
            socket.broadcast = true
            val target = GatewayDiscovery.discoverCable(cable.local, cable.broadcast, object : GatewayDiscovery.Link {
                override fun send(request: DatagramPacket) {
                    verify(call, cable)
                    if (socket.localAddress != cable.local || request.address != cable.broadcast)
                        throw LinkIssue(R.string.cable_changed)
                    socket.send(request)
                }
                override fun receive(reply: DatagramPacket, timeoutMs: Int) {
                    call.requireOpen()
                    socket.soTimeout = timeoutMs
                    socket.receive(reply)
                }
            })
            verify(call, cable)
            if (!cable.accepts(target)) throw LinkIssue(R.string.cable_changed)
            target
        }
    }

    override fun identify(call: EthernetCall, cable: CableInterface, gateway: Inet4Address): EnetIdentity {
        if (!cable.accepts(gateway)) throw LinkIssue(R.string.cable_changed)
        verify(call, cable)
        return call.withSocket(stream()) { socket ->
            cable.network?.bindSocket(socket)
            socket.bind(InetSocketAddress(cable.local, 0))
            if (socket.localAddress != cable.local || socket.isConnected) throw LinkIssue(R.string.cable_bind)
            constrain(cable, socket)
            EthernetReader.readHeadUnit(socket, gateway, call) {
                verify(call, cable)
                if (socket.localAddress != cable.local || (socket.isConnected && socket.inetAddress != gateway))
                    throw LinkIssue(R.string.cable_changed)
            }
        }
    }
}
