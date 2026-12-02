package com.example.domain.random

import com.example.domain.dice.AdvantageMode
import com.example.domain.dice.DiceEngine
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.UUID

enum class OracleLikelihood(
    val labelPtBr: String,
    val targetPercent: Int,
) {
    QUASE_CERTO("Quase certo", 85),
    PROVAVEL("Provável", 65),
    EQUILIBRADO("Equilibrado (50/50)", 50),
    IMPROVAVEL("Improvável", 35),
    QUASE_IMPOSSIVEL("Quase impossível", 15),
}

enum class OracleAnswer(val labelPtBr: String) {
    SIM_E("Sim, e..."),
    SIM("Sim"),
    SIM_MAS("Sim, mas..."),
    NAO_MAS("Não, mas..."),
    NAO("Não"),
    NAO_E("Não, e..."),
}

data class OracleResult(
    val question: String,
    val likelihood: OracleLikelihood,
    val roll100: Int,
    val answer: OracleAnswer,
)

enum class RandomTableCategory(val labelPtBr: String) {
    ENCOUNTER("Encontro"),
    COMPLICATION("Complicação"),
    WEATHER("Clima"),
    RUMOR("Rumor"),
    NAME_POOL("Nomes"),
    LOCATION("Local"),
    NPC_TRAIT("Traço de NPC"),
    LOOT("Saque"),
    HOOK("Gancho"),
    RANDOM_EVENT("Evento Aleatório"),
}

enum class AntiRepeatMode(
    val labelPtBr: String,
    val descriptionPtBr: String,
) {
    LAST_N("Últimos N", "Evita repetir os últimos N resultados (limitado a tamanho - 1)."),
    EXHAUST_ALL("Esgotar tudo", "Sorteia todas as entradas ativas antes de reiniciar o ciclo."),
    OFF("Desligada", "Permite repetições livres a qualquer momento.");

    companion object {
        fun fromRaw(raw: String): AntiRepeatMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LAST_N
    }
}

enum class TableDieType(
    val label: String,
    val sides: Int,
) {
    D6("d6", 6),
    D8("d8", 8),
    D10("d10", 10),
    D12("d12", 12),
    D20("d20", 20),
    D66("d66", 36),
    D100("d100", 100);

    fun rollDisplay(diceEngine: DiceEngine): Int {
        return if (this == D66) {
            val tens = diceEngine.roll("1d6", AdvantageMode.NORMAL).total
            val ones = diceEngine.roll("1d6", AdvantageMode.NORMAL).total
            tens * 10 + ones
        } else {
            diceEngine.roll("1d$sides", AdvantageMode.NORMAL).total
        }
    }

    companion object {
        fun fromRaw(raw: String): TableDieType =
            entries.firstOrNull {
                it.label.equals(raw.trim(), ignoreCase = true) ||
                    it.name.equals(raw.trim(), ignoreCase = true)
            } ?: D20
    }
}

