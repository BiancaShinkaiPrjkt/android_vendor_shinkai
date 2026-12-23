/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.mocklocation

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object MockLocationRepository {
    private const val PREFS_NAME = "bianca_mocklocation_prefs"
    private const val KEY_LAT = "lat"
    private const val KEY_LON = "lon"
    private const val KEY_ALT = "alt"
    private const val KEY_ACC = "accuracy"
    private const val KEY_INTERVAL = "interval_ms"
    private const val KEY_MOTION = "motion_mode"
    private const val KEY_JITTER = "jitter_m"
    private const val KEY_WALK_RADIUS = "walk_radius_m"
    private const val KEY_WALK_SPEED = "walk_speed_mps"
    private const val KEY_ACTIVE_FAV = "active_fav_id"
    private const val KEY_HAS_POINT = "has_configured_point"
    private const val KEY_IS_MOCKING = "is_mocking"
    private const val KEY_FAVORITES = "favorites_json"

    const val GLOBAL_HIDE_ENABLED = "bianca_mock_hide_enabled"
    const val GLOBAL_HIDE_MODE = "bianca_mock_hide_mode"
    const val GLOBAL_HIDE_PACKAGES = "bianca_mock_hide_packages"

    private fun prefs(context: Context): SharedPreferences =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadConfig(context: Context): MockLocationConfig {
        val p = prefs(context)
        val motion = runCatching {
            MotionMode.valueOf(p.getString(KEY_MOTION, MotionMode.NATURAL_DRIFT.name)!!)
        }.getOrDefault(MotionMode.NATURAL_DRIFT)
        return MockLocationConfig(
            latitude = p.getString(KEY_LAT, null)?.toDoubleOrNull() ?: 37.4219983,
            longitude = p.getString(KEY_LON, null)?.toDoubleOrNull() ?: -122.084,
            altitude = p.getString(KEY_ALT, null)?.toDoubleOrNull() ?: 12.0,
            accuracyMeters = p.getFloat(KEY_ACC, 4.5f),
            updateIntervalMs = p.getLong(KEY_INTERVAL, 1000L).coerceIn(250L, 10000L),
            motionMode = motion,
            jitterRadiusMeters = p.getFloat(KEY_JITTER, 4.0f),
            walkRadiusMeters = p.getFloat(KEY_WALK_RADIUS, 25.0f),
            walkSpeedMps = p.getFloat(KEY_WALK_SPEED, 1.3f),
            activeFavoriteId = p.getString(KEY_ACTIVE_FAV, null),
            hasConfiguredPoint = p.getBoolean(KEY_HAS_POINT, false),
        )
    }

    fun saveConfig(context: Context, config: MockLocationConfig) {
        prefs(context).edit()
            .putString(KEY_LAT, config.latitude.toString())
            .putString(KEY_LON, config.longitude.toString())
            .putString(KEY_ALT, config.altitude.toString())
            .putFloat(KEY_ACC, config.accuracyMeters)
            .putLong(KEY_INTERVAL, config.updateIntervalMs)
            .putString(KEY_MOTION, config.motionMode.name)
            .putFloat(KEY_JITTER, config.jitterRadiusMeters)
            .putFloat(KEY_WALK_RADIUS, config.walkRadiusMeters)
            .putFloat(KEY_WALK_SPEED, config.walkSpeedMps)
            .putString(KEY_ACTIVE_FAV, config.activeFavoriteId)
            .putBoolean(KEY_HAS_POINT, config.hasConfiguredPoint)
            .apply()
    }

    fun isMocking(context: Context): Boolean =
        prefs(context).getBoolean(KEY_IS_MOCKING, false)

    fun setMocking(context: Context, mocking: Boolean) {
        prefs(context).edit().putBoolean(KEY_IS_MOCKING, mocking).apply()
    }

    fun loadFavorites(context: Context): List<FavoriteLocation> {
        val raw = prefs(context).getString(KEY_FAVORITES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val lat = obj.optDouble("lat", Double.NaN)
                    val lon = obj.optDouble("lon", Double.NaN)
                    if (lat.isNaN() || lon.isNaN()) continue
                    add(
                        FavoriteLocation(
                            id = obj.optString("id", "").ifEmpty { UUID.randomUUID().toString() },
                            name = obj.optString("name", ""),
                            latitude = lat,
                            longitude = lon,
                            altitude = obj.optDouble("alt", 12.0),
                            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveFavorites(context: Context, favorites: List<FavoriteLocation>) {
        val array = JSONArray()
        favorites.forEach { fav ->
            array.put(
                JSONObject().apply {
                    put("id", fav.id)
                    put("name", fav.name)
                    put("lat", fav.latitude)
                    put("lon", fav.longitude)
                    put("alt", fav.altitude)
                    put("createdAtMs", fav.createdAtMs)
                },
            )
        }
        prefs(context).edit().putString(KEY_FAVORITES, array.toString()).apply()
    }

    fun addFavorite(
        context: Context,
        name: String,
        latitude: Double,
        longitude: Double,
        altitude: Double,
    ): Pair<List<FavoriteLocation>, FavoriteLocation> {
        val item = FavoriteLocation(
            name = name.trim(),
            latitude = latitude,
            longitude = longitude,
            altitude = altitude,
        )
        val updated = loadFavorites(context) + item
        saveFavorites(context, updated)
        return updated to item
    }

    fun deleteFavorite(context: Context, id: String): List<FavoriteLocation> {
        val updated = loadFavorites(context).filterNot { it.id == id }
        saveFavorites(context, updated)
        return updated
    }

    fun loadHideMockConfig(context: Context): HideMockConfig {
        val cr = context.contentResolver
        val enabled = Settings.Global.getInt(cr, GLOBAL_HIDE_ENABLED, 0) == 1
        val mode = Settings.Global.getInt(cr, GLOBAL_HIDE_MODE, 0)
        val pkgsRaw = Settings.Global.getString(cr, GLOBAL_HIDE_PACKAGES).orEmpty()
        val pkgs = pkgsRaw.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        return HideMockConfig(
            enabled = enabled,
            hideAllApps = mode == 1,
            packages = pkgs,
        )
    }

    fun saveHideMockConfig(context: Context, config: HideMockConfig) {
        val cr = context.contentResolver
        runCatching {
            Settings.Global.putInt(cr, GLOBAL_HIDE_ENABLED, if (config.enabled) 1 else 0)
            Settings.Global.putInt(cr, GLOBAL_HIDE_MODE, if (config.hideAllApps) 1 else 0)
            Settings.Global.putString(
                cr,
                GLOBAL_HIDE_PACKAGES,
                config.packages.sorted().joinToString(","),
            )
        }
    }
}
