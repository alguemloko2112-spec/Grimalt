package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.entities.InventoryItemEntity
import com.example.data.db.entities.RollLogEntity
import com.example.domain.rules.RulesExplainer
import com.example.ui.GrimorioUiState
import com.example.ui.components.EmptyChronicledState
import com.example.ui.components.GrimorioCard
import com.example.ui.components.GrimorioSectionHeader
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatProgressBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.ArcaneEmerald
import com.example.ui.theme.BurnishedGold
import com.example.ui.theme.WarningOchre
import com.example.ui.theme.WaxCrimson
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FichaScreen(
    state: GrimorioUiState,
    rulesExplainer: RulesExplainer,
    onRollSkillOrAttr: (title: String, statCode: String?, skillId: String?) -> Unit,
    onAdjustHp: (Int) -> Unit,
    onAdjustStress: (Int) -> Unit,
    onAddItem: (name: String, desc: String, qty: Int, weight: Double) -> Unit,
    onAdjustQty: (InventoryItemEntity, Int) -> Unit,
    onToggleEquip: (InventoryItemEntity) -> Unit,
    onExplainRoll: (RollLogEntity) -> Unit,
    onDismissRollExplanation: () -> Unit,
    onOpenMochila: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pc = state.playerCharacter
    val sheet = state.playerSheet
    if (pc == null || sheet == null) {
        EmptyChronicledState(
            icon = { Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = "Nenhuma Ficha Ativa",
            tip = "Inicie uma crônica na aba Mesa para gerar sua ficha completa.",
            modifier = modifier.padding(16.dp),
        )
        return
    }

    var selectedSubTab by remember { mutableIntStateOf(0) }
    var showQuickAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TabRow(selectedTabIndex = selectedSubTab) {
            Tab(
                selected = selectedSubTab == 0,
                onClick = { selectedSubTab = 0 },
                text = { Text("Atributos") },
                modifier = Modifier.testTag("ficha_tab_atributos"),
            )
            Tab(
                selected = selectedSubTab == 1,
                onClick = { selectedSubTab = 1 },
                text = { Text("Inventário") },
                modifier = Modifier.testTag("ficha_tab_inventario"),
            )
            Tab(
                selected = selectedSubTab == 2,
                onClick = { selectedSubTab = 2 },
                text = { Text("Rolagens") },
                modifier = Modifier.testTag("ficha_tab_rolagens"),
            )
        }

        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (selectedSubTab) {
                    0 -> {
                        item {
                            GrimorioCard(highlighted = true, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                GrimorioSectionHeader(
                                    title = pc.name,
                                    subtitle = "${pc.archetypeOrClass} • Nível ${pc.level} • ${state.activeRuleset.name}",
                                    trailing = {
                                        StatusPill(text = "CA ${pc.defenseAc}", contentColor = BurnishedGold)
                                    },
                                )
                                Spacer(Modifier.height(10.dp))
                                StatProgressBar(
                                    label = "Pontos de Vida (PV)",
                                    current = pc.hpCurrent,
                                    max = pc.hpMax,
                                    barColor = ArcaneEmerald,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                    OutlinedButton(onClick = { onAdjustHp(-1) }, modifier = Modifier.weight(1f)) { Text("-1 PV") }
                                    OutlinedButton(onClick = { onAdjustHp(+1) }, modifier = Modifier.weight(1f)) { Text("+1 PV") }
                                }
                                Spacer(Modifier.height(10.dp))
                                StatProgressBar(
                                    label = "Estresse",
                                    current = pc.stressCurrent,
                                    max = pc.stressMax,
                                    barColor = WarningOchre,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                    OutlinedButton(onClick = { onAdjustStress(-1) }, modifier = Modifier.weight(1f)) { Text("-1 Estresse") }
                                    OutlinedButton(onClick = { onAdjustStress(+1) }, modifier = Modifier.weight(1f)) { Text("+1 Estresse") }
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Bolsa: ${state.purse.formatPtBr()}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    TextButton(onClick = onOpenMochila, modifier = Modifier.testTag("ficha_open_mochila_btn")) {
                                        Icon(Icons.Filled.Backpack, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Abrir Mochila")
                                    }
                                }
                            }
                        }

                        item {
                            GrimorioCard {
                                SectionHeader("Atributos (toque para rolar)", Icons.Filled.Casino)
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    state.activeRuleset.attributes.forEach { attr ->
                                        val score = sheet.attributes[attr.code] ?: attr.defaultValue
                                        val modStr = rulesExplainer.formatAttributeModifier(score)
                                        FilterChip(
                                            selected = false,
                                            onClick = { onRollSkillOrAttr("Teste de ${attr.name}", attr.code, null) },
                                            label = { Text("${attr.code}: $score ($modStr)") },
                                            modifier = Modifier.testTag("ficha_attr_${attr.code.lowercase()}"),
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            GrimorioCard {
                                SectionHeader("Perícias (toque para rolar)", Icons.Filled.Shield)
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    state.activeRuleset.skills.forEach { skill ->
                                        val isProf = sheet.proficientSkills.any { it.equals(skill.id, ignoreCase = true) }
                                        FilterChip(
                                            selected = isProf,
                                            onClick = { onRollSkillOrAttr(skill.name, skill.attribute, skill.id) },
                                            label = { Text("${skill.name} (${skill.attribute})${if (isProf) " ★" else ""}") },
                                        )
                                    }
                                }
                            }
                        }

                        if (sheet.wounds.isNotEmpty() || sheet.conditions.isNotEmpty()) {
                            item {
                                GrimorioCard {
                                    Text(
                                        text = "Ferimentos & Condições",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = WaxCrimson,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    sheet.wounds.forEach { w ->
                                        Text("• ${w.severity.labelPtBr}: ${w.label}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (sheet.conditions.isNotEmpty()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Condições: ${sheet.conditions.joinToString(", ")}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = WarningOchre,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        item {
                            GrimorioCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Resumo do Inventário", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                        state.encumbrance?.let { enc ->
                                            Text(
                                                text = "Carga: ${String.format(Locale.US, "%.1f", enc.totalWeight)}/${String.format(Locale.US, "%.0f", enc.maxWeight)} kg • ${String.format(Locale.US, "%.1f", enc.carriedSlots)}/${enc.maxSlots} slots",
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(onClick = { showQuickAddDialog = true }) {
                                            Icon(Icons.Filled.Add, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Item")
                                        }
                                        Button(onClick = onOpenMochila) { Text("Mochila") }
                                    }
                                }
                            }
                        }

                        items(state.inventory, key = { it.id }) { item ->
                            GrimorioCard(highlighted = item.isEquipped) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${item.name} ×${item.quantity}", style = MaterialTheme.typography.titleSmall)
                                        if (item.description.isNotBlank()) {
                                            Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    OutlinedButton(onClick = { onAdjustQty(item, -1) }, modifier = Modifier.padding(end = 4.dp)) { Text("-1") }
                                    OutlinedButton(onClick = { onToggleEquip(item) }) {
                                        Text(if (item.isEquipped) "Guardar" else "Equipar")
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        item {
                            Text(
                                text = "Toque em qualquer rolagem para ver a matemática completa do RulesEngine.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (state.rollLogs.isEmpty()) {
                            item {
                                EmptyChronicledState(
                                    icon = { Icon(Icons.Filled.Casino, contentDescription = null, tint = BurnishedGold) },
                                    title = "Nenhuma Rolagem Registrada",
                                    tip = "As rolagens de testes da campanha aparecerão aqui com detalhamento completo.",
                                )
                            }
                        } else {
                            items(state.rollLogs, key = { it.id }) { log ->
                                val statusColor = when (log.success) {
                                    true -> ArcaneEmerald
                                    false -> WaxCrimson
                                    null -> BurnishedGold
                                }
                                GrimorioCard(
                                    modifier = Modifier
                                        .clickable { onExplainRoll(log) }
                                        .testTag("ficha_roll_log_${log.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = log.reason.ifBlank { "Teste ${log.kind}" },
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = "Turno ${log.turnIndex} • ${log.expression} • Dados: ${log.individualRollsJson}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "${log.total}",
                                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                                color = statusColor,
                                            )
                                            log.dc?.let {
                                                Text("CD $it", style = MaterialTheme.typography.labelSmall, color = statusColor)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    state.selectedRollExplanation?.let { exp ->
        AlertDialog(
            onDismissRequest = onDismissRollExplanation,
            title = { Text(exp.title, color = MaterialTheme.colorScheme.primary) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("ficha_roll_explanation_dialog"),
                ) {
                    Text(
                        text = "${exp.expression} → Dados ${exp.diceValuesText} • Total = ${exp.finalTotal}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    exp.naturalHighlight?.let { nat ->
                        StatusPill(text = nat, contentColor = BurnishedGold)
                    }
                    exp.verdictText?.let { verdict ->
                        Text(
                            text = "${exp.dcText ?: ""}: $verdict",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (verdict.startsWith("SUCESSO")) ArcaneEmerald else WaxCrimson,
                        )
                    }
                    exp.steps.forEach { step ->
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(step.label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                Text(step.deltaText, style = MaterialTheme.typography.labelMedium, color = BurnishedGold)
                            }
                            Text(step.formula, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissRollExplanation) { Text("Fechar") }
            },
        )
    }

    if (showQuickAddDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var qty by remember { mutableStateOf("1") }
        var weight by remember { mutableStateOf("0.5") }
        AlertDialog(
            onDismissRequest = { showQuickAddDialog = false },
            title = { Text("Adicionar Item Rápido") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nome") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Descrição") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = qty, onValueChange = { qty = it.filter(Char::isDigit) }, label = { Text("Qtd") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = weight, onValueChange = { weight = it }, label = { Text("Peso kg") }, modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onAddItem(name, desc, qty.toIntOrNull() ?: 1, weight.replace(",", ".").toDoubleOrNull() ?: 0.5)
                        showQuickAddDialog = false
                    },
                ) { Text("Adicionar") }
            },
            dismissButton = {
                TextButton(onClick = { showQuickAddDialog = false }) { Text("Cancelar") }
            },
        )
    }
}
