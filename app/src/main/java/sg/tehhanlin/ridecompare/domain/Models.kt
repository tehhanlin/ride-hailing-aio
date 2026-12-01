package sg.tehhanlin.ridecompare.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** The four Singapore ride-hailing services this app compares. */
enum class ProviderId {
    GRAB,
    GOJEK,
    TADA,
    CDG_ZIG,
}

/**
 * What kind of fare integration a provider genuinely supports.
 *
 * This drives the UI so that a provider without a public fare API is never rendered as if it
 * returned a live price.
 */
enum class ProviderCapability {
    /** A documented, authorised fare API exists and this build can call it when configured. */
    LIVE_FARE_API,

    /** A documented API exists only behind partner onboarding/credentials. */
    PARTNER_API_ONLY,

    /** No documented fare-estimate API is published for third-party apps. */
    NO_PUBLIC_FARE_API,
}

data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
) {
    init {
        require(latitude in -90.0..90.0) { "latitude out of range" }
        require(longitude in -180.0..180.0) { "longitude out of range" }
    }
}

/**
 * A place the user typed, optionally resolved to coordinates.
 *
 * Coordinates are only required by providers whose fare API takes lat/lng (currently Grab).
 * Text-only places are still valid for handoff to a provider app.
 */
data class Place(
    val label: String,
    val coordinates: GeoPoint? = null,
)

data class TripRequest(
    val pickup: Place,
    val dropoff: Place,
)

/** Money in a specific currency. Grab returns minor units plus a currency exponent. */
data class Money(
    val amount: BigDecimal,
    val currencyCode: String = "SGD",
) : Comparable<Money> {

    override fun compareTo(other: Money): Int {
        require(currencyCode == other.currencyCode) { "cannot compare $currencyCode with ${other.currencyCode}" }
        return amount.compareTo(other.amount)
    }

    /** SG-focused display: "S$12.30". Other currencies fall back to their ISO code. */
    fun display(): String {
        val rounded = amount.setScale(2, RoundingMode.HALF_UP).toPlainString()
        return if (currencyCode == "SGD") "S\$" + rounded else "$currencyCode $rounded"
    }

    companion object {
        fun sgd(amount: String): Money = Money(BigDecimal(amount), "SGD")
    }
}

enum class QuoteSource {
    /** Returned by a documented provider API. */
    LIVE_API,

    /** Typed in by the user from what the provider app showed. Never presented as live. */
    USER_ENTERED,
}

data class FareQuote(
    val provider: ProviderId,
    val serviceName: String,
    val minFare: Money,
    val maxFare: Money,
    val fetchedAtEpochSeconds: Long,
    /** Unix epoch seconds, when the provider tells us. */
    val expiresAtEpochSeconds: Long? = null,
    /** null means the provider did not say whether booking/toll/surge fees are included. */
    val includesAllFees: Boolean? = null,
    val source: QuoteSource = QuoteSource.LIVE_API,
) {
    val id: String
        get() = "${provider.name}|$serviceName|${minFare.amount.toPlainString()}|${maxFare.amount.toPlainString()}"

    fun isExpired(nowEpochSeconds: Long): Boolean =
        expiresAtEpochSeconds != null && expiresAtEpochSeconds <= nowEpochSeconds

    fun priceLabel(): String =
        if (minFare.amount.compareTo(maxFare.amount) == 0) {
            minFare.display()
        } else {
            "${minFare.display()} – ${maxFare.display()}"
        }
}

/** Result of asking one provider for fares. */
sealed interface ProviderResult {
    data class Quoted(
        val quotes: List<FareQuote>,
        /** Optional note about how typed addresses were resolved before the API call. */
        val resolutionNote: String? = null,
    ) : ProviderResult

    data class NoQuote(val reason: String) : ProviderResult

    data class Unavailable(
        val reason: String,
        /** True when the blocker is partner credentials/onboarding rather than the absence of an API. */
        val partnerApiRequired: Boolean,
    ) : ProviderResult

    data class Failed(
        val reason: String,
        val retryable: Boolean = true,
    ) : ProviderResult
}

/** Static, verified metadata about a provider. */
data class ProviderInfo(
    val id: ProviderId,
    val displayName: String,
    val packageName: String,
    val capability: ProviderCapability,
    val playStoreUrl: String,
    /** Short, factual description of how fares can be obtained. */
    val fareApiSummary: String,
    /** What happens after tapping "Open". */
    val handoffSummary: String,
)

/**
 * The single seam every provider integration implements.
 *
 * Implementations must only use documented, authorised interfaces. A provider without one
 * returns [ProviderResult.Unavailable] instead of inventing a price.
 */
interface RideProvider {
    val info: ProviderInfo

    suspend fun fetchQuotes(trip: TripRequest): ProviderResult
}

/** Normalises user input so "Marina Bay Sands" and "marina bay sands, singapore" compare equal. */
object LocationText {
    private val whitespace = Regex("\\s+")
    private val trailingPunctuation = Regex("[\\s,.;]+$")
    private val singaporeSuffix = Regex("[,]?\\s*singapore$", RegexOption.IGNORE_CASE)

    fun normalize(raw: String): String =
        raw.trim()
            .lowercase(Locale.ROOT)
            .replace(whitespace, " ")
            .replace(trailingPunctuation, "")
            .replace(singaporeSuffix, "")
            .replace(Regex("\\s+"), " ")
            .trim()
}
