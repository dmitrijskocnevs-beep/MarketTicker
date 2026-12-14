package app.marketticker.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.marketticker.data.Trend

@Composable
fun MarketTickerTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
fun trendColor(trend: Trend): Color {
    val dark = isSystemInDarkTheme()
    return when (trend) {
        Trend.UP -> if (dark) Color(0xFF4ADE80) else Color(0xFF15803D)
        Trend.DOWN -> if (dark) Color(0xFFF87171) else Color(0xFFB91C1C)
        Trend.FLAT -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
