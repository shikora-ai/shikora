package app.shikora

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import app.shikora.ui.HomeScreen
import app.shikora.ui.HomeViewModel
import app.shikora.ui.ShikoraTheme

class MainActivity : ComponentActivity() {
    private val viewModel: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ShikoraTheme {
                HomeScreen(viewModel)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Android mutes the microphone of background apps. VoiceService (task 1.3) lifts this.
        if (!isChangingConfigurations) viewModel.stopSession()
    }
}
