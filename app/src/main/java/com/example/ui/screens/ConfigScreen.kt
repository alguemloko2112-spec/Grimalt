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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.prefs.CostTier
import com.example.domain.llm.ProviderType
import com.example.ui.GrimorioUiState
import com.example.ui.components.EmptyChronicledState
import com.example.ui.components.GrimorioCard
import com.example.ui.components.GrimorioSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.ArcaneEmerald
import com.example.ui.theme.BurnishedGold
import com.example.ui.theme.WaxCrimson
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConfigScreen(
    state: GrimorioUiState,
    onSaveKey: (ProviderType, String, String, Boolean, String, String, Int, Int) -> Unit,
    onDeleteKey: (String) -> Unit,
    onToggleKey: (String, Boolean) -> Unit,
    onUpdatePriorities: (String, Int, Int) -> Unit,
    onUpdateModel: (String, String) -> Unit,
    onUpdateCostTier: (CostTier) -> Unit,
    onToggleAutoRoll: (Boolean) -> Unit,
    onChangeWordLimit: (Int) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleHighContrast: (Boolean) -> Unit,
    onChangeFontScale: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddKeyDialog by remember { mutableStateOf(false) }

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
                    title = "Configurações & Chaves de IA",
                    subtitle = "Chaves protegidas pelo Android Keystore • Failover automático",
                    trailing = {
                        Button(
                            onClick = { showAddKeyDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("add_provider_key_btn"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Chave")
                        }
                    },
                )
            }

            if (state.providerKeys.isEmpty()) {
                item {
                    EmptyChronicledState(
                        icon = { Icon(Icons.Filled.Key, contentDescription = null, tint = BurnishedGold) },
                        title = "Nenhuma Chave Cadastrada",
                        tip = "Toque em + Chave para adicionar OpenAI, Gemini, Claude, Groq, OpenRouter ou endpoint local.",
                    )
                }
            } else {
                items(state.providerKeys, key = { it.id }) { key ->
                    val type = runCatching { ProviderType.valueOf(key.providerType) }.getOrNull()
                    GrimorioCard(highlighted = key.isEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(key.label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = "${type?.displayName ?: key.providerType} • ${key.defaultModelId}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Prioridade Narração: ${key.narrationPriority} • Manutenção: ${key.maintenancePriority}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            Switch(
                                checked = key.isEnabled,
                                onCheckedChange = { onToggleKey(key.id, it) },
                            )
                            IconButton(
                                onClick = { onDeleteKey(key.id) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remover chave ${key.label}", tint = WaxCrimson)
                            }
                        }
                    }
                }
            }

            // Budget & Narration preferences
            item {
                GrimorioCard {
                    Text("Orçamento de Contexto & Mesa", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CostTier.entries.forEach { tier ->
                            FilterChip(
                                selected = state.preferences.costTier == tier,
                                onClick = { onUpdateCostTier(tier) },
                                label = { Text("${tier.labelPtBr} (${tier.inputBudgetTokens} tok)") },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Rolar dados automaticamente", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Se desligado, a bandeja pausa para você tocar e rolar em código.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = state.preferences.autoRollDice, onCheckedChange = onToggleAutoRoll)
                    }

                    Spacer(Modifier.height(8.dp))
                    var wordSlider by remember(state.preferences.narrationWordLimit) {
                        mutableFloatStateOf(state.preferences.narrationWordLimit.toFloat())
                    }
                    Text(
                        text = "Limite de palavras por turno: ${wordSlider.roundToInt()}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Slider(
                        value = wordSlider,
                        onValueChange = { wordSlider = it },
                        onValueChangeFinished = { onChangeWordLimit(wordSlider.roundToInt()) },
                        valueRange = 80f..400f,
                        steps = 7,
                    )
                }
            }

            // Accessibility
            item {
                GrimorioCard {
                    Text("Acessibilidade & Leitura", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Vibração tátil ao rolar dados", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = state.preferences.hapticsEnabled, onCheckedChange = onToggleHaptics)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Modo Alto Contraste", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = state.preferences.highContrast, onCheckedChange = onToggleHighContrast)
                    }
                    var fontSlider by remember(state.preferences.fontScaleMultiplier) {
                        mutableFloatStateOf(state.preferences.fontScaleMultiplier)
                    }
                    Text(
                        text = "Escala de fonte: ${String.format(Locale.US, "%.2f", fontSlider)}x",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Slider(
                        value = fontSlider,
                        onValueChange = { fontSlider = it },
                        onValueChangeFinished = { onChangeFontScale(fontSlider) },
                        valueRange = 0.90f..1.35f,
                    )
                }
            }

            // Recent LLM Call Logs
            if (state.callLogs.isNotEmpty()) {
                item {
                    GrimorioCard {
                        Text("Últimas Chamadas de IA (${state.callLogs.size})", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(6.dp))
                        state.callLogs.take(8).forEach { log ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${log.taskRole} • ${log.modelId} (${log.latencyMs}ms)",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                val isOk = log.status == "SUCCESS"
                                val tokens = (log.promptTokensActual + log.completionTokensActual)
                                    .takeIf { it > 0 } ?: log.promptTokensEstimated
                                StatusPill(
                                    text = if (isOk) "$tokens tok" else "Erro",
                                    contentColor = if (isOk) ArcaneEmerald else WaxCrimson,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddKeyDialog) {
        AddProviderKeyDialog(
            onDismiss = { showAddKeyDialog = false },
            onSave = { type, label, url, allowHttp, key, model, narPrio, maintPrio ->
                onSaveKey(type, label, url, allowHttp, key, model, narPrio, maintPrio)
                showAddKeyDialog = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddProviderKeyDialog(
    onDismiss: () -> Unit,
    onSave: (ProviderType, String, String, Boolean, String, String, Int, Int) -> Unit,
) {
    var selectedType by remember { mutableStateOf(ProviderType.GEMINI) }
    var label by remember { mutableStateOf("Minha Chave ${selectedType.displayName}") }
    var baseUrl by remember { mutableStateOf(selectedType.defaultBaseUrl) }
    var modelId by remember { mutableStateOf(selectedType.defaultNarrationModel) }
    var apiKey by remember { mutableStateOf("") }
    var allowLocalHttp by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nova Chave de Provedor") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ProviderType.entries.forEach { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = {
                                selectedType = t
                                label = "Chave ${t.displayName}"
                                baseUrl = t.defaultBaseUrl
                                modelId = t.defaultNarrationModel
                            },
                            label = { Text(t.displayName, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Apelido") }, singleLine = true)
                OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text("Modelo") }, singleLine = true)
                OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Endpoint URL") }, singleLine = true)
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.testTag("provider_api_key_input"),
                )
                if (selectedType == ProviderType.OPENAI_COMPATIBLE) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowLocalHttp, onCheckedChange = { allowLocalHttp = it })
                        Text("Permitir HTTP local (localhost/LAN)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = label.isNotBlank() && (apiKey.isNotBlank() || selectedType == ProviderType.OPENAI_COMPATIBLE),
                onClick = {
                    onSave(selectedType, label.trim(), baseUrl.trim(), allowLocalHttp, apiKey.trim(), modelId.trim(), 1, 2)
                },
                modifier = Modifier.testTag("save_provider_key_confirm_btn"),
            ) { Text("Salvar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
