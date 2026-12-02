package com.example.domain.prompts

import com.example.domain.rules.RuleModuleFlag
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

enum class AskLevel(
    val labelPtBr: String,
    val descriptionPtBr: String,
    val promptDirectivePtBr: String,
) {
    MINIMO(
        labelPtBr = "Mínimo",
        descriptionPtBr = "O Mestre só interrompe antes de agir se houver ambiguidade crítica ou risco irreversível.",
        promptDirectivePtBr = "Frequência de perguntas: MÍNIMA. Só pergunte antes de resolver se a intenção ou alvo estiver ambíguo ou houver risco letal/irreversível.",
    ),
    MODERADO(
        labelPtBr = "Moderado",
        descriptionPtBr = "Equilíbrio de mesa real: confirma arma, abordagem, alvo ou risco quando isso muda o teste ou a cena.",
        promptDirectivePtBr = "Frequência de perguntas: MODERADA. Confirme alvo, recurso, abordagem ou risco aceito sempre que a escolha do jogador alterar o desfecho.",
    ),
    DETALHISTA(
        labelPtBr = "Detalhista",
        descriptionPtBr = "Antes de testes decisivos, esclarece intenção exata, método, recurso usado e postura.",
        promptDirectivePtBr = "Frequência de perguntas: DETALHISTA. Antes de qualquer teste importante, confirme intenção, método, recurso e postura tática.",
    );

    companion object {
        fun fromRaw(raw: String): AskLevel =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MODERADO
    }
}

data class GenreSettingDef(
    val id: String,
    val labelPtBr: String,
    val summaryPtBr: String,
    val tropeCues: String,
)

@JsonClass(generateAdapter = true)
data class ToneProfile(
    val sombrioHeroico: Int = 0, // -2 Sombrio <-> +2 Heroico
    val serioLeve: Int = -1, // -2 Sério <-> +2 Leve
    val realistaEpico: Int = 0, // -2 Realista <-> +2 Épico
    val violenciaImplicitaExplicita: Int = -1, // -2 Implícita <-> +2 Explícita
    val ritmoContemplativoAcelerado: Int = 0, // -2 Contemplativo <-> +2 Acelerado
    val moralClaraCinzenta: Int = 1, // -2 Moral clara <-> +2 Moral cinzenta
) {
    fun toDirectivesPtBr(): List<String> = listOf(
        when {
            sombrioHeroico <= -2 -> "Tom muito sombrio: esperança rara, ameaças opressivas e custos reais."
            sombrioHeroico == -1 -> "Tom sombrio moderado: vitória custosa e perigo palpável."
            sombrioHeroico == 1 -> "Tom heroico: coragem e feitos notáveis brilham diante do perigo."
            sombrioHeroico >= 2 -> "Tom altamente heroico: protagonismo épico e esperança triunfante."
            else -> "Equilíbrio entre drama sombrio e esperança heroica."
        },
        when {
            serioLeve <= -1 -> "Seriedade dramática: diálogos plausíveis sem humor fora de hora."
            serioLeve >= 1 -> "Leveza presente: espaço para ironia, camaradagem e alívio cômico."
            else -> "Seriedade equilibrada com respiros pontuais."
        },
        when {
            realistaEpico <= -1 -> "Escala realista: recursos escassos, ferimentos pesam e soluções práticas vencem."
            realistaEpico >= 1 -> "Escala épica: feitos grandiosos, cenários monumentais e magia marcante."
            else -> "Escala aventureira clássica entre realismo e grandeza."
        },
        when {
            violenciaImplicitaExplicita <= -1 -> "Violência implícita: foque no impacto tático e emoção sem detalhes gráficos."
            violenciaImplicitaExplicita >= 1 -> "Violência vívida de combate sem cruzar limites de segurança."
            else -> "Combate descrito com clareza moderada."
        },
        when {
            ritmoContemplativoAcelerado <= -1 -> "Ritmo contemplativo: valorize atmosfera, viagem e investigação detalhada."
            ritmoContemplativoAcelerado >= 1 -> "Ritmo acelerado: cenas enxutas, ganchos imediatos e cortes dinâmicos."
            else -> "Ritmo alternando respiro narrativo e ação."
        },
        when {
            moralClaraCinzenta <= -1 -> "Moral clara: contrastes nítidos entre proteção aos inocentes e tirania."
            moralClaraCinzenta >= 1 -> "Moral cinzenta: facções têm razões compreensíveis e escolhas difíceis."
            else -> "Dilemas morais pontuais sem cinismo excessivo."
        },
    )
}

