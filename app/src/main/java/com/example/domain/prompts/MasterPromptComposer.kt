package com.example.domain.prompts

import com.example.domain.context.TokenEstimator

data class PromptLayer(
    val id: String,
    val title: String,
    val content: String,
    val estimatedTokens: Int,
)

data class ComposedMasterInstructions(
    val layers: List<PromptLayer>,
    val fullText: String,
    val totalEstimatedTokens: Int,
)

class MasterPromptComposer(
    private val estimator: TokenEstimator = TokenEstimator(),
) {
    fun compose(
        campaignTitle: String,
        genreTone: String,
        campaignBible: String,
        styleGuide: String,
        lethalityLevel: String,
        playStyle: String,
        activeRuleModulesLabel: String,
        narrationWordLimit: Int,
        toneProfile: ToneProfile = ToneProfile(),
        pillars: PillarScores = PillarScores(),
        safetyConfig: SafetyConfig = SafetyConfig(),
        legacyLinesAndVeils: List<String> = emptyList(),
        askLevel: AskLevel = AskLevel.MODERADO,
        houseRules: String = "",
    ): ComposedMasterInstructions {
        val layers = mutableListOf<PromptLayer>()

        fun addLayer(id: String, title: String, body: String) {
            val clean = body.trim()
            if (clean.isEmpty()) return
            layers += PromptLayer(
                id = id,
                title = title,
                content = clean,
                estimatedTokens = estimator.estimate(clean),
            )
        }

        // Layer 1: Core Master rules & output protocol
        addLayer(
            id = "core_protocol",
            title = "1. Regras Base & Protocolo do Mestre",
            body = MasterSystemPrompt.build(narrationWordLimit),
        )

        // Layer 2: Campaign Bible & Setting
        val bibleBlock = buildString {
            appendLine("[BÍBLIA DA CAMPANHA]")
            appendLine("Campanha: $campaignTitle | Ambientação/Gênero: $genreTone")
            appendLine("Estilo: $playStyle | Módulos ativos: $activeRuleModulesLabel")
            if (campaignBible.isNotBlank()) appendLine(campaignBible.trim())
            if (styleGuide.isNotBlank()) appendLine("Guia de Estilo: ${styleGuide.trim()}")
        }
        addLayer(
            id = "campaign_bible",
            title = "2. Ambientação & Bíblia da Campanha",
            body = bibleBlock,
        )

        // Layer 3: Operational Tone & Pillars
        val toneBlock = buildString {
            appendLine("[TOM & PILARES OPERACIONAIS]")
            toneProfile.toDirectivesPtBr().forEach { appendLine("- $it") }
            appendLine("- ${pillars.toDirectivePtBr()}")
        }
        addLayer(
            id = "tone_pillars",
            title = "3. Eixos de Tom & Pilares",
            body = toneBlock,
        )

        // Layer 4: Lethality & Question Policy
        val lethalityOption = LethalityOption.fromRaw(lethalityLevel)
        val policyBlock = buildString {
            appendLine("[CONDUÇÃO & LETALIDADE]")
            appendLine("- ${lethalityOption.operationalRulePtBr}")
            appendLine("- ${askLevel.promptDirectivePtBr}")
        }
        addLayer(
            id = "conduct_lethality",
            title = "4. Letalidade & Postura de Mesa",
            body = policyBlock,
        )

        // Layer 5: Safety (Lines, Veils, Invites)
        val effectiveSafety = if (safetyConfig.hasAnyRule()) {
            safetyConfig
        } else if (legacyLinesAndVeils.isNotEmpty()) {
            SafetyConfig(lines = legacyLinesAndVeils, veils = emptyList(), invites = emptyList())
        } else null

        if (effectiveSafety != null && effectiveSafety.hasAnyRule()) {
            val safetyText = buildString {
                appendLine("[LINHAS, VÉUS & CONVITES]")
                if (effectiveSafety.lines.isNotEmpty()) {
                    appendLine("LINHAS (bloqueio absoluto, nunca incluir): ${effectiveSafety.lines.joinToString("; ")}")
                }
                if (effectiveSafety.veils.isNotEmpty()) {
                    appendLine("VÉUS (corte elegante fora de cena): ${effectiveSafety.veils.joinToString("; ")}")
                }
                if (effectiveSafety.invites.isNotEmpty()) {
                    appendLine("CONVITES (temas bem-vindos): ${effectiveSafety.invites.joinToString("; ")}")
                }
                if (effectiveSafety.customNotes.isNotBlank()) {
                    appendLine("Observações da mesa: ${effectiveSafety.customNotes.trim()}")
                }
            }
            addLayer(
                id = "safety",
                title = "5. Linhas, Véus & Convites",
                body = safetyText,
            )
        }

        // Layer 6: House Rules (max 600 chars)
        val trimmedHouse = houseRules.trim().take(600)
        if (trimmedHouse.isNotBlank()) {
            addLayer(
                id = "house_rules",
                title = "6. Regras da Casa",
                body = "[REGRAS DA CASA]\n$trimmedHouse",
            )
        }

        val full = layers.joinToString("\n\n") { it.content }
        return ComposedMasterInstructions(
            layers = layers,
            fullText = full,
            totalEstimatedTokens = estimator.estimate(full),
        )
    }
}
