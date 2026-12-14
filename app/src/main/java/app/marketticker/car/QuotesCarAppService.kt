package app.marketticker.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator

/** Точка входа для Android Auto. */
class QuotesCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            // Отладочная сборка: подключаемся к любому хосту (в т.ч. Desktop Head Unit).
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            // Release: только официальные хосты Android Auto / Automotive.
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }

    override fun onCreateSession(): Session = QuotesSession()
}

class QuotesSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen = QuotesCarScreen(carContext)
}
