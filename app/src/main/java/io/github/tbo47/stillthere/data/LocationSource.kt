package io.github.tbo47.stillthere.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The device position, from the platform's own location service (no Google Play services).
 *
 * Listens to every provider the device has (fused, GPS, network) and keeps the best fix. The
 * fused provider alone is not enough: on some devices it only wakes up when another app asks
 * for GPS. Every provider is asked for its best, once a second, whether the device moves or
 * not: the app is of no use with a vague position, so the satellite receiver is kept busy for
 * as long as anybody is listening.
 *
 * Who is listening is counted by name ([hold], [release]): the screen while it is visible
 * ([start], [stop]), and the background service while it runs. The updates stop when the last
 * of them lets go.
 */
class LocationSource(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)

    private val _location = MutableStateFlow<Location?>(null)
    /** The best fix of all providers. */
    val location: StateFlow<Location?> = _location

    private val _satellite = MutableStateFlow<Location?>(null)
    /**
     * The latest fix of the satellite receiver alone, as it comes. The survey takes its
     * positions from here: a position worked out from Wi-Fi networks and cell towers must not
     * be used to say where Wi-Fi networks and cell towers are.
     */
    val satellite: StateFlow<Location?> = _satellite

    private val holders = HashSet<String>()
    private var started = false

    private val listener = LocationListener { fix -> offer(fix, live = true) }

    /** What keeps the app from an exact position right now, null when nothing does. */
    val missing: GpsNeed?
        get() = GpsNeed.of(isGranted(FINE), isGranted(COARSE), manager.isLocationEnabled)

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** The screen is visible. Called again once the permission is given, which starts the updates. */
    fun start() = hold(SCREEN)

    fun stop() = release(SCREEN)

    /** [who] wants position updates from now on. */
    @Synchronized
    fun hold(who: String) {
        holders += who
        listen()
    }

    /** [who] no longer needs them; they stop when nobody does. */
    @Synchronized
    fun release(who: String) {
        holders -= who
        if (holders.isNotEmpty() || !started) return
        manager.removeUpdates(listener)
        started = false
    }

    @SuppressLint("MissingPermission") // checked through isGranted; a refusal is caught below
    private fun listen() {
        // Not with the approximate position alone: the app does not open with it, and updates asked
        // for then would stay approximate even once the precise position is allowed. With the
        // phone's location switched off they may be asked for: they begin when it is switched on.
        if (started || !isGranted(FINE)) return
        // The old way of asking (interval and distance only) counts as "low power" for every
        // provider but GPS, and a fused provider then leaves the satellites alone.
        val request = LocationRequest.Builder(INTERVAL_MS)
            .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
            .setMinUpdateDistanceMeters(MIN_DISTANCE_M)
            .build()
        val available = manager.allProviders
        val providers = listOf(
            LocationManager.FUSED_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
        ).filter { it in available }
        for (provider in providers) {
            try {
                manager.getLastKnownLocation(provider)?.let { offer(it, live = false) }
                manager.requestLocationUpdates(provider, request, context.mainExecutor, listener)
                started = true
            } catch (_: SecurityException) {
                // the permission was withdrawn this very moment
            } catch (_: IllegalArgumentException) {
                // provider disappeared
            }
        }
    }

    /**
     * With several providers running, a coarse network fix must not replace a recent precise
     * one. The provider of the current fix may always follow up on itself: its next fix is
     * newer, and on the move that matters more than a metre of claimed accuracy.
     *
     * @param live false for a provider's last known position, which can be hours old
     */
    private fun offer(fix: Location, live: Boolean) {
        if (live && fix.provider == LocationManager.GPS_PROVIDER) _satellite.value = fix
        val current = _location.value
        val better = current == null ||
            (live && fix.provider == current.provider) ||
            fix.accuracy <= current.accuracy ||
            fix.time - current.time > STALE_MS
        if (better) _location.value = fix
    }

    private companion object {
        const val FINE = Manifest.permission.ACCESS_FINE_LOCATION
        const val COARSE = Manifest.permission.ACCESS_COARSE_LOCATION
        const val INTERVAL_MS = 1000L

        /** No minimum: a fix that gets better while the device stands still is wanted too. */
        const val MIN_DISTANCE_M = 0f
        const val STALE_MS = 10_000L
        const val SCREEN = "screen"
    }
}
