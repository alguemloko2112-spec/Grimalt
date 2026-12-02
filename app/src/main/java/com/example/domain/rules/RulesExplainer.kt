package com.example.domain.rules

import com.example.data.db.entities.RollLogEntity
import com.example.domain.dice.AdvantageMode
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class DcScaleEntry(
    val dc: Int,
    val labelPtBr: String,
    val examplePtBr: String,
)

data class RulesGlossaryTopic(
    val id: String,
    val category: String,
    val title: String,
    val shortFormula: String,
    val detailPtBr: String,
    val tableExamplePtBr: String,
    val tags: List<String> = emptyList(),
)

data class ModuleImpactSimulation(
    val module: RuleModuleFlag,
    val enabledAfterToggle: Boolean,
    val impactSummaryPtBr: String,
    val affectedMechanics: List<String>,
)

data class RollBreakdownStep(
    val label: String,
    val formula: String,
    val deltaText: String,
)

data class RollMathExplanation(
    val title: String,
    val expression: String,
    val diceValuesText: String,
    val naturalHighlight: String?,
    val finalTotal: Int,
    val dcText: String?,
    val verdictText: String?,
    val steps: List<RollBreakdownStep>,
)

class RulesExplainer(
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) {
    private val intListAdapter = moshi.adapter<List<Int>>(
        Types.newParameterizedType(List::class.java, Integer::class.javaObjectType)
    )

    fun buildDcScaleTable(): List<DcScaleEntry> = listOf(
        DcScaleEntry(5, "Muito Fácil", "Saltar um muro baixo ou lembrar algo óbvio."),
        DcScaleEntry(10, "Fácil / Padrão", "Escalar uma corda com nós ou persuadir alguém neutro."),
        DcScaleEntry(15, "Moderado", "Abrir uma fechadura comum ou detectar emboscada cautelosa."),
        DcScaleEntry(20, "Difícil", "Nadar em correnteza violenta ou convencer guarda desconfiado."),
        DcScaleEntry(25, "Muito Difícil", "Decifrar runas arcanas corrompidas sob combate."),
        DcScaleEntry(30, "Quase Impossível", "Feito lendário no limite das capacidades mortais."),
    )

    fun buildGlossaryTopics(
        ruleset: RulesetPack,
        enabledModules: Set<String>,
        houseRules: String = "",
    ): List<RulesGlossaryTopic> {
        val woundsOn = RuleModuleFlag.WOUNDS.id in enabledModules
        val stressOn = RuleModuleFlag.STRESS.id in enabledModules
        val profAt1 = 2
        val topics = mutableListOf(
            RulesGlossaryTopic(
                id = "testes_cd",
                category = "Testes & Dados",
                title = "Testes d20 e Dificuldade (CD)",
                shortFormula = "1d20 + Modificador de Atributo + Bônus de Proficiência ≥ CD",
                detailPtBr = "Sempre que o desfecho tiver risco real e incerteza, o app rola 1d20 em código e soma os modificadores da sua ficha. Igualar ou superar a CD significa sucesso.",
                tableExamplePtBr = "Destreza 14 (+2) + Furtividade (+$profAt1) contra vigia atento (CD 15): precisa tirar 11+ no dado.",
                tags = listOf("d20", "cd", "teste", "check", "save", "pericia", "dificuldade"),
            ),
            RulesGlossaryTopic(
                id = "vantagem_desvantagem",
                category = "Testes & Dados",
                title = "Vantagem e Desvantagem",
                shortFormula = "2d20 -> mantém o maior (Vantagem) ou o menor (Desvantagem)",
                detailPtBr = "Condições favoráveis concedem Vantagem; obstáculos ou estados debilitantes impõem Desvantagem. Se houver ambos ao mesmo tempo, eles se anulam e você rola 1d20 normal.",
                tableExamplePtBr = "Atacar de tocaia (Vantagem) enquanto Envenenado (Desvantagem) cancela para 1d20 normal.",
                tags = listOf("vantagem", "desvantagem", "adv", "dis"),
            ),
            RulesGlossaryTopic(
                id = "criticos",
                category = "Testes & Dados",
                title = "Crítico (20 Natural) e Falha Crítica (1 Natural)",
                shortFormula = "20 no d20 = sucesso automático • 1 no d20 = falha automática",
                detailPtBr = "Quando o dado bruto mostra 20, o teste vence a CD mesmo que o total fosse menor (e em ataques causa impacto ampliado). Quando mostra 1, o teste falha e gera uma complicação na cena.",
                tableExamplePtBr = "Você precisa de 19 contra CD 25, rola 20 natural: consegue com resultado dramático.",
                tags = listOf("critico", "20", "1", "natural", "falha critica"),
            ),
            RulesGlossaryTopic(
                id = "atributos_modificador",
                category = "Ficha",
                title = "Atributos e Modificador",
                shortFormula = "Modificador = piso((Valor − 10) / 2)",
                detailPtBr = "Os atributos (${ruleset.attributes.joinToString(", ") { it.code }}) definem o modificador aplicado aos testes. A cada +2 pontos acima de 10, você ganha +1 no modificador.",
                tableExamplePtBr = "Valor 10 → +0 | Valor 12 → +1 | Valor 14 → +2 | Valor 16 → +3 | Valor 8 → −1.",
                tags = listOf("atributo", "modificador", "forca", "destreza", "constituicao", "inteligencia", "sabedoria", "carisma"),
            ),
            RulesGlossaryTopic(
                id = "proficiencia",
                category = "Ficha",
                title = "Bônus de Proficiência",
                shortFormula = "+2 (Nv 1–4), +3 (Nv 5–8), +4 (Nv 9–12)...",
                detailPtBr = "Perícias marcadas na sua ficha somam o Bônus de Proficiência ao modificador do atributo correspondente. Fórmula: 2 + ((nível − 1) / 4).",
                tableExamplePtBr = "Personagem nível 5 com Sabedoria 12 (+1) e Percepção marcada rola 1d20 + 4.",
                tags = listOf("proficiencia", "nivel", "pericia", "bonus"),
            ),
            RulesGlossaryTopic(
                id = "defesa_ca",
                category = "Combate",
                title = "Defesa / Classe de Armadura (CA)",
                shortFormula = "Base (${ruleset.baseDefense}) + Mod(${ruleset.defenseAttribute}) ou armadura da ficha",
                detailPtBr = "A Defesa representa quão difícil é acertar você com um ataque direto. O app usa o maior valor entre a Defesa base da ficha e (${ruleset.baseDefense} + modificador de ${ruleset.defenseAttribute}).",
                tableExamplePtBr = "DES 14 (+2) com base ${ruleset.baseDefense} garante Defesa ${ruleset.baseDefense + 2}.",
                tags = listOf("defesa", "ca", "armadura", "ataque", "combate"),
            ),
            RulesGlossaryTopic(
                id = "descanso",
                category = "Tempo & Recuperação",
                title = "Descanso Curto e Descanso Longo",
                shortFormula = "Curto (${ruleset.shortRestMinutes}m): ${ruleset.shortRestHealDice}+CON | Longo (${ruleset.longRestMinutes / 60}h): PV cheios",
                detailPtBr = "Descanso Curto recupera ${ruleset.shortRestHealDice} + mod. CON${if (stressOn) " e alivia ${ruleset.stressModule.shortRestStressRelief} de Estresse" else ""}. Descanso Longo restaura todos os PV${if (stressOn) ", alivia ${ruleset.stressModule.longRestStressRelief} de Estresse" else ""} e limpa Exausto/Abalado.",
                tableExamplePtBr = "Com CON 14 (+2), um Descanso Curto rolando 5 cura 7 PV imediatamente.",
                tags = listOf("descanso", "cura", "curto", "longo", "pv", "recuperacao"),
            ),
            RulesGlossaryTopic(
                id = "carga_mochila",
                category = "Inventário",
                title = "Carga, Peso (kg) e Espaços (Slots)",
                shortFormula = "Peso máx = FOR × ${ruleset.carryCapacityPerStr} kg • Slots máx = máx(6, FOR)",
                detailPtBr = "Itens na Mochila e no Cinto contam para peso e slots. Itens guardados em Montaria/Alforje ou Baú/Cofre não sobrecarregam seu personagem durante a exploração.",
                tableExamplePtBr = "FOR 12 permite carregar até ${12 * ruleset.carryCapacityPerStr} kg e 12 slots antes de ficar Sobrecarregado.",
                tags = listOf("carga", "peso", "slot", "mochila", "inventario", "sobrecarregado"),
            ),
            RulesGlossaryTopic(
                id = "ferimentos",
                category = "Módulos Opcionais",
                title = "Módulo: Ferimentos Graves ${if (woundsOn) "(ATIVO)" else "(DESLIGADO)"}",
                shortFormula = "Leve ≥ ${(ruleset.woundModule.lightWoundThresholdFraction * 100).toInt()}% PV (${ruleset.woundModule.lightWoundPenalty}) • Grave ≥ ${(ruleset.woundModule.heavyWoundThresholdFraction * 100).toInt()}% PV (${ruleset.woundModule.heavyWoundPenalty})",
                detailPtBr = "Quando ativo, golpes que removem grande fração dos PV máximos geram ferimentos persistentes que penalizam testes até serem tratados. ${ruleset.woundModule.maxWoundsBeforeCollapse} ferimentos causam colapso.",
                tableExamplePtBr = "Com 20 PV máx, sofrer 10 de dano em um golpe gera Ferimento Grave (${ruleset.woundModule.heavyWoundPenalty} em testes).",
                tags = listOf("ferimento", "ferimentos", "wounds", "colapso", "modulo"),
            ),
            RulesGlossaryTopic(
                id = "estresse",
                category = "Módulos Opcionais",
                title = "Módulo: Estresse e Ruptura ${if (stressOn) "(ATIVO)" else "(DESLIGADO)"}",
                shortFormula = "Abalado ≥ ${ruleset.stressModule.shakenThreshold} • Colapso/Amedrontado ≥ ${ruleset.stressModule.breakThreshold} (Máx ${ruleset.stressModule.baseMaxStress})",
                detailPtBr = "Quando ativo, horrores, pressão psicológica e exaustão somam Estresse. Ao atingir os limiares, seu personagem ganha condições que dificultam testes.",
                tableExamplePtBr = "Ao chegar a ${ruleset.stressModule.shakenThreshold} de Estresse, você fica Abalado (−1 em testes) até descansar.",
                tags = listOf("estresse", "stress", "abalado", "ruptura", "medo", "modulo"),
            ),
        )

        if (ruleset.conditions.isNotEmpty()) {
            val condSummary = ruleset.conditions.joinToString("\n") { c ->
                val pen = if (c.checkPenalty != 0) "${c.checkPenalty} em testes" else "sem penalidade fixa"
                val dis = if (c.disadvantageOnChecks) " + Desvantagem" else ""
                "• ${c.name}: $pen$dis"
            }
            topics += RulesGlossaryTopic(
                id = "condicoes",
                category = "Condições",
                title = "Condições Ativas do Sistema (${ruleset.conditions.size})",
                shortFormula = "Penalidades numéricas e Desvantagem automática em testes",
                detailPtBr = "Condições aplicadas na ficha alteram automaticamente os cálculos no RulesEngine:\n$condSummary",
                tableExamplePtBr = "Envenenado força Desvantagem em todos os testes até ser curado.",
                tags = listOf("condicao", "condicoes", "envenenado", "caido", "atordoado", "exausto", "abalado"),
            )
        }

        if (houseRules.isNotBlank()) {
            topics += RulesGlossaryTopic(
                id = "house_rules",
                category = "Mesa",
                title = "Regras da Casa da Campanha",
                shortFormula = "Acordo personalizado desta campanha",
                detailPtBr = houseRules.trim(),
                tableExamplePtBr = "Injetado continuamente nas instruções do Mestre.",
                tags = listOf("casa", "house", "acordo", "custom", "campanha"),
            )
        }

        return topics
    }

    fun lookupRule(
        query: String,
        ruleset: RulesetPack,
        enabledModules: Set<String>,
        houseRules: String = "",
    ): List<RulesGlossaryTopic> {
        val topics = buildGlossaryTopics(ruleset, enabledModules, houseRules)
        val clean = query.trim().lowercase()
        if (clean.isBlank()) return topics
        val terms = clean.split(Regex("""\s+""")).filter { it.isNotBlank() }
        return topics.filter { topic ->
            val haystack = buildString {
                append(topic.title.lowercase()).append(' ')
                append(topic.category.lowercase()).append(' ')
                append(topic.shortFormula.lowercase()).append(' ')
                append(topic.detailPtBr.lowercase()).append(' ')
                append(topic.tags.joinToString(" ").lowercase())
            }
            terms.all { haystack.contains(it) } || terms.any { term -> topic.tags.any { it.contains(term) } }
        }
    }

    fun simulateModuleToggle(
        module: RuleModuleFlag,
        enabledAfterToggle: Boolean,
        ruleset: RulesetPack,
    ): ModuleImpactSimulation {
        return when (module) {
            RuleModuleFlag.CLASSIC_D20 -> ModuleImpactSimulation(
                module = module,
                enabledAfterToggle = enabledAfterToggle,
                impactSummaryPtBr = if (enabledAfterToggle) {
                    "Ativa o núcleo completo de atributos, perícias, CA e carga do sistema ${ruleset.name}."
                } else {
                    "Atenção: desligar o núcleo d20 mantém apenas rolagens básicas sem referência completa do pacote."
                },
                affectedMechanics = listOf("Atributos", "Perícias", "CD 5–30", "Capacidade de Carga"),
            )
            RuleModuleFlag.WOUNDS -> ModuleImpactSimulation(
                module = module,
                enabledAfterToggle = enabledAfterToggle,
                impactSummaryPtBr = if (enabledAfterToggle) {
                    "Golpes acima de ${(ruleset.woundModule.lightWoundThresholdFraction * 100).toInt()}% / ${(ruleset.woundModule.heavyWoundThresholdFraction * 100).toInt()}% dos PV máximos passam a criar Ferimentos (${ruleset.woundModule.lightWoundPenalty} / ${ruleset.woundModule.heavyWoundPenalty})."
                } else {
                    "Desativa criação automática e penalidades de Ferimentos Graves; dano afeta apenas PV atuais."
                },
                affectedMechanics = listOf("Modificador de Testes", "Dano Alto", "Limite de Colapso"),
            )
            RuleModuleFlag.STRESS -> ModuleImpactSimulation(
                module = module,
                enabledAfterToggle = enabledAfterToggle,
                impactSummaryPtBr = if (enabledAfterToggle) {
                    "Habilita ganho de Estresse com condições Abalado (${ruleset.stressModule.shakenThreshold}) e Amedrontado (${ruleset.stressModule.breakThreshold})."
                } else {
                    "Ignora deltas de Estresse em cena e desativa condições automáticas de ruptura psicológica."
                },
                affectedMechanics = listOf("Estresse", "Abalado / Amedrontado", "Recuperação no Descanso"),
            )
        }
    }

    fun explainRollLog(
        log: RollLogEntity,
        sheet: CharacterSheetState?,
        ruleset: RulesetPack,
    ): RollMathExplanation {
        val rawDice = try {
            intListAdapter.fromJson(log.individualRollsJson).orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        val advMode = AdvantageMode.entries.firstOrNull { it.name == log.advantageMode } ?: AdvantageMode.NORMAL
        val diceSum = log.total - log.modifier
        val naturalDie = rawDice.firstOrNull()
        val isD20 = log.expression.contains("d20", ignoreCase = true)
        val natHighlight = when {
            isD20 && log.kind != "DAMAGE" && rawDice.contains(20) && advMode == AdvantageMode.ADVANTAGE -> "20 Natural!"
            isD20 && log.kind != "DAMAGE" && naturalDie == 20 && advMode == AdvantageMode.NORMAL -> "20 Natural (Crítico)!"
            isD20 && log.kind != "DAMAGE" && naturalDie == 1 && advMode == AdvantageMode.NORMAL -> "1 Natural (Falha Crítica)"
            else -> null
        }

        val steps = mutableListOf<RollBreakdownStep>()
        val advLabel = when (advMode) {
            AdvantageMode.ADVANTAGE -> "Vantagem (maior de 2d20)"
            AdvantageMode.DISADVANTAGE -> "Desvantagem (menor de 2d20)"
            AdvantageMode.NORMAL -> "Rolagem padrão"
        }
        steps += RollBreakdownStep(
            label = "Dados rolados ($advLabel)",
            formula = if (rawDice.isNotEmpty()) rawDice.joinToString(", ") else log.expression,
            deltaText = "$diceSum",
        )

        if (sheet != null && log.kind in setOf("CHECK", "SAVE", "ATTACK")) {
            val prof = 2 + ((max(1, sheet.level) - 1) / 4)
            steps += RollBreakdownStep(
                label = "Modificador total aplicado da ficha",
                formula = "Atributo + Proficiência (+$prof se proficiente) − Penalidades",
                deltaText = formatSigned(log.modifier),
            )
            if (sheet.wounds.isNotEmpty()) {
                val woundPen = sheet.wounds.sumOf {
                    when (it.severity) {
                        WoundSeverity.LIGHT -> ruleset.woundModule.lightWoundPenalty
                        WoundSeverity.HEAVY -> ruleset.woundModule.heavyWoundPenalty
                    }
                }
                if (woundPen != 0) {
                    steps += RollBreakdownStep(
                        label = "Penalidade por ferimentos ativos (${sheet.wounds.size})",
                        formula = sheet.wounds.joinToString(", ") { it.severity.labelPtBr },
                        deltaText = formatSigned(woundPen),
                    )
                }
            }
            if (sheet.conditions.isNotEmpty()) {
                steps += RollBreakdownStep(
                    label = "Condições na ficha",
                    formula = sheet.conditions.joinToString(", "),
                    deltaText = "Ativas",
                )
            }
        } else if (log.modifier != 0) {
            steps += RollBreakdownStep(
                label = "Modificador fixo",
                formula = log.expression,
                deltaText = formatSigned(log.modifier),
            )
        }

        val dcText = log.dc?.let { "CD $it" }
        val verdictText = when (log.success) {
            true -> "SUCESSO" + (log.dc?.let { " (margem +${log.total - it})" } ?: "")
            false -> "FALHA" + (log.dc?.let { " (faltaram ${it - log.total})" } ?: "")
            null -> null
        }

        return RollMathExplanation(
            title = log.reason.ifBlank { "Rolagem ${log.kind}" },
            expression = log.expression,
            diceValuesText = if (rawDice.isEmpty()) "$diceSum" else "[${rawDice.joinToString(", ")}]",
            naturalHighlight = natHighlight,
            finalTotal = log.total,
            dcText = dcText,
            verdictText = verdictText,
            steps = steps,
        )
    }

    fun formatAttributeModifier(score: Int): String {
        val mod = floor((score - 10) / 2.0).toInt()
        return formatSigned(mod)
    }

    private fun formatSigned(value: Int): String = if (value >= 0) "+$value" else "$value"
}
