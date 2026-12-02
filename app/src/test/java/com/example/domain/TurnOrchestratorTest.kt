package com.example.domain

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.Fts5SchemaInitializer
import com.example.data.db.GrimorioDatabase
import com.example.data.prefs.AppPreferencesDataStore
import com.example.data.repository.CampaignRepository
import com.example.domain.context.ContextBuilder
import com.example.domain.dice.DiceEngine
import com.example.domain.facts.FactInvariantChecker
import com.example.domain.llm.HttpPreparedRequest
import com.example.domain.llm.LlmTransport
import com.example.domain.llm.ProviderKeyStore
import com.example.domain.llm.ProviderRouter
import com.example.domain.llm.ProviderType
import com.example.domain.llm.RoutableProviderKey
import com.example.domain.llm.RouterCallLogEntry
import com.example.domain.llm.TaskRole
import com.example.domain.llm.TransportResponse
import com.example.domain.orchestrator.SessionZeroConfig
import com.example.domain.orchestrator.SessionZeroManager
import com.example.domain.orchestrator.TurnOrchestrator
import com.example.domain.orchestrator.TurnStepResult
import com.example.domain.protocol.PROTOCOL_DELIMITER
import com.example.domain.protocol.ProtocolValidator
import com.example.domain.rules.RulesetLoader
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TurnOrchestratorTest {

    private lateinit var db: GrimorioDatabase
    private lateinit var prefs: AppPreferencesDataStore
    private lateinit var repo: CampaignRepository
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    private class ScriptedKeyStore : ProviderKeyStore {
        override suspend fun listKeysForTask(taskRole: TaskRole): List<RoutableProviderKey> = listOf(
            RoutableProviderKey(
                id = "key-1",
                providerType = ProviderType.OPENAI_COMPATIBLE,
                label = "FakeDM",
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

    private class QueueTransport(private val responses: ArrayDeque<TransportResponse>) : LlmTransport {
        override suspend fun postJson(request: HttpPreparedRequest, allowLocalHttp: Boolean): TransportResponse {
            return responses.removeFirst()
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
        prefs = AppPreferencesDataStore(context)
        repo = CampaignRepository(db, moshi)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun wrapOpenAi(content: String): TransportResponse {
        val escaped = content
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        return TransportResponse(
            code = 200,
            body = """{"choices":[{"message":{"role":"assistant","content":"$escaped"},"finish_reason":"stop"}],"usage":{"prompt_tokens":120,"completion_tokens":45}}""",
            retryAfterHeader = null,
        )
    }

    @Test
    fun `two step roll pipeline commits state and supports regenerate keeping rolls`() = runBlocking {
        prefs.updateAutoRollDice(false)
        val queue = ArrayDeque(
            listOf(
                wrapOpenAi("A neblina envolve a Estalagem da Bruma. O que você faz?"),
                wrapOpenAi(
                    """
                    Você força a fechadura enferrujada da adega enquanto passos se aproximam.
                    $PROTOCOL_DELIMITER
                    {"rolls":[{"id":"r1","kind":"CHECK","stat":"DES","skill":"ladinagem","dc":12,"adv":"NORMAL","why":"Arrombar a fechadura antes da ronda"}],"state":{"hp":[],"items":[],"time_advance_min":2,"conditions":[]},"facts":[],"npcs":[],"clocks":[],"suggestions":["Forçar o trinco","Esconder-se"],"scene":{"end":false}}
                    """.trimIndent()
                ),
                wrapOpenAi(
                    """
                    O trinco cede com um estalo seco e você encontra uma adaga prateada lá dentro.
                    $PROTOCOL_DELIMITER
                    {"rolls":[],"state":{"hp":[],"items":[{"op":"ADD","name":"Adaga Prateada","qty":1,"weight":0.8}],"location":"Adega Secreta","time_advance_min":5,"conditions":[]},"facts":[{"subj":"Adega Secreta","pred":"acesso","obj":"Destrancada por Andarilho","vis":"PLAYER_KNOWN","importance":7,"known_by":["PLAYER"]}],"npcs":[],"clocks":[],"suggestions":["Pegar a adaga","Descer mais"],"scene":{"end":false}}
                    """.trimIndent()
                ),
                wrapOpenAi(
                    """
                    Com precisão cirúrgica, a trava se abre e revela um pergaminho lacrado.
                    $PROTOCOL_DELIMITER
                    {"rolls":[],"state":{"hp":[],"items":[{"op":"ADD","name":"Pergaminho Lacrado","qty":1,"weight":0.1}],"location":"Adega Secreta","time_advance_min":5,"conditions":[]},"facts":[],"npcs":[],"clocks":[],"suggestions":["Ler o selo"],"scene":{"end":false}}
                    """.trimIndent()
                ),
            )
        )

        val router = ProviderRouter(ScriptedKeyStore(), QueueTransport(queue))
        val sessionZero = SessionZeroManager(db, repo, router, moshi)
        val campaignId = sessionZero.createCampaignFromSessionZero(
            SessionZeroConfig(
                campaignTitle = "Crônica Teste",
                genreTone = "Sombrio",
                settingPremise = "Cidade sitiada",
                characterName = "Andarilho",
                characterArchetype = "Ladino",
            )
        )

        val orchestrator = TurnOrchestrator(
            db = db,
            campaignRepository = repo,
            preferencesDataStore = prefs,
            providerRouter = router,
            contextBuilder = ContextBuilder(),
            protocolValidator = ProtocolValidator(moshi),
            factInvariantChecker = FactInvariantChecker(),
            rulesetLoader = RulesetLoader(moshi),
            diceEngine = DiceEngine { 14 },
            moshi = moshi,
        )

        val firstStep = orchestrator.submitPlayerAction(campaignId, "Tento abrir a fechadura da adega")
        assertTrue(firstStep is TurnStepResult.AwaitingPlayerRolls)
        val pending = (firstStep as TurnStepResult.AwaitingPlayerRolls).pending
        assertEquals(1, pending.pendingRolls.size)

        val secondStep = orchestrator.resolveRollsAndCommit(pending)
        assertTrue(secondStep is TurnStepResult.Committed)
        val committed = secondStep as TurnStepResult.Committed
        assertEquals(2, committed.turnIndex)
        assertEquals(1, committed.rollsExecuted.size)
        val originalRollTotal = committed.rollsExecuted.first().logEntity.total

        val invAfter = db.characterDao().getInventoryForCharacter(
            db.characterDao().getPlayerCharacter(campaignId)!!.id
        )
        assertTrue(invAfter.any { it.name == "Adaga Prateada" })
        assertNull(prefs.preferences.first().pendingActionText)

        val regen = orchestrator.regenerateLastTurnKeepingRolls(campaignId)
        assertTrue(regen is TurnStepResult.Committed)
        val regenCommitted = regen as TurnStepResult.Committed
        assertTrue(regenCommitted.narration.contains("pergaminho lacrado"))
        assertEquals(originalRollTotal, regenCommitted.rollsExecuted.first().logEntity.total)
    }

    @Test
    fun `scribe plan B recovers malformed master JSON and provider failure leaves no partial turn`() = runBlocking {
        prefs.updateAutoRollDice(true)
        val queue = ArrayDeque(
            listOf(
                wrapOpenAi("Início."),
                wrapOpenAi("O corredor desaba atrás de você e um vento frio sopra da cripta."),
                wrapOpenAi("Desculpe, esqueci o delimitador de novo."),
                wrapOpenAi(
                    """
                    O corredor desaba atrás de você e um vento frio sopra da cripta.
                    $PROTOCOL_DELIMITER
                    {"rolls":[],"state":{"hp":[],"items":[],"time_advance_min":3,"conditions":[]},"facts":[],"npcs":[],"clocks":[],"suggestions":["Seguir adiante"],"scene":{"end":false}}
                    """.trimIndent()
                ),
                TransportResponse(500, "err", null),
                TransportResponse(500, "err", null),
            )
        )

        val router = ProviderRouter(ScriptedKeyStore(), QueueTransport(queue))
        val sessionZero = SessionZeroManager(db, repo, router, moshi)
        val campaignId = sessionZero.createCampaignFromSessionZero(
            SessionZeroConfig("Scribe Camp", "Fantasia", "Cripta", characterName = "Kael", characterArchetype = "Guerreiro")
        )

        val orchestrator = TurnOrchestrator(
            db = db,
            campaignRepository = repo,
            preferencesDataStore = prefs,
            providerRouter = router,
            contextBuilder = ContextBuilder(),
            protocolValidator = ProtocolValidator(moshi),
            factInvariantChecker = FactInvariantChecker(),
            rulesetLoader = RulesetLoader(moshi),
            diceEngine = DiceEngine { 10 },
            moshi = moshi,
        )

        val recovered = orchestrator.submitPlayerAction(campaignId, "Avanço pela cripta")
        assertTrue(recovered is TurnStepResult.Committed)
        assertEquals(2, db.campaignDao().getLatestActiveTurnIndex(campaignId))

        val failed = orchestrator.submitPlayerAction(campaignId, "Grito na escuridão")
        assertTrue(failed is TurnStepResult.DeferredFailure)
        assertEquals(2, db.campaignDao().getLatestActiveTurnIndex(campaignId))
        assertEquals("Grito na escuridão", prefs.preferences.first().pendingActionText)
    }
}