data class TonePresetDef(
    val id: String,
    val labelPtBr: String,
    val summaryPtBr: String,
    val profile: ToneProfile,
)

@JsonClass(generateAdapter = true)
data class PlayStyleProfile(
    val narrativeVsTactical: Int = 0, // -2 Narrativo <-> +2 Tático
    val summaryNote: String = "Equilibrado entre interpretação, exploração e desafio tático.",
)

@JsonClass(generateAdapter = true)
data class PillarScores(
    val combate: Int = 2, // 0..3
    val exploracao: Int = 2, // 0..3
    val social: Int = 2, // 0..3
    val misterio: Int = 2, // 0..3
) {
    fun toDirectivePtBr(): String {
        fun word(v: Int): String = when (v.coerceIn(0, 3)) {
            0 -> "raro"
            1 -> "baixo"
            2 -> "médio"
            else -> "alto"
        }
        return "Ênfase dos pilares — Combate: ${word(combate)}, Exploração: ${word(exploracao)}, Social: ${word(social)}, Mistério: ${word(misterio)}."
    }
}

@JsonClass(generateAdapter = true)
data class SafetyConfig(
    val lines: List<String> = listOf("Violência sexual", "Abuso contra crianças"),
    val veils: List<String> = listOf("Tortura explícita"),
    val invites: List<String> = listOf("Camaradagem sob pressão", "Mistérios antigos"),
    val customNotes: String = "",
) {
    fun toLegacyFlatList(): List<String> {
        val out = mutableListOf<String>()
        lines.forEach { out += "Linha (proibido): $it" }
        veils.forEach { out += "Véu (corte de cena): $it" }
        invites.forEach { out += "Convite (incentivar): $it" }
        if (customNotes.isNotBlank()) out += "Nota de segurança: ${customNotes.trim()}"
        return out
    }

    fun hasAnyRule(): Boolean = lines.isNotEmpty() || veils.isNotEmpty() || invites.isNotEmpty() || customNotes.isNotBlank()
}

enum class LethalityOption(
    val labelPtBr: String,
    val shortSummaryPtBr: String,
    val operationalRulePtBr: String,
) {
    NARRATIVE(
        labelPtBr = "Narrativa",
        shortSummaryPtBr = "Protagonista não morre por acaso; derrota gera captura ou custo dramático.",
        operationalRulePtBr = "Letalidade Narrativa: 0 PV gera nocaute/captura/custo narrativo em vez de morte súbita.",
    ),
    STANDARD(
        labelPtBr = "Padrão",
        shortSummaryPtBr = "Risco equilibrado; erros táticos cobram caro, mas há margem de fuga.",
        operationalRulePtBr = "Letalidade Padrão: combate exige cautela; 0 PV coloca o personagem à beira da morte se não socorrido.",
    ),
    BRUTAL(
        labelPtBr = "Brutal",
        shortSummaryPtBr = "Inimigos miram fraquezas, recursos são curtos e emboscadas são letais.",
        operationalRulePtBr = "Letalidade Brutal: inimigos agem com tática implacável; erros sem preparo podem ser fatais.",
    ),
    IRONMAN(
        labelPtBr = "Implacável",
        shortSummaryPtBr = "Sem rede de proteção: consequências permanentes até o fim da jornada.",
        operationalRulePtBr = "Letalidade Implacável: toda decisão errada pode encerrar a trajetória do personagem em definitvo.",
    );

    companion object {
        fun fromRaw(raw: String): LethalityOption =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STANDARD
    }
}

