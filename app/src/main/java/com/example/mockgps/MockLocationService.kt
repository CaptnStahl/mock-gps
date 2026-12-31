package com.example.mockgps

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
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MockLocationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var updateJob: Job? = null
    private var currentProvider: String? = null

    private lateinit var locationManager: LocationManager

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMocking()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val latitude = intent?.getDoubleExtra(EXTRA_LATITUDE, Double.NaN) ?: Double.NaN
        val longitude = intent?.getDoubleExtra(EXTRA_LONGITUDE, Double.NaN) ?: Double.NaN

        if (!latitude.isFinite() || !longitude.isFinite()) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification(latitude, longitude))
        startMocking(latitude, longitude)

        return START_STICKY
    }

    private fun startMocking(latitude: Double, longitude: Double) {
        stopMocking()

        val providerName = LocationManager.GPS_PROVIDER
        try {
            // Remove an existing test provider if present (e.g. from a previous crashed run).
            try {
                locationManager.removeTestProvider(providerName)
            } catch (_: Exception) {
                // Ignore: provider may not exist yet.
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                locationManager.addTestProvider(
                    providerName,
                    false,
                    false,
                    false,
                    false,
                    true,
                    true,
                    true,
                    ProviderProperties.POWER_USAGE_LOW,
                    ProviderProperties.ACCURACY_FINE
                )
            } else {
                @Suppress("DEPRECATION")
                locationManager.addTestProvider(
                    providerName,
                    false, // requiresNetwork
                    false, // requiresSatellite
                    false, // requiresCell
                    false, // hasMonetaryCost
                    true,  // supportsAltitude
                    true,  // supportsSpeed
                    true,  // supportsBearing
                    1,     // powerRequirement: POWER_LOW
                    1      // accuracy: ACCURACY_FINE
                )
            }

            locationManager.setTestProviderEnabled(providerName, true)
            currentProvider = providerName

            publishLocation(providerName, latitude, longitude)

            updateJob = serviceScope.launch {
                while (isActive) {
                    delay(UPDATE_INTERVAL_MS)
                    publishLocation(providerName, latitude, longitude)
                }
            }
        } catch (se: SecurityException) {
            Log.e(TAG, "Mock location permission not granted. Select this app as mock location app in Developer Options.", se)
            stopSelf()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start mock location provider", e)
            stopSelf()
        }
    }

    private fun publishLocation(providerName: String, latitude: Double, longitude: Double) {
        val location = Location(providerName).apply {
            this.latitude = latitude
            this.longitude = longitude
            this.altitude = 0.0
            this.time = System.currentTimeMillis()
            this.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            this.accuracy = 1.0f
            this.bearing = 0.0f
            this.speed = 0.0f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                this.bearingAccuracyDegrees = 0.1f
                this.verticalAccuracyMeters = 0.1f
                this.speedAccuracyMetersPerSecond = 0.1f
            }
        }

        try {
            locationManager.setTestProviderLocation(providerName, location)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to publish mock location", e)
        }
    }

    private fun stopMocking() {
        updateJob?.cancel()
        updateJob = null

        val provider = currentProvider ?: return
        try {
            locationManager.setTestProviderEnabled(provider, false)
        } catch (_: Exception) {
            // Ignore.
        }
        try {
            locationManager.removeTestProvider(provider)
        } catch (_: Exception) {
            // Ignore.
        }
        currentProvider = null
    }

    override fun onDestroy() {
        stopMocking()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_description)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(latitude: Double, longitude: Double): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, MockLocationService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text, latitude, longitude))
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setContentIntent(openPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.action_stop),
                stopPendingIntent
            )
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val TAG = "MockLocationService"
        private const val CHANNEL_ID = "mock_location_channel"
        private const val NOTIFICATION_ID = 1001
        private const val UPDATE_INTERVAL_MS = 1000L

        const val ACTION_START = "com.example.mockgps.action.START"
        const val ACTION_STOP = "com.example.mockgps.action.STOP"
        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"

        fun start(context: Context, latitude: Double, longitude: Double) {
            val intent = Intent(context, MockLocationService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LATITUDE, latitude)
                putExtra(EXTRA_LONGITUDE, longitude)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, MockLocationService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
