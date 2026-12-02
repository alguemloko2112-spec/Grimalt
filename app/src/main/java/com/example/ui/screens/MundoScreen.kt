package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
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
import androidx.compose.ui.unit.dp
import com.example.data.db.entities.GameEntityRecord
import com.example.ui.GrimorioUiState
import com.example.ui.components.EmptyChronicledState
import com.example.ui.components.GrimorioCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.ArcaneEmerald
import com.example.ui.theme.BurnishedGold
import com.example.ui.theme.WarningOchre
import com.example.ui.theme.WaxCrimson

@Composable
fun MundoScreen(
    state: GrimorioUiState,
    onTogglePinEntity: (GameEntityRecord) -> Unit,
    onSaveNote: (title: String, content: String, existingId: String?, pinned: Boolean) -> Unit,
    onDeleteNote: (String) -> Unit,
    onOpenSistema: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.activeCampaign == null) {
        EmptyChronicledState(
            icon = { Icon(Icons.Filled.Explore, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = "Mundo Inexplorado",
            tip = "Inicie uma crônica na aba Mesa para acompanhar diário, NPCs, relógios e decisões.",
            modifier = modifier.padding(16.dp),
        )
        return
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var showNoteDialog by remember { mutableStateOf(false) }

    val decisionEvents = remember(state.campaignEvents) {
        state.campaignEvents
            .filter { it.eventType == "RULE_DECISION" || it.eventType == "COHERENCE_AUDIT" }
            .sortedByDescending { it.createdAtEpochMs }
    }
    val visibleClocks = remember(state.clocks) {
        state.clocks.filter { !it.visibility.equals("DM_ONLY", ignoreCase = true) }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Diário") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("NPCs & Locais") })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Relógios") })
            Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Notas") })
            Tab(
                selected = selectedTab == 4,
                onClick = { selectedTab = 4 },
                text = { Text("Decisões") },
                modifier = Modifier.testTag("mundo_tab_decisoes"),
            )
        }

        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (selectedTab) {
                    0 -> {
                        if (state.summaries.isNotEmpty()) {
                            items(state.summaries, key = { it.id }) { sum ->
                                GrimorioCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                    StatusPill(text = "${sum.tier} • Turnos ${sum.fromTurnIndex}–${sum.toTurnIndex}", contentColor = BurnishedGold)
                                    Spacer(Modifier.height(6.dp))
                                    Text(sum.content, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        if (state.playerKnownFacts.isEmpty()) {
                            item {
                                EmptyChronicledState(
                                    icon = { Icon(Icons.Filled.Explore, contentDescription = null, tint = BurnishedGold) },
                                    title = "Diário Vazio",
                                    tip = "Fatos conhecidos pelo jogador são registrados automaticamente durante a aventura.",
                                )
                            }
                        } else {
                            items(state.playerKnownFacts, key = { it.id }) { fact ->
                                GrimorioCard {
                                    Text(
                                        text = "${fact.subject} — ${fact.predicate}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = fact.objectValue,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        if (state.entities.isEmpty()) {
                            item {
                                EmptyChronicledState(
                                    icon = { Icon(Icons.Filled.Explore, contentDescription = null, tint = BurnishedGold) },
                                    title = "Nenhum NPC ou Local Registrado",
                                    tip = "Personagens e lugares encontrados pelo caminho surgem aqui com ficha viva.",
                                )
                            }
                        } else {
                            items(state.entities, key = { it.id }) { entity ->
                                GrimorioCard(highlighted = entity.isPinned) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(entity.name, style = MaterialTheme.typography.titleMedium)
                                                StatusPill(
                                                    text = if (entity.isAlive) entity.kind else "MORTO",
                                                    contentColor = if (entity.isAlive) ArcaneEmerald else WaxCrimson,
                                                )
                                            }
                                            if (entity.cardJson.isNotBlank()) {
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = entity.cardJson,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { onTogglePinEntity(entity) },
                                            modifier = Modifier.minimumInteractiveComponentSize(),
                                        ) {
                                            Icon(
                                                Icons.Filled.PushPin,
                                                contentDescription = if (entity.isPinned) "Desafixar ${entity.name}" else "Fixar ${entity.name}",
                                                tint = if (entity.isPinned) BurnishedGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        if (visibleClocks.isEmpty()) {
                            item {
                                EmptyChronicledState(
                                    icon = { Icon(Icons.Filled.Schedule, contentDescription = null, tint = WarningOchre) },
                                    title = "Nenhum Relógio Visível",
                                    tip = "Relógios públicos de ameaças e objetivos aparecem aqui.",
                                )
                            }
                        } else {
                            items(visibleClocks, key = { it.id }) { clk ->
                                val ratio = (clk.currentSegments.toFloat() / clk.maxSegments.coerceAtLeast(1)).coerceIn(0f, 1f)
                                GrimorioCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(clk.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                        StatusPill(text = "${clk.currentSegments}/${clk.maxSegments}", contentColor = WarningOchre)
                                    }
                                    if (clk.description.isNotBlank()) {
                                        Text(clk.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }

                    3 -> {
                        item {
                            Button(
                                onClick = { showNoteDialog = true },
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Nova Nota do Jogador")
                            }
                        }
                        items(state.playerNotes, key = { it.id }) { note ->
                            GrimorioCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(note.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                        Text(note.content, style = MaterialTheme.typography.bodySmall)
                                    }
                                    IconButton(onClick = { onDeleteNote(note.id) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Apagar nota", tint = WaxCrimson)
                                    }
                                }
                            }
                        }
                    }

                    4 -> {
                        item {
                            GrimorioCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Decisões de Sistema & Auditoria", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                        Text(
                                            text = "Histórico de trocas de sistema, módulos ligados/desligados e verificações de coerência.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    TextButton(onClick = onOpenSistema) { Text("Sistema") }
                                }
                            }
                        }
                        if (decisionEvents.isEmpty()) {
                            item {
                                EmptyChronicledState(
                                    icon = { Icon(Icons.Filled.Gavel, contentDescription = null, tint = BurnishedGold) },
                                    title = "Sem Decisões Registradas",
                                    tip = "Alterações de módulos em Sistema & Regras ou auditorias ficam gravadas aqui.",
                                )
                            }
                        } else {
                            items(decisionEvents, key = { it.id }) { ev ->
                                GrimorioCard {
                                    StatusPill(
                                        text = if (ev.eventType == "RULE_DECISION") "Regra / Módulo" else "Auditoria",
                                        contentColor = if (ev.eventType == "RULE_DECISION") BurnishedGold else WarningOchre,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = ev.searchableText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "Turno ${ev.turnIndex}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNoteDialog) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("Nova Nota") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") }, singleLine = true)
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Anotação") }, minLines = 3)
                }
            },
            confirmButton = {
                Button(
                    enabled = body.isNotBlank(),
                    onClick = {
                        onSaveNote(title, body, null, false)
                        showNoteDialog = false
                    },
                ) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) { Text("Cancelar") }
            },
        )
    }
}
