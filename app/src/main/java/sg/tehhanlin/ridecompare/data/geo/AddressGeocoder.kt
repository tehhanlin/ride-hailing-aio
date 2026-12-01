package sg.tehhanlin.ridecompare.data.geo

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import sg.tehhanlin.ridecompare.domain.GeoPoint
import java.util.Locale
import kotlin.coroutines.resume

/** Result of turning typed text into coordinates. Only providers whose API needs lat/lng use this. */
sealed interface GeocodeOutcome {
    data class Found(val point: GeoPoint, val formattedAddress: String) : GeocodeOutcome
    data object NotFound : GeocodeOutcome
    data class Unavailable(val reason: String) : GeocodeOutcome
    data class Failed(val reason: String) : GeocodeOutcome
}

interface AddressGeocoder {
    suspend fun findPlace(address: String): GeocodeOutcome
}

/**
 * Queries are biased to Singapore because the whole app is scoped to Singapore trips.
 * "Orchard" should never resolve to a street in another country.
 */
object SingaporeAddressQuery {
    private val singapore = Regex("\\bsingapore\\b", RegexOption.IGNORE_CASE)

    fun build(raw: String): String {
        val trimmed = raw.trim().trimEnd(',', '.', ';')
        return if (singapore.containsMatchIn(trimmed)) trimmed else "$trimmed, Singapore"
    }
}

class AndroidAddressGeocoder(private val context: Context) : AddressGeocoder {

    override suspend fun findPlace(address: String): GeocodeOutcome = withContext(Dispatchers.IO) {
        if (address.isBlank()) return@withContext GeocodeOutcome.NotFound
        if (!Geocoder.isPresent()) {
            return@withContext GeocodeOutcome.Unavailable(
                "Address lookup isn't available on this device. Enter the trip in the provider app instead.",
            )
        }
        val query = SingaporeAddressQuery.build(address)
        try {
            val results = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                geocodeAsync(query)
            } else {
                @Suppress("DEPRECATION")
                Geocoder(context, SINGAPORE_LOCALE).getFromLocationName(query, MAX_RESULTS)
            }
            val singaporeResult = results?.firstOrNull { it.isInSingapore() }
            val chosen = singaporeResult ?: return@withContext GeocodeOutcome.NotFound
            val point = GeoPoint(chosen.latitude, chosen.longitude)
            val label = chosen.getAddressLine(0) ?: address.trim()
            GeocodeOutcome.Found(point, label)
        } catch (e: java.io.IOException) {
            GeocodeOutcome.Failed("Address lookup failed. Check your connection and try again.")
        } catch (e: IllegalArgumentException) {
            GeocodeOutcome.Failed("That address couldn't be looked up. Try adding a postal code.")
        } catch (e: SecurityException) {
            GeocodeOutcome.Failed("Address lookup isn't permitted on this device.")
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun geocodeAsync(query: String): List<Address> =
        suspendCancellableCoroutine { continuation ->
            Geocoder(context, SINGAPORE_LOCALE).getFromLocationName(
                query,
                MAX_RESULTS,
                object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (continuation.isActive) continuation.resume(addresses)
                    }

                    override fun onError(errorMessage: String?) {
                        if (continuation.isActive) continuation.resume(emptyList())
                    }
                },
            )
        }

    private fun Address.isInSingapore(): Boolean {
        val country = countryCode?.uppercase(Locale.ROOT)
        if (country != null) return country == "SG"
        return countryName?.contains("Singapore", ignoreCase = true) == true
    }

    private companion object {
        const val MAX_RESULTS = 5
        val SINGAPORE_LOCALE: Locale = Locale("en", "SG")
    }
}
