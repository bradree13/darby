package com.skullcreak.darby

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.skullcreak.darby.ui.navigation.DarbyNavHost
import com.skullcreak.darby.ui.theme.DarbyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as DarbyApp).container

        setContent {
            DarbyTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DarbyNavHost(appContainer = appContainer)
                }
            }
        }
    }
}
