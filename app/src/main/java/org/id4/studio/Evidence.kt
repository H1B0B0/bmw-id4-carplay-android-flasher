package org.id4.studio

import org.json.JSONObject

/** Never persist command output, exception strings or connection identifiers. */
internal class Evidence {
    enum class Reason { NO_ADAPTER, NO_IPV4, ROUTE, ENET_UNKNOWN, SSH_UNAVAILABLE,
        SSH_INCOMPLETE, CLASSIC, EVO_UNCONFIRMED, FIRMWARE_UNAPPROVED, HARDWARE_UNPROVEN }
    var reason: Reason? = null
    var ethernet: Boolean? = null
    var route: Boolean? = null
    var greeting: Boolean? = null
    var key: Boolean? = null
    var authenticated: Boolean? = null
    var family = EnetIdentity.Family.UNKNOWN
    var version: String? = null
    private var architecture: String? = null
    private var qnx: String? = null
    private var freeKiB: Long? = null
    private val observed = mutableSetOf<Probe.Query>()

    fun record(q: Probe.Query, value: String) {
        when (q) {
            Probe.Query.OS -> {
                if (!value.startsWith("QNX ")) return
                val words = value.split(Regex("\\s+"))
                qnx = words.getOrNull(2)?.takeIf { it.matches(Regex("""[0-9]{1,2}\.[0-9]{1,2}(?:\.[0-9]{1,2})?""")) }
                architecture = words.lastOrNull {
                    it in setOf("armle", "armv7", "armv7le", "aarch64", "x86", "x86_64")
                }
            }
            Probe.Query.VERSION -> version = Regex("""\bNBT\w+\b""").findAll(value).toList().singleOrNull()?.value
                ?.takeIf { firmware(it) }
            Probe.Query.SPACE -> {
                val row = value.lineSequence().map { it.trim().split(Regex("\\s+")) }
                    .singleOrNull { it.size == 6 && it.last() == "/fs/sda1" }
                freeKiB = row?.get(3)?.toLongOrNull()?.takeIf { it in 0..1_000_000_000L }
            }
            else -> {}
        }
        observed.add(q)
    }

    private fun firmware(s: String) = Regex("NBTevo_[A-Z][0-9]{5}[A-Z]").matches(s)

    fun json(app: String, api: Int, french: Boolean): String {
        val code = requireNotNull(reason)
        val verified = authenticated == true && key == true
        val id4 = verified && observed.containsAll(listOf(Probe.Query.EVO, Probe.Query.ID4,
            Probe.Query.USER_DATA, Probe.Query.OS))
        val unit = if (id4) "NBT_EVO_ID4" else family.name
        val fw = version?.takeIf { firmware(it) }
        val source = when {
            id4 -> "PINNED_SSH_PATHS"
            verified -> "PARTIAL_SSH"
            family != EnetIdentity.Family.UNKNOWN -> "UNAUTHENTICATED_ENET"
            else -> "INSUFFICIENT"
        }
        val summary = (if (french) "Installation refusée" else "Installation refused") +
            " · $unit · " + (fw ?: if (french) "inconnu" else "unknown") + " · $code"
        return JSONObject().apply {
            fun add(k: String, v: Any?) { put(k, v ?: JSONObject.NULL) }
            add("schema", "id4-compatibility/1")
            add("summary", summary)
            add("app", app.takeIf { it.matches(Regex("""\d{1,2}\.\d{1,2}\.\d{1,3}(-beta\.\d{1,2})?(-lab)?""")) })
            add("androidApi", api)
            add("installAllowed", false)
            add("reason", code.name)
            add("type", unit)
            add("evidence", source)
            add("firmware", fw)
            add("ethernet", ethernet)
            add("route", route)
            add("sshGreeting", greeting)
            add("hostKeyMatched", key)
            add("authenticated", authenticated)
            add("qnx", qnx)
            add("architecture", architecture)
            add("freeKiB", freeKiB)
            add("id4Hmi", true.takeIf { Probe.Query.ID4 in observed })
            add("libdceSo1", true.takeIf { Probe.Query.VIDEO in observed })
            add("acp", true.takeIf { Probe.Query.ACP in observed })
            add("NbtAad4", true.takeIf { Probe.Query.AA_DIR in observed })
            add("NbtCarPlay4", true.takeIf { Probe.Query.CP_DIR in observed })
            for (name in listOf("HWEL","SWFL","BTLD","CAFD","ramMiB","firmwareHash",
                "hmiVersion","videoVersion","acpVersion","aaVersion","carPlayVersion")) add(name, null)
        }.toString(2)
    }
}
