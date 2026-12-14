package app.marketticker.data

import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Периодически загружает котировки, пока поток собирают.
 * Используется и экраном телефона, и экраном Android Auto: как только экран
 * скрывается, сбор прекращается и запросы останавливаются.
 */
class QuotesPoller(private val client: YahooFinanceClient) {

    /**
     * @param refreshRequests сигнал «обновить сейчас» (кнопка обновления).
     * @param initial последнее известное состояние — чтобы не терять цены при смене настроек.
     */
    fun poll(
        symbols: List<String>,
        intervalSeconds: Int,
        refreshRequests: ReceiveChannel<Unit>,
        initial: QuotesSnapshot? = null,
    ): Flow<QuotesSnapshot> = flow {
        var quotes: Map<String, Quote> = initial?.quotes?.filterKeys { it in symbols }.orEmpty()
        var updatedAt = initial?.updatedAt ?: 0L

        while (currentCoroutineContext().isActive) {
            if (symbols.isEmpty()) {
                emit(QuotesSnapshot(emptyMap(), updatedAt, emptySet(), null))
            } else {
                val results = client.fetchQuotes(symbols)
                val loaded = results.mapNotNull { (symbol, result) ->
                    result.getOrNull()?.let { symbol to it }
                }.toMap()
                val failed = results.filterValues { it.isFailure }.keys

                quotes = quotes + loaded
                if (loaded.isNotEmpty()) updatedAt = System.currentTimeMillis()

                val error = if (loaded.isEmpty()) {
                    results.values.firstNotNullOfOrNull { it.exceptionOrNull() }
                        ?.let(YahooFinanceClient::describe)
                } else {
                    null
                }
                emit(QuotesSnapshot(quotes, updatedAt, failed, error))
            }

            // Ждём интервал или нажатие «Обновить» — что наступит раньше.
            withTimeoutOrNull(intervalSeconds * 1000L) { refreshRequests.receive() }
        }
    }
}
