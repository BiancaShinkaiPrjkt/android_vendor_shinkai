/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.mocklocation

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.util.Locale

class MockLocationTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        MockLocationEngine.refreshState(this)
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val state = MockLocationEngine.uiState.value
        if (!state.config.hasConfiguredPoint && !state.isMocking) {
            val intent = Intent(this, MockLocationActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pi)
            return
        }
        if (state.isMocking) {
            MockLocationEngine.stopMocking(this)
        } else {
            MockLocationEngine.startMocking(this)
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val state = MockLocationEngine.uiState.value
        val favName = state.config.activeFavoriteId?.let { id ->
            state.favorites.firstOrNull { it.id == id }?.name
        }
        tile.label = getString(R.string.mock_location_title)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_mock_location)
        when {
            state.isMocking -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = favName ?: String.format(
                    Locale.US,
                    "%.4f, %.4f",
                    state.liveLatitude,
                    state.liveLongitude,
                )
            }
            !state.config.hasConfiguredPoint -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.tile_subtitle_unconfigured)
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.tile_subtitle_off)
            }
        }
        tile.updateTile()
    }
}
