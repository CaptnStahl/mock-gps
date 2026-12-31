package com.example.mockgps

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mockgps.ui.CockpitScreen
import com.example.mockgps.ui.LocalAppContext
import com.example.mockgps.ui.theme.MockGPSTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MockGpsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        LocaleManager.initialize(this)
        enableEdgeToEdge()

        setContent {
            val language by LocaleManager.language.collectAsStateWithLifecycle()

            // Recreate the resource context whenever the language changes so all
            // strings (and the service notification) follow the selected language.
            val appContext = remember(language) {
                LocaleManager.localizedContext(this)
            }

            MockGPSTheme {
                CompositionLocalProvider(LocalAppContext provides appContext) {
                    CockpitScreen(viewModel = viewModel)
                }
            }
        }
    }
}
