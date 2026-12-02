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
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.example.data.db.entities.InventoryItemEntity
import com.example.domain.rules.CurrencyPurse
import com.example.domain.rules.EquipSlot
import com.example.domain.rules.ItemCategory
import com.example.domain.rules.ItemContainer
import com.example.ui.GrimorioUiState
import com.example.ui.components.EmptyChronicledState
import com.example.ui.components.GrimorioCard
import com.example.ui.components.GrimorioSectionHeader
import com.example.ui.components.StatusPill
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MochilaScreen(
    state: GrimorioUiState,
    onSearchQueryChange: (String) -> Unit,
    onUpdatePurse: (CurrencyPurse) -> Unit,
    onAddItem: (
        name: String,
        description: String,
        qty: Int,
        weight: Double,
        category: ItemCategory,
        container: ItemContainer,
        equipSlot: EquipSlot,
        slots: Double,
        valueCp: Int,
        notes: String,
        isQuestItem: Boolean,
    ) -> Unit,
    onUpdateItem: (InventoryItemEntity) -> Unit,
    onAdjustQty: (InventoryItemEntity, Int) -> Unit,
    onToggleEquip: (InventoryItemEntity) -> Unit,
    onSplitStack: (String, Int) -> Unit,
    onMoveContainer: (String, ItemContainer) -> Unit,
    onSellItem: (String, Int, Int) -> Unit,
    onDeleteItem: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.activeCampaign == null || state.playerCharacter == null) {
        EmptyChronicledState(
            icon = { Icon(Icons.Filled.Backpack, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = "Mochila Indisponível",
            tip = "Inicie ou selecione uma campanha na aba Mesa ou Mais -> Campanhas.",
            modifier = modifier.padding(16.dp),
        )
        return
    }

    var selectedContainerFilter by remember { mutableStateOf<ItemContainer?>(null) }
    var selectedCategoryFilter by remember { mutableStateOf<ItemCategory?>(null) }
    var showAddOrEditDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<InventoryItemEntity?>(null) }
    var showPurseDialog by remember { mutableStateOf(false) }
    var sellingItem by remember { mutableStateOf<InventoryItemEntity?>(null) }
    var splittingItem by remember { mutableStateOf<InventoryItemEntity?>(null) }
    var movingItem by remember { mutableStateOf<InventoryItemEntity?>(null) }

    val filteredItems = remember(
        state.inventory,
        state.inventorySearchMatchedIds,
        state.inventorySearchQuery,
        selectedContainerFilter,
        selectedCategoryFilter,
    ) {
        state.inventory.filter { item ->
            val matchesSearch = if (state.inventorySearchQuery.isBlank()) {
                true
            } else {
                val ids = state.inventorySearchMatchedIds
                ids?.contains(item.id) == true ||
                    item.name.contains(state.inventorySearchQuery, ignoreCase = true) ||
                    item.notes.contains(state.inventorySearchQuery, ignoreCase = true)
            }
            val matchesContainer = selectedContainerFilter == null ||
                ItemContainer.fromRaw(item.containerId) == selectedContainerFilter
            val matchesCategory = selectedCategoryFilter == null ||
                ItemCategory.fromRaw(item.category) == selectedCategoryFilter
            matchesSearch && matchesContainer && matchesCategory
        }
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
                    title = "Mochila & Equipamentos",
                    subtitle = "${state.playerCharacter.name} • ${state.inventory.size} registro(s)",
                    trailing = {
                        Button(
                            onClick = {
                                editingItem = null
                                showAddOrEditDialog = true
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mochila_add_item_btn"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Item")
                        }
                    },
                )
            }

            // Purse + Encumbrance Card
            item {
                val enc = state.encumbrance
                GrimorioCard(highlighted = true, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Bolsa de Moedas",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = state.purse.formatPtBr(),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("mochila_purse_text"),
                            )
                        }
                        OutlinedButton(
                            onClick = { showPurseDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mochila_edit_purse_btn"),
                        ) {
                            Icon(Icons.Filled.MonetizationOn, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Moedas")
                        }
                    }

                    if (enc != null) {
                        Spacer(Modifier.height(10.dp))
                        val weightRatio = (enc.totalWeight / enc.maxWeight.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                        Text(
                            text = "Carga em punho/mochila: ${String.format(Locale.US, "%.1f", enc.totalWeight)} / ${String.format(Locale.US, "%.0f", enc.maxWeight)} kg • Espaços: ${String.format(Locale.US, "%.1f", enc.carriedSlots)}/${enc.maxSlots}" +
                                if (enc.isOverburdened) " (SOBRECARREGADO)" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (enc.isOverburdened) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { weightRatio },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (enc.storedWeight > 0.0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Guardado em Montaria / Baú: ${String.format(Locale.US, "%.1f", enc.storedWeight)} kg — não pesa na exploração.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // FTS Search + Filters
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.inventorySearchQuery,
                        onValueChange = onSearchQueryChange,
                        label = { Text("Buscar por nome, descrição, notas ou tag") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.inventorySearchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Limpar busca")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mochila_search_input"),
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selectedContainerFilter == null,
                            onClick = { selectedContainerFilter = null },
                            label = { Text("Todos Locais") },
                        )
                        ItemContainer.entries.forEach { container ->
                            FilterChip(
                                selected = selectedContainerFilter == container,
                                onClick = {
                                    selectedContainerFilter = if (selectedContainerFilter == container) null else container
                                },
                                label = { Text(container.labelPtBr) },
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selectedCategoryFilter == null,
                            onClick = { selectedCategoryFilter = null },
                            label = { Text("Todas Categorias") },
                        )
                        ItemCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategoryFilter == cat,
                                onClick = {
                                    selectedCategoryFilter = if (selectedCategoryFilter == cat) null else cat
                                },
                                label = { Text(cat.labelPtBr) },
                            )
                        }
                    }
                }
            }

            if (filteredItems.isEmpty()) {
                item {
                    EmptyChronicledState(
                        icon = { Icon(Icons.Filled.Backpack, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                        title = "Nenhum item encontrado",
                        tip = "Adicione equipamentos, poções, tesouros ou ajuste os filtros acima.",
                    )
                }
            } else {
                items(filteredItems, key = { it.id }) { item ->
                    val container = ItemContainer.fromRaw(item.containerId)
                    val category = ItemCategory.fromRaw(item.category)
                    val equipSlot = EquipSlot.fromRaw(item.equipSlot)
                    GrimorioCard(
                        highlighted = item.isEquipped,
                        modifier = Modifier.testTag("mochila_item_${item.id}"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "${item.name} ×${item.quantity}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (item.isQuestItem) {
                                        StatusPill(text = "Missão", contentColor = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Text(
                                    text = "${category.labelPtBr} • ${container.labelPtBr}" +
                                        (if (item.isEquipped && equipSlot != EquipSlot.NONE) " (${equipSlot.labelPtBr})" else "") +
                                        " • ${item.unitWeight} kg/un • ${item.slots} slot(s)" +
                                        if (item.valueCp > 0) " • ${CurrencyPurse.formatValueCp(item.valueCp)}" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                if (item.description.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = item.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (item.notes.isNotBlank()) {
                                    Text(
                                        text = "Nota: ${item.notes}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    editingItem = item
                                    showAddOrEditDialog = true
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = "Editar ${item.name}")
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedButton(onClick = { onAdjustQty(item, -1) }) { Text("-1") }
                            OutlinedButton(onClick = { onAdjustQty(item, 1) }) { Text("+1") }
                            OutlinedButton(onClick = { onToggleEquip(item) }) {
                                Text(if (item.isEquipped) "Desequipar" else "Equipar")
                            }
                            OutlinedButton(onClick = { movingItem = item }) {
                                Text("Mover")
                            }
                            if (item.quantity > 1) {
                                OutlinedButton(onClick = { splittingItem = item }) {
                                    Text("Dividir")
                                }
                            }
                            OutlinedButton(onClick = { sellingItem = item }) {
                                Text("Vender")
                            }
                            IconButton(
                                onClick = { onDeleteItem(item.id) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Largar / apagar ${item.name}",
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

    if (showPurseDialog) {
        PurseEditDialog(
            initial = state.purse,
            onDismiss = { showPurseDialog = false },
            onSave = {
                onUpdatePurse(it)
                showPurseDialog = false
            },
        )
    }

    if (showAddOrEditDialog) {
        ItemEditorDialog(
            existing = editingItem,
            onDismiss = { showAddOrEditDialog = false },
            onSaveNew = { name, desc, qty, weight, cat, cont, slot, slots, valueCp, notes, quest ->
                onAddItem(name, desc, qty, weight, cat, cont, slot, slots, valueCp, notes, quest)
                showAddOrEditDialog = false
            },
            onSaveExisting = { updated ->
                onUpdateItem(updated)
                showAddOrEditDialog = false
            },
        )
    }

    sellingItem?.let { item ->
        SellItemDialog(
            item = item,
            onDismiss = { sellingItem = null },
            onConfirmSell = { qty, totalCp ->
                onSellItem(item.id, qty, totalCp)
                sellingItem = null
            },
        )
    }

    splittingItem?.let { item ->
        SplitStackDialog(
            item = item,
            onDismiss = { splittingItem = null },
            onConfirmSplit = { splitQty ->
                onSplitStack(item.id, splitQty)
                splittingItem = null
            },
        )
    }

    movingItem?.let { item ->
        MoveContainerDialog(
            item = item,
            onDismiss = { movingItem = null },
            onSelectContainer = { target ->
                onMoveContainer(item.id, target)
                movingItem = null
            },
        )
    }
}

@Composable
private fun PurseEditDialog(
    initial: CurrencyPurse,
    onDismiss: () -> Unit,
    onSave: (CurrencyPurse) -> Unit,
) {
    var po by remember { mutableStateOf(initial.po.toString()) }
    var pp by remember { mutableStateOf(initial.pp.toString()) }
    var pc by remember { mutableStateOf(initial.pc.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar Bolsa (PO / PP / PC)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "1 PO = 10 PP = 100 PC. Valores são sincronizados com a ficha.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = po,
                        onValueChange = { po = it.filter(Char::isDigit) },
                        label = { Text("PO (Ouro)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = pp,
                        onValueChange = { pp = it.filter(Char::isDigit) },
                        label = { Text("PP (Prata)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = pc,
                        onValueChange = { pc = it.filter(Char::isDigit) },
                        label = { Text("PC (Cobre)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    CurrencyPurse(
                        po = po.toIntOrNull() ?: 0,
                        pp = pp.toIntOrNull() ?: 0,
                        pc = pc.toIntOrNull() ?: 0,
                    )
                )
            }) { Text("Salvar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemEditorDialog(
    existing: InventoryItemEntity?,
    onDismiss: () -> Unit,
    onSaveNew: (
        String, String, Int, Double, ItemCategory, ItemContainer, EquipSlot, Double, Int, String, Boolean
    ) -> Unit,
    onSaveExisting: (InventoryItemEntity) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var desc by remember { mutableStateOf(existing?.description.orEmpty()) }
    var qty by remember { mutableStateOf((existing?.quantity ?: 1).toString()) }
    var weight by remember { mutableStateOf((existing?.unitWeight ?: 0.5).toString()) }
    var slots by remember { mutableStateOf((existing?.slots ?: 1.0).toString()) }
    var valueCp by remember { mutableStateOf((existing?.valueCp ?: 0).toString()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var isQuest by remember { mutableStateOf(existing?.isQuestItem ?: false) }
    var category by remember { mutableStateOf(existing?.let { ItemCategory.fromRaw(it.category) } ?: ItemCategory.GERAL) }
    var container by remember { mutableStateOf(existing?.let { ItemContainer.fromRaw(it.containerId) } ?: ItemContainer.BACKPACK) }
    var equipSlot by remember { mutableStateOf(existing?.let { EquipSlot.fromRaw(it.equipSlot) } ?: EquipSlot.NONE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Novo Item na Mochila" else "Editar Item") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome do item") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("mochila_dialog_name"),
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Descrição") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = qty,
                        onValueChange = { qty = it.filter(Char::isDigit) },
                        label = { Text("Qtd") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = weight,
                        onValueChange = { weight = it },
                        label = { Text("Peso kg") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = slots,
                        onValueChange = { slots = it },
                        label = { Text("Slots") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = valueCp,
                        onValueChange = { valueCp = it.filter(Char::isDigit) },
                        label = { Text("Valor unit. (PC)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isQuest, onCheckedChange = { isQuest = it })
                        Text("Missão", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("Categoria", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ItemCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.labelPtBr, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                Text("Local", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ItemContainer.entries.forEach { cont ->
                        FilterChip(
                            selected = container == cont,
                            onClick = { container = cont },
                            label = { Text(cont.labelPtBr, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                Text("Slot de Equipamento", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    EquipSlot.entries.forEach { sl ->
                        FilterChip(
                            selected = equipSlot == sl,
                            onClick = { equipSlot = sl },
                            label = { Text(sl.labelPtBr, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notas / cargas / origem") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    val q = (qty.toIntOrNull() ?: 1).coerceAtLeast(1)
                    val w = (weight.replace(",", ".").toDoubleOrNull() ?: 0.5).coerceAtLeast(0.0)
                    val s = (slots.replace(",", ".").toDoubleOrNull() ?: 1.0).coerceAtLeast(0.0)
                    val v = (valueCp.toIntOrNull() ?: 0).coerceAtLeast(0)
                    if (existing == null) {
                        onSaveNew(name, desc, q, w, category, container, equipSlot, s, v, notes, isQuest)
                    } else {
                        onSaveExisting(
                            existing.copy(
                                name = name.trim(),
                                description = desc.trim(),
                                quantity = q,
                                unitWeight = w,
                                category = category.name,
                                containerId = container.name,
                                equipSlot = equipSlot.name,
                                slots = s,
                                valueCp = v,
                                notes = notes.trim(),
                                isQuestItem = isQuest,
                            )
                        )
                    }
                },
                modifier = Modifier.testTag("mochila_dialog_save_btn"),
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun SellItemDialog(
    item: InventoryItemEntity,
    onDismiss: () -> Unit,
    onConfirmSell: (qty: Int, totalSaleCp: Int) -> Unit,
) {
    var sellQty by remember { mutableStateOf("1") }
    val defaultPriceCp = (item.valueCp.coerceAtLeast(10)) * (sellQty.toIntOrNull() ?: 1)
    var priceCpText by remember(item.id) { mutableStateOf(defaultPriceCp.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vender ${item.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "O valor da venda é creditado diretamente na sua bolsa (100 PC = 1 PO).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = sellQty,
                    onValueChange = { sellQty = it.filter(Char::isDigit) },
                    label = { Text("Quantidade (máx ${item.quantity})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = priceCpText,
                    onValueChange = { priceCpText = it.filter(Char::isDigit) },
                    label = { Text("Total recebido em PC") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val q = (sellQty.toIntOrNull() ?: 1).coerceIn(1, item.quantity)
                val cp = (priceCpText.toIntOrNull() ?: 0).coerceAtLeast(0)
                onConfirmSell(q, cp)
            }) { Text("Confirmar Venda") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun SplitStackDialog(
    item: InventoryItemEntity,
    onDismiss: () -> Unit,
    onConfirmSplit: (Int) -> Unit,
) {
    var splitText by remember { mutableStateOf("1") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dividir pilha de ${item.name}") },
        text = {
            OutlinedTextField(
                value = splitText,
                onValueChange = { splitText = it.filter(Char::isDigit) },
                label = { Text("Quantidade para separar (1..${item.quantity - 1})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = {
                val qty = (splitText.toIntOrNull() ?: 1).coerceIn(1, (item.quantity - 1).coerceAtLeast(1))
                onConfirmSplit(qty)
            }) { Text("Dividir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun MoveContainerDialog(
    item: InventoryItemEntity,
    onDismiss: () -> Unit,
    onSelectContainer: (ItemContainer) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mover ${item.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ItemContainer.entries.forEach { container ->
                    OutlinedButton(
                        onClick = { onSelectContainer(container) },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(container.labelPtBr, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (container.countsTowardEncumbrance) "Conta na carga de exploração" else "Guardado (sem peso na exploração)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}
