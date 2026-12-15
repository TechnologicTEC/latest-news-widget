package nz.morningnews

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import nz.morningnews.ui.FeedScreen
import nz.morningnews.ui.SettingsScreen
import nz.morningnews.ui.theme.LatestNewsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val services = Services.get(this)
        // Makes sure background fetching is set up (it's also redone after a restart).
        services.scheduleAll()
        setContent {
            LatestNewsTheme {
                // Two screens, switched with plain state (no navigation library).
                var inSettings by rememberSaveable { mutableStateOf(false) }
                if (inSettings) {
                    SettingsScreen(services, onBack = { inSettings = false })
                } else {
                    FeedScreen(services, onSettings = { inSettings = true })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Coming back to the app after a while shows fresh stories without a tap.
        Services.get(this).refreshIfStale()
    }
}
