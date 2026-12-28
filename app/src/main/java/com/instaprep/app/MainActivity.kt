package com.instaprep.app

import android.content.Intent
import android.os.Bundle
import android.net.Uri
import android.os.Build
import com.instaprep.app.reminders.Reminders
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.instaprep.app.ui.InstaPrepApp
import com.instaprep.app.ui.theme.InstaPrepTheme
import com.instaprep.app.ui.theme.isDark

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShare(intent)
        Reminders.createChannel(this)
        Reminders.reschedule(this)
        setContent {
            val dark = isDark(vm.themeMode)
            val view = LocalView.current
            SideEffect {
                // Status and navigation bar icons follow the app's theme, not just the system setting.
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
            InstaPrepTheme(dark = dark) {
                InstaPrepApp(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        if (intent.type?.startsWith("image/") == true) {
            // A photo or screenshot of a recipe shared from the gallery or browser: read its text.
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (uri != null) vm.sharedImage = uri
            return
        }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (!text.isNullOrBlank()) vm.sharedText = text
    }
}
