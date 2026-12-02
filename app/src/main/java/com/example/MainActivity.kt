package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.data.prefs.UserPreferences
import com.example.ui.GrimorioApp
import com.example.ui.theme.GrimorioTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as GrimorioApplication

        setContent {
            val prefs by app.container.preferencesDataStore.preferences.collectAsStateWithLifecycle(
                initialValue = UserPreferences()
            )
            GrimorioTheme(
                highContrast = prefs.highContrast,
                fontScaleMultiplier = prefs.fontScaleMultiplier,
            ) {
                GrimorioApp(container = app.container)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        val app = application as GrimorioApplication
        lifecycleScope.launch {
            val activeId = runCatching {
                app.container.preferencesDataStore.preferences.first().activeCampaignId
            }.getOrNull()
            if (!activeId.isNullOrBlank()) {
                runCatching { app.container.campaignBackupManager.saveAutoBackupToAppStorage(activeId) }
            }
        }
    }
}
