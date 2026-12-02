package com.example.domain.llm

import java.net.URI

sealed class UrlValidationResult {
    data class Valid(val normalizedBaseUrl: String, val isLocalCleartext: Boolean) : UrlValidationResult()
    data class Rejected(val reasonPtBr: String) : UrlValidationResult()
}

object ProviderUrlPolicy {

    fun validate(rawUrl: String, allowLocalHttp: Boolean): UrlValidationResult {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) {
            return UrlValidationResult.Rejected("URL base não pode estar vazia.")
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Throwable) {
            return UrlValidationResult.Rejected("URL inválida: '$rawUrl'")
        }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        if (scheme.isNullOrBlank() || host.isNullOrBlank()) {
            return UrlValidationResult.Rejected("URL precisa incluir protocolo e host válidos.")
        }

        return when (scheme) {
            "https" -> UrlValidationResult.Valid(trimmed, isLocalCleartext = false)
            "http" -> {
                if (!isLocalOrLanHost(host)) {
                    UrlValidationResult.Rejected(
                        "HTTPS obrigatório para servidores remotos ('$host'). HTTP só é permitido em rede local."
                    )
                } else if (!allowLocalHttp) {
                    UrlValidationResult.Rejected(
                        "HTTP em rede local ('$host') requer confirmação explícita de aviso de segurança."
                    )
                } else {
                    UrlValidationResult.Valid(trimmed, isLocalCleartext = true)
                }
            }
            else -> UrlValidationResult.Rejected("Protocolo não suportado '$scheme'. Use HTTPS.")
        }
    }

    fun isLocalOrLanHost(host: String): Boolean {
        val h = host.lowercase()
        if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h == "10.0.2.2" || h.endsWith(".local")) {
            return true
        }
        val parts = h.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            if (a == 10) return true
            if (a == 192 && b == 168) return true
            if (a == 172 && b in 16..31) return true
            if (a == 127) return true
        }
        return false
    }
}
