/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.mocklocation

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object MockLocationEngine {
    private val _uiState = MutableStateFlow(MockLocationUiState())
    val uiState: StateFlow<MockLocationUiState> = _uiState.asStateFlow()

    fun refreshState(context: Context) {
        val appContext = context.applicationContext
        val cfg = MockLocationRepository.loadConfig(appContext)
        val hideCfg = MockLocationRepository.loadHideMockConfig(appContext)
        val favs = MockLocationRepository.loadFavorites(appContext)
        val mocking = MockLocationRepository.isMocking(appContext)
        _uiState.update { cur ->
            cur.copy(
                isMocking = mocking,
                liveLatitude = if (mocking) cur.liveLatitude else cfg.latitude,
                liveLongitude = if (mocking) cur.liveLongitude else cfg.longitude,
                config = cfg,
                hideMockConfig = hideCfg,
                favorites = favs,
            )
        }
    }

    fun startMocking(context: Context) {
        val appContext = context.applicationContext
        _uiState.update { it.copy(lastError = null) }
        MockLocationService.start(appContext)
        requestTileUpdate(appContext)
    }

    fun stopMocking(context: Context) {
        val appContext = context.applicationContext
        MockLocationService.stop(appContext)
        requestTileUpdate(appContext)
    }

    fun updateCoordinates(
        context: Context,
        latitude: Double,
        longitude: Double,
        altitude: Double? = null,
        favoriteId: String? = null,
    ) {
        val appContext = context.applicationContext
        val updated = _uiState.value.config.copy(
            latitude = latitude.coerceIn(-85.0, 85.0),
            longitude = ((longitude + 540.0) % 360.0) - 180.0,
            altitude = altitude ?: _uiState.value.config.altitude,
            activeFavoriteId = favoriteId,
            hasConfiguredPoint = true,
        )
        MockLocationRepository.saveConfig(appContext, updated)
        _uiState.update {
            it.copy(
                config = updated,
                liveLatitude = updated.latitude,
                liveLongitude = updated.longitude,
            )
        }
        if (_uiState.value.isMocking) {
            MockLocationService.updateConfig(appContext)
        }
        requestTileUpdate(appContext)
    }

    fun updateConfig(context: Context, transform: (MockLocationConfig) -> MockLocationConfig) {
        val appContext = context.applicationContext
        val updated = transform(_uiState.value.config)
        MockLocationRepository.saveConfig(appContext, updated)
        _uiState.update { it.copy(config = updated) }
        if (_uiState.value.isMocking) {
            MockLocationService.updateConfig(appContext)
        }
        requestTileUpdate(appContext)
    }

    fun updateHideMockConfig(context: Context, config: HideMockConfig) {
        val appContext = context.applicationContext
        MockLocationRepository.saveHideMockConfig(appContext, config)
        _uiState.update { it.copy(hideMockConfig = config) }
    }

    fun addFavorite(context: Context, name: String) {
        val appContext = context.applicationContext
        val cfg = _uiState.value.config
        val (updatedList, created) = MockLocationRepository.addFavorite(
            appContext,
            name,
            cfg.latitude,
            cfg.longitude,
            cfg.altitude,
        )
        val updatedCfg = cfg.copy(activeFavoriteId = created.id, hasConfiguredPoint = true)
        MockLocationRepository.saveConfig(appContext, updatedCfg)
        _uiState.update { it.copy(favorites = updatedList, config = updatedCfg) }
        requestTileUpdate(appContext)
    }

    fun deleteFavorite(context: Context, id: String) {
        val appContext = context.applicationContext
        val updatedList = MockLocationRepository.deleteFavorite(appContext, id)
        val curCfg = _uiState.value.config
        val updatedCfg = if (curCfg.activeFavoriteId == id) {
            curCfg.copy(activeFavoriteId = null).also {
                MockLocationRepository.saveConfig(appContext, it)
            }
        } else {
            curCfg
        }
        _uiState.update { it.copy(favorites = updatedList, config = updatedCfg) }
        requestTileUpdate(appContext)
    }

    fun onLiveLocationPushed(lat: Double, lon: Double) {
        _uiState.update { cur ->
            if (cur.isMocking) cur.copy(liveLatitude = lat, liveLongitude = lon) else cur
        }
    }

    fun onServiceStateChanged(context: Context, mocking: Boolean) {
        _uiState.update { it.copy(isMocking = mocking) }
        requestTileUpdate(context)
    }

    fun onServiceError(context: Context, message: String) {
        _uiState.update { it.copy(isMocking = false, lastError = message) }
        requestTileUpdate(context)
    }

    fun requestTileUpdate(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, MockLocationTileService::class.java),
            )
        }
    }
}
