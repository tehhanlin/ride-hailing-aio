package sg.tehhanlin.ridecompare.data.providers.grab

import kotlinx.coroutines.withTimeoutOrNull
import sg.tehhanlin.ridecompare.data.geo.AddressGeocoder
import sg.tehhanlin.ridecompare.data.geo.GeocodeOutcome
import sg.tehhanlin.ridecompare.data.providers.ProviderCatalog
import sg.tehhanlin.ridecompare.domain.GeoPoint
import sg.tehhanlin.ridecompare.domain.Place
import sg.tehhanlin.ridecompare.domain.ProviderResult
import sg.tehhanlin.ridecompare.domain.RideProvider
import sg.tehhanlin.ridecompare.domain.TripRequest

/**
 * Grab adapter.
 *
 * Live fares are only possible with Grab Public Partner API credentials (partner onboarding
 * required). Without them the provider reports "unavailable" and the UI never shows a price.
 */
class GrabProvider(
    private val config: GrabConfig,
    private val geocoder: AddressGeocoder,
    private val apiFactory: (GrabConfig) -> GrabApiClient = { GrabApiClient(it) },
) : RideProvider {

    override val info = ProviderCatalog.GRAB

    private val api: GrabApiClient by lazy { apiFactory(config) }

    override suspend fun fetchQuotes(trip: TripRequest): ProviderResult {
        if (!config.isConfigured) {
            return ProviderResult.Unavailable(
                reason = "Grab fares need an approved partner account or a configured fare proxy. This build has neither.",
                partnerApiRequired = true,
            )
        }

        val pickup = when (val resolved = resolve(trip.pickup)) {
            is Resolution.Point -> resolved
            is Resolution.Problem -> return ProviderResult.Failed(resolved.message, resolved.retryable)
        }
        val dropoff = when (val resolved = resolve(trip.dropoff)) {
            is Resolution.Point -> resolved
            is Resolution.Problem -> return ProviderResult.Failed(resolved.message, resolved.retryable)
        }

        return try {
            val estimate = api.estimate(pickup.point, dropoff.point)
            if (estimate.quotes.isEmpty()) {
                ProviderResult.NoQuote("Grab returned no ride services for this route right now.")
            } else {
                ProviderResult.Quoted(
                    quotes = estimate.quotes,
                    resolutionNote = "${pickup.label} → ${dropoff.label}",
                )
            }
        } catch (e: GrabApiException) {
            ProviderResult.Failed(e.userMessage, e.retryable)
        } catch (e: Exception) {
            // Defensive: a provider bug must not take down the whole comparison.
            if (e is kotlinx.coroutines.CancellationException) throw e
            ProviderResult.Failed("Grab's fare service couldn't be reached. Try again.", retryable = true)
        }
    }

    /** Resolves typed addresses to coordinates, which Grab's estimate API requires. */
    private suspend fun resolve(place: Place): Resolution {
        place.coordinates?.let { return Resolution.Point(it, place.label) }
        val outcome = withTimeoutOrNull(GEOCODE_TIMEOUT_MS) { geocoder.findPlace(place.label) }
            ?: return Resolution.Problem(
                message = "Looking up \"${place.label}\" took too long. Try again or use your current location.",
                retryable = true,
            )
        return when (outcome) {
            is GeocodeOutcome.Found -> Resolution.Point(outcome.point, outcome.formattedAddress)
            GeocodeOutcome.NotFound -> Resolution.Problem(
                message = "Couldn't find \"${place.label}\" in Singapore. Add a postal code or use your current location.",
                retryable = false,
            )
            is GeocodeOutcome.Unavailable -> Resolution.Problem(outcome.reason, retryable = false)
            is GeocodeOutcome.Failed -> Resolution.Problem(outcome.reason, retryable = true)
        }
    }

    private companion object {
        const val GEOCODE_TIMEOUT_MS = 10_000L
    }

    private sealed interface Resolution {
        data class Point(val point: GeoPoint, val label: String) : Resolution
        data class Problem(val message: String, val retryable: Boolean) : Resolution
    }
}
