package nz.morningnews

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Phase 2 placeholder: proves the app installs and opens. Real screens come later. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .safeDrawingPadding()
                    .padding(24.dp),
            ) {
                Text("Latest News", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1A1A1A))
                Text(
                    "The app is installed. Stories will appear here in the next step.",
                    fontSize = 18.sp,
                    color = Color(0xFF4D4D4D),
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}
