package com.example.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.example.domain.dice.AdvantageMode
import com.example.domain.dice.DiceEngine
import com.example.ui.components.DiceTrayContent
import com.example.ui.theme.GrimorioTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiceTrayContentUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `quick 1d20 and custom roll display deterministic total in dice tray`() {
        val diceEngine = DiceEngine()
        var displayState by mutableStateOf<UiManualRollDisplay?>(null)
        var lastMode by mutableStateOf(AdvantageMode.NORMAL)

        composeRule.setContent {
            GrimorioTheme {
                DiceTrayContent(
                    pendingSession = null,
                    pendingResolvedRolls = emptyList(),
                    manualDisplay = displayState,
                    hapticsEnabled = false,
                    onRollPending = {},
                    onConfirmPendingToMaster = {},
                    onRollManual = { expr, adv ->
                        lastMode = adv
                        val res = diceEngine.roll(expr, adv)
                        displayState = UiManualRollDisplay(
                            title = adv.labelPtBr,
                            expression = res.expression,
                            diceValues = res.outcomes.map { it.value },
                            modifier = res.flatModifier,
                            total = res.total,
                            dc = null,
                            success = null,
                            isCrit20 = res.isNatural20,
                            isCrit1 = res.isNatural1,
                            rollCountToken = (displayState?.rollCountToken ?: 0L) + 1L,
                        )
                    },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("quick_die_1d20").performClick()
        composeRule.onNodeWithTag("dice_result_total")
            .assertIsDisplayed()
            .assertTextEquals(displayState!!.total.toString())

        composeRule.onNodeWithText("Vantagem").performClick()
        composeRule.onNodeWithTag("custom_dice_input").performTextReplacement("2d6+3")
        composeRule.onNodeWithTag("roll_custom_dice_btn").performScrollTo().performClick()

        assert(lastMode == AdvantageMode.ADVANTAGE)
        composeRule.onNodeWithTag("dice_result_total")
            .assertIsDisplayed()
            .assertTextEquals(displayState!!.total.toString())
    }
}
