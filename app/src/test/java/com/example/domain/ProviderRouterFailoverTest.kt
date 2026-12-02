package com.example.domain

import com.example.domain.context.TokenEstimator
import com.example.domain.llm.LlmRequestPayload
import com.example.domain.llm.OkHttpLlmTransport
import com.example.domain.llm.ProviderKeyStore
import com.example.domain.llm.ProviderRouter
import com.example.domain.llm.ProviderType
import com.example.domain.llm.RoutableProviderKey
import com.example.domain.llm.RouterCallLogEntry
import com.example.domain.llm.RouterOutcome
import com.example.domain.llm.TaskRole
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class ProviderRouterFailoverTest {

    private lateinit var server1: MockWebServer
    private lateinit var server2: MockWebServer

    @Before
    fun setUp() {
        server1 = MockWebServer().apply { start() }
        server2 = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server1.shutdown()
        server2.shutdown()
    }

    private class FakeKeyStore(initial: List<RoutableProviderKey>) : ProviderKeyStore {
        val keys = initial.associateBy { it.id }.toMutableMap()
        val disabledReasons = mutableMapOf<String, String>()
        val cooldowns = mutableMapOf<String, Long>()
        val logs = mutableListOf<RouterCallLogEntry>()

        override suspend fun listKeysForTask(taskRole: TaskRole): List<RoutableProviderKey> =
            keys.values.toList()

        override suspend fun markCooldown(keyId: String, cooldownUntilEpochMs: Long, consecutiveFailures: Int) {
            cooldowns[keyId] = cooldownUntilEpochMs
            keys[keyId]?.let {
                keys[keyId] = it.copy(cooldownUntilEpochMs = cooldownUntilEpochMs, consecutiveFailures = consecutiveFailures)
            }
        }

        override suspend fun disableKey(keyId: String, reasonPtBr: String) {
            disabledReasons[keyId] = reasonPtBr
            keys[keyId]?.let { keys[keyId] = it.copy(isEnabled = false) }
        }

        override suspend fun resetHealth(keyId: String) {
            keys[keyId]?.let { keys[keyId] = it.copy(consecutiveFailures = 0, cooldownUntilEpochMs = 0L) }
        }

        override suspend fun recordCallLog(entry: RouterCallLogEntry) {
            logs += entry
        }
    }

    private fun testTransport(): OkHttpLlmTransport = OkHttpLlmTransport(
        OkHttpClient.Builder()
            .connectTimeout(500, TimeUnit.MILLISECONDS)
            .readTimeout(500, TimeUnit.MILLISECONDS)
            .build()
    )

    private fun keyFor(
        id: String,
        server: MockWebServer,
        type: ProviderType = ProviderType.OPENAI_COMPATIBLE,
        model: String = "gpt-4o-mini",
        priority: Int = 1,
    ) = RoutableProviderKey(
        id = id,
        providerType = type,
        label = "Chave-$id",
        baseUrl = server.url("/v1").toString().trimEnd('/'),
        allowLocalHttp = true,
        apiKeyPlaintext = "sk-$id",
        modelId = model,
        narrationPriority = priority,
        maintenancePriority = priority,
        isEnabled = true,
        cooldownUntilEpochMs = 0L,
        consecutiveFailures = 0,
    )

    private fun openAiOkJson(text: String, promptTokens: Int = 200) = """
        {"choices":[{"message":{"role":"assistant","content":"$text"},"finish_reason":"stop"}],"usage":{"prompt_tokens":$promptTokens,"completion_tokens":40}}
    """.trimIndent()

    @Test
    fun `429 puts first key on Retry-After cooldown and fails over to second provider`() = runBlocking {
        server1.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "45").setBody("rate limit"))
        server2.enqueue(MockResponse().setResponseCode(200).setBody(openAiOkJson("Sombra respondeu.")))

        val store = FakeKeyStore(listOf(keyFor("k1", server1, priority = 1), keyFor("k2", server2, priority = 2)))
        val now = 1_000_000L
        val router = ProviderRouter(store, testTransport(), clockMs = { now })

        val outcome = router.execute("c1", "s1", "t1", TaskRole.NARRATION) { _, _ ->
            LlmRequestPayload(TaskRole.NARRATION, "SYS", "MEM", emptyList(), "Ação")
        }

        assertTrue(outcome is RouterOutcome.Success)
        assertEquals("Sombra respondeu.", (outcome as RouterOutcome.Success).response.text)
        assertEquals(now + 45_000L, store.cooldowns["k1"])
        assertEquals(2, store.logs.size)
    }

    @Test
    fun `401 disables unauthorized key and fails over`() = runBlocking {
        server1.enqueue(MockResponse().setResponseCode(401).setBody("invalid key"))
        server2.enqueue(MockResponse().setResponseCode(200).setBody(openAiOkJson("Fallback ok.")))

        val store = FakeKeyStore(listOf(keyFor("k1", server1, priority = 1), keyFor("k2", server2, priority = 2)))
        val router = ProviderRouter(store, testTransport())

        val outcome = router.execute("c1", "s1", "t1", TaskRole.NARRATION) { _, _ ->
            LlmRequestPayload(TaskRole.NARRATION, "SYS", "MEM", emptyList(), "Ação")
        }

        assertTrue(outcome is RouterOutcome.Success)
        assertFalse(store.keys["k1"]!!.isEnabled)
        assertTrue(store.disabledReasons["k1"]!!.contains("401"))
    }

    @Test
    fun `503 and timeout retry once before failing over to next provider`() = runBlocking {
        server1.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))
        server1.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        server2.enqueue(MockResponse().setResponseCode(200).setBody(openAiOkJson("Recuperado no backup.")))

        val store = FakeKeyStore(listOf(keyFor("k1", server1, priority = 1), keyFor("k2", server2, priority = 2)))
        val router = ProviderRouter(store, testTransport())

        val outcome = router.execute("c1", "s1", "t1", TaskRole.NARRATION) { _, _ ->
            LlmRequestPayload(TaskRole.NARRATION, "SYS", "MEM", emptyList(), "Ação")
        }

        assertTrue(outcome is RouterOutcome.Success)
        assertEquals(2, server1.requestCount)
        assertEquals(1, server2.requestCount)
    }

    @Test
    fun `400 context too large shrinks context and retries same provider`() = runBlocking {
        server1.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"code":"context_length_exceeded"}}"""))
        server1.enqueue(MockResponse().setResponseCode(200).setBody(openAiOkJson("Com contexto menor.", promptTokens = 300)))

        val store = FakeKeyStore(listOf(keyFor("k1", server1, priority = 1)))
        val estimator = TokenEstimator()
        val router = ProviderRouter(store, testTransport(), tokenEstimator = estimator)

        val seenFactors = mutableListOf<Double>()
        val outcome = router.execute("c1", "s1", "t1", TaskRole.NARRATION) { _, shrinkFactor ->
            seenFactors += shrinkFactor
            LlmRequestPayload(TaskRole.NARRATION, "SYS", "MEM".repeat((100 * shrinkFactor).toInt()), emptyList(), "Ação")
        }

        assertTrue(outcome is RouterOutcome.Success)
        assertEquals(listOf(1.0, 0.60), seenFactors)
        assertEquals(2, server1.requestCount)
    }

    @Test
    fun `content block fails over and all failed queues pending action`() = runBlocking {
        server1.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[{"message":{"role":"assistant","content":""},"finish_reason":"content_filter"}]}"""))
        server2.enqueue(MockResponse().setResponseCode(500).setBody("err"))
        server2.enqueue(MockResponse().setResponseCode(500).setBody("err"))

        val store = FakeKeyStore(listOf(keyFor("k1", server1, priority = 1), keyFor("k2", server2, priority = 2)))
        val router = ProviderRouter(store, testTransport())

        val outcome = router.execute("c1", "s1", "t1", TaskRole.NARRATION) { _, _ ->
            LlmRequestPayload(TaskRole.NARRATION, "SYS", "MEM", emptyList(), "Ação")
        }

        assertTrue(outcome is RouterOutcome.AllFailed)
        assertTrue((outcome as RouterOutcome.AllFailed).shouldQueuePendingAction)
        assertEquals("CONTENT_BLOCK", store.logs.first().status)
    }

    @Test
    fun `503 on SSE stream falls back to non-streaming endpoint and succeeds`() = runBlocking {
        server1.enqueue(
            MockResponse().setResponseCode(503).setBody(
                """{"error":{"code":503,"message":"This model is currently experiencing high demand.","status":"UNAVAILABLE"}}"""
            )
        )
        server1.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"candidates":[{"content":{"parts":[{"text":"A névoa se dissipa."}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":50,"candidatesTokenCount":12}}
                """.trimIndent()
            )
        )

        val geminiKey = RoutableProviderKey(
            id = "g1",
            providerType = ProviderType.GEMINI,
            label = "Gemini Free",
            baseUrl = server1.url("/v1beta").toString().trimEnd('/'),
            allowLocalHttp = true,
            apiKeyPlaintext = "AIza-test",
            modelId = "gemini-2.5-flash",
            narrationPriority = 1,
            maintenancePriority = 1,
            isEnabled = true,
            cooldownUntilEpochMs = 0L,
            consecutiveFailures = 0,
        )
        val store = FakeKeyStore(listOf(geminiKey))
        val router = ProviderRouter(store, testTransport(), retryDelayMs = 10L)
        val streamedDeltas = mutableListOf<String>()

        val outcome = router.execute(
            campaignId = "c1",
            sessionId = "s1",
            turnId = "t1",
            taskRole = TaskRole.NARRATION,
            onStreamDelta = { streamedDeltas += it },
        ) { _, _ ->
            LlmRequestPayload(TaskRole.NARRATION, "SYS", "MEM", emptyList(), "Ação")
        }

        assertTrue(outcome is RouterOutcome.Success)
        assertEquals("A névoa se dissipa.", (outcome as RouterOutcome.Success).response.text)
        assertEquals(2, server1.requestCount)
        val req1 = server1.takeRequest()
        val req2 = server1.takeRequest()
        assertTrue(req1.path!!.contains("streamGenerateContent"))
        assertTrue(req2.path!!.contains(":generateContent"))
    }

    @Test
    fun `single key in short transient cooldown allows manual retry and surfaces 503 message`() = runBlocking {
        val coolingKey = keyFor("k1", server1, priority = 1).copy(
            cooldownUntilEpochMs = 1_008_000L,
            consecutiveFailures = 1,
        )
        server1.enqueue(
            MockResponse().setResponseCode(503).setBody(
                """{"error":{"message":"Model overloaded right now"}}"""
            )
        )
        server1.enqueue(
            MockResponse().setResponseCode(503).setBody(
                """{"error":{"message":"Model overloaded right now"}}"""
            )
        )

        val store = FakeKeyStore(listOf(coolingKey))
        val router = ProviderRouter(store, testTransport(), clockMs = { 1_000_000L }, retryDelayMs = 10L)

        val outcome = router.execute("c1", "s1", "t1", TaskRole.NARRATION) { _, _ ->
            LlmRequestPayload(TaskRole.NARRATION, "SYS", "MEM", emptyList(), "Ação")
        }

        assertTrue(outcome is RouterOutcome.AllFailed)
        val failed = outcome as RouterOutcome.AllFailed
        assertTrue(failed.lastErrorPtBr.contains("HTTP 503"))
        assertTrue(failed.lastErrorPtBr.contains("Model overloaded right now"))
        assertEquals(2, server1.requestCount)
    }
}
