/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.nfccard

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.os.SystemProperties
import android.provider.Settings
import android.service.quicksettings.TileService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object NfcCardEngine {
    private const val PROP_UID_CMD = "sys.bianca.nfc_uid_cmd"
    private const val PROP_UID_APPLY = "sys.bianca.nfc_uid_apply"
    private const val PROP_UID_APPLIED = "sys.bianca.nfc_uid_applied"
    private const val PROP_SAK = "sys.bianca.nfc_sak"
    private const val PROP_ATQA = "sys.bianca.nfc_atqa"

    // Also mirror to snxxx HAL properties when supported on source-built devices.
    private const val PROP_SNXXX_UID = "persist.nfc.ce_uid"
    private const val PROP_SNXXX_SAK = "persist.nfc.ce_sak"
    const val GLOBAL_ACTIVE_CARD_LABEL = "bianca_nfc_active_card_label"

    private const val INIT_ACK_TIMEOUT_MS = 1500L
    private const val NFC_STATE_TIMEOUT_MS = 3500L

    private val applyMutex = Mutex()
    private var lastReqId = 0L

    private val _uiState = MutableStateFlow(NfcCardUiState())
    val uiState: StateFlow<NfcCardUiState> = _uiState.asStateFlow()

    @Synchronized
    private fun nextRequestId(): String {
        val now = System.currentTimeMillis()
        lastReqId = if (now > lastReqId) now else lastReqId + 1
        return lastReqId.toString()
    }

    fun refreshState(context: Context) {
        val appContext = context.applicationContext
        val adapter = NfcAdapter.getDefaultAdapter(appContext)
        val cards = NfcCardRepository.loadCards(appContext)
        val storedActiveId = NfcCardRepository.getActiveCardId(appContext)
        val validActiveId = storedActiveId?.takeIf { id -> cards.any { it.id == id } }
        if (storedActiveId != null && validActiveId == null) {
            NfcCardRepository.setActiveCardId(appContext, null)
        }
        _uiState.value = _uiState.value.copy(
            nfcSupported = adapter != null,
            nfcEnabled = adapter?.isEnabled == true,
            cards = cards,
            activeCardId = validActiveId,
        )
    }

    fun enableNfc(context: Context): Boolean {
        val adapter = NfcAdapter.getDefaultAdapter(context.applicationContext) ?: return false
        return runCatching { adapter.enable() }.getOrDefault(false)
    }

    fun requestTileRefresh(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, NfcCardTileService::class.java),
            )
        }
    }

    suspend fun applyCard(context: Context, card: NfcAccessCard): Result<Unit> = applyMutex.withLock {
        val appContext = context.applicationContext
        val nciCmd = NfcCardUtils.buildStaticUidNciCommand(card.uidHex, card.atqaHex, card.sakHex)
            ?: return Result.failure(IllegalArgumentException("Invalid card UID"))
        val sakRaw = NfcCardUtils.sakRawHex(card.sakHex).ifEmpty { "20" }
        val atqaRaw = NfcCardUtils.atqaRawHex(card.atqaHex).ifEmpty { "0004" }
        val uidRaw = NfcCardUtils.uidRawHex(card.uidHex)

        _uiState.value = _uiState.value.copy(isApplying = true)
        requestTileRefresh(appContext)
        return try {
            val result = writeConfigAndRestartNfc(
                appContext = appContext,
                nciCmd = nciCmd,
                sakOverride = sakRaw,
                atqaOverride = atqaRaw,
                snxxxUid = uidRaw,
                snxxxSak = sakRaw,
            )
            if (result.isSuccess) {
                NfcCardRepository.setActiveCardId(appContext, card.id)
                runCatching {
                    Settings.Global.putString(
                        appContext.contentResolver,
                        GLOBAL_ACTIVE_CARD_LABEL,
                        "${card.name} (${card.uidHex})",
                    )
                }
                refreshState(appContext)
            }
            result
        } finally {
            _uiState.value = _uiState.value.copy(isApplying = false)
            requestTileRefresh(appContext)
        }
    }

    suspend fun restoreDefaultUid(context: Context): Result<Unit> = applyMutex.withLock {
        val appContext = context.applicationContext
        _uiState.value = _uiState.value.copy(isApplying = true)
        requestTileRefresh(appContext)
        return try {
            val result = writeConfigAndRestartNfc(
                appContext = appContext,
                nciCmd = NfcCardUtils.DEFAULT_RANDOM_UID_NCI_CMD,
                sakOverride = "",
                atqaOverride = "",
                snxxxUid = "",
                snxxxSak = "",
            )
            if (result.isSuccess) {
                NfcCardRepository.setActiveCardId(appContext, null)
                runCatching {
                    Settings.Global.putString(
                        appContext.contentResolver,
                        GLOBAL_ACTIVE_CARD_LABEL,
                        "",
                    )
                }
                refreshState(appContext)
            }
            result
        } finally {
            _uiState.value = _uiState.value.copy(isApplying = false)
            requestTileRefresh(appContext)
        }
    }

    private suspend fun writeConfigAndRestartNfc(
        appContext: Context,
        nciCmd: String,
        sakOverride: String,
        atqaOverride: String,
        snxxxUid: String,
        snxxxSak: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val adapter = NfcAdapter.getDefaultAdapter(appContext)
            ?: return@withContext Result.failure(
                IllegalStateException(appContext.getString(R.string.nfccard_not_supported)),
            )

        runCatching {
            SystemProperties.set(PROP_SNXXX_UID, snxxxUid)
            SystemProperties.set(PROP_SNXXX_SAK, snxxxSak)
        }

        val reqId = nextRequestId()
        try {
            SystemProperties.set(PROP_SAK, sakOverride)
            SystemProperties.set(PROP_ATQA, atqaOverride)
            SystemProperties.set(PROP_UID_CMD, nciCmd)
            SystemProperties.set(PROP_UID_APPLY, reqId)
        } catch (t: Throwable) {
            return@withContext Result.failure(t)
        }

        if (!awaitInitAck(reqId)) {
            return@withContext Result.failure(
                IllegalStateException(appContext.getString(R.string.nfccard_msg_init_timeout)),
            )
        }

        val restarted = restartNfcAdapter(appContext, adapter)
        if (!restarted) {
            return@withContext Result.failure(
                IllegalStateException(appContext.getString(R.string.nfccard_msg_nfc_toggle_failed)),
            )
        }
        Result.success(Unit)
    }

    private suspend fun awaitInitAck(reqId: String): Boolean {
        val deadline = System.currentTimeMillis() + INIT_ACK_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (SystemProperties.get(PROP_UID_APPLIED, "") == reqId) {
                return true
            }
            delay(25L)
        }
        return SystemProperties.get(PROP_UID_APPLIED, "") == reqId
    }

    private suspend fun restartNfcAdapter(context: Context, adapter: NfcAdapter): Boolean {
        if (adapter.isEnabled) {
            val turnedOff = waitForNfcStateChange(
                context = context,
                targetState = NfcAdapter.STATE_OFF,
                isAlreadyTarget = { !adapter.isEnabled },
                trigger = { adapter.disable(false) },
            )
            if (!turnedOff) return false
            delay(350L)
        }
        return waitForNfcStateChange(
            context = context,
            targetState = NfcAdapter.STATE_ON,
            isAlreadyTarget = { adapter.isEnabled },
            trigger = { adapter.enable() },
        )
    }

    private suspend fun waitForNfcStateChange(
        context: Context,
        targetState: Int,
        isAlreadyTarget: () -> Boolean,
        trigger: () -> Boolean,
    ): Boolean {
        if (isAlreadyTarget()) return true
        val signal = CompletableDeferred<Boolean>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != NfcAdapter.ACTION_ADAPTER_STATE_CHANGED) return
                val state = intent.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, NfcAdapter.STATE_OFF)
                if (state == targetState) {
                    signal.complete(true)
                }
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED),
            Context.RECEIVER_EXPORTED,
        )
        return try {
            if (!trigger() && !isAlreadyTarget()) {
                return false
            }
            if (isAlreadyTarget()) {
                true
            } else {
                withTimeoutOrNull(NFC_STATE_TIMEOUT_MS) { signal.await() } == true || isAlreadyTarget()
            }
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
}