data class SessionZeroHelpEntry(
    val title: String,
    val meaningPtBr: String,
    val tableImpactPtBr: String,
    val narrationExamplePtBr: String,
)

object CampaignProfileCatalog {

    val genres: List<GenreSettingDef> = listOf(
        GenreSettingDef(
            id = "fantasia_sombria",
            labelPtBr = "Fantasia Sombria",
            summaryPtBr = "Reinos em declínio, ruínas antigas e magia perigosa.",
            tropeCues = "Fogo de tocha contra neblina densa, pactos arriscados, guildas ambíguas.",
        ),
        GenreSettingDef(
            id = "fantasia_epica",
            labelPtBr = "Fantasia Épica Clássica",
            summaryPtBr = "Grandes estradas, ordens antigas, masmorras lendárias e reinos vivos.",
            tropeCues = "Cidadelas altas, relíquias esquecidas, caravanas e fronteiras vastas.",
        ),
        GenreSettingDef(
            id = "espada_feiticaria",
            labelPtBr = "Espada & Feitiçaria",
            summaryPtBr = "Aventureiros oportunistas, templos perdidos e perigos diretos.",
            tropeCues = "Mercenários astutos, tesouros amaldiçoados, ação rápida e visceral.",
        ),
        GenreSettingDef(
            id = "intriga_urbana",
            labelPtBr = "Intriga Urbana & Guildas",
            summaryPtBr = "Cidades muradas, conspirações políticas, ladrões e contratos.",
            tropeCues = "Telhados chuvosos, tabernas com senhas, dívidas e jogos de poder.",
        ),
        GenreSettingDef(
            id = "horror_gotico",
            labelPtBr = "Horror Gótico & Sobrenatural",
            summaryPtBr = "Vilas isoladas, mistérios sobrenaturais e tensão psicológica.",
            tropeCues = "Capelas antigas, presságios, investigação cautelosa e segredos de família.",
        ),
        GenreSettingDef(
            id = "fronteira_selvagem",
            labelPtBr = "Fronteira Selvagem",
            summaryPtBr = "Expedições em ermos indomados, clima hostil e sobrevivência.",
            tropeCues = "Mapas incompletos, acampamentos noturnos, rastreamento e escassez.",
        ),
    )

    val tonePresets: List<TonePresetDef> = listOf(
        TonePresetDef(
            id = "equilibrado",
            labelPtBr = "Crônica Equilibrada",
            summaryPtBr = "Drama realista com espaço para momentos heroicos.",
            profile = ToneProfile(0, -1, 0, -1, 0, 0),
        ),
        TonePresetDef(
            id = "sombrio_brutal",
            labelPtBr = "Sombrio & Tenso",
            summaryPtBr = "Sobrevivência dura, dilemas morais cinzentos e clima opressivo.",
            profile = ToneProfile(-2, -2, -2, 1, -1, 2),
        ),
        TonePresetDef(
            id = "aventura_heroica",
            labelPtBr = "Aventura Heroica",
            summaryPtBr = "Coragem em primeiro plano, ritmo ágil e moral clara.",
            profile = ToneProfile(2, 1, 2, -1, 1, -2),
        ),
        TonePresetDef(
            id = "intriga_cinza",
            labelPtBr = "Intriga & Mistério",
            summaryPtBr = "Ritmo investigativo, facções cinzentas e tensão verbal.",
            profile = ToneProfile(-1, -1, -1, -2, -1, 2),
        ),
    )

    val commonSafetyLines: List<String> = listOf(
        "Violência sexual",
        "Abuso contra crianças",
        "Crueldade gratuita contra animais",
        "Preconceito ou discurso de ódio",
    )

    val commonSafetyVeils: List<String> = listOf(
        "Tortura explícita",
        "Romance explícito",
        "Fobias específicas (aranhas/insetos)",
        "Morte fora de tela de aliados queridos",
    )

    val commonSafetyInvites: List<String> = listOf(
        "Camaradagem sob pressão",
        "Mistérios antigos",
        "Dilemas morais sem resposta fácil",
        "Exploração de ruínas e mapas",
        "Reviravoltas políticas",
    )

