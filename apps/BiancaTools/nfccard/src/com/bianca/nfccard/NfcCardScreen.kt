/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.nfccard

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.os.Bundle
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.bianca.tools.ui.components.SettingsSectionCard
import kotlinx.coroutines.launch

@Composable
fun NfcCardScreen(snackbarHostState: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by NfcCardEngine.uiState.collectAsState()

    var showScanDialog by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var editingCard by remember { mutableStateOf<NfcAccessCard?>(null) }
    var deletingCard by remember { mutableStateOf<NfcAccessCard?>(null) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == NfcAdapter.ACTION_ADAPTER_STATE_CHANGED) {
                    NfcCardEngine.refreshState(context)
                    NfcCardEngine.requestTileRefresh(context)
                }
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED),
            Context.RECEIVER_EXPORTED,
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    fun showMsg(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    fun activateCard(card: NfcAccessCard) {
        scope.launch {
            val res = NfcCardEngine.applyCard(context, card)
            res.onSuccess {
                showMsg(context.getString(R.string.nfccard_msg_activated, card.name, card.uidHex))
            }.onFailure { err ->
                showMsg(context.getString(R.string.nfccard_msg_apply_failed, err.message ?: ""))
            }
        }
    }

    fun restoreDefault() {
        scope.launch {
            val res = NfcCardEngine.restoreDefaultUid(context)
            res.onSuccess {
                showMsg(context.getString(R.string.nfccard_msg_restored))
            }.onFailure { err ->
                showMsg(context.getString(R.string.nfccard_msg_apply_failed, err.message ?: ""))
            }
        }
    }

    if (!state.nfcSupported) {
        SettingsSectionCard(title = stringResource(R.string.nfccard_title)) {
            Text(
                text = stringResource(R.string.nfccard_not_supported),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        return
    }

    if (!state.nfcEnabled) {
        NfcDisabledBannerCard(
            onEnable = {
                NfcCardEngine.enableNfc(context)
                NfcCardEngine.refreshState(context)
            },
        )
    }

    ActiveEmulationCard(
        isApplying = state.isApplying,
        activeCard = state.activeCard,
        onReapply = { state.activeCard?.let(::activateCard) },
        onRestoreDefault = ::restoreDefault,
    )

    SavedCardsSection(
        cards = state.cards,
        activeCardId = state.activeCardId,
        nfcEnabled = state.nfcEnabled,
        isApplying = state.isApplying,
        onScanClick = { showScanDialog = true },
        onManualClick = { showManualDialog = true },
        onActivate = ::activateCard,
        onEdit = { editingCard = it },
        onDelete = { deletingCard = it },
    )

    CompatibilityInfoCard()

    if (showScanDialog) {
        ScanCardDialog(
            onDismiss = { showScanDialog = false },
            onSave = { name, scanned, activateNow ->
                val (_, created) = NfcCardRepository.addCard(
                    context = context,
                    name = name,
                    uidRaw = scanned.uidHex,
                    atqaRaw = scanned.atqaHex,
                    sakRaw = scanned.sakHex,
                    tagType = scanned.tagType,
                )
                NfcCardEngine.refreshState(context)
                showScanDialog = false
                if (activateNow) {
                    activateCard(created)
                } else {
                    showMsg(context.getString(R.string.nfccard_msg_saved, created.name))
                }
            },
        )
    }

    if (showManualDialog) {
        ManualAddCardDialog(
            existingCards = state.cards,
            onDismiss = { showManualDialog = false },
            onSave = { name, uid, atqa, sak, activateNow ->
                val (_, created) = NfcCardRepository.addCard(
                    context = context,
                    name = name,
                    uidRaw = uid,
                    atqaRaw = atqa,
                    sakRaw = sak,
                )
                NfcCardEngine.refreshState(context)
                showManualDialog = false
                if (activateNow) {
                    activateCard(created)
                } else {
                    showMsg(context.getString(R.string.nfccard_msg_saved, created.name))
                }
            },
        )
    }

    editingCard?.let { card ->
        EditCardDialog(
            card = card,
            onDismiss = { editingCard = null },
            onSave = { name, atqa, sak ->
                val trimmedName = name.trim()
                NfcCardRepository.updateCard(context, card.id, trimmedName, atqa, sak)
                if (card.id == state.activeCardId) {
                    runCatching {
                        Settings.Global.putString(
                            context.contentResolver,
                            NfcCardEngine.GLOBAL_ACTIVE_CARD_LABEL,
                            "$trimmedName (${card.uidHex})",
                        )
                    }
                    NfcCardEngine.requestTileRefresh(context)
                }
                NfcCardEngine.refreshState(context)
                editingCard = null
                showMsg(context.getString(R.string.nfccard_msg_saved, trimmedName))
            },
        )
    }

    deletingCard?.let { card ->
        DeleteCardDialog(
            card = card,
            onDismiss = { deletingCard = null },
            onConfirm = {
                val wasActive = card.id == state.activeCardId
                NfcCardRepository.deleteCard(context, card.id)
                if (wasActive) {
                    runCatching {
                        Settings.Global.putString(
                            context.contentResolver,
                            NfcCardEngine.GLOBAL_ACTIVE_CARD_LABEL,
                            "",
                        )
                    }
                    NfcCardEngine.requestTileRefresh(context)
                }
                NfcCardEngine.refreshState(context)
                deletingCard = null
                showMsg(context.getString(R.string.nfccard_msg_deleted, card.name))
            },
        )
    }
}

@Composable
private fun NfcDisabledBannerCard(onEnable: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.nfccard_nfc_disabled_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = stringResource(R.string.nfccard_nfc_disabled_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Button(onClick = onEnable) {
                Text(stringResource(R.string.nfccard_enable_nfc))
            }
        }
    }
}

@Composable
private fun ActiveEmulationCard(
    isApplying: Boolean,
    activeCard: NfcAccessCard?,
    onReapply: () -> Unit,
    onRestoreDefault: () -> Unit,
) {
    SettingsSectionCard(title = stringResource(R.string.nfccard_status_title)) {
        if (isApplying) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(
                    text = stringResource(R.string.nfccard_status_applying),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else if (activeCard != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Nfc,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${stringResource(R.string.nfccard_status_active)}: ${activeCard.name}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = "UID ${activeCard.uidHex} · SAK ${activeCard.sakHex} · ATQA ${activeCard.atqaHex}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onReapply) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.nfccard_reapply))
                }
                OutlinedButton(onClick = onRestoreDefault) {
                    Text(stringResource(R.string.nfccard_restore_default))
                }
            }
        } else {
            Text(
                text = stringResource(R.string.nfccard_status_default),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = stringResource(R.string.nfccard_status_default_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SavedCardsSection(
    cards: List<NfcAccessCard>,
    activeCardId: String?,
    nfcEnabled: Boolean,
    isApplying: Boolean,
    onScanClick: () -> Unit,
    onManualClick: () -> Unit,
    onActivate: (NfcAccessCard) -> Unit,
    onEdit: (NfcAccessCard) -> Unit,
    onDelete: (NfcAccessCard) -> Unit,
) {
    SettingsSectionCard(
        title = stringResource(R.string.nfccard_saved_title),
        subtitle = stringResource(R.string.nfccard_saved_summary),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onScanClick,
                enabled = nfcEnabled && !isApplying,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.nfccard_scan_button))
            }
            FilledTonalButton(
                onClick = onManualClick,
                enabled = !isApplying,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.nfccard_add_manual_button))
            }
        }

        if (cards.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.nfccard_empty_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = stringResource(R.string.nfccard_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cards.forEach { card ->
                    SavedCardRow(
                        card = card,
                        isActive = card.id == activeCardId,
                        isApplying = isApplying,
                        onActivate = { onActivate(card) },
                        onEdit = { onEdit(card) },
                        onDelete = { onDelete(card) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedCardRow(
    card: NfcAccessCard,
    isActive: Boolean,
    isApplying: Boolean,
    onActivate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isActive) {
                    Modifier.border(BorderStroke(1.dp, MaterialTheme.colorScheme.primary), shape)
                } else {
                    Modifier
                },
            ),
        shape = shape,
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CreditCard,
                    contentDescription = null,
                    tint = if (isActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${card.uidHex} · ${stringResource(R.string.nfccard_bytes_format, card.byteLength)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = "${card.tagType} · SAK ${card.sakHex} · ATQA ${card.atqaHex}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                if (isActive) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Text(
                            text = stringResource(R.string.nfccard_badge_active),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onEdit, enabled = !isApplying) {
                    Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.nfccard_edit))
                }
                IconButton(onClick = onDelete, enabled = !isApplying) {
                    Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.nfccard_delete))
                }
                if (!isActive) {
                    Button(onClick = onActivate, enabled = !isApplying) {
                        Text(stringResource(R.string.nfccard_activate))
                    }
                }
            }
        }
    }
}

