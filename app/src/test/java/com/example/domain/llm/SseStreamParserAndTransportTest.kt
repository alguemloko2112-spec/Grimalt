package com.example.domain.llm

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
import com.example.domain.orchestrator.TurnOrchestrator
import com.example.domain.protocol.PROTOCOL_DELIMITER
import com.example.domain.protocol.ProtocolValidator
import com.example.domain.rules.RulesetLoader
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SseStreamParserAndTransportTest {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    @Test
    fun `sse parser handles openai gemini and claude data lines`() {
        val parser = SseStreamParser(moshi)

        val openAiText = parser.parseDataLine(
            ProviderType.OPENAI_COMPATIBLE,
            """data: {"choices":[{"delta":{"content":"Olá "}}],"usage":{"prompt_tokens":50,"completion_tokens":12}}""",
        )!!
        assertEquals("Olá ", openAiText.textDelta)
        assertEquals(50, openAiText.promptTokens)
        assertEquals(12, openAiText.completionTokens)

        val done = parser.parseDataLine(ProviderType.OPENAI_COMPATIBLE, "data: [DONE]")!!
        assertTrue(done.isDone)

        val gemini = parser.parseDataLine(
            ProviderType.GEMINI,
            """data: {"candidates":[{"content":{"parts":[{"text":"aventura"}]}}],"usageMetadata":{"promptTokenCount":40,"candidatesTokenCount":8,"cachedContentTokenCount":10}}""",
        )!!
        assertEquals("aventura", gemini.textDelta)
        assertEquals(40, gemini.promptTokens)
        assertEquals(8, gemini.completionTokens)
        assertEquals(10, gemini.cachedTokens)

        val claudeStart = parser.parseDataLine(
            ProviderType.CLAUDE,
            """data: {"type":"message_start","message":{"usage":{"input_tokens":33,"cache_read_input_tokens":7}}}""",
        )!!
        assertEquals(33, claudeStart.promptTokens)
        assertEquals(7, claudeStart.cachedTokens)

        val claudeDelta = parser.parseDataLine(
            ProviderType.CLAUDE,
            """data: {"type":"content_block_delta","delta":{"text":"Sino"}}""",
        )!!
        assertEquals("Sino", claudeDelta.textDelta)
    }

    @Test
    fun `router and okhttp transport stream sse chunks incrementally via mockwebserver`() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val sseBody = listOf(
                """data: {"choices":[{"delta":{"content":"A porta "}}]}""",
                "",
                """data: {"choices":[{"delta":{"content":"range alto."}}]}""",
                "",
                """data: {"choices":[{"delta":{}}],"usage":{"prompt_tokens":110,"completion_tokens":18}}""",
                "",
                "data: [DONE]",
                "",
            ).joinToString("\n")

            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(sseBody)
            )

            val baseUrl = server.url("/v1").toString().trimEnd('/')
            val recordedLogs = mutableListOf<RouterCallLogEntry>()
            val keyStore = object : ProviderKeyStore {
                override suspend fun listKeysForTask(taskRole: TaskRole) = listOf(
                    RoutableProviderKey(
                        id = "local-sse",
                        providerType = ProviderType.OPENAI_COMPATIBLE,
                        label = "LocalSSE",
                        baseUrl = baseUrl,
                        allowLocalHttp = true,
                        apiKeyPlaintext = "sk-local",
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
                override suspend fun recordCallLog(entry: RouterCallLogEntry) {
                    recordedLogs += entry
                }
            }

            val router = ProviderRouter(keyStore, OkHttpLlmTransport())
            val chunks = mutableListOf<String>()

            val outcome = router.execute(
                campaignId = null,
                sessionId = null,
                turnId = null,
                taskRole = TaskRole.NARRATION,
                onStreamDelta = { chunks += it },
            ) { _, _ ->
                LlmRequestPayload(
                    taskRole = TaskRole.NARRATION,
                    systemPromptPrefix = "Mestre",
                    dynamicMemoryContext = "",
                    historyMessages = emptyList(),
                    userPrompt = "Abro a porta.",
                )
            }

            assertTrue(outcome is RouterOutcome.Success)
            val success = (outcome as RouterOutcome.Success).response
            assertEquals("A porta range alto.", success.text)
            assertEquals(listOf("A porta ", "range alto."), chunks)
            assertEquals(110, success.promptTokens)
            assertEquals(18, success.completionTokens)
            assertEquals("SUCCESS", recordedLogs.single().status)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `extractStreamableProse strips reasoning tags and protocol delimiter while streaming`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GrimorioDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    Fts5SchemaInitializer.ensureFtsTablesAndTriggers(db)
                }
            })
            .build()
        try {
            val orchestrator = TurnOrchestrator(
                db = db,
                campaignRepository = CampaignRepository(db, moshi),
                preferencesDataStore = AppPreferencesDataStore(context),
                providerRouter = ProviderRouter(
                    object : ProviderKeyStore {
                        override suspend fun listKeysForTask(taskRole: TaskRole) = emptyList<RoutableProviderKey>()
                        override suspend fun markCooldown(keyId: String, cooldownUntilEpochMs: Long, consecutiveFailures: Int) = Unit
                        override suspend fun disableKey(keyId: String, reasonPtBr: String) = Unit
                        override suspend fun resetHealth(keyId: String) = Unit
                        override suspend fun recordCallLog(entry: RouterCallLogEntry) = Unit
                    },
                    OkHttpLlmTransport(),
                ),
                contextBuilder = ContextBuilder(),
                protocolValidator = ProtocolValidator(moshi),
                factInvariantChecker = FactInvariantChecker(),
                rulesetLoader = RulesetLoader(moshi),
                diceEngine = DiceEngine(),
                moshi = moshi,
            )

            assertEquals(
                "O vento uiva.",
                orchestrator.extractStreamableProse("<think>planejamento</think>\nO vento uiva.\n---GRIM"),
            )
            assertEquals(
                "O vento uiva.",
                orchestrator.extractStreamableProse("O vento uiva.\n$PROTOCOL_DELIMITER\n{\"rolls\":[]}"),
            )
        } finally {
            db.close()
        }
    }
}
