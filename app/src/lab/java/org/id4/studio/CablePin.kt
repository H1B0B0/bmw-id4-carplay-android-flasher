// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import java.net.DatagramSocket
import java.net.Socket

/** Constrain one new socket, never the Android process or the rest of the phone. */
internal object CablePin {
    // Linux UAPI asm-generic/socket.h, on all supported Android ABIs. Older or
    // restricted kernels can refuse this option. Never retry an unpinned socket.
    private const val SO_BINDTOIFINDEX = 62

    fun apply(cable: CableInterface, socket: Any) {
        fun verifyIndex() {
            // Some kernels accept even a nonexistent positive index in setsockopt.
            if (cable.index <= 0 || Os.if_nametoindex(cable.name) != cable.index ||
                Os.if_indextoname(cable.index) != cable.name) throw LinkIssue(R.string.cable_pin_interface)
        }
        verifyIndex()
        val duplicate = when (socket) {
            is DatagramSocket -> ParcelFileDescriptor.fromDatagramSocket(socket)
            is Socket -> ParcelFileDescriptor.fromSocket(socket)
            else -> error("Expected an IP socket")
        }
        (duplicate ?: throw LinkIssue(R.string.cable_pin_descriptor)).use {
            if (!it.fileDescriptor.valid()) throw LinkIssue(R.string.cable_pin_descriptor)
            Os.setsockoptInt(it.fileDescriptor, OsConstants.SOL_SOCKET, SO_BINDTOIFINDEX, cable.index)
        }
        verifyIndex()
    }
}
