package sg.tehhanlin.ridecompare.data.providers

import sg.tehhanlin.ridecompare.domain.ProviderResult
import sg.tehhanlin.ridecompare.domain.RideProvider
import sg.tehhanlin.ridecompare.domain.TripRequest

/** Gojek documents no public fare-estimate API; never fabricate a price for it. */
class GojekProvider : RideProvider {
    override val info = ProviderCatalog.GOJEK

    override suspend fun fetchQuotes(trip: TripRequest): ProviderResult = ProviderResult.Unavailable(
        reason = "Gojek doesn't publish a fare API for third-party apps. Open Gojek to see its live price.",
        partnerApiRequired = false,
    )
}

/** TADA exposes APIs only through a commercial tech-integrator partnership. */
class TadaProvider : RideProvider {
    override val info = ProviderCatalog.TADA

    override suspend fun fetchQuotes(trip: TripRequest): ProviderResult = ProviderResult.Unavailable(
        reason = "TADA hasn't published a public fare API. Open TADA to see its live price.",
        partnerApiRequired = true,
    )
}

/** CDG Zig publishes no fare-estimate API for third-party apps. */
class CdgZigProvider : RideProvider {
    override val info = ProviderCatalog.CDG_ZIG

    override suspend fun fetchQuotes(trip: TripRequest): ProviderResult = ProviderResult.Unavailable(
        reason = "CDG Zig doesn't publish a fare API for third-party apps. Open CDG Zig to see its live price.",
        partnerApiRequired = false,
    )
}
