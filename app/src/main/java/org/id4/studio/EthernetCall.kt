// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import java.io.Closeable
import java.io.IOException

/** Allows cancellation of a single in-flight read-only Ethernet operation. */
internal class EthernetCall : AutoCloseable {
    private val lock = Any()
    private var cancelled = false
    private var currentSocket: Closeable? = null

    fun requireOpen() {
        synchronized(lock) {
            if (cancelled) throw LinkIssue(R.string.bad_link)
        }
    }

    fun <S : Closeable, T> withSocket(socket: S, work: (S) -> T): T {
        val registered = synchronized(lock) {
            if (cancelled || currentSocket != null) false
            else {
                currentSocket = socket
                true
            }
        }
        if (!registered) {
            socket.use { throw LinkIssue(R.string.bad_link) }
        }
        try {
            requireOpen()
            val result = work(socket)
            requireOpen()
            return result
        } catch (failure: IOException) {
            requireOpen()
            throw failure
        } finally {
            val ownsSocket = synchronized(lock) {
                if (currentSocket !== socket) false
                else {
                    currentSocket = null
                    true
                }
            }
            if (ownsSocket) closeSocket(socket)
        }
    }

    override fun close() {
        val socket = synchronized(lock) {
            cancelled = true
            currentSocket.also { currentSocket = null }
        }
        if (socket != null) closeSocket(socket)
    }

    private fun closeSocket(socket: Closeable) {
        try {
            socket.close()
        } catch (_: IOException) {
            // The call stays cancelled even when the OS reports an error on close.
        }
    }
}
