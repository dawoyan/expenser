package com.davoyans.expenser

import android.content.Intent
import android.net.Uri
import android.os.Build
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

data class PhotoImportLaunchRequest(
    val requestId: String,
    val imageUri: Uri
)

class MainActivity : ComponentActivity() {
    private val shortcutLaunchRequest = mutableStateOf<ShortcutLaunchRequest?>(null)
    private val photoImportLaunchRequest = mutableStateOf<PhotoImportLaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shortcutLaunchRequest.value = intent.toShortcutLaunchRequest()
        photoImportLaunchRequest.value = intent.toPhotoImportRequest()
        enableEdgeToEdge()
        setContent {
            ExpenserTheme {
                ExpenserNavHost(
                    shortcutRequest = shortcutLaunchRequest.value,
                    onShortcutConsumed = {
                        shortcutLaunchRequest.value = null
                        clearConsumedShortcutIntent()
                    },
                    photoImportRequest = photoImportLaunchRequest.value,
                    onPhotoImportConsumed = {
                        photoImportLaunchRequest.value = null
                        clearConsumedPhotoImportIntent()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shortcutLaunchRequest.value = intent.toShortcutLaunchRequest()
        intent.toPhotoImportRequest()?.let { photoImportLaunchRequest.value = it }
    }

    private fun Intent?.toShortcutLaunchRequest(): ShortcutLaunchRequest? {
        if (this?.action != LauncherShortcutUpdater.ACTION_ADD_EXPENSE) return null
        return ShortcutLaunchRequest(
            requestId = UUID.randomUUID().toString(),
            categoryId = getStringExtra(LauncherShortcutUpdater.EXTRA_CATEGORY_ID)
        )
    }

    private fun Intent?.toPhotoImportRequest(): PhotoImportLaunchRequest? {
        if (this?.action != Intent.ACTION_SEND || type?.startsWith("image/") != true) return null
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(Intent.EXTRA_STREAM)
        } ?: return null
        return PhotoImportLaunchRequest(requestId = UUID.randomUUID().toString(), imageUri = uri)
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

    private fun clearConsumedPhotoImportIntent() {
        val currentIntent = intent ?: return
        if (currentIntent.action != Intent.ACTION_SEND) return
        setIntent(Intent(currentIntent).apply {
            action = null
            removeExtra(Intent.EXTRA_STREAM)
        })
    }
}
