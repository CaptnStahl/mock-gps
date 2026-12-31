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
 * Foreground service that drives a fixed mock location or a street route while
 * the app is in the background or the display is off.
 *
 * Simulation state is persisted via [RouteStorage] so pause/resume and system
 * restarts keep their progress without passing large payloads through intents.
 */
class MockLocationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var simulationJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var locationManager: LocationManager? = null
    private var commandReceiver: BroadcastReceiver? = null

    private val providerName: String = LocationManager.GPS_PROVIDER
    private var simulation: RouteStorage.StoredSimulation? = null
    private var lastNotificationUpdate = 0L
    private var lastPersistUpdate = 0L

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createNotificationChannel()
        registerCommandReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            stopSelf()
            return START_NOT_STICKY
        }

        // System restart delivers a null intent: fall back to the persisted simulation.
        val active = intent?.let { readSimulationFromIntent(it) } ?: RouteStorage.load(this)

        if (active == null) {
            Log.w(TAG, "No simulation data available, stopping service")
            stopSelf()
            return START_NOT_STICKY
        }

        simulation = active
        startForegroundSafely(buildNotification(active, progressPercent = 0f, arrived = false))
        if (!active.paused) acquireWakeLock()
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

        val baseRoute = active.route?.takeIf { !it.isEmpty && it.distanceMeters > 0.0 }
        var activeRoute = baseRoute
        var returnLeg = false
        var travelledMeters = active.travelledMeters.coerceIn(0.0, baseRoute?.distanceMeters ?: 0.0)
        val startPoint = active.startPoint
        val speedMps = active.speedKmh / 3.6

        publishLocation(
            latitude = startPoint.latitude,
            longitude = startPoint.longitude,
            bearing = activeRoute?.bearingAt(travelledMeters) ?: 0f,
            speedMps = if (activeRoute == null || active.paused) 0.0 else speedMps
        )
        broadcastProgress(
            progressPercent = progressPercent(travelledMeters, activeRoute),
            arrived = false,
            remainingMeters = remainingMeters(travelledMeters, activeRoute)
        )

        simulationJob = serviceScope.launch {
            var lastTick = SystemClock.elapsedRealtime()

            while (isActive) {
                delay(UPDATE_INTERVAL_MS)

                val now = SystemClock.elapsedRealtime()
                val deltaSeconds = (now - lastTick) / 1000.0
                lastTick = now

                val current = simulation ?: break
                val route = activeRoute

                if (current.paused) {
                    // Keep the mock location present but frozen while paused.
                    val frozen = route?.pointAt(travelledMeters)
                    publishLocation(
                        latitude = frozen?.latitude ?: current.startPoint.latitude,
                        longitude = frozen?.longitude ?: current.startPoint.longitude,
                        bearing = route?.bearingAt(travelledMeters) ?: 0f,
                        speedMps = 0.0
                    )
                    broadcastProgress(
                        progressPercent = progressPercent(travelledMeters, route),
                        arrived = false,
                        remainingMeters = remainingMeters(travelledMeters, route),
                        paused = true
                    )
                    updateNotification(
                        progressPercent = progressPercent(travelledMeters, route),
                        arrived = false,
                        remainingMeters = remainingMeters(travelledMeters, route)
                    )
                    continue
                }

                if (route == null) {
                    // Single point mode: keep publishing the same location.
                    publishLocation(
                        latitude = current.startPoint.latitude,
                        longitude = current.startPoint.longitude,
                        bearing = 0f,
                        speedMps = 0.0
                    )
                    broadcastProgress(progressPercent = 0f, arrived = false, remainingMeters = null)
                    updateNotification(progressPercent = 0f, arrived = false, remainingMeters = null)
                    continue
                }

                val currentSpeedMps = current.speedKmh / 3.6
                travelledMeters += currentSpeedMps * deltaSeconds

                if (travelledMeters >= route.distanceMeters) {
                    val canReverse = current.repeatMode == RepeatMode.ROUND_TRIP && !returnLeg && baseRoute != null
                    val canLoop = current.repeatMode == RepeatMode.LOOP && baseRoute != null

                    if (canReverse) {
                        val reversedRoute = baseRoute.reversed()
                        activeRoute = reversedRoute
                        returnLeg = true
                        travelledMeters = 0.0
                        val beginning = reversedRoute.pointAt(0.0)
                        if (beginning != null) {
                            publishLocation(
                                latitude = beginning.latitude,
                                longitude = beginning.longitude,
                                bearing = reversedRoute.bearingAt(0.0),
                                speedMps = currentSpeedMps.toDouble()
                            )
                        }
                        persistProgress(0.0)
                        broadcastProgress(
                            progressPercent = 0f,
                            arrived = false,
                            remainingMeters = reversedRoute.distanceMeters
                        )
                        updateNotification(
                            progressPercent = 0f,
                            arrived = false,
                            remainingMeters = reversedRoute.distanceMeters
                        )
                        continue
                    }

                    if (canLoop) {
                        activeRoute = baseRoute
                        returnLeg = false
                        travelledMeters = 0.0
                        val beginning = baseRoute.pointAt(0.0)
                        if (beginning != null) {
                            publishLocation(
                                latitude = beginning.latitude,
                                longitude = beginning.longitude,
                                bearing = baseRoute.bearingAt(0.0),
                                speedMps = currentSpeedMps.toDouble()
                            )
                        }
                        persistProgress(0.0)
                        broadcastProgress(
                            progressPercent = 0f,
                            arrived = false,
                            remainingMeters = baseRoute.distanceMeters
                        )
                        updateNotification(
                            progressPercent = 0f,
                            arrived = false,
                            remainingMeters = baseRoute.distanceMeters
                        )
                        continue
                    }

                    val endPoint = route.pointAt(route.distanceMeters)
                    if (endPoint != null) {
                        publishLocation(
                            latitude = endPoint.latitude,
                            longitude = endPoint.longitude,
                            bearing = route.bearingAt(route.distanceMeters),
                            speedMps = 0.0
                        )
                    }
                    broadcastProgress(progressPercent = 100f, arrived = true, remainingMeters = 0.0)
                    updateNotification(progressPercent = 100f, arrived = true, remainingMeters = 0.0)
                    finishAtDestination()
                    break
                }

                val point = route.pointAt(travelledMeters)
                if (point != null) {
                    publishLocation(
                        latitude = point.latitude,
                        longitude = point.longitude,
                        bearing = route.bearingAt(travelledMeters),
                        speedMps = currentSpeedMps.toDouble()
                    )
                }

                val progress = progressPercent(travelledMeters, route)
                val remaining = remainingMeters(travelledMeters, route)
                broadcastProgress(progressPercent = progress, arrived = false, remainingMeters = remaining)
                updateNotification(progressPercent = progress, arrived = false, remainingMeters = remaining)
                persistProgress(travelledMeters)
            }
        }
    }

    private fun stopSimulationJob() {
        simulationJob?.cancel()
        simulationJob = null
    }

    private fun persistProgress(travelled: Double) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPersistUpdate < PERSIST_INTERVAL_MS) return
        lastPersistUpdate = now
        simulation?.let { copy ->
            RouteStorage.save(this, copy.copy(travelledMeters = travelled))
        }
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
        unregisterCommandReceiver()
        RouteStorage.clear(this)
    }

    private fun progressPercent(travelled: Double, route: Route?): Float {
        if (route == null || route.distanceMeters <= 0.0) return 0f
        return ((travelled / route.distanceMeters) * 100f).toFloat().coerceIn(0f, 100f)
    }

    private fun remainingMeters(travelled: Double, route: Route?): Double? {
        if (route == null) return null
        return (route.distanceMeters - travelled).coerceAtLeast(0.0)
    }

    // endregion

    // region Command receiver (notification + UI)

    private fun registerCommandReceiver() {
        if (commandReceiver != null) return

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    ACTION_STOP -> {
                        shutdown()
                        stopSelf()
                    }

                    ACTION_PAUSE -> setPaused(true)
                    ACTION_RESUME -> setPaused(false)

                    ACTION_SET_SPEED -> {
                        val speed = intent.getFloatExtra(EXTRA_SPEED_KMH, Float.NaN)
                        if (!speed.isNaN()) setSpeed(speed)
                    }
                }
            }
        }
        commandReceiver = receiver

        val filter = IntentFilter().apply {
            addAction(ACTION_STOP)
            addAction(ACTION_PAUSE)
            addAction(ACTION_RESUME)
            addAction(ACTION_SET_SPEED)
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun unregisterCommandReceiver() {
        commandReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
        }
        commandReceiver = null
    }

    private fun setPaused(paused: Boolean) {
        val current = simulation ?: return
        val updated = current.copy(paused = paused)
        simulation = updated
        RouteStorage.save(this, updated)
        if (paused) {
            releaseWakeLock()
        } else {
            acquireWakeLock()
        }
        val route = updated.route?.takeIf { !it.isEmpty }
        val progress = progressPercent(updated.travelledMeters, route)
        val remaining = remainingMeters(updated.travelledMeters, route)
        broadcastProgress(progress, arrived = false, remainingMeters = remaining, paused = paused)
        updateNotification(progress, arrived = false, remainingMeters = remaining)
    }

    private fun setSpeed(speedKmh: Float) {
        val current = simulation ?: return
        val updated = current.copy(speedKmh = speedKmh.coerceIn(5f, 120f))
        simulation = updated
        RouteStorage.save(this, updated)
        val route = updated.route?.takeIf { !it.isEmpty }
        val progress = progressPercent(updated.travelledMeters, route)
        val remaining = remainingMeters(updated.travelledMeters, route)
        broadcastProgress(progress, arrived = false, remainingMeters = remaining, paused = updated.paused)
        updateNotification(progress, arrived = false, remainingMeters = remaining)
    }

    // endregion

    // region Test provider

    private fun enableTestProvider(): Boolean {
        val manager = locationManager ?: return false
        return try {
            runCatching { manager.removeTestProvider(providerName) }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val properties = ProviderProperties.Builder()
                    .setHasNetworkRequirement(false)
                    .setHasSatelliteRequirement(false)
                    .setHasCellRequirement(false)
                    .setHasMonetaryCost(false)
                    .setHasAltitudeSupport(true)
                    .setHasSpeedSupport(true)
                    .setHasBearingSupport(true)
                    .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
                    .setAccuracy(ProviderProperties.ACCURACY_FINE)
                    .build()
                @Suppress("MissingPermission")
                manager.addTestProvider(providerName, properties)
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
            "RouteSim::SimulationWakeLock"
        ).apply {
            setReferenceCounted(false)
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

    private fun updateNotification(
        progressPercent: Float,
        arrived: Boolean,
        remainingMeters: Double?
    ) {
        val now = SystemClock.elapsedRealtime()
        if (!arrived && now - lastNotificationUpdate < NOTIFICATION_UPDATE_INTERVAL_MS) {
            return
        }
        lastNotificationUpdate = now

        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(simulation, progressPercent, arrived, remainingMeters))
    }

    private fun buildNotification(
        active: RouteStorage.StoredSimulation?,
        progressPercent: Float,
        arrived: Boolean,
        remainingMeters: Double? = null
    ): Notification {
        val context = LocaleManager.localizedContext(this)
        val hasRoute = active?.route != null && active.route?.isEmpty == false
        val paused = active?.paused == true

        val title = when {
            paused -> context.getString(R.string.notification_title_paused)
            hasRoute -> context.getString(R.string.notification_title_route)
            else -> context.getString(R.string.notification_title_fixed)
        }

        val remainingKilometers = (remainingMeters ?: active?.route?.let { route ->
            route.distanceMeters * (1f - progressPercent / 100f)
        } ?: 0.0) / 1000.0
        val etaMinutes = (remainingKilometers * 1000.0) / ((active?.speedKmh ?: 50f) / 3.6) / 60.0

        val text = when {
            arrived -> context.getString(R.string.notification_text_arrived)
            paused -> context.getString(R.string.notification_text_paused, progressPercent)
            hasRoute && active != null -> context.getString(
                R.string.notification_text_route,
                active.speedKmh,
                progressPercent,
                remainingKilometers,
                etaMinutes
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

        fun commandPendingIntent(requestCode: Int, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                this,
                requestCode,
                Intent(action).setPackage(packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        val pauseResumeIntent = commandPendingIntent(
            2,
            if (paused) ACTION_RESUME else ACTION_PAUSE
        )
        val stopIntent = commandPendingIntent(1, ACTION_STOP)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .addAction(
                if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                context.getString(if (paused) R.string.action_resume_short else R.string.action_pause_short),
                pauseResumeIntent
            )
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

    private fun broadcastProgress(
        progressPercent: Float,
        arrived: Boolean,
        remainingMeters: Double?,
        paused: Boolean = simulation?.paused == true
    ) {
        val active = simulation ?: return
        val intent = Intent(ACTION_PROGRESS_UPDATE).setPackage(packageName).apply {
            putExtra(EXTRA_PROGRESS_PERCENT, progressPercent)
            putExtra(EXTRA_ARRIVED, arrived)
            putExtra(EXTRA_PAUSED, paused)
            putExtra(EXTRA_SPEED_KMH, active.speedKmh)
            if (remainingMeters != null) {
                putExtra(EXTRA_REMAINING_METERS, remainingMeters)
                val etaSeconds = (remainingMeters / (active.speedKmh / 3.6)).toLong()
                putExtra(EXTRA_ETA_SECONDS, etaSeconds)
            }
        }
        sendBroadcast(intent)
    }

    // endregion

    // region Intent helpers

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
            route = persisted?.route,
            mode = persisted?.mode ?: if (endPoint != null) AppMode.ROUTE else AppMode.SINGLE,
            repeatMode = persisted?.repeatMode ?: RepeatMode.NONE,
            travelledMeters = persisted?.travelledMeters ?: 0.0,
            paused = persisted?.paused ?: false
        )
    }

    // endregion

    companion object {
        private const val TAG = "MockLocationService"
        private const val CHANNEL_ID = "mock_location_channel"
        private const val NOTIFICATION_ID = 1001
        private const val UPDATE_INTERVAL_MS = 1000L
        private const val NOTIFICATION_UPDATE_INTERVAL_MS = 2000L
        private const val PERSIST_INTERVAL_MS = 5000L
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
        const val ACTION_PAUSE = "com.example.mockgps.action.PAUSE"
        const val ACTION_RESUME = "com.example.mockgps.action.RESUME"
        const val ACTION_SET_SPEED = "com.example.mockgps.action.SET_SPEED"
        const val ACTION_PROGRESS_UPDATE = "com.example.mockgps.ACTION_PROGRESS_UPDATE"
        const val ACTION_MOCK_LOCATION_ERROR = "com.example.mockgps.ACTION_MOCK_LOCATION_ERROR"

        const val EXTRA_START_LATITUDE = "extra_start_latitude"
        const val EXTRA_START_LONGITUDE = "extra_start_longitude"
        const val EXTRA_END_LATITUDE = "extra_end_latitude"
        const val EXTRA_END_LONGITUDE = "extra_end_longitude"
        const val EXTRA_SPEED_KMH = "extra_speed_kmh"

        const val EXTRA_PROGRESS_PERCENT = "extra_progress_percent"
        const val EXTRA_ARRIVED = "extra_arrived"
        const val EXTRA_PAUSED = "extra_paused"
        const val EXTRA_TOTAL_DISTANCE_METERS = "extra_total_distance_meters"
        const val EXTRA_REMAINING_METERS = "extra_remaining_meters"
        const val EXTRA_ETA_SECONDS = "extra_eta_seconds"

        /** Persists the simulation first, then starts the foreground service. */
        fun start(context: Context, simulationData: RouteStorage.StoredSimulation) {
            RouteStorage.save(context, simulationData.copy(travelledMeters = 0.0, paused = false))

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

        /** Sends pause/resume/stop/speed commands without launching a background service. */
        fun sendCommand(context: Context, action: String, speedKmh: Float? = null) {
            val intent = Intent(action).setPackage(context.packageName)
            if (speedKmh != null) intent.putExtra(EXTRA_SPEED_KMH, speedKmh)
            context.sendBroadcast(intent)
        }

        /** Stops the simulation via an in-app broadcast (works while the app is in background). */
        fun stop(context: Context) = sendCommand(context, ACTION_STOP)
    }
}
