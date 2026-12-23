/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.ethernet

import android.content.Context
import android.net.ConnectivityManager
import android.net.EthernetManager
import android.net.EthernetNetworkManagementException
import android.net.EthernetNetworkUpdateRequest
import android.net.IpConfiguration
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.StaticIpConfiguration
import android.os.OutcomeReceiver
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.InetAddress
import java.util.function.IntConsumer

class EthernetController(context: Context) {
    companion object {
        private const val TAG = "BiancaEthernet"
    }

    private val appContext = context.applicationContext
    private val ethernetManager = appContext.getSystemService(EthernetManager::class.java)
    private val connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)
    private val mainExecutor = ContextCompat.getMainExecutor(appContext)

    private val interfaceMap = LinkedHashMap<String, EthernetInterfaceInfo>()
    private val linkByIface = LinkedHashMap<String, EthernetLinkSnapshot>()
    private val networkToIface = LinkedHashMap<Network, String>()
    private var registered = false

    private val _uiState = MutableStateFlow(
        EthernetUiState(supported = ethernetManager != null),
    )
    val uiState: StateFlow<EthernetUiState> = _uiState.asStateFlow()

    private val ethernetNetworkRequest = NetworkRequest.Builder()
        .clearCapabilities()
        .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
        .build()

    private val ethernetStateListener = IntConsumer { state ->
        _uiState.value = _uiState.value.copy(
            ethernetEnabled = state == EthernetManager.ETHERNET_STATE_ENABLED,
        )
    }

    private val interfaceStateListener = EthernetManager.InterfaceStateListener { iface, state, role, ipConfig ->
        val link = if (state == EthernetManager.STATE_LINK_UP) {
            linkByIface[iface] ?: EthernetLinkSnapshot()
        } else {
            linkByIface.remove(iface)
            EthernetLinkSnapshot()
        }
        if (state == EthernetManager.STATE_ABSENT) {
            interfaceMap.remove(iface)
        } else {
            interfaceMap[iface] = EthernetInterfaceInfo(
                name = iface,
                state = state,
                role = role,
                ipConfiguration = ipConfig ?: IpConfiguration(),
                link = link,
            )
        }
        publishInterfaces()
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            val iface = linkProperties.interfaceName ?: return
            val snapshot = EthernetIpUtils.extractLinkSnapshot(linkProperties)
            networkToIface[network] = iface
            linkByIface[iface] = snapshot
            interfaceMap[iface]?.let { existing ->
                interfaceMap[iface] = existing.copy(link = snapshot)
                publishInterfaces()
            }
        }

        override fun onLost(network: Network) {
            val iface = networkToIface.remove(network) ?: return
            linkByIface.remove(iface)
            interfaceMap[iface]?.let { existing ->
                interfaceMap[iface] = existing.copy(link = EthernetLinkSnapshot())
                publishInterfaces()
            }
        }
    }

    fun start() {
        if (registered || ethernetManager == null) return
        registered = true
        runCatching { ethernetManager.addEthernetStateListener(mainExecutor, ethernetStateListener) }
        runCatching { ethernetManager.addInterfaceStateListener(mainExecutor, interfaceStateListener) }
        runCatching { connectivityManager?.registerNetworkCallback(ethernetNetworkRequest, networkCallback) }
    }

    fun stop() {
        if (!registered) return
        registered = false
        runCatching { ethernetManager?.removeEthernetStateListener(ethernetStateListener) }
        runCatching { ethernetManager?.removeInterfaceStateListener(interfaceStateListener) }
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
    }

    fun setEthernetEnabled(enabled: Boolean) {
        runCatching { ethernetManager?.setEthernetEnabled(enabled) }
    }

    fun applyDhcp(iface: String, onComplete: (Result<Unit>) -> Unit) {
        val ipConfig = IpConfiguration.Builder().build()
        updateIpConfiguration(iface, ipConfig, onComplete)
    }

    fun applyStaticIp(
        iface: String,
        ipAddress: Inet4Address,
        prefixLength: Int,
        gateway: Inet4Address?,
        dnsServers: List<InetAddress>,
        onComplete: (Result<Unit>) -> Unit,
    ) {
        val staticBuilder = StaticIpConfiguration.Builder()
            .setIpAddress(LinkAddress(ipAddress, prefixLength))
        if (gateway != null) {
            staticBuilder.setGateway(gateway)
        }
        if (dnsServers.isNotEmpty()) {
            staticBuilder.setDnsServers(dnsServers)
        }
        val ipConfig = IpConfiguration.Builder()
            .setStaticIpConfiguration(staticBuilder.build())
            .build()
        updateIpConfiguration(iface, ipConfig, onComplete)
    }

    private fun updateIpConfiguration(
        iface: String,
        ipConfig: IpConfiguration,
        onComplete: (Result<Unit>) -> Unit,
    ) {
        val em = ethernetManager
        if (em == null) {
            onComplete(Result.failure(IllegalStateException("EthernetManager unavailable")))
            return
        }
        _uiState.value = _uiState.value.copy(isApplying = true)
        val request = EthernetNetworkUpdateRequest.Builder()
            .setIpConfiguration(ipConfig)
            .build()
        try {
            em.updateConfiguration(
                iface,
                request,
                mainExecutor,
                object : OutcomeReceiver<String, EthernetNetworkManagementException> {
                    override fun onResult(result: String) {
                        _uiState.value = _uiState.value.copy(isApplying = false)
                        onComplete(Result.success(Unit))
                    }

                    override fun onError(error: EthernetNetworkManagementException) {
                        Log.e(TAG, "updateConfiguration failed for $iface", error)
                        _uiState.value = _uiState.value.copy(isApplying = false)
                        onComplete(Result.failure(error))
                    }
                },
            )
        } catch (t: Throwable) {
            _uiState.value = _uiState.value.copy(isApplying = false)
            onComplete(Result.failure(t))
        }
    }

    private fun publishInterfaces() {
        _uiState.value = _uiState.value.copy(
            interfaces = interfaceMap.values.sortedBy { it.name },
        )
    }
}
