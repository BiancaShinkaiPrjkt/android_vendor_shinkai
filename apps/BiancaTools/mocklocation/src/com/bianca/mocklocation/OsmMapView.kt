/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.mocklocation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

private const val TILE_PX = 256.0
private const val MIN_ZOOM = 3
private const val MAX_NATIVE_ZOOM = 19
private const val MAX_ZOOM = 21

@Composable
fun OsmMapView(
    selectedLat: Double,
    selectedLon: Double,
    liveLat: Double,
    liveLon: Double,
    isMocking: Boolean,
    accuracyMeters: Float = 5f,
    favorites: List<FavoriteLocation> = emptyList(),
    onSelectCoordinates: (Double, Double) -> Unit,
    onCenterRealGps: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var zoom by remember { mutableIntStateOf(15) }
    var pinchAccum by remember { mutableStateOf(1f) }
    var centerLat by remember(selectedLat) { mutableStateOf(selectedLat) }
    var centerLon by remember(selectedLon) { mutableStateOf(selectedLon) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var tileTick by remember { mutableIntStateOf(0) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val bgColor = MaterialTheme.colorScheme.surfaceContainerHigh

    val n = 2.0.pow(zoom)
    val centerWorldX = lonToWorldX(centerLon, n)
    val centerWorldY = latToWorldY(centerLat, n)

    LaunchedEffect(centerLat, centerLon, zoom, canvasSize) {
        if (canvasSize.width == 0 || canvasSize.height == 0) return@LaunchedEffect
        val halfW = canvasSize.width / 2.0
        val halfH = canvasSize.height / 2.0
        val minTx = floor((centerWorldX - halfW) / TILE_PX).toInt()
        val maxTx = floor((centerWorldX + halfW) / TILE_PX).toInt()
        val minTy = floor((centerWorldY - halfH) / TILE_PX).toInt().coerceIn(0, n.toInt() - 1)
        val maxTy = floor((centerWorldY + halfH) / TILE_PX).toInt().coerceIn(0, n.toInt() - 1)
        val total = n.toInt()
        val tileZoom = zoom.coerceAtMost(MAX_NATIVE_ZOOM)
        val overZoomScale = 1 shl (zoom - tileZoom)
        for (tx in minTx..maxTx) {
            val wrappedX = ((tx % total) + total) % total
            for (ty in minTy..maxTy) {
                val srcTx = wrappedX / overZoomScale
                val srcTy = ty / overZoomScale
                if (OsmTileStore.getCachedTile(tileZoom, srcTx, srcTy) == null) {
                    launch {
                        val bmp = OsmTileStore.loadTile(context, tileZoom, srcTx, srcTy)
                        if (bmp != null) tileTick++
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor)
            .onSizeChanged { canvasSize = it },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val w = size.width.toDouble()
                        val h = size.height.toDouble()
                        val curN = 2.0.pow(zoom)
                        val curCenterX = lonToWorldX(centerLon, curN)
                        val curCenterY = latToWorldY(centerLat, curN)
                        val worldX = curCenterX + (offset.x - w / 2.0)
                        val worldY = curCenterY + (offset.y - h / 2.0)
                        val lat = worldYToLat(worldY, curN)
                        val lon = worldXToLon(worldX, curN)
                        onSelectCoordinates(lat, lon)
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        val zN = 2.0.pow(zoom)
                        val curX = lonToWorldX(centerLon, zN) - pan.x
                        val curY = latToWorldY(centerLat, zN) - pan.y
                        centerLat = worldYToLat(curY, zN)
                        centerLon = worldXToLon(curX, zN)

                        if (zoomChange != 1f) {
                            pinchAccum *= zoomChange
                            if (pinchAccum >= 1.35f) {
                                zoom = (zoom + 1).coerceAtMost(MAX_ZOOM)
                                pinchAccum = 1f
                            } else if (pinchAccum <= 0.72f) {
                                zoom = (zoom - 1).coerceAtLeast(MIN_ZOOM)
                                pinchAccum = 1f
                            }
                        }
                    }
                },
        ) {
            @Suppress("UNUSED_EXPRESSION")
            tileTick
            val w = size.width.toDouble()
            val h = size.height.toDouble()
            val curN = 2.0.pow(zoom)
            val total = curN.toInt()
            val cX = lonToWorldX(centerLon, curN)
            val cY = latToWorldY(centerLat, curN)
            val minTx = floor((cX - w / 2.0) / TILE_PX).toInt()
            val maxTx = floor((cX + w / 2.0) / TILE_PX).toInt()
            val minTy = floor((cY - h / 2.0) / TILE_PX).toInt().coerceIn(0, total - 1)
            val maxTy = floor((cY + h / 2.0) / TILE_PX).toInt().coerceIn(0, total - 1)

            val tileZoom = zoom.coerceAtMost(MAX_NATIVE_ZOOM)
            val overZoomScale = 1 shl (zoom - tileZoom)
            for (tx in minTx..maxTx) {
                val wrappedX = ((tx % total) + total) % total
                for (ty in minTy..maxTy) {
                    val left = (tx * TILE_PX - cX + w / 2.0).roundToInt()
                    val top = (ty * TILE_PX - cY + h / 2.0).roundToInt()
                    val srcTx = wrappedX / overZoomScale
                    val srcTy = ty / overZoomScale
                    val bmp = OsmTileStore.getCachedTile(tileZoom, srcTx, srcTy)
                    if (bmp != null) {
                        if (overZoomScale == 1) {
                            drawImage(
                                image = bmp,
                                dstOffset = IntOffset(left, top),
                                dstSize = IntSize(TILE_PX.toInt(), TILE_PX.toInt()),
                            )
                        } else {
                            val subW = (bmp.width / overZoomScale).coerceAtLeast(1)
                            val subH = (bmp.height / overZoomScale).coerceAtLeast(1)
                            val srcX = (wrappedX % overZoomScale) * subW
                            val srcY = (ty % overZoomScale) * subH
                            drawImage(
                                image = bmp,
                                srcOffset = IntOffset(srcX, srcY),
                                srcSize = IntSize(subW, subH),
                                dstOffset = IntOffset(left, top),
                                dstSize = IntSize(TILE_PX.toInt(), TILE_PX.toInt()),
                            )
                        }
                    } else {
                        drawRect(
                            color = gridColor,
                            topLeft = Offset(left.toFloat(), top.toFloat()),
                            size = androidx.compose.ui.geometry.Size(TILE_PX.toFloat(), TILE_PX.toFloat()),
                            style = Stroke(width = 1f),
                        )
                    }
                }
            }

            // Saved favorite pins
            for (fav in favorites) {
                val fx = (lonToWorldX(fav.longitude, curN) - cX + w / 2.0).toFloat()
                val fy = (latToWorldY(fav.latitude, curN) - cY + h / 2.0).toFloat()
                if (fx in -24f..(w.toFloat() + 24f) && fy in -24f..(h.toFloat() + 24f)) {
                    drawCircle(color = Color.White, radius = 7f, center = Offset(fx, fy))
                    drawCircle(color = secondaryColor, radius = 5f, center = Offset(fx, fy))
                }
            }

            // Selected target pin + accuracy radius
            val selX = (lonToWorldX(selectedLon, curN) - cX + w / 2.0).toFloat()
            val selY = (latToWorldY(selectedLat, curN) - cY + h / 2.0).toFloat()
            val metersPerPx = (156543.03392 * cos(Math.toRadians(selectedLat))) / curN
            val accPx = (accuracyMeters / metersPerPx.coerceAtLeast(0.05)).toFloat().coerceIn(14f, 140f)
            drawCircle(color = primaryColor.copy(alpha = 0.14f), radius = accPx, center = Offset(selX, selY))
            drawCircle(color = primaryColor.copy(alpha = 0.35f), radius = accPx, center = Offset(selX, selY), style = Stroke(width = 1.5f))
            drawCircle(color = Color.White, radius = 10f, center = Offset(selX, selY))
            drawCircle(color = primaryColor, radius = 7f, center = Offset(selX, selY))

            // Live simulated dot when mocking
            if (isMocking) {
                val lx = (lonToWorldX(liveLon, curN) - cX + w / 2.0).toFloat()
                val ly = (latToWorldY(liveLat, curN) - cY + h / 2.0).toFloat()
                drawCircle(color = tertiaryColor.copy(alpha = 0.25f), radius = 16f, center = Offset(lx, ly))
                drawCircle(color = tertiaryColor, radius = 5f, center = Offset(lx, ly))
            }
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
        ) {
            Column(
                modifier = Modifier.padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val neutralBtnColors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                val gpsBtnColors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                FilledTonalIconButton(
                    onClick = { zoom = (zoom + 1).coerceAtMost(MAX_ZOOM) },
                    colors = neutralBtnColors,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                FilledTonalIconButton(
                    onClick = { zoom = (zoom - 1).coerceAtLeast(MIN_ZOOM) },
                    colors = neutralBtnColors,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                FilledTonalIconButton(
                    onClick = {
                        if (isMocking) {
                            centerLat = liveLat
                            centerLon = liveLon
                        } else {
                            onCenterRealGps()
                        }
                    },
                    colors = gpsBtnColors,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

private fun lonToWorldX(lon: Double, n: Double): Double = ((lon + 180.0) / 360.0) * n * TILE_PX

private fun latToWorldY(lat: Double, n: Double): Double {
    val rad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
    val y = (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0
    return y * n * TILE_PX
}

private fun worldXToLon(x: Double, n: Double): Double =
    ((x / (n * TILE_PX)) * 360.0 - 180.0 + 540.0) % 360.0 - 180.0

private fun worldYToLat(y: Double, n: Double): Double {
    val p = PI * (1.0 - 2.0 * (y / (n * TILE_PX)))
    return Math.toDegrees(atan(sinh(p))).coerceIn(-85.0, 85.0)
}
