package com.example.domain.orchestrator

import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.CampaignEntity
import com.example.data.db.entities.CharacterEntity
import com.example.data.db.entities.ClockEntity
import com.example.data.db.entities.FactEntity
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.InventoryItemEntity
import com.example.data.db.entities.TurnEntity
import com.example.data.repository.CampaignRepository
import com.example.domain.llm.LlmRequestPayload
import com.example.domain.llm.ProviderRouter
import com.example.domain.llm.RouterOutcome
import com.example.domain.llm.TaskRole
import com.example.domain.prompts.AskLevel
import com.example.domain.prompts.CampaignProfileCodecs
import com.example.domain.prompts.PillarScores
import com.example.domain.prompts.PlayStyleProfile
import com.example.domain.prompts.SafetyConfig
import com.example.domain.prompts.ToneProfile
import com.example.domain.rules.CurrencyCodec
import com.example.domain.rules.CurrencyPurse
import com.example.domain.rules.DefaultRulesets
import com.example.domain.rules.EquipSlot
import com.example.domain.rules.ItemCategory
import com.example.domain.rules.ItemContainer
import com.example.domain.rules.RuleModuleFlag
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID

data class SessionZeroConfig(
    val campaignTitle: String,
    val genreTone: String,
    val settingPremise: String,
    val lethalityLevel: String = "STANDARD",
    val playStyle: String = "BALANCED",
    val linesAndVeils: List<String> = emptyList(),
    val aiCompanionsEnabled: Boolean = false,
    val enabledRuleModules: Set<String> = setOf(
        RuleModuleFlag.CLASSIC_D20.id,
        RuleModuleFlag.WOUNDS.id,
        RuleModuleFlag.STRESS.id,
    ),
    val characterName: String,
    val characterArchetype: String,
    val startingLocationName: String = "Estalagem da Bruma",
    val companionName: String? = null,
    val toneProfile: ToneProfile = ToneProfile(),
    val playStyleProfile: PlayStyleProfile = PlayStyleProfile(),
    val pillars: PillarScores = PillarScores(),
    val safetyConfig: SafetyConfig? = null,
    val askLevel: AskLevel = AskLevel.MODERADO,
    val houseRules: String = "",
)