@JsonClass(generateAdapter = true)
data class RandomTableEntry(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val weight: Int = 1,
    val tags: List<String> = emptyList(),
    val active: Boolean = true,
    val pinned: Boolean = false,
    val banned: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class RandomTableJsonTransfer(
    val id: String? = null,
    val title: String,
    val category: String,
    val cultureOrBiome: String,
    val dieType: String = "d20",
    val antiRepeatMode: String = "LAST_N",
    val antiRepeatWindow: Int = 5,
    val entries: List<RandomTableEntry>,
)

data class TableDrawResult(
    val category: RandomTableCategory,
    val cultureOrBiome: String,
    val entry: String,
    val updatedRecentlyUsed: List<String>,
    val rolledNumber: Int? = null,
    val entryId: String? = null,
)

data class BuiltInRandomTableDef(
    val id: String,
    val title: String,
    val category: RandomTableCategory,
    val cultureOrBiome: String,
    val dieType: TableDieType,
    val entries: List<String>,
)

object RandomTableCodec {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val entryListType = Types.newParameterizedType(List::class.java, RandomTableEntry::class.java)
    private val entryListAdapter = moshi.adapter<List<RandomTableEntry>>(entryListType)
    private val stringListAdapter = moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java)
    )
    private val transferAdapter = moshi.adapter(RandomTableJsonTransfer::class.java)

    fun parseEntries(json: String, fallbackBuiltInId: String? = null): List<RandomTableEntry> {
        if (json.isBlank()) return emptyList()
        try {
            val structured = entryListAdapter.fromJson(json)
            if (!structured.isNullOrEmpty() && structured.any { it.text.isNotBlank() }) {
                return structured.filter { it.text.isNotBlank() }
            }
        } catch (_: Throwable) {
        }
        return try {
            stringListAdapter.fromJson(json).orEmpty()
                .filter { it.isNotBlank() }
                .mapIndexed { idx, txt ->
                    RandomTableEntry(
                        id = "${fallbackBuiltInId ?: "legacy"}_$idx",
                        text = txt.trim(),
                    )
                }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun encodeEntries(entries: List<RandomTableEntry>): String = entryListAdapter.toJson(entries)

    fun parseHistory(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        return try {
            stringListAdapter.fromJson(json).orEmpty().filter { it.isNotBlank() }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun encodeHistory(history: List<String>): String = stringListAdapter.toJson(history)

    fun parseMultilineEntries(rawText: String): List<RandomTableEntry> {
        return rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { line ->
                RandomTableEntry(
                    id = UUID.randomUUID().toString(),
                    text = line,
                )
            }
            .toList()
    }

    fun exportCsv(entries: List<RandomTableEntry>): String {
        val sb = StringBuilder("text,weight,tags,active,pinned,banned\n")
        for (entry in entries) {
            val escapedText = "\"${entry.text.replace("\"", "\"\"")}\""
            val escapedTags = "\"${entry.tags.joinToString(";").replace("\"", "\"\"")}\""
            sb.append("$escapedText,${entry.weight.coerceAtLeast(1)},$escapedTags,${entry.active},${entry.pinned},${entry.banned}\n")
        }
        return sb.toString()
    }

    fun importCsv(rawCsv: String): List<RandomTableEntry> {
        val lines = rawCsv.lineSequence().map { it.trimEnd() }.filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) return emptyList()
        val startIdx = if (lines.first().lowercase().startsWith("text,")) 1 else 0
        val result = mutableListOf<RandomTableEntry>()
        for (i in startIdx until lines.size) {
            val cols = parseCsvLine(lines[i])
            val text = cols.getOrNull(0)?.trim().orEmpty()
            if (text.isBlank()) continue
            val weight = cols.getOrNull(1)?.trim()?.toIntOrNull()?.coerceIn(1, 20) ?: 1
            val tags = cols.getOrNull(2)?.split(";")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            val active = cols.getOrNull(3)?.trim()?.toBooleanStrictOrNull() ?: true
            val pinned = cols.getOrNull(4)?.trim()?.toBooleanStrictOrNull() ?: false
            val banned = cols.getOrNull(5)?.trim()?.toBooleanStrictOrNull() ?: false
            result += RandomTableEntry(
                id = UUID.randomUUID().toString(),
                text = text,
                weight = weight,
                tags = tags,
                active = active,
                pinned = pinned,
                banned = banned,
            )
        }
        return result
    }

    fun exportJson(transfer: RandomTableJsonTransfer): String = transferAdapter.toJson(transfer)

    fun importJson(rawJson: String): RandomTableJsonTransfer? {
        return try {
            transferAdapter.fromJson(rawJson.trim())
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    cur.append('"')
                    i += 2
                    continue
                }
                inQuotes = !inQuotes
            } else if (ch == ',' && !inQuotes) {
                out += cur.toString()
                cur.clear()
            } else {
                cur.append(ch)
            }
            i++
        }
        out += cur.toString()
        return out
    }
}

