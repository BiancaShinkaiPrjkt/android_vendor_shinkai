/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.mocklocation

import java.util.UUID

enum class MotionMode {
    STATIC,
    NATURAL_DRIFT,
    SLOW_WALK,
}

data class MockLocationConfig(
    val latitude: Double = 37.4219983,
    val longitude: Double = -122.084,
    val altitude: Double = 12.0,
    val accuracyMeters: Float = 4.5f,
    val updateIntervalMs: Long = 1000L,
    val motionMode: MotionMode = MotionMode.NATURAL_DRIFT,
    val jitterRadiusMeters: Float = 4.0f,
    val walkRadiusMeters: Float = 25.0f,
    val walkSpeedMps: Float = 1.3f,
    val activeFavoriteId: String? = null,
    val hasConfiguredPoint: Boolean = false,
)

data class FavoriteLocation(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val altitude: Double = 12.0,
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class HideMockConfig(
    val enabled: Boolean = false,
    val hideAllApps: Boolean = false,
    val packages: Set<String> = emptySet(),
)

data class AppTargetEntry(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
)

data class NominatimResult(
    val displayName: String,
    val latitude: Double,
    val longitude: Double,
)

data class MockLocationUiState(
    val isMocking: Boolean = false,
    val liveLatitude: Double = 37.4219983,
    val liveLongitude: Double = -122.084,
    val config: MockLocationConfig = MockLocationConfig(),
    val hideMockConfig: HideMockConfig = HideMockConfig(),
    val favorites: List<FavoriteLocation> = emptyList(),
    val lastError: String? = null,
)
