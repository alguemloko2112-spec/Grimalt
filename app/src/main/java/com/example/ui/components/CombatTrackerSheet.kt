package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.rules.CombatTrackerState
import com.example.ui.theme.ArcaneEmerald
import com.example.ui.theme.WaxCrimson

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CombatTrackerSheet(
    combatState: CombatTrackerState,
    onStartQuickCombat: (enemyName: String, enemyHp: Int, enemyAc: Int) -> Unit,
    onAdvanceTurn: () -> Unit,
    onDamageCombatant: (combatantId: String, delta: Int) -> Unit,
    onEndCombat: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var enemyName by remember { mutableStateOf("Saqueador das Brumas") }
    var enemyHpText by remember { mutableStateOf("14") }
    var enemyAcText by remember { mutableStateOf("13") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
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
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = WaxCrimson)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (combatState.isActive) "Combate — Rodada ${combatState.roundNumber}" else "Rastreador de Combate",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                TextButton(onClick = onDismiss) { Text("Fechar") }
            }

            if (!combatState.isActive) {
                Text(
                    text = "Inicie combate tático com iniciativa rolada em 1d20 real.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = enemyName,
                    onValueChange = { enemyName = it },
                    label = { Text("Inimigo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = enemyHpText,
                        onValueChange = { enemyHpText = it.filter(Char::isDigit) },
                        label = { Text("PV") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = enemyAcText,
                        onValueChange = { enemyAcText = it.filter(Char::isDigit) },
                        label = { Text("CA / Defesa") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Button(
                    onClick = {
                        onStartQuickCombat(
                            enemyName.ifBlank { "Inimigo" },
                            enemyHpText.toIntOrNull() ?: 14,
                            enemyAcText.toIntOrNull() ?: 13,
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("start_combat_btn"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Rolar Iniciativa e Iniciar")
                }
            } else {
                combatState.combatants.forEachIndexed { idx, entry ->
                    val isCurrent = idx == combatState.activeIndex
                    GrimorioCard(
                        highlighted = isCurrent,
                        containerColor = if (isCurrent) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${if (isCurrent) "▶ " else ""}${entry.name} (Inic. ${entry.initiative})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (entry.isPlayerOrAlly) ArcaneEmerald else MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "PV ${entry.hpCurrent}/${entry.hpMax} • Defesa ${entry.defenseAc}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(
                                onClick = { onDamageCombatant(entry.id, -3) },
                                modifier = Modifier.padding(end = 4.dp),
                            ) { Text("-3") }
                            OutlinedButton(
                                onClick = { onDamageCombatant(entry.id, 3) },
                            ) { Text("+3") }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onAdvanceTurn,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("combat_next_turn_btn"),
                    ) {
                        Text("Próximo Turno")
                    }
                    FilledTonalButton(
                        onClick = onEndCombat,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                    ) {
                        Text("Encerrar Combate")
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
