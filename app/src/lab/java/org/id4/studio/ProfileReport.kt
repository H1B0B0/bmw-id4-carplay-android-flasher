// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.util.JsonReader
import android.util.JsonToken
import java.io.InputStream
import java.nio.ByteBuffer
import org.id4.studio.EnetIdentity.Family
import org.id4.studio.Evidence.Reason

/** Only observations survive the bounded import. No file names or vehicle identifiers are retained. */
internal data class ProfileReport(val family: Family, val firmware: String?, val reason: Reason) {
    companion object {
        private val keys = setOf("schema", "summary", "app", "androidApi", "installAllowed", "reason",
            "type", "evidence", "firmware", "ethernet", "route", "sshGreeting", "hostKeyMatched",
            "authenticated", "qnx", "architecture", "freeKiB", "id4DirectoryObserved", "id4PathsObserved",
            "activeHmi", "osSource", "libdceSo1", "acp", "NbtAad4", "NbtCarPlay4", "HWEL", "SWFL",
            "BTLD", "CAFD", "ramMiB", "firmwareHash", "hmiVersion", "videoVersion", "acpVersion",
            "aaVersion", "carPlayVersion")
        private val linkKeys = setOf("networkTransport", "interfaceClass", "ipv4Range",
            "ipv4Prefix", "networkDetail")
        private val extendedKeys = keys + linkKeys

        fun read(input: InputStream): ProfileReport {
            val bytes = ByteArray(16385)
            var size = 0
            while (size < bytes.size) {
                val n = input.read(bytes, size, bytes.size - size)
                if (n == -1) break
                require(n > 0)
                size += n
            }
            require(size in 1 until bytes.size)
            val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, 0, size)).toString()
            val fields = mutableMapOf<String, Any?>()
            JsonReader(text.reader()).use { reader ->
                reader.isLenient = false
                reader.beginObject()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    require(name in extendedKeys && name !in fields)
                    fields[name] = when (reader.peek()) {
                        JsonToken.STRING -> reader.nextString().also { require(it.length <= 512) }
                        JsonToken.BOOLEAN -> reader.nextBoolean()
                        JsonToken.NUMBER -> if (name == "ipv4Prefix") {
                            // JsonReader.nextLong also accepts equivalent decimal and exponent forms.
                            reader.nextString().toIntOrNull()?.takeIf { it in 0..32 }
                                ?: error("Expected an IPv4 prefix length")
                        } else reader.nextLong()
                        JsonToken.NULL -> { reader.nextNull(); null }
                        else -> error("Expected scalar")
                    }
                }
                reader.endObject()
                require(reader.peek() == JsonToken.END_DOCUMENT)
            }
            require(fields.keys == keys || fields.keys == extendedKeys)
            require(fields["schema"] == "id4-compatibility/2")
            if (fields.keys == extendedKeys) {
                require(LinkSummary.Transport.entries.any { it.name == fields["networkTransport"] })
                require(LinkSummary.Iface.entries.any { it.name == fields["interfaceClass"] })
                require(LinkSummary.Range.entries.any { it.name == fields["ipv4Range"] })
                require(fields["ipv4Prefix"] == null || fields["ipv4Prefix"] is Int)
                require(LinkSummary.Detail.entries.any { it.name == fields["networkDetail"] })
            }
            require(fields["installAllowed"] == false && fields["activeHmi"] == null)
            val family = Family.valueOf(fields["type"] as String)
            val reason = Reason.valueOf(fields["reason"] as String)
            val firmware = fields["firmware"] as String?
            val source = fields["evidence"]
            val invalidIpv4 = reason == Reason.IPV4_WRONG_RANGE || reason == Reason.IPV4_WRONG_PREFIX
            if (family != Family.UNKNOWN) require(fields["ethernet"] == true && fields["route"] == true)
            if (invalidIpv4) {
                require(family == Family.UNKNOWN && source == "INSUFFICIENT" &&
                    fields["ethernet"] == true && fields["route"] == false)
            }
            if (source == "UNAUTHENTICATED_ENET" || invalidIpv4) {
                require(listOf("sshGreeting", "hostKeyMatched", "authenticated", "id4PathsObserved",
                    "id4DirectoryObserved", "osSource", "qnx", "architecture", "freeKiB", "libdceSo1",
                    "acp", "NbtAad4", "NbtCarPlay4").all { fields[it] == null })
            }
            if (reason == Reason.NO_IPV4 || reason == Reason.NO_ADAPTER) {
                require(fields["route"] == false && fields["ethernet"] == (reason == Reason.NO_IPV4))
            }
            when (family) {
                Family.CLASSIC -> require(reason == Reason.CLASSIC && firmware == null &&
                    source == "UNAUTHENTICATED_ENET")
                Family.EVO -> {
                    require(firmware == null || Probe.versionField(firmware) == firmware)
                    if (source == "UNAUTHENTICATED_ENET") require(reason == Reason.EVO_UNCONFIRMED)
                    else require(source == "PINNED_SSH_PATHS" && fields["id4PathsObserved"] == true &&
                        fields["id4DirectoryObserved"] == true && fields["osSource"] == "SSH_ENDPOINT" &&
                        fields["sshGreeting"] == true &&
                        fields["hostKeyMatched"] == true && fields["authenticated"] == true &&
                        firmware != null && reason in setOf(Reason.SSH_INCOMPLETE, Reason.FIRMWARE_UNAPPROVED,
                            Reason.HARDWARE_UNPROVEN))
                    if (reason == Reason.HARDWARE_UNPROVEN) require(firmware == Probe.CANDIDATE)
                    if (reason == Reason.FIRMWARE_UNAPPROVED) require(firmware != Probe.CANDIDATE)
                }
                Family.UNKNOWN -> require(firmware == null && source in setOf("INSUFFICIENT", "PARTIAL_SSH",
                    "PINNED_SSH_PATHS") && reason !in setOf(Reason.CLASSIC, Reason.EVO_UNCONFIRMED,
                    Reason.FIRMWARE_UNAPPROVED, Reason.HARDWARE_UNPROVEN))
            }
            return ProfileReport(family, firmware, reason)
        }
    }
}
