// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.util.JsonReader
import android.util.JsonToken
import java.io.InputStream
import java.nio.ByteBuffer
import org.id4.studio.EnetIdentity.Family
import org.id4.studio.Evidence.Reason
import org.json.JSONObject

/** A screen reference is a declaration, never an observed firmware or a diagnostic result. */
internal data class ProfileReport(
    val family: Family,
    val firmware: String?,
    val reason: Reason?,
    val link: LinkSummary? = null,
    val ethernet: Boolean? = null,
    val route: Boolean? = null,
    val screenReference: String? = null,
    val origin: Origin? = null
) {
    /** Null for a new local observation. An import always has an origin, even if metadata is absent. */
    data class Origin(val app: String?, val api: Int?, val canAnnotate: Boolean = true)

    fun withReference(input: String): ProfileReport? {
        val tag = normalize(input) ?: return null
        if (firmware != null || reason !in screenReasons || origin?.canAnnotate == false ||
            (reason == Reason.ROUTE && route == true) ||
            UnitProfiles.resolve(family, tag) == HeadProfile.CONFLICT) return null
        return copy(screenReference = tag)
    }

    /** Rebuild from typed observations. Never replay untrusted text, identifiers or raw JSON. */
    fun annotatedJson(app: String, api: Int, french: Boolean): String {
        val tag = requireNotNull(screenReference)
        require(withReference(tag) == this)
        val code = reason
        val json = if (code != null) {
            val observation = Evidence().also {
                it.family = family
                it.reason = code
                it.ethernet = ethernet
                it.route = route
                it.linkSummary = link
            }
            JSONObject(observation.json(app, api, french))
        } else {
            require(family == Family.UNKNOWN && link == null && ethernet == null && route == null)
            JSONObject().apply {
                keys.forEach { put(it, JSONObject.NULL) }
                put("schema", "id4-compatibility/2")
                put("app", app.takeIf { appName.matches(it) } ?: JSONObject.NULL)
                put("androidApi", api)
                put("installAllowed", false)
                put("reason", "SCREEN_ONLY")
                put("type", Family.UNKNOWN.name)
                put("evidence", "INSUFFICIENT")
            }
        }
        origin?.let {
            json.put("app", it.app ?: JSONObject.NULL)
            json.put("androidApi", it.api ?: JSONObject.NULL)
        }
        val status = when {
            code == null -> if (french) "Sans diagnostic réseau" else "No network diagnostic"
            family != Family.UNKNOWN -> if (french) "Famille lue par ENET · $family" else "Family read over ENET · $family"
            else -> if (french) "Poste non identifié · $code" else "Unit not identified · $code"
        }
        json.put("summary", status + if (french) " · Référence saisie · Installation indisponible"
            else " · Entered reference · Installation unavailable")
        json.put("screenReference", tag)
        return json.toString(2)
    }

    companion object {
        private val appName = Regex("""\d{1,2}\.\d{1,2}\.\d{1,3}(-beta\.\d{1,2})?(-lab)?""")
        private val screenReasons = setOf(null, Reason.CLASSIC, Reason.EVO_UNCONFIRMED, Reason.NO_ADAPTER,
            Reason.NO_IPV4, Reason.IPV4_WRONG_RANGE, Reason.IPV4_WRONG_PREFIX, Reason.ROUTE, Reason.ENET_UNKNOWN)
        private val screenTag = Regex("NBT(EVO)?_[A-Z][0-9]{5}[A-Z]")
        fun normalize(text: String): String? {
            if (text.length > 32 || text.any { it.code !in 32..126 }) return null
            val upper = text.trim(' ').uppercase(java.util.Locale.ROOT)
            if (!screenTag.matches(upper)) return null
            return upper.replaceFirst("NBTEVO_", "NBTevo_")
        }

        fun observed(value: Evidence) = ProfileReport(value.family, value.observedVersion,
            requireNotNull(value.reason), value.linkSummary, value.ethernet, value.route)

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
                    require((name in extendedKeys || name == "screenReference") && name !in fields)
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
            val screen = if ("screenReference" in fields) {
                (fields.remove("screenReference") as? String)?.also { require(normalize(it) == it) }
                    ?: error("Invalid screen reference")
            } else null
            require(fields.keys == keys || fields.keys == extendedKeys)
            require(fields["schema"] == "id4-compatibility/2")
            val link = if (fields.keys == extendedKeys) {
                require(LinkSummary.Transport.entries.any { it.name == fields["networkTransport"] })
                require(LinkSummary.Iface.entries.any { it.name == fields["interfaceClass"] })
                require(LinkSummary.Range.entries.any { it.name == fields["ipv4Range"] })
                require(fields["ipv4Prefix"] == null || fields["ipv4Prefix"] is Int)
                require(LinkSummary.Detail.entries.any { it.name == fields["networkDetail"] })
                LinkSummary(LinkSummary.Transport.valueOf(fields["networkTransport"] as String),
                    LinkSummary.Iface.valueOf(fields["interfaceClass"] as String),
                    LinkSummary.Range.valueOf(fields["ipv4Range"] as String), fields["ipv4Prefix"] as Int?,
                    LinkSummary.Detail.valueOf(fields["networkDetail"] as String))
            } else null
            require(fields["installAllowed"] == false && fields["activeHmi"] == null)
            val family = Family.valueOf(fields["type"] as String)
            val source = fields["evidence"]
            val origin = Origin((fields["app"] as? String)?.takeIf(appName::matches),
                (fields["androidApi"] as? Long)?.takeIf { it in 1L..99L }?.toInt(),
                source == "INSUFFICIENT" || source == "UNAUTHENTICATED_ENET")
            if (fields["reason"] == "SCREEN_ONLY") {
                require(screen != null && family == Family.UNKNOWN && fields["evidence"] == "INSUFFICIENT" && link == null)
                val metadata = setOf("schema", "summary", "app", "androidApi", "installAllowed", "reason", "type", "evidence")
                require((keys - metadata).all { fields[it] == null })
                return ProfileReport(family, null, null, screenReference = screen, origin = origin)
            }
            val reason = Reason.valueOf(fields["reason"] as String)
            val firmware = fields["firmware"] as String?
            if (reason == Reason.ROUTE) require(fields["route"] != true)
            if (link?.detail == LinkSummary.Detail.LOCAL_ROUTE_VERIFIED) {
                require(reason == Reason.ENET_UNKNOWN && source == "INSUFFICIENT" && family == Family.UNKNOWN &&
                    fields["ethernet"] == true && fields["route"] == true &&
                    link.transport == LinkSummary.Transport.TETHER_CANDIDATE && link.iface == LinkSummary.Iface.ETH &&
                    link.prefix == 24 && link.range in setOf(LinkSummary.Range.PRIVATE_10,
                        LinkSummary.Range.PRIVATE_172, LinkSummary.Range.PRIVATE_192))
            }
            val invalidIpv4 = reason == Reason.IPV4_WRONG_RANGE || reason == Reason.IPV4_WRONG_PREFIX
            if (family != Family.UNKNOWN) require(fields["ethernet"] == true && fields["route"] == true)
            if (invalidIpv4) {
                require(family == Family.UNKNOWN && source == "INSUFFICIENT" &&
                    fields["ethernet"] == true && fields["route"] == false)
            }
            if (source == "UNAUTHENTICATED_ENET" || invalidIpv4 || link?.detail == LinkSummary.Detail.LOCAL_ROUTE_VERIFIED) {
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
            val observation = ProfileReport(family, firmware, reason, link, fields["ethernet"] as Boolean?,
                fields["route"] as Boolean?, origin = origin)
            if (screen == null) return observation
            require(source == "INSUFFICIENT" || source == "UNAUTHENTICATED_ENET")
            require(fields.filterKeys { it !in linkKeys && it !in setOf("schema", "summary", "app", "androidApi",
                "installAllowed", "reason", "type", "evidence", "ethernet", "route") }.values.all { it == null })
            return requireNotNull(observation.withReference(screen))
        }
    }
}
