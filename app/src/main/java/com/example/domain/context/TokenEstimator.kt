package com.example.domain.context

import kotlin.math.ceil

class TokenEstimator(
    initialCharsPerToken: Double = 3.7,
) {
    @Volatile
    var charsPerToken: Double = initialCharsPerToken.coerceIn(2.2, 5.5)
        private set

    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        return ceil(text.length / charsPerToken).toInt().coerceAtLeast(1)
    }

    fun calibrate(promptCharsSent: Int, actualPromptTokens: Int) {
        if (promptCharsSent <= 100 || actualPromptTokens <= 20) return
        val observed = promptCharsSent.toDouble() / actualPromptTokens.toDouble()
        val clamped = observed.coerceIn(2.2, 5.5)
        charsPerToken = (charsPerToken * 0.7) + (clamped * 0.3)
    }
}
