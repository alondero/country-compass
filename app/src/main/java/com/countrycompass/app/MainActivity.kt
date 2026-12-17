package com.countrycompass.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.countrycompass.app.ui.AtlasApp
import com.countrycompass.app.ui.theme.WorldAtlasTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WorldAtlasTheme {
                Surface(Modifier.fillMaxSize()) {
                    AtlasApp()
                }
            }
        }
    }
}
