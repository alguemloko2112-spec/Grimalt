package com.example.domain.random

import com.example.data.db.dao.WorldDao
import com.example.data.db.entities.RandomTableEntity
import com.example.domain.llm.LlmRequestPayload
import com.example.domain.llm.ProviderRouter
import com.example.domain.llm.RouterOutcome
import com.example.domain.llm.TaskRole
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

data class ServiceTableDrawResult(
    val tableId: String,
    val tableTitle: String,
    val category: RandomTableCategory,
    val cultureOrBiome: String,
    val entry: String,
    val rolledNumber: Int?,
    val dieLabel: String,
)

@JsonClass(generateAdapter = true)
data class AiGeneratedTableDto(
    val entries: List<String> = emptyList(),
)

class RandomTableService(
    private val worldDao: WorldDao,
    private val oracleAndTables: RandomTablesAndOracle,
    private val providerRouter: ProviderRouter? = null,
    moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) {
    private val seedMutex = Mutex()
    private val aiDtoAdapter = moshi.adapter(AiGeneratedTableDto::class.java)

    suspend fun ensureBuiltInTablesSeeded() = seedMutex.withLock {
        val now = System.currentTimeMillis()
        val existing = worldDao.getGlobalRandomTables().associateBy { it.id }
        val toUpsert = mutableListOf<RandomTableEntity>()

        for (def in RandomTablesAndOracle.builtInTableDefinitions) {
            val current = existing[def.id]
            val entries = def.entries.mapIndexed { idx, txt ->
                RandomTableEntry(
                    id = "${def.id}_$idx",
                    text = txt,
                )
            }
            val encoded = RandomTableCodec.encodeEntries(entries)
            if (current == null) {
                toUpsert += RandomTableEntity(
                    id = def.id,
                    campaignId = null,
                    category = def.category.name,
                    cultureOrBiome = def.cultureOrBiome,
                    entriesJson = encoded,
                    recentlyUsedJson = "[]",
                    title = def.title,
                    isBuiltIn = true,
                    dieType = def.dieType.label,
                    antiRepeatMode = AntiRepeatMode.LAST_N.name,
                    antiRepeatWindow = 5,
                    sourceTemplateId = null,
                    updatedAtEpochMs = now,
                )
            } else if (current.isBuiltIn && RandomTableCodec.parseEntries(current.entriesJson, def.id).size < def.entries.size) {
                toUpsert += current.copy(
                    title = def.title,
                    entriesJson = encoded,
                    dieType = def.dieType.label,
                    updatedAtEpochMs = now,
                )
            }
        }

        if (toUpsert.isNotEmpty()) {
            worldDao.upsertRandomTables(toUpsert)
        }
    }

    suspend fun drawFromTable(tableId: String): Result<ServiceTableDrawResult> {
        ensureBuiltInTablesSeeded()
        val table = worldDao.getRandomTable(tableId)
            ?: return Result.failure(IllegalArgumentException("Tabela não encontrada."))
        val entries = RandomTableCodec.parseEntries(table.entriesJson, table.id)
        if (entries.none { it.active && !it.banned && it.text.isNotBlank() }) {
            return Result.failure(IllegalStateException("Tabela '${table.title}' não possui entradas ativas."))
        }
        val category = runCatching { RandomTableCategory.valueOf(table.category) }
            .getOrDefault(RandomTableCategory.RANDOM_EVENT)
        val mode = AntiRepeatMode.fromRaw(table.antiRepeatMode)
        val dieType = TableDieType.fromRaw(table.dieType)
        val history = RandomTableCodec.parseHistory(table.recentlyUsedJson)

        val drawn = oracleAndTables.drawFromStructuredEntries(
            category = category,
            cultureOrBiome = table.cultureOrBiome,
            entries = entries,
            recentlyUsedTexts = history,
            antiRepeatMode = mode,
            antiRepeatWindow = table.antiRepeatWindow,
            dieType = dieType,
        )

        worldDao.upsertRandomTable(
            table.copy(
                recentlyUsedJson = RandomTableCodec.encodeHistory(drawn.updatedRecentlyUsed),
                updatedAtEpochMs = System.currentTimeMillis(),
            )
        )

        return Result.success(
            ServiceTableDrawResult(
                tableId = table.id,
                tableTitle = table.title.ifBlank { "${category.labelPtBr} — ${table.cultureOrBiome}" },
                category = category,
                cultureOrBiome = table.cultureOrBiome,
                entry = drawn.entry,
                rolledNumber = drawn.rolledNumber,
                dieLabel = dieType.label,
            )
        )
    }

    suspend fun drawForContext(
        category: RandomTableCategory,
        locationOrBiomeHint: String,
        campaignId: String? = null,
    ): ServiceTableDrawResult {
        ensureBuiltInTablesSeeded()
        val biome = resolveCultureOrBiomeHint(locationOrBiomeHint)
        val allTables = if (campaignId != null) {
            worldDao.getRandomTables(campaignId)
        } else {
            worldDao.getGlobalRandomTables()
        }.filter { it.category == category.name }

        val target = allTables.firstOrNull {
            it.campaignId == campaignId && it.cultureOrBiome.equals(biome, ignoreCase = true)
        } ?: allTables.firstOrNull {
            it.cultureOrBiome.equals(biome, ignoreCase = true)
        } ?: allTables.firstOrNull {
            it.campaignId == campaignId && it.cultureOrBiome.equals("Geral", ignoreCase = true)
        } ?: allTables.firstOrNull {
            it.cultureOrBiome.equals("Geral", ignoreCase = true)
        } ?: allTables.firstOrNull()

        if (target != null) {
            val res = drawFromTable(target.id).getOrNull()
            if (res != null) return res
        }

        val fallback = when (category) {
            RandomTableCategory.WEATHER -> RandomTablesAndOracle.builtInWeather
            RandomTableCategory.COMPLICATION -> RandomTablesAndOracle.builtInComplications
            RandomTableCategory.ENCOUNTER -> RandomTablesAndOracle.builtInEncounters
            RandomTableCategory.RUMOR -> RandomTablesAndOracle.builtInRumors
            RandomTableCategory.NAME_POOL -> RandomTablesAndOracle.builtInNamesByCulture["Imperial"].orEmpty()
            RandomTableCategory.LOCATION -> RandomTablesAndOracle.builtInLocations
            RandomTableCategory.NPC_TRAIT -> RandomTablesAndOracle.builtInNpcTraits
            RandomTableCategory.LOOT -> RandomTablesAndOracle.builtInLoot
            RandomTableCategory.HOOK -> RandomTablesAndOracle.builtInHooks
            RandomTableCategory.RANDOM_EVENT -> RandomTablesAndOracle.builtInRandomEvents
        }
        val drawn = oracleAndTables.drawAvoidingRepeats(category, biome, fallback, emptyList())
        return ServiceTableDrawResult(
            tableId = "fallback_${category.name}",
            tableTitle = "${category.labelPtBr} — $biome",
            category = category,
            cultureOrBiome = biome,
            entry = drawn.entry,
            rolledNumber = null,
            dieLabel = "d20",
        )
    }

    suspend fun customizeBuiltInCopy(
        builtInTableId: String,
        campaignId: String? = null,
    ): RandomTableEntity? {
        ensureBuiltInTablesSeeded()
        val source = worldDao.getRandomTable(builtInTableId) ?: return null
        val now = System.currentTimeMillis()
        val copy = source.copy(
            id = UUID.randomUUID().toString(),
            campaignId = campaignId,
            title = "${source.title} (Cópia)",
            isBuiltIn = false,
            sourceTemplateId = source.id,
            recentlyUsedJson = "[]",
            updatedAtEpochMs = now,
        )
        worldDao.upsertRandomTable(copy)
        return copy
    }

    suspend fun restoreBuiltInDefault(tableId: String): RandomTableEntity? {
        ensureBuiltInTablesSeeded()
        val current = worldDao.getRandomTable(tableId) ?: return null
        val templateId = current.sourceTemplateId ?: if (current.isBuiltIn) current.id else return null
        val def = RandomTablesAndOracle.builtInTableDefinitions.firstOrNull { it.id == templateId } ?: return null
        val entries = def.entries.mapIndexed { idx, txt ->
            RandomTableEntry(id = "${def.id}_$idx", text = txt)
        }
        val restored = current.copy(
            title = if (current.isBuiltIn) def.title else "${def.title} (Restaurada)",
            entriesJson = RandomTableCodec.encodeEntries(entries),
            dieType = def.dieType.label,
            recentlyUsedJson = "[]",
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        worldDao.upsertRandomTable(restored)
        return restored
    }

    suspend fun createCustomTable(
        title: String,
        category: RandomTableCategory,
        cultureOrBiome: String,
        campaignId: String? = null,
        dieType: TableDieType = TableDieType.D20,
        antiRepeatMode: AntiRepeatMode = AntiRepeatMode.LAST_N,
        antiRepeatWindow: Int = 5,
        entries: List<RandomTableEntry> = emptyList(),
    ): RandomTableEntity {
        val now = System.currentTimeMillis()
        val entity = RandomTableEntity(
            id = UUID.randomUUID().toString(),
            campaignId = campaignId,
            category = category.name,
            cultureOrBiome = cultureOrBiome.ifBlank { "Geral" },
            entriesJson = RandomTableCodec.encodeEntries(entries),
            recentlyUsedJson = "[]",
            title = title.ifBlank { "${category.labelPtBr} — ${cultureOrBiome.ifBlank { "Geral" }}" },
            isBuiltIn = false,
            dieType = dieType.label,
            antiRepeatMode = antiRepeatMode.name,
            antiRepeatWindow = antiRepeatWindow.coerceIn(1, 50),
            sourceTemplateId = null,
            updatedAtEpochMs = now,
        )
        worldDao.upsertRandomTable(entity)
        return entity
    }

    suspend fun duplicateTable(tableId: String, campaignId: String? = null): RandomTableEntity? {
        val source = worldDao.getRandomTable(tableId) ?: return null
        val copy = source.copy(
            id = UUID.randomUUID().toString(),
            campaignId = campaignId ?: source.campaignId,
            title = "${source.title} (Cópia)",
            isBuiltIn = false,
            sourceTemplateId = if (source.isBuiltIn) source.id else source.sourceTemplateId,
            recentlyUsedJson = "[]",
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        worldDao.upsertRandomTable(copy)
        return copy
    }

    suspend fun saveTable(updated: RandomTableEntity) {
        if (updated.isBuiltIn) return // built-ins are read-only
        worldDao.upsertRandomTable(updated.copy(updatedAtEpochMs = System.currentTimeMillis()))
    }

    suspend fun updateTableConfig(
        tableId: String,
        dieType: TableDieType,
        antiRepeatMode: AntiRepeatMode,
        antiRepeatWindow: Int,
    ) {
        val table = worldDao.getRandomTable(tableId) ?: return
        worldDao.upsertRandomTable(
            table.copy(
                dieType = dieType.label,
                antiRepeatMode = antiRepeatMode.name,
                antiRepeatWindow = antiRepeatWindow.coerceIn(1, 50),
                updatedAtEpochMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun clearHistory(tableId: String) {
        val table = worldDao.getRandomTable(tableId) ?: return
        worldDao.upsertRandomTable(
            table.copy(
                recentlyUsedJson = "[]",
                updatedAtEpochMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun deleteTable(tableId: String): Boolean {
        val table = worldDao.getRandomTable(tableId) ?: return false
        if (table.isBuiltIn) return false
        worldDao.deleteRandomTable(tableId)
        return true
    }

    suspend fun generateEntriesWithAi(
        category: RandomTableCategory,
        cultureOrBiome: String,
        themeHint: String,
        count: Int = 8,
        campaignId: String? = null,
    ): Result<List<RandomTableEntry>> {
        val router = providerRouter
            ?: return Result.failure(IllegalStateException("Nenhum roteador de IA configurado."))
        val safeCount = count.coerceIn(3, 15)
        val prompt = buildString {
            appendLine("Gere $safeCount entradas novas e originais para uma tabela aleatória de RPG em pt-BR.")
            appendLine("Categoria: ${category.labelPtBr} | Cultura/Bioma: $cultureOrBiome")
            if (themeHint.isNotBlank()) appendLine("Tema/Foco: ${themeHint.trim()}")
            appendLine("Entradas curtas (1 frase cada), concretas e úteis na mesa.")
            appendLine("""Responda APENAS JSON válido: {"entries":["...", "..."]}""")
        }

        val outcome = router.execute(campaignId, null, null, TaskRole.TABLE_GEN) { _, _ ->
            LlmRequestPayload(
                taskRole = TaskRole.TABLE_GEN,
                systemPromptPrefix = "Você cria tabelas aleatórias concisas para RPG de mesa em pt-BR. Retorne apenas JSON válido.",
                dynamicMemoryContext = "",
                historyMessages = emptyList(),
                userPrompt = prompt,
                maxOutputTokens = 450,
                temperature = 0.85,
                preferJsonMode = true,
            )
        }

        return when (outcome) {
            is RouterOutcome.AllFailed -> Result.failure(IllegalStateException(outcome.lastErrorPtBr))
            is RouterOutcome.Success -> {
                val cleaned = outcome.response.text.trim()
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()
                val parsed = try {
                    aiDtoAdapter.fromJson(cleaned)
                } catch (_: Throwable) {
                    null
                }
                val entries = parsed?.entries
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.distinct()
                    ?.map { RandomTableEntry(id = UUID.randomUUID().toString(), text = it) }
                    .orEmpty()
                if (entries.isEmpty()) {
                    Result.failure(IllegalStateException("A IA não retornou entradas válidas para revisão."))
                } else {
                    Result.success(entries)
                }
            }
        }
    }

    fun resolveCultureOrBiomeHint(rawHint: String): String {
        val h = rawHint.lowercase()
        return when {
            h.contains("pântano") || h.contains("pantano") || h.contains("brejo") || h.contains("mangue") -> "Pântano"
            h.contains("floresta") || h.contains("bosque") || h.contains("mata") || h.contains("selva") -> "Floresta"
            h.contains("caverna") || h.contains("mina") || h.contains("catacumba") || h.contains("masmorra") || h.contains("cripta") || h.contains("subterr") -> "Caverna"
            h.contains("cidade") || h.contains("taverna") || h.contains("estalagem") || h.contains("porto") || h.contains("mercado") || h.contains("guilda") || h.contains("beco") -> "Cidade"
            h.contains("nórdic") || h.contains("nordic") || h.contains("norte") || h.contains("neve") -> "Nórdico"
            h.contains("élfic") || h.contains("elfic") -> "Élfico"
            h.contains("submundo") || h.contains("esgoto") || h.contains("contraband") -> "Submundo"
            h.contains("imperial") || h.contains("cidadela") -> "Imperial"
            else -> "Geral"
        }
    }
}
