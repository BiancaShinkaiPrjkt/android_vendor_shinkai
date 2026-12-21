/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.mocklocation

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.settingslib.spa.framework.theme.SettingsShape
import com.bianca.tools.ui.components.BiancaExpressiveSwitch
import com.bianca.tools.ui.components.SettingsSectionCard
import com.bianca.tools.ui.components.SettingsToggleRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

private enum class MockLocationTab {
    MAP,
    COORDS_FAVORITES,
    HIDE_MOCK,
}

@Composable
fun MockLocationScreen(snackbarHostState: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by MockLocationEngine.uiState.collectAsState()
    val cfg = state.config
    val hideCfg = state.hideMockConfig

    var selectedTab by remember { mutableStateOf(MockLocationTab.MAP) }
    var showAddFavDialog by remember { mutableStateOf(false) }
    var editingFav by remember { mutableStateOf<FavoriteLocation?>(null) }
    var showAppPickerDialog by remember { mutableStateOf(false) }
    var fetchingRealGps by remember { mutableStateOf(false) }

    fun showMsg(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    fun centerOnRealGps() {
        val lm = context.getSystemService(LocationManager::class.java)
        if (lm == null) {
            showMsg(context.getString(R.string.err_real_gps_unavailable))
            return
        }
        val providers = listOf(
            LocationManager.FUSED_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )
        val cached = providers.mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }.filter { !it.isMock }.maxByOrNull { it.time }
        if (cached != null) {
            MockLocationEngine.updateCoordinates(
                context,
                cached.latitude,
                cached.longitude,
                cached.altitude,
            )
            return
        }
        if (fetchingRealGps) return
        fetchingRealGps = true
        val queryProviders = listOf(
            LocationManager.FUSED_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
        ).filter { p -> runCatching { lm.isProviderEnabled(p) }.getOrDefault(false) }
        if (queryProviders.isEmpty()) {
            fetchingRealGps = false
            showMsg(context.getString(R.string.err_real_gps_unavailable))
            return
        }
        val handler = Handler(Looper.getMainLooper())
        val signals = mutableListOf<CancellationSignal>()
        var settled = false
        var remaining = queryProviders.size
        val timeoutRunnable = Runnable {
            if (!settled) {
                settled = true
                signals.forEach { runCatching { it.cancel() } }
                fetchingRealGps = false
                showMsg(context.getString(R.string.err_real_gps_unavailable))
            }
        }
        handler.postDelayed(timeoutRunnable, 5_000L)
        queryProviders.forEach { provider ->
            val signal = CancellationSignal()
            signals.add(signal)
            val started = runCatching {
                lm.getCurrentLocation(provider, signal, context.mainExecutor) { loc: Location? ->
                    if (settled) return@getCurrentLocation
                    if (loc != null && !loc.isMock) {
                        settled = true
                        handler.removeCallbacks(timeoutRunnable)
                        signals.forEach { runCatching { it.cancel() } }
                        fetchingRealGps = false
                        MockLocationEngine.updateCoordinates(
                            context,
                            loc.latitude,
                            loc.longitude,
                            loc.altitude,
                        )
                    } else {
                        remaining--
                        if (remaining <= 0) {
                            settled = true
                            handler.removeCallbacks(timeoutRunnable)
                            fetchingRealGps = false
                            showMsg(context.getString(R.string.err_real_gps_unavailable))
                        }
                    }
                }
                true
            }.getOrDefault(false)
            if (!started) {
                remaining--
                if (remaining <= 0 && !settled) {
                    settled = true
                    handler.removeCallbacks(timeoutRunnable)
                    fetchingRealGps = false
                    showMsg(context.getString(R.string.err_real_gps_unavailable))
                }
            }
        }
    }

    StatusBannerCard(
        isMocking = state.isMocking,
        liveLat = state.liveLatitude,
        liveLon = state.liveLongitude,
        lastError = state.lastError,
        onToggle = {
            if (state.isMocking) {
                MockLocationEngine.stopMocking(context)
            } else {
                MockLocationEngine.startMocking(context)
            }
        },
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            MockLocationTab.MAP to stringResource(R.string.tab_map),
            MockLocationTab.COORDS_FAVORITES to stringResource(R.string.tab_coords_favorites),
            MockLocationTab.HIDE_MOCK to stringResource(R.string.tab_hide_mock),
        ).forEach { (tab, label) ->
            val active = selectedTab == tab
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .clickable { selectedTab = tab },
                shape = RoundedCornerShape(50),
                color = if (active) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceBright
                },
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (active) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    when (selectedTab) {
        MockLocationTab.MAP -> {
            MapPickerSectionCard(
                config = cfg,
                liveLat = state.liveLatitude,
                liveLon = state.liveLongitude,
                isMocking = state.isMocking,
                favorites = state.favorites,
                onSelectCoordinates = { lat, lon ->
                    MockLocationEngine.updateCoordinates(context, lat, lon)
                },
                onSaveFavorite = { showAddFavDialog = true },
                onCenterRealGps = ::centerOnRealGps,
                onError = ::showMsg,
            )

            MotionSimulationCard(
                config = cfg,
                onUpdate = { transform -> MockLocationEngine.updateConfig(context, transform) },
            )
        }

        MockLocationTab.COORDS_FAVORITES -> {
            ManualCoordinatesCard(
                config = cfg,
                onApply = { lat, lon, alt, acc ->
                    MockLocationEngine.updateConfig(context) { cur ->
                        cur.copy(accuracyMeters = acc.coerceIn(1f, 100f))
                    }
                    MockLocationEngine.updateCoordinates(context, lat, lon, alt)
                },
                onInvalid = { showMsg(context.getString(R.string.err_invalid_coords)) },
            )

            SettingsSectionCard(title = stringResource(R.string.fav_title)) {
                if (state.favorites.isEmpty()) {
                    Text(
                        text = stringResource(R.string.fav_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.favorites.forEach { fav ->
                            FavoriteLocationRow(
                                favorite = fav,
                                selected = fav.id == cfg.activeFavoriteId,
                                onSelect = {
                                    MockLocationEngine.updateCoordinates(
                                        context,
                                        fav.latitude,
                                        fav.longitude,
                                        fav.altitude,
                                        fav.id,
                                    )
                                },
                                onEdit = { editingFav = fav },
                                onDelete = { MockLocationEngine.deleteFavorite(context, fav.id) },
                            )
                        }
                    }
                }
            }
        }

        MockLocationTab.HIDE_MOCK -> {
            HideMockControlCard(
                hideConfig = hideCfg,
                onUpdate = { MockLocationEngine.updateHideMockConfig(context, it) },
                onOpenAppPicker = { showAppPickerDialog = true },
            )
        }
    }

    if (showAddFavDialog) {
        FavoriteEditDialog(
            initialName = "",
            onDismiss = { showAddFavDialog = false },
            onSave = { name ->
                MockLocationEngine.addFavorite(context, name)
                showAddFavDialog = false
            },
        )
    }

    editingFav?.let { fav ->
        FavoriteEditDialog(
            initialName = fav.name,
            onDismiss = { editingFav = null },
            onSave = { newName ->
                val updated = state.favorites.map {
                    if (it.id == fav.id) it.copy(name = newName.trim()) else it
                }
                MockLocationRepository.saveFavorites(context, updated)
                MockLocationEngine.refreshState(context)
                editingFav = null
            },
        )
    }

    if (showAppPickerDialog) {
        HideMockAppPickerDialog(
            selectedPackages = hideCfg.packages,
            onDismiss = { showAppPickerDialog = false },
            onSave = { pkgs ->
                MockLocationEngine.updateHideMockConfig(context, hideCfg.copy(packages = pkgs))
                showAppPickerDialog = false
            },
        )
    }
}

@Composable
private fun StatusBannerCard(
    isMocking: Boolean,
    liveLat: Double,
    liveLon: Double,
    lastError: String?,
    onToggle: () -> Unit,
) {
    val containerColor = if (isMocking) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceBright
    }
    val contentColor = if (isMocking) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val shape = SettingsShape.CornerLarge2
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape),
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isMocking) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = if (isMocking) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isMocking) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                ),
                        )
                        Text(
                            text = if (isMocking) {
                                stringResource(R.string.status_active)
                            } else {
                                stringResource(R.string.status_inactive)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor,
                        )
                    }
                    Text(
                        text = stringResource(R.string.status_coords, liveLat, liveLon),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = contentColor.copy(alpha = 0.82f),
                    )
                }
            }
            if (lastError != null) {
                Text(
                    text = lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Button(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = if (isMocking) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = if (isMocking) {
                        stringResource(R.string.status_stop)
                    } else {
                        stringResource(R.string.status_start)
                    },
                )
            }
        }
    }
}