@Composable
private fun CompatibilityInfoCard() {
    SettingsSectionCard(title = stringResource(R.string.nfccard_info_title)) {
        Text(
            text = stringResource(R.string.nfccard_info_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ScanCardDialog(
    onDismiss: () -> Unit,
    onSave: (String, ScannedCardInfo, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var scanned by remember { mutableStateOf<ScannedCardInfo?>(null) }
    var unsupportedError by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(activity) {
        val adapter = activity?.let { NfcAdapter.getDefaultAdapter(it) }
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        val extras = Bundle().apply { putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250) }
        if (activity != null && adapter != null) {
            adapter.enableReaderMode(
                activity,
                { tag ->
                    val parsed = NfcCardUtils.parseScannedTag(tag)
                    activity.runOnUiThread {
                        if (parsed != null) {
                            scanned = parsed
                            unsupportedError = false
                        } else {
                            unsupportedError = true
                        }
                    }
                },
                flags,
                extras,
            )
        }
        onDispose {
            if (activity != null && adapter != null) {
                runCatching { adapter.disableReaderMode(activity) }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nfccard_scan_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val info = scanned
                if (info == null) {
                    Text(
                        text = stringResource(R.string.nfccard_scan_waiting),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (unsupportedError) {
                        WarningBox(text = stringResource(R.string.nfccard_scan_unsupported_uid))
                    }
                } else {
                    Text(
                        text = stringResource(R.string.nfccard_scan_detected),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "UID: ${info.uidHex}\nSAK: ${info.sakHex.ifEmpty { "0x20" }} · ATQA: ${info.atqaHex.ifEmpty { "0x0004" }}\n${info.tagType}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    if (info.isRandomPrefix) {
                        WarningBox(text = stringResource(R.string.nfccard_scan_random_uid_warning))
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            nameError = null
                        },
                        label = { Text(stringResource(R.string.nfccard_field_name)) },
                        placeholder = { Text(stringResource(R.string.nfccard_field_name_hint)) },
                        isError = nameError != null,
                        supportingText = nameError?.let { { Text(it) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            val info = scanned
            if (info != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            if (name.isBlank()) {
                                nameError = context.getString(R.string.nfccard_err_name_empty)
                            } else {
                                onSave(name, info, false)
                            }
                        },
                    ) {
                        Text(stringResource(R.string.nfccard_save))
                    }
                    Button(
                        onClick = {
                            if (name.isBlank()) {
                                nameError = context.getString(R.string.nfccard_err_name_empty)
                            } else {
                                onSave(name, info, true)
                            }
                        },
                    ) {
                        Text(stringResource(R.string.nfccard_save_and_activate))
                    }
                }
            }
        },
        dismissButton = {
            Row {
                if (scanned != null) {
                    TextButton(onClick = { scanned = null; unsupportedError = false }) {
                        Text(stringResource(R.string.nfccard_scan_rescan))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.nfccard_cancel))
                }
            }
        },
    )
}

@Composable
private fun ManualAddCardDialog(
    existingCards: List<NfcAccessCard>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var uid by remember { mutableStateOf("") }
    var atqa by remember { mutableStateOf("0x0004") }
    var sak by remember { mutableStateOf("0x20") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun validate(): Boolean {
        if (name.isBlank()) {
            errorMsg = context.getString(R.string.nfccard_err_name_empty)
            return false
        }
        val formatted = NfcCardUtils.formatUid(uid)
        if (NfcCardUtils.parseUidBytes(formatted) == null) {
            errorMsg = context.getString(R.string.nfccard_err_uid_invalid)
            return false
        }
        if (existingCards.any { it.uidHex.equals(formatted, ignoreCase = true) }) {
            errorMsg = context.getString(R.string.nfccard_err_uid_duplicate)
            return false
        }
        return true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nfccard_manual_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text(stringResource(R.string.nfccard_field_name)) },
                    placeholder = { Text(stringResource(R.string.nfccard_field_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = uid,
                    onValueChange = { uid = it; errorMsg = null },
                    label = { Text(stringResource(R.string.nfccard_field_uid)) },
                    placeholder = { Text(stringResource(R.string.nfccard_field_uid_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = atqa,
                    onValueChange = { atqa = it },
                    label = { Text(stringResource(R.string.nfccard_field_atqa)) },
                    placeholder = { Text(stringResource(R.string.nfccard_field_atqa_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.nfccard_field_sak_label),
                    style = MaterialTheme.typography.labelMedium,
                )
                SakSelectorRow(selectedSak = sak, onSelect = { sak = it })
                if (errorMsg != null) {
                    WarningBox(text = errorMsg!!)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { if (validate()) onSave(name, uid, atqa, sak, false) }) {
                    Text(stringResource(R.string.nfccard_save))
                }
                Button(onClick = { if (validate()) onSave(name, uid, atqa, sak, true) }) {
                    Text(stringResource(R.string.nfccard_save_and_activate))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.nfccard_cancel))
            }
        },
    )
}

@Composable
private fun EditCardDialog(
    card: NfcAccessCard,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var name by remember { mutableStateOf(card.name) }
    var atqa by remember { mutableStateOf(card.atqaHex) }
    var sak by remember { mutableStateOf(card.sakHex) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nfccard_edit_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.nfccard_field_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = atqa,
                    onValueChange = { atqa = it },
                    label = { Text(stringResource(R.string.nfccard_field_atqa)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.nfccard_field_sak_label),
                    style = MaterialTheme.typography.labelMedium,
                )
                SakSelectorRow(selectedSak = sak, onSelect = { sak = it })
            }
        },
        confirmButton = {
            Button(onClick = { if (name.isNotBlank()) onSave(name, atqa, sak) }) {
                Text(stringResource(R.string.nfccard_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.nfccard_cancel))
            }
        },
    )
}

@Composable
private fun DeleteCardDialog(
    card: NfcAccessCard,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nfccard_delete_dialog_title)) },
        text = { Text(stringResource(R.string.nfccard_delete_dialog_message, card.name, card.uidHex)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.nfccard_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.nfccard_cancel))
            }
        },
    )
}

@Composable
private fun SakSelectorRow(
    selectedSak: String,
    onSelect: (String) -> Unit,
) {
    val options = listOf(
        "0x20" to stringResource(R.string.nfccard_sak_default),
        "0x08" to stringResource(R.string.nfccard_sak_mifare_1k),
        "0x28" to stringResource(R.string.nfccard_sak_combo),
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = selectedSak.equals(value, ignoreCase = true),
                onClick = { onSelect(value) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun WarningBox(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Rounded.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}
