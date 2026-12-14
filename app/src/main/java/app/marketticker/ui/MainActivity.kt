package app.marketticker.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MarketTickerTheme {
                MarketTickerApp()
            }
        }
    }
}

@Composable
private fun MarketTickerApp(viewModel: MainViewModel = viewModel()) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(
            viewModel = viewModel,
            snackbarHostState = snackbarHostState,
            onBack = { showSettings = false },
        )
    } else {
        QuotesListScreen(
            viewModel = viewModel,
            snackbarHostState = snackbarHostState,
            onOpenSettings = { showSettings = true },
        )
    }
}
