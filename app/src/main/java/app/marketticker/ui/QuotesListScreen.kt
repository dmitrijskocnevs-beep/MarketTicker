package app.marketticker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.marketticker.data.Instrument
import app.marketticker.data.Quote
import app.marketticker.data.QuoteFormat
import app.marketticker.data.QuotesSnapshot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotesListScreen(
    viewModel: MainViewModel,
    snackbarHostState: SnackbarHostState,
    onOpenSettings: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snapshot by viewModel.quotes.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Котировки") },
                actions = {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Обновить")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Настройки")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        val instruments = settings?.instruments
        when {
            instruments == null -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }

            instruments.isEmpty() -> Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Список инструментов пуст", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(16.dp))
                Button(onClick = onOpenSettings) { Text("Добавить в настройках") }
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = padding,
            ) {
                item { StatusLine(snapshot, settings?.refreshSeconds ?: 0) }
                items(instruments, key = { it.symbol }) { instrument ->
                    QuoteRow(
                        instrument = instrument,
                        quote = snapshot?.quotes?.get(instrument.symbol),
                        failed = instrument.symbol in snapshot?.failedSymbols.orEmpty(),
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun StatusLine(snapshot: QuotesSnapshot?, refreshSeconds: Int) {
    val error = snapshot?.error
    if (error != null) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
            modifier = Modifier.fillMaxWidth().padding(16.dp, 8.dp),
        ) {
            Text(error, modifier = Modifier.padding(12.dp))
        }
    }
    val text = when {
        snapshot == null -> "Загрузка…"
        snapshot.updatedAt == 0L -> "Нет данных"
        else -> "Обновлено ${QuoteFormat.clock(snapshot.updatedAt)} · каждые ${intervalLabel(refreshSeconds)}"
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun QuoteRow(instrument: Instrument, quote: Quote?, failed: Boolean) {
    val details = buildList {
        add(instrument.symbol)
        if (quote != null) {
            val time = QuoteFormat.time(quote.marketTime)
            if (time.isNotEmpty()) add(time)
            if (!quote.isMarketOpen) add("рынок закрыт")
        }
    }.joinToString(" · ")

    ListItem(
        headlineContent = {
            Text(instrument.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                when {
                    quote != null -> {
                        val priceText = buildString {
                            append(QuoteFormat.price(quote))
                            if (quote.currency.isNotBlank()) append(' ').append(quote.currency)
                        }
                        Text(
                            priceText,
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        )
                        QuoteFormat.changeLine(quote)?.let { change ->
                            Text(
                                change,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                color = trendColor(QuoteFormat.trend(quote)),
                            )
                        }
                    }
                    failed -> Text("нет данных", color = MaterialTheme.colorScheme.error)
                    else -> CircularProgressIndicator(modifier = Modifier.padding(4.dp))
                }
            }
        },
    )
}

internal fun intervalLabel(seconds: Int): String =
    if (seconds < 60) "$seconds с" else "${seconds / 60} мин"
