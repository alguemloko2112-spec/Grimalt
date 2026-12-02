package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.grimorioDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "grimorio_settings"
)

enum class CostTier(
    val labelPtBr: String,
    val inputBudgetTokens: Int,
    val maxOutputTokens: Int,
) {
    ECONOMICO("Econômico", 3600, 450),
    NORMAL("Normal", 6000, 800),
    RICO("Rico", 9600, 1400),
}

data class UserPreferences(
    val activeCampaignId: String? = null,
    val costTier: CostTier = CostTier.NORMAL,
    val narrationWordLimit: Int = 180,
    val autoRollDice: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val highContrast: Boolean = false,
    val fontScaleMultiplier: Float = 1.0f,
    val sessionSpendingCapUsd: Double = 2.0,
    val pendingActionCampaignId: String? = null,
    val pendingActionText: String? = null,
)

class AppPreferencesDataStore(private val context: Context) {

    private object Keys {
        val ACTIVE_CAMPAIGN_ID = stringPreferencesKey("active_campaign_id")
        val COST_TIER = stringPreferencesKey("cost_tier")
        val NARRATION_WORD_LIMIT = intPreferencesKey("narration_word_limit")
        val AUTO_ROLL_DICE = booleanPreferencesKey("auto_roll_dice")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val FONT_SCALE = floatPreferencesKey("font_scale")
        val SESSION_CAP_USD = doublePreferencesKey("session_cap_usd")
        val PENDING_CAMPAIGN_ID = stringPreferencesKey("pending_campaign_id")
        val PENDING_ACTION_TEXT = stringPreferencesKey("pending_action_text")
    }

    val preferences: Flow<UserPreferences> = context.grimorioDataStore.data.map { prefs ->
        val tierName = prefs[Keys.COST_TIER] ?: CostTier.NORMAL.name
        val tier = CostTier.entries.firstOrNull { it.name == tierName } ?: CostTier.NORMAL
        UserPreferences(
            activeCampaignId = prefs[Keys.ACTIVE_CAMPAIGN_ID],
            costTier = tier,
            narrationWordLimit = prefs[Keys.NARRATION_WORD_LIMIT] ?: 180,
            autoRollDice = prefs[Keys.AUTO_ROLL_DICE] ?: false,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            highContrast = prefs[Keys.HIGH_CONTRAST] ?: false,
            fontScaleMultiplier = prefs[Keys.FONT_SCALE] ?: 1.0f,
            sessionSpendingCapUsd = prefs[Keys.SESSION_CAP_USD] ?: 2.0,
            pendingActionCampaignId = prefs[Keys.PENDING_CAMPAIGN_ID],
            pendingActionText = prefs[Keys.PENDING_ACTION_TEXT],
        )
    }

    suspend fun updateActiveCampaignId(campaignId: String) {
        context.grimorioDataStore.edit { it[Keys.ACTIVE_CAMPAIGN_ID] = campaignId }
    }

    suspend fun updateCostTier(tier: CostTier) {
        context.grimorioDataStore.edit { it[Keys.COST_TIER] = tier.name }
    }

    suspend fun updateNarrationWordLimit(limit: Int) {
        context.grimorioDataStore.edit { it[Keys.NARRATION_WORD_LIMIT] = limit.coerceIn(80, 450) }
    }

    suspend fun updateAutoRollDice(enabled: Boolean) {
        context.grimorioDataStore.edit { it[Keys.AUTO_ROLL_DICE] = enabled }
    }

    suspend fun updateHapticsEnabled(enabled: Boolean) {
        context.grimorioDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun updateHighContrast(enabled: Boolean) {
        context.grimorioDataStore.edit { it[Keys.HIGH_CONTRAST] = enabled }
    }

    suspend fun updateAccessibility(
        fontScale: Float,
        highContrast: Boolean,
        hapticsEnabled: Boolean,
    ) {
        context.grimorioDataStore.edit {
            it[Keys.FONT_SCALE] = fontScale.coerceIn(0.85f, 1.45f)
            it[Keys.HIGH_CONTRAST] = highContrast
            it[Keys.HAPTICS_ENABLED] = hapticsEnabled
        }
    }

    suspend fun savePendingAction(campaignId: String, actionText: String) {
        context.grimorioDataStore.edit {
            it[Keys.PENDING_CAMPAIGN_ID] = campaignId
            it[Keys.PENDING_ACTION_TEXT] = actionText
        }
    }

    suspend fun clearPendingAction() {
        context.grimorioDataStore.edit {
            it.remove(Keys.PENDING_CAMPAIGN_ID)
            it.remove(Keys.PENDING_ACTION_TEXT)
        }
    }
}
