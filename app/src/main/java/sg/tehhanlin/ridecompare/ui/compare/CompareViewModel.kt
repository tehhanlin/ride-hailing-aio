package sg.tehhanlin.ridecompare.ui.compare

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import sg.tehhanlin.ridecompare.data.geo.AddressGeocoder
import sg.tehhanlin.ridecompare.data.geo.LocationOutcome
import sg.tehhanlin.ridecompare.data.geo.LocationSource
import sg.tehhanlin.ridecompare.data.geo.PlaceSuggestion
import sg.tehhanlin.ridecompare.data.handoff.HandoffGateway
import sg.tehhanlin.ridecompare.data.handoff.HandoffOutcome
import sg.tehhanlin.ridecompare.data.handoff.HandoffPlanner
import sg.tehhanlin.ridecompare.data.handoff.HandoffTarget
import sg.tehhanlin.ridecompare.data.handoff.toProviderApp
import sg.tehhanlin.ridecompare.domain.FareComparison
import sg.tehhanlin.ridecompare.domain.FareQuote
import sg.tehhanlin.ridecompare.domain.Place
import sg.tehhanlin.ridecompare.domain.ProviderId
import sg.tehhanlin.ridecompare.domain.ProviderInfo
import sg.tehhanlin.ridecompare.domain.ProviderResult
import sg.tehhanlin.ridecompare.domain.RideProvider
import sg.tehhanlin.ridecompare.domain.TripInputError
import sg.tehhanlin.ridecompare.domain.TripRequest
import sg.tehhanlin.ridecompare.domain.TripValidator

sealed interface ProviderUiState {
    data object Idle : ProviderUiState
    data object Loading : ProviderUiState
    data class Quoted(
        val quotes: List<FareQuote>,
        val resolutionNote: String? = null,
    ) : ProviderUiState
    data class NoQuote(val reason: String) : ProviderUiState
    data class Unavailable(val reason: String, val partnerApiRequired: Boolean) : ProviderUiState
    data class Error(val reason: String, val retryable: Boolean) : ProviderUiState
}

data class UiMessage(val text: String)

data class HandoffFailure(
    val providerId: ProviderId,
    val message: String,
)

data class CompareUiState(
    val pickupText: String = "",
    val dropoffText: String = "",
    val pickupPlace: Place? = null,
    val dropoffPlace: Place? = null,
    val pickupError: TripInputError? = null,
    val dropoffError: TripInputError? = null,
    val isComparing: Boolean = false,
    val hasCompared: Boolean = false,
    val isLocating: Boolean = false,
    val pickupSuggestions: List<PlaceSuggestion> = emptyList(),
    val dropoffSuggestions: List<PlaceSuggestion> = emptyList(),
    val isSearchingPickup: Boolean = false,
    val isSearchingDropoff: Boolean = false,
    val pickupNoMatches: Boolean = false,
    val dropoffNoMatches: Boolean = false,
    val results: Map<ProviderId, ProviderUiState> = emptyMap(),
    val installedProviders: Map<ProviderId, Boolean> = emptyMap(),
    val comparison: FareComparison.Comparison = FareComparison.Comparison(),
    val selectedProvider: ProviderId? = null,
    val handoffFailure: HandoffFailure? = null,
    val message: UiMessage? = null,
    val showAbout: Boolean = false,
    val nowEpochSeconds: Long = 0L,
) {
    fun stateFor(id: ProviderId): ProviderUiState = results[id] ?: ProviderUiState.Idle
}

