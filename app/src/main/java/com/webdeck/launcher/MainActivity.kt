package com.webdeck.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.webdeck.launcher.shortcut.ShortcutHelper
import com.webdeck.launcher.ui.home.HomeScreen
import com.webdeck.launcher.ui.home.HomeViewModel
import com.webdeck.launcher.ui.theme.WebDeckTheme

class MainActivity : ComponentActivity() {

    private val homeViewModel: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            WebDeckTheme {
                HomeScreen(
                    viewModel = homeViewModel,
                    onLaunchWebApp = { app ->
                        startActivity(ShortcutHelper.buildLaunchIntent(this, app))
                    }
                )
            }
        }
    }
}
