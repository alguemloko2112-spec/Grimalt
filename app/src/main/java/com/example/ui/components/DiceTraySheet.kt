package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.dice.AdvantageMode
import com.example.domain.orchestrator.PendingRollSession
import com.example.domain.orchestrator.ResolvedRollEntry
import com.example.ui.UiManualRollDisplay
import com.example.ui.theme.ArcaneEmerald
import com.example.ui.theme.BurnishedGold
import com.example.ui.theme.WaxCrimson

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiceTraySheet(
    pendingSession: PendingRollSession?,
    pendingResolvedRolls: List<ResolvedRollEntry>,
    manualDisplay: UiManualRollDisplay?,
    hapticsEnabled: Boolean,
    onRollPending: () -> Unit,
    onConfirmPendingToMaster: () -> Unit,
    onRollManual: (expression: String, adv: AdvantageMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        DiceTrayContent(
            pendingSession = pendingSession,
            pendingResolvedRolls = pendingResolvedRolls,
            manualDisplay = manualDisplay,
            hapticsEnabled = hapticsEnabled,
            onRollPending = onRollPending,
            onConfirmPendingToMaster = onConfirmPendingToMaster,
            onRollManual = onRollManual,
            onDismiss = onDismiss,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiceTrayContent(
    pendingSession: PendingRollSession?,
    pendingResolvedRolls: List<ResolvedRollEntry>,
    manualDisplay: UiManualRollDisplay?,
    hapticsEnabled: Boolean,
    onRollPending: () -> Unit,
    onConfirmPendingToMaster: () -> Unit,
    onRollManual: (expression: String, adv: AdvantageMode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var customExpr by remember { mutableStateOf("1d20+2") }
    var advMode by remember { mutableStateOf(AdvantageMode.NORMAL) }

    LaunchedEffect(manualDisplay?.rollCountToken, pendingResolvedRolls.size) {
        if (hapticsEnabled && (manualDisplay != null || pendingResolvedRolls.isNotEmpty())) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Casino, contentDescription = null, tint = BurnishedGold)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Bandeja de Dados Reais",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            TextButton(onClick = onDismiss) { Text("Fechar") }
        }

        Text(
            text = "Rolagem criptográfica local (SecureRandom). A IA jamais inventa resultados.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (pendingSession != null) {
            GrimorioCard(
                highlighted = true,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = "Solicitação do Mestre (${pendingSession.pendingRolls.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(8.dp))
                pendingSession.pendingRolls.forEach { pendingReq ->
                    val req = pendingReq.request
                    Text(
                        text = "• ${req.kind} ${req.stat.orEmpty()}${req.skill?.let { " ($it)" } ?: ""}" +
                            "${req.dc?.let { " • CD $it" } ?: ""} — ${req.why} (${pendingReq.suggestedExpression})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.height(10.dp))

                if (pendingResolvedRolls.isEmpty()) {
                    Button(
                        onClick = onRollPending,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("dice_roll_pending_btn"),
                    ) {
                        Text("Rolar Agora em Código")
                    }
                } else {
                    pendingResolvedRolls.forEach { resolved ->
                        val log = resolved.logEntity
                        val color = when {
                            resolved.outcome.rollResult.isNatural20 -> BurnishedGold
                            resolved.outcome.rollResult.isNatural1 -> WaxCrimson
                            log.success == true -> ArcaneEmerald
                            log.success == false -> WaxCrimson
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, color),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "${log.reason}: ${log.expression} = ${log.total}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = color,
                                )
                                Text(
                                    text = "Dados: ${log.individualRollsJson} | Mod: ${log.modifier}" +
                                        (log.dc?.let { " | CD $it (${if (log.success == true) "SUCESSO" else "FALHA"})" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onConfirmPendingToMaster,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("dice_confirm_to_master_btn"),
                    ) {
                        Text("Enviar Resultado ao Mestre")
                    }
                }
            }
        }

        // Advantage selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AdvantageMode.entries.forEach { mode ->
                FilterChip(
                    selected = advMode == mode,
                    onClick = { advMode = mode },
                    label = { Text(mode.labelPtBr) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Quick polyhedral dice buttons
        val quickDice = listOf("1d4", "1d6", "1d8", "1d10", "1d12", "1d20", "1d100")
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            quickDice.forEach { expr ->
                FilledTonalButton(
                    onClick = { onRollManual(expr, advMode) },
                    modifier = Modifier.testTag("quick_die_$expr"),
                ) {
                    Text(expr)
                }
            }
        }

        // Custom notation input
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = customExpr,
                onValueChange = { customExpr = it },
                label = { Text("Expressão (ex: 4d6kh3+2)") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("custom_dice_input"),
            )
            Button(
                onClick = { onRollManual(customExpr, advMode) },
                modifier = Modifier
                    .height(52.dp)
                    .testTag("roll_custom_dice_btn"),
            ) {
                Text("Rolar")
            }
        }

        AnimatedVisibility(
            visible = manualDisplay != null,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
        ) {
            manualDisplay?.let { display ->
                val accent = when {
                    display.isCrit20 -> BurnishedGold
                    display.isCrit1 -> WaxCrimson
                    else -> MaterialTheme.colorScheme.primary
                }
                GrimorioCard(
                    highlighted = true,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${display.expression} (${display.title})",
                                style = MaterialTheme.typography.titleMedium,
                                color = accent,
                            )
                            Text(
                                text = "Dados: [${display.diceValues.joinToString(", ")}] • Mod ${if (display.modifier >= 0) "+${display.modifier}" else "${display.modifier}"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (display.isCrit20) {
                                Text("20 Natural — Crítico!", style = MaterialTheme.typography.labelMedium, color = BurnishedGold)
                            } else if (display.isCrit1) {
                                Text("1 Natural — Falha Crítica!", style = MaterialTheme.typography.labelMedium, color = WaxCrimson)
                            }
                        }
                        Text(
                            text = "${display.total}",
                            style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold),
                            color = accent,
                            modifier = Modifier.testTag("dice_result_total"),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