@Composable
private fun MapPickerSectionCard(
    config: MockLocationConfig,
    liveLat: Double,
    liveLon: Double,
    isMocking: Boolean,
    favorites: List<FavoriteLocation>,
    onSelectCoordinates: (Double, Double) -> Unit,
    onSaveFavorite: () -> Unit,
    onCenterRealGps: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<NominatimResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    SettingsSectionCard(
        title = stringResource(R.string.map_title),
        subtitle = stringResource(R.string.map_subtitle),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.map_search_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f),
            )
            FilledTonalIconButton(
                onClick = {
                    scope.launch {
                        searching = true
                        val res = NominatimGeocoder.search(searchQuery)
                        searching = false
                        res.onSuccess { list ->
                            searchResults = list
                            if (list.isEmpty()) onError(context.getString(R.string.err_no_results))
                        }.onFailure {
                            onError(context.getString(R.string.err_search_failed))
                        }
                    }
                },
                enabled = !searching && searchQuery.isNotBlank(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier.size(48.dp),
            ) {
                if (searching) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
        }

        if (searchResults.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                searchResults.forEach { item ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectCoordinates(item.latitude, item.longitude)
                                searchResults = emptyList()
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Place, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = item.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        OsmMapView(
            selectedLat = config.latitude,
            selectedLon = config.longitude,
            liveLat = liveLat,
            liveLon = liveLon,
            isMocking = isMocking,
            accuracyMeters = config.accuracyMeters,
            favorites = favorites,
            onSelectCoordinates = onSelectCoordinates,
            onCenterRealGps = onCenterRealGps,
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onCenterRealGps,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.map_use_current))
            }
            FilledTonalButton(
                onClick = onSaveFavorite,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.map_save_favorite))
            }
        }
    }
}

