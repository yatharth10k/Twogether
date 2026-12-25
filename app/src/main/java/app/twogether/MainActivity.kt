package app.twogether

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.twogether.sync.SyncWorker
import app.twogether.ui.AppRoot
import app.twogether.ui.theme.ThemeMode
import app.twogether.ui.theme.ThemeSettings
import app.twogether.ui.theme.TwogetherTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * "Please open screen X" requests from outside the app (the widget). The paired
 * screens read it and then call [consumeOpenSend].
 */
object LaunchRequests {
    private val _openSend = MutableStateFlow(false)
    val openSend: StateFlow<Boolean> = _openSend.asStateFlow()

    fun requestOpenSend() {
        _openSend.value = true
    }

    fun consumeOpenSend() {
        _openSend.value = false
    }
}

/**
 * The app's only Activity. Every screen is a Compose function drawn inside it.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // FLAG_SECURE: Android blocks screenshots and screen recording of this
        // window and blanks it in the Recent apps view.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )

        // Draw behind the status/navigation bars; screens add their own padding.
        enableEdgeToEdge()

        // Only a fresh launch, not a rotation (which re-delivers the same intent).
        if (savedInstanceState == null) handleLaunch(intent)

        // Keep photos and the widget up to date in the background.
        SyncWorker.schedulePeriodic(this)

        setContent {
            val mode by ThemeSettings.mode(this).collectAsState()
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status/navigation bar icons: dark icons on the light theme, light on dark.
            DisposableEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                onDispose {}
            }
            TwogetherTheme(darkTheme = dark) {
                AppRoot()
            }
        }
    }

    // The app was already open and the widget was tapped.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunch(intent)
    }

    private fun handleLaunch(intent: Intent?) {
        if (intent?.getStringExtra(EXTRA_OPEN) == OPEN_SEND) LaunchRequests.requestOpenSend()
    }

    companion object {
        const val EXTRA_OPEN = "app.twogether.OPEN"
        const val OPEN_SEND = "send"
    }
}
