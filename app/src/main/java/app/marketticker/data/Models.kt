package app.marketticker.data

/** Инструмент из настроек: тикер Yahoo и имя, которое показывается на экране. */
data class Instrument(
    val symbol: String,
    val name: String,
)

/** Последняя котировка инструмента. */
data class Quote(
    val symbol: String,
    val name: String,
    val price: Double,
    val previousClose: Double?,
    val currency: String,
    /** Сколько знаков после запятой показывать (priceHint от Yahoo). */
    val decimals: Int,
    /** Время последней цены, секунды Unix. */
    val marketTime: Long,
    val isMarketOpen: Boolean,
) {
    val change: Double?
        get() = previousClose?.let { price - it }

    val changePercent: Double?
        get() = previousClose?.takeIf { it != 0.0 }?.let { (price - it) / it * 100.0 }
}

/** Результат поиска инструмента. */
data class SearchResult(
    val symbol: String,
    val name: String,
    val exchange: String,
    val type: String,
)

/** Состояние котировок после очередного обновления. */
data class QuotesSnapshot(
    val quotes: Map<String, Quote>,
    /** Время последнего успешного обновления, мс Unix (0 — ещё ни разу). */
    val updatedAt: Long,
    /** Тикеры, которые не удалось загрузить в последний раз. */
    val failedSymbols: Set<String>,
    /** Общая ошибка, если не загрузилось ничего. */
    val error: String?,
)

enum class CarLayout { LIST, GRID }

data class AppSettings(
    val instruments: List<Instrument>,
    val refreshSeconds: Int,
    val carLayout: CarLayout,
)