    fun helpForGenre(): SessionZeroHelpEntry = SessionZeroHelpEntry(
        title = "Ambientação (Gênero)",
        meaningPtBr = "Define o cenário físico, as instituições, o nível de magia e os tipos de conflito que existem no mundo — separado do tom emocional.",
        tableImpactPtBr = "Altera os tipos de locais, ganchos, nomes e perigos que o Mestre e as tabelas sorteiam para suas cenas.",
        narrationExamplePtBr = "Em Intriga Urbana, a chuva escorre pelas gárgulas da guilda enquanto um informante sussurra um preço; em Fronteira Selvagem, você avalia pegadas frescas antes do anoitecer.",
    )

    fun helpForToneAxes(): SessionZeroHelpEntry = SessionZeroHelpEntry(
        title = "Eixos de Tom da Mesa",
        meaningPtBr = "Controla como a história é contada: se o mundo pune erros ou exalta heróis, quão sério é o clima, quão explícito é o combate e a velocidade da cena.",
        tableImpactPtBr = "Cada eixo gera uma regra operacional direta nas instruções do Mestre, moldando descrições, diálogos de NPCs e consequências.",
        narrationExamplePtBr = "Tom Sombrio: 'O ferreiro limpa o sangue da bigorna sem olhar para você: ninguém sobrevive de graça aqui.' Tom Heroico: 'Mesmo ferido, seu escudo segura o portão enquanto a aldeia aplaude.'",
    )

    fun helpForLethality(option: LethalityOption): SessionZeroHelpEntry = when (option) {
        LethalityOption.NARRATIVE -> SessionZeroHelpEntry(
            title = "Letalidade: Narrativa",
            meaningPtBr = "Seu personagem não morre por um único dado ruim; derrotas transformam a história em captura, perda de aliados ou dívida.",
            tableImpactPtBr = "Zerar PV ativa nocaute ou complicação dramática em vez de encerrar a campanha.",
            narrationExamplePtBr = "'A lâmina atinge seu ombro e tudo escurece. Quando você acorda, está acorrentado no porão do contrabandista — sem sua bolsa.'",
        )
        LethalityOption.STANDARD -> SessionZeroHelpEntry(
            title = "Letalidade: Padrão",
            meaningPtBr = "Risco justo de RPG clássico: preparação importa e decisões ruins cobram preço real, com chance de recuo.",
            tableImpactPtBr = "Dano alto pode causar ferimentos graves e 0 PV exige socorro rápido.",
            narrationExamplePtBr = "'O golpe abre um corte fundo (-6 PV). Você ainda respira, mas recuar pelo corredor estreito pode ser sua única saída.'",
        )
        LethalityOption.BRUTAL -> SessionZeroHelpEntry(
            title = "Letalidade: Brutal",
            meaningPtBr = "O mundo não nivela encontros para serem fáceis; inimigos usam vantagem numérica, armadilhas e fogo focado.",
            tableImpactPtBr = "CDs e ameaças seguem a lógica do cenário; lutar sem vantagem tática custa caro.",
            narrationExamplePtBr = "'Os dois besteiros no telhado não hesitam: um mira sua perna enquanto o outro grita para fecharem o portão de ferro.'",
        )
        LethalityOption.IRONMAN -> SessionZeroHelpEntry(
            title = "Letalidade: Implacável",
            meaningPtBr = "Modo sobrevivência sem concessões: toda falha grave cobra consequência permanente, podendo encerrar a trajetória do herói.",
            tableImpactPtBr = "Recursos escassos, inimigos implacáveis e risco real de morte definitiva.",
            narrationExamplePtBr = "'Sem tocha e cercado no poço gelado, cada movimento no escuro decide se seu nome voltará à superfície.'",
        )
    }

