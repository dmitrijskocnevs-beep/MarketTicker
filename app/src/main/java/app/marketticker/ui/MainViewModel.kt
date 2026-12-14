package app.marketticker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.marketticker.data.AppGraph
import app.marketticker.data.AppSettings
import app.marketticker.data.CarLayout
import app.marketticker.data.Instrument
import app.marketticker.data.QuotesSnapshot
import app.marketticker.data.SearchResult
import app.marketticker.data.YahooFinanceClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Results(val items: List<SearchResult>) : SearchState
    data class Error(val message: String) : SearchState
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppGraph.settings(application)
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)
    private var lastSnapshot: QuotesSnapshot? = null

    val settings: StateFlow<AppSettings?> = repository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Котировки обновляются, только пока экран открыт (WhileSubscribed). */
    val quotes: StateFlow<QuotesSnapshot?> = repository.settings
        .map { it.instruments.map(Instrument::symbol) to it.refreshSeconds }
        .distinctUntilChanged()
        .flatMapLatest { (symbols, interval) ->
            AppGraph.poller.poll(symbols, interval, refreshRequests, lastSnapshot)
        }
        .onEach { lastSnapshot = it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val searchQuery = MutableStateFlow("")
    val query: StateFlow<String> = searchQuery.asStateFlow()

    val searchState: StateFlow<SearchState> = searchQuery
        .debounce(400)
        .map { it.trim() }
        .distinctUntilChanged()
        .flatMapLatest { text ->
            if (text.length < 2) {
                flowOf<SearchState>(SearchState.Idle)
            } else {
                flow<SearchState> {
                    emit(SearchState.Loading)
                    emit(
                        try {
                            SearchState.Results(AppGraph.yahoo.search(text))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            SearchState.Error(YahooFinanceClient.describe(e))
                        },
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState.Idle)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    fun refresh() {
        refreshRequests.trySend(Unit)
    }

    fun onQueryChange(text: String) {
        searchQuery.value = text
    }

    fun add(instrument: Instrument) {
        viewModelScope.launch {
            val added = repository.addInstrument(instrument)
            _messages.tryEmit(
                if (added) "Добавлено: ${instrument.name}" else "${instrument.symbol} уже в списке",
            )
        }
    }

    /** Добавить тикер, введённый вручную: сначала проверяем, что Yahoo его знает. */
    fun addBySymbol(raw: String) {
        val symbol = raw.trim().uppercase(Locale.ROOT)
        if (symbol.isEmpty()) return
        viewModelScope.launch {
            try {
                val quote = AppGraph.yahoo.fetchQuote(symbol)
                add(Instrument(symbol, quote.name))
                searchQuery.value = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("Не удалось добавить $symbol: ${YahooFinanceClient.describe(e)}")
            }
        }
    }

    fun remove(symbol: String) {
        viewModelScope.launch { repository.removeInstrument(symbol) }
    }

    fun move(symbol: String, delta: Int) {
        viewModelScope.launch { repository.moveInstrument(symbol, delta) }
    }

    fun rename(symbol: String, name: String) {
        viewModelScope.launch { repository.renameInstrument(symbol, name) }
    }

    fun setRefreshSeconds(seconds: Int) {
        viewModelScope.launch { repository.setRefreshSeconds(seconds) }
    }

    fun setCarLayout(layout: CarLayout) {
        viewModelScope.launch { repository.setCarLayout(layout) }
    }

    fun resetInstruments() {
        viewModelScope.launch { repository.resetInstruments() }
    }
}
