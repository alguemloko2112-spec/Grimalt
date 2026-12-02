package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.entities.TurnEntity
import com.example.domain.orchestrator.IntervalKind
import com.example.ui.GrimorioUiState
import com.example.ui.components.BrassDivider
import com.example.ui.components.GrimorioCard
import com.example.ui.components.HeroBannerHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatWorldTimePtBr
import com.example.ui.theme.ArcaneEmerald
import com.example.ui.theme.BurnishedGold
import com.example.ui.theme.WarningOchre
import com.example.ui.theme.WaxCrimson

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MesaScreen(
    state: GrimorioUiState,
    onSendAction: (String) -> Unit,
    onOpenDiceTray: () -> Unit,
    onOpenOracle: () -> Unit,
    onOpenCombat: () -> Unit,
    onOpenQuickBag: () -> Unit,
    onOpenInterval: (IntervalKind) -> Unit,
    onUndoLastTurn: () -> Unit,
    onRewindToTurn: (Int) -> Unit,
    onRegenerateLastTurn: () -> Unit,
    onRunCoherenceAudit: () -> Unit,
    onDismissAuditIssues: () -> Unit,
    onCloseSessionAndBackup: () -> Unit,
    onClearOracleNote: () -> Unit,
    onClearRuleLookup: () -> Unit,
    onOpenSistema: () -> Unit,
    onOpenSessionZero: () -> Unit,
    onCreateQuickDemo: () -> Unit,
    onNavigateToConfig: () -> Unit,
    onOpenGuide: () -> Unit,
    onRetryPendingAction: () -> Unit,
    onDismissPendingAction: () -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeCampaign = state.activeCampaign
    if (activeCampaign == null) {
        MesaWelcomeEmptyState(
            hasKeys = state.providerKeys.any { it.isEnabled },
            isCreating = state.isProcessingTurn,
            onOpenSessionZero = onOpenSessionZero,
            onCreateQuickDemo = onCreateQuickDemo,
            onNavigateToConfig = onNavigateToConfig,
            onOpenGuide = onOpenGuide,
            modifier = modifier,
        )
        return
    }

    var inputAction by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var showIntervalDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.turns.size, state.streamingNarration) {
        if (state.turns.isNotEmpty()) {
            listState.animateScrollToItem((state.turns.size - 1).coerceAtLeast(0))
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top atmospheric bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 800.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeCampaign.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                    Text(
                        text = "${activeCampaign.currentLocationName} • ${formatWorldTimePtBr(activeCampaign.worldTimeMinutes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }

                IconButton(
                    onClick = onOpenQuickBag,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mesa_quick_bag_btn"),
                ) {
                    Icon(Icons.Filled.Backpack, contentDescription = "O que carrego", tint = BurnishedGold)
                }

                IconButton(
                    onClick = onOpenCombat,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_combat_btn"),
                ) {
                    Icon(
                        Icons.Filled.Shield,
                        contentDescription = stringResource(R.string.open_combat_desc),
                        tint = if (state.combatState.isActive) WaxCrimson else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                IconButton(
                    onClick = onOpenOracle,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_oracle_btn"),
                ) {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = stringResource(R.string.open_oracle_desc), tint = BurnishedGold)
                }

                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("mesa_overflow_menu_btn"),
                    ) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Opções da mesa")
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Passar Tempo / Descansar") },
                            leadingIcon = { Icon(Icons.Filled.HourglassBottom, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                showIntervalDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Desfazer Último Turno") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onUndoLastTurn()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Regenerar Última Resposta") },
                            leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onRegenerateLastTurn()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Auditoria de Coerência") },
                            leadingIcon = { Icon(Icons.Filled.FactCheck, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onRunCoherenceAudit()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Encerrar Sessão + Backup") },
                            leadingIcon = { Icon(Icons.Filled.Save, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onCloseSessionAndBackup()
                            },
                        )
                    }
                }
            }
        }

        if (state.providerKeys.none { it.isEnabled }) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Nenhuma chave de IA ativa. Configure um provedor para narrar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onNavigateToConfig) { Text("Configurar") }
                }
            }
        }

        // Zero-token /regra inline lookup card
        if (state.lastRuleLookupQuery != null) {
            GrimorioCard(
                highlighted = true,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .widthIn(max = 800.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("mesa_rule_lookup_card"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Gavel, contentDescription = null, tint = BurnishedGold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Consulta /regra: ${state.lastRuleLookupQuery} (0 tokens)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = onClearRuleLookup) {
                        Icon(Icons.Filled.Close, contentDescription = "Fechar consulta de regra")
                    }
                }
                if (state.lastRuleLookupTopics.isEmpty()) {
                    Text(
                        text = "Nenhum tópico exato encontrado. Abra Sistema & Regras para consultar o glossário completo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.lastRuleLookupTopics.forEach { topic ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${topic.title} — ${topic.shortFormula}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = topic.detailPtBr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        onClearRuleLookup()
                        onOpenSistema()
                    },
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("Abrir Sistema & Regras")
                }
            }
        }

        // Audit issues card
        if (state.auditIssues.isNotEmpty()) {
            GrimorioCard(
                highlighted = true,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .widthIn(max = 800.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Auditoria de Coerência (${state.auditIssues.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = WarningOchre,
                    )
                    TextButton(onClick = onDismissAuditIssues) { Text("Dispensar") }
                }
                state.auditIssues.forEach { issue ->
                    Text(
                        text = "• [${issue.severity}] ${issue.description}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        // Pending Action Recovery Banner
        if (state.preferences.pendingActionText != null &&
            state.preferences.pendingActionCampaignId == activeCampaign.id &&
            !state.isProcessingTurn
        ) {
            GrimorioCard(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .widthIn(max = 800.dp)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "Ação anterior não concluída: \"${state.preferences.pendingActionText}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onRetryPendingAction) { Text("Reenviar Agora") }
                    TextButton(onClick = onDismissPendingAction) { Text("Descartar") }
                }
            }
        }

        // Banner Error
        state.bannerError?.let { err ->
            GrimorioCard(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier
                    .widthIn(max = 800.dp)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onClearError) { Text("Fechar") }
                }
            }
        }

        // Chronicle turn list
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 800.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.turns, key = { it.id }) { turn ->
                ChronicleTurnCard(
                    turn = turn,
                    canRewindHere = turn.turnIndex < (state.turns.lastOrNull()?.turnIndex ?: 0),
                    onRewind = { onRewindToTurn(turn.turnIndex) },
                )
            }

            if (state.streamingNarration.isNotBlank()) {
                item(key = "streaming_prose") {
                    GrimorioCard(highlighted = true, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        StatusPill(text = "Mestre narrando ao vivo…", contentColor = BurnishedGold)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = state.streamingNarration,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            if (state.pendingRollSession != null) {
                item(key = "pending_rolls_card") {
                    GrimorioCard(highlighted = true, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text(
                            text = "Testes Pendentes para Continuar",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "O Mestre aguarda a rolagem em código dos dados pedidos antes de narrar o desfecho.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onOpenDiceTray,
                            modifier = Modifier.fillMaxWidth().testTag("mesa_resume_rolls_btn"),
                        ) {
                            Icon(Icons.Filled.Casino, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Abrir Bandeja de Dados")
                        }
                    }
                }
            }
        }

        // Suggestion Chips & Oracle Note
        if (state.injectedOracleNote != null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.widthIn(max = 800.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                shape = MaterialTheme.shapes.small,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Anexado: ${state.injectedOracleNote}",
                        style = MaterialTheme.typography.labelSmall,
                        color = BurnishedGold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClearOracleNote, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Remover anexo", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        if (state.suggestions.isNotEmpty() && !state.isProcessingTurn) {
            FlowRow(
                modifier = Modifier
                    .widthIn(max = 800.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                state.suggestions.take(3).forEachIndexed { idx, sug ->
                    AssistChip(
                        onClick = { inputAction = sug },
                        label = { Text(sug, maxLines = 1) },
                        modifier = Modifier.testTag("suggestion_chip_$idx"),
                    )
                }
            }
        }

        // Bottom Composer
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 800.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = onOpenDiceTray,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_dice_tray_btn"),
                ) {
                    Icon(
                        Icons.Filled.Casino,
                        contentDescription = stringResource(R.string.open_dice_tray_desc),
                        tint = BurnishedGold,
                    )
                }

                OutlinedTextField(
                    value = inputAction,
                    onValueChange = { inputAction = it },
                    placeholder = { Text(stringResource(R.string.action_placeholder)) },
                    maxLines = 3,
                    enabled = !state.isProcessingTurn,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("action_input"),
                )

                Button(
                    onClick = {
                        val txt = inputAction
                        if (txt.isNotBlank()) {
                            inputAction = ""
                            onSendAction(txt)
                        }
                    },
                    enabled = inputAction.isNotBlank() && !state.isProcessingTurn,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("send_action_btn"),
                ) {
                    if (state.isProcessingTurn) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.send_action_desc))
                    }
                }
            }
        }
    }

    if (showIntervalDialog) {
        AlertDialog(
            onDismissRequest = { showIntervalDialog = false },
            title = { Text("Passar Tempo / Descansar") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "O tempo do mundo avança em minutos reais e os relógios podem progredir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IntervalKind.entries.forEach { kind ->
                        OutlinedButton(
                            onClick = {
                                showIntervalDialog = false
                                onOpenInterval(kind)
                            },
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                        ) {
                            Text(kind.labelPtBr)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showIntervalDialog = false }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun ChronicleTurnCard(
    turn: TurnEntity,
    canRewindHere: Boolean,
    onRewind: () -> Unit,
) {
    GrimorioCard(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(text = "Turno ${turn.turnIndex}", contentColor = BurnishedGold)
            if (canRewindHere) {
                TextButton(onClick = onRewind) {
                    Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Voltar aqui", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Você: ${turn.playerAction}",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = ArcaneEmerald,
        )
        Spacer(Modifier.height(8.dp))
        BrassDivider()
        Spacer(Modifier.height(8.dp))
        Text(
            text = turn.narration,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun MesaWelcomeEmptyState(
    hasKeys: Boolean,
    isCreating: Boolean,
    onOpenSessionZero: () -> Unit,
    onCreateQuickDemo: () -> Unit,
    onNavigateToConfig: () -> Unit,
    onOpenGuide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                HeroBannerHeader(
                    drawableRes = R.drawable.img_grimoire_hero,
                    contentDescription = stringResource(R.string.hero_banner_desc),
                    title = "Grimório IA",
                    subtitle = "RPG solo em pt-BR com Mestre autônomo e dados em código",
                    heightDp = 176,
                )
            }

            item {
                GrimorioCard(
                    highlighted = true,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    Text(
                        text = "Comece sua Crônica",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Defina ambientação, tom, pilares, limites da mesa e seu personagem na Sessão Zero guiada, ou entre direto na aventura pronta.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onOpenSessionZero,
                        enabled = !isCreating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("new_campaign_session_zero_btn"),
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.new_campaign_cta))
                    }
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = onCreateQuickDemo,
                        enabled = !isCreating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("quick_demo_campaign_btn"),
                    ) {
                        Text(stringResource(R.string.quick_demo_cta))
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onNavigateToConfig,
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (hasKeys) "Chaves (OK)" else "Configurar IA")
                    }
                    OutlinedButton(
                        onClick = onOpenGuide,
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Guia Rápido")
                    }
                }
            }
        }
    }
}