    fun helpForPillars(): SessionZeroHelpEntry = SessionZeroHelpEntry(
        title = "Pilares da Campanha (0–3)",
        meaningPtBr = "Indica ao Mestre o quanto você quer encontrar Combate, Exploração, Interação Social e Mistério ao longo das sessões.",
        tableImpactPtBr = "Pilares em 3 aparecem com frequência nos ganchos e cenas; pilares em 0 só surgem se você mesmo os iniciar.",
        narrationExamplePtBr = "Com Mistério 3 e Combate 1, uma taverna oferece mais bilhetes cifrados e suspeitos nervosos do que brigas gratuitas.",
    )

    fun helpForSafety(): SessionZeroHelpEntry = SessionZeroHelpEntry(
        title = "Segurança: Linhas, Véus e Convites",
        meaningPtBr = "Linhas são temas que nunca entram no jogo; Véus acontecem fora de cena (corte elegante); Convites são motivos que você quer ver com frequência.",
        tableImpactPtBr = "O Mestre trata Linhas como proibição rígida, Véus como corte de câmera e usa seus Convites para enriquecer ganchos.",
        narrationExamplePtBr = "Se 'Tortura explícita' estiver em Véus, o Mestre narra: 'Horas depois do interrogatório, o prisioneiro enfim revela o código do cofre.'",
    )

    fun helpForModule(flag: RuleModuleFlag): SessionZeroHelpEntry = when (flag) {
        RuleModuleFlag.CLASSIC_D20 -> SessionZeroHelpEntry(
            title = flag.labelPtBr,
            meaningPtBr = "Núcleo matemático com atributos (FOR..CAR), perícias, bônus de proficiência, CA e limite de carga.",
            tableImpactPtBr = "Todos os testes usam 1d20 + modificadores reais da sua ficha contra uma CD transparente.",
            narrationExamplePtBr = "'Teste de Furtividade (DES +2 + Prof +2 = +4) contra CD 15 para atravessar o pátio sem alertar o vigia.'",
        )
        RuleModuleFlag.WOUNDS -> SessionZeroHelpEntry(
            title = flag.labelPtBr,
            meaningPtBr = "Quando um único ataque tira 25% ou 50% dos seus PV máximos, cria um ferimento persistente na ficha.",
            tableImpactPtBr = "Ferimentos leves aplicam -1 e graves aplicam -3 nos testes até serem tratados; 4 ferimentos causam colapso.",
            narrationExamplePtBr = "'A garra rasga seu flanco (-8 PV): além da dor, você ganha um Ferimento Grave (-3 em testes) até cuidar da sutura.'",
        )
        RuleModuleFlag.STRESS -> SessionZeroHelpEntry(
            title = flag.labelPtBr,
            meaningPtBr = "Mede desgaste mental e horror sob pressão em uma trilha de 0 a 10 pontos.",
            tableImpactPtBr = "Atingir 6 de Estresse deixa você Abalado (-1); atingir 10 impõe Amedrontado (Desvantagem) até descansar.",
            narrationExamplePtBr = "'O sussurro vindo do poço gela sua espinha (+2 Estresse). Suas mãos tremem ao acender o lampião.'",
        )
    }

    fun helpForAskLevel(): SessionZeroHelpEntry = SessionZeroHelpEntry(
        title = "Frequência de Perguntas do Mestre",
        meaningPtBr = "Define o quão detalhista o Mestre será ao confirmar intenção, arma ou abordagem antes de rolar dados.",
        tableImpactPtBr = "Fica salvo na campanha e pode ser ajustado a qualquer momento na tela Mestre.",
        narrationExamplePtBr = "Em Detalhista, antes de arrombar uma porta, o Mestre confirma se você usa o pé-de-cabra ou tenta sem barulho com gazua.",
    )
}

