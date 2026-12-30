// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.Context
import android.content.ContextWrapper
import android.hardware.usb.UsbConstants.USB_CLASS_CDC_DATA
import android.hardware.usb.UsbConstants.USB_CLASS_COMM
import android.hardware.usb.UsbConstants.USB_CLASS_VENDOR_SPEC
import android.hardware.usb.UsbConstants.USB_CLASS_WIRELESS_CONTROLLER
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UsbLinkHintTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val usb get() = requireNotNull(context.getSystemService(UsbManager::class.java))

    @Test fun noEnumeratedPeripherals() {
        assertEquals(R.string.usb_hint_none, UsbLinkHint.message(context))
    }

    @Test fun unavailableUsbService() {
        val noService = object : ContextWrapper(context) {
            override fun getSystemService(name: String): Any? =
                if (name == USB_SERVICE) null else super.getSystemService(name)
        }
        val blockedService = object : ContextWrapper(context) {
            override fun getSystemService(name: String): Any? {
                if (name == USB_SERVICE) throw SecurityException()
                return super.getSystemService(name)
            }
        }
        assertEquals(R.string.usb_hint_unavailable, UsbLinkHint.message(noService))
        assertEquals(R.string.usb_hint_unavailable, UsbLinkHint.message(blockedService))
    }

    @Test fun ecmNcmAndRndisAreVisibleWithoutDevicePermission() {
        val interfaces = listOf(
            descriptor(USB_CLASS_COMM, 0x06, 0x00),
            descriptor(USB_CLASS_COMM, 0x0d, 0x00),
            descriptor(USB_CLASS_COMM, 0x02, 0xff),
            descriptor(USB_CLASS_WIRELESS_CONTROLLER, 0x01, 0x03)
        )
        for (network in interfaces) {
            withAttached(descriptor(USB_CLASS_VENDOR_SPEC, 0x00, 0x00), network) {
                assertEquals(R.string.usb_hint_network, UsbLinkHint.message(context))
            }
        }
    }

    @Test fun serialWirelessAndVendorSpecificDescriptorsDoNotProveNetworking() {
        withAttached(
            descriptor(USB_CLASS_COMM, 0x02, 0x01),
            descriptor(USB_CLASS_WIRELESS_CONTROLLER, 0x01, 0x01),
            descriptor(USB_CLASS_VENDOR_SPEC, 0x06, 0x00),
            descriptor(USB_CLASS_CDC_DATA, 0x00, 0x00)
        ) {
            assertEquals(R.string.usb_hint_unknown, UsbLinkHint.message(context))
        }
    }

    private fun descriptor(type: Int, subtype: Int, protocol: Int): UsbInterface =
        ReflectionHelpers.newInstance(UsbInterface::class.java).also {
            ReflectionHelpers.setField(it, "mClass", type)
            ReflectionHelpers.setField(it, "mSubclass", subtype)
            ReflectionHelpers.setField(it, "mProtocol", protocol)
        }

    private fun withAttached(vararg interfaces: UsbInterface, check: () -> Unit) {
        val device = ReflectionHelpers.newInstance(UsbDevice::class.java)
        ReflectionHelpers.setField(device, "mName", "/dev/bus/usb/001/001")
        ReflectionHelpers.setField(device, "mInterfaces", interfaces)
        val shadow = shadowOf(usb)
        shadow.addOrUpdateUsbDevice(device, false)
        try {
            assertFalse(usb.hasPermission(device))
            check()
            assertFalse(usb.hasPermission(device))
        } finally {
            shadow.removeUsbDevice(device)
        }
    }
}
