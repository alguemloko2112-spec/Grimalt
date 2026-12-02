package com.example.domain.orchestrator

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.Fts5SchemaInitializer
import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.FactEntity
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.TurnEntity
import com.example.data.repository.CampaignRepository
import com.example.domain.llm.HttpPreparedRequest
import com.example.domain.llm.LlmTransport
import com.example.domain.llm.ProviderKeyStore
import com.example.domain.llm.ProviderRouter
import com.example.domain.llm.ProviderType
import com.example.domain.llm.RoutableProviderKey
import com.example.domain.llm.RouterCallLogEntry
import com.example.domain.llm.TaskRole
import com.example.domain.llm.TransportResponse
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoherenceAuditorTest {

    private lateinit var db: GrimorioDatabase
    private lateinit var repo: CampaignRepository
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    private class SingleKeyStore : ProviderKeyStore {
        override suspend fun listKeysForTask(taskRole: TaskRole): List<RoutableProviderKey> = listOf(
            RoutableProviderKey(
                id = "k-auditor",
                providerType = ProviderType.OPENAI_COMPATIBLE,
                label = "AuditorMock",
                baseUrl = "https://fake.local/v1",
                allowLocalHttp = false,
                apiKeyPlaintext = "sk-test",
                modelId = "gpt-4o-mini",
                narrationPriority = 1,
                maintenancePriority = 1,
                isEnabled = true,
                cooldownUntilEpochMs = 0L,
                consecutiveFailures = 0,
            )
        )
        override suspend fun markCooldown(keyId: String, cooldownUntilEpochMs: Long, consecutiveFailures: Int) = Unit
        override suspend fun disableKey(keyId: String, reasonPtBr: String) = Unit
        override suspend fun resetHealth(keyId: String) = Unit
        override suspend fun recordCallLog(entry: RouterCallLogEntry) = Unit
    }

    private class FakeAuditorTransport(private val jsonReply: String) : LlmTransport {
        override suspend fun postJson(request: HttpPreparedRequest, allowLocalHttp: Boolean): TransportResponse {
            val escaped = jsonReply.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
            return TransportResponse(
                code = 200,
                body = """{"choices":[{"message":{"role":"assistant","content":"$escaped"},"finish_reason":"stop"}],"usage":{"prompt_tokens":60,"completion_tokens":30}}""",
                retryAfterHeader = null,
            )
        }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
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
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `auditor flags dead NPC acting in narration conflicting facts and AI issues`() = runBlocking {
        val router = ProviderRouter(
            SingleKeyStore(),
            FakeAuditorTransport("""{"issues":[{"severity":"BAIXA","description":"Clima mudou de nevasca para sol sem intervalo.","suggestedFix":"Citar passagem do tempo."}]}"""),
        )
        val sz = SessionZeroManager(
            db,
            repo,
            ProviderRouter(
                object : ProviderKeyStore {
                    override suspend fun listKeysForTask(taskRole: TaskRole) = emptyList<RoutableProviderKey>()
                    override suspend fun markCooldown(keyId: String, cooldownUntilEpochMs: Long, consecutiveFailures: Int) = Unit
                    override suspend fun disableKey(keyId: String, reasonPtBr: String) = Unit
                    override suspend fun resetHealth(keyId: String) = Unit
                    override suspend fun recordCallLog(entry: RouterCallLogEntry) = Unit
                },
                FakeAuditorTransport("{}"),
            ),
            moshi,
        )

        val cid = sz.createCampaignFromSessionZero(
            SessionZeroConfig(
                campaignTitle = "Auditoria Teste",
                genreTone = "Sombrio",
                settingPremise = "Vila isolada",
                characterName = "Doran",
                characterArchetype = "Cavaleiro",
            )
        )
        val session = db.campaignDao().getActiveSession(cid)!!
        val now = System.currentTimeMillis()

        db.worldDao().upsertEntity(
            GameEntityRecord(
                id = UUID.randomUUID().toString(),
                campaignId = cid,
                kind = "NPC",
                name = "Barão Malakor",
                aliasesJson = "[]",
                tagsJson = "[]",
                cardJson = "Morreu na torre",
                isAlive = false,
                isPinned = false,
                importance = 8,
                lastSeenTurnIndex = 1,
                updatedAtEpochMs = now,
            )
        )
        db.campaignDao().insertTurn(
            TurnEntity(
                id = UUID.randomUUID().toString(),
                campaignId = cid,
                sessionId = session.id,
                turnIndex = 2,
                playerAction = "Entro na taverna",
                narration = "Barão Malakor ergue a taça e sorri para você no balcão.",
                structuredJson = "{}",
                suggestionsJson = "[]",
                providerId = "OPENAI_COMPATIBLE",
                modelId = "gpt-4o-mini",
                inputTokens = 50,
                outputTokens = 40,
                cachedTokens = 0,
                latencyMs = 200,
                createdAtEpochMs = now,
            )
        )
        db.worldDao().upsertFacts(
            listOf(
                FactEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = cid,
                    subject = "Ponte Norte",
                    predicate = "estado",
                    objectValue = "intacta",
                    importance = 6,
                    visibility = "PLAYER_KNOWN",
                    knownByJson = "[\"PLAYER\"]",
                    originTurnIndex = 1,
                    createdAtEpochMs = now,
                ),
                FactEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = cid,
                    subject = "Ponte Norte",
                    predicate = "estado",
                    objectValue = "destruída",
                    importance = 7,
                    visibility = "PLAYER_KNOWN",
                    knownByJson = "[\"PLAYER\"]",
                    originTurnIndex = 2,
                    createdAtEpochMs = now,
                ),
            )
        )

        val auditor = CoherenceAuditor(db, router, moshi)
        val result = auditor.runAudit(cid, useAiIfAvailable = true)

        assertTrue(result.usedAiModel)
        assertTrue(result.issues.any { it.description.contains("Barão Malakor") })
        assertTrue(result.issues.any { it.description.contains("Ponte Norte") })
        assertTrue(result.issues.any { it.description.contains("Clima mudou") })

        val auditEvents = db.campaignDao().getAllEventsForCampaign(cid).filter { it.eventType == "COHERENCE_AUDIT" }
        assertTrue(auditEvents.isNotEmpty())
    }
}
