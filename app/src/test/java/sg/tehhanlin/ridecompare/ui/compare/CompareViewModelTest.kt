package sg.tehhanlin.ridecompare.ui.compare

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import sg.tehhanlin.ridecompare.data.geo.AddressGeocoder
import sg.tehhanlin.ridecompare.data.geo.GeocodeOutcome
import sg.tehhanlin.ridecompare.data.geo.LocationOutcome
import sg.tehhanlin.ridecompare.data.geo.LocationSource
import sg.tehhanlin.ridecompare.data.geo.PlaceSuggestion
import sg.tehhanlin.ridecompare.data.handoff.HandoffGateway
import sg.tehhanlin.ridecompare.data.handoff.HandoffOutcome
import sg.tehhanlin.ridecompare.data.handoff.ProviderApp
import sg.tehhanlin.ridecompare.data.providers.ProviderCatalog
import sg.tehhanlin.ridecompare.domain.FareQuote
import sg.tehhanlin.ridecompare.domain.GeoPoint
import sg.tehhanlin.ridecompare.domain.Money
import sg.tehhanlin.ridecompare.domain.ProviderId
import sg.tehhanlin.ridecompare.domain.ProviderInfo
import sg.tehhanlin.ridecompare.domain.ProviderResult
import sg.tehhanlin.ridecompare.domain.RideProvider
import sg.tehhanlin.ridecompare.domain.TripInputError
import sg.tehhanlin.ridecompare.domain.TripRequest
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class CompareViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val now = 1_700_000_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `compare presents each provider outcome distinctly`() {
        val grab = FakeProvider(ProviderCatalog.GRAB, ProviderResult.Quoted(listOf(quote(ProviderId.GRAB, "10.00"))))
        val gojek = FakeProvider(ProviderCatalog.GOJEK, ProviderResult.Unavailable("No public API", false))
        val tada = FakeProvider(ProviderCatalog.TADA, ProviderResult.Unavailable("Partner only", true))
        val zig = FakeProvider(ProviderCatalog.CDG_ZIG, ProviderResult.Failed("Temporary", true))
        val viewModel = viewModel(listOf(grab, gojek, tada, zig))

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()

        val state = viewModel.state.value
        assertTrue(state.hasCompared)
        assertFalse(state.isComparing)
        assertTrue(state.stateFor(ProviderId.GRAB) is ProviderUiState.Quoted)
        assertTrue(state.stateFor(ProviderId.GOJEK) is ProviderUiState.Unavailable)
        assertTrue(state.stateFor(ProviderId.TADA) is ProviderUiState.Unavailable)
        assertTrue(state.stateFor(ProviderId.CDG_ZIG) is ProviderUiState.Error)
        assertEquals(1, state.comparison.lowestQuoteIds.size)
        assertTrue(state.comparison.hasQuotes)
    }

    @Test
    fun `typing resolves suggestions and selecting one stores coordinates`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val suggestion = PlaceSuggestion(
            label = "Marina Bay Sands, 10 Bayfront Ave, Singapore 018956",
            coordinates = GeoPoint(1.2834, 103.8607),
        )
        val geocoder = FakeGeocoder(listOf(suggestion))
        val viewModel = CompareViewModel(
            providers = listOf(FakeProvider(ProviderCatalog.GRAB, ProviderResult.NoQuote("x"))),
            handoff = FakeHandoff(),
            locationSource = FakeLocation(),
            geocoder = geocoder,
            clock = { now },
            dispatcher = dispatcher,
            searchDebounceMs = 300L,
        )

        viewModel.onPickupChanged("Marina Bay")
        advanceTimeBy(350)
        runCurrent()

        assertEquals(listOf(suggestion), viewModel.state.value.pickupSuggestions)
        assertEquals(listOf("Marina Bay"), geocoder.queries)

        viewModel.selectPickupSuggestion(suggestion)

        assertEquals(suggestion.label, viewModel.state.value.pickupText)
        assertEquals(suggestion.coordinates, viewModel.state.value.pickupPlace?.coordinates)
        assertTrue(viewModel.state.value.pickupSuggestions.isEmpty())
    }

    @Test
    fun `empty address results set a no-match hint`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val geocoder = FakeGeocoder(emptyList())
        val viewModel = CompareViewModel(
            providers = listOf(FakeProvider(ProviderCatalog.GRAB, ProviderResult.NoQuote("x"))),
            handoff = FakeHandoff(),
            locationSource = FakeLocation(),
            geocoder = geocoder,
            clock = { now },
            dispatcher = dispatcher,
            searchDebounceMs = 300L,
        )

        viewModel.onPickupChanged("Nowhere Road")
        advanceTimeBy(350)
        runCurrent()

        assertTrue(viewModel.state.value.pickupNoMatches)
        assertTrue(viewModel.state.value.pickupSuggestions.isEmpty())
    }

    @Test
    fun `short queries do not hit the geocoder`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val geocoder = FakeGeocoder(emptyList())
        val viewModel = CompareViewModel(
            providers = listOf(FakeProvider(ProviderCatalog.GRAB, ProviderResult.NoQuote("x"))),
            handoff = FakeHandoff(),
            locationSource = FakeLocation(),
            geocoder = geocoder,
            clock = { now },
            dispatcher = dispatcher,
            searchDebounceMs = 300L,
        )

        viewModel.onPickupChanged("M")
        advanceTimeBy(500)
        runCurrent()

        assertTrue(geocoder.queries.isEmpty())
        assertTrue(viewModel.state.value.pickupSuggestions.isEmpty())
    }

    @Test
    fun `missing pickup blocks the comparison`() {
        val grab = FakeProvider(ProviderCatalog.GRAB, ProviderResult.Quoted(listOf(quote(ProviderId.GRAB, "10.00"))))
        val viewModel = viewModel(listOf(grab))

        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()

        val state = viewModel.state.value
        assertEquals(TripInputError.PICKUP_BLANK, state.pickupError)
        assertFalse(state.hasCompared)
        assertEquals(0, grab.calls)
    }

    @Test
    fun `identical pickup and destination is rejected`() {
        val grab = FakeProvider(ProviderCatalog.GRAB, ProviderResult.NoQuote("none"))
        val viewModel = viewModel(listOf(grab))

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("marina bay sands, Singapore")
        viewModel.compare()

        assertEquals(TripInputError.SAME_LOCATION, viewModel.state.value.dropoffError)
        assertEquals(0, grab.calls)
    }

    @Test
    fun `a provider exception is isolated and other quotes survive`() {
        val boom = FakeProvider(
            info = ProviderCatalog.TADA,
            result = ProviderResult.NoQuote("unused"),
            failure = IllegalStateException("boom"),
        )
        val grab = FakeProvider(ProviderCatalog.GRAB, ProviderResult.Quoted(listOf(quote(ProviderId.GRAB, "12.00"))))
        val viewModel = viewModel(listOf(grab, boom))

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()

        val state = viewModel.state.value
        assertTrue(state.stateFor(ProviderId.TADA) is ProviderUiState.Error)
        assertTrue(state.comparison.hasQuotes)
        assertEquals(1, state.comparison.quotes.size)
    }

    @Test
    fun `no provider prices leaves the comparison empty but statuses visible`() {
        val gojek = FakeProvider(ProviderCatalog.GOJEK, ProviderResult.Unavailable("No API", false))
        val viewModel = viewModel(listOf(gojek))

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()

        assertFalse(viewModel.state.value.comparison.hasQuotes)
        assertTrue(viewModel.state.value.stateFor(ProviderId.GOJEK) is ProviderUiState.Unavailable)
    }

    @Test
    fun `handoff to a missing app opens that provider's store listing`() {
        val handoff = FakeHandoff(installed = emptySet())
        val grab = FakeProvider(ProviderCatalog.GRAB, ProviderResult.Quoted(listOf(quote(ProviderId.GRAB, "10.00"))))
        val viewModel = viewModel(listOf(grab), handoff = handoff)

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()
        viewModel.selectProvider(ProviderId.GRAB)
        viewModel.confirmHandoff()

        assertEquals("com.grabtaxi.passenger", handoff.openedStore?.packageName)
        assertNull(viewModel.state.value.selectedProvider)
        assertTrue(viewModel.state.value.message?.text.orEmpty().contains("isn't installed"))
    }

    @Test
    fun `handoff to an installed app launches it`() {
        val handoff = FakeHandoff(installed = setOf(ProviderId.GRAB))
        val grab = FakeProvider(ProviderCatalog.GRAB, ProviderResult.Quoted(listOf(quote(ProviderId.GRAB, "10.00"))))
        val viewModel = viewModel(listOf(grab), handoff = handoff)

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()
        viewModel.selectProvider(ProviderId.GRAB)
        viewModel.confirmHandoff()

        assertEquals("com.grabtaxi.passenger", handoff.openedApp?.packageName)
        assertTrue(viewModel.state.value.message?.text.orEmpty().contains("Opening"))
    }

    @Test
    fun `failed handoff offers the store and can retry there`() {
        val handoff = FakeHandoff(
            installed = setOf(ProviderId.GRAB),
            appOutcome = HandoffOutcome.Failed("Couldn't open Grab."),
        )
        val grab = FakeProvider(ProviderCatalog.GRAB, ProviderResult.Quoted(listOf(quote(ProviderId.GRAB, "10.00"))))
        val viewModel = viewModel(listOf(grab), handoff = handoff)

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()
        viewModel.selectProvider(ProviderId.GRAB)
        viewModel.confirmHandoff()

        assertEquals(ProviderId.GRAB, viewModel.state.value.handoffFailure?.providerId)
        viewModel.dismissHandoffFailure()
        assertNull(viewModel.state.value.handoffFailure)
        viewModel.openStore(ProviderId.GRAB)
        assertEquals("com.grabtaxi.passenger", handoff.openedStore?.packageName)
    }

    @Test
    fun `store failure is surfaced as a handoff failure`() {
        val handoff = FakeHandoff(
            installed = emptySet(),
            storeOutcome = HandoffOutcome.Failed("No store on this device."),
        )
        val viewModel = viewModel(
            providers = listOf(FakeProvider(ProviderCatalog.GRAB, ProviderResult.NoQuote("x"))),
            handoff = handoff,
        )

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()
        viewModel.selectProvider(ProviderId.GRAB)
        viewModel.confirmHandoff()

        assertEquals("No store on this device.", viewModel.state.value.handoffFailure?.message)
        assertEquals(ProviderId.GRAB, viewModel.state.value.handoffFailure?.providerId)
    }

    @Test
    fun `installed status is exposed per provider`() {
        val handoff = FakeHandoff(installed = setOf(ProviderId.GRAB, ProviderId.TADA))
        val viewModel = viewModel(
            listOf(
                FakeProvider(ProviderCatalog.GRAB, ProviderResult.NoQuote("x")),
                FakeProvider(ProviderCatalog.GOJEK, ProviderResult.NoQuote("x")),
                FakeProvider(ProviderCatalog.TADA, ProviderResult.NoQuote("x")),
            ),
            handoff = handoff,
        )

        assertEquals(true, viewModel.state.value.installedProviders[ProviderId.GRAB])
        assertEquals(false, viewModel.state.value.installedProviders[ProviderId.GOJEK])
        assertEquals(true, viewModel.state.value.installedProviders[ProviderId.TADA])
    }

    @Test
    fun `current location fills pickup with coordinates`() {
        val viewModel = viewModel(listOf(FakeProvider(ProviderCatalog.GRAB, ProviderResult.NoQuote("x"))))

        viewModel.useCurrentLocation()

        val state = viewModel.state.value
        assertEquals(CompareViewModel.CURRENT_LOCATION_LABEL, state.pickupText)
        assertNotNull(state.pickupPlace?.coordinates)
        assertEquals(1.3521, state.pickupPlace!!.coordinates!!.latitude, 0.0001)
    }

    @Test
    fun `swap clears stale comparison results`() {
        val grab = FakeProvider(ProviderCatalog.GRAB, ProviderResult.Quoted(listOf(quote(ProviderId.GRAB, "10.00"))))
        val viewModel = viewModel(listOf(grab))

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()
        assertTrue(viewModel.state.value.hasCompared)

        viewModel.onSwapLocations()

        val state = viewModel.state.value
        assertEquals("Changi Airport", state.pickupText)
        assertEquals("Marina Bay Sands", state.dropoffText)
        assertFalse(state.hasCompared)
        assertTrue(state.results.isEmpty())
        assertFalse(state.comparison.hasQuotes)
    }

    @Test
    fun `refreshNow drops quotes that expired while on screen`() {
        var now = this.now
        val expiring = FareQuote(
            provider = ProviderId.GRAB,
            serviceName = "GrabCar",
            minFare = Money(BigDecimal("10.00"), "SGD"),
            maxFare = Money(BigDecimal("11.00"), "SGD"),
            fetchedAtEpochSeconds = now,
            expiresAtEpochSeconds = now + 10,
        )
        val grab = FakeProvider(ProviderCatalog.GRAB, ProviderResult.Quoted(listOf(expiring)))
        val viewModel = CompareViewModel(
            providers = listOf(grab),
            handoff = FakeHandoff(),
            locationSource = FakeLocation(),
            geocoder = FakeGeocoder(),
            clock = { now },
            dispatcher = dispatcher,
        )

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()
        assertTrue(viewModel.state.value.comparison.hasQuotes)

        now += 20
        viewModel.refreshNow()

        assertFalse(viewModel.state.value.comparison.hasQuotes)
        assertTrue(viewModel.state.value.comparison.hasExpiredQuotes)
        assertEquals(now, viewModel.state.value.nowEpochSeconds)
    }

    @Test
    fun `location failure is surfaced without leaving the loading state`() {
        val viewModel = viewModel(
            providers = listOf(FakeProvider(ProviderCatalog.GRAB, ProviderResult.NoQuote("x"))),
            location = FakeLocation(LocationOutcome.Unavailable("Turn on location.")),
        )

        viewModel.useCurrentLocation()

        assertFalse(viewModel.state.value.isLocating)
        assertEquals("Turn on location.", viewModel.state.value.message?.text)
    }

    @Test
    fun `editing the trip clears stale comparison results`() {
        val grab = FakeProvider(ProviderCatalog.GRAB, ProviderResult.Quoted(listOf(quote(ProviderId.GRAB, "10.00"))))
        val viewModel = viewModel(listOf(grab))

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()
        assertTrue(viewModel.state.value.hasCompared)

        viewModel.onDropoffChanged("Changi Airport Terminal 1")

        val state = viewModel.state.value
        assertFalse(state.hasCompared)
        assertTrue(state.results.isEmpty())
        assertFalse(state.comparison.hasQuotes)
    }

    @Test
    fun `retry re-queries only the failed provider`() {
        val grab = FakeProvider(ProviderCatalog.GRAB, ProviderResult.Quoted(listOf(quote(ProviderId.GRAB, "10.00"))))
        val tada = FakeProvider(ProviderCatalog.TADA, ProviderResult.Failed("temporary", true))
        val viewModel = viewModel(listOf(grab, tada))

        viewModel.onPickupChanged("Marina Bay Sands")
        viewModel.onDropoffChanged("Changi Airport")
        viewModel.compare()
        assertEquals(1, tada.calls)

        viewModel.retryProvider(ProviderId.TADA)

        assertEquals(2, tada.calls)
        assertEquals(1, grab.calls)
    }

    private fun viewModel(
        providers: List<RideProvider>,
        handoff: HandoffGateway = FakeHandoff(),
        location: LocationSource = FakeLocation(),
        geocoder: AddressGeocoder = FakeGeocoder(),
    ): CompareViewModel = CompareViewModel(
        providers = providers,
        handoff = handoff,
        locationSource = location,
        geocoder = geocoder,
        clock = { now },
        dispatcher = dispatcher,
        searchDebounceMs = 0L,
    )

    private fun quote(provider: ProviderId, min: String): FareQuote = FareQuote(
        provider = provider,
        serviceName = "GrabCar",
        minFare = Money(BigDecimal(min), "SGD"),
        maxFare = Money(BigDecimal(min), "SGD"),
        fetchedAtEpochSeconds = now,
        expiresAtEpochSeconds = now + 300,
    )

    private class FakeProvider(
        override val info: ProviderInfo,
        private val result: ProviderResult,
        private val failure: Throwable? = null,
    ) : RideProvider {
        var calls: Int = 0

        override suspend fun fetchQuotes(trip: TripRequest): ProviderResult {
            calls++
            failure?.let { throw it }
            return result
        }
    }

    private class FakeHandoff(
        private val installed: Set<ProviderId> = emptySet(),
        private val appOutcome: HandoffOutcome? = null,
        private val storeOutcome: HandoffOutcome? = null,
    ) : HandoffGateway {
        var openedApp: ProviderApp? = null
        var openedStore: ProviderApp? = null

        override fun isInstalled(app: ProviderApp): Boolean = app.id in installed

        override fun openApp(app: ProviderApp): HandoffOutcome {
            openedApp = app
            return appOutcome ?: HandoffOutcome.OpenedApp(app)
        }

        override fun openStore(app: ProviderApp): HandoffOutcome {
            openedStore = app
            return storeOutcome ?: HandoffOutcome.OpenedStore(app)
        }
    }

    private class FakeGeocoder(
        private val suggestions: List<PlaceSuggestion> = emptyList(),
    ) : AddressGeocoder {
        val queries = mutableListOf<String>()

        override suspend fun findPlace(address: String): GeocodeOutcome = GeocodeOutcome.NotFound

        override suspend fun search(address: String, limit: Int): List<PlaceSuggestion> {
            queries += address
            return suggestions.take(limit)
        }
    }

    private class FakeLocation(
        private val outcome: LocationOutcome = LocationOutcome.Success(GeoPoint(1.3521, 103.8198)),
    ) : LocationSource {
        override suspend fun currentLocation(): LocationOutcome = outcome
    }
}
