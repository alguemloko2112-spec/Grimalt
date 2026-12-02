package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.orchestrator.SessionZeroConfig
import com.example.domain.prompts.AskLevel
import com.example.domain.prompts.CampaignProfileCatalog
import com.example.domain.prompts.LethalityOption
import com.example.domain.prompts.PillarScores
import com.example.domain.prompts.PlayStyleProfile
import com.example.domain.prompts.SafetyConfig
import com.example.domain.prompts.SampleNarrationGenerator
import com.example.domain.prompts.ToneProfile
import com.example.domain.rules.RuleModuleFlag
import com.example.ui.components.GrimorioCard
import com.example.ui.components.HelpTipButton

private enum class SafetyBucket(val labelPtBr: String) {
    NEUTRO("Neutro"),
    LINHA("Linha (Nunca)"),
    VEU("Véu (Fora de cena)"),
    CONVITE("Convite (Destacar)"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SessionZeroWizard(
    isCreating: Boolean,
    onDismiss: () -> Unit,
    onComplete: (SessionZeroConfig) -> Unit,
) {
    var step by remember { mutableIntStateOf(1) }

    // Step 1: World, Genre & Tone
    var title by remember { mutableStateOf("As Brumas de Valéria") }
    var premise by remember {
        mutableStateOf("Um antigo porto cercado por nevoeiro sobrenatural onde guildas e cultos disputam relíquias perdidas.")
    }
    var genreTone by remember { mutableStateOf("Fantasia Sombria") }
    var toneProfile by remember { mutableStateOf(ToneProfile()) }
    var samplePreview by remember { mutableStateOf<String?>(null) }

    // Step 2: Table rules, pillars, lethality, safety, askLevel
    var pillars by remember { mutableStateOf(PillarScores()) }
    var lethality by remember { mutableStateOf(LethalityOption.STANDARD) }
    var askLevel by remember { mutableStateOf(AskLevel.MODERADO) }
    var styleAxis by remember { mutableIntStateOf(0) }
    var houseRules by remember { mutableStateOf("") }
    var customLines by remember { mutableStateOf("") }
    var woundsEnabled by remember { mutableStateOf(true) }
    var stressEnabled by remember { mutableStateOf(true) }

    val safetyTopics = remember {
        listOf(
            "Violência sexual" to SafetyBucket.LINHA,
            "Abuso contra crianças" to SafetyBucket.LINHA,
            "Tortura explícita" to SafetyBucket.VEU,
            "Fobias específicas (aranhas/afogamento)" to SafetyBucket.NEUTRO,
            "Intriga política" to SafetyBucket.CONVITE,
            "Mistério sobrenatural" to SafetyBucket.CONVITE,
        )
    }
    val topicStates = remember {
        mutableStateMapOf<String, SafetyBucket>().apply {
            safetyTopics.forEach { (k, v) -> put(k, v) }
        }
    }

    // Step 3: Protagonist & Start
    var characterName by remember { mutableStateOf("Kael") }
    var characterArchetype by remember { mutableStateOf("Patrulheiro da Vigília") }
    var startingLocation by remember { mutableStateOf("Estalagem da Bruma") }
    var aiCompanion by remember { mutableStateOf(false) }
    var companionName by remember { mutableStateOf("Vesper") }

    BackHandler(enabled = !isCreating) {
        if (step > 1) step -= 1 else onDismiss()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Sessão Zero — Passo $step de 3", color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = when (step) {
                                1 -> "Ambientação, Gênero e Tom"
                                2 -> "Pilares, Postura do Mestre e Segurança"
                                else -> "Protagonista e Ponto de Partida"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        enabled = !isCreating,
                        onClick = { if (step > 1) step -= 1 else onDismiss() },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LinearProgressIndicator(
                progress = { step / 3f },
                modifier = Modifier.fillMaxWidth(),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (step) {
                    1 -> {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Título da Crônica") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("sz_title_input"),
                        )
                        OutlinedTextField(
                            value = premise,
                            onValueChange = { premise = it },
                            label = { Text("Premissa do Mundo") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        GrimorioCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Gênero / Ambientação",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                HelpTipButton(CampaignProfileCatalog.helpForGenre(), testTag = "sz_help_genre")
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CampaignProfileCatalog.genres.forEach { g ->
                                    FilterChip(
                                        selected = genreTone.equals(g.labelPtBr, ignoreCase = true),
                                        onClick = { genreTone = g.labelPtBr },
                                        label = { Text(g.labelPtBr) },
                                    )
                                }
                            }
                        }

                        GrimorioCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Tom da Narração (Presets & Eixos)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                HelpTipButton(CampaignProfileCatalog.helpForToneAxes(), testTag = "sz_help_tone")
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CampaignProfileCatalog.tonePresets.forEach { preset ->
                                    FilterChip(
                                        selected = toneProfile == preset.profile,
                                        onClick = { toneProfile = preset.profile },
                                        label = { Text(preset.labelPtBr) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            ToneAxisSlider("Sombrio", "Heroico", toneProfile.sombrioHeroico) {
                                toneProfile = toneProfile.copy(sombrioHeroico = it)
                            }
                            ToneAxisSlider("Sério", "Leve", toneProfile.serioLeve) {
                                toneProfile = toneProfile.copy(serioLeve = it)
                            }
                            ToneAxisSlider("Realista", "Épico", toneProfile.realistaEpico) {
                                toneProfile = toneProfile.copy(realistaEpico = it)
                            }
                            ToneAxisSlider("Violência Implícita", "Explícita", toneProfile.violenciaImplicitaExplicita) {
                                toneProfile = toneProfile.copy(violenciaImplicitaExplicita = it)
                            }
                            ToneAxisSlider("Contemplativo", "Acelerado", toneProfile.ritmoContemplativoAcelerado) {
                                toneProfile = toneProfile.copy(ritmoContemplativoAcelerado = it)
                            }
                            ToneAxisSlider("Moral Clara", "Moral Cinzenta", toneProfile.moralClaraCinzenta) {
                                toneProfile = toneProfile.copy(moralClaraCinzenta = it)
                            }

                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    samplePreview = SampleNarrationGenerator.generateSample(
                                        genreLabel = genreTone,
                                        tone = toneProfile,
                                        lethality = lethality,
                                        pillars = pillars,
                                    )
                                },
                                modifier = Modifier.fillMaxWidth().testTag("sz_sample_btn"),
                            ) {
                                Text("Ler uma amostra")
                            }
                            samplePreview?.let { sample ->
                                Spacer(Modifier.height(8.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    shape = MaterialTheme.shapes.small,
                                ) {
                                    Text(
                                        text = sample,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(12.dp).testTag("sz_sample_preview"),
                                    )
                                }
                            }
                        }
                    }

                    2 -> {
                        GrimorioCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Pilares da Campanha (0–3)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                HelpTipButton(CampaignProfileCatalog.helpForPillars(), testTag = "sz_help_pillars")
                            }
                            PillarStepper("Combate", pillars.combate) { pillars = pillars.copy(combate = it) }
                            PillarStepper("Exploração", pillars.exploracao) { pillars = pillars.copy(exploracao = it) }
                            PillarStepper("Social", pillars.social) { pillars = pillars.copy(social = it) }
                            PillarStepper("Mistério", pillars.misterio) { pillars = pillars.copy(misterio = it) }
                        }

                        GrimorioCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Letalidade: ${lethality.labelPtBr}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                HelpTipButton(CampaignProfileCatalog.helpForLethality(lethality), testTag = "sz_help_lethality")
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                LethalityOption.entries.forEach { opt ->
                                    FilterChip(
                                        selected = lethality == opt,
                                        onClick = { lethality = opt },
                                        label = { Text(opt.labelPtBr) },
                                    )
                                }
                            }
                            Text(
                                text = lethality.operationalRulePtBr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Perguntas do Mestre",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                HelpTipButton(CampaignProfileCatalog.helpForAskLevel(), testTag = "sz_help_ask")
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AskLevel.entries.forEach { lvl ->
                                    FilterChip(
                                        selected = askLevel == lvl,
                                        onClick = { askLevel = lvl },
                                        label = { Text(lvl.labelPtBr) },
                                    )
                                }
                            }
                            Text(
                                text = askLevel.descriptionPtBr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        GrimorioCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Linhas, Véus & Convites",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                HelpTipButton(CampaignProfileCatalog.helpForSafety(), testTag = "sz_help_safety")
                            }
                            safetyTopics.forEach { (topic, _) ->
                                val current = topicStates[topic] ?: SafetyBucket.NEUTRO
                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                    Text(topic, style = MaterialTheme.typography.labelLarge)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        SafetyBucket.entries.forEach { bucket ->
                                            FilterChip(
                                                selected = current == bucket,
                                                onClick = { topicStates[topic] = bucket },
                                                label = { Text(bucket.labelPtBr, style = MaterialTheme.typography.labelSmall) },
                                            )
                                        }
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = customLines,
                                onValueChange = { customLines = it },
                                label = { Text("Outras linhas extras (separadas por vírgula)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        GrimorioCard {
                            Text(
                                text = "Módulos de Regras & Regras da Casa",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = woundsEnabled, onCheckedChange = { woundsEnabled = it })
                                Text(RuleModuleFlag.WOUNDS.labelPtBr, modifier = Modifier.weight(1f))
                                HelpTipButton(CampaignProfileCatalog.helpForModule(RuleModuleFlag.WOUNDS))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = stressEnabled, onCheckedChange = { stressEnabled = it })
                                Text(RuleModuleFlag.STRESS.labelPtBr, modifier = Modifier.weight(1f))
                                HelpTipButton(CampaignProfileCatalog.helpForModule(RuleModuleFlag.STRESS))
                            }
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = houseRules,
                                onValueChange = { if (it.length <= 600) houseRules = it },
                                label = { Text("Regras da Casa (${houseRules.length}/600)") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    else -> {
                        OutlinedTextField(
                            value = characterName,
                            onValueChange = { characterName = it },
                            label = { Text("Nome do Protagonista") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("sz_char_name_input"),
                        )
                        OutlinedTextField(
                            value = characterArchetype,
                            onValueChange = { characterArchetype = it },
                            label = { Text("Arquétipo / Classe / Ocupação") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = startingLocation,
                            onValueChange = { startingLocation = it },
                            label = { Text("Local Inicial") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        GrimorioCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Companheiro Controlado pela IA", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Inclui um aliado com ficha própria nas cenas iniciais.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(checked = aiCompanion, onCheckedChange = { aiCompanion = it })
                            }
                            if (aiCompanion) {
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = companionName,
                                    onValueChange = { companionName = it },
                                    label = { Text("Nome do Companheiro") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Wizard Navigation
            Surface(
                tonalElevation = 3.dp,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (step > 1) {
                        OutlinedButton(
                            enabled = !isCreating,
                            onClick = { step -= 1 },
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) {
                            Text("Anterior")
                        }
                    } else {
                        OutlinedButton(
                            enabled = !isCreating,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) {
                            Text("Cancelar")
                        }
                    }

                    if (step < 3) {
                        Button(
                            onClick = { step += 1 },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("sz_next_btn"),
                        ) {
                            Text("Avançar")
                        }
                    } else {
                        Button(
                            enabled = !isCreating && title.isNotBlank() && characterName.isNotBlank(),
                            onClick = {
                                val extraLines = customLines.split(",")
                                    .map { it.trim() }
                                    .filter { it.isNotBlank() }
                                val linesList = topicStates.filterValues { it == SafetyBucket.LINHA }.keys.toList() + extraLines
                                val veilsList = topicStates.filterValues { it == SafetyBucket.VEU }.keys.toList()
                                val invitesList = topicStates.filterValues { it == SafetyBucket.CONVITE }.keys.toList()
                                val safety = SafetyConfig(
                                    lines = linesList.distinct(),
                                    veils = veilsList.distinct(),
                                    invites = invitesList.distinct(),
                                )
                                val modules = buildSet {
                                    add(RuleModuleFlag.CLASSIC_D20.id)
                                    if (woundsEnabled) add(RuleModuleFlag.WOUNDS.id)
                                    if (stressEnabled) add(RuleModuleFlag.STRESS.id)
                                }
                                val styleCode = when {
                                    styleAxis <= -1 -> "NARRATIVE"
                                    styleAxis >= 1 -> "TACTICAL"
                                    else -> "BALANCED"
                                }
                                onComplete(
                                    SessionZeroConfig(
                                        campaignTitle = title.trim(),
                                        genreTone = genreTone,
                                        settingPremise = premise.trim(),
                                        lethalityLevel = lethality.name,
                                        playStyle = styleCode,
                                        linesAndVeils = safety.toLegacyFlatList(),
                                        aiCompanionsEnabled = aiCompanion,
                                        enabledRuleModules = modules,
                                        characterName = characterName.trim(),
                                        characterArchetype = characterArchetype.trim(),
                                        startingLocationName = startingLocation.trim().ifBlank { "Estalagem da Bruma" },
                                        companionName = companionName.takeIf { aiCompanion },
                                        toneProfile = toneProfile,
                                        playStyleProfile = PlayStyleProfile(narrativeVsTactical = styleAxis),
                                        pillars = pillars,
                                        safetyConfig = safety,
                                        askLevel = askLevel,
                                        houseRules = houseRules.trim().take(600),
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("sz_finish_btn"),
                        ) {
                            if (isCreating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.height(20.dp).width(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Text("Iniciar Crônica")
                            }
                        }
                    }
                }
            }
        }
    }
}
