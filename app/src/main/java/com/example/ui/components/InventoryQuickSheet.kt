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
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.db.entities.InventoryItemEntity
import com.example.domain.rules.CurrencyPurse
import com.example.domain.rules.EncumbranceReport
import com.example.domain.rules.ItemContainer
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryQuickSheet(
    items: List<InventoryItemEntity>,
    purse: CurrencyPurse,
    encumbrance: EncumbranceReport?,
    onToggleEquip: (InventoryItemEntity) -> Unit,
    onConsumeItem: (InventoryItemEntity) -> Unit,
    onOpenFullBag: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val equipped = items.filter { it.isEquipped }
    val beltItems = items.filter { !it.isEquipped && ItemContainer.fromRaw(it.containerId) == ItemContainer.BELT }
    val backpackItems = items.filter { !it.isEquipped && ItemContainer.fromRaw(it.containerId) == ItemContainer.BACKPACK }
    val storedItems = items.filter { !ItemContainer.fromRaw(it.containerId).countsTowardEncumbrance }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .testTag("inventory_quick_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Backpack, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "O que carrego",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                TextButton(onClick = onDismiss) { Text("Fechar") }
            }

            GrimorioCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Bolsa: ${purse.formatPtBr()}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (encumbrance != null) {
                    Spacer(Modifier.height(6.dp))
                    val ratio = (encumbrance.totalWeight / encumbrance.maxWeight.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                    Text(
                        text = "Carga: ${String.format(Locale.US, "%.1f", encumbrance.totalWeight)} / ${String.format(Locale.US, "%.0f", encumbrance.maxWeight)} kg • Espaços: ${String.format(Locale.US, "%.1f", encumbrance.carriedSlots)}/${encumbrance.maxSlots}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (encumbrance.isOverburdened) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            QuickBagSection(
                title = "Equipado (${equipped.size})",
                items = equipped,
                emptyTip = "Nenhum equipamento ativo no corpo ou mãos.",
                onToggleEquip = onToggleEquip,
                onConsumeItem = onConsumeItem,
            )

            QuickBagSection(
                title = "Cinto — Acesso Rápido (${beltItems.size})",
                items = beltItems,
                emptyTip = "Nada no cinto rápido.",
                onToggleEquip = onToggleEquip,
                onConsumeItem = onConsumeItem,
            )

            QuickBagSection(
                title = "Mochila (${backpackItems.size})",
                items = backpackItems.take(8),
                emptyTip = "Mochila vazia.",
                onToggleEquip = onToggleEquip,
                onConsumeItem = onConsumeItem,
            )

            if (storedItems.isNotEmpty()) {
                Text(
                    text = "Em Montaria / Baú (${storedItems.size} itens guardados — sem peso em cena)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(
                onClick = {
                    onDismiss()
                    onOpenFullBag()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("quick_bag_open_full_btn"),
            ) {
                Text("Abrir Mochila Completa")
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun QuickBagSection(
    title: String,
    items: List<InventoryItemEntity>,
    emptyTip: String,
    onToggleEquip: (InventoryItemEntity) -> Unit,
    onConsumeItem: (InventoryItemEntity) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.secondary,
        )
        if (items.isEmpty()) {
            Text(
                text = emptyTip,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            items.forEach { item ->
                GrimorioCard(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${item.name} ×${item.quantity}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (item.description.isNotBlank()) {
                                Text(
                                    text = item.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (item.quantity > 0) {
                            OutlinedButton(
                                onClick = { onToggleEquip(item) },
                                modifier = Modifier.padding(end = 6.dp),
                            ) {
                                Text(if (item.isEquipped) "Guardar" else "Equipar")
                            }
                            if (item.category == "POTION" || item.name.contains("poção", true) || item.name.contains("ração", true)) {
                                OutlinedButton(onClick = { onConsumeItem(item) }) {
                                    Text("Usar")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
