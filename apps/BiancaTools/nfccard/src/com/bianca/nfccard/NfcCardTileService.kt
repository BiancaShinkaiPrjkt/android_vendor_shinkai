/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.nfccard

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.nfc.NfcAdapter
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class NfcCardTileService : TileService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        NfcCardEngine.refreshState(this)
        updateTile(false)
    }

    override fun onClick() {
        super.onClick()
        if (NfcAdapter.getDefaultAdapter(this) == null) {
            updateTile(false)
            return
        }
        val state = NfcCardEngine.uiState.value
        if (state.isApplying) {
            updateTile(false)
            return
        }
        val cards = NfcCardRepository.loadCards(this)
        if (cards.isEmpty()) {
            val intent = Intent(this, NfcCardActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pendingIntent)
            return
        }
        val activeCard = state.activeCard
        serviceScope.launch {
            updateTile(true)
            if (activeCard == null) {
                val lastId = NfcCardRepository.getLastSelectedCardId(this@NfcCardTileService)
                val target = cards.firstOrNull { it.id == lastId } ?: cards.first()
                NfcCardEngine.applyCard(this@NfcCardTileService, target)
            } else if (cards.size > 1) {
                val idx = cards.indexOfFirst { it.id == activeCard.id }
                if (idx >= 0 && idx + 1 < cards.size) {
                    NfcCardEngine.applyCard(this@NfcCardTileService, cards[idx + 1])
                } else {
                    NfcCardEngine.restoreDefaultUid(this@NfcCardTileService)
                }
            } else {
                NfcCardEngine.restoreDefaultUid(this@NfcCardTileService)
            }
            updateTile(false)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun updateTile(applyingOverride: Boolean) {
        val tile = qsTile ?: return
        val adapter = NfcAdapter.getDefaultAdapter(this)
        val state = NfcCardEngine.uiState.value
        val applying = applyingOverride || state.isApplying
        val activeCard = state.activeCard
        val cards = state.cards

        tile.label = getString(R.string.nfccard_title)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_nfc_card)

        when {
            adapter == null -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = getString(R.string.nfccard_not_supported)
            }
            applying -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = getString(R.string.nfccard_tile_applying)
            }
            activeCard != null -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = activeCard.name
            }
            cards.isEmpty() -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.nfccard_tile_no_cards)
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.nfccard_tile_default)
            }
        }
        tile.updateTile()
    }
}
