package app.marketticker.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException

/** Ошибка, которую вернул сам Yahoo (например, неизвестный тикер). Повторять запрос смысла нет. */
class YahooException(message: String) : Exception(message)

/**
 * Клиент неофициального API Yahoo Finance.
 *
 * Котировки берутся из /v8/finance/chart — этот эндпоинт работает без ключа и cookie
 * и покрывает акции, индексы, валюты, фьючерсы и криптовалюты.
 */
class YahooFinanceClient {

    suspend fun fetchQuote(symbol: String): Quote = withContext(Dispatchers.IO) {
        val path = "/v8/finance/chart/" + encode(symbol) +
            "?range=1d&interval=1d&includePrePost=false"
        parseChart(symbol, getJson(path))
    }

    /** Загружает несколько котировок параллельно. Ошибка по одному тикеру не мешает остальным. */
    suspend fun fetchQuotes(symbols: List<String>): Map<String, Result<Quote>> = coroutineScope {
        val limiter = Semaphore(MAX_PARALLEL_REQUESTS)
        symbols.distinct()
            .map { symbol ->
                async { symbol to safeCall { limiter.withPermit { fetchQuote(symbol) } } }
            }
            .awaitAll()
            .toMap()
    }

    suspend fun search(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        val path = "/v1/finance/search?q=" + encode(query) +
            "&quotesCount=10&newsCount=0&listsCount=0"
        parseSearch(getJson(path))
    }

    private fun getJson(pathAndQuery: String): String {
        var lastError: IOException? = null
        for (host in HOSTS) {
            try {
                return httpGet(host + pathAndQuery)
            } catch (e: IOException) {
                // Сеть, 429 или 5xx — пробуем второй сервер Yahoo.
                lastError = e
            }
        }
        throw lastError ?: IOException("Нет ответа от сервера")
    }

    private fun httpGet(url: String): String {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.requestMethod = "GET"
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "application/json")
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return when {
                code in 200..299 -> body
                code == 429 || code >= 500 -> throw IOException("HTTP $code")
                else -> throw YahooException(extractError(body) ?: "HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private val HOSTS = listOf(
            "https://query1.finance.yahoo.com",
            "https://query2.finance.yahoo.com",
        )
        private const val TIMEOUT_MS = 10_000
        private const val MAX_PARALLEL_REQUESTS = 4
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Mobile Safari/537.36"

        private fun encode(value: String): String = URLEncoder.encode(value.trim(), "UTF-8")

        /** Человекочитаемое описание ошибки для интерфейса. */
        fun describe(error: Throwable): String = when (error) {
            is UnknownHostException -> "Нет подключения к интернету"
            is SocketTimeoutException -> "Сервер не отвечает"
            is YahooException -> error.message ?: "Ошибка Yahoo"
            is IOException -> "Ошибка сети: ${error.message ?: error.javaClass.simpleName}"
            is JSONException -> "Неожиданный ответ сервера"
            else -> error.message ?: error.javaClass.simpleName
        }

        internal fun parseChart(requestedSymbol: String, body: String): Quote {
            val chart = JSONObject(body).getJSONObject("chart")
            chart.optJSONObject("error")?.let { error ->
                throw YahooException(error.str("description").ifBlank { "Ошибка Yahoo" })
            }
            val result = chart.optJSONArray("result")?.optJSONObject(0)
                ?: throw YahooException("Нет данных по $requestedSymbol")
            val meta = result.getJSONObject("meta")

            val price = meta.optDouble("regularMarketPrice")
            if (price.isNaN()) throw YahooException("Нет цены по $requestedSymbol")

            // previousClose — закрытие прошлой сессии; chartPreviousClose — запасной вариант.
            val previousClose = listOf("previousClose", "chartPreviousClose")
                .map { meta.optDouble(it) }
                .firstOrNull { !it.isNaN() && it > 0.0 }

            val regular = meta.optJSONObject("currentTradingPeriod")?.optJSONObject("regular")
            val nowSeconds = System.currentTimeMillis() / 1000
            val isOpen = regular != null &&
                nowSeconds >= regular.optLong("start") &&
                nowSeconds < regular.optLong("end")

            val name = meta.str("shortName")
                .ifBlank { meta.str("longName") }
                .ifBlank { requestedSymbol }

            return Quote(
                symbol = requestedSymbol,
                name = name,
                price = price,
                previousClose = previousClose,
                currency = meta.str("currency"),
                decimals = meta.optInt("priceHint", 2).coerceIn(0, 6),
                marketTime = meta.optLong("regularMarketTime"),
                isMarketOpen = isOpen,
            )
        }

        internal fun parseSearch(body: String): List<SearchResult> {
            val quotes = JSONObject(body).optJSONArray("quotes") ?: return emptyList()
            return (0 until quotes.length()).mapNotNull { index ->
                val item = quotes.optJSONObject(index) ?: return@mapNotNull null
                val symbol = item.str("symbol")
                if (symbol.isBlank()) return@mapNotNull null
                SearchResult(
                    symbol = symbol,
                    name = item.str("shortname").ifBlank { item.str("longname") }.ifBlank { symbol },
                    exchange = item.str("exchDisp").ifBlank { item.str("exchange") },
                    type = item.str("typeDisp").ifBlank { item.str("quoteType") },
                )
            }.distinctBy { it.symbol }
        }

        private fun extractError(body: String): String? = try {
            val root = JSONObject(body)
            val error = root.optJSONObject("chart")?.optJSONObject("error")
                ?: root.optJSONObject("finance")?.optJSONObject("error")
            error?.str("description")?.ifBlank { null }
        } catch (e: JSONException) {
            null
        }

        /** optString возвращает "null" для JSON null — этот вариант возвращает пустую строку. */
        private fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key)

        private suspend fun <T> safeCall(block: suspend () -> T): Result<T> = try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
