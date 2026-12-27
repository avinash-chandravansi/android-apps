package com.locus.gps

import android.Manifest
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Feeds a fixed location into Android's location providers as a mock.
 *
 * Works once Locus is chosen under Developer options → "Select mock location app".
 * The system and Play-services fused location then report these coordinates too.
 */
class MockService : Service() {

    private val lm by lazy { getSystemService(LOCATION_SERVICE) as LocationManager }
    private val handler = Handler(Looper.getMainLooper())
    private val installed = mutableListOf<String>()
    private var spot = Spot()

    private val tick = object : Runnable {
        override fun run() {
            push()
            handler.postDelayed(this, INTERVAL_MS)
        }
    }

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        // A null intent means the system restarted us: pick the saved point back up.
        spot = if (intent != null && intent.hasExtra(EX_LAT)) {
            Spot(
                name = intent.getStringExtra(EX_NAME) ?: Fixed.NAME,
                lat = intent.getDoubleExtra(EX_LAT, Fixed.LAT),
                lng = intent.getDoubleExtra(EX_LNG, Fixed.LNG),
                accuracy = intent.getFloatExtra(EX_ACC, Fixed.ACCURACY),
                jitter = intent.getFloatExtra(EX_JIT, 0f),
            )
        } else runBlocking { Store(this@MockService).spot.first() }

        try {
            startForegroundCompat()
        } catch (e: Exception) {
            _state.value = State(error = "Android refused to start the service: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }

        installProviders()
        if (installed.isEmpty()) {
            _state.value = State(error = "Locus is not the selected mock location app")
            stopSelf()
            return START_NOT_STICKY
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
        _state.value = State(running = true, spot = spot)
        return START_STICKY
    }

    private fun installProviders() {
        for (name in PROVIDERS) {
            if (name in installed) continue
            try {
                removeQuietly(name)
                lm.addTestProvider(
                    name, false, false, false, false, true, true, true,
                    POWER_LOW, ACCURACY_FINE
                )
                lm.setTestProviderEnabled(name, true)
                installed.add(name)
            } catch (_: Exception) {
                // SecurityException: not the mock app. IllegalArgumentException: provider unsupported.
            }
        }
    }

    private fun push() {
        val (lat, lng) = Geo.jitter(spot.lat, spot.lng, spot.jitter)
        for (name in installed.toList()) {
            try {
                lm.setTestProviderLocation(name, Location(name).apply {
                    latitude = lat
                    longitude = lng
                    altitude = spot.altitude
                    accuracy = spot.accuracy
                    verticalAccuracyMeters = spot.accuracy
                    bearingAccuracyDegrees = 0.1f
                    speedAccuracyMetersPerSecond = 0.1f
                    bearing = 0f
                    speed = 0f
                    time = System.currentTimeMillis()
                    elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                })
            } catch (_: Exception) {
                installed.remove(name)
            }
        }
        if (installed.isEmpty()) {
            // The user picked a different mock app (or none) while we were running.
            _state.value = State(error = "Locus is no longer the mock location app")
            stopSelf()
        }
    }

    private fun removeQuietly(name: String) {
        try { lm.removeTestProvider(name) } catch (_: Exception) {}
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Fixed location", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, MockService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_pin)
            .setContentTitle("Location fixed · ${spot.name}")
            .setContentText("%.5f, %.5f".format(spot.lat, spot.lng))
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        for (name in installed) removeQuietly(name)
        installed.clear()
        if (_state.value.running) _state.value = State()
        super.onDestroy()
    }

    data class State(val running: Boolean = false, val spot: Spot? = null, val error: String? = null)

    companion object {
        const val ACTION_STOP = "com.locus.gps.STOP"
        private const val EX_NAME = "name"
        private const val EX_LAT = "lat"
        private const val EX_LNG = "lng"
        private const val EX_ACC = "acc"
        private const val EX_JIT = "jit"
        private const val CHANNEL = "locus"
        private const val NOTIF_ID = 7
        private const val INTERVAL_MS = 1000L
        private const val POWER_LOW = 1      // ProviderProperties.POWER_USAGE_LOW
        private const val ACCURACY_FINE = 1  // ProviderProperties.ACCURACY_FINE

        // GPS and network exist everywhere; "fused" exists on most phones.
        val PROVIDERS = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, "fused")

        private val _state = MutableStateFlow(State())
        val state: StateFlow<State> = _state

        /** Starts (or live-updates) the fixed location. */
        fun start(ctx: Context, s: Spot) {
            ctx.startForegroundService(
                Intent(ctx, MockService::class.java)
                    .putExtra(EX_NAME, s.name)
                    .putExtra(EX_LAT, s.lat).putExtra(EX_LNG, s.lng)
                    .putExtra(EX_ACC, s.accuracy).putExtra(EX_JIT, s.jitter)
            )
        }

        fun stop(ctx: Context) {
            if (_state.value.running) {
                ctx.startService(Intent(ctx, MockService::class.java).setAction(ACTION_STOP))
            }
        }

        fun clearError() {
            if (_state.value.error != null) _state.value = State()
        }

        /** True when Locus is the app chosen under "Select mock location app". */
        fun isMockApp(ctx: Context): Boolean = try {
            val ops = ctx.getSystemService(AppOpsManager::class.java)
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), ctx.packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), ctx.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }

        fun devOptionsOn(ctx: Context): Boolean =
            Settings.Global.getInt(ctx.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

        /** Android 14+ will not start a location foreground service without this. */
        fun hasLocationPermission(ctx: Context): Boolean =
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
    }
}
