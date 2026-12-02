package sg.tehhanlin.ridecompare.ui.compare

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sg.tehhanlin.ridecompare.R
import sg.tehhanlin.ridecompare.data.geo.PlaceSuggestion
import sg.tehhanlin.ridecompare.domain.ProviderInfo
import sg.tehhanlin.ridecompare.domain.TripInputError

private val contentWidth = Modifier.widthIn(max = 720.dp).fillMaxWidth()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CompareScreen(
    state: CompareUiState,
    providers: List<ProviderInfo>,
    snackbarHostState: SnackbarHostState,
    onPickupChanged: (String) -> Unit,
    onDropoffChanged: (String) -> Unit,
    onSwap: () -> Unit,
    onClear: () -> Unit,
    onUseCurrentLocation: () -> Unit,
    onCompare: () -> Unit,
    onPickupSuggestionSelected: (PlaceSuggestion) -> Unit,
    onDropoffSuggestionSelected: (PlaceSuggestion) -> Unit,
    onSelectProvider: (sg.tehhanlin.ridecompare.domain.ProviderId) -> Unit,
    onRetry: (sg.tehhanlin.ridecompare.domain.ProviderId) -> Unit,
    onShowAbout: () -> Unit,
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val pickupScrollOffsetPx = with(density) { 24.dp.roundToPx() }
    val destinationScrollOffsetPx = with(density) { 190.dp.roundToPx() }
    LaunchedEffect(state.hasCompared) {
        if (state.hasCompared) listState.animateScrollToItem(RESULTS_ITEM_INDEX)
    }
    // Keep the focused field and its suggestions above the on-screen keyboard.
    LaunchedEffect(state.pickupSuggestions.isNotEmpty()) {
        if (state.pickupSuggestions.isNotEmpty()) {
            listState.animateScrollToItem(TRIP_ITEM_INDEX, scrollOffset = pickupScrollOffsetPx)
        }
    }
    LaunchedEffect(state.dropoffSuggestions.isNotEmpty()) {
        if (state.dropoffSuggestions.isNotEmpty()) {
            listState.animateScrollToItem(TRIP_ITEM_INDEX, scrollOffset = destinationScrollOffsetPx)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = stringResource(R.string.app_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onShowAbout) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = stringResource(R.string.info_button),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "hero") {
                HeroSection(providers = providers, modifier = contentWidth)
            }
            item(key = "trip") {
                TripCard(
                    state = state,
                    onPickupChanged = onPickupChanged,
                    onDropoffChanged = onDropoffChanged,
                    onSwap = onSwap,
                    onClear = onClear,
                    onUseCurrentLocation = onUseCurrentLocation,
                    onCompare = onCompare,
                    onPickupSuggestionSelected = onPickupSuggestionSelected,
                    onDropoffSuggestionSelected = onDropoffSuggestionSelected,
                    modifier = contentWidth,
                )
            }
            item(key = "results") {
                ResultsSection(
                    state = state,
                    providers = providers,
                    onSelectProvider = onSelectProvider,
                    onRetry = onRetry,
                    onCompare = onCompare,
                    modifier = contentWidth,
                )
            }
            item(key = "footer") {
                Text(
                    text = stringResource(R.string.disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = contentWidth.padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroSection(providers: List<ProviderInfo>, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.header_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.header_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            providers.forEach { provider ->
                ProviderPill(provider)
            }
        }
    }
}

@Composable
private fun ProviderPill(provider: ProviderInfo) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text = provider.displayName,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripCard(
    state: CompareUiState,
    onPickupChanged: (String) -> Unit,
    onDropoffChanged: (String) -> Unit,
    onSwap: () -> Unit,
    onClear: () -> Unit,
    onUseCurrentLocation: () -> Unit,
    onCompare: () -> Unit,
    onPickupSuggestionSelected: (PlaceSuggestion) -> Unit,
    onDropoffSuggestionSelected: (PlaceSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var pickupFocused by remember { mutableStateOf(false) }
    var dropoffFocused by remember { mutableStateOf(false) }

    val pickupError = state.pickupError
    val dropoffError = state.dropoffError
    val pickupSupportingText: @Composable (() -> Unit)? = when {
        pickupError != null -> { { Text(stringResource(pickupError.messageRes())) } }
        state.isSearchingPickup -> { { Text(stringResource(R.string.searching_addresses)) } }
        state.pickupNoMatches -> { { Text(stringResource(R.string.no_address_matches)) } }
        else -> null
    }
    val dropoffSupportingText: @Composable (() -> Unit)? = when {
        dropoffError != null -> { { Text(stringResource(dropoffError.messageRes())) } }
        state.isSearchingDropoff -> { { Text(stringResource(R.string.searching_addresses)) } }
        state.dropoffNoMatches -> { { Text(stringResource(R.string.no_address_matches)) } }
        else -> null
    }
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.trip_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                if (state.pickupText.isNotBlank() || state.dropoffText.isNotBlank()) {
                    TextButton(onClick = onClear) {
                        Text(stringResource(R.string.clear_trip))
                    }
                }
            }

            OutlinedTextField(
                value = state.pickupText,
                onValueChange = onPickupChanged,
                label = { Text(stringResource(R.string.pickup_label)) },
                placeholder = { Text(stringResource(R.string.pickup_placeholder)) },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Place, contentDescription = null)
                },
                trailingIcon = {
                    if (state.isLocating) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(22.dp)
                                .padding(2.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        IconButton(onClick = onUseCurrentLocation, enabled = !state.isLocating) {
                            Icon(
                                painter = painterResource(R.drawable.ic_my_location),
                                contentDescription = stringResource(R.string.use_current_location_description),
                            )
                        }
                    }
                },
                isError = state.pickupError != null,
                supportingText = pickupSupportingText,
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { pickupFocused = it.isFocused },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                ),
            )
            if (pickupFocused && state.pickupSuggestions.isNotEmpty()) {
                AddressSuggestionList(
                    suggestions = state.pickupSuggestions,
                    onSuggestionSelected = {
                        onPickupSuggestionSelected(it)
                        keyboard?.hide()
                        focusManager.clearFocus()
                    },
                )
            }

            OutlinedTextField(
                value = state.dropoffText,
                onValueChange = onDropoffChanged,
                label = { Text(stringResource(R.string.dropoff_label)) },
                placeholder = { Text(stringResource(R.string.dropoff_placeholder)) },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Place, contentDescription = null)
                },
                isError = state.dropoffError != null,
                supportingText = dropoffSupportingText,
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { dropoffFocused = it.isFocused },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        focusManager.clearFocus()
                        onCompare()
                    },
                ),
            )
            if (dropoffFocused && state.dropoffSuggestions.isNotEmpty()) {
                AddressSuggestionList(
                    suggestions = state.dropoffSuggestions,
                    onSuggestionSelected = {
                        onDropoffSuggestionSelected(it)
                        keyboard?.hide()
                        focusManager.clearFocus()
                    },
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.trip_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onSwap,
                    enabled = state.pickupText.isNotBlank() || state.dropoffText.isNotBlank(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_swap_vert),
                        contentDescription = stringResource(R.string.swap_locations),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.swap_short))
                }
            }

            Button(
                onClick = {
                    focusManager.clearFocus()
                    onCompare()
                },
                enabled = !state.isComparing,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                if (state.isComparing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.comparing_button))
                } else {
                    Text(stringResource(R.string.compare_button))
                }
            }

            if (state.isLocating) {
                Text(
                    text = stringResource(R.string.location_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ResultsSection(
    state: CompareUiState,
    providers: List<ProviderInfo>,
    onSelectProvider: (sg.tehhanlin.ridecompare.domain.ProviderId) -> Unit,
    onRetry: (sg.tehhanlin.ridecompare.domain.ProviderId) -> Unit,
    onCompare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.results_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            if (state.isComparing) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else if (state.hasCompared) {
                TextButton(onClick = onCompare) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.refresh_results))
                }
            }
        }
        if (state.isComparing) {
            Text(
                text = stringResource(R.string.checking_four_providers),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!state.hasCompared) {
            EmptyResultsCard()
        } else {
            if (!state.isComparing && state.comparison.hasQuotes) {
                ComparisonSummary(
                    comparison = state.comparison,
                    providers = providers,
                )
            }

            if (!state.isComparing && !state.comparison.hasQuotes) {
                NoLiveFaresCard()
            }

            providers.forEach { provider ->
                ProviderCard(
                    info = provider,
                    state = state.stateFor(provider.id),
                    installed = state.installedProviders[provider.id] ?: false,
                    comparison = state.comparison,
                    nowEpochSeconds = state.nowEpochSeconds,
                    onSelect = { onSelectProvider(provider.id) },
                    onRetry = { onRetry(provider.id) },
                )
            }

        }
    }
}

