package sg.tehhanlin.ridecompare.data.providers

import sg.tehhanlin.ridecompare.domain.ProviderCapability
import sg.tehhanlin.ridecompare.domain.ProviderId
import sg.tehhanlin.ridecompare.domain.ProviderInfo

/**
 * Verified, static metadata for each provider. Keep this the single source of truth for
 * package names and integration status; see docs/PROVIDERS.md for the evidence behind each row.
 */
object ProviderCatalog {

    const val GRAB_PACKAGE = "com.grabtaxi.passenger"
    const val GOJEK_PACKAGE = "com.gojek.app"
    const val TADA_PACKAGE = "io.mvlchain.tada"
    const val CDG_ZIG_PACKAGE = "com.codigo.comfort"

    val GRAB = ProviderInfo(
        id = ProviderId.GRAB,
        displayName = "Grab",
        packageName = GRAB_PACKAGE,
        capability = ProviderCapability.LIVE_FARE_API,
        playStoreUrl = "https://play.google.com/store/apps/details?id=$GRAB_PACKAGE",
        fareApiSummary = "Fares come from Grab's Public Partner API through a backend proxy (or partner credentials for local development).",
        handoffSummary = "Opens Grab. Confirm the same pickup and destination there.",
    )

    val GOJEK = ProviderInfo(
        id = ProviderId.GOJEK,
        displayName = "Gojek",
        packageName = GOJEK_PACKAGE,
        capability = ProviderCapability.NO_PUBLIC_FARE_API,
        playStoreUrl = "https://play.google.com/store/apps/details?id=$GOJEK_PACKAGE",
        fareApiSummary = "Gojek does not publish a fare-estimate API for third-party apps.",
        handoffSummary = "Opens Gojek. Enter the trip there to see its price.",
    )

    val TADA = ProviderInfo(
        id = ProviderId.TADA,
        displayName = "TADA",
        packageName = TADA_PACKAGE,
        capability = ProviderCapability.PARTNER_API_ONLY,
        playStoreUrl = "https://play.google.com/store/apps/details?id=$TADA_PACKAGE",
        fareApiSummary = "TADA offers APIs to tech integrators through a commercial partnership; there is no public fare API.",
        handoffSummary = "Opens TADA. Enter the trip there to see its price.",
    )

    val CDG_ZIG = ProviderInfo(
        id = ProviderId.CDG_ZIG,
        displayName = "CDG Zig",
        packageName = CDG_ZIG_PACKAGE,
        capability = ProviderCapability.NO_PUBLIC_FARE_API,
        playStoreUrl = "https://play.google.com/store/apps/details?id=$CDG_ZIG_PACKAGE",
        fareApiSummary = "CDG Zig does not publish a fare-estimate API for third-party apps.",
        handoffSummary = "Opens CDG Zig. Enter the trip there to see its price.",
    )

    val all: List<ProviderInfo> = listOf(GRAB, GOJEK, TADA, CDG_ZIG)
}
