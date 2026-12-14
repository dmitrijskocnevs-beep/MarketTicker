package app.marketticker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.marketticker.data.CarLayout
import app.marketticker.data.Instrument
import app.marketticker.data.SettingsRepository
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val search by viewModel.searchState.collectAsStateWithLifecycle()
    var renameTarget by remember { mutableStateOf<Instrument?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Настройки") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        val current = settings
        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = padding,
        ) {
            // ---- Поиск и добавление ----
            item { SectionTitle("Добавить инструмент") }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = viewModel::onQueryChange,
                    label = { Text("Название или тикер (Apple, DAX, ^GSPC…)") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onQueryChange("") }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Очистить")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.addBySymbol(query) }),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
            if (query.isNotBlank()) {
                item {
                    TextButton(
                        onClick = { viewModel.addBySymbol(query) },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) {
                        Text("Добавить тикер «${query.trim().uppercase(Locale.ROOT)}» как есть")
                    }
                }
            }
            when (val state = search) {
                SearchState.Idle -> Unit
                SearchState.Loading -> item {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(16.dp, 4.dp))
                }
                is SearchState.Error -> item {
                    Text(
                        "Поиск недоступен: ${state.message}. Можно ввести тикер вручную.",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp, 4.dp),
                    )
                }
                is SearchState.Results -> {
                    if (state.items.isEmpty()) {
                        item {
                            Text("Ничего не найдено", modifier = Modifier.padding(16.dp, 4.dp))
                        }
                    }
                    items(state.items, key = { "search_" + it.symbol }) { result ->
                        ListItem(
                            headlineContent = { Text(result.name) },
                            supportingContent = {
                                Text(
                                    listOf(result.symbol, result.exchange, result.type)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" · "),
                                )
                            },
                            trailingContent = { Icon(Icons.Filled.Add, contentDescription = "Добавить") },
                            modifier = Modifier.clickable {
                                viewModel.add(Instrument(result.symbol, result.name))
                                viewModel.onQueryChange("")
                            },
                        )
                    }
                }
            }

            if (current == null) return@LazyColumn

            // ---- Быстрое добавление ----
            item { SectionTitle("Популярные") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(SettingsRepository.PRESETS, key = { it.symbol }) { preset ->
                        val present = current.instruments.any { it.symbol == preset.symbol }
                        FilterChip(
                            selected = present,
                            onClick = {
                                if (present) viewModel.remove(preset.symbol) else viewModel.add(preset)
                            },
                            label = { Text(preset.name) },
                        )
                    }
                }
            }

            // ---- Мой список ----
            item { SectionTitle("Мои инструменты (${current.instruments.size})") }
            item {
                Text(
                    "На экране машины помещаются первые ~6. Порядок меняется стрелками, " +
                        "нажатие на название — переименовать.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            itemsIndexed(current.instruments, key = { _, item -> "mine_" + item.symbol }) { index, instrument ->
                ListItem(
                    headlineContent = { Text(instrument.name) },
                    supportingContent = { Text("${index + 1}. ${instrument.symbol}") },
                    trailingContent = {
                        Row {
                            IconButton(
                                onClick = { viewModel.move(instrument.symbol, -1) },
                                enabled = index > 0,
                            ) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Выше") }
                            IconButton(
                                onClick = { viewModel.move(instrument.symbol, +1) },
                                enabled = index < current.instruments.lastIndex,
                            ) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Ниже") }
                            IconButton(onClick = { viewModel.remove(instrument.symbol) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Удалить")
                            }
                        }
                    },
                    modifier = Modifier.clickable { renameTarget = instrument },
                )
                HorizontalDivider()
            }
            item {
                TextButton(
                    onClick = viewModel::resetInstruments,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text("Вернуть список по умолчанию") }
            }

            // ---- Обновление ----
            item { SectionTitle("Частота обновления") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(SettingsRepository.REFRESH_OPTIONS) { seconds ->
                        FilterChip(
                            selected = current.refreshSeconds == seconds,
                            onClick = { viewModel.setRefreshSeconds(seconds) },
                            label = { Text(intervalLabel(seconds)) },
                        )
                    }
                }
            }

            // ---- Android Auto ----
            item { SectionTitle("Вид на экране машины") }
            item {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = current.carLayout == CarLayout.LIST,
                        onClick = { viewModel.setCarLayout(CarLayout.LIST) },
                        label = { Text("Список") },
                    )
                    FilterChip(
                        selected = current.carLayout == CarLayout.GRID,
                        onClick = { viewModel.setCarLayout(CarLayout.GRID) },
                        label = { Text("Плитка") },
                    )
                }
            }

            item { SectionTitle("О данных") }
            item {
                Text(
                    "Источник — Yahoo Finance (неофициальный API, без ключа). " +
                        "Котировки части бирж приходят с задержкой 15–20 минут.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                )
            }
        }
    }

    renameTarget?.let { target ->
        RenameDialog(
            instrument = target,
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                viewModel.rename(target.symbol, name)
                renameTarget = null
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun RenameDialog(
    instrument: Instrument,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(instrument.symbol) { mutableStateOf(instrument.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Название для ${instrument.symbol}") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                supportingText = { Text("Короткое имя лучше читается в машине") },
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
