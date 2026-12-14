package app.marketticker.data

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

enum class Trend { UP, DOWN, FLAT }

/** Форматирование цен и изменений с учётом языка телефона (5 123,45 / +0,24%). */
object QuoteFormat {

    private const val MINUS = "−"

    fun price(quote: Quote): String = number(quote.price, decimalsFor(quote))

    fun change(quote: Quote): String? = quote.change?.let { signed(it, decimalsFor(quote)) }

    fun percent(quote: Quote): String? = quote.changePercent?.let { signed(it, 2) + "%" }

    /** «+12,30 (+0,24%)» или только процент, если абсолютное изменение не нужно. */
    fun changeLine(quote: Quote, withAbsolute: Boolean = true): String? {
        val pct = percent(quote) ?: return null
        val absolute = change(quote)
        return if (withAbsolute && absolute != null) "$absolute ($pct)" else pct
    }

    fun trend(quote: Quote): Trend {
        val pct = quote.changePercent ?: return Trend.FLAT
        // Округляем так же, как показываем, чтобы «0,00%» не было зелёным.
        val rounded = Math.round(pct * 100.0)
        return when {
            rounded > 0 -> Trend.UP
            rounded < 0 -> Trend.DOWN
            else -> Trend.FLAT
        }
    }

    /** Время котировки: «15:59», а если не сегодня — «12.12 22:00». */
    fun time(epochSeconds: Long): String {
        if (epochSeconds <= 0) return ""
        val zone = ZoneId.systemDefault()
        val dateTime = Instant.ofEpochSecond(epochSeconds).atZone(zone)
        val pattern = if (dateTime.toLocalDate() == LocalDate.now(zone)) "HH:mm" else "dd.MM HH:mm"
        return dateTime.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    }

    fun clock(epochMillis: Long): String {
        if (epochMillis <= 0) return ""
        val dateTime = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        return dateTime.format(DateTimeFormatter.ofPattern("HH:mm:ss", Locale.getDefault()))
    }

    private fun decimalsFor(quote: Quote): Int {
        val hinted = quote.decimals
        return if (abs(quote.price) < 1.0 && hinted < 4) 4 else hinted
    }

    private fun number(value: Double, decimals: Int): String {
        val format = NumberFormat.getNumberInstance(Locale.getDefault())
        format.minimumFractionDigits = decimals
        format.maximumFractionDigits = decimals
        return format.format(value)
    }

    private fun signed(value: Double, decimals: Int): String {
        val text = number(abs(value), decimals)
        if (text == number(0.0, decimals)) return text
        return if (value > 0) "+$text" else "$MINUS$text"
    }
}
