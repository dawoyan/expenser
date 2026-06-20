package com.davoyans.expenser

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.davoyans.expenser.shortcuts.LauncherShortcutUpdater
import com.davoyans.expenser.ui.navigation.ExpenserNavHost
import com.davoyans.expenser.ui.theme.ExpenserTheme
import java.util.UUID

data class ShortcutLaunchRequest(
    val requestId: String,
    val categoryId: String?
)

class MainActivity : ComponentActivity() {
    private val shortcutLaunchRequest = mutableStateOf<ShortcutLaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shortcutLaunchRequest.value = intent.toShortcutLaunchRequest()
        enableEdgeToEdge()
        setContent {
            ExpenserTheme {
                ExpenserNavHost(
                    shortcutRequest = shortcutLaunchRequest.value,
                    onShortcutConsumed = {
                        shortcutLaunchRequest.value = null
                        clearConsumedShortcutIntent()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shortcutLaunchRequest.value = intent.toShortcutLaunchRequest()
    }

    private fun Intent?.toShortcutLaunchRequest(): ShortcutLaunchRequest? {
        if (this?.action != LauncherShortcutUpdater.ACTION_ADD_EXPENSE) return null
        return ShortcutLaunchRequest(
            requestId = UUID.randomUUID().toString(),
            categoryId = getStringExtra(LauncherShortcutUpdater.EXTRA_CATEGORY_ID)
        )
    }

    private fun clearConsumedShortcutIntent() {
        val currentIntent = intent ?: return
        if (currentIntent.action != LauncherShortcutUpdater.ACTION_ADD_EXPENSE) return
        setIntent(Intent(currentIntent).apply {
            action = null
            removeExtra(LauncherShortcutUpdater.EXTRA_CATEGORY_ID)
            removeExtra(LauncherShortcutUpdater.EXTRA_SOURCE)
        })
    }
}
