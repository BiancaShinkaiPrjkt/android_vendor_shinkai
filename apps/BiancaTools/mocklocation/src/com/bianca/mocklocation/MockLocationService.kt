/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.mocklocation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class MockLocationService : Service() {
    companion object {
        const val ACTION_START = "com.bianca.mocklocation.ACTION_START"
        const val ACTION_STOP = "com.bianca.mocklocation.ACTION_STOP"
        const val ACTION_UPDATE = "com.bianca.mocklocation.ACTION_UPDATE"
        private const val CHANNEL_ID = "bianca_mock_location"
        private const val NOTIF_ID = 4102
        private val PROVIDERS = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.FUSED_PROVIDER,
        )

        fun start(context: Context) {
            val intent = Intent(context, MockLocationService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MockLocationService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }

        fun updateConfig(context: Context) {
            val intent = Intent(context, MockLocationService::class.java).apply {
                action = ACTION_UPDATE
            }
            runCatching { context.startService(intent) }
        }
    }

    private data class SimulatedFix(
        val latitude: Double,
        val longitude: Double,
        val altitude: Double,
        val accuracy: Float,
        val verticalAccuracy: Float,
        val speed: Float,
        val speedAccuracy: Float,
        val bearing: Float,
        val bearingAccuracy: Float,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null
    private lateinit var locationManager: LocationManager
    private val rng = Random()
    private val registeredProviders = mutableSetOf<String>()

    private var driftNorthMeters = 0.0
    private var driftEastMeters = 0.0
    private var driftAltOffset = 0.0
    private var walkAngleRad = 0.0
    private var lastBearingDeg = 0f

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LocationManager::class.java)
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMockingInternal()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                if (MockLocationRepository.isMocking(this)) {
                    val cfg = MockLocationRepository.loadConfig(this)
                    getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotification(cfg))
                }
                return START_STICKY
            }
            else -> {
                val cfg = MockLocationRepository.loadConfig(this)
                startForeground(NOTIF_ID, buildNotification(cfg))
                MockLocationRepository.setMocking(this, true)
                MockLocationEngine.onServiceStateChanged(this, true)
                startPushLoop()
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        stopMockingInternal()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startPushLoop() {
        loopJob?.cancel()
        if (!setupTestProviders()) {
            MockLocationRepository.setMocking(this, false)
            MockLocationEngine.onServiceError(this, "Failed to register mock location providers")
            stopSelf()
            return
        }
        loopJob = scope.launch {
            var lastTickMs = SystemClock.elapsedRealtime()
            while (isActive) {
                val cfg = MockLocationRepository.loadConfig(this@MockLocationService)
                val now = SystemClock.elapsedRealtime()
                val dtSec = ((now - lastTickMs).coerceIn(50L, 5000L)) / 1000.0
                lastTickMs = now

                val fix = computeNextSample(cfg, dtSec)
                pushSampleToProviders(fix)
                MockLocationEngine.onLiveLocationPushed(fix.latitude, fix.longitude)
                delay(cfg.updateIntervalMs.coerceIn(250L, 10000L))
            }
        }
    }

    private fun stopMockingInternal() {
        loopJob?.cancel()
        loopJob = null
        teardownTestProviders()
        MockLocationRepository.setMocking(this, false)
        MockLocationEngine.onServiceStateChanged(this, false)
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun setupTestProviders(): Boolean {
        teardownTestProviders()
        val power = ProviderProperties.POWER_USAGE_LOW
        val acc = ProviderProperties.ACCURACY_FINE
        var anyAdded = false
        for (provider in PROVIDERS) {
            val ok = runCatching {
                runCatching { locationManager.removeTestProvider(provider) }
                locationManager.addTestProvider(
                    provider,
                    false,
                    false,
                    false,
                    false,
                    true,
                    true,
                    true,
                    power,
                    acc,
                )
                locationManager.setTestProviderEnabled(provider, true)
                registeredProviders.add(provider)
            }.isSuccess
            if (ok) anyAdded = true
        }
        return anyAdded
    }

    private fun teardownTestProviders() {
        val copy = registeredProviders.toList()
        registeredProviders.clear()
        for (provider in copy) {
            runCatching {
                locationManager.setTestProviderEnabled(provider, false)
                locationManager.removeTestProvider(provider)
            }
        }
    }

    private fun pushSampleToProviders(fix: SimulatedFix) {
        val nowMs = System.currentTimeMillis()
        val elapsedNs = SystemClock.elapsedRealtimeNanos()
        for (provider in registeredProviders.toList()) {
            val loc = Location(provider).apply {
                latitude = fix.latitude
                longitude = fix.longitude
                altitude = fix.altitude
                accuracy = fix.accuracy
                verticalAccuracyMeters = fix.verticalAccuracy
                speed = fix.speed
                speedAccuracyMetersPerSecond = fix.speedAccuracy
                bearing = fix.bearing
                bearingAccuracyDegrees = fix.bearingAccuracy
                time = nowMs
                elapsedRealtimeNanos = elapsedNs
                extras = Bundle().apply { putInt("satellites", 14) }
            }
            runCatching { locationManager.setTestProviderLocation(provider, loc) }
        }
    }

    private fun computeNextSample(cfg: MockLocationConfig, dtSec: Double): SimulatedFix {
        val baseAcc = cfg.accuracyMeters.coerceIn(1f, 100f)
        return when (cfg.motionMode) {
            MotionMode.STATIC -> SimulatedFix(
                latitude = cfg.latitude,
                longitude = cfg.longitude,
                altitude = cfg.altitude,
                accuracy = baseAcc,
                verticalAccuracy = (baseAcc * 1.2f).coerceAtLeast(2.0f),
                speed = 0f,
                speedAccuracy = 0.25f,
                bearing = lastBearingDeg,
                bearingAccuracy = 15f,
            )
            MotionMode.NATURAL_DRIFT -> {
                val radius = cfg.jitterRadiusMeters.coerceIn(1f, 50f).toDouble()
                val decay = 0.85
                val sigma = radius * 0.22
                val prevN = driftNorthMeters
                val prevE = driftEastMeters
                driftNorthMeters = (prevN * decay + rng.nextGaussian() * sigma).coerceIn(-radius, radius)
                driftEastMeters = (prevE * decay + rng.nextGaussian() * sigma).coerceIn(-radius, radius)
                driftAltOffset = (driftAltOffset * 0.85 + rng.nextGaussian() * 0.2).coerceIn(-2.0, 2.0)

                val dN = driftNorthMeters - prevN
                val dE = driftEastMeters - prevE
                val step = hypot(dN, dE)
                if (step > 0.05) {
                    lastBearingDeg = ((Math.toDegrees(kotlin.math.atan2(dE, dN)) + 360.0) % 360.0).toFloat()
                }
                val (lat, lon) = offsetLatLon(cfg.latitude, cfg.longitude, driftNorthMeters, driftEastMeters)
                SimulatedFix(
                    latitude = lat,
                    longitude = lon,
                    altitude = cfg.altitude + driftAltOffset,
                    accuracy = baseAcc,
                    verticalAccuracy = (baseAcc * 1.25f).coerceAtLeast(2.0f),
                    speed = (step / dtSec.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1.5f),
                    speedAccuracy = 0.35f,
                    bearing = lastBearingDeg,
                    bearingAccuracy = 18f,
                )
            }
            MotionMode.SLOW_WALK -> {
                val walkRadius = cfg.walkRadiusMeters.coerceIn(5f, 200f).toDouble()
                val baseSpeed = cfg.walkSpeedMps.coerceIn(0.5f, 8f).toDouble()
                val speed = baseSpeed * (0.92 + rng.nextDouble() * 0.16)
                walkAngleRad = (walkAngleRad + (speed / walkRadius) * dtSec) % (2.0 * PI)
                val r = walkRadius * (1.0 + 0.08 * sin(walkAngleRad * 3.0))
                val nextN = cos(walkAngleRad) * r + rng.nextGaussian() * 0.35
                val nextE = sin(walkAngleRad) * r + rng.nextGaussian() * 0.35
                val dN = nextN - driftNorthMeters
                val dE = nextE - driftEastMeters
                driftNorthMeters = nextN
                driftEastMeters = nextE
                driftAltOffset = (driftAltOffset * 0.85 + rng.nextGaussian() * 0.2).coerceIn(-2.0, 2.0)
                if (hypot(dN, dE) > 0.05) {
                    lastBearingDeg = ((Math.toDegrees(kotlin.math.atan2(dE, dN)) + 360.0) % 360.0).toFloat()
                }
                val (lat, lon) = offsetLatLon(cfg.latitude, cfg.longitude, driftNorthMeters, driftEastMeters)
                SimulatedFix(
                    latitude = lat,
                    longitude = lon,
                    altitude = cfg.altitude + driftAltOffset,
                    accuracy = baseAcc.coerceAtLeast(2.5f),
                    verticalAccuracy = (baseAcc * 1.3f).coerceAtLeast(3.0f),
                    speed = speed.toFloat(),
                    speedAccuracy = 0.4f,
                    bearing = lastBearingDeg,
                    bearingAccuracy = 12f,
                )
            }
        }
    }

    private fun offsetLatLon(lat: Double, lon: Double, northMeters: Double, eastMeters: Double): Pair<Double, Double> {
        val dLat = northMeters / 111320.0
        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.01)
        val dLon = eastMeters / (111320.0 * cosLat)
        return (lat + dLat).coerceIn(-85.0, 85.0) to ((lon + dLon + 540.0) % 360.0 - 180.0)
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(cfg: MockLocationConfig): Notification {
        val openIntent = Intent(this, MockLocationActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val contentPi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = Intent(this, MockLocationService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val favName = cfg.activeFavoriteId?.let { id ->
            MockLocationRepository.loadFavorites(this).firstOrNull { it.id == id }?.name
        }
        val text = if (!favName.isNullOrBlank()) {
            getString(R.string.notif_text_named, favName, cfg.latitude, cfg.longitude)
        } else {
            getString(R.string.notif_text_coords, cfg.latitude, cfg.longitude)
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mock_location)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPi)
            .addAction(
                Notification.Action.Builder(null, getString(R.string.notif_action_stop), stopPi).build(),
            )
            .build()
    }
}
