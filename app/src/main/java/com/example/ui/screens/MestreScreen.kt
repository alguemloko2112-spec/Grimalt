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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.domain.prompts.AskLevel
import com.example.domain.prompts.CampaignProfileCatalog
import com.example.domain.prompts.CampaignProfileCodecs
import com.example.domain.prompts.LethalityOption
import com.example.domain.prompts.MasterPromptComposer
import com.example.domain.prompts.PillarScores
import com.example.domain.prompts.PlayStyleProfile
import com.example.domain.prompts.SafetyConfig
import com.example.domain.prompts.SampleNarrationGenerator
import com.example.domain.prompts.ToneProfile
import com.example.domain.rules.RuleModuleFlag
import com.example.ui.GrimorioUiState
import com.example.ui.components.EmptyChronicledState
import com.example.ui.components.GrimorioCard
import com.example.ui.components.GrimorioSectionHeader
import com.example.ui.components.HelpTipButton
import com.example.ui.components.StatusPill
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MestreScreen(
    state: GrimorioUiState,
    promptComposer: MasterPromptComposer,
    onSaveConfig: (
        genreTone: String,
        toneProfile: ToneProfile,
        playStyleProfile: PlayStyleProfile,
        pillars: PillarScores,
        lethalityLevel: String,
        safetyConfig: SafetyConfig,
        askLevel: AskLevel,
        houseRules: String,
        campaignBible: String,
        styleGuide: String,
    ) -> Unit,
    modifier: Modifier = Modifier,
) {
    val campaign = state.activeCampaign
    if (campaign == null) {
        EmptyChronicledState(
            icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = "Mestre sem Campanha Ativa",
            tip = "Abra ou crie uma campanha para ajustar tom, pilares, perguntas do Mestre e Regras da Casa.",
            modifier = modifier.padding(16.dp),
        )
        return
    }

    var genreTone by remember(campaign.id, campaign.genreTone) { mutableStateOf(campaign.genreTone) }
    var toneProfile by remember(campaign.id, campaign.toneProfileJson) {
        mutableStateOf(CampaignProfileCodecs.parseTone(campaign.toneProfileJson))
    }
    var playStyleProfile by remember(campaign.id, campaign.playStyleProfileJson) {
        mutableStateOf(CampaignProfileCodecs.parsePlayStyle(campaign.playStyleProfileJson))
    }
    var pillars by remember(campaign.id, campaign.pillarsJson) {
        mutableStateOf(CampaignProfileCodecs.parsePillars(campaign.pillarsJson))
    }
    var lethality by remember(campaign.id, campaign.lethalityLevel) {
        mutableStateOf(LethalityOption.fromRaw(campaign.lethalityLevel))
    }
    var safety by remember(campaign.id, campaign.safetyConfigJson) {
        mutableStateOf(CampaignProfileCodecs.parseSafety(campaign.safetyConfigJson))
    }
    var askLevel by remember(campaign.id, campaign.askLevel) {
        mutableStateOf(AskLevel.fromRaw(campaign.askLevel))
    }
    var houseRules by remember(campaign.id, campaign.houseRules) {
        mutableStateOf(campaign.houseRules)
    }
    var campaignBible by remember(campaign.id, campaign.campaignBible) {
        mutableStateOf(campaign.campaignBible)
    }
    var styleGuide by remember(campaign.id, campaign.styleGuide) {
        mutableStateOf(campaign.styleGuide)
    }
    var showPromptPreview by remember { mutableStateOf(false) }
    var samplePreview by remember { mutableStateOf<String?>(null) }

    val activeModulesLabel = state.enabledModules
        .mapNotNull { id -> RuleModuleFlag.entries.firstOrNull { it.id == id }?.labelPtBr }
        .joinToString(" + ")

    val composed = remember(
        campaign.title,
        genreTone,
        campaignBible,
        styleGuide,
        lethality,
        playStyleProfile,
        activeModulesLabel,
        state.preferences.narrationWordLimit,
        toneProfile,
        pillars,
        safety,
        askLevel,
        houseRules,
    ) {
        promptComposer.compose(
            campaignTitle = campaign.title,
            genreTone = genreTone,
            campaignBible = campaignBible,
            styleGuide = styleGuide,
            lethalityLevel = lethality.name,
            playStyle = playStyleProfile.summaryNote,
            activeRuleModulesLabel = activeModulesLabel,
            narrationWordLimit = state.preferences.narrationWordLimit,
            toneProfile = toneProfile,
            pillars = pillars,
            safetyConfig = safety,
            askLevel = askLevel,
            houseRules = houseRules,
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
                    title = "Mestre & Tom da Campanha",
                    subtitle = "${campaign.title} • Prompt total: ${composed.totalEstimatedTokens} tokens",
                    trailing = {
                        Button(
                            onClick = {
                                onSaveConfig(
                                    genreTone,
                                    toneProfile,
                                    playStyleProfile,
                                    pillars,
                                    lethality.name,
                                    safety,
                                    askLevel,
                                    houseRules,
                                    campaignBible,
                                    styleGuide,
                                )
                            },
                            modifier = Modifier.testTag("mestre_save_btn"),
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Salvar")
                        }
                    },
                )
            }

            // 1. Genre vs Tone
            item {
                GrimorioCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Ambientação (Gênero)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        HelpTipButton(CampaignProfileCatalog.helpForGenre(), testTag = "mestre_help_genre")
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
            }

            // 2. Tone Axes + Presets
            item {
                GrimorioCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Tom da Narração (6 Eixos)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        HelpTipButton(CampaignProfileCatalog.helpForToneAxes(), testTag = "mestre_help_tone")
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
                        modifier = Modifier.fillMaxWidth().testTag("mestre_sample_btn"),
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
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
            }

            // 3. Ask Level + Lethality + Pillars
            item {
                GrimorioCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Perguntas do Mestre",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        HelpTipButton(CampaignProfileCatalog.helpForAskLevel(), testTag = "mestre_help_ask")
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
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

                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Letalidade: ${lethality.labelPtBr}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        HelpTipButton(CampaignProfileCatalog.helpForLethality(lethality))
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
                        text = lethality.shortSummaryPtBr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Pilares da Campanha (0–3)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        HelpTipButton(CampaignProfileCatalog.helpForPillars())
                    }
                    PillarStepper("Combate", pillars.combate) { pillars = pillars.copy(combate = it) }
                    PillarStepper("Exploração", pillars.exploracao) { pillars = pillars.copy(exploracao = it) }
                    PillarStepper("Social", pillars.social) { pillars = pillars.copy(social = it) }
                    PillarStepper("Mistério", pillars.misterio) { pillars = pillars.copy(misterio = it) }
                }
            }

            // 4. House Rules + Bible + Safety Notes
            item {
                GrimorioCard {
                    Text(
                        text = "Regras da Casa (${houseRules.length}/600)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedTextField(
                        value = houseRules,
                        onValueChange = { if (it.length <= 600) houseRules = it },
                        label = { Text("Acordos livres da mesa (até 600 caracteres)") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().testTag("mestre_house_rules_input"),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = campaignBible,
                        onValueChange = { campaignBible = it },
                        label = { Text("Bíblia da Campanha") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = styleGuide,
                        onValueChange = { styleGuide = it },
                        label = { Text("Guia de Estilo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 5. Layered "Instruções do Mestre" Transparent Preview
            item {
                GrimorioCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Instruções do Mestre (Preview em Camadas)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "Total estimado enviado no system prompt: ${composed.totalEstimatedTokens} tokens",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        OutlinedButton(
                            onClick = { showPromptPreview = !showPromptPreview },
                            modifier = Modifier.testTag("mestre_toggle_prompt_preview_btn"),
                        ) {
                            Icon(Icons.Filled.Visibility, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(if (showPromptPreview) "Ocultar" else "Inspecionar")
                        }
                    }

                    if (showPromptPreview) {
                        Spacer(Modifier.height(8.dp))
                        composed.layers.forEach { layer ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = layer.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        StatusPill(text = "~${layer.estimatedTokens} tok")
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = layer.content,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
internal fun ToneAxisSlider(
    leftLabel: String,
    rightLabel: String,
    value: Int,
    onChange: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(leftLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = when {
                    value < 0 -> "$leftLabel (${value})"
                    value > 0 -> "$rightLabel (+$value)"
                    else -> "Neutro (0)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(rightLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(-2, 2)) },
            valueRange = -2f..2f,
            steps = 3,
        )
    }
}

@Composable
internal fun PillarStepper(
    label: String,
    value: Int,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (0..3).forEach { level ->
                FilterChip(
                    selected = value == level,
                    onClick = { onChange(level) },
                    label = { Text("$level") },
                )
            }
        }
    }
}
