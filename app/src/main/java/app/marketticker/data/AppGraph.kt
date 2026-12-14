package app.marketticker.data

import android.content.Context

/** Простейший контейнер зависимостей: по одному экземпляру на процесс. */
object AppGraph {
    val yahoo: YahooFinanceClient by lazy { YahooFinanceClient() }
    val poller: QuotesPoller by lazy { QuotesPoller(yahoo) }

    @Volatile
    private var settingsRepository: SettingsRepository? = null

    fun settings(context: Context): SettingsRepository =
        settingsRepository ?: synchronized(this) {
            settingsRepository ?: SettingsRepository(context.applicationContext).also {
                settingsRepository = it
            }
        }
}
