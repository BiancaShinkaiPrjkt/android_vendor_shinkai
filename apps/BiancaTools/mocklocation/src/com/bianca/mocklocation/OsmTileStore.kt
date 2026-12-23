/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.mocklocation

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

object OsmTileStore {
    private const val MAX_MEM_TILES = 96
    private const val FAILED_BACKOFF_MS = 30_000L
    private val memCache = object : LruCache<String, ImageBitmap>(MAX_MEM_TILES) {}
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val failedUntilMs = ConcurrentHashMap<String, Long>()

    fun getCachedTile(z: Int, x: Int, y: Int): ImageBitmap? = memCache.get("$z/$x/$y")

    suspend fun loadTile(context: Context, z: Int, x: Int, y: Int): ImageBitmap? {
        val key = "$z/$x/$y"
        memCache.get(key)?.let { return it }
        val now = System.currentTimeMillis()
        val retryAt = failedUntilMs[key]
        if (retryAt != null && now < retryAt) return null
        if (!inFlight.add(key)) return null
        return try {
            withContext(Dispatchers.IO) {
                val cacheFile = File(context.cacheDir, "osm_tiles/$z/$x/$y.png")
                if (cacheFile.exists() && cacheFile.length() > 0L) {
                    BitmapFactory.decodeFile(cacheFile.absolutePath)?.asImageBitmap()?.also {
                        memCache.put(key, it)
                        failedUntilMs.remove(key)
                        return@withContext it
                    }
                }
                val url = URL("https://tile.openstreetmap.org/$z/$x/$y.png")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 7000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "BiancaMockLocation/1.0 (Android)")
                    setRequestProperty("Accept", "image/png,image/*;q=0.8")
                }
                try {
                    if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                        failedUntilMs[key] = System.currentTimeMillis() + FAILED_BACKOFF_MS
                        return@withContext null
                    }
                    val bytes = conn.inputStream.use { it.readBytes() }
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        ?: run {
                            failedUntilMs[key] = System.currentTimeMillis() + FAILED_BACKOFF_MS
                            return@withContext null
                        }
                    cacheFile.parentFile?.mkdirs()
                    runCatching { cacheFile.writeBytes(bytes) }
                    memCache.put(key, bmp)
                    failedUntilMs.remove(key)
                    bmp
                } finally {
                    conn.disconnect()
                }
            }
        } catch (_: Throwable) {
            failedUntilMs[key] = System.currentTimeMillis() + FAILED_BACKOFF_MS
            null
        } finally {
            inFlight.remove(key)
        }
    }
}