@Composable
private fun MotionSimulationCard(
    config: MockLocationConfig,
    onUpdate: ((MockLocationConfig) -> MockLocationConfig) -> Unit,
) {
    SettingsSectionCard(
        title = stringResource(R.string.motion_title),
        subtitle = stringResource(R.string.motion_subtitle),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = config.motionMode == MotionMode.STATIC,
                onClick = { onUpdate { it.copy(motionMode = MotionMode.STATIC) } },
                label = { Text(stringResource(R.string.motion_static)) },
            )
            FilterChip(
                selected = config.motionMode == MotionMode.NATURAL_DRIFT,
                onClick = { onUpdate { it.copy(motionMode = MotionMode.NATURAL_DRIFT) } },
                label = { Text(stringResource(R.string.motion_drift)) },
            )
            FilterChip(
                selected = config.motionMode == MotionMode.SLOW_WALK,
                onClick = { onUpdate { it.copy(motionMode = MotionMode.SLOW_WALK) } },
                label = { Text(stringResource(R.string.motion_walk)) },
            )
        }

        Text(
            text = stringResource(R.string.motion_interval, config.updateIntervalMs.toInt()),
            style = MaterialTheme.typography.bodySmall,
        )
        Slider(
            value = config.updateIntervalMs.toFloat(),
            onValueChange = { v ->
                val snapped = (v / 250f).roundToInt() * 250L
                onUpdate { it.copy(updateIntervalMs = snapped.coerceIn(250L, 5000L)) }
            },
            valueRange = 250f..5000f,
        )

        if (config.motionMode == MotionMode.NATURAL_DRIFT) {
            Text(
                text = stringResource(R.string.motion_drift_radius, config.jitterRadiusMeters.roundToInt()),
                style = MaterialTheme.typography.bodySmall,
            )
            Slider(
                value = config.jitterRadiusMeters,
                onValueChange = { v -> onUpdate { it.copy(jitterRadiusMeters = v.coerceIn(1f, 30f)) } },
                valueRange = 1f..30f,
            )
        } else if (config.motionMode == MotionMode.SLOW_WALK) {
            Text(
                text = stringResource(R.string.motion_walk_radius, config.walkRadiusMeters.roundToInt()),
                style = MaterialTheme.typography.bodySmall,
            )
            Slider(
                value = config.walkRadiusMeters,
                onValueChange = { v -> onUpdate { it.copy(walkRadiusMeters = v.coerceIn(5f, 200f)) } },
                valueRange = 5f..200f,
            )
            Text(
                text = stringResource(R.string.motion_walk_speed, config.walkSpeedMps),
                style = MaterialTheme.typography.bodySmall,
            )
            Slider(
                value = config.walkSpeedMps,
                onValueChange = { v -> onUpdate { it.copy(walkSpeedMps = v.coerceIn(0.5f, 6.0f)) } },
                valueRange = 0.5f..6.0f,
            )
        }
    }
}

