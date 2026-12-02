package com.example.data.backup

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.Fts5SchemaInitializer
import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.ClockEntity
import com.example.data.db.entities.FactEntity
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.InventoryItemEntity
import com.example.data.db.entities.PlayerNoteEntity
import com.example.data.db.entities.RelationEntity
import com.example.data.db.entities.RollLogEntity
import com.example.data.db.entities.TurnEntity
import com.example.data.repository.CampaignRepository
import com.example.domain.llm.LlmTransport
import com.example.domain.llm.ProviderKeyStore
import com.example.domain.llm.ProviderRouter
import com.example.domain.llm.RoutableProviderKey
import com.example.domain.llm.RouterCallLogEntry
import com.example.domain.llm.TaskRole
import com.example.domain.llm.TransportResponse
import com.example.domain.orchestrator.SessionZeroConfig
import com.example.domain.orchestrator.SessionZeroManager
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CampaignBackupManagerTest {

    private lateinit var context: Context
    private lateinit var db: GrimorioDatabase
    private lateinit var repo: CampaignRepository
    private lateinit var manager: CampaignBackupManager
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    private class NoKeyStore : ProviderKeyStore {
        override suspend fun listKeysForTask(taskRole: TaskRole): List<RoutableProviderKey> = emptyList()
        override suspend fun markCooldown(keyId: String, cooldownUntilEpochMs: Long, consecutiveFailures: Int) = Unit
        override suspend fun disableKey(keyId: String, reasonPtBr: String) = Unit
        override suspend fun resetHealth(keyId: String) = Unit
        override suspend fun recordCallLog(entry: RouterCallLogEntry) = Unit
    }

    private class UnusedTransport : LlmTransport {
        override suspend fun postJson(request: com.example.domain.llm.HttpPreparedRequest, allowLocalHttp: Boolean): TransportResponse {
            error("Not used")
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "backups").deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, GrimorioDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    Fts5SchemaInitializer.ensureFtsTablesAndTriggers(db)
                }
            })
            .build()
        repo = CampaignRepository(db, moshi)
        manager = CampaignBackupManager(context, db, moshi)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun seedSampleCampaign(): String {
        val router = ProviderRouter(NoKeyStore(), UnusedTransport())
        val sz = SessionZeroManager(db, repo, router, moshi)
        val cid = sz.createCampaignFromSessionZero(
            SessionZeroConfig(
                campaignTitle = "Ecos de Pedra",
                genreTone = "Sombrio",
                settingPremise = "Cidades submersas e guildas rivais.",
                characterName = "Lyra",
                characterArchetype = "Barda",
                startingLocationName = "Cais Cinzento",
            )
        )
        val now = System.currentTimeMillis()
        val session = db.campaignDao().getActiveSession(cid)!!
        val player = db.characterDao().getPlayerCharacter(cid)!!

        db.campaignDao().insertTurn(
            TurnEntity(
                id = UUID.randomUUID().toString(),
                campaignId = cid,
                sessionId = session.id,
                turnIndex = 2,
                playerAction = "Investigo o farol abandonado",
                narration = "A lanterna ilumina runas frescas no batente.",
                structuredJson = "{}",
                suggestionsJson = "[\"Subir a escada\"]",
                providerId = "OPENAI_COMPATIBLE",
                modelId = "gpt-4o-mini",
                inputTokens = 200,
                outputTokens = 80,
                cachedTokens = 0,
                latencyMs = 450,
                createdAtEpochMs = now,
            )
        )
        db.characterDao().upsertInventoryItem(
            InventoryItemEntity(
                id = UUID.randomUUID().toString(),
                campaignId = cid,
                ownerCharacterId = player.id,
                name = "Chave de Latão",
                description = "Abre o arquivo do cais",
                quantity = 1,
                unitWeight = 0.2,
                isEquipped = false,
                tagsJson = "[]",
                updatedAtEpochMs = now,
            )
        )
        db.characterDao().insertRollLogs(
            listOf(
                RollLogEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = cid,
                    turnId = null,
                    turnIndex = 2,
                    requestId = "r1",
                    kind = "CHECK",
                    expression = "1d20+3",
                    individualRollsJson = "[20]",
                    modifier = 3,
                    total = 23,
                    dc = 15,
                    success = true,
                    advantageMode = "NORMAL",
                    reason = "Percepção",
                    createdAtEpochMs = now,
                )
            )
        )
        val npcId = UUID.randomUUID().toString()
        db.worldDao().upsertEntity(
            GameEntityRecord(
                id = npcId,
                campaignId = cid,
                kind = "NPC",
                name = "Capitão Vane",
                aliasesJson = "[]",
                tagsJson = "[]",
                cardJson = "Contrabandista taciturno",
                isAlive = true,
                isPinned = true,
                importance = 7,
                lastSeenTurnIndex = 2,
                updatedAtEpochMs = now,
            )
        )
        db.worldDao().upsertRelation(
            RelationEntity(
                id = UUID.randomUUID().toString(),
                campaignId = cid,
                npcEntityId = npcId,
                npcName = "Capitão Vane",
                attitudeScore = 2,
                trustNotes = "Respeita acordos cumpridos",
                lastUpdatedTurnIndex = 2,
            )
        )
        db.worldDao().upsertFacts(
            listOf(
                FactEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = cid,
                    subject = "Farol",
                    predicate = "sinal",
                    objectValue = "pisca em código secreto à meia-noite",
                    importance = 7,
                    visibility = "PLAYER_KNOWN",
                    knownByJson = "[\"PLAYER\"]",
                    originTurnIndex = 2,
                    createdAtEpochMs = now,
                ),
                FactEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = cid,
                    subject = "Capitão Vane",
                    predicate = "segredo",
                    objectValue = "SEGREDO_MESTRE_ASSASSINO_OCULTO",
                    importance = 9,
                    visibility = "DM_ONLY",
                    knownByJson = "[\"DM\"]",
                    originTurnIndex = 2,
                    createdAtEpochMs = now,
                ),
            )
        )
        db.worldDao().upsertClock(
            ClockEntity(
                id = UUID.randomUUID().toString(),
                campaignId = cid,
                title = "Cerco do Porto",
                description = "Bloqueio naval no porto",
                factionOrSource = "Marinha",
                currentSegments = 2,
                maxSegments = 6,
                visibility = "PUBLIC",
                status = "ACTIVE",
                updatedAtEpochMs = now,
            )
        )
        db.worldDao().upsertClock(
            ClockEntity(
                id = UUID.randomUUID().toString(),
                campaignId = cid,
                title = "RELOGIO_OCULTO_DO_MESTRE",
                description = "Ritual secreto do culto",
                factionOrSource = "Culto",
                currentSegments = 3,
                maxSegments = 4,
                visibility = "DM_ONLY",
                status = "ACTIVE",
                updatedAtEpochMs = now,
            )
        )
        db.worldDao().upsertPlayerNote(
            PlayerNoteEntity(
                id = UUID.randomUUID().toString(),
                campaignId = cid,
                title = "Pista do Cais",
                content = "Perguntar ao estalajadeiro sobre o sino",
                isPinned = true,
                updatedAtEpochMs = now,
            )
        )
        return cid
    }

    @Test
    fun `json export and import preserves full campaign state with safe cloning`() = runBlocking {
        val originalId = seedSampleCampaign()

        val exportedJson = manager.exportCampaignJson(originalId).getOrThrow()
        assertTrue(exportedJson.contains("Ecos de Pedra"))
        assertTrue(exportedJson.contains("SEGREDO_MESTRE_ASSASSINO_OCULTO"))

        val imported = manager.importCampaignJson(exportedJson).getOrThrow()
        assertTrue(imported.clonedWithNewId)
        assertTrue(imported.campaignId != originalId)
        assertEquals(2, imported.turnsImported)

        val clonedFacts = db.worldDao().getAllFactsForCampaign(imported.campaignId)
        assertTrue(clonedFacts.any { it.visibility == "PLAYER_KNOWN" && it.objectValue.contains("código secreto") })
        assertTrue(clonedFacts.any { it.visibility == "DM_ONLY" && it.objectValue == "SEGREDO_MESTRE_ASSASSINO_OCULTO" })

        val clonedInv = db.characterDao().getAllInventoryForCampaign(imported.campaignId)
        assertTrue(clonedInv.any { it.name == "Chave de Latão" })
        assertEquals(1, db.worldDao().getAllPlayerNotesForCampaign(imported.campaignId).size)
        assertEquals(1, db.worldDao().getRelations(imported.campaignId).size)
    }

    @Test
    fun `markdown export includes chronicle and stats while strictly excluding DM_ONLY secrets`() = runBlocking {
        val cid = seedSampleCampaign()
        val md = manager.exportCampaignMarkdown(cid).getOrThrow()

        assertTrue(md.contains("# Ecos de Pedra"))
        assertTrue(md.contains("Lyra"))
        assertTrue(md.contains("Chave de Latão"))
        assertTrue(md.contains("Cerco do Porto"))
        assertTrue(md.contains("pisca em código secreto à meia-noite"))
        assertTrue(md.contains("Investigo o farol abandonado"))
        assertTrue(md.contains("1 críticos (20)"))

        assertFalse(md.contains("SEGREDO_MESTRE_ASSASSINO_OCULTO"))
        assertFalse(md.contains("RELOGIO_OCULTO_DO_MESTRE"))
    }

    @Test
    fun `closeSessionAndBackup closes current session opens next and creates internal backup`() = runBlocking {
        val cid = seedSampleCampaign()
        val summary = manager.closeSessionAndBackup(cid, "Lyra investigou o farol.").getOrThrow()

        assertEquals(1, summary.closedSessionNumber)
        assertEquals(2, summary.nextSessionNumber)
        assertEquals(2, summary.totalTurns)
        assertNotNull(summary.backupFileName)

        val active = db.campaignDao().getActiveSession(cid)
        assertNotNull(active)
        assertEquals(2, active!!.sessionNumber)

        val allSessions = db.campaignDao().getSessionsForCampaign(cid)
        assertEquals(2, allSessions.size)
        assertNotNull(allSessions.first { it.sessionNumber == 1 }.endedAtEpochMs)

        val backupFile = File(File(context.filesDir, "backups"), summary.backupFileName!!)
        assertTrue(backupFile.exists())
        assertTrue(backupFile.readText().contains("Ecos de Pedra"))
    }
}
