package org.id4.studio

import org.json.JSONObject

/** Coarse link observations. The report never needs an address or interface name. */
internal data class LinkSummary(
    val transport: Transport,
    val iface: Iface,
    val range: Range,
    val prefix: Int?,
    val detail: Detail,
) {
    enum class Transport { ETHERNET, TETHER_CANDIDATE, UNKNOWN, CELLULAR }
    enum class Iface { ETH, USB, OTHER, UNKNOWN }
    enum class Range { LINK_LOCAL, PRIVATE_192, PRIVATE_172, PRIVATE_10, OTHER, NONE, MULTIPLE }
    enum class Detail { DIRECT_ONLY, PREFIX, NO_ADDRESS, AMBIGUOUS, ISOLATION, ROUTE, BIND, CHANGED,
        NO_REPLY, UNREADABLE, READY, UNKNOWN, CABLE_AMBIGUOUS, CABLE_ADDRESS, OTHER_INTERFACE,
        OTHER_NETWORK, CABLE_ROUTE, OVERLAP, PIN_FAILED, NET_METADATA, NET_VPN, NET_TRANSPORT,
        NET_DUPLICATE, NET_ETH_INTERNET, NET_MODEM, NET_MOBILE_ADDRESS, NET_MOBILE_MISMATCH,
        NET_MOBILE_ROUTE, NET_BOUND, NET_DEFAULT, CELLULAR_INTERFACE,
        NET_ETH_VALIDATED, NET_ETH_LOCAL_VALIDATED, NET_ETH_CAPTIVE_PORTAL, NET_ETH_BOTH,
        LOCAL_ROUTE_VERIFIED, PIN_DENIED, PIN_INTERFACE, PIN_UNSUPPORTED, PIN_DESCRIPTOR, PIN_TIMEOUT }

    init {
        require(prefix == null || prefix in 0..32)
    }
}

/** Never persist command output, exception strings or connection identifiers. */
internal class Evidence {
    enum class Reason { NO_ADAPTER, NO_IPV4, IPV4_WRONG_RANGE, IPV4_WRONG_PREFIX, ROUTE, ENET_UNKNOWN,
        SSH_UNAVAILABLE, SSH_INCOMPLETE, CLASSIC, EVO_UNCONFIRMED, FIRMWARE_UNAPPROVED, HARDWARE_UNPROVEN }
    var reason: Reason? = null
    var ethernet: Boolean? = null
    var route: Boolean? = null
    internal var linkSummary: LinkSummary? = null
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
            Probe.Query.VERSION -> version = Probe.versionField(value)
            Probe.Query.SPACE -> {
                val row = value.lineSequence().map { it.trim().split(Regex("\\s+")) }
                    .singleOrNull { it.size == 6 && it.last() == "/fs/sda1" }
                freeKiB = row?.get(3)?.toLongOrNull()?.takeIf { it in 0..1_000_000_000L }
            }
            else -> {}
        }
        observed.add(q)
    }

    val pathsObserved: Boolean get() = authenticated == true && key == true &&
        observed.containsAll(listOf(Probe.Query.ROOT,Probe.Query.EVO,Probe.Query.ID4,
            Probe.Query.USER_DATA,Probe.Query.OS))

    val observedVersion: String? get() = Probe.versionField(version)?.takeIf {
        if (authenticated == true || key != null)
            pathsObserved && Probe.Query.VERSION in observed
        else family == EnetIdentity.Family.EVO
    }

    fun json(app: String, api: Int, french: Boolean): String {
        val code = requireNotNull(reason)
        val verified = authenticated == true && key == true
        val fw = observedVersion
        val unit = when {
            pathsObserved && fw != null -> EnetIdentity.Family.EVO.name
            key != null || authenticated != null -> EnetIdentity.Family.UNKNOWN.name
            else -> family.name
        }
        val source = when {
            pathsObserved -> "PINNED_SSH_PATHS"
            verified -> "PARTIAL_SSH"
            family != EnetIdentity.Family.UNKNOWN -> "UNAUTHENTICATED_ENET"
            else -> "INSUFFICIENT"
        }
        val summary = (if (french) "Installation refusée" else "Installation refused") +
            " · $unit · " + (fw ?: if (french) "inconnu" else "unknown") + " · $code"
        return JSONObject().apply {
            fun add(k: String, v: Any?) { put(k, v ?: JSONObject.NULL) }
            add("schema", "id4-compatibility/2")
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
            linkSummary?.let { link ->
                add("networkTransport", link.transport.name)
                add("interfaceClass", link.iface.name)
                add("ipv4Range", link.range.name)
                add("ipv4Prefix", link.prefix)
                add("networkDetail", link.detail.name)
            }
            add("sshGreeting", greeting)
            add("hostKeyMatched", key)
            add("authenticated", authenticated)
            add("qnx", qnx)
            add("architecture", architecture)
            add("freeKiB", freeKiB)
            add("id4DirectoryObserved", true.takeIf { verified && Probe.Query.ID4 in observed })
            add("id4PathsObserved", true.takeIf { pathsObserved })
            add("activeHmi", null)
            add("osSource", "SSH_ENDPOINT".takeIf { verified && Probe.Query.OS in observed })
            add("libdceSo1", true.takeIf { Probe.Query.VIDEO in observed })
            add("acp", true.takeIf { Probe.Query.ACP in observed })
            add("NbtAad4", true.takeIf { Probe.Query.AA_DIR in observed })
            add("NbtCarPlay4", true.takeIf { Probe.Query.CP_DIR in observed })
            for (name in listOf("HWEL","SWFL","BTLD","CAFD","ramMiB","firmwareHash",
                "hmiVersion","videoVersion","acpVersion","aaVersion","carPlayVersion")) add(name, null)
        }.toString(2)
    }
}
