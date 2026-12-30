// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.net.Inet4Address
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

internal object EthernetWait {
    private const val RECHECK_MS = 250L

    @Throws(InterruptedException::class)
    fun settle(
        cm: ConnectivityManager,
        waitForAdapter: Boolean,
        timeoutMs: Long = 3000L,
        expected: Network? = null,
    ): Network? = settle(ConnectivityObserver(cm), waitForAdapter, timeoutMs, expected) {
        TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
    }

    internal interface Observer<N : Any> {
        fun register(): Boolean
        fun unregister()
        fun ethernetNetworks(): List<N>
        fun waitingForLink(network: N): Boolean

        @Throws(InterruptedException::class)
        fun awaitChange(timeoutMs: Long)
    }

    internal fun <N : Any> settle(
        observer: Observer<N>,
        waitForAdapter: Boolean,
        timeoutMs: Long,
        expected: N? = null,
        elapsedMs: () -> Long,
    ): N? {
        val started = elapsedMs()
        val registered = observer.register()
        try {
            var observed: N? = null
            while (true) {
                if (Thread.interrupted()) throw InterruptedException("Ethernet observation interrupted")
                val networks = observer.ethernetNetworks()
                if (networks.size > 1) throw LinkIssue(R.string.bad_link)
                val current = networks.singleOrNull()
                if (expected != null && current != null && current != expected) throw LinkIssue(R.string.bad_link)
                if (observed != null && observed != current) throw LinkIssue(R.string.bad_link)

                if (current == null) {
                    if (!waitForAdapter) return null
                } else {
                    observed = current
                    if (!observer.waitingForLink(current)) return current
                }

                val remaining = timeoutMs.coerceAtLeast(0L) - (elapsedMs() - started)
                if (remaining <= 0L) return observed
                observer.awaitChange(minOf(RECHECK_MS, remaining))
            }
        } finally {
            if (registered) observer.unregister()
        }
    }

    internal fun waitingForIpv4(addresses: List<LinkAddress>, directRoute: () -> Boolean): Boolean {
        val ipv4 = addresses.filter { it.address is Inet4Address }
        if (ipv4.isEmpty()) return true
        val address = ipv4.singleOrNull() ?: return false
        val bytes = address.address.address
        val isLinkLocal = address.address.isLinkLocalAddress && (bytes[2].toInt() and 0xff) in 1..254
        return isLinkLocal && address.prefixLength == 16 && !directRoute()
    }

    private class ConnectivityObserver(private val cm: ConnectivityManager) : Observer<Network> {
        // A single pending signal is enough because the worker rereads the full local state.
        private val changed = ArrayBlockingQueue<Unit>(1)
        private val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                changed.offer(Unit)
            }

            override fun onLost(network: Network) {
                changed.offer(Unit)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                changed.offer(Unit)
            }

            override fun onLinkPropertiesChanged(network: Network, properties: android.net.LinkProperties) {
                changed.offer(Unit)
            }
        }

        override fun register(): Boolean {
            val request = NetworkRequest.Builder()
                .clearCapabilities()
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build()
            return try {
                cm.registerNetworkCallback(request, callback)
                true
            } catch (_: RuntimeException) {
                // Periodic reads still work if registering an observer is unavailable.
                false
            }
        }

        override fun unregister() {
            try {
                cm.unregisterNetworkCallback(callback)
            } catch (_: RuntimeException) {
                // Preserve the observation result if the system has already removed the callback.
            }
        }

        @Suppress("DEPRECATION")
        override fun ethernetNetworks(): List<Network> = cm.allNetworks.filter { network ->
            cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        }

        override fun waitingForLink(network: Network): Boolean {
            val properties = cm.getLinkProperties(network) ?: return true
            return waitingForIpv4(properties.linkAddresses) {
                properties.routes.any { route ->
                    val destination = route.destination
                    !route.hasGateway() && destination.prefixLength == 16 &&
                        destination.address.hostAddress == "169.254.0.0"
                }
            }
        }

        override fun awaitChange(timeoutMs: Long) {
            changed.poll(timeoutMs, TimeUnit.MILLISECONDS)
        }
    }
}
