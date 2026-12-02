package com.example.domain.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class TransportResponse(
    val code: Int,
    val body: String,
    val retryAfterHeader: String?,
)

data class StreamedTransportResponse(
    val code: Int,
    val rawBody: String,
    val parsedBody: ParsedProviderBody?,
    val retryAfterHeader: String?,
)

interface LlmTransport {
    suspend fun postJson(request: HttpPreparedRequest, allowLocalHttp: Boolean): TransportResponse

    suspend fun postJsonStream(
        request: HttpPreparedRequest,
        providerType: ProviderType,
        allowLocalHttp: Boolean,
        onTextDelta: (String) -> Unit,
    ): StreamedTransportResponse {
        val resp = postJson(request, allowLocalHttp)
        return StreamedTransportResponse(
            code = resp.code,
            rawBody = resp.body,
            parsedBody = null,
            retryAfterHeader = resp.retryAfterHeader,
        )
    }
}

class OkHttpLlmTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val sseParser: SseStreamParser = SseStreamParser(),
    private val payloadCodec: ProviderPayloadCodec = ProviderPayloadCodec(),
) : LlmTransport {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun postJson(
        request: HttpPreparedRequest,
        allowLocalHttp: Boolean,
    ): TransportResponse = withContext(Dispatchers.IO) {
        when (val urlCheck = ProviderUrlPolicy.validate(request.url, allowLocalHttp)) {
            is UrlValidationResult.Rejected -> throw SecurityException(urlCheck.reasonPtBr)
            is UrlValidationResult.Valid -> Unit
        }

        val builder = Request.Builder()
            .url(request.url)
            .post(request.jsonBody.toRequestBody(jsonMediaType))

        request.headers.forEach { (k, v) -> builder.addHeader(k, v) }

        client.newCall(builder.build()).execute().use { response ->
            TransportResponse(
                code = response.code,
                body = response.body?.string().orEmpty(),
                retryAfterHeader = response.header("Retry-After"),
            )
        }
    }

    override suspend fun postJsonStream(
        request: HttpPreparedRequest,
        providerType: ProviderType,
        allowLocalHttp: Boolean,
        onTextDelta: (String) -> Unit,
    ): StreamedTransportResponse = withContext(Dispatchers.IO) {
        when (val urlCheck = ProviderUrlPolicy.validate(request.url, allowLocalHttp)) {
            is UrlValidationResult.Rejected -> throw SecurityException(urlCheck.reasonPtBr)
            is UrlValidationResult.Valid -> Unit
        }

        val builder = Request.Builder()
            .url(request.url)
            .addHeader("Accept", "text/event-stream")
            .post(request.jsonBody.toRequestBody(jsonMediaType))

        request.headers.forEach { (k, v) -> builder.addHeader(k, v) }

        client.newCall(builder.build()).execute().use { response ->
            val retryAfter = response.header("Retry-After")
            if (response.code !in 200..299) {
                return@withContext StreamedTransportResponse(
                    code = response.code,
                    rawBody = response.body?.string().orEmpty(),
                    parsedBody = null,
                    retryAfterHeader = retryAfter,
                )
            }

            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val body = response.body ?: return@withContext StreamedTransportResponse(
                code = response.code,
                rawBody = "",
                parsedBody = ParsedProviderBody.ParseError("Resposta de stream vazia."),
                retryAfterHeader = retryAfter,
            )

            if (contentType.contains("application/json")) {
                val raw = body.string()
                val parsed = payloadCodec.parseResponse(providerType, raw)
                if (parsed is ParsedProviderBody.Success) {
                    onTextDelta(parsed.text)
                }
                return@withContext StreamedTransportResponse(
                    code = response.code,
                    rawBody = raw,
                    parsedBody = parsed,
                    retryAfterHeader = retryAfter,
                )
            }

            val accumulated = StringBuilder()
            var promptTokens = 0
            var completionTokens = 0
            var cachedTokens = 0
            var blockedReason: String? = null

            val source = body.source()
            while (true) {
                val line = source.readUtf8Line() ?: break
                val delta = sseParser.parseDataLine(providerType, line) ?: continue
                if (delta.blockedReason != null) {
                    blockedReason = delta.blockedReason
                }
                if (delta.promptTokens > 0) promptTokens = delta.promptTokens
                if (delta.completionTokens > 0) completionTokens = delta.completionTokens
                if (delta.cachedTokens > 0) cachedTokens = delta.cachedTokens
                if (delta.textDelta.isNotEmpty()) {
                    accumulated.append(delta.textDelta)
                    onTextDelta(delta.textDelta)
                }
                if (delta.isDone) break
            }

            val finalText = accumulated.toString()
            val parsedResult = when {
                blockedReason != null -> ParsedProviderBody.ContentBlocked(blockedReason!!)
                finalText.isBlank() -> ParsedProviderBody.ParseError("Stream SSE concluído sem texto.")
                else -> ParsedProviderBody.Success(
                    text = finalText,
                    promptTokens = promptTokens,
                    completionTokens = completionTokens,
                    cachedTokens = cachedTokens,
                )
            }

            StreamedTransportResponse(
                code = response.code,
                rawBody = finalText,
                parsedBody = parsedResult,
                retryAfterHeader = retryAfter,
            )
        }
    }
}
