package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.di.AppContainer
import com.example.domain.prompts.AskLevel
import com.example.domain.prompts.CampaignProfileCodecs
import com.example.domain.rules.RuleModuleFlag
import com.example.ui.components.CombatTrackerSheet
import com.example.ui.components.DiceTraySheet
import com.example.ui.components.InventoryQuickSheet
import com.example.ui.components.OracleAndTablesSheet
import com.example.ui.screens.CampanhasScreen
import com.example.ui.screens.ConfigScreen
import com.example.ui.screens.GuiaContent
import com.example.ui.screens.FichaScreen
import com.example.ui.screens.MaisScreen
import com.example.ui.screens.MesaScreen
import com.example.ui.screens.MestreScreen
import com.example.ui.screens.MochilaScreen
import com.example.ui.screens.MundoScreen
import com.example.ui.screens.SessionZeroWizard
import com.example.ui.screens.SistemaScreen
import com.example.ui.screens.TabelasScreen
import com.example.ui.theme.GrimorioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrimorioApp(container: AppContainer) {
    val vm: GrimorioViewModel = viewModel(factory = GrimorioViewModel.Factory(container))
    val state by vm.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingExportJson by remember { mutableStateOf<String?>(null) }
    var pendingExportMarkdown by remember { mutableStateOf<String?>(null) }
    var pendingExportTableText by remember { mutableStateOf<String?>(null) }
    var importTableAsCsv by remember { mutableStateOf(false) }

    val rulesetPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val text = readUriText(context, uri)
                if (text != null) vm.importRulesetJson(text)
            }
        }
    }

    val backupImportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val text = readUriText(context, uri)
                if (text != null) vm.importCampaignBackupJson(text)
            }
        }
    }

    val backupJsonExportCreator = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        val payload = pendingExportJson
        pendingExportJson = null
        if (uri != null && payload != null) {
            scope.launch {
                val ok = writeUriText(context, uri, payload)
                snackbarHostState.showSnackbar(
                    if (ok) "Backup JSON salvo no dispositivo!" else "Não foi possível gravar o backup."
                )
            }
        }
    }

    val markdownExportCreator = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri: Uri? ->
        val payload = pendingExportMarkdown
        pendingExportMarkdown = null
        if (uri != null && payload != null) {
            scope.launch {
                val ok = writeUriText(context, uri, payload)
                snackbarHostState.showSnackbar(
                    if (ok) "Crônica Markdown exportada!" else "Não foi possível gravar o arquivo Markdown."
                )
            }
        }
    }

    val tableImportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val text = readUriText(context, uri)
                if (text != null) {
                    val looksLikeJson = text.trimStart().startsWith("{") || text.trimStart().startsWith("[")
                    vm.importRandomTablesFile(text, isCsv = !looksLikeJson && importTableAsCsv || !looksLikeJson)
                }
            }
        }
    }

    val tableCsvExportCreator = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri: Uri? ->
        val payload = pendingExportTableText
        pendingExportTableText = null
        if (uri != null && payload != null) {
            scope.launch {
                val ok = writeUriText(context, uri, payload)
                snackbarHostState.showSnackbar(
                    if (ok) "Tabela CSV exportada!" else "Falha ao gravar arquivo CSV."
                )
            }
        }
    }

    val tableJsonExportCreator = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        val payload = pendingExportTableText
        pendingExportTableText = null
        if (uri != null && payload != null) {
            scope.launch {
                val ok = writeUriText(context, uri, payload)
                snackbarHostState.showSnackbar(
                    if (ok) "Tabela JSON exportada!" else "Falha ao gravar arquivo JSON."
                )
            }
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.clearStatusMessage()
        }
    }

    BackHandler(enabled = state.selectedTab == GrimorioTab.MAIS && state.maisRoute != MaisRoute.HUB) {
        vm.selectMaisRoute(MaisRoute.HUB)
    }

    GrimorioTheme(
        highContrast = state.preferences.highContrast,
        fontScaleMultiplier = state.preferences.fontScaleMultiplier,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail && !state.showSessionZeroWizard) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            GrimorioTab.entries.forEach { tab ->
                                val selected = state.selectedTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        if (tab == GrimorioTab.MAIS && state.selectedTab == GrimorioTab.MAIS) {
                                            vm.selectMaisRoute(MaisRoute.HUB)
                                        } else {
                                            vm.selectTab(tab)
                                        }
                                    },
                                    icon = { Icon(tabIcon(tab), contentDescription = null) },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useRail && !state.showSessionZeroWizard) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            GrimorioTab.entries.forEach { tab ->
                                val selected = state.selectedTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        if (tab == GrimorioTab.MAIS && state.selectedTab == GrimorioTab.MAIS) {
                                            vm.selectMaisRoute(MaisRoute.HUB)
                                        } else {
                                            vm.selectTab(tab)
                                        }
                                    },
                                    icon = { Icon(tabIcon(tab), contentDescription = null) },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                                )
                            }
                        }
                    }

                    val contentModifier = Modifier.weight(1f).fillMaxSize()
                    when (state.selectedTab) {
                        GrimorioTab.MESA -> MesaScreen(
                            state = state,
                            onSendAction = vm::submitPlayerAction,
                            onOpenDiceTray = vm::openDiceTray,
                            onOpenOracle = vm::openOracleSheet,
                            onOpenCombat = vm::openCombatSheet,
                            onOpenQuickBag = vm::openQuickBagSheet,
                            onOpenInterval = vm::simulateInterval,
                            onUndoLastTurn = vm::undoLastTurn,
                            onRewindToTurn = vm::rewindToTurn,
                            onRegenerateLastTurn = vm::regenerateLastTurnKeepingRolls,
                            onRunCoherenceAudit = vm::runCoherenceAudit,
                            onDismissAuditIssues = vm::dismissAuditIssues,
                            onCloseSessionAndBackup = vm::closeCurrentSessionAndBackup,
                            onClearOracleNote = vm::clearInjectedOracleNote,
                            onClearRuleLookup = vm::clearRuleLookup,
                            onOpenSistema = vm::openSistema,
                            onOpenSessionZero = vm::openSessionZero,
                            onCreateQuickDemo = vm::createQuickDemoCampaign,
                            onNavigateToConfig = vm::openConfig,
                            onOpenGuide = vm::openGuide,
                            onRetryPendingAction = {
                                state.preferences.pendingActionText?.let(vm::submitPlayerAction)
                            },
                            onDismissPendingAction = {
                                scope.launch { container.preferencesDataStore.clearPendingAction() }
                            },
                            onClearError = vm::clearBannerError,
                            modifier = contentModifier,
                        )

                        GrimorioTab.FICHA -> FichaScreen(
                            state = state,
                            rulesExplainer = container.rulesExplainer,
                            onRollSkillOrAttr = vm::rollSkillOrAttribute,
                            onAdjustHp = vm::adjustPlayerHp,
                            onAdjustStress = vm::adjustPlayerStress,
                            onAddItem = vm::addInventoryItem,
                            onAdjustQty = vm::adjustItemQuantity,
                            onToggleEquip = vm::toggleEquipItem,
                            onExplainRoll = vm::explainRollLog,
                            onDismissRollExplanation = vm::dismissRollExplanation,
                            onOpenMochila = { vm.selectTab(GrimorioTab.MOCHILA) },
                            modifier = contentModifier,
                        )

                        GrimorioTab.MOCHILA -> MochilaScreen(
                            state = state,
                            onSearchQueryChange = vm::updateInventorySearch,
                            onUpdatePurse = vm::updatePurse,
                            onAddItem = vm::addDetailedInventoryItem,
                            onUpdateItem = vm::updateInventoryItem,
                            onAdjustQty = vm::adjustItemQuantity,
                            onToggleEquip = vm::toggleEquipItem,
                            onSplitStack = vm::splitInventoryStack,
                            onMoveContainer = vm::moveInventoryItemContainer,
                            onSellItem = vm::sellInventoryItem,
                            onDeleteItem = vm::deleteInventoryItem,
                            modifier = contentModifier,
                        )

                        GrimorioTab.MUNDO -> MundoScreen(
                            state = state,
                            onTogglePinEntity = vm::togglePinEntity,
                            onSaveNote = vm::savePlayerNote,
                            onDeleteNote = vm::deletePlayerNote,
                            onOpenSistema = vm::openSistema,
                            modifier = contentModifier,
                        )

                        GrimorioTab.MAIS -> {
                            if (state.maisRoute == MaisRoute.HUB) {
                                MaisScreen(
                                    state = state,
                                    onSelectRoute = vm::selectMaisRoute,
                                    modifier = contentModifier,
                                )
                            } else {
                                Column(modifier = contentModifier) {
                                    Surface(tonalElevation = 2.dp) {
                                        TopAppBar(
                                            title = {
                                                Text(
                                                    text = state.maisRoute.titlePtBr,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            },
                                            navigationIcon = {
                                                IconButton(
                                                    onClick = { vm.selectMaisRoute(MaisRoute.HUB) },
                                                    modifier = Modifier.testTag("mais_back_btn"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                                        contentDescription = "Voltar para Mais",
                                                    )
                                                }
                                            },
                                            colors = TopAppBarDefaults.topAppBarColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                            ),
                                        )
                                    }

                                    when (state.maisRoute) {
                                        MaisRoute.HUB -> Unit
                                        MaisRoute.CAMPANHAS -> CampanhasScreen(
                                            state = state,
                                            onSelectCampaign = vm::selectCampaign,
                                            onOpenSessionZero = vm::openSessionZero,
                                            onImportRulesetClick = {
                                                rulesetPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                                            },
                                            onActivateRuleset = vm::activateRulesetForActiveCampaign,
                                            onToggleRuleModule = vm::toggleRuleModuleForActiveCampaign,
                                            onExportCampaignJson = {
                                                scope.launch {
                                                    vm.exportActiveCampaignJson()
                                                        .onSuccess { json ->
                                                            pendingExportJson = json
                                                            val slug = (state.activeCampaign?.title ?: "campanha")
                                                                .lowercase()
                                                                .replace(Regex("""[^a-z0-9]+"""), "_")
                                                            backupJsonExportCreator.launch("grimorio_${slug}_backup.json")
                                                        }
                                                        .onFailure { err ->
                                                            snackbarHostState.showSnackbar(err.message ?: "Erro ao exportar JSON.")
                                                        }
                                                }
                                            },
                                            onExportCampaignMarkdown = {
                                                scope.launch {
                                                    vm.exportActiveCampaignMarkdown()
                                                        .onSuccess { md ->
                                                            pendingExportMarkdown = md
                                                            val slug = (state.activeCampaign?.title ?: "cronica")
                                                                .lowercase()
                                                                .replace(Regex("""[^a-z0-9]+"""), "_")
                                                            markdownExportCreator.launch("grimorio_${slug}.md")
                                                        }
                                                        .onFailure { err ->
                                                            snackbarHostState.showSnackbar(err.message ?: "Erro ao exportar Markdown.")
                                                        }
                                                }
                                            },
                                            onImportBackupJsonClick = {
                                                backupImportPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                                            },
                                            onCloseSessionAndBackup = vm::closeCurrentSessionAndBackup,
                                            modifier = Modifier.weight(1f).fillMaxSize(),
                                        )

                                        MaisRoute.SISTEMA -> SistemaScreen(
                                            state = state,
                                            rulesExplainer = container.rulesExplainer,
                                            diceEngine = container.diceEngine,
                                            onActivateRuleset = vm::activateRulesetForActiveCampaign,
                                            onToggleRuleModule = vm::toggleRuleModuleForActiveCampaign,
                                            onImportRulesetClick = {
                                                rulesetPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                                            },
                                            onOpenMestreHouseRules = vm::openMestre,
                                            modifier = Modifier.weight(1f).fillMaxSize(),
                                        )

                                        MaisRoute.TABELAS -> TabelasScreen(
                                            state = state,
                                            onDrawFromTable = vm::drawFromTableById,
                                            onCustomizeBuiltIn = vm::customizeBuiltInTable,
                                            onRestoreDefault = vm::restoreBuiltInTableDefault,
                                            onCreateTable = vm::createCustomTable,
                                            onDuplicateTable = vm::duplicateTable,
                                            onSaveTable = vm::saveCustomTable,
                                            onUpdateTableConfig = vm::updateTableConfig,
                                            onClearHistory = vm::clearTableHistory,
                                            onDeleteTable = vm::deleteCustomTable,
                                            onImportCsvClick = {
                                                importTableAsCsv = true
                                                tableImportPicker.launch(arrayOf("text/csv", "text/plain", "*/*"))
                                            },
                                            onImportJsonClick = {
                                                importTableAsCsv = false
                                                tableImportPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                                            },
                                            onExportCsv = { tableId ->
                                                val csv = vm.exportRandomTableCsv(tableId)
                                                if (csv != null) {
                                                    pendingExportTableText = csv
                                                    tableCsvExportCreator.launch("tabela_$tableId.csv")
                                                }
                                            },
                                            onExportJson = { tableId ->
                                                val json = vm.exportRandomTableJson(tableId)
                                                if (json != null) {
                                                    pendingExportTableText = json
                                                    tableJsonExportCreator.launch("tabela_$tableId.json")
                                                }
                                            },
                                            onGenerateWithAi = vm::requestAiTableEntries,
                                            onAcceptAiDraft = vm::acceptAiTableDraft,
                                            onDismissAiDraft = vm::dismissAiTableDraft,
                                            onInjectIntoNextAction = { text ->
                                                vm.injectOracleNote(text)
                                                vm.selectTab(GrimorioTab.MESA)
                                            },
                                            modifier = Modifier.weight(1f).fillMaxSize(),
                                        )

                                        MaisRoute.MESTRE -> MestreScreen(
                                            state = state,
                                            promptComposer = container.masterPromptComposer,
                                            onSaveConfig = vm::updateCampaignMasterConfig,
                                            modifier = Modifier.weight(1f).fillMaxSize(),
                                        )

                                        MaisRoute.GUIA -> GuiaContent(
                                            modifier = Modifier.weight(1f).fillMaxSize(),
                                        )

                                        MaisRoute.CONFIG -> ConfigScreen(
                                            state = state,
                                            onSaveKey = vm::saveProviderKey,
                                            onDeleteKey = vm::deleteProviderKey,
                                            onToggleKey = vm::toggleProviderKeyEnabled,
                                            onUpdatePriorities = vm::updateProviderPriorities,
                                            onUpdateModel = vm::updateProviderModel,
                                            onUpdateCostTier = vm::updateCostTier,
                                            onToggleAutoRoll = vm::updateAutoRollDice,
                                            onChangeWordLimit = vm::updateNarrationWordLimit,
                                            onToggleHaptics = vm::updateHapticsEnabled,
                                            onToggleHighContrast = vm::updateHighContrast,
                                            onChangeFontScale = { scale ->
                                                vm.updateAccessibility(
                                                    fontScale = scale,
                                                    highContrast = state.preferences.highContrast,
                                                    hapticsEnabled = state.preferences.hapticsEnabled,
                                                )
                                            },
                                            modifier = Modifier.weight(1f).fillMaxSize(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.showSessionZeroWizard) {
                    SessionZeroWizard(
                        isCreating = state.isProcessingTurn,
                        onDismiss = vm::dismissSessionZero,
                        onComplete = vm::createCampaignFromSessionZero,
                    )
                }

                if (state.showDiceTraySheet) {
                    DiceTraySheet(
                        pendingSession = state.pendingRollSession,
                        pendingResolvedRolls = state.pendingResolvedRolls,
                        manualDisplay = state.manualRollDisplay,
                        hapticsEnabled = state.preferences.hapticsEnabled,
                        onRollPending = vm::resolvePendingRolls,
                        onConfirmPendingToMaster = vm::confirmPendingRollsToMaster,
                        onRollManual = vm::rollManual,
                        onDismiss = vm::dismissDiceTray,
                    )
                }

                if (state.showOracleSheet) {
                    OracleAndTablesSheet(
                        lastOracleResult = state.lastOracleResult,
                        lastTableEntry = state.lastTableEntry,
                        lastTableDraw = state.lastTableDraw,
                        randomTables = state.randomTables,
                        onConsultOracle = vm::consultOracle,
                        onDrawTable = { cat, culture -> vm.drawFromTable(cat, culture) },
                        onDrawFromTableId = vm::drawFromTableById,
                        onOpenFullTables = vm::openTabelas,
                        onInjectNote = vm::injectOracleNote,
                        onDismiss = vm::dismissOracleSheet,
                    )
                }

                if (state.showCombatSheet) {
                    CombatTrackerSheet(
                        combatState = state.combatState,
                        onStartQuickCombat = vm::startQuickCombat,
                        onAdvanceTurn = vm::advanceCombatTurn,
                        onDamageCombatant = vm::adjustCombatantHp,
                        onEndCombat = vm::endCombat,
                        onDismiss = vm::dismissCombatSheet,
                    )
                }

                if (state.showQuickBagSheet) {
                    InventoryQuickSheet(
                        items = state.inventory,
                        purse = state.purse,
                        encumbrance = state.encumbrance,
                        onToggleEquip = vm::toggleEquipItem,
                        onConsumeItem = { item -> vm.adjustItemQuantity(item, -1) },
                        onOpenFullBag = { vm.selectTab(GrimorioTab.MOCHILA) },
                        onDismiss = vm::dismissQuickBagSheet,
                    )
                }
            }
        }
    }
}

private fun tabIcon(tab: GrimorioTab) = when (tab) {
    GrimorioTab.MESA -> Icons.AutoMirrored.Filled.MenuBook
    GrimorioTab.FICHA -> Icons.Filled.Person
    GrimorioTab.MOCHILA -> Icons.Filled.Backpack
    GrimorioTab.MUNDO -> Icons.Filled.Explore
    GrimorioTab.MAIS -> Icons.Filled.GridView
}

private suspend fun readUriText(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    } catch (_: Throwable) {
        null
    }
}

private suspend fun writeUriText(context: Context, uri: Uri, content: String): Boolean = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(content) }
        true
    } catch (_: Throwable) {
        false
    }
}