object SampleNarrationGenerator {
    fun generateSample(
        genreLabel: String,
        tone: ToneProfile,
        lethality: LethalityOption,
        pillars: PillarScores,
    ): String {
        val settingLine = when {
            genreLabel.contains("Intriga", ignoreCase = true) ->
                "Sob a garoa dos telhados de ardósia, dois emissários trocam selos falsos atrás da estalagem."
            genreLabel.contains("Horror", ignoreCase = true) ->
                "O sino da capela range sem vento enquanto uma névoa espessa cobre as lápides inclinadas."
            genreLabel.contains("Fronteira", ignoreCase = true) ->
                "Entre pinheiros quebrados pela nevasca, fumaça fina sobe de um acampamento abandonado às pressas."
            genreLabel.contains("Espada", ignoreCase = true) ->
                "No átrio saqueado do templo de bronze, um mercenário fere a própria palma para abrir a laje."
            else ->
                "Na entrada úmida das catacumbas antigas, sua tocha ilumina runas gastas e pegadas recentes na poeira."
        }

        val toneLine = when {
            tone.sombrioHeroico <= -1 && tone.moralClaraCinzenta >= 1 ->
                "O vigia ferido oferece metade da chave se você prometer deixá-lo fugir antes que os saqueadores retornem."
            tone.sombrioHeroico >= 1 ->
                "Um prisioneiro ergue os olhos e reconhece seu brasão; o portão ainda pode cair antes da guarda chegar."
            tone.serioLeve >= 1 ->
                "Um corvo pousa no capacete caído e grasna exatamente quando você tenta parecer discreto."
            else ->
                "O peso da escolha recai nos detalhes: o som de passos apressados ecoa na escadaria ao lado."
        }

        val focusCue = when {
            pillars.misterio >= 3 -> "Há um padrão oculto nas marcas da parede."
            pillars.social >= 3 -> "Um sorriso cauteloso pode abrir mais portas que o aço."
            pillars.combate >= 3 -> "Sua lâmina pode ser a última linha entre você e a emboscada."
            else -> "O caminho adiante se divide entre segurança incerta e descoberta."
        }

        val lethalityCue = when (lethality) {
            LethalityOption.NARRATIVE -> "Você sabe que qualquer tropeço deixará dívidas, não o fim súbito."
            LethalityOption.BRUTAL, LethalityOption.IRONMAN -> "Um erro aqui pode custar sangue real e recursos sem volta."
            LethalityOption.STANDARD -> "Você mede o risco com cuidado."
        }

        return "$settingLine $toneLine $focusCue $lethalityCue O que você faz?"
    }
}

object CampaignProfileCodecs {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val toneAdapter = moshi.adapter(ToneProfile::class.java)
    private val styleAdapter = moshi.adapter(PlayStyleProfile::class.java)
    private val pillarsAdapter = moshi.adapter(PillarScores::class.java)
    private val safetyAdapter = moshi.adapter(SafetyConfig::class.java)

    fun parseTone(json: String): ToneProfile = parseOrDefault(json, toneAdapter, ToneProfile())
    fun toJson(tone: ToneProfile): String = toneAdapter.toJson(tone)

    fun parsePlayStyle(json: String): PlayStyleProfile = parseOrDefault(json, styleAdapter, PlayStyleProfile())
    fun toJson(style: PlayStyleProfile): String = styleAdapter.toJson(style)

    fun parsePillars(json: String): PillarScores = parseOrDefault(json, pillarsAdapter, PillarScores())
    fun toJson(pillars: PillarScores): String = pillarsAdapter.toJson(pillars)

    fun parseSafety(json: String, legacyLinesAndVeils: List<String> = emptyList()): SafetyConfig {
        if (json.isNotBlank() && json.trim() != "{}") {
            try {
                safetyAdapter.fromJson(json)?.let { return it }
            } catch (_: Throwable) {
            }
        }
        return if (legacyLinesAndVeils.isNotEmpty()) {
            SafetyConfig(lines = legacyLinesAndVeils, veils = emptyList(), invites = emptyList())
        } else {
            SafetyConfig()
        }
    }

    fun toJson(safety: SafetyConfig): String = safetyAdapter.toJson(safety)

    private fun <T> parseOrDefault(json: String, adapter: com.squareup.moshi.JsonAdapter<T>, default: T): T {
        if (json.isBlank() || json.trim() == "{}") return default
        return try {
            adapter.fromJson(json) ?: default
        } catch (_: Throwable) {
            default
        }
    }
}
