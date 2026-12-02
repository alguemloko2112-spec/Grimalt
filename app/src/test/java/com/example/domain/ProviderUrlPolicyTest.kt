package com.example.domain

import com.example.domain.llm.ProviderUrlPolicy
import com.example.domain.llm.UrlValidationResult
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderUrlPolicyTest {

    @Test
    fun `enforces https for remote hosts and explicit opt-in for local http`() {
        assertTrue(
            ProviderUrlPolicy.validate("http://api.openai.com/v1", allowLocalHttp = true)
                is UrlValidationResult.Rejected
        )
        assertTrue(
            ProviderUrlPolicy.validate("https://api.openai.com/v1", allowLocalHttp = false)
                is UrlValidationResult.Valid
        )
        assertTrue(
            ProviderUrlPolicy.validate("http://192.168.1.40:11434/v1", allowLocalHttp = false)
                is UrlValidationResult.Rejected
        )
        assertTrue(
            ProviderUrlPolicy.validate("http://192.168.1.40:11434/v1", allowLocalHttp = true)
                is UrlValidationResult.Valid
        )
        assertTrue(
            ProviderUrlPolicy.validate("http://localhost:11434/v1", allowLocalHttp = true)
                is UrlValidationResult.Valid
        )
    }
}
