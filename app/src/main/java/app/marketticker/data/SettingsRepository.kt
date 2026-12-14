package app.marketticker.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Настройки приложения. Общие для телефона и Android Auto. */
class SettingsRepository(context: Context) {

    private val store = context.applicationContext.settingsDataStore

    val settings: Flow<AppSettings> = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs -> prefs.toSettings() }
        .distinctUntilChanged()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs ->
            val updated = transform(prefs.toSettings())
            prefs[KEY_INSTRUMENTS] = InstrumentsCodec.encode(updated.instruments)
            prefs[KEY_REFRESH_SECONDS] = updated.refreshSeconds
            prefs[KEY_CAR_LAYOUT] = updated.carLayout.name
        }
    }

    /** Добавляет инструмент. Возвращает false, если такой тикер уже есть. */
    suspend fun addInstrument(instrument: Instrument): Boolean {
        var added = false
        update { current ->
            if (current.instruments.any { it.symbol.equals(instrument.symbol, ignoreCase = true) }) {
                current
            } else {
                added = true
                current.copy(instruments = current.instruments + instrument)
            }
        }
        return added
    }

    suspend fun removeInstrument(symbol: String) = update { current ->
        current.copy(instruments = current.instruments.filterNot { it.symbol == symbol })
    }

    suspend fun moveInstrument(symbol: String, delta: Int) = update { current ->
        val list = current.instruments.toMutableList()
        val from = list.indexOfFirst { it.symbol == symbol }
        val to = from + delta
        if (from < 0 || to !in list.indices) return@update current
        list.add(to, list.removeAt(from))
        current.copy(instruments = list)
    }

    suspend fun renameInstrument(symbol: String, name: String) = update { current ->
        current.copy(
            instruments = current.instruments.map {
                if (it.symbol == symbol) it.copy(name = name.trim().ifBlank { symbol }) else it
            },
        )
    }

    suspend fun setRefreshSeconds(seconds: Int) = update { it.copy(refreshSeconds = seconds) }

    suspend fun setCarLayout(layout: CarLayout) = update { it.copy(carLayout = layout) }

    suspend fun resetInstruments() = update { it.copy(instruments = DEFAULT_INSTRUMENTS) }

    private fun Preferences.toSettings(): AppSettings = AppSettings(
        instruments = this[KEY_INSTRUMENTS]?.let(InstrumentsCodec::decode) ?: DEFAULT_INSTRUMENTS,
        refreshSeconds = (this[KEY_REFRESH_SECONDS] ?: DEFAULT_REFRESH_SECONDS)
            .coerceIn(MIN_REFRESH_SECONDS, MAX_REFRESH_SECONDS),
        carLayout = this[KEY_CAR_LAYOUT]
            ?.let { name -> CarLayout.entries.firstOrNull { it.name == name } }
            ?: CarLayout.LIST,
    )

    companion object {
        private val KEY_INSTRUMENTS = stringPreferencesKey("instruments")
        private val KEY_REFRESH_SECONDS = intPreferencesKey("refresh_seconds")
        private val KEY_CAR_LAYOUT = stringPreferencesKey("car_layout")

        const val DEFAULT_REFRESH_SECONDS = 30
        const val MIN_REFRESH_SECONDS = 10
        const val MAX_REFRESH_SECONDS = 600
        val REFRESH_OPTIONS = listOf(10, 15, 30, 60, 120, 300)

        val DEFAULT_INSTRUMENTS = listOf(
            Instrument("^GSPC", "S&P 500"),
            Instrument("^IXIC", "Nasdaq"),
            Instrument("^GDAXI", "DAX"),
            Instrument("^STOXX50E", "Euro Stoxx 50"),
            Instrument("EURUSD=X", "EUR/USD"),
            Instrument("BTC-USD", "Bitcoin"),
        )

        /** Популярные инструменты для быстрого добавления в настройках. */
        val PRESETS = listOf(
            Instrument("^GSPC", "S&P 500"),
            Instrument("^IXIC", "Nasdaq"),
            Instrument("^DJI", "Dow Jones"),
            Instrument("^GDAXI", "DAX"),
            Instrument("^STOXX50E", "Euro Stoxx 50"),
            Instrument("^FTSE", "FTSE 100"),
            Instrument("^N225", "Nikkei 225"),
            Instrument("^VIX", "VIX"),
            Instrument("EURUSD=X", "EUR/USD"),
            Instrument("GC=F", "Золото"),
            Instrument("BZ=F", "Нефть Brent"),
            Instrument("BTC-USD", "Bitcoin"),
            Instrument("ETH-USD", "Ethereum"),
            Instrument("AAPL", "Apple"),
            Instrument("NVDA", "NVIDIA"),
        )
    }
}

/** Хранение списка инструментов в одной строке JSON: [{"s":"^GSPC","n":"S&P 500"}, …] */
internal object InstrumentsCodec {
    fun encode(list: List<Instrument>): String {
        val array = JSONArray()
        list.forEach { array.put(JSONObject().put("s", it.symbol).put("n", it.name)) }
        return array.toString()
    }

    fun decode(json: String): List<Instrument>? = try {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val symbol = item.optString("s").trim()
            if (symbol.isEmpty()) null else Instrument(symbol, item.optString("n").ifBlank { symbol })
        }
    } catch (e: JSONException) {
        null
    }
}
