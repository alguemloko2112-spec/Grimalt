package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.example.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GrimorioUiFlowTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun ensureActiveDemoCampaign() {
        composeRule.waitUntil(timeoutMillis = 8000) {
            composeRule.onAllNodesWithText("Iniciar Aventura Rápida (Demo)").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("Sua Crônica Começa Aqui").fetchSemanticsNodes().isEmpty()
        }
        if (composeRule.onAllNodesWithText("Iniciar Aventura Rápida (Demo)").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("quick_demo_campaign_btn").performClick()
            composeRule.waitUntil(timeoutMillis = 8000) {
                composeRule.onAllNodesWithText("Sua Crônica Começa Aqui").fetchSemanticsNodes().isEmpty()
            }
        }
    }

    @Test
    fun `full fase b user journey across five tabs mochila mundo mais hubs and session zero`() {
        // 1. Welcome state -> create demo campaign on Mesa
        ensureActiveDemoCampaign()
        composeRule.onNodeWithTag("action_input").assertIsDisplayed()

        // 2. Ficha tab -> verify sheet and jump to Mochila
        composeRule.onNodeWithTag("nav_tab_ficha").performClick()
        composeRule.onNodeWithTag("ficha_tab_atributos").assertIsDisplayed()

        // 3. Mochila tab -> purse display & add item flow
        composeRule.onNodeWithTag("nav_tab_mochila").performClick()
        composeRule.onNodeWithTag("mochila_purse_text").assertIsDisplayed()
        composeRule.onNodeWithTag("mochila_add_item_btn").performClick()
        composeRule.onNodeWithTag("mochila_dialog_name").performTextInput("Corda de Cânhamo")
        composeRule.onNodeWithTag("mochila_dialog_save_btn").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Corda de Cânhamo").fetchSemanticsNodes().isNotEmpty()
        }

        // 4. Mundo tab -> PLAYER_KNOWN facts and Decisões tab
        composeRule.onNodeWithTag("nav_tab_mundo").performClick()
        composeRule.onNodeWithTag("mundo_tab_decisoes").performClick()

        // 5. Mais hub -> Sistema & Regras (sandbox + glossary)
        composeRule.onNodeWithTag("nav_tab_mais").performClick()
        composeRule.onNodeWithTag("mais_route_sistema").performClick()
        composeRule.onNodeWithText("Escala Oficial de Dificuldade (CD 5–30)").assertIsDisplayed()
        composeRule.onNodeWithTag("mais_back_btn").performClick()

        // 6. Mais -> Tabelas Aleatórias -> create custom table and draw
        composeRule.onNodeWithTag("mais_route_tabelas").performClick()
        composeRule.onNodeWithTag("tabelas_create_btn").performClick()
        composeRule.onNodeWithTag("new_table_title_input").performTextReplacement("Rumores do Cais")
        composeRule.onNodeWithTag("new_table_entries_input").performTextReplacement("Barco fantasma no pier\nContrabando de sal")
        composeRule.onNodeWithTag("new_table_save_btn").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Rumores do Cais").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mais_back_btn").performClick()

        // 7. Mais -> Mestre & Tom -> preview sample and inspect prompt layers
        composeRule.onNodeWithTag("mais_route_mestre").performClick()
        composeRule.onNodeWithTag("mestre_sample_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("mestre_house_rules_input").performScrollTo().performTextInput("Crítico causa dano máximo + dado.")
        composeRule.onNodeWithTag("mestre_toggle_prompt_preview_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("mais_back_btn").performClick()

        // 8. Mais -> Guia de Uso -> verify quick guide heading
        composeRule.onNodeWithTag("mais_route_guia").performClick()
        composeRule.onNodeWithText("Guia Rápido do Grimório IA").assertIsDisplayed()
        composeRule.onNodeWithTag("mais_back_btn").performClick()

        // 9. Mais -> Config & Campanhas -> open Session Zero wizard and finish a campaign
        composeRule.onNodeWithTag("mais_route_config").performClick()
        composeRule.onNodeWithTag("add_provider_key_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("mais_back_btn").performClick()

        composeRule.onNodeWithTag("mais_route_campanhas").performClick()
        composeRule.onNodeWithTag("new_campaign_session_zero_btn").performClick()
        composeRule.onNodeWithTag("sz_title_input").performTextReplacement("Crônica do Teste")
        composeRule.onNodeWithTag("sz_sample_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("sz_sample_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("sz_next_btn").performClick()
        composeRule.onNodeWithTag("sz_next_btn").performClick()
        composeRule.onNodeWithTag("sz_char_name_input").performTextReplacement("Lira")
        composeRule.onNodeWithTag("sz_finish_btn").performClick()

        composeRule.waitUntil(timeoutMillis = 8000) {
            composeRule.onAllNodes(hasTestTag("action_input")).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
