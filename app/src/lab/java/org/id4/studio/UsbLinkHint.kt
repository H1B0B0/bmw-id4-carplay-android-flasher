// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.Context
import android.hardware.usb.UsbConstants.USB_CLASS_COMM
import android.hardware.usb.UsbConstants.USB_CLASS_WIRELESS_CONTROLLER
import android.hardware.usb.UsbManager

/** Uses the USB interface descriptors Android has already enumerated. */
internal object UsbLinkHint {
    fun message(context: Context): Int {
        return try {
            val usb = context.getSystemService(UsbManager::class.java)
                ?: return R.string.usb_hint_unavailable
            val devices = usb.deviceList.values
            if (devices.isEmpty()) return R.string.usb_hint_none
            val networkInterface = devices.any { device ->
                (0 until device.interfaceCount).any { index ->
                    val descriptor = device.getInterface(index)
                    isNetworkInterface(
                        descriptor.interfaceClass,
                        descriptor.interfaceSubclass,
                        descriptor.interfaceProtocol
                    )
                }
            }
            if (networkInterface) R.string.usb_hint_network else R.string.usb_hint_unknown
        } catch (_: SecurityException) {
            R.string.usb_hint_unavailable
        }
    }

    // CDC subclass numbers and generic RNDIS interface matches are documented by Linux:
    // include/uapi/linux/usb/cdc.h and drivers/net/usb/rndis_host.c.
    private fun isNetworkInterface(type: Int, subtype: Int, protocol: Int): Boolean = when (type) {
        USB_CLASS_COMM -> subtype == 0x06 || subtype == 0x0d ||
            (subtype == 0x02 && protocol == 0xff)
        USB_CLASS_WIRELESS_CONTROLLER -> subtype == 0x01 && protocol == 0x03
        else -> false
    }
}
