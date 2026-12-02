package com.example.ui.components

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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import com.example.data.db.entities.RandomTableEntity
import com.example.domain.random.OracleLikelihood
import com.example.domain.random.OracleResult
import com.example.domain.random.RandomTableCategory
import com.example.domain.random.ServiceTableDrawResult

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OracleAndTablesSheet(
    lastOracleResult: OracleResult?,
    lastTableEntry: String?,
    lastTableDraw: ServiceTableDrawResult? = null,
    randomTables: List<RandomTableEntity> = emptyList(),
    onConsultOracle: (question: String, likelihood: OracleLikelihood) -> Unit,
    onDrawTable: (category: RandomTableCategory, culture: String) -> Unit,
    onDrawFromTableId: (String) -> Unit = {},
    onOpenFullTables: () -> Unit = {},
    onInjectNote: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var question by remember { mutableStateOf("O guarda está distraído?") }
    var likelihood by remember { mutableStateOf(OracleLikelihood.EQUILIBRADO) }
    var selectedCulture by remember { mutableStateOf("Geral") }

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
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Oráculo & Tabelas",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                TextButton(onClick = onDismiss) { Text("Fechar") }
            }

            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                label = { Text("Pergunta de Sim/Não ao Oráculo") },
                modifier = Modifier.fillMaxWidth(),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OracleLikelihood.entries.forEach { option ->
                    FilterChip(
                        selected = likelihood == option,
                        onClick = { likelihood = option },
                        label = { Text(option.labelPtBr) },
                    )
                }
            }

            Button(
                onClick = { onConsultOracle(question, likelihood) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("oracle_consult_btn"),
            ) {
                Text("Consultar Oráculo (1d100 real)")
            }

            if (lastOracleResult != null) {
                GrimorioCard(highlighted = true, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(
                        text = "${lastOracleResult.answer.labelPtBr} (1d100 = ${lastOracleResult.roll100})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Pergunta: ${lastOracleResult.question}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = {
                        onInjectNote("Oráculo (${lastOracleResult.question}): ${lastOracleResult.answer.labelPtBr}")
                    }) {
                        Text("Anexar à próxima ação")
                    }
                }
            }

            GrimorioDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Tabelas Aleatórias (sem repetição)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenFullTables()
                    },
                    modifier = Modifier.testTag("oracle_open_tables_btn"),
                ) {
                    Icon(Icons.Filled.TableChart, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Editar Tabelas")
                }
            }

            val biomes = listOf("Geral", "Cidade", "Floresta", "Pântano", "Caverna", "Imperial", "Nórdico", "Élfico", "Submundo")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                biomes.forEach { b ->
                    FilterChip(
                        selected = selectedCulture == b,
                        onClick = { selectedCulture = b },
                        label = { Text(b) },
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = { onDrawTable(RandomTableCategory.NAME_POOL, selectedCulture) }) {
                    Text("Nome ($selectedCulture)")
                }
                FilledTonalButton(onClick = { onDrawTable(RandomTableCategory.RUMOR, selectedCulture) }) {
                    Text("Rumor")
                }
                FilledTonalButton(onClick = { onDrawTable(RandomTableCategory.COMPLICATION, selectedCulture) }) {
                    Text("Complicação")
                }
                FilledTonalButton(onClick = { onDrawTable(RandomTableCategory.ENCOUNTER, selectedCulture) }) {
                    Text("Encontro")
                }
                FilledTonalButton(onClick = { onDrawTable(RandomTableCategory.WEATHER, selectedCulture) }) {
                    Text("Clima")
                }
                FilledTonalButton(onClick = { onDrawTable(RandomTableCategory.LOOT, selectedCulture) }) {
                    Text("Saque")
                }
                FilledTonalButton(onClick = { onDrawTable(RandomTableCategory.HOOK, selectedCulture) }) {
                    Text("Gancho")
                }
                FilledTonalButton(onClick = { onDrawTable(RandomTableCategory.NPC_TRAIT, selectedCulture) }) {
                    Text("Traço NPC")
                }
            }

            val customTables = randomTables.filter { !it.isBuiltIn }
            if (customTables.isNotEmpty()) {
                Text(
                    text = "Suas Tabelas Personalizadas",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    customTables.take(8).forEach { tbl ->
                        FilledTonalButton(onClick = { onDrawFromTableId(tbl.id) }) {
                            Text(tbl.title.take(24))
                        }
                    }
                }
            }

            if (lastTableEntry != null) {
                GrimorioCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    if (lastTableDraw != null) {
                        Text(
                            text = "${lastTableDraw.tableTitle} • ${lastTableDraw.dieLabel}${lastTableDraw.rolledNumber?.let { " = $it" } ?: ""}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(
                        text = lastTableEntry,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { onInjectNote(lastTableEntry) }) {
                        Text("Anexar à próxima ação")
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
