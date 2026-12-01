package sg.tehhanlin.ridecompare.domain

/**
 * Compares returned quotes without pretending they are like-for-like.
 *
 * Only quotes that are live (or explicitly user-entered), unexpired and in SGD take part.
 * The "lowest" badge uses the lower end of each returned range, and the caveat flags are
 * surfaced next to the result so a cheap-looking number is never presented as the final price.
 */
object FareComparison {

    data class Comparison(
        val quotes: List<FareQuote> = emptyList(),
        val lowestQuoteIds: Set<String> = emptySet(),
        val rideTypesDiffer: Boolean = false,
        val feesMayDiffer: Boolean = false,
        val hasExpiredQuotes: Boolean = false,
    ) {
        val hasQuotes: Boolean get() = quotes.isNotEmpty()

        fun isLowest(quote: FareQuote): Boolean = quote.id in lowestQuoteIds
    }

    fun compare(
        results: Map<ProviderId, ProviderResult>,
        nowEpochSeconds: Long,
    ): Comparison {
        val allQuotes = results.values.flatMap { result ->
            (result as? ProviderResult.Quoted)?.quotes.orEmpty()
        }
        val hasExpired = allQuotes.any { it.isExpired(nowEpochSeconds) }

        val eligible = allQuotes
            .filter { !it.isExpired(nowEpochSeconds) }
            .filter { it.minFare.currencyCode == "SGD" && it.maxFare.currencyCode == "SGD" }
            .sortedWith(compareBy({ it.minFare.amount }, { it.maxFare.amount }))

        if (eligible.isEmpty()) {
            return Comparison(hasExpiredQuotes = hasExpired)
        }

        val cheapest = eligible.first().minFare
        val lowest = eligible
            .filter { it.minFare.amount.compareTo(cheapest.amount) == 0 }
            .map { it.id }
            .toSet()

        return Comparison(
            quotes = eligible,
            lowestQuoteIds = lowest,
            rideTypesDiffer = eligible.map { it.serviceName.trim().lowercase() }.distinct().size > 1,
            feesMayDiffer = eligible.any { it.includesAllFees == null },
            hasExpiredQuotes = hasExpired,
        )
    }
}
