package sg.tehhanlin.ridecompare.data.geo

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import sg.tehhanlin.ridecompare.domain.GeoPoint
import java.util.concurrent.Executor
import kotlin.coroutines.resume

sealed interface LocationOutcome {
    data class Success(val point: GeoPoint) : LocationOutcome
    data object PermissionMissing : LocationOutcome
    data class Unavailable(val reason: String) : LocationOutcome
}

interface LocationSource {
    suspend fun currentLocation(): LocationOutcome
}

/**
 * One-shot approximate location for the pickup field only. No background updates, no storage.
 * Uses the platform [LocationManager] deliberately so the app works without Google Play services.
 */
class AndroidLocationSource(private val context: Context) : LocationSource {

    override suspend fun currentLocation(): LocationOutcome = withContext(Dispatchers.IO) {
        if (!hasLocationPermission()) return@withContext LocationOutcome.PermissionMissing
        val manager = context.getSystemService(LocationManager::class.java)
            ?: return@withContext LocationOutcome.Unavailable("Location isn't available on this device.")
        val lastKnown = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        ).mapNotNull { candidate ->
            try {
                manager.getLastKnownLocation(candidate)
            } catch (e: SecurityException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            }
        }.filter { it.isFreshAndUseful() }.maxByOrNull { it.time }

        val location = if (lastKnown != null) {
            lastKnown
        } else {
            // GPS is preferred for a single fix; fall back to network when GPS is off.
            val provider = when {
                manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> return@withContext LocationOutcome.Unavailable(
                    "Turn on location, or type your pickup address instead.",
                )
            }
            fetchCurrent(manager, provider)?.takeIf { it.isFreshAndUseful() }
        }
        if (location == null) {
            LocationOutcome.Unavailable(
                "Your location couldn't be determined accurately right now. Turn on location and try again, or type your pickup.",
            )
        } else {
            LocationOutcome.Success(GeoPoint(location.latitude, location.longitude))
        }
    }

    private suspend fun fetchCurrent(manager: LocationManager, provider: String): Location? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val executor = Executor { it.run() }
        return withTimeoutOrNull(TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                try {
                    manager.getCurrentLocation(
                        provider,
                        null,
                        executor,
                    ) { location ->
                        if (continuation.isActive) continuation.resume(location)
                    }
                } catch (e: SecurityException) {
                    if (continuation.isActive) continuation.resume(null)
                } catch (e: IllegalArgumentException) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
    }

    private fun Location.isFreshAndUseful(): Boolean {
        val ageMs = System.currentTimeMillis() - time
        if (ageMs > MAX_FIX_AGE_MS) return false
        if (hasAccuracy() && accuracy > MAX_ACCURACY_METRES) return false
        return true
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private companion object {
        const val TIMEOUT_MS = 12_000L
        const val MAX_FIX_AGE_MS = 5 * 60 * 1000L
        const val MAX_ACCURACY_METRES = 2_000f
    }
}
