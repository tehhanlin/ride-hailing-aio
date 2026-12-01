package sg.tehhanlin.ridecompare.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class FareComparisonTest {

    private val now = 1_700_000_000L

    @Test
    fun `lowest quote across providers is identified`() {
        val grab = quote(ProviderId.GRAB, min = "12.50", max = "14.00")
        val gojek = quote(ProviderId.GOJEK, min = "9.80", max = "10.40")

        val comparison = FareComparison.compare(
            mapOf(
                ProviderId.GRAB to ProviderResult.Quoted(listOf(grab)),
                ProviderId.GOJEK to ProviderResult.Quoted(listOf(gojek)),
            ),
            now,
        )

        assertTrue(comparison.hasQuotes)
        assertEquals(gojek.id, comparison.quotes.first().id)
        assertEquals(setOf(gojek.id), comparison.lowestQuoteIds)
        assertTrue(comparison.isLowest(gojek))
        assertFalse(comparison.isLowest(grab))
    }

    @Test
    fun `expired quotes are excluded from comparison`() {
        val expired = quote(ProviderId.GRAB, min = "5.00", expiresAt = now - 1)
        val live = quote(ProviderId.GOJEK, min = "8.00", expiresAt = now + 120)

        val comparison = FareComparison.compare(
            mapOf(
                ProviderId.GRAB to ProviderResult.Quoted(listOf(expired)),
                ProviderId.GOJEK to ProviderResult.Quoted(listOf(live)),
            ),
            now,
        )

        assertEquals(listOf(live.id), comparison.quotes.map { it.id })
        assertEquals(setOf(live.id), comparison.lowestQuoteIds)
        assertTrue(comparison.hasExpiredQuotes)
    }

    @Test
    fun `non SGD quotes are never compared as prices`() {
        val myr = quote(ProviderId.GRAB, min = "5.00", currency = "MYR")

        val comparison = FareComparison.compare(
            mapOf(ProviderId.GRAB to ProviderResult.Quoted(listOf(myr))),
            now,
        )

        assertFalse(comparison.hasQuotes)
        assertTrue(comparison.lowestQuoteIds.isEmpty())
    }

    @Test
    fun `ties mark every cheapest quote`() {
        val a = quote(ProviderId.GRAB, min = "10.00")
        val b = quote(ProviderId.TADA, min = "10.00")

        val comparison = FareComparison.compare(
            mapOf(
                ProviderId.GRAB to ProviderResult.Quoted(listOf(a)),
                ProviderId.TADA to ProviderResult.Quoted(listOf(b)),
            ),
            now,
        )

        assertEquals(setOf(a.id, b.id), comparison.lowestQuoteIds)
    }

    @Test
    fun `different ride types and unknown fees are flagged`() {
        val car = quote(ProviderId.GRAB, service = "GrabCar", fees = true)
        val taxi = quote(ProviderId.CDG_ZIG, service = "Taxi", fees = null)

        val comparison = FareComparison.compare(
            mapOf(
                ProviderId.GRAB to ProviderResult.Quoted(listOf(car)),
                ProviderId.CDG_ZIG to ProviderResult.Quoted(listOf(taxi)),
            ),
            now,
        )

        assertTrue(comparison.rideTypesDiffer)
        assertTrue(comparison.feesMayDiffer)
    }

    @Test
    fun `same ride type with known fees does not raise caveats`() {
        val a = quote(ProviderId.GRAB, service = "GrabCar", fees = true)
        val b = quote(ProviderId.GOJEK, service = "GrabCar", fees = true)

        val comparison = FareComparison.compare(
            mapOf(
                ProviderId.GRAB to ProviderResult.Quoted(listOf(a)),
                ProviderId.GOJEK to ProviderResult.Quoted(listOf(b)),
            ),
            now,
        )

        assertFalse(comparison.rideTypesDiffer)
        assertFalse(comparison.feesMayDiffer)
    }

    @Test
    fun `unavailable providers do not create quotes`() {
        val comparison = FareComparison.compare(
            mapOf(
                ProviderId.GOJEK to ProviderResult.Unavailable("No API", partnerApiRequired = false),
                ProviderId.TADA to ProviderResult.Failed("boom", retryable = true),
                ProviderId.CDG_ZIG to ProviderResult.NoQuote("No services"),
            ),
            now,
        )

        assertFalse(comparison.hasQuotes)
        assertTrue(comparison.quotes.isEmpty())
    }

    private fun quote(
        provider: ProviderId,
        service: String = "GrabCar",
        min: String = "10.00",
        max: String = min,
        expiresAt: Long? = now + 300,
        fees: Boolean? = null,
        currency: String = "SGD",
    ): FareQuote = FareQuote(
        provider = provider,
        serviceName = service,
        minFare = Money(BigDecimal(min), currency),
        maxFare = Money(BigDecimal(max), currency),
        fetchedAtEpochSeconds = now,
        expiresAtEpochSeconds = expiresAt,
        includesAllFees = fees,
    )
}
