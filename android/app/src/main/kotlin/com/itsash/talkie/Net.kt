package com.itsash.talkie

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** The local Wi-Fi (or hotspot) interface the walkie-talkie traffic uses. */
class Lan(val iface: NetworkInterface, val address: Inet4Address, val broadcast: InetAddress) {
    /** Changes when the phone joins another network or starts a hotspot. */
    val key: String get() = "${iface.name}/${address.hostAddress}"
}

object Net {
    private val skip = listOf("lo", "rmnet", "ccmni", "tun", "dummy", "p2p", "ppp", "v4-", "clat")

    /** Best Wi-Fi-like interface with a private IPv4 address, or null when offline. */
    fun findLan(): Lan? {
        val all = try {
            NetworkInterface.getNetworkInterfaces()?.toList() ?: return null
        } catch (_: Exception) {
            return null
        }
        var best: Lan? = null
        var bestScore = Int.MAX_VALUE
        for (ni in all) {
            try {
                if (!ni.isUp || ni.isLoopback || skip.any { ni.name.startsWith(it) }) continue
                val ia = ni.interfaceAddresses.firstOrNull {
                    val a = it.address
                    a is Inet4Address && a.isSiteLocalAddress
                } ?: continue
                val addr = ia.address as Inet4Address
                val score = when {
                    ni.name.startsWith("wlan") -> 0
                    ni.name.startsWith("ap") || ni.name.startsWith("swlan") || ni.name.startsWith("softap") -> 1
                    ni.name.startsWith("eth") -> 2
                    else -> 3
                }
                if (score < bestScore) {
                    bestScore = score
                    best = Lan(ni, addr, ia.broadcast ?: InetAddress.getByName("255.255.255.255"))
                }
            } catch (_: Exception) {
            }
        }
        return best
    }
}
