package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.dice.AdvantageMode
import com.example.domain.dice.DiceEngine
import com.example.domain.rules.RuleModuleFlag
import com.example.domain.rules.RulesEngine
import com.example.domain.rules.RulesExplainer
import com.example.ui.GrimorioUiState
import com.example.ui.components.GrimorioCard
import com.example.ui.components.GrimorioDivider
import com.example.ui.components.GrimorioSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.ArcaneEmerald
import com.example.ui.theme.WaxCrimson

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SistemaScreen(
    state: GrimorioUiState,
    rulesExplainer: RulesExplainer,
    diceEngine: DiceEngine,
    onActivateRuleset: (String) -> Unit,
    onToggleRuleModule: (RuleModuleFlag) -> Unit,
    onImportRulesetClick: () -> Unit,
    onOpenMestreHouseRules: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeCampaign = state.activeCampaign
    var searchQuery by remember { mutableStateOf("") }
    var sandboxSkillId by remember {
        mutableStateOf(state.activeRuleset.skills.firstOrNull()?.id ?: "percepcao")
    }
    var sandboxDc by remember { mutableStateOf(15) }
    var sandboxAdv by remember { mutableStateOf(AdvantageMode.NORMAL) }
    var sandboxResultText by remember { mutableStateOf<String?>(null) }

    val dcScale = remember { rulesExplainer.buildDcScaleTable() }
    val topics = remember(state.activeRuleset, state.enabledModules, activeCampaign?.houseRules, searchQuery) {
        rulesExplainer.lookupRule(
            query = searchQuery,
            ruleset = state.activeRuleset,
            enabledModules = state.enabledModules,
            houseRules = activeCampaign?.houseRules.orEmpty(),
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                GrimorioSectionHeader(
                    title = "Sistema & Transparência de Regras",
                    subtitle = "Todas as fórmulas e números vêm diretamente do código e do pacote ativo (${state.activeRuleset.name})",
                )
            }

            // Active Ruleset & Import
            item {
                GrimorioCard(highlighted = true, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.activeRuleset.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "v${state.activeRuleset.version} • ${state.activeRuleset.description}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.rulesetPacks.forEach { pack ->
                            FilterChip(
                                selected = pack.id == activeCampaign?.rulesetPackId,
                                onClick = { if (activeCampaign != null) onActivateRuleset(pack.id) },
                                label = { Text(pack.name) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onImportRulesetClick, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Importar JSON")
                        }
                        if (activeCampaign != null) {
                            OutlinedButton(onClick = onOpenMestreHouseRules, modifier = Modifier.weight(1f)) {
                                Text("Regras da Casa")
                            }
                        }
                    }
                }
            }

            // Interactive Module Simulator & Toggle
            if (activeCampaign != null) {
                item {
                    GrimorioCard {
                        Text(
                            text = "Módulos Ativos & Simulador de Impacto",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Alternar um módulo atualiza os cálculos imediatamente e registra a decisão em Mundo → Decisões.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        RuleModuleFlag.entries.forEach { flag ->
                            val enabled = flag.id in state.enabledModules
                            val previewIfToggled = rulesExplainer.simulateModuleToggle(
                                module = flag,
                                enabledAfterToggle = !enabled,
                                ruleset = state.activeRuleset,
                            )
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = flag.labelPtBr,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "Se ${if (enabled) "desligar" else "ligar"}: ${previewIfToggled.impactSummaryPtBr}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = enabled,
                                        onCheckedChange = { onToggleRuleModule(flag) },
                                        modifier = Modifier.testTag("sistema_module_switch_${flag.id}"),
                                    )
                                }
                                if (flag != RuleModuleFlag.STRESS) {
                                    GrimorioDivider()
                                }
                            }
                        }
                    }
                }
            }

            // DC 5..30 Reference Table
            item {
                GrimorioCard {
                    Text(
                        text = "Escala Oficial de Dificuldade (CD 5–30)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(6.dp))
                    dcScale.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            StatusPill(
                                text = "CD ${entry.dc}",
                                contentColor = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.labelPtBr,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                )
                                Text(
                                    text = entry.examplePtBr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Test Roll Sandbox
            item {
                GrimorioCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(
                        text = "Laboratório: Testar Rolagem (sem gastar turno)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Simula a matemática real do RulesEngine com os atributos da sua ficha atual.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.activeRuleset.skills.take(8).forEach { skill ->
                            FilterChip(
                                selected = sandboxSkillId == skill.id,
                                onClick = { sandboxSkillId = skill.id },
                                label = { Text("${skill.name} (${skill.attribute})") },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(10, 12, 15, 18, 20).forEach { dc ->
                            FilterChip(
                                selected = sandboxDc == dc,
                                onClick = { sandboxDc = dc },
                                label = { Text("CD $dc") },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AdvantageMode.entries.forEach { adv ->
                            FilterChip(
                                selected = sandboxAdv == adv,
                                onClick = { sandboxAdv = adv },
                                label = { Text(adv.labelPtBr) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val sheet = state.playerSheet
                            val skill = state.activeRuleset.skills.firstOrNull { it.id == sandboxSkillId }
                            val stat = skill?.attribute ?: "FOR"
                            val engine = RulesEngine(state.activeRuleset, state.enabledModules, diceEngine)
                            val roll = if (sheet != null) {
                                val res = engine.rollCheck(sheet, stat, sandboxSkillId, sandboxDc, sandboxAdv)
                                "Dados ${res.rollResult.outcomes.map { it.value }} + Mod ${res.modifierApplied} = ${res.rollResult.total} vs CD $sandboxDc → " +
                                    if (res.success == true) "SUCESSO" else "FALHA"
                            } else {
                                val raw = diceEngine.roll("1d20", sandboxAdv)
                                "Sem ficha ativa: 1d20 ${raw.outcomes.map { it.value }} = ${raw.total} vs CD $sandboxDc → " +
                                    if (raw.total >= sandboxDc) "SUCESSO" else "FALHA"
                            }
                            sandboxResultText = roll
                        },
                        modifier = Modifier.fillMaxWidth().testTag("sistema_sandbox_roll_btn"),
                    ) {
                        Icon(Icons.Filled.Casino, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Testar rolagem")
                    }
                    sandboxResultText?.let { res ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = res,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (res.contains("SUCESSO")) ArcaneEmerald else WaxCrimson,
                            modifier = Modifier.testTag("sistema_sandbox_result"),
                        )
                    }
                }
            }

            // Searchable Glossary
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Buscar regra no glossário (ou use /regra <termo> na Mesa)") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("sistema_glossary_search"),
                )
            }

            items(topics, key = { it.id }) { topic ->
                GrimorioCard {
                    StatusPill(text = topic.category, contentColor = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = topic.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = topic.shortFormula,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = topic.detailPtBr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Exemplo: ${topic.tableExamplePtBr}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