@Composable
private fun ManualCoordinatesCard(
    config: MockLocationConfig,
    onApply: (Double, Double, Double, Float) -> Unit,
    onInvalid: () -> Unit,
) {
    var latText by remember(config.latitude) { mutableStateOf(String.format(Locale.US, "%.6f", config.latitude)) }
    var lonText by remember(config.longitude) { mutableStateOf(String.format(Locale.US, "%.6f", config.longitude)) }
    var altText by remember(config.altitude) { mutableStateOf(String.format(Locale.US, "%.1f", config.altitude)) }
    var accText by remember(config.accuracyMeters) { mutableStateOf(String.format(Locale.US, "%.1f", config.accuracyMeters)) }

    SettingsSectionCard(title = stringResource(R.string.map_apply_coords)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = latText,
                onValueChange = { latText = it },
                label = { Text(stringResource(R.string.field_lat)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = lonText,
                onValueChange = { lonText = it },
                label = { Text(stringResource(R.string.field_lon)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = altText,
                onValueChange = { altText = it },
                label = { Text(stringResource(R.string.field_alt)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = accText,
                onValueChange = { accText = it },
                label = { Text(stringResource(R.string.field_acc)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Button(
            onClick = {
                val lat = latText.toDoubleOrNull()
                val lon = lonText.toDoubleOrNull()
                val alt = altText.toDoubleOrNull() ?: config.altitude
                val acc = accText.toFloatOrNull() ?: config.accuracyMeters
                if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                    onInvalid()
                } else {
                    onApply(lat, lon, alt, acc)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.map_apply_coords))
        }
    }
}

@Composable
private fun FavoriteLocationRow(
    favorite: FavoriteLocation,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) Modifier.border(BorderStroke(1.dp, MaterialTheme.colorScheme.primary), shape)
                else Modifier,
            )
            .clickable(onClick = onSelect),
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Place,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.size(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = favorite.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = String.format(Locale.US, "%.6f, %.6f", favorite.latitude, favorite.longitude),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.fav_delete), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun HideMockControlCard(
    hideConfig: HideMockConfig,
    onUpdate: (HideMockConfig) -> Unit,
    onOpenAppPicker: () -> Unit,
) {
    SettingsSectionCard(
        title = stringResource(R.string.hide_section_title),
        subtitle = stringResource(R.string.hide_section_summary),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                SettingsToggleRow(
                    title = stringResource(R.string.hide_enable_title),
                    subtitle = stringResource(R.string.hide_enable_summary),
                    checked = hideConfig.enabled,
                    onCheckedChange = { onUpdate(hideConfig.copy(enabled = it)) },
                )
            }
        }

        if (hideConfig.enabled) {
            Text(
                text = stringResource(R.string.hide_scope_title),
                style = MaterialTheme.typography.labelLarge,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !hideConfig.hideAllApps,
                    onClick = { onUpdate(hideConfig.copy(hideAllApps = false)) },
                    label = { Text(stringResource(R.string.hide_scope_selected)) },
                )
                FilterChip(
                    selected = hideConfig.hideAllApps,
                    onClick = { onUpdate(hideConfig.copy(hideAllApps = true)) },
                    label = { Text(stringResource(R.string.hide_scope_all)) },
                )
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (hideConfig.hideAllApps) {
                            stringResource(R.string.hide_scope_all_notice)
                        } else {
                            stringResource(R.string.hide_scope_selected_notice)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!hideConfig.hideAllApps) {
                FilledTonalButton(
                    onClick = onOpenAppPicker,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.hide_apps_title, hideConfig.packages.size))
                }
            }
        }
    }
}

@Composable
private fun FavoriteEditDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var favName by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fav_dialog_title)) },
        text = {
            OutlinedTextField(
                value = favName,
                onValueChange = { favName = it },
                placeholder = { Text(stringResource(R.string.fav_name_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { if (favName.isNotBlank()) onSave(favName) }) {
                Text(stringResource(R.string.fav_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.fav_cancel))
            }
        },
    )
}

@Composable
private fun HideMockAppPickerDialog(
    selectedPackages: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var apps by remember { mutableStateOf<List<AppTargetEntry>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var draftSelected by remember { mutableStateOf(selectedPackages) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { it.packageName != context.packageName }
                .map { info ->
                    val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                    AppTargetEntry(info.packageName, label, isSys)
                }
                .sortedBy { it.label.lowercase(Locale.ROOT) }
        }
        apps = loaded
        loading = false
    }

    val filtered = remember(apps, query, showSystem, draftSelected) {
        apps.filter { entry ->
            (showSystem || !entry.isSystemApp || entry.packageName in draftSelected) &&
                (query.isBlank() ||
                    entry.label.contains(query, ignoreCase = true) ||
                    entry.packageName.contains(query, ignoreCase = true))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hide_apps_title, draftSelected.size)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.hide_search_apps)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { showSystem = !showSystem },
                    ) {
                        BiancaExpressiveSwitch(checked = showSystem, onCheckedChange = { showSystem = it })
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.hide_show_system_apps), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { draftSelected = emptySet() }) {
                        Text(stringResource(R.string.hide_clear_selection))
                    }
                }
                if (loading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.hide_loading_apps), style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                    ) {
                        items(filtered, key = { it.packageName }) { entry ->
                            val checked = entry.packageName in draftSelected
                            HideAppRow(
                                entry = entry,
                                checked = checked,
                                onToggle = { isChecked ->
                                    draftSelected = if (isChecked) {
                                        draftSelected + entry.packageName
                                    } else {
                                        draftSelected - entry.packageName
                                    }
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(draftSelected) }) {
                Text(stringResource(R.string.fav_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.fav_cancel))
            }
        },
    )
}

@Composable
private fun HideAppRow(
    entry: AppTargetEntry,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onToggle)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.packageName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
