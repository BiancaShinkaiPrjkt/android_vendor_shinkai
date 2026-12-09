/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.ethernet

import android.net.IpConfiguration

data class EthernetLinkSnapshot(
    val ipv4Address: String? = null,
    val ipv4PrefixLength: Int? = null,
    val ipv6Addresses: List<String> = emptyList(),
    val gateway: String? = null,
    val dnsServers: List<String> = emptyList(),
)

data class EthernetInterfaceInfo(
    val name: String,
    val state: Int,
    val role: Int,
    val ipConfiguration: IpConfiguration = IpConfiguration(),
    val link: EthernetLinkSnapshot = EthernetLinkSnapshot(),
) {
    val isLinkUp: Boolean
        get() = state == 2

    val isServerMode: Boolean
        get() = role == 2

    val isStatic: Boolean
        get() = ipConfiguration.ipAssignment == IpConfiguration.IpAssignment.STATIC
}

data class StaticIpDraft(
    val ipAddress: String = "",
    val prefixOrMask: String = "24",
    val gateway: String = "",
    val dns1: String = "",
    val dns2: String = "",
)

data class EthernetUiState(
    val supported: Boolean = true,
    val ethernetEnabled: Boolean = true,
    val interfaces: List<EthernetInterfaceInfo> = emptyList(),
    val isApplying: Boolean = false,
)