class CompareViewModel(
    private val providers: List<RideProvider>,
    private val handoff: HandoffGateway,
    private val locationSource: LocationSource,
    private val geocoder: AddressGeocoder,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val searchDebounceMs: Long = SEARCH_DEBOUNCE_MS,
) : ViewModel() {

    val providerInfos: List<ProviderInfo> = providers.map { it.info }

    private val apps = providers.associate { provider -> provider.info.id to provider.info.toProviderApp() }

    private val _state = MutableStateFlow(CompareUiState(nowEpochSeconds = clock()))
    val state: StateFlow<CompareUiState> = _state.asStateFlow()

    private var lastTrip: TripRequest? = null
    private var compareJob: Job? = null
    private var locationJob: Job? = null
    private var pickupSearchJob: Job? = null
    private var dropoffSearchJob: Job? = null
    private var comparisonGeneration = 0

    init {
        refreshInstalledApps()
    }

    fun onPickupChanged(value: String) {
        val hadComparison = _state.value.hasCompared
        _state.update { current ->
            current.copy(
                pickupText = value,
                pickupPlace = current.pickupPlace?.takeIf { it.label == value },
                pickupError = null,
                pickupSuggestions = emptyList(),
                isSearchingPickup = false,
                pickupNoMatches = false,
            )
        }
        if (hadComparison) clearResults()
        scheduleAddressSearch(AddressField.PICKUP, value)
    }

    fun onDropoffChanged(value: String) {
        val hadComparison = _state.value.hasCompared
        _state.update { current ->
            current.copy(
                dropoffText = value,
                dropoffPlace = current.dropoffPlace?.takeIf { it.label == value },
                dropoffError = null,
                dropoffSuggestions = emptyList(),
                isSearchingDropoff = false,
                dropoffNoMatches = false,
            )
        }
        if (hadComparison) clearResults()
        scheduleAddressSearch(AddressField.DROPOFF, value)
    }

    fun selectPickupSuggestion(suggestion: PlaceSuggestion) {
        pickupSearchJob?.cancel()
        val hadComparison = _state.value.hasCompared
        _state.update {
            it.copy(
                pickupText = suggestion.label,
                pickupPlace = Place(suggestion.label, suggestion.coordinates),
                pickupSuggestions = emptyList(),
                isSearchingPickup = false,
                pickupNoMatches = false,
                pickupError = null,
            )
        }
        if (hadComparison) clearResults()
    }

    fun selectDropoffSuggestion(suggestion: PlaceSuggestion) {
        dropoffSearchJob?.cancel()
        val hadComparison = _state.value.hasCompared
        _state.update {
            it.copy(
                dropoffText = suggestion.label,
                dropoffPlace = Place(suggestion.label, suggestion.coordinates),
                dropoffSuggestions = emptyList(),
                isSearchingDropoff = false,
                dropoffNoMatches = false,
                dropoffError = null,
            )
        }
        if (hadComparison) clearResults()
    }

    private fun scheduleAddressSearch(field: AddressField, query: String) {
        val existing = if (field == AddressField.PICKUP) pickupSearchJob else dropoffSearchJob
        existing?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < MIN_SEARCH_LENGTH) {
            publishSuggestions(field, emptyList(), searching = false, noMatches = false)
            return
        }
        val job = viewModelScope.launch(dispatcher) {
            delay(searchDebounceMs)
            publishSearching(field, true)
            val results = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                geocoder.search(trimmed, MAX_SUGGESTIONS)
            }.orEmpty()
            val latestQuery = when (field) {
                AddressField.PICKUP -> _state.value.pickupText
                AddressField.DROPOFF -> _state.value.dropoffText
            }
            if (latestQuery == query) {
                publishSuggestions(field, results, searching = false, noMatches = results.isEmpty())
            }
        }
        when (field) {
            AddressField.PICKUP -> pickupSearchJob = job
            AddressField.DROPOFF -> dropoffSearchJob = job
        }
    }

    private fun publishSearching(field: AddressField, searching: Boolean) {
        _state.update {
            when (field) {
                AddressField.PICKUP -> it.copy(isSearchingPickup = searching)
                AddressField.DROPOFF -> it.copy(isSearchingDropoff = searching)
            }
        }
    }

    private fun publishSuggestions(
        field: AddressField,
        suggestions: List<PlaceSuggestion>,
        searching: Boolean,
        noMatches: Boolean,
    ) {
        _state.update {
            when (field) {
                AddressField.PICKUP -> it.copy(
                    pickupSuggestions = suggestions,
                    isSearchingPickup = searching,
                    pickupNoMatches = noMatches,
                )
                AddressField.DROPOFF -> it.copy(
                    dropoffSuggestions = suggestions,
                    isSearchingDropoff = searching,
                    dropoffNoMatches = noMatches,
                )
            }
        }
    }

    private enum class AddressField { PICKUP, DROPOFF }

    fun onSwapLocations() {
        pickupSearchJob?.cancel()
        dropoffSearchJob?.cancel()
        _state.update { current ->
            current.copy(
                pickupText = current.dropoffText,
                dropoffText = current.pickupText,
                pickupPlace = current.dropoffPlace,
                dropoffPlace = current.pickupPlace,
                pickupError = null,
                dropoffError = null,
                pickupSuggestions = emptyList(),
                dropoffSuggestions = emptyList(),
                isSearchingPickup = false,
                isSearchingDropoff = false,
                pickupNoMatches = false,
                dropoffNoMatches = false,
            )
        }
        clearResults()
    }

    fun clearTrip() {
        compareJob?.cancel()
        locationJob?.cancel()
        pickupSearchJob?.cancel()
        dropoffSearchJob?.cancel()
        comparisonGeneration++
        _state.update {
            CompareUiState(
                installedProviders = it.installedProviders,
                nowEpochSeconds = clock(),
            )
        }
        lastTrip = null
    }

    /** Fills the pickup field from a one-shot approximate location. */
    fun useCurrentLocation() {
        if (_state.value.isLocating) return
        val hadComparison = _state.value.hasCompared
        locationJob = viewModelScope.launch(dispatcher) {
            _state.update { it.copy(isLocating = true) }
            when (val outcome = locationSource.currentLocation()) {
                is LocationOutcome.Success -> {
                    pickupSearchJob?.cancel()
                    _state.update {
                        it.copy(
                            isLocating = false,
                            pickupText = CURRENT_LOCATION_LABEL,
                            pickupPlace = Place(CURRENT_LOCATION_LABEL, outcome.point),
                            pickupSuggestions = emptyList(),
                            isSearchingPickup = false,
                            pickupNoMatches = false,
                            pickupError = null,
                        )
                    }
                    if (hadComparison) clearResults()
                }
                LocationOutcome.PermissionMissing -> _state.update {
                    it.copy(
                        isLocating = false,
                        message = UiMessage("Location permission was not granted. Type your pickup instead."),
                    )
                }
                is LocationOutcome.Unavailable -> _state.update {
                    it.copy(isLocating = false, message = UiMessage(outcome.reason))
                }
            }
        }
    }

    fun onLocationPermissionDenied() {
        _state.update {
            it.copy(message = UiMessage("Location permission was not granted. You can still type your pickup."))
        }
    }

    fun compare() {
        val current = _state.value
        val validation = TripValidator.validate(current.pickupText, current.dropoffText)
        if (!validation.isValid) {
            _state.update { it.copy(pickupError = validation.pickupError, dropoffError = validation.dropoffError) }
            return
        }

        val trip = TripRequest(
            pickup = current.pickupPlace ?: Place(current.pickupText.trim()),
            dropoff = current.dropoffPlace ?: Place(current.dropoffText.trim()),
        )
        lastTrip = trip
        compareJob?.cancel()
        val generation = ++comparisonGeneration
        val now = clock()

        // Publish the loading state synchronously so a fast edit cannot race an old result in.
        _state.update {
            it.copy(
                isComparing = true,
                hasCompared = true,
                pickupError = null,
                dropoffError = null,
                selectedProvider = null,
                results = providers.associate { provider -> provider.info.id to ProviderUiState.Loading },
                comparison = FareComparison.Comparison(),
                nowEpochSeconds = now,
            )
        }

        compareJob = viewModelScope.launch(dispatcher) {
            try {
                coroutineScope {
                    providers.map { provider ->
                        async {
                            val result = fetchSafely(provider, trip)
                            if (generation == comparisonGeneration) applyResult(provider.info.id, result)
                        }
                    }.awaitAll()
                }
            } finally {
                if (generation == comparisonGeneration) {
                    _state.update { it.copy(isComparing = false) }
                }
            }
        }
    }

    fun retryProvider(id: ProviderId) {
        val trip = lastTrip ?: return
        val provider = providers.firstOrNull { it.info.id == id } ?: return
        _state.update { it.copy(results = it.results + (id to ProviderUiState.Loading)) }
        val generation = comparisonGeneration
        viewModelScope.launch(dispatcher) {
            val result = fetchSafely(provider, trip)
            if (generation == comparisonGeneration) applyResult(id, result)
        }
    }

    /** Re-evaluates quote freshness; called by the UI while results are on screen. */
    fun refreshNow() {
        val now = clock()
        _state.update { current ->
            if (!current.hasCompared) {
                current.copy(nowEpochSeconds = now)
            } else {
                current.copy(
                    nowEpochSeconds = now,
                    comparison = FareComparison.compare(
                        current.results.mapValues { (_, state) -> state.toProviderResult() },
                        now,
                    ),
                )
            }
        }
    }

    fun selectProvider(id: ProviderId) {
        if (id !in apps) return
        _state.update { it.copy(selectedProvider = id) }
    }

    fun dismissHandoff() {
        _state.update { it.copy(selectedProvider = null) }
    }

    fun confirmHandoff() {
        val id = _state.value.selectedProvider ?: return
        val app = apps[id] ?: return
        val installed = _state.value.installedProviders[id] ?: handoff.isInstalled(app)
        val target = HandoffPlanner.choose(app, installed)
        _state.update { it.copy(selectedProvider = null) }

        when (target) {
            is HandoffTarget.Store -> {
                val outcome = handoff.openStore(app)
                _state.update {
                    it.copy(
                        installedProviders = it.installedProviders + (id to false),
                        handoffFailure = if (outcome is HandoffOutcome.Failed) {
                            HandoffFailure(id, outcome.message)
                        } else {
                            null
                        },
                        message = if (outcome is HandoffOutcome.Failed) null else {
                            UiMessage("${app.displayName} isn't installed. Opening its Play Store page.")
                        },
                    )
                }
            }
            is HandoffTarget.App -> {
                when (val outcome = handoff.openApp(app)) {
                    is HandoffOutcome.OpenedApp -> _state.update {
                        it.copy(message = UiMessage("Opening ${app.displayName}…"))
                    }
                    is HandoffOutcome.Failed -> _state.update {
                        it.copy(handoffFailure = HandoffFailure(id, outcome.message))
                    }
                    is HandoffOutcome.OpenedStore -> _state.update {
                        it.copy(
                            installedProviders = it.installedProviders + (id to false),
                            message = UiMessage("${app.displayName} isn't installed. Opening its Play Store page."),
                        )
                    }
                }
            }
        }
    }

    fun openStore(id: ProviderId) {
        val app = apps[id] ?: return
        val outcome = handoff.openStore(app)
        if (outcome is HandoffOutcome.Failed) {
            _state.update { it.copy(handoffFailure = HandoffFailure(id, outcome.message)) }
        }
    }

    fun dismissHandoffFailure() {
        _state.update { it.copy(handoffFailure = null) }
    }

    fun refreshInstalledApps() {
        val installed = apps.mapValues { (_, app) -> handoff.isInstalled(app) }
        _state.update { it.copy(installedProviders = installed) }
    }

    fun showAbout() {
        _state.update { it.copy(showAbout = true) }
    }

    fun dismissAbout() {
        _state.update { it.copy(showAbout = false) }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private suspend fun fetchSafely(provider: RideProvider, trip: TripRequest): ProviderResult = try {
        provider.fetchQuotes(trip)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (t: Throwable) {
        ProviderResult.Failed(
            "Unexpected problem while checking ${provider.info.displayName}. Try again.",
            retryable = true,
        )
    }

    private fun applyResult(id: ProviderId, result: ProviderResult) {
        val uiState = result.toUiState()
        _state.update { current ->
            val results = current.results + (id to uiState)
            current.copy(
                results = results,
                comparison = FareComparison.compare(
                    results.mapValues { (_, state) -> state.toProviderResult() },
                    clock(),
                ),
                nowEpochSeconds = clock(),
            )
        }
    }

    private fun clearResults() {
        compareJob?.cancel()
        comparisonGeneration++
        _state.update {
            it.copy(
                hasCompared = false,
                isComparing = false,
                results = emptyMap(),
                comparison = FareComparison.Comparison(),
                selectedProvider = null,
            )
        }
        lastTrip = null
    }

    companion object {
        const val CURRENT_LOCATION_LABEL = "Current location"

        private const val SEARCH_DEBOUNCE_MS = 350L
        private const val SEARCH_TIMEOUT_MS = 6_000L
        private const val MAX_SUGGESTIONS = 5
        private const val MIN_SEARCH_LENGTH = 2

        fun factory(
            providers: List<RideProvider>,
            handoff: HandoffGateway,
            locationSource: LocationSource,
            geocoder: AddressGeocoder,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CompareViewModel(
                    providers = providers,
                    handoff = handoff,
                    locationSource = locationSource,
                    geocoder = geocoder,
                )
            }
        }
    }
}

internal fun ProviderResult.toUiState(): ProviderUiState = when (this) {
    is ProviderResult.Quoted -> ProviderUiState.Quoted(quotes, resolutionNote)
    is ProviderResult.NoQuote -> ProviderUiState.NoQuote(reason)
    is ProviderResult.Unavailable -> ProviderUiState.Unavailable(reason, partnerApiRequired)
    is ProviderResult.Failed -> ProviderUiState.Error(reason, retryable)
}

internal fun ProviderUiState.toProviderResult(): ProviderResult = when (this) {
    ProviderUiState.Idle, ProviderUiState.Loading -> ProviderResult.NoQuote("Not checked yet")
    is ProviderUiState.Quoted -> ProviderResult.Quoted(quotes, resolutionNote)
    is ProviderUiState.NoQuote -> ProviderResult.NoQuote(reason)
    is ProviderUiState.Unavailable -> ProviderResult.Unavailable(reason, partnerApiRequired)
    is ProviderUiState.Error -> ProviderResult.Failed(reason, retryable)
}
