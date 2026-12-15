package nz.morningnews

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import nz.morningnews.ui.FeedScreen
import nz.morningnews.ui.theme.LatestNewsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LatestNewsTheme { FeedScreen(Services.get(this)) }
        }
    }

    override fun onResume() {
        super.onResume()
        // Coming back to the app after a while shows fresh stories without a tap.
        Services.get(this).refreshIfStale()
    }
}
