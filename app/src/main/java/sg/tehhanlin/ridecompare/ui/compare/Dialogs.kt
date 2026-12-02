package sg.tehhanlin.ridecompare.ui.compare

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sg.tehhanlin.ridecompare.R
import sg.tehhanlin.ridecompare.domain.ProviderInfo

@Composable
fun LocationRationaleDialog(
    onAllow: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                painter = painterResource(R.drawable.ic_my_location),
                contentDescription = null,
            )
        },
        title = { Text(stringResource(R.string.location_rationale_title)) },
        text = { Text(stringResource(R.string.location_rationale_body)) },
        confirmButton = {
            TextButton(onClick = onAllow) {
                Text(stringResource(R.string.location_rationale_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.location_rationale_cancel))
            }
        },
    )
}

@Composable
fun HandoffDialog(
    state: CompareUiState,
    info: ProviderInfo,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val installed = state.installedProviders[info.id] ?: false
    val providerState = state.stateFor(info.id)
    val quoted = providerState as? ProviderUiState.Quoted
    val quotes = quoted?.quotes.orEmpty().filterNot { it.isExpired(state.nowEpochSeconds) }
    val bestQuote = quotes.minByOrNull { it.minFare }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.handoff_title, info.displayName)) },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.handoff_trip_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TripDetailRow(
                    label = stringResource(R.string.handoff_pickup),
                    value = state.pickupText,
                )
                TripDetailRow(
                    label = stringResource(R.string.handoff_dropoff),
                    value = state.dropoffText,
                )
                if (bestQuote != null) {
                    TripDetailRow(
                        label = stringResource(R.string.handoff_estimate),
                        value = "${bestQuote.serviceName} · ${bestQuote.priceLabel()}",
                    )
                } else {
                    Text(
                        text = stringResource(R.string.handoff_no_estimate, info.displayName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                quoted?.resolutionNote?.let { note ->
                    Text(
                        text = stringResource(R.string.resolved_address_note, note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                Text(
                    text = if (installed) {
                        stringResource(R.string.handoff_body, info.displayName)
                    } else {
                        stringResource(R.string.handoff_not_installed_body, info.displayName)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.handoff_booked_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Icon(
                    painter = painterResource(R.drawable.ic_open_in_new),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(
                        if (installed) R.string.handoff_continue else R.string.handoff_get_app,
                        info.displayName,
                    ),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.handoff_cancel))
            }
        },
    )
}

@Composable
private fun TripDetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value.ifBlank { "—" },
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun HandoffFailureDialog(
    providerName: String,
    message: String,
    onOpenStore: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.handoff_failure_title, providerName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(message)
                Text(
                    text = stringResource(R.string.handoff_failure_body, providerName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenStore) {
                Text(stringResource(R.string.handoff_open_store))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.handoff_cancel))
            }
        },
    )
}

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.about_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AboutSection(
                    title = stringResource(R.string.about_live_title),
                    body = stringResource(R.string.about_live_body),
                )
                AboutSection(
                    title = stringResource(R.string.about_handoff_title),
                    body = stringResource(R.string.about_handoff_body),
                )
                AboutSection(
                    title = stringResource(R.string.about_privacy_title),
                    body = stringResource(R.string.about_privacy_body),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.about_close))
            }
        },
    )
}

@Composable
private fun AboutSection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
