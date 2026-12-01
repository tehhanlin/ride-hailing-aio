package sg.tehhanlin.ridecompare.ui.compare

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sg.tehhanlin.ridecompare.R
import sg.tehhanlin.ridecompare.domain.FareComparison
import sg.tehhanlin.ridecompare.domain.FareQuote
import sg.tehhanlin.ridecompare.domain.ProviderCapability
import sg.tehhanlin.ridecompare.domain.ProviderId
import sg.tehhanlin.ridecompare.domain.ProviderInfo

@Composable
fun ProviderCard(
    info: ProviderInfo,
    state: ProviderUiState,
    installed: Boolean,
    comparison: FareComparison.Comparison,
    nowEpochSeconds: Long,
    onSelect: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProviderAvatar(info)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = info.displayName,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = capabilityLabel(info.capability),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(
                        if (installed) R.string.provider_installed else R.string.provider_not_installed,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            when (state) {
                ProviderUiState.Idle -> {
                    Text(
                        text = stringResource(R.string.status_idle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                ProviderUiState.Loading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.status_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                is ProviderUiState.Quoted -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.quotes.forEach { quote ->
                            QuoteRow(
                                quote = quote,
                                isLowest = comparison.isLowest(quote),
                                nowEpochSeconds = nowEpochSeconds,
                            )
                        }
                        state.resolutionNote?.let { note ->
                            Text(
                                text = stringResource(R.string.resolved_address_note, note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                is ProviderUiState.NoQuote -> StatusBlock(
                    title = stringResource(R.string.status_no_quote),
                    detail = state.reason,
                )

                is ProviderUiState.Unavailable -> StatusBlock(
                    title = stringResource(R.string.status_unavailable),
                    detail = state.reason,
                )

                is ProviderUiState.Error -> StatusBlock(
                    title = stringResource(R.string.status_error),
                    detail = state.reason,
                    isError = true,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state is ProviderUiState.Error && state.retryable) {
                    TextButton(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.retry))
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = onSelect,
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_open_in_new),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (installed) R.string.open_provider else R.string.get_provider,
                            info.displayName,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuoteRow(
    quote: FareQuote,
    isLowest: Boolean,
    nowEpochSeconds: Long,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = quote.serviceName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isLowest) {
                    Spacer(Modifier.width(8.dp))
                    LowestBadge()
                }
            }
            QuoteValidity(quote = quote, nowEpochSeconds = nowEpochSeconds)
            if (quote.includesAllFees == null) {
                Text(
                    text = stringResource(R.string.quote_fees_unknown),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = quote.priceLabel(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuoteValidity(quote: FareQuote, nowEpochSeconds: Long) {
    val expiresAt = quote.expiresAtEpochSeconds ?: return
    if (quote.isExpired(nowEpochSeconds)) {
        Text(
            text = stringResource(R.string.quote_expired),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
    } else {
        val minutes = ((expiresAt - nowEpochSeconds + 59) / 60).coerceAtLeast(1)
        Text(
            text = stringResource(R.string.quote_expires_in, minutes.toString()),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LowestBadge() {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Text(
            text = stringResource(R.string.lowest_badge),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun StatusBlock(
    title: String,
    detail: String,
    footnote: String? = null,
    isError: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (footnote != null && footnote != detail) {
            Text(
                text = footnote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProviderAvatar(info: ProviderInfo) {
    val palette = providerPalette(info.id)
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(palette.background)
            .clearAndSetSemantics { }, // Decorative; the provider name is announced next to it.
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initials(info.displayName),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = palette.content,
        )
    }
}

@Composable
private fun capabilityLabel(capability: ProviderCapability): String = stringResource(
    when (capability) {
        ProviderCapability.LIVE_FARE_API -> R.string.capability_live
        ProviderCapability.PARTNER_API_ONLY -> R.string.capability_partner
        ProviderCapability.NO_PUBLIC_FARE_API -> R.string.capability_none
    },
)

private fun initials(name: String): String = name.take(2)

private data class ProviderPalette(val background: Color, val content: Color)

private fun providerPalette(id: ProviderId): ProviderPalette = when (id) {
    ProviderId.GRAB -> ProviderPalette(Color(0xFF00B14F), Color.White)
    ProviderId.GOJEK -> ProviderPalette(Color(0xFF00AA13), Color.White)
    ProviderId.TADA -> ProviderPalette(Color(0xFFFFC400), Color(0xFF1A1A1A))
    ProviderId.CDG_ZIG -> ProviderPalette(Color(0xFF0047AB), Color.White)
}
