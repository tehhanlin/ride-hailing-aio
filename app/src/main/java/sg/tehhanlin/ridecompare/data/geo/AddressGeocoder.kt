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

/** One selectable address match shown under the trip fields. */
data class PlaceSuggestion(
    val label: String,
    val coordinates: GeoPoint,
)

/** Result of turning typed text into coordinates. Only providers whose API needs lat/lng use this. */
sealed interface GeocodeOutcome {
    data class Found(val point: GeoPoint, val formattedAddress: String) : GeocodeOutcome
    data object NotFound : GeocodeOutcome
    data class Unavailable(val reason: String) : GeocodeOutcome
    data class Failed(val reason: String) : GeocodeOutcome
}

interface AddressGeocoder {
    suspend fun findPlace(address: String): GeocodeOutcome

    /** Type-ahead lookup restricted to Singapore. Returns an empty list when nothing matches. */
    suspend fun search(address: String, limit: Int = 5): List<PlaceSuggestion>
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
            val results = geocode(query, MAX_RESULTS)
            val chosen = results.firstOrNull { it.isInSingapore() }
                ?: return@withContext GeocodeOutcome.NotFound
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

    override suspend fun search(address: String, limit: Int): List<PlaceSuggestion> =
        withContext(Dispatchers.IO) {
            val trimmed = address.trim()
            if (trimmed.length < MIN_SEARCH_LENGTH || !Geocoder.isPresent()) {
                return@withContext emptyList()
            }
            try {
                geocode(SingaporeAddressQuery.build(trimmed), limit)
                    .asSequence()
                    .filter { it.isInSingapore() }
                    .mapNotNull { it.toSuggestion() }
                    .distinctBy { it.label }
                    .take(limit)
                    .toList()
            } catch (e: java.io.IOException) {
                emptyList()
            } catch (e: IllegalArgumentException) {
                emptyList()
            } catch (e: SecurityException) {
                emptyList()
            }
        }

    private suspend fun geocode(query: String, limit: Int): List<Address> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            geocodeAsync(query, limit)
        } else {
            @Suppress("DEPRECATION")
            Geocoder(context, SINGAPORE_LOCALE).getFromLocationName(query, limit).orEmpty()
        }

    private fun Address.toSuggestion(): PlaceSuggestion? {
        val label = getAddressLine(0) ?: featureName ?: return null
        return PlaceSuggestion(label = label, coordinates = GeoPoint(latitude, longitude))
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun geocodeAsync(query: String, limit: Int): List<Address> =
        suspendCancellableCoroutine { continuation ->
            Geocoder(context, SINGAPORE_LOCALE).getFromLocationName(
                query,
                limit,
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
        const val MIN_SEARCH_LENGTH = 2
        val SINGAPORE_LOCALE: Locale = Locale("en", "SG")
    }
}
