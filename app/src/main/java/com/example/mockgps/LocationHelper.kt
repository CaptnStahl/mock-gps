package com.example.mockgps

import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.HandlerThread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/** Reads the device's real location for the "My location" button (no Play Services needed). */
object LocationHelper {

    private const val PROVIDER_TIMEOUT_MS = 6_000L

    suspend fun currentLocation(context: Context): Location? = withContext(Dispatchers.IO) {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext null

        val providers = listOfNotNull(
            LocationManager.GPS_PROVIDER.takeIf { manager.isProviderEnabled(it) },
            LocationManager.NETWORK_PROVIDER.takeIf { manager.isProviderEnabled(it) },
            LocationManager.PASSIVE_PROVIDER.takeIf { manager.isProviderEnabled(it) }
        ).ifEmpty { listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER) }

        for (provider in providers) {
            val location = withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                requestFromProvider(manager, provider)
            } ?: continue
            val point = GpsPoint(location.latitude, location.longitude)
            if (point.isValid()) return@withContext location
        }
        null
    }

    private suspend fun requestFromProvider(
        manager: LocationManager,
        provider: String
    ): Location? = suspendCancellableCoroutine { continuation ->
        val cancellationSignal = CancellationSignal()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val executor = Executors.newSingleThreadExecutor()
                executor.execute {
                    @Suppress("MissingPermission")
                    manager.getCurrentLocation(provider, cancellationSignal, executor) { location ->
                        continuation.resume(location)
                        executor.shutdown()
                    }
                }
                continuation.invokeOnCancellation {
                    cancellationSignal.cancel()
                }
            } else {
                val thread = HandlerThread("LocationHelper").apply { start() }
                @Suppress("DEPRECATION")
                manager.requestSingleUpdate(provider, object : android.location.LocationListener {
                    override fun onLocationChanged(location: Location) {
                        continuation.resume(location)
                        thread.quitSafely()
                    }

                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
                    override fun onProviderEnabled(provider: String) = Unit
                    override fun onProviderDisabled(provider: String) = Unit
                }, thread.looper)

                continuation.invokeOnCancellation {
                    cancellationSignal.cancel()
                    thread.quitSafely()
                }
            }
        } catch (exception: Exception) {
            if (continuation.isActive) continuation.resume(null)
        }
    }
}