class SessionZeroManager(
    private val db: GrimorioDatabase,
    private val campaignRepository: CampaignRepository,
    private val providerRouter: ProviderRouter,
    private val moshi: Moshi,
) {
    private val stringListAdapter = moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java)
    )
    private val stringIntMapAdapter = moshi.adapter<Map<String, Int>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Integer::class.javaObjectType)
    )

    suspend fun createCampaignFromSessionZero(config: SessionZeroConfig): String {
        campaignRepository.ensureBuiltInRulesetSeeded()
        val now = System.currentTimeMillis()
        val campaignId = UUID.randomUUID().toString()
        val startLocationId = UUID.randomUUID().toString()

        val resolvedSafety = config.safetyConfig ?: if (config.linesAndVeils.isNotEmpty()) {
            SafetyConfig(lines = config.linesAndVeils, veils = emptyList(), invites = emptyList())
        } else {
            SafetyConfig()
        }
        val flatSafety = resolvedSafety.toLegacyFlatList().ifEmpty { config.linesAndVeils }

        val biblePrompt = """
            Sessão Zero concluída pelo jogador. Crie a abertura curta da campanha em pt-BR (máx 180 palavras):
            Título: ${config.campaignTitle}
            Ambientação/Gênero: ${config.genreTone}
            Diretrizes de Tom: ${config.toneProfile.toDirectivesPtBr().joinToString(" ")}
            Pilares: ${config.pillars.toDirectivePtBr()}
            Premissa: ${config.settingPremise}
            Protagonista: ${config.characterName} (${config.characterArchetype})
            Local inicial: ${config.startingLocationName}
            Letalidade: ${config.lethalityLevel} | Estilo: ${config.playStyle}
            Segurança: ${flatSafety.joinToString(", ").ifBlank { "Padrão seguro" }}
            Companheiro IA: ${if (config.aiCompanionsEnabled) config.companionName ?: "Aliado tático" else "Solo puro"}
            Apresente a cena inicial na 2ª pessoa do presente com um gancho imediato e termine com "O que você faz?".
        """.trimIndent()

        val openingRes = providerRouter.execute(campaignId, null, null, TaskRole.SESSION_ZERO) { _, _ ->
            LlmRequestPayload(
                taskRole = TaskRole.SESSION_ZERO,
                systemPromptPrefix = "Você é um Mestre de RPG conduzindo a cena de abertura após a Sessão Zero.",
                dynamicMemoryContext = "",
                historyMessages = emptyList(),
                userPrompt = biblePrompt,
                maxOutputTokens = 450,
                temperature = 0.8,
            )
        }

        val openingNarration = if (openingRes is RouterOutcome.Success) {
            openingRes.response.text.trim()
        } else {
            "A chuva fina tamborila nos telhados de ${config.startingLocationName}. Como ${config.characterArchetype}, você sente o peso do destino sobre os ombros diante da crise que assola ${config.settingPremise.ifBlank { "estas terras" }}. Um mensageiro apressado cruza o salão e deixa cair um selo quebrado perto de suas botas. O que você faz?"
        }

        val campaignBible = buildString {
            appendLine("Premissa: ${config.settingPremise.ifBlank { config.genreTone }}")
            appendLine("Protagonista: ${config.characterName}, ${config.characterArchetype}.")
            if (config.aiCompanionsEnabled) {
                appendLine("Companheiro IA ativo: ${config.companionName ?: "Vesper"}.")
            }
        }.trim()

        val campaign = CampaignEntity(
            id = campaignId,
            title = config.campaignTitle.ifBlank { "Crônica Sem Nome" },
            genreTone = config.genreTone.ifBlank { "Fantasia Sombria" },
            settingDescription = config.settingPremise,
            campaignBible = campaignBible,
            styleGuide = "Segunda pessoa, tempo presente, parágrafos curtos, fail forward, sem trilhos obrigatórios.",
            lethalityLevel = config.lethalityLevel,
            playStyle = config.playStyle,
            linesAndVeilsJson = stringListAdapter.toJson(flatSafety),
            aiCompanionsEnabled = config.aiCompanionsEnabled,
            rulesetPackId = DefaultRulesets.HYBRID_D20_ID,
            enabledRuleModulesJson = stringListAdapter.toJson(config.enabledRuleModules.toList()),
            currentLocationId = startLocationId,
            currentLocationName = config.startingLocationName,
            worldTimeMinutes = 480L,
            lastProviderId = (openingRes as? RouterOutcome.Success)?.response?.providerId,
            lastModelId = (openingRes as? RouterOutcome.Success)?.response?.modelId,
            sessionZeroCompleted = true,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
            toneProfileJson = CampaignProfileCodecs.toJson(config.toneProfile),
            playStyleProfileJson = CampaignProfileCodecs.toJson(config.playStyleProfile),
            pillarsJson = CampaignProfileCodecs.toJson(config.pillars),
            safetyConfigJson = CampaignProfileCodecs.toJson(resolvedSafety),
            askLevel = config.askLevel.name,
            houseRules = config.houseRules.trim().take(600),
            environmentStateJson = "{}",
        )
        db.campaignDao().upsertCampaign(campaign)

        val session = campaignRepository.createInitialSession(campaignId, 1, "Sessão 1 — Abertura")

        val playerCharId = UUID.randomUUID().toString()
        val defaultAttrs = mapOf("FOR" to 12, "DES" to 14, "CON" to 13, "INT" to 11, "SAB" to 12, "CAR" to 10)
        val initialPurse = CurrencyPurse(po = 25, pp = 4, pc = 0)
        db.characterDao().upsertCharacter(
            CharacterEntity(
                id = playerCharId,
                campaignId = campaignId,
                name = config.characterName.ifBlank { "Andarilho" },
                isPlayer = true,
                archetypeOrClass = config.characterArchetype.ifBlank { "Aventureiro" },
                level = 1,
                hpCurrent = 20,
                hpMax = 20,
                defenseAc = 12,
                stressCurrent = 0,
                stressMax = 10,
                woundsJson = "[]",
                attributesJson = stringIntMapAdapter.toJson(defaultAttrs),
                skillsJson = stringListAdapter.toJson(listOf("percepcao", "atletismo", "furtividade")),
                conditionsJson = "[]",
                gold = initialPurse.po,
                maxCarryWeight = 60.0,
                notes = "",
                updatedAtEpochMs = now,
                currencyJson = CurrencyCodec.toJson(initialPurse),
                systemExtrasJson = "{}",
            )
        )

        // Starting inventory items with v2 categories/containers/slots
        db.characterDao().upsertInventoryItem(
            InventoryItemEntity(
                id = UUID.randomUUID().toString(),
                campaignId = campaignId,
                ownerCharacterId = playerCharId,
                name = "Mochila de Viagem e Tochas",
                description = "Equipamento básico de exploração com corda curta e pederneira",
                quantity = 1,
                unitWeight = 3.0,
                isEquipped = false,
                tagsJson = "[\"suprimento\"]",
                updatedAtEpochMs = now,
                category = ItemCategory.TOOL.name,
                containerId = ItemContainer.BACKPACK.name,
                equipSlot = EquipSlot.NONE.name,
                slots = 2.0,
                valueCp = 400,
                notes = "Essencial para acampamentos e ruínas",
            )
        )
        db.characterDao().upsertInventoryItem(
            InventoryItemEntity(
                id = UUID.randomUUID().toString(),
                campaignId = campaignId,
                ownerCharacterId = playerCharId,
                name = "Lâmina Curta",
                description = "Arma leve de aço gasto",
                quantity = 1,
                unitWeight = 1.5,
                isEquipped = true,
                tagsJson = "[\"arma\"]",
                updatedAtEpochMs = now,
                category = ItemCategory.WEAPON.name,
                containerId = ItemContainer.BELT.name,
                equipSlot = EquipSlot.MAIN_HAND.name,
                slots = 1.0,
                valueCp = 1000,
                propertiesJson = "[\"Leve\",\"Acuidade\"]",
            )
        )
        db.characterDao().upsertInventoryItem(
            InventoryItemEntity(
                id = UUID.randomUUID().toString(),
                campaignId = campaignId,
                ownerCharacterId = playerCharId,
                name = "Ração de Viagem",
                description = "Carne seca, biscoitos duros e frutas secas",
                quantity = 3,
                unitWeight = 0.5,
                isEquipped = false,
                tagsJson = "[\"consumivel\"]",
                updatedAtEpochMs = now,
                category = ItemCategory.POTION.name,
                containerId = ItemContainer.BACKPACK.name,
                equipSlot = EquipSlot.NONE.name,
                slots = 0.5,
                valueCp = 50,
            )
        )

        if (config.aiCompanionsEnabled) {
            val compName = config.companionName?.takeIf { it.isNotBlank() } ?: "Vesper"
            db.characterDao().upsertCharacter(
                CharacterEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = campaignId,
                    name = compName,
                    isPlayer = false,
                    archetypeOrClass = "Companheiro IA",
                    level = 1,
                    hpCurrent = 16,
                    hpMax = 16,
                    defenseAc = 12,
                    stressCurrent = 0,
                    stressMax = 10,
                    woundsJson = "[]",
                    attributesJson = stringIntMapAdapter.toJson(defaultAttrs),
                    skillsJson = stringListAdapter.toJson(listOf("investigacao", "intuicao")),
                    conditionsJson = "[]",
                    gold = 10,
                    maxCarryWeight = 50.0,
                    notes = "Controlado de forma autônoma pelo Mestre.",
                    updatedAtEpochMs = now,
                    currencyJson = CurrencyCodec.toJson(CurrencyPurse(po = 10)),
                    systemExtrasJson = "{}",
                )
            )
        }

        // Starting location & initial world clock
        db.worldDao().upsertEntity(
            GameEntityRecord(
                id = startLocationId,
                campaignId = campaignId,
                kind = "LOCATION",
                name = config.startingLocationName,
                aliasesJson = "[]",
                tagsJson = "[\"inicio\"]",
                cardJson = "Ponto de partida da campanha ${config.campaignTitle}.",
                isAlive = true,
                isPinned = true,
                importance = 8,
                lastSeenTurnIndex = 1,
                updatedAtEpochMs = now,
            )
        )
        db.worldDao().upsertClock(
            ClockEntity(
                id = UUID.randomUUID().toString(),
                campaignId = campaignId,
                title = "Ameaça Iminente",
                description = "O relógio oculto da primeira facção adversária começa a correr.",
                factionOrSource = "Forças da Sombra",
                currentSegments = 1,
                maxSegments = 6,
                visibility = "PLAYER_KNOWN",
                status = "ACTIVE",
                updatedAtEpochMs = now,
            )
        )
        db.worldDao().upsertFacts(
            listOf(
                FactEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = campaignId,
                    subject = config.characterName.ifBlank { "Andarilho" },
                    predicate = "local",
                    objectValue = config.startingLocationName,
                    importance = 8,
                    visibility = "PLAYER_KNOWN",
                    knownByJson = "[\"ALL\"]",
                    originTurnIndex = 1,
                    createdAtEpochMs = now,
                )
            )
        )

        db.campaignDao().insertTurn(
            TurnEntity(
                id = UUID.randomUUID().toString(),
                campaignId = campaignId,
                sessionId = session.id,
                turnIndex = 1,
                playerAction = "[Sessão Zero — Início da Crônica]",
                narration = openingNarration,
                structuredJson = "{}",
                suggestionsJson = stringListAdapter.toJson(
                    listOf("Examinar o ambiente", "Conversar com alguém próximo", "Seguir uma pista inicial")
                ),
                providerId = (openingRes as? RouterOutcome.Success)?.response?.providerId ?: "OFFLINE_SEED",
                modelId = (openingRes as? RouterOutcome.Success)?.response?.modelId ?: "session-zero",
                inputTokens = (openingRes as? RouterOutcome.Success)?.response?.promptTokens ?: 0,
                outputTokens = (openingRes as? RouterOutcome.Success)?.response?.completionTokens ?: 0,
                cachedTokens = 0,
                latencyMs = (openingRes as? RouterOutcome.Success)?.response?.latencyMs ?: 1L,
                isRewound = false,
                createdAtEpochMs = now,
            )
        )

        return campaignId
    }
}
