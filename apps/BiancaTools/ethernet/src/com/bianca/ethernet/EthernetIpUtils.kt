/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.ethernet

import android.net.InetAddresses
import android.net.LinkProperties
import android.net.StaticIpConfiguration
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

object EthernetIpUtils {
    fun parseIpv4(raw: String): Inet4Address? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || !InetAddresses.isNumericAddress(trimmed)) return null
        return runCatching {
            InetAddresses.parseNumericAddress(trimmed) as? Inet4Address
        }.getOrNull()
    }

    fun parsePrefixOrMask(raw: String): Int? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        trimmed.toIntOrNull()?.let { len ->
            return if (len in 1..32) len else null
        }
        val mask = parseIpv4(trimmed) ?: return null
        val bytes = mask.address
        val value = ((bytes[0].toInt() and 0xFF) shl 24) or
            ((bytes[1].toInt() and 0xFF) shl 16) or
            ((bytes[2].toInt() and 0xFF) shl 8) or
            (bytes[3].toInt() and 0xFF)
        for (len in 1..32) {
            if (value == (-1 shl (32 - len))) return len
        }
        return null
    }

    fun prefixToSubnetMask(prefix: Int): String? {
        if (prefix !in 1..32) return null
        val mask = -1 shl (32 - prefix)
        return "${(mask ushr 24) and 0xFF}.${(mask ushr 16) and 0xFF}.${(mask ushr 8) and 0xFF}.${mask and 0xFF}"
    }

    fun extractLinkSnapshot(lp: LinkProperties?): EthernetLinkSnapshot {
        if (lp == null) return EthernetLinkSnapshot()
        var ipv4: String? = null
        var prefix: Int? = null
        val ipv6 = mutableListOf<String>()
        for (la in lp.linkAddresses) {
            val addr = la.address
            if (addr is Inet4Address && ipv4 == null) {
                ipv4 = addr.hostAddress
                prefix = la.prefixLength
            } else if (addr is Inet6Address && !addr.isLinkLocalAddress) {
                addr.hostAddress?.let { ipv6.add("${it}/${la.prefixLength}") }
            }
        }
        val gateway = lp.routes.firstOrNull { route ->
            route.isDefaultRoute && route.gateway is Inet4Address && route.hasGateway()
        }?.gateway?.hostAddress ?: lp.routes.firstOrNull { route ->
            route.isDefaultRoute && route.hasGateway()
        }?.gateway?.hostAddress

        val dns = lp.dnsServers.mapNotNull { it.hostAddress }.distinct()
        return EthernetLinkSnapshot(
            ipv4Address = ipv4,
            ipv4PrefixLength = prefix,
            ipv6Addresses = ipv6,
            gateway = gateway,
            dnsServers = dns,
        )
    }

    fun draftFromLink(link: EthernetLinkSnapshot): StaticIpDraft? {
        val ip = link.ipv4Address ?: return null
        val prefix = link.ipv4PrefixLength?.toString() ?: "24"
        return StaticIpDraft(
            ipAddress = ip,
            prefixOrMask = prefix,
            gateway = link.gateway.orEmpty(),
            dns1 = link.dnsServers.getOrNull(0).orEmpty(),
            dns2 = link.dnsServers.getOrNull(1).orEmpty(),
        )
    }

    fun draftFromStaticConfig(cfg: StaticIpConfiguration?): StaticIpDraft? {
        if (cfg == null) return null
        val ipAddr = cfg.ipAddress?.address?.hostAddress.orEmpty()
        val prefix = cfg.ipAddress?.prefixLength?.toString() ?: "24"
        val gateway = cfg.gateway?.hostAddress.orEmpty()
        val dns = cfg.dnsServers.mapNotNull { it.hostAddress }
        return StaticIpDraft(
            ipAddress = ipAddr,
            prefixOrMask = prefix,
            gateway = gateway,
            dns1 = dns.getOrNull(0).orEmpty(),
            dns2 = dns.getOrNull(1).orEmpty(),
        )
    }

    fun initialDraftFor(info: EthernetInterfaceInfo): StaticIpDraft {
        if (info.isStatic) {
            draftFromStaticConfig(info.ipConfiguration.staticIpConfiguration)?.let { return it }
        }
        return draftFromLink(info.link) ?: StaticIpDraft()
    }
}