@Composable
private fun AddressSuggestionList(
    suggestions: List<PlaceSuggestion>,
    onSuggestionSelected: (PlaceSuggestion) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column {
            suggestions.forEachIndexed { index, suggestion ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSuggestionSelected(suggestion) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Place,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = suggestion.label,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (index != suggestions.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun EmptyResultsCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.results_empty),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.results_empty_detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NoLiveFaresCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.no_live_fares_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                text = stringResource(R.string.no_live_fares_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

@Composable
fun ComparisonSummary(
    comparison: sg.tehhanlin.ridecompare.domain.FareComparison.Comparison,
    providers: List<ProviderInfo>,
    modifier: Modifier = Modifier,
) {
    val lowest = comparison.quotes.firstOrNull() ?: return
    val providerName = providers.firstOrNull { it.id == lowest.provider }?.displayName
        ?: lowest.provider.name
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.comparison_summary_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = stringResource(R.string.comparison_summary_body, providerName, lowest.serviceName),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = lowest.priceLabel(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = stringResource(R.string.comparison_caveat),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (comparison.rideTypesDiffer) {
                Text(
                    text = stringResource(R.string.comparison_caveat_types),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            if (comparison.feesMayDiffer) {
                Text(
                    text = stringResource(R.string.comparison_caveat_fees),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Text(
                text = stringResource(R.string.comparison_caveat_fresh),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
internal fun TripInputError.messageRes(): Int = when (this) {
    TripInputError.PICKUP_BLANK -> R.string.validation_pickup_blank
    TripInputError.PICKUP_TOO_SHORT -> R.string.validation_pickup_short
    TripInputError.DROPOFF_BLANK -> R.string.validation_dropoff_blank
    TripInputError.DROPOFF_TOO_SHORT -> R.string.validation_dropoff_short
    TripInputError.SAME_LOCATION -> R.string.validation_same_location
}


private const val TRIP_ITEM_INDEX = 1
private const val RESULTS_ITEM_INDEX = 2
