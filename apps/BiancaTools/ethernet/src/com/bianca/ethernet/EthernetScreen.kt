/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.ethernet

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bianca.tools.ui.components.BiancaFooter
import com.bianca.tools.ui.components.BiancaMainSwitchCard
import com.bianca.tools.ui.components.SettingsSectionCard
import com.bianca.tools.ui.components.SettingsToggleRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicReference

@Composable
fun EthernetScreen(
    controller: EthernetController,
    snackbarHostState: SnackbarHostState,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by controller.uiState.collectAsState()

    var selectedIfaceName by remember { mutableStateOf<String?>(null) }
    val selectedIface = state.interfaces.firstOrNull { it.name == selectedIfaceName }
        ?: state.interfaces.firstOrNull()

    fun showMsg(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    if (!state.supported) {
        SettingsSectionCard(title = stringResource(R.string.ethernet_title)) {
            Text(
                text = stringResource(R.string.ethernet_not_supported),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        return
    }

    BiancaMainSwitchCard(
        title = stringResource(R.string.ethernet_enable_title),
        checked = state.ethernetEnabled,
        onCheckedChange = { controller.setEthernetEnabled(it) },
    )

    if (selectedIface == null) {
        SettingsSectionCard(
            title = stringResource(R.string.ethernet_status_title),
            subtitle = stringResource(R.string.ethernet_status_not_detected),
        ) {
            Text(
                text = stringResource(R.string.ethernet_plug_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BiancaFooter(text = stringResource(R.string.ethernet_enable_summary))
        return
    }

    if (state.interfaces.size > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.interfaces.forEach { info ->
                FilterChip(
                    selected = info.name == selectedIface.name,
                    onClick = { selectedIfaceName = info.name },
                    label = { Text(info.name) },
                )
            }
        }
    }

    ConnectionStatusCard(selectedIface = selectedIface)

    IpConfigurationCard(
        selectedIface = selectedIface,
        isApplying = state.isApplying,
        onApplyDhcp = {
            controller.applyDhcp(selectedIface.name) { res ->
                res.onSuccess {
                    showMsg(context.getString(R.string.ethernet_switched_dhcp, selectedIface.name))
                }.onFailure { err ->
                    showMsg(context.getString(R.string.ethernet_apply_failed, selectedIface.name, err.message ?: ""))
                }
            }
        },
        onApplyStatic = { ip, prefix, gw, dns ->
            controller.applyStaticIp(selectedIface.name, ip, prefix, gw, dns) { res ->
                res.onSuccess {
                    showMsg(context.getString(R.string.ethernet_switched_static, selectedIface.name))
                }.onFailure { err ->
                    showMsg(context.getString(R.string.ethernet_apply_failed, selectedIface.name, err.message ?: ""))
                }
            }
        },
        onNotify = ::showMsg,
    )

    NetworkDiagnosticsCard(
        ifaceName = selectedIface.name,
        gateway = selectedIface.link.gateway,
        onNotify = ::showMsg,
    )
    BiancaFooter(text = stringResource(R.string.ethernet_enable_summary))
}

@Composable
private fun ConnectionStatusCard(selectedIface: EthernetInterfaceInfo) {
    val link = selectedIface.link
    val notAssigned = stringResource(R.string.ethernet_not_assigned)

    SettingsSectionCard(title = stringResource(R.string.ethernet_status_title)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = if (selectedIface.isLinkUp) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            },
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SettingsEthernet,
                    contentDescription = null,
                    tint = if (selectedIface.isLinkUp) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    },
                )
                Text(
                    text = if (selectedIface.isLinkUp) {
                        stringResource(R.string.ethernet_status_connected)
                    } else {
                        stringResource(R.string.ethernet_status_link_down)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selectedIface.isLinkUp) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    },
                )
            }
        }

        InfoKeyValueRow(stringResource(R.string.ethernet_interface_label), selectedIface.name)
        InfoKeyValueRow(
            stringResource(R.string.ethernet_ip_mode_label),
            if (selectedIface.isStatic) {
                stringResource(R.string.ethernet_mode_static)
            } else {
                stringResource(R.string.ethernet_mode_dhcp)
            },
        )
        val ipv4Label = if (link.ipv4Address != null && link.ipv4PrefixLength != null) {
            val mask = EthernetIpUtils.prefixToSubnetMask(link.ipv4PrefixLength).orEmpty()
            "${link.ipv4Address}/${link.ipv4PrefixLength} ($mask)"
        } else {
            link.ipv4Address ?: notAssigned
        }
        InfoKeyValueRow(stringResource(R.string.ethernet_ipv4_label), ipv4Label)
        InfoKeyValueRow(
            stringResource(R.string.ethernet_ipv6_label),
            link.ipv6Addresses.takeIf { it.isNotEmpty() }?.joinToString("\n") ?: notAssigned,
        )
        InfoKeyValueRow(stringResource(R.string.ethernet_gateway_label), link.gateway ?: notAssigned)
        InfoKeyValueRow(
            stringResource(R.string.ethernet_dns_label),
            link.dnsServers.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: notAssigned,
        )
    }
}

