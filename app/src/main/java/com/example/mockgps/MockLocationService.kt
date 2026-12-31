package com.example.mockgps

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps a mock GPS location (or a street route) alive
 * while the app is in the background or the display is off.
 *
 * The active simulation is persisted in [RouteStorage] so the route can be
 * replayed without passing large payloads through intents.
 */
class MockLocationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var simulationJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var locationManager: LocationManager? = null
    private var stopReceiver: BroadcastReceiver? = null

    private val providerName: String = LocationManager.GPS_PROVIDER
    private var simulation: RouteStorage.StoredSimulation? = null
    private var lastNotificationUpdate = 0L

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createNotificationChannel()
        registerStopReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            stopSelf()
            return START_NOT_STICKY
        }

        // A system restart delivers a null intent: fall back to the persisted simulation.
        val active = intent?.let { readSimulationFromIntent(it) } ?: RouteStorage.load(this)

        if (active == null) {
            Log.w(TAG, "No simulation data available, stopping service")
            stopSelf()
            return START_NOT_STICKY
        }

        simulation = active
        startForegroundSafely(buildNotification(active, progressPercent = 0f, arrived = false))
        acquireWakeLock()
        startSimulation(active)

        return START_STICKY
    }

    override fun onDestroy() {
        shutdown()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // region Simulation

    private fun startSimulation(active: RouteStorage.StoredSimulation) {
        stopSimulationJob()

        if (!enableTestProvider()) {
            Log.e(TAG, "Could not enable the test provider. Select this app as mock location app?")
            sendBroadcast(Intent(ACTION_MOCK_LOCATION_ERROR).setPackage(packageName))
            shutdown()
            stopSelf()
            return
        }

        val route = active.route?.takeIf { !it.isEmpty && it.distanceMeters > 0.0 }
        val startPoint = active.startPoint
        val speedMps = active.speedKmh / 3.6

        publishLocation(
            latitude = startPoint.latitude,
            longitude = startPoint.longitude,
            bearing = route?.bearingAt(0.0) ?: 0f,
            speedMps = if (route == null) 0.0 else speedMps
        )

        simulationJob = serviceScope.launch {
            var travelledMeters = 0.0
            var lastTick = SystemClock.elapsedRealtime()

            while (isActive) {
                delay(UPDATE_INTERVAL_MS)

                val now = SystemClock.elapsedRealtime()
                val deltaSeconds = (now - lastTick) / 1000.0
                lastTick = now

                if (route == null) {
                    // Fixed location mode: keep publishing the same point.
                    publishLocation(
                        latitude = startPoint.latitude,
                        longitude = startPoint.longitude,
                        bearing = 0f,
                        speedMps = 0.0
                    )
                    broadcastProgress(progressPercent = 0f, arrived = false)
                    updateNotification(progressPercent = 0f, arrived = false)
                    continue
                }

                travelledMeters += speedMps * deltaSeconds

                if (travelledMeters >= route.distanceMeters) {
                    val endPoint = route.pointAt(route.distanceMeters)
                    if (endPoint != null) {
                        publishLocation(
                            latitude = endPoint.latitude,
                            longitude = endPoint.longitude,
                            bearing = route.bearingAt(route.distanceMeters),
                            speedMps = 0.0
                        )
                    }
                    broadcastProgress(progressPercent = 100f, arrived = true)
                    updateNotification(progressPercent = 100f, arrived = true)
                    finishAtDestination()
                    break
                }

                val point = route.pointAt(travelledMeters)
                if (point != null) {
                    publishLocation(
                        latitude = point.latitude,
                        longitude = point.longitude,
                        bearing = route.bearingAt(travelledMeters),
                        speedMps = speedMps
                    )
                }

                val progress = ((travelledMeters / route.distanceMeters) * 100f).toFloat()
                broadcastProgress(progressPercent = progress, arrived = false)
                updateNotification(progressPercent = progress, arrived = false)
            }
        }
    }

    private fun stopSimulationJob() {
        simulationJob?.cancel()
        simulationJob = null
    }

    private fun finishAtDestination() {
        RouteStorage.clear(this)
        simulation = null
        stopSimulationJob()
        disableTestProvider()
        releaseWakeLock()
        stopSelf()
    }

    private fun shutdown() {
        stopSimulationJob()
        disableTestProvider()
        releaseWakeLock()
        simulation = null
        unregisterStopReceiver()
        RouteStorage.clear(this)
    }

    // endregion

    // region Test provider

    private fun enableTestProvider(): Boolean {
        val manager = locationManager ?: return false
        return try {
            runCatching { manager.removeTestProvider(providerName) }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                manager.addTestProvider(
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
                manager.addTestProvider(
                    providerName,
                    false,
                    false,
                    false,
                    false,
                    true,
                    true,
                    true,
                    POWER_REQUIREMENT_LOW,
                    ACCURACY_FINE_LEVEL
                )
            }

            manager.setTestProviderEnabled(providerName, true)
            true
        } catch (securityException: SecurityException) {
            Log.e(TAG, "Mock location not allowed", securityException)
            false
        } catch (exception: Exception) {
            Log.e(TAG, "Failed to add test provider", exception)
            false
        }
    }

    private fun disableTestProvider() {
        val manager = locationManager ?: return
        runCatching { manager.setTestProviderEnabled(providerName, false) }
        runCatching { manager.removeTestProvider(providerName) }
    }

    private fun publishLocation(
        latitude: Double,
        longitude: Double,
        bearing: Float,
        speedMps: Double
    ) {
        val manager = locationManager ?: return

        val location = Location(providerName).apply {
            this.latitude = latitude
            this.longitude = longitude
            this.altitude = 0.0
            this.time = System.currentTimeMillis()
            this.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            this.accuracy = ACCURACY_METERS
            this.bearing = bearing
            this.speed = speedMps.toFloat()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                this.bearingAccuracyDegrees = BEARING_ACCURACY_DEGREES
                this.verticalAccuracyMeters = VERTICAL_ACCURACY_METERS
                this.speedAccuracyMetersPerSecond = SPEED_ACCURACY_MPS
            }
        }

        try {
            manager.setTestProviderLocation(providerName, location)
        } catch (exception: Exception) {
            Log.e(TAG, "Failed to publish mock location", exception)
        }
    }

    // endregion

    // region Wake lock

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "MockGPS::SimulationWakeLock"
        ).apply {
            setReferenceCounted(false)
            // Safety timeout so the lock can never be held forever.
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { lock ->
            runCatching { if (lock.isHeld) lock.release() }
        }
        wakeLock = null
    }

    // endregion

    // region Stop receiver (notification + UI)

    private fun registerStopReceiver() {
        if (stopReceiver != null) return

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                shutdown()
                stopSelf()
            }
        }
        stopReceiver = receiver

        val filter = IntentFilter(ACTION_STOP)
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun unregisterStopReceiver() {
        stopReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
        }
        stopReceiver = null
    }

    // endregion

    // region Notification

    private fun startForegroundSafely(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (exception: Exception) {
            Log.e(TAG, "Failed to start as foreground service", exception)
        }
    }

    private fun updateNotification(progressPercent: Float, arrived: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!arrived && now - lastNotificationUpdate < NOTIFICATION_UPDATE_INTERVAL_MS) {
            return
        }
        lastNotificationUpdate = now

        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(simulation, progressPercent, arrived))
    }

    private fun buildNotification(
        active: RouteStorage.StoredSimulation?,
        progressPercent: Float,
        arrived: Boolean
    ): Notification {
        val context = LocaleManager.localizedContext(this)
        val hasRoute = active?.route != null && active.route?.isEmpty == false

        val title = if (hasRoute) {
            context.getString(R.string.notification_title_route)
        } else {
            context.getString(R.string.notification_title_fixed)
        }

        val remainingKilometers = active?.route?.let { route ->
            (route.distanceMeters * (1f - progressPercent / 100f)) / 1000.0
        } ?: 0.0

        val text = when {
            arrived -> context.getString(R.string.notification_text_arrived)
            hasRoute && active != null -> context.getString(
                R.string.notification_text_route,
                active.speedKmh,
                progressPercent,
                remainingKilometers
            )
            active != null -> context.getString(
                R.string.notification_text_fixed,
                active.startPoint.latitude,
                active.startPoint.longitude
            )
            else -> ""
        }

        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getBroadcast(
            this,
            1,
            Intent(ACTION_STOP).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.action_stop_short),
                stopIntent
            )
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val localizedContext = LocaleManager.localizedContext(this)
        val channel = NotificationChannel(
            CHANNEL_ID,
            localizedContext.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = localizedContext.getString(R.string.notification_channel_description)
            setShowBadge(false)
        }

        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    // endregion

    // region Progress broadcast

    private fun broadcastProgress(progressPercent: Float, arrived: Boolean) {
        val active = simulation ?: return
        val route = active.route

        val intent = Intent(ACTION_PROGRESS_UPDATE).setPackage(packageName).apply {
            putExtra(EXTRA_PROGRESS_PERCENT, progressPercent)
            putExtra(EXTRA_ARRIVED, arrived)
            putExtra(EXTRA_SPEED_KMH, active.speedKmh)
            if (route != null) {
                putExtra(EXTRA_TOTAL_DISTANCE_METERS, route.distanceMeters)
                putExtra(EXTRA_REMAINING_METERS, route.distanceMeters * (1f - progressPercent / 100f))
            }
        }
        sendBroadcast(intent)
    }

    // endregion

    // region Intent helpers

    /**
     * Reads the small simulation parameters from the intent. The (potentially large)
     * route geometry is read from [RouteStorage] instead of intent extras to stay
     * far below the binder transaction limit.
     */
    private fun readSimulationFromIntent(intent: Intent): RouteStorage.StoredSimulation? {
        val startLatitude = intent.getDoubleExtra(EXTRA_START_LATITUDE, Double.NaN)
        val startLongitude = intent.getDoubleExtra(EXTRA_START_LONGITUDE, Double.NaN)
        if (startLatitude.isNaN() || startLongitude.isNaN()) return null

        val startPoint = GpsPoint(startLatitude, startLongitude)

        val endLatitude = intent.getDoubleExtra(EXTRA_END_LATITUDE, Double.NaN)
        val endLongitude = intent.getDoubleExtra(EXTRA_END_LONGITUDE, Double.NaN)
        val endPoint = if (endLatitude.isNaN() || endLongitude.isNaN()) {
            null
        } else {
            GpsPoint(endLatitude, endLongitude)
        }

        val speedKmh = intent.getFloatExtra(EXTRA_SPEED_KMH, DEFAULT_SPEED_KMH)
        val persisted = RouteStorage.load(this)

        return RouteStorage.StoredSimulation(
            startPoint = startPoint,
            endPoint = endPoint,
            speedKmh = speedKmh,
            route = persisted?.route
        )
    }

    // endregion

    companion object {
        private const val TAG = "MockLocationService"
        private const val CHANNEL_ID = "mock_location_channel"
        private const val NOTIFICATION_ID = 1001
        private const val UPDATE_INTERVAL_MS = 1000L
        private const val NOTIFICATION_UPDATE_INTERVAL_MS = 2000L
        private const val WAKE_LOCK_TIMEOUT_MS = 12 * 60 * 60 * 1000L // 12 h safety timeout
        private const val DEFAULT_SPEED_KMH = 50f

        @Suppress("DEPRECATION")
        private const val POWER_REQUIREMENT_LOW = 1
        @Suppress("DEPRECATION")
        private const val ACCURACY_FINE_LEVEL = 1

        private const val ACCURACY_METERS = 3.0f
        private const val BEARING_ACCURACY_DEGREES = 5.0f
        private const val VERTICAL_ACCURACY_METERS = 1.0f
        private const val SPEED_ACCURACY_MPS = 0.1f

        const val ACTION_START = "com.example.mockgps.action.START"
        const val ACTION_STOP = "com.example.mockgps.action.STOP"
        const val ACTION_PROGRESS_UPDATE = "com.example.mockgps.ACTION_PROGRESS_UPDATE"
        const val ACTION_MOCK_LOCATION_ERROR = "com.example.mockgps.ACTION_MOCK_LOCATION_ERROR"

        const val EXTRA_START_LATITUDE = "extra_start_latitude"
        const val EXTRA_START_LONGITUDE = "extra_start_longitude"
        const val EXTRA_END_LATITUDE = "extra_end_latitude"
        const val EXTRA_END_LONGITUDE = "extra_end_longitude"
        const val EXTRA_SPEED_KMH = "extra_speed_kmh"

        const val EXTRA_PROGRESS_PERCENT = "extra_progress_percent"
        const val EXTRA_ARRIVED = "extra_arrived"
        const val EXTRA_TOTAL_DISTANCE_METERS = "extra_total_distance_meters"
        const val EXTRA_REMAINING_METERS = "extra_remaining_meters"

        /** Persists the simulation first, then starts the foreground service. */
        fun start(context: Context, simulationData: RouteStorage.StoredSimulation) {
            RouteStorage.save(context, simulationData)

            val intent = Intent(context, MockLocationService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_START_LATITUDE, simulationData.startPoint.latitude)
                putExtra(EXTRA_START_LONGITUDE, simulationData.startPoint.longitude)
                putExtra(EXTRA_SPEED_KMH, simulationData.speedKmh)
                simulationData.endPoint?.let { end ->
                    putExtra(EXTRA_END_LATITUDE, end.latitude)
                    putExtra(EXTRA_END_LONGITUDE, end.longitude)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        /** Stops the simulation via an in-app broadcast (works while the app is in background). */
        fun stop(context: Context) {
            val intent = Intent(ACTION_STOP).setPackage(context.packageName)
            context.sendBroadcast(intent)
            RouteStorage.clear(context)
        }
    }
}
