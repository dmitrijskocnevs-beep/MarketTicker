package app.marketticker.car

import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ForegroundCarColorSpan
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.marketticker.R
import app.marketticker.data.AppGraph
import app.marketticker.data.AppSettings
import app.marketticker.data.CarLayout
import app.marketticker.data.Instrument
import app.marketticker.data.Quote
import app.marketticker.data.QuoteFormat
import app.marketticker.data.QuotesSnapshot
import app.marketticker.data.Trend
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Экран котировок на дисплее машины.
 *
 * Важно для Android Auto: обновление шаблона считается «refresh» (и не расходует
 * лимит в 5 шагов), только если заголовок экрана, число строк и заголовки строк
 * не изменились. Поэтому в заголовке строки — постоянное имя инструмента,
 * а цена и изменение — в тексте строки.
 */
class QuotesCarScreen(carContext: CarContext) : Screen(carContext) {

    private val settingsRepository = AppGraph.settings(carContext)
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)

    private var settings: AppSettings? = null
    private var snapshot: QuotesSnapshot? = null

    init {
        lifecycleScope.launch {
            // Опрос идёт только пока экран виден в машине.
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                settingsRepository.settings.collectLatest { current ->
                    settings = current
                    invalidate()
                    AppGraph.poller
                        .poll(
                            symbols = current.instruments.map { it.symbol },
                            intervalSeconds = current.refreshSeconds,
                            refreshRequests = refreshRequests,
                            initial = snapshot,
                        )
                        .collect { fresh ->
                            snapshot = fresh
                            invalidate()
                        }
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val current = settings
        return when (current?.carLayout ?: CarLayout.LIST) {
            CarLayout.LIST -> buildListTemplate(current)
            CarLayout.GRID -> buildGridTemplate(current)
        }
    }

    // ---------- Список ----------

    private fun buildListTemplate(current: AppSettings?): Template {
        val builder = ListTemplate.Builder()
        if (carContext.carAppApiLevel >= 7) builder.setHeader(header()) else builder.legacyHeader()

        if (isLoading(current)) {
            builder.setLoading(true)
        } else {
            val list = ItemList.Builder().setNoItemsMessage(EMPTY_MESSAGE)
            visibleInstruments(current, ConstraintManager.CONTENT_LIMIT_TYPE_LIST).forEach { instrument ->
                list.addItem(buildRow(instrument))
            }
            builder.setSingleList(list.build())
        }
        return builder.build()
    }

    private fun buildRow(instrument: Instrument): Row {
        val quote = snapshot?.quotes?.get(instrument.symbol)
        val row = Row.Builder().setTitle(instrument.name)
        if (quote == null) {
            row.addText(placeholder(instrument))
            row.setImage(trendIcon(Trend.FLAT), Row.IMAGE_TYPE_ICON)
        } else {
            row.addText(quoteText(quote, withAbsolute = true))
            row.setImage(trendIcon(QuoteFormat.trend(quote)), Row.IMAGE_TYPE_ICON)
        }
        return row.build()
    }

    // ---------- Плитка ----------

    private fun buildGridTemplate(current: AppSettings?): Template {
        val builder = GridTemplate.Builder()
        if (carContext.carAppApiLevel >= 7) builder.setHeader(header()) else builder.legacyHeader()

        if (isLoading(current)) {
            builder.setLoading(true)
        } else {
            val list = ItemList.Builder().setNoItemsMessage(EMPTY_MESSAGE)
            visibleInstruments(current, ConstraintManager.CONTENT_LIMIT_TYPE_GRID).forEach { instrument ->
                list.addItem(buildGridItem(instrument))
            }
            builder.setSingleList(list.build())
        }
        return builder.build()
    }

    private fun buildGridItem(instrument: Instrument): GridItem {
        val quote = snapshot?.quotes?.get(instrument.symbol)
        val item = GridItem.Builder().setTitle(instrument.name)
        when {
            quote != null -> item
                .setText(quoteText(quote, withAbsolute = false))
                .setImage(trendIcon(QuoteFormat.trend(quote)), GridItem.IMAGE_TYPE_ICON)
            instrument.symbol in snapshot?.failedSymbols.orEmpty() -> item
                .setText(placeholder(instrument))
                .setImage(trendIcon(Trend.FLAT), GridItem.IMAGE_TYPE_ICON)
            else -> item.setLoading(true)
        }
        return item.build()
    }

    // ---------- Общее ----------

    private fun isLoading(current: AppSettings?): Boolean =
        current == null || (snapshot == null && current.instruments.isNotEmpty())

    private fun visibleInstruments(current: AppSettings?, limitType: Int): List<Instrument> {
        val all = current?.instruments.orEmpty()
        return all.take(contentLimit(limitType, fallback = all.size).coerceAtLeast(1))
    }

    /** Сколько строк/плиток хост разрешает показать (обычно около 6). */
    private fun contentLimit(type: Int, fallback: Int): Int {
        if (carContext.carAppApiLevel < 2) return fallback
        return try {
            carContext.getCarService(ConstraintManager::class.java).getContentLimit(type)
        } catch (e: RuntimeException) {
            fallback
        }
    }

    private fun header(): Header = Header.Builder()
        .setTitle(TITLE)
        .setStartHeaderAction(Action.APP_ICON)
        .addEndHeaderAction(refreshAction())
        .build()

    /** Для старых хостов (Car API < 7), где ещё нет Header. */
    @Suppress("DEPRECATION")
    private fun ListTemplate.Builder.legacyHeader() {
        setTitle(TITLE)
        setHeaderAction(Action.APP_ICON)
        setActionStrip(ActionStrip.Builder().addAction(refreshAction()).build())
    }

    @Suppress("DEPRECATION")
    private fun GridTemplate.Builder.legacyHeader() {
        setTitle(TITLE)
        setHeaderAction(Action.APP_ICON)
        setActionStrip(ActionStrip.Builder().addAction(refreshAction()).build())
    }

    private fun refreshAction(): Action = Action.Builder()
        .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_refresh)).build())
        .setOnClickListener { refreshRequests.trySend(Unit) }
        .build()

    private fun placeholder(instrument: Instrument): String =
        if (instrument.symbol in snapshot?.failedSymbols.orEmpty()) "нет данных" else "загрузка…"

    /** «5 123,45  +12,30 (+0,24%)», изменение окрашено в зелёный/красный. */
    private fun quoteText(quote: Quote, withAbsolute: Boolean): CharSequence {
        val price = QuoteFormat.price(quote)
        val change = QuoteFormat.changeLine(quote, withAbsolute) ?: return price
        val closedMark = if (quote.isMarketOpen) "" else CLOSED_MARK
        val text = SpannableString("$price  $change$closedMark")
        val color = when (QuoteFormat.trend(quote)) {
            Trend.UP -> CarColor.GREEN
            Trend.DOWN -> CarColor.RED
            Trend.FLAT -> null
        }
        if (color != null) {
            val start = price.length + 2
            text.setSpan(
                ForegroundCarColorSpan.create(color),
                start,
                start + change.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        return text
    }

    private fun trendIcon(trend: Trend): CarIcon {
        val (drawable, tint) = when (trend) {
            Trend.UP -> R.drawable.ic_trend_up to CarColor.GREEN
            Trend.DOWN -> R.drawable.ic_trend_down to CarColor.RED
            Trend.FLAT -> R.drawable.ic_trend_flat to CarColor.DEFAULT
        }
        return CarIcon.Builder(IconCompat.createWithResource(carContext, drawable))
            .setTint(tint)
            .build()
    }

    private companion object {
        const val TITLE = "Котировки"
        const val CLOSED_MARK = " · закр."
        const val EMPTY_MESSAGE = "Добавьте инструменты в приложении на телефоне"
    }
}