@Composable
private fun InfoKeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.58f),
        )
    }
}

@Composable
private fun IpConfigurationCard(
    selectedIface: EthernetInterfaceInfo,
    isApplying: Boolean,
    onApplyDhcp: () -> Unit,
    onApplyStatic: (java.net.Inet4Address, Int, java.net.Inet4Address?, List<InetAddress>) -> Unit,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    var draft by remember(selectedIface.name, selectedIface.ipConfiguration) {
        mutableStateOf(EthernetIpUtils.initialDraftFor(selectedIface))
    }
    var staticModeSelected by remember(selectedIface.name, selectedIface.isStatic) {
        mutableStateOf(selectedIface.isStatic)
    }
    var formError by remember { mutableStateOf<String?>(null) }

    SettingsSectionCard(
        title = stringResource(R.string.ethernet_config_title),
        subtitle = stringResource(R.string.ethernet_config_summary),
    ) {
        if (selectedIface.isServerMode) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                Text(
                    text = stringResource(R.string.ethernet_tethering_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
            return@SettingsSectionCard
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModeButton(
                label = stringResource(R.string.ethernet_mode_dhcp),
                selected = !staticModeSelected,
                enabled = !isApplying,
                onClick = {
                    staticModeSelected = false
                    formError = null
                    onApplyDhcp()
                },
                modifier = Modifier.weight(1f),
            )
            ModeButton(
                label = stringResource(R.string.ethernet_mode_static),
                selected = staticModeSelected,
                enabled = !isApplying,
                onClick = { staticModeSelected = true },
                modifier = Modifier.weight(1f),
            )
        }

        if (staticModeSelected) {
            OutlinedButton(
                onClick = {
                    val fromLink = EthernetIpUtils.draftFromLink(selectedIface.link)
                    if (fromLink == null) {
                        onNotify(context.getString(R.string.ethernet_no_current_lease))
                    } else {
                        draft = fromLink
                        formError = null
                    }
                },
            ) {
                Text(stringResource(R.string.ethernet_fill_from_current))
            }
            OutlinedTextField(
                value = draft.ipAddress,
                onValueChange = { draft = draft.copy(ipAddress = it); formError = null },
                label = { Text(stringResource(R.string.ethernet_field_ip)) },
                placeholder = { Text(stringResource(R.string.ethernet_field_ip_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            val parsedPrefix = EthernetIpUtils.parsePrefixOrMask(draft.prefixOrMask)
            val parsedMask = parsedPrefix?.let { EthernetIpUtils.prefixToSubnetMask(it) }
            OutlinedTextField(
                value = draft.prefixOrMask,
                onValueChange = { draft = draft.copy(prefixOrMask = it); formError = null },
                label = { Text(stringResource(R.string.ethernet_field_prefix)) },
                placeholder = { Text(stringResource(R.string.ethernet_field_prefix_hint)) },
                supportingText = if (parsedPrefix != null && parsedMask != null) {
                    { Text(stringResource(R.string.ethernet_prefix_preview, parsedPrefix, parsedMask)) }
                } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = draft.gateway,
                onValueChange = { draft = draft.copy(gateway = it); formError = null },
                label = { Text(stringResource(R.string.ethernet_field_gateway)) },
                placeholder = { Text(stringResource(R.string.ethernet_field_gateway_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = draft.dns1,
                onValueChange = { draft = draft.copy(dns1 = it); formError = null },
                label = { Text(stringResource(R.string.ethernet_field_dns1)) },
                placeholder = { Text(stringResource(R.string.ethernet_field_dns1_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = draft.dns2,
                onValueChange = { draft = draft.copy(dns2 = it); formError = null },
                label = { Text(stringResource(R.string.ethernet_field_dns2)) },
                placeholder = { Text(stringResource(R.string.ethernet_field_dns2_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (formError != null) {
                Text(
                    text = formError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Button(
                onClick = {
                    val ip = EthernetIpUtils.parseIpv4(draft.ipAddress)
                    if (ip == null) {
                        formError = context.getString(R.string.ethernet_err_invalid_ip)
                        return@Button
                    }
                    val prefix = EthernetIpUtils.parsePrefixOrMask(draft.prefixOrMask)
                    if (prefix == null) {
                        formError = context.getString(R.string.ethernet_err_invalid_prefix)
                        return@Button
                    }
                    val gw = if (draft.gateway.isBlank()) {
                        null
                    } else {
                        EthernetIpUtils.parseIpv4(draft.gateway) ?: run {
                            formError = context.getString(R.string.ethernet_err_invalid_gateway)
                            return@Button
                        }
                    }
                    val dnsList = mutableListOf<InetAddress>()
                    if (draft.dns1.isNotBlank()) {
                        val d1 = EthernetIpUtils.parseIpv4(draft.dns1) ?: run {
                            formError = context.getString(R.string.ethernet_err_invalid_dns1)
                            return@Button
                        }
                        dnsList.add(d1)
                    }
                    if (draft.dns2.isNotBlank()) {
                        val d2 = EthernetIpUtils.parseIpv4(draft.dns2) ?: run {
                            formError = context.getString(R.string.ethernet_err_invalid_dns2)
                            return@Button
                        }
                        dnsList.add(d2)
                    }
                    onApplyStatic(ip, prefix, gw, dnsList)
                },
                enabled = !isApplying,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (isApplying) {
                        stringResource(R.string.ethernet_applying)
                    } else {
                        stringResource(R.string.ethernet_apply_static)
                    },
                )
            }
        }
    }
}

@Composable
private fun ModeButton(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = modifier
            .then(
                if (selected) Modifier.border(BorderStroke(1.dp, MaterialTheme.colorScheme.primary), shape)
                else Modifier.border(BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant), shape),
            )
            .clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

@Composable
private fun NetworkDiagnosticsCard(
    ifaceName: String,
    gateway: String?,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var diagTarget by remember(gateway) { mutableStateOf(gateway ?: "8.8.8.8") }
    var diagOutput by remember { mutableStateOf("") }
    var diagJob by remember { mutableStateOf<Job?>(null) }
    val diagProcessRef = remember { AtomicReference<Process?>(null) }

    fun startDiag(isTraceroute: Boolean) {
        val valid = EthernetDiagnostics.validateHostTarget(diagTarget)
        if (valid == null) {
            onNotify(context.getString(R.string.ethernet_diag_err_invalid_target))
            return
        }
        diagJob?.cancel()
        diagProcessRef.get()?.destroy()
        diagOutput = if (isTraceroute) {
            context.getString(R.string.ethernet_diag_running_trace, valid) + "\n"
        } else {
            context.getString(R.string.ethernet_diag_running_ping, valid) + "\n"
        }
        diagJob = scope.launch {
            if (isTraceroute) {
                EthernetDiagnostics.runTraceroute(
                    target = valid,
                    iface = ifaceName,
                    processRef = diagProcessRef,
                ) { line ->
                    withContext(Dispatchers.Main) { diagOutput += line + "\n" }
                }
            } else {
                EthernetDiagnostics.runPing(
                    target = valid,
                    iface = ifaceName,
                    processRef = diagProcessRef,
                ) { line ->
                    withContext(Dispatchers.Main) { diagOutput += line + "\n" }
                }
            }
            diagJob = null
        }
    }

    SettingsSectionCard(
        title = stringResource(R.string.ethernet_diag_title),
        subtitle = stringResource(R.string.ethernet_diag_summary),
    ) {
        OutlinedTextField(
            value = diagTarget,
            onValueChange = { diagTarget = it },
            label = { Text(stringResource(R.string.ethernet_diag_target_label)) },
            placeholder = { Text(stringResource(R.string.ethernet_diag_target_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (!gateway.isNullOrBlank()) {
            FilterChip(
                selected = diagTarget == gateway,
                onClick = { diagTarget = gateway },
                label = { Text(stringResource(R.string.ethernet_diag_chip_gateway, gateway)) },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (diagJob?.isActive == true) {
                Button(
                    onClick = {
                        diagJob?.cancel()
                        diagProcessRef.get()?.destroy()
                        diagJob = null
                        diagOutput += context.getString(R.string.ethernet_diag_stopped) + "\n"
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.ethernet_diag_stop))
                }
            } else {
                Button(onClick = { startDiag(false) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.ethernet_diag_ping))
                }
                FilledTonalButton(onClick = { startDiag(true) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.ethernet_diag_traceroute))
                }
            }
        }
        if (diagOutput.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Text(
                    text = diagOutput.trimEnd(),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(12.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("diagnostics", diagOutput))
                        onNotify(context.getString(R.string.ethernet_diag_copied))
                    },
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.ethernet_diag_copy))
                }
                TextButton(onClick = { diagOutput = "" }) {
                    Text(stringResource(R.string.ethernet_diag_clear))
                }
            }
        }
    }
}
