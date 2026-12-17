package com.duospace.filemanager.share

import java.net.Inet4Address
import java.net.NetworkInterface

/** An address the laptop can type into its browser, with where it comes from. */
data class ShareAddress(val host: String, val label: String)

object NetworkAddresses {
    /**
     * Private IPv4 addresses on WiFi, the phone's own hotspot, USB tethering or Ethernet.
     * Mobile data and VPN interfaces are left out: a laptop cannot reach the phone there.
     */
    fun list(): List<ShareAddress> {
        val result = mutableListOf<Pair<Int, ShareAddress>>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList() }.getOrNull().orEmpty()
        for (nif in interfaces) {
            val up = runCatching { nif.isUp && !nif.isLoopback }.getOrDefault(false)
            if (!up) continue
            val name = nif.name.lowercase()
            if (EXCLUDED.any { name.startsWith(it) }) continue
            val (rank, label) = classify(name)
            for (addr in nif.inetAddresses.toList()) {
                if (addr is Inet4Address && addr.isSiteLocalAddress) {
                    result += rank to ShareAddress(addr.hostAddress ?: continue, label)
                }
            }
        }
        return result.sortedBy { it.first }.map { it.second }.distinctBy { it.host }
    }

    fun classify(interfaceName: String): Pair<Int, String> {
        val n = interfaceName.lowercase()
        return when {
            n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("softap") -> 1 to "Hotspot HP"
            n.startsWith("wlan") -> 0 to "WiFi"
            n.startsWith("rndis") || n.startsWith("usb") || n.startsWith("ncm") -> 2 to "USB tethering"
            n.startsWith("eth") -> 3 to "Ethernet"
            else -> 4 to interfaceName
        }
    }

    private val EXCLUDED = listOf("rmnet", "ccmni", "pdp", "tun", "ppp", "ipsec", "dummy", "p2p")
}
