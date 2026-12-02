package sg.tehhanlin.ridecompare.ui.compare

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

@Composable
fun CompareRoute(viewModel: CompareViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showLocationRationale by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) viewModel.useCurrentLocation() else viewModel.onLocationPermissionDenied()
    }

    // Coming back from a store listing should refresh which provider apps are installed.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshInstalledApps()
    }

    // Quotes expire, so re-evaluate freshness while results are on screen.
    LaunchedEffect(state.hasCompared) {
        if (!state.hasCompared) return@LaunchedEffect
        while (true) {
            delay(15_000)
            viewModel.refreshNow()
        }
    }

    val message = state.message
    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        snackbarHostState.showSnackbar(
            message = message.text,
            withDismissAction = true,
            duration = SnackbarDuration.Short,
        )
        viewModel.consumeMessage()
    }

    CompareScreen(
        state = state,
        providers = viewModel.providerInfos,
        snackbarHostState = snackbarHostState,
        onPickupChanged = viewModel::onPickupChanged,
        onDropoffChanged = viewModel::onDropoffChanged,
        onSwap = viewModel::onSwapLocations,
        onClear = viewModel::clearTrip,
        onUseCurrentLocation = {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                viewModel.useCurrentLocation()
            } else {
                showLocationRationale = true
            }
        },
        onCompare = viewModel::compare,
        onPickupSuggestionSelected = viewModel::selectPickupSuggestion,
        onDropoffSuggestionSelected = viewModel::selectDropoffSuggestion,
        onSelectProvider = viewModel::selectProvider,
        onRetry = viewModel::retryProvider,
        onShowAbout = viewModel::showAbout,
    )

    if (showLocationRationale) {
        LocationRationaleDialog(
            onAllow = {
                showLocationRationale = false
                permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            },
            onDismiss = { showLocationRationale = false },
        )
    }

    state.selectedProvider?.let { id ->
        val info = viewModel.providerInfos.firstOrNull { it.id == id } ?: return@let
        HandoffDialog(
            state = state,
            info = info,
            onConfirm = viewModel::confirmHandoff,
            onDismiss = viewModel::dismissHandoff,
        )
    }

    state.handoffFailure?.let { failure ->
        val providerName = viewModel.providerInfos
            .firstOrNull { it.id == failure.providerId }
            ?.displayName
            ?: "the app"
        HandoffFailureDialog(
            providerName = providerName,
            message = failure.message,
            onOpenStore = {
                viewModel.dismissHandoffFailure()
                viewModel.openStore(failure.providerId)
            },
            onDismiss = viewModel::dismissHandoffFailure,
        )
    }

    if (state.showAbout) {
        AboutDialog(onDismiss = viewModel::dismissAbout)
    }
}
