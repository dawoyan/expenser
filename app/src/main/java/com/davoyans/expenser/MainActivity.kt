package com.davoyans.expenser

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.davoyans.expenser.ui.navigation.ExpenserNavHost
import com.davoyans.expenser.ui.theme.ExpenserTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ExpenserTheme {
                ExpenserNavHost()
            }
        }
    }
}
