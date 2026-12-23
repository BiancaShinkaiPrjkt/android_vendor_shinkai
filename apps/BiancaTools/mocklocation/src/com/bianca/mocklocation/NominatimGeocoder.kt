/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.mocklocation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object NominatimGeocoder {
    suspend fun search(query: String, limit: Int = 5): Result<List<NominatimResult>> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext Result.success(emptyList())
            runCatching {
                val encoded = URLEncoder.encode(trimmed, "UTF-8")
                val url = URL(
                    "https://nominatim.openstreetmap.org/search?format=json&limit=$limit&q=$encoded",
                )
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("User-Agent", "BiancaMockLocation/1.0 (Android)")
                }
                try {
                    if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                        error("HTTP ${conn.responseCode}")
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val arr = JSONArray(body)
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val lat = obj.optString("lat").toDoubleOrNull() ?: continue
                            val lon = obj.optString("lon").toDoubleOrNull() ?: continue
                            val name = obj.optString("display_name", "$lat, $lon")
                            add(NominatimResult(name, lat, lon))
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            }
        }
}
