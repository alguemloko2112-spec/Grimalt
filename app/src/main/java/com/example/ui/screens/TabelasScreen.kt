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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.domain.random.AntiRepeatMode
import com.example.domain.random.RandomTableCategory
import com.example.domain.random.RandomTableCodec
import com.example.domain.random.RandomTableEntry
import com.example.domain.random.TableDieType
import com.example.ui.GrimorioUiState
import com.example.ui.components.GrimorioCard
import com.example.ui.components.GrimorioSectionHeader
import com.example.ui.components.StatusPill
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TabelasScreen(
    state: GrimorioUiState,
    onDrawFromTable: (String) -> Unit,
    onCustomizeBuiltIn: (String) -> Unit,
    onRestoreDefault: (String) -> Unit,
    onCreateTable: (
        title: String,
        category: RandomTableCategory,
        cultureOrBiome: String,
        scopeToActiveCampaign: Boolean,
        dieType: TableDieType,
        entries: List<RandomTableEntry>,
    ) -> Unit,
    onDuplicateTable: (String) -> Unit,
    onSaveTable: (RandomTableEntity) -> Unit,
    onUpdateTableConfig: (String, TableDieType, AntiRepeatMode, Int) -> Unit,
    onClearHistory: (String) -> Unit,
    onDeleteTable: (String) -> Unit,
    onImportCsvClick: () -> Unit,
    onImportJsonClick: () -> Unit,
    onExportCsv: (String) -> Unit,
    onExportJson: (String) -> Unit,
    onGenerateWithAi: (
        targetTableId: String,
        category: RandomTableCategory,
        cultureOrBiome: String,
        themeHint: String,
        count: Int,
    ) -> Unit,
    onAcceptAiDraft: (List<RandomTableEntry>) -> Unit,
    onDismissAiDraft: () -> Unit,
    onInjectIntoNextAction: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedCategory by remember { mutableStateOf<RandomTableCategory?>(null) }
    var selectedBiome by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingTableId by remember { mutableStateOf<String?>(null) }
    var historyTableId by remember { mutableStateOf<String?>(null) }
    var aiGenTargetTable by remember { mutableStateOf<RandomTableEntity?>(null) }

    val availableBiomes = remember(state.randomTables) {
        state.randomTables.map { it.cultureOrBiome }.distinct().sorted()
    }
    val filteredTables = remember(state.randomTables, selectedCategory, selectedBiome) {
        state.randomTables.filter { tbl ->
            val catOk = selectedCategory == null || tbl.category == selectedCategory!!.name
            val bioOk = selectedBiome == null || tbl.cultureOrBiome.equals(selectedBiome, ignoreCase = true)
            catOk && bioOk
        }
    }
    val editingTable = state.randomTables.firstOrNull { it.id == editingTableId }
    val historyTable = state.randomTables.firstOrNull { it.id == historyTableId }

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
                    title = "Tabelas Aleatórias",
                    subtitle = "Embutidas somente leitura (crie cópia personalizável) + tabelas globais ou da campanha",
                    trailing = {
                        Button(
                            onClick = { showCreateDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tabelas_create_btn"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Nova")
                        }
                    },
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onImportCsvClick, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Importar CSV")
                    }
                    OutlinedButton(onClick = onImportJsonClick, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Importar JSON")
                    }
                }
            }

            if (state.lastTableDraw != null) {
                val draw = state.lastTableDraw
                item {
                    GrimorioCard(
                        highlighted = true,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.testTag("tabelas_last_draw_card"),
                    ) {
                        Text(
                            text = "${draw.tableTitle} • ${draw.dieLabel}${draw.rolledNumber?.let { " = $it" } ?: ""}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = draw.entry,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (state.activeCampaign != null) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = { onInjectIntoNextAction(draw.entry) }) {
                                Text("Anexar à próxima ação na Mesa")
                            }
                        }
                    }
                }
            }

            // Category + Biome Filters
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("Todas Categorias") },
                        )
                        RandomTableCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                                label = { Text(cat.labelPtBr) },
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selectedBiome == null,
                            onClick = { selectedBiome = null },
                            label = { Text("Todos Biomas/Culturas") },
                        )
                        availableBiomes.forEach { bio ->
                            FilterChip(
                                selected = selectedBiome == bio,
                                onClick = { selectedBiome = if (selectedBiome == bio) null else bio },
                                label = { Text(bio) },
                            )
                        }
                    }
                }
            }

            items(filteredTables, key = { it.id }) { table ->
                val cat = runCatching { RandomTableCategory.valueOf(table.category) }
                    .getOrDefault(RandomTableCategory.RANDOM_EVENT)
                val entries = remember(table.entriesJson, table.id) {
                    RandomTableCodec.parseEntries(table.entriesJson, table.id)
                }
                val history = remember(table.recentlyUsedJson) {
                    RandomTableCodec.parseHistory(table.recentlyUsedJson)
                }
                val mode = AntiRepeatMode.fromRaw(table.antiRepeatMode)
                val activeCount = entries.count { it.active && !it.banned }

                GrimorioCard(modifier = Modifier.testTag("tabela_card_${table.id}")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = table.title.ifBlank { "${cat.labelPtBr} — ${table.cultureOrBiome}" },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "${cat.labelPtBr} • ${table.cultureOrBiome} • Dado ${table.dieType} • $activeCount/${entries.size} ativas",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            text = when {
                                table.isBuiltIn -> "Embutida"
                                table.campaignId != null -> "Campanha"
                                else -> "Global"
                            },
                            contentColor = if (table.isBuiltIn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        )
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Anti-repetição: ${mode.labelPtBr}" +
                            (if (mode == AntiRepeatMode.LAST_N) " (${table.antiRepeatWindow})" else "") +
                            " • Histórico recente: ${history.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Button(
                            onClick = { onDrawFromTable(table.id) },
                            modifier = Modifier.testTag("tabela_draw_${table.id}"),
                        ) {
                            Icon(Icons.Filled.Casino, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Sortear")
                        }

                        if (table.isBuiltIn) {
                            OutlinedButton(
                                onClick = { onCustomizeBuiltIn(table.id) },
                                modifier = Modifier.testTag("tabela_customize_${table.id}"),
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Personalizar cópia")
                            }
                        } else {
                            OutlinedButton(
                                onClick = { editingTableId = table.id },
                                modifier = Modifier.testTag("tabela_edit_${table.id}"),
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Editar")
                            }
                            OutlinedButton(
                                onClick = { aiGenTargetTable = table },
                                modifier = Modifier.testTag("tabela_ai_gen_${table.id}"),
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Gerar +IA")
                            }
                            OutlinedButton(onClick = { onDuplicateTable(table.id) }) {
                                Text("Duplicar")
                            }
                            if (table.sourceTemplateId != null) {
                                OutlinedButton(onClick = { onRestoreDefault(table.id) }) {
                                    Icon(Icons.Filled.Restore, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Restaurar padrão")
                                }
                            }
                        }

                        OutlinedButton(onClick = { historyTableId = table.id }) {
                            Icon(Icons.Filled.History, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Histórico")
                        }
                        OutlinedButton(onClick = { onExportCsv(table.id) }) {
                            Icon(Icons.Filled.Download, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("CSV")
                        }
                        OutlinedButton(onClick = { onExportJson(table.id) }) {
                            Text("JSON")
                        }
                        if (!table.isBuiltIn) {
                            IconButton(
                                onClick = { onDeleteTable(table.id) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Apagar tabela ${table.title}",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showCreateDialog) {
        CreateTableDialog(
            hasActiveCampaign = state.activeCampaign != null,
            onDismiss = { showCreateDialog = false },
            onCreate = { title, cat, biome, scoped, die, entries ->
                onCreateTable(title, cat, biome, scoped, die, entries)
                showCreateDialog = false
            },
        )
    }

    if (editingTable != null) {
        EditTableEntriesDialog(
            table = editingTable,
            onDismiss = { editingTableId = null },
            onSave = { updated ->
                onSaveTable(updated)
                editingTableId = null
            },
        )
    }

    if (historyTable != null) {
        TableHistoryAndConfigDialog(
            table = historyTable,
            onDismiss = { historyTableId = null },
            onSaveConfig = { die, mode, window ->
                onUpdateTableConfig(historyTable.id, die, mode, window)
            },
            onClearHistory = {
                onClearHistory(historyTable.id)
            },
        )
    }

    aiGenTargetTable?.let { tbl ->
        AiGenerateTableDialog(
            table = tbl,
            isLoading = state.isGeneratingTableWithAi,
            onDismiss = { aiGenTargetTable = null },
            onGenerate = { hint, count ->
                val cat = runCatching { RandomTableCategory.valueOf(tbl.category) }
                    .getOrDefault(RandomTableCategory.RANDOM_EVENT)
                onGenerateWithAi(tbl.id, cat, tbl.cultureOrBiome, hint, count)
                aiGenTargetTable = null
            },
        )
    }

    val draftEntries = state.aiTableDraftEntries
    if (draftEntries != null) {
        AiDraftReviewDialog(
            entries = draftEntries,
            onDismiss = onDismissAiDraft,
            onAccept = onAcceptAiDraft,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateTableDialog(
    hasActiveCampaign: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, RandomTableCategory, String, Boolean, TableDieType, List<RandomTableEntry>) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var biome by remember { mutableStateOf("Cidade") }
    var category by remember { mutableStateOf(RandomTableCategory.RANDOM_EVENT) }
    var dieType by remember { mutableStateOf(TableDieType.D20) }
    var scopedToCampaign by remember { mutableStateOf(hasActiveCampaign) }
    var multilineText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nova Tabela Aleatória") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título da tabela") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_table_title_input"),
                )
                OutlinedTextField(
                    value = biome,
                    onValueChange = { biome = it },
                    label = { Text("Cultura ou Bioma (ex: Floresta, Nórdico)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RandomTableCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.labelPtBr, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TableDieType.entries.forEach { d ->
                        FilterChip(
                            selected = dieType == d,
                            onClick = { dieType = d },
                            label = { Text(d.label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                if (hasActiveCampaign) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = scopedToCampaign, onCheckedChange = { scopedToCampaign = it })
                        Spacer(Modifier.width(8.dp))
                        Text("Somente nesta campanha", style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedTextField(
                    value = multilineText,
                    onValueChange = { multilineText = it },
                    label = { Text("Cole várias linhas (1 entrada por linha)") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().testTag("new_table_entries_input"),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && multilineText.isNotBlank(),
                onClick = {
                    val entries = RandomTableCodec.parseMultilineEntries(multilineText)
                    onCreate(title, category, biome, scopedToCampaign, dieType, entries)
                },
                modifier = Modifier.testTag("new_table_save_btn"),
            ) { Text("Criar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun EditTableEntriesDialog(
    table: RandomTableEntity,
    onDismiss: () -> Unit,
    onSave: (RandomTableEntity) -> Unit,
) {
    var title by remember { mutableStateOf(table.title) }
    var biome by remember { mutableStateOf(table.cultureOrBiome) }
    var entries by remember { mutableStateOf(RandomTableCodec.parseEntries(table.entriesJson, table.id)) }
    var newLine by remember { mutableStateOf("") }
    var bulkPaste by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar Tabela (${entries.size} entradas)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = biome,
                    onValueChange = { biome = it },
                    label = { Text("Cultura / Bioma") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newLine,
                        onValueChange = { newLine = it },
                        label = { Text("Nova entrada") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = {
                        if (newLine.isNotBlank()) {
                            entries = entries + RandomTableEntry(id = UUID.randomUUID().toString(), text = newLine.trim())
                            newLine = ""
                        }
                    }) { Text("+") }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = bulkPaste,
                        onValueChange = { bulkPaste = it },
                        label = { Text("Colar lote (várias linhas)") },
                        maxLines = 3,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = {
                        val added = RandomTableCodec.parseMultilineEntries(bulkPaste)
                        if (added.isNotEmpty()) {
                            entries = entries + added
                            bulkPaste = ""
                        }
                    }) { Text("Colar") }
                }

                LazyColumn(
                    modifier = Modifier.height(220.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(entries, key = { it.id }) { item ->
                        GrimorioCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Text(
                                text = item.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.banned || !item.active) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("Peso ${item.weight}", style = MaterialTheme.typography.labelSmall)
                                TextButton(onClick = {
                                    entries = entries.map {
                                        if (it.id == item.id) it.copy(weight = (it.weight % 5) + 1) else it
                                    }
                                }) { Text("Peso+") }
                                IconButton(onClick = {
                                    entries = entries.map {
                                        if (it.id == item.id) it.copy(pinned = !it.pinned) else it
                                    }
                                }) {
                                    Icon(
                                        Icons.Filled.PushPin,
                                        contentDescription = "Fixar",
                                        tint = if (item.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = {
                                    entries = entries.map {
                                        if (it.id == item.id) it.copy(banned = !it.banned) else it
                                    }
                                }) {
                                    Icon(
                                        Icons.Filled.Block,
                                        contentDescription = "Banir",
                                        tint = if (item.banned) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Checkbox(
                                    checked = item.active,
                                    onCheckedChange = { checked ->
                                        entries = entries.map {
                                            if (it.id == item.id) it.copy(active = checked) else it
                                        }
                                    },
                                )
                                IconButton(onClick = {
                                    entries = entries.filterNot { it.id == item.id }
                                }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Remover", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    table.copy(
                        title = title.ifBlank { table.title },
                        cultureOrBiome = biome.ifBlank { "Geral" },
                        entriesJson = RandomTableCodec.encodeEntries(entries),
                    )
                )
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TableHistoryAndConfigDialog(
    table: RandomTableEntity,
    onDismiss: () -> Unit,
    onSaveConfig: (TableDieType, AntiRepeatMode, Int) -> Unit,
    onClearHistory: () -> Unit,
) {
    var dieType by remember { mutableStateOf(TableDieType.fromRaw(table.dieType)) }
    var mode by remember { mutableStateOf(AntiRepeatMode.fromRaw(table.antiRepeatMode)) }
    var windowText by remember { mutableStateOf(table.antiRepeatWindow.toString()) }
    val history = remember(table.recentlyUsedJson) { RandomTableCodec.parseHistory(table.recentlyUsedJson) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dado, Anti-repetição & Histórico") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Dado associado", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TableDieType.entries.forEach { d ->
                        FilterChip(
                            selected = dieType == d,
                            onClick = { dieType = d },
                            label = { Text(d.label) },
                        )
                    }
                }
                Text("Modo Anti-repetição", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AntiRepeatMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.labelPtBr) },
                        )
                    }
                }
                if (mode == AntiRepeatMode.LAST_N) {
                    OutlinedTextField(
                        value = windowText,
                        onValueChange = { windowText = it.filter(Char::isDigit) },
                        label = { Text("Janela das últimas N (efetiva ≤ tamanho − 1)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    text = "Últimos sorteios salvos (${history.size}):",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
                if (history.isEmpty()) {
                    Text("Histórico vazio.", style = MaterialTheme.typography.bodySmall)
                } else {
                    history.reversed().take(6).forEach { entry ->
                        Text("• $entry", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    OutlinedButton(onClick = onClearHistory) {
                        Text("Zerar Histórico")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSaveConfig(dieType, mode, (windowText.toIntOrNull() ?: 5).coerceIn(1, 50))
                onDismiss()
            }) { Text("Aplicar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}

@Composable
private fun AiGenerateTableDialog(
    table: RandomTableEntity,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onGenerate: (themeHint: String, count: Int) -> Unit,
) {
    var hint by remember { mutableStateOf("") }
    var countText by remember { mutableStateOf("8") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gerar entradas com IA (${table.cultureOrBiome})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Usa o modelo econômico configurado (TABLE_GEN). Você revisa cada item antes de salvar na tabela.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = hint,
                    onValueChange = { hint = it },
                    label = { Text("Tema ou foco (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = countText,
                    onValueChange = { countText = it.filter(Char::isDigit) },
                    label = { Text("Quantidade (3–15)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (isLoading) {
                    CircularProgressIndicator()
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isLoading,
                onClick = { onGenerate(hint, (countText.toIntOrNull() ?: 8).coerceIn(3, 15)) },
            ) { Text("Gerar para revisão") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun AiDraftReviewDialog(
    entries: List<RandomTableEntry>,
    onDismiss: () -> Unit,
    onAccept: (List<RandomTableEntry>) -> Unit,
) {
    var selectedIds by remember(entries) { mutableStateOf(entries.map { it.id }.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Revisar entradas geradas (${selectedIds.size}/${entries.size})") },
        text = {
            LazyColumn(
                modifier = Modifier.height(260.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(entries, key = { it.id }) { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Checkbox(
                            checked = item.id in selectedIds,
                            onCheckedChange = { checked ->
                                selectedIds = if (checked) selectedIds + item.id else selectedIds - item.id
                            },
                        )
                        Text(item.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedIds.isNotEmpty(),
                onClick = { onAccept(entries.filter { it.id in selectedIds }) },
            ) { Text("Salvar selecionadas") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Descartar") } },
    )
}