class RandomTablesAndOracle(
    private val diceEngine: DiceEngine = DiceEngine(),
) {
    fun consultOracle(
        question: String,
        likelihood: OracleLikelihood = OracleLikelihood.EQUILIBRADO,
    ): OracleResult {
        val roll = diceEngine.roll("1d100", AdvantageMode.NORMAL).total
        val target = likelihood.targetPercent
        val answer = when {
            roll <= (target * 0.25).toInt().coerceAtLeast(5) -> OracleAnswer.SIM_E
            roll <= (target - 10).coerceAtLeast(1) -> OracleAnswer.SIM
            roll <= target -> OracleAnswer.SIM_MAS
            roll <= (target + 12).coerceAtMost(95) -> OracleAnswer.NAO_MAS
            roll >= 92 -> OracleAnswer.NAO_E
            else -> OracleAnswer.NAO
        }
        return OracleResult(
            question = question,
            likelihood = likelihood,
            roll100 = roll,
            answer = answer,
        )
    }

    fun drawAvoidingRepeats(
        category: RandomTableCategory,
        cultureOrBiome: String,
        entries: List<String>,
        recentlyUsed: List<String>,
        maxRecentHistory: Int = 8,
    ): TableDrawResult {
        require(entries.isNotEmpty()) { "Tabela aleatória vazia para $category/$cultureOrBiome" }
        val distinctCount = entries.distinct().size
        val effectiveWindow = if (distinctCount <= 1 || maxRecentHistory <= 0) {
            0
        } else {
            minOf(maxRecentHistory, distinctCount - 1)
        }
        val activeBlocked = if (effectiveWindow == 0) {
            emptySet()
        } else {
            recentlyUsed.takeLast(effectiveWindow).toSet()
        }
        val lastDrawn = recentlyUsed.lastOrNull()
        val candidates = entries.filterNot { it in activeBlocked }.ifEmpty {
            if (distinctCount > 1 && lastDrawn != null) {
                entries.filterNot { it == lastDrawn }.ifEmpty { entries }
            } else {
                entries
            }
        }
        val idx = diceEngine.roll("1d${candidates.size}", AdvantageMode.NORMAL).total - 1
        val chosen = candidates[idx.coerceIn(0, candidates.lastIndex)]
        val updatedRecent = if (effectiveWindow == 0) {
            emptyList()
        } else {
            (recentlyUsed + chosen).takeLast(effectiveWindow)
        }
        return TableDrawResult(
            category = category,
            cultureOrBiome = cultureOrBiome,
            entry = chosen,
            updatedRecentlyUsed = updatedRecent,
        )
    }

    fun drawFromStructuredEntries(
        category: RandomTableCategory,
        cultureOrBiome: String,
        entries: List<RandomTableEntry>,
        recentlyUsedTexts: List<String>,
        antiRepeatMode: AntiRepeatMode = AntiRepeatMode.LAST_N,
        antiRepeatWindow: Int = 5,
        dieType: TableDieType = TableDieType.D20,
    ): TableDrawResult {
        val eligible = entries.filter { it.active && !it.banned && it.text.isNotBlank() }
        require(eligible.isNotEmpty()) { "Nenhuma entrada ativa disponível para $category/$cultureOrBiome" }

        val rolledDisplay = dieType.rollDisplay(diceEngine)
        val distinctEligibleCount = eligible.map { it.text }.distinct().size
        val lastDrawn = recentlyUsedTexts.lastOrNull()

        val (candidates, nextHistory) = when (antiRepeatMode) {
            AntiRepeatMode.OFF -> {
                eligible to recentlyUsedTexts
            }
            AntiRepeatMode.EXHAUST_ALL -> {
                val usedSet = recentlyUsedTexts.toSet()
                val remaining = eligible.filterNot { it.text in usedSet }
                val pool = if (remaining.isNotEmpty()) {
                    remaining
                } else if (distinctEligibleCount > 1 && lastDrawn != null) {
                    eligible.filterNot { it.text == lastDrawn }.ifEmpty { eligible }
                } else {
                    eligible
                }
                val chosen = pickWeighted(pool)
                val nextHist = if (remaining.size <= 1) {
                    // Cycle resets, keeping only the latest item to prevent back-to-back repeat across cycle boundary
                    listOf(chosen.text)
                } else {
                    (recentlyUsedTexts + chosen.text).distinct()
                }
                return TableDrawResult(
                    category = category,
                    cultureOrBiome = cultureOrBiome,
                    entry = chosen.text,
                    updatedRecentlyUsed = nextHist,
                    rolledNumber = rolledDisplay,
                    entryId = chosen.id,
                )
            }
            AntiRepeatMode.LAST_N -> {
                val effectiveWindow = if (distinctEligibleCount <= 1 || antiRepeatWindow <= 0) {
                    0
                } else {
                    minOf(antiRepeatWindow, distinctEligibleCount - 1)
                }
                val blocked = if (effectiveWindow == 0) emptySet() else recentlyUsedTexts.takeLast(effectiveWindow).toSet()
                val pool = eligible.filterNot { it.text in blocked }.ifEmpty {
                    if (distinctEligibleCount > 1 && lastDrawn != null) {
                        eligible.filterNot { it.text == lastDrawn }.ifEmpty { eligible }
                    } else {
                        eligible
                    }
                }
                val chosen = pickWeighted(pool)
                val updatedHist = if (effectiveWindow == 0) {
                    emptyList()
                } else {
                    (recentlyUsedTexts + chosen.text).takeLast(effectiveWindow)
                }
                return TableDrawResult(
                    category = category,
                    cultureOrBiome = cultureOrBiome,
                    entry = chosen.text,
                    updatedRecentlyUsed = updatedHist,
                    rolledNumber = rolledDisplay,
                    entryId = chosen.id,
                )
            }
        }

        val chosen = pickWeighted(candidates)
        return TableDrawResult(
            category = category,
            cultureOrBiome = cultureOrBiome,
            entry = chosen.text,
            updatedRecentlyUsed = nextHistory,
            rolledNumber = rolledDisplay,
            entryId = chosen.id,
        )
    }

    private fun pickWeighted(pool: List<RandomTableEntry>): RandomTableEntry {
        if (pool.size == 1) return pool.first()
        val weights = pool.map { entry ->
            val base = entry.weight.coerceIn(1, 20)
            if (entry.pinned) base * 2 else base
        }
        val totalWeight = weights.sum().coerceAtLeast(1)
        val roll = diceEngine.roll("1d$totalWeight", AdvantageMode.NORMAL).total
        var acc = 0
        for (i in pool.indices) {
            acc += weights[i]
            if (roll <= acc) return pool[i]
        }
        return pool.last()
    }

    companion object {
        val builtInWeather = listOf(
            "Neblina espessa e úmida que abafa passos a dez metros",
            "Chuva fina persistente com cheiro de cinza e ozônio",
            "Vento cortante do norte carregando folhas secas",
            "Céu plúmbeo e abafado antes de uma tempestade elétrica",
            "Noite límpida com lua crescente e frio seco",
            "Garoa gelada que transforma estradas de terra em lama",
            "Rajadas intermitentes que apagam tochas descobertas",
            "Mormaço parado com zumbido constante de insetos",
            "Granizo leve batendo contra telhados e escudos",
            "Orvalho denso cobrindo trilhas e apagando rastros recentes",
            "Nuvens baixas escuras anunciando aguaceiro em minutos",
            "Brisa salobra vinda da costa ou de águas subterrâneas",
            "Frio cortante ao amanhecer com geada sobre pedras e raízes",
            "Clarão súbito no horizonte seguido de trovão distante",
            "Tempo estranhamente imóvel, sem pássaros nem vento",
            "Chuva forte e ruidosa que encobre gritos e armadilhas",
            "Céu alaranjado ao poente tingindo a neblina de cobre",
            "Vento uivante canalizado por desfiladeiros e becos",
            "Umidade pesada que embaça lentes e enferruja fechos",
            "Sol pálido filtrando entre galhos ou torres altas",
        )

        val builtInWeatherSwamp = listOf(
            "Bruma fétida sobe da turfa reduzindo a visão a cinco passos",
            "Chuva morna e pegajosa enche poças onde algo se move",
            "Nuvem densa de mosquitos acompanha cada luz acesa",
            "Calor úmido sufocante sem qualquer corrente de ar",
            "Gases do pântano brilham em tons azulados ao entardecer",
            "Tromba d'água súbita faz o nível dos canais subir rápido",
            "Vento pesado traz cheiro de madeira podre e ervas doces",
            "Garora incessante torna tábuas e raízes escorregadias",
            "Silêncio súbito nos sapos e garças anuncia predador próximo",
            "Nevoeiro leitoso oculta atoleiros até o último passo",
            "Sol forte abre frestas no dossel e faz o brejo ferver em vapor",
            "Trovoada seca sacode o lodo sem derramar uma gota",
            "Frio inesperado da madrugada congela a superfície rasa",
            "Rajada úmida derruba musgo espesso dos ciprestes",
            "Céu cor de enxofre reflete nas águas paradas",
            "Chuva fina tingida de fuligem de queimada distante",
            "Maresia estagnada sobe pela maré do mangue",
            "Pólen espesso flutua sobre juncos dificultando a respiração",
            "Clarão distante revela silhuetas entre os salgueiros",
            "Brisa noturna fresca traz alívio breve entre as sombras",
        )

        val builtInComplications = listOf(
            "Uma patrulha ou vigia muda de rota mais cedo que o esperado",
            "Um suprimento essencial está danificado ou adulterado",
            "Um aliado local cobra um favor antigo imediatamente",
            "A saída planejada desaba ou é trancada por fora",
            "Um terceiro grupo aparece disputando o mesmo objetivo",
            "Uma pista verdadeira vem acompanhada de uma armadilha silenciosa",
            "Uma testemunha inocente reconhece você no pior momento",
            "O mecanismo exige uma peça que ficou na mochila ou no acampamento",
            "O barulho atrai curiosos ou predadores da área vizinha",
            "Um ferimento antigo ou exaustão reaparece na hora decisiva",
            "A moeda ou salvo-conduto oferecido está fora de circulação ou marcado",
            "Um informante entrega metade da verdade e foge pelos fundos",
            "O prazo encurta pela metade por causa de um mensageiro rápido",
            "Uma porta antes aberta foi reforçada com corrente e cadeado",
            "O objeto procurado está nas mãos de alguém influente da cena",
            "Um incêndio pequeno ameaça destruir documentos ou suprimentos",
            "A ponte ou escada suporta apenas uma pessoa por vez",
            "Um cão de guarda ou corvo treinado dá o alarme",
            "A chuva ou escuridão apaga marcas e sinais recém-anotados",
            "O adversário aceita negociar, mas exige garantia imediata",
        )

        val builtInEncounters = listOf(
            "Mensageiro ferido tentando ocultar uma carta lacrada",
            "Mercador ambulante com mercadoria roubada de uma guilda",
            "Bando de saqueadores discutindo a divisão de um espólio",
            "Sacerdote errante alertando sobre sinais no subsolo",
            "Animal feroz faminto rondando restos de acampamento",
            "Espião disfarçado observando viajantes à distância",
            "Carroça com roda quebrada cercada por guardas nervosos",
            "Patrulha local cobrando pedágio improvisado em nome do conselho",
            "Coletor de ervas tentando resgatar uma cesta perto de ninho perigoso",
            "Desertor armado trocando informações por ração seca",
            "Grupo de peregrinos perdidos seguindo um mapa rasgado",
            "Caçador de recompensas verificando cartazes antigos",
            "Trovador falido que viu quem passou pela estrada à noite",
            "Bando de cães selvagens disputando uma carcaça recente",
            "Engenheiro de guilda inspecionando marcos antigos na pedra",
            "Contrabandista escondendo caixotes sob feno úmido",
            "Estalajadeiro buscando um aprendiz que sumiu com a chave da adega",
            "Cavaleiro sem montaria carregando um estandarte rasgado",
            "Bandido solitário oferecendo uma trégua contra ameaça maior",
            "Comitiva funerária silenciosa evitando olhares curiosos",
        )

        val builtInEncountersForest = listOf(
            "Batedor élfico observa sua trilha de cima de um carvalho alto",
            "Javali enorme com lança quebrada no flanco bloqueia o carreiro",
            "Lenhadores abandonaram machados ao pé de árvore com marca rúnica",
            "Lobo solitário ferido vigia filhotes sob raízes retorcidas",
            "Caçador furtivo preso na própria armadilha de laço pede ajuda",
            "Fogueira recém-apagada ainda solta fumaça e cheiro de carne temperada",
            "Corvo branco com anilha de prata pousa e solta um pergaminho",
            "Ponte de corda sobre o riacho foi cortada de um lado",
            "Sacerdotisa druídica coleta seiva e adverte sobre a neblina noturna",
            "Patrulha de salteadores cobra passagem atrás de troncos caídos",
            "Urso negro vasculha uma carroça tombada de especiarias",
            "Marcos de pedra cobertos de musgo formam círculo ao redor de poço",
            "Ginete exausto cai da sela pedindo água e proteção",
            "Enxame de vespas gigantes guarda um baú preso nos galhos",
            "Ervanário procura raiz luminosa antes que os lobos cheguem",
            "Cão de caça sem dono tenta guiar você até um abrigo escondido",
            "Esqueleto de batedor encostado em árvore segura diário impermeável",
            "Armadilha de fosso coberta com samambaias corta a trilha estreita",
            "Mercador perdido oferece lanterna de óleo em troca de escolta",
            "Espírito da mata observa em silêncio entre veados imóveis",
        )

        val builtInEncountersCave = listOf(
            "Eco de picaretas para subitamente quando sua tocha dobra a esquina",
            "Deslizamento antigo sela metade do túnel deixando fresta estreita",
            "Goblin batedor dorme apoiado em um sino improvisado de latão",
            "Morcegos gigantes sobem em revoada ao primeiro feixe de luz",
            "Mineiro sobrevivente acena detrás de barricada de vagonetes",
            "Aranha tecelã esconde casulos entre estalactites baixas",
            "Poço inundado reflete runas fosforescentes no teto úmido",
            "Cultistas sussurram ao redor de braseiro frio diante de porta selada",
            "Ratos enormes roem sacos de pólvora ou óleo esquecidos",
            "Rastros frescos de botas ferradas descem pela galeria norte",
            "Estátua caída guarda passagem secreta atrás da base quebrada",
            "Gás natural escapa de fenda chiando baixo perto de lamparinas",
            "Limo ácido pinga lentamente sobre armaduras enferrujadas",
            "Corda antiga desce por um abismo com vento vindo de baixo",
            "Contrabandistas transportam barris marcados com selo da cidade",
            "Esqueletos armados se erguem quando o chão de laje afunda",
            "Ponte estreita de pedra cruza rio subterrâneo barulhento",
            "Altar anão quebrado ainda guarda oferenda de moedas e óleo",
            "Cão cego treinado fareja intrusos antes do seu dono aparecer",
            "Câmara de eco amplifica qualquer sussurro por três corredores",
        )

        val builtInEncountersCity = listOf(
            "Batedor de carteiras esbarra em você enquanto foge da ronda",
            "Duas guildas discutem em voz baixa sobre carga retida no porto",
            "Pregador de esquina aponta presságios e reúne multidão nervosa",
            "Cocheiro oferece atalho pelos becos por duas moedas de prata",
            "Mensageiro procura exatamente a descrição do seu grupo",
            "Guarda noturno confere tochas e pede identificação na ponte",
            "Incêndio em armazém vizinho espalha fumaça e correria",
            "Vendedor de chaves antigas exibe uma com brasão familiar",
            "Briga de taberna transborda para a calçada bloqueando o beco",
            "Nobre encapuzado negocia em carruagem sem brasão",
            "Criança mensageira entrega bilhete dobrado e desaparece na feira",
            "Alquimista pede ajuda para conter frasco vazando fumaça verde",
            "Agente da lei prega novo edital com recompensa dobrada",
            "Ladrão de telhado deixa cair corda e gancho a dois passos de você",
            "Músico cego sabe todas as fofocas do bairro nobre",
            "Cobrador de dívidas seguido por dois capangas bloqueia a saída",
            "Carroça de peixe tomba cobrindo a ladeira de escamas escorregadias",
            "Escriba apressado oferece pagamento para entregar documento selado",
            "Mendigo observa janelas e vende horários das rondas",
            "Porta-estandarte de festa distrai guardas enquanto alguém escala o muro",
        )

        val builtInRumors = listOf(
            "Dizem que as catacumbas sob a capela voltaram a sussurrar à noite",
            "A caravana da prata atrasou três dias na garganta da serra",
            "O magistrado contratou mercenários sem insígnia esta semana",
            "Um poço nos arredores começou a jorrar água salobra e morna",
            "Alguém está comprando relíquias antigas pelo triplo do valor",
            "Um desertor jurado de morte foi visto na estalagem velha",
            "Os sinos da torre oeste tocaram sozinhos às três da madrugada",
            "Barcos do porto noturno estão descarregando caixotes sem registro",
            "Um mapa completo das galerias antigas circula em mãos perigosas",
            "Dois capatazes da guilda desapareceram após visitar a pedreira",
            "Há uma recompensa sigilosa por qualquer diário da expedição do norte",
            "Lobos têm evitado a colina queimada desde a última lua cheia",
            "O ferreiro recebeu encomenda de vinte correntes de ferro frio",
            "Um falso cobrador de impostos atua nas aldeias da fronteira",
            "Dizem que a fonte da praça guarda um cofre submerso desde a guerra",
            "Uma praga leve derrubou metade da guarnição do portão leste",
            "Um estudioso excêntrico paga bem por fragmentos de pedra rúnica",
            "Contrabandistas usam a cripta da família Valério como depósito",
            "Uma ponte antiga reapareceu depois que o nível do rio baixou",
            "O herdeiro desaparecido voltou com outro nome e escolta armada",
        )

        val builtInLocations = listOf(
            "Estalagem de vigas enegrecidas construída sobre um arco romano antigo",
            "Capela semi-submersa com vitrais quebrados e altar de pedra escura",
            "Mercado coberto onde lanternas de papel balançam sob telhas úmidas",
            "Torre de vigia inclinada que vigia um vau raso de rio pedregoso",
            "Biblioteca mofada atrás de uma porta falsa numa adega de vinhos",
            "Mina abandonada com trilhos enferrujados e ar frio constante",
            "Ponte fortificada controlada por cobradores de pedágio independentes",
            "Cemitério em terraços cercado por ciprestes e muros baixos de musgo",
            "Oficina de alquimia improvisada em um moinho de água desativado",
            "Pátio de guilda com grades de ferro e brasões riscados",
            "Cais de madeira podre envolto em névoa e redes de pesca rasgadas",
            "Acampamento de caravana montado em círculo entre menires antigos",
            "Salão de conselho vazio com mapas de cera sobre mesa de carvalho",
            "Esgoto abobadado de tijolo antigo onde correm águas rápidas",
            "Mirante rochoso com restos de fogueira de sinalização",
            "Orfanato ou asilo fechado com janelas pregadas por dentro",
            "Forja comunitária ainda morna com ferramentas espalhadas às pressas",
            "Ruína de observatório com cúpula aberta para o céu noturno",
            "Armazém lacrado da alfândega cheirando a especiarias e sal",
            "Clareira silenciosa onde nenhuma erva cresce ao redor de um obelisco",
        )

        val builtInNpcTraits = listOf(
            "Fala baixo e conta moedas ou contas do rosário enquanto pensa",
            "Evita olhar nos olhos e observa sempre a saída mais próxima",
            "Sorri com excessiva cortesia mesmo ao fazer ameaças veladas",
            "Tem cicatriz recente na mão esquerda e protege o pulso",
            "Tosse seco e carrega lenço manchado de ervas medicinais",
            "Anota nomes em um caderninho de capa gasta durante conversas",
            "Fala rápido demais quando está mentindo ou escondendo medo",
            "Usa anel de sinete virado para dentro da palma",
            "Desconfia de magia e testa objetos de metal antes de tocar",
            "Cita provérbios antigos de viajantes para medir lealdade",
            "Mantém a capa sempre seca apesar da chuva — detalhe suspeito",
            "Cheira a cravo, pólvora ou resina de pinheiro",
            "Ri baixo de situações graves para esconder nervosismo",
            "Troca constantemente de sotaque conforme o interlocutor",
            "Carrega uma chave grande pendurada no pescoço sob a camisa",
            "Responde perguntas com outra pergunta até sentir confiança",
            "Alimenta pombos ou corvos como quem troca recados discretos",
            "Tem botas impecavelmente limpas num bairro coberto de lama",
            "Gesticula com uma adaga ou pena como se regesse o diálogo",
            "Guarda rancor antigo contra a guarda ou uma guilda específica",
        )

        val builtInLoot = listOf(
            "Bolsa de couro com 14 moedas de prata e uma chave numerada",
            "Frasco de óleo de lanterna de chama azulada (dura 6 horas)",
            "Adaga balanceada com cabo envolto em fio de cobre (+1 para arremesso)",
            "Mapa dobrado em tecido encerado marcando um atalho na serra",
            "Poção menor de vigor (recupera 1d6+1 PV ao beber)",
            "Kit compacto de gazuas com três pontas sobressalentes",
            "Carta lacrada sem destinatário assinada apenas com um selo de corvo",
            "Anel de prata fosca gravado por dentro com data e iniciais",
            "Capa impermeável pesada que protege do frio e oculta armas leves",
            "Bússola de latão levemente desalinhada que aponta para ferro antigo",
            "Pedra de amolar rúnica que mantém lâminas afiadas por uma semana",
            "Caixa de rapé cheia de pó sonífero leve (1 dose)",
            "Pergaminho de oração ou salvo-conduto assinado por magistrado local",
            "Corda trançada de seda com 15 metros e gancho silencioso",
            "Relógio de bolso quebrado com uma miniatura oculta na tampa",
            "Ração seca de expedição para 4 dias e odre de aguardente forte",
            "Saco com 3 pedras semipreciosas brutas (cerca de 25 PO no total)",
            "Diário cifrado de batedor faltando as três últimas páginas",
            "Escudo pequeno de madeira reforçada fácil de ocultar sob manto",
            "Sinete quebrado de uma família mercante considerada extinta",
        )

        val builtInHooks = listOf(
            "Um mensageiro morre à sua porta entregando uma chave e um endereço riscado",
            "Seu nome aparece numa lista de dívidas herdadas de um parente desconhecido",
            "A vila inteira acorda sem nenhum cão ou galo — e pegadas saem rumo à mata",
            "Uma guilda oferece perdão de crimes passados por um único roubo limpo",
            "Um artefato encontrado no mercado reage diretamente ao seu equipamento",
            "Um aliado antigo envia carta pedindo socorro antes do sol nascer",
            "Uma ponte desaba revelando câmara selada com brasão proibido",
            "Dois grupos rivais contratam você ao mesmo tempo para vigiar um ao outro",
            "Um incêndio criminoso destrói o arquivo onde estavam registros da sua origem",
            "Um navio fantasma atraca no nevoeiro com o sino tocando e velas intactas",
            "A recompensa por um bandido é paga em dobro se ele for trazido vivo",
            "Uma criança traz uma moeda antiga pedindo ajuda para libertar o irmão",
            "O magistrado fecha os portões da cidade buscando um espião entre viajantes",
            "Um terremoto leve abre fenda no quintal da estalagem revelando escadaria",
            "Você encontra seu próprio retrato em um cartaz antigo com outra data",
            "Uma caravana escolta um caixote trancado que parece respirar à noite",
            "O padre local pede ajuda discreta antes que a inquisição chegue em três dias",
            "Um torneio de taverna esconde reunião secreta de conspiradores",
            "Uma tempestade isola todos os hóspedes da estalagem com um assassino",
            "Um mapa incompleto promete tesouro onde nenhum viajante voltou",
        )

        val builtInRandomEvents = listOf(
            "O vento muda subitamente e traz som de sinos ou tambores distantes",
            "Uma patrulha passa perto sem notar você, comentando uma ordem nova",
            "Uma lanterna se acende brevemente numa janela que deveria estar vazia",
            "Um objeto frágil cai por vibração no subsolo ou passagem oculta",
            "O preço de suprimentos básicos dobra após notícia de bloqueio na estrada",
            "Um animal doméstico foge assustado em direção oposta a uma rua ou trilha",
            "Chuva apaga tochas externas, dando vantagem a quem age nas sombras",
            "Dois NPCs conhecidos se encontram por acaso e trocam acusações",
            "Um barco ou carroça parte antes do horário previsto",
            "Uma marca secreta de ladrões aparece fresca no batente da porta",
            "Um cão começa a latir para o subsolo onde não há entrada visível",
            "Uma ponte provisória cede parcialmente com o peso de uma carga",
            "Um guarda corrupto oferece vista grossa por um preço modesto",
            "O céu escurece com revoada de pássaros migrando fora de época",
            "Um boato falso se espalha rápido e muda a reação da multidão",
            "Alguém esquece um molho de chaves ou caderno sobre o balcão",
            "Uma briga distrai todos os curiosos do pátio por alguns minutos",
            "Um mensageiro cavalga a galope anunciando toque de recolher",
            "Fumaça preta sobe no horizonte indicando sinal ou incêndio",
            "A fechadura já foi forçada recentemente por outra pessoa antes de você",
        )

        val builtInNamesByCulture: Map<String, List<String>> = mapOf(
            "Imperial" to listOf(
                "Valério", "Luciana", "Cassiano", "Helena", "Tiberto", "Aurélia", "Marcos", "Lavínia",
                "Otávio", "Flávia", "Caio", "Beatriz", "Severo", "Camila", "Décio", "Cornélia",
                "Adriano", "Sabina", "Marcelo", "Drusila",
            ),
            "Nórdico" to listOf(
                "Torvald", "Astrid", "Bjorn", "Freya", "Ragnar", "Sigrid", "Ulf", "Ingrid",
                "Einar", "Helga", "Leif", "Runa", "Soren", "Thyra", "Hakon", "Solveig",
                "Ivar", "Yrsa", "Knut", "Brynja",
            ),
            "Élfico" to listOf(
                "Aeloria", "Thalion", "Sylvaris", "Lirael", "Caelen", "Miriel", "Faelar", "Elowen",
                "Arannis", "Sariel", "Theren", "Nuala", "Galadon", "Vaelia", "Olorin", "Seraphina",
                "Kaelen", "Ilyana", "Eldrin", "Lyra",
            ),
            "Submundo" to listOf(
                "Corvo", "Vesper", "Navalha", "Sombra", "Zé Cinza", "Dália", "Ferrugem", "Rato",
                "Bruma", "Tranca", "Estilete", "Nódua", "Pardal", "Galocha", "Vulto", "Caco",
                "Meia-Noite", "Faísca", "Veludo", "Grampo",
            ),
        )

        val builtInTableDefinitions: List<BuiltInRandomTableDef> = listOf(
            BuiltInRandomTableDef(
                id = "builtin_weather_geral",
                title = "Clima — Geral",
                category = RandomTableCategory.WEATHER,
                cultureOrBiome = "Geral",
                dieType = TableDieType.D20,
                entries = builtInWeather,
            ),
            BuiltInRandomTableDef(
                id = "builtin_weather_pantano",
                title = "Clima — Pântano & Mangue",
                category = RandomTableCategory.WEATHER,
                cultureOrBiome = "Pântano",
                dieType = TableDieType.D20,
                entries = builtInWeatherSwamp,
            ),
            BuiltInRandomTableDef(
                id = "builtin_complications_geral",
                title = "Complicações de Cena",
                category = RandomTableCategory.COMPLICATION,
                cultureOrBiome = "Geral",
                dieType = TableDieType.D20,
                entries = builtInComplications,
            ),
            BuiltInRandomTableDef(
                id = "builtin_encounters_geral",
                title = "Encontros — Estradas & Geral",
                category = RandomTableCategory.ENCOUNTER,
                cultureOrBiome = "Geral",
                dieType = TableDieType.D20,
                entries = builtInEncounters,
            ),
            BuiltInRandomTableDef(
                id = "builtin_encounters_floresta",
                title = "Encontros — Floresta",
                category = RandomTableCategory.ENCOUNTER,
                cultureOrBiome = "Floresta",
                dieType = TableDieType.D20,
                entries = builtInEncountersForest,
            ),
            BuiltInRandomTableDef(
                id = "builtin_encounters_caverna",
                title = "Encontros — Cavernas & Masmorras",
                category = RandomTableCategory.ENCOUNTER,
                cultureOrBiome = "Caverna",
                dieType = TableDieType.D20,
                entries = builtInEncountersCave,
            ),
            BuiltInRandomTableDef(
                id = "builtin_encounters_cidade",
                title = "Encontros — Cidade & Guildas",
                category = RandomTableCategory.ENCOUNTER,
                cultureOrBiome = "Cidade",
                dieType = TableDieType.D20,
                entries = builtInEncountersCity,
            ),
            BuiltInRandomTableDef(
                id = "builtin_rumors_geral",
                title = "Rumores & Boatos",
                category = RandomTableCategory.RUMOR,
                cultureOrBiome = "Geral",
                dieType = TableDieType.D20,
                entries = builtInRumors,
            ),
            BuiltInRandomTableDef(
                id = "builtin_locations_geral",
                title = "Locais & Marcos",
                category = RandomTableCategory.LOCATION,
                cultureOrBiome = "Geral",
                dieType = TableDieType.D20,
                entries = builtInLocations,
            ),
            BuiltInRandomTableDef(
                id = "builtin_npc_traits_geral",
                title = "Traços & Maneirismos de NPC",
                category = RandomTableCategory.NPC_TRAIT,
                cultureOrBiome = "Geral",
                dieType = TableDieType.D20,
                entries = builtInNpcTraits,
            ),
            BuiltInRandomTableDef(
                id = "builtin_loot_geral",
                title = "Saque & Descobertas",
                category = RandomTableCategory.LOOT,
                cultureOrBiome = "Geral",
                dieType = TableDieType.D20,
                entries = builtInLoot,
            ),
            BuiltInRandomTableDef(
                id = "builtin_hooks_geral",
                title = "Ganchos de Aventura",
                category = RandomTableCategory.HOOK,
                cultureOrBiome = "Geral",
                dieType = TableDieType.D20,
                entries = builtInHooks,
            ),
            BuiltInRandomTableDef(
                id = "builtin_events_geral",
                title = "Eventos Aleatórios",
                category = RandomTableCategory.RANDOM_EVENT,
                cultureOrBiome = "Geral",
                dieType = TableDieType.D20,
                entries = builtInRandomEvents,
            ),
        ) + builtInNamesByCulture.entries.map { (culture, names) ->
            BuiltInRandomTableDef(
                id = "builtin_names_${culture.lowercase()}",
                title = "Nomes — $culture",
                category = RandomTableCategory.NAME_POOL,
                cultureOrBiome = culture,
                dieType = TableDieType.D20,
                entries = names,
            )
        }
    }
}
