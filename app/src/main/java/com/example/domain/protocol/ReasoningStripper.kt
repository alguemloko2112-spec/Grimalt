package com.example.domain.protocol

object ReasoningStripper {
    private val thinkTagRegex = Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE)
    private val reasoningTagRegex = Regex("""<reasoning>[\s\S]*?</reasoning>""", RegexOption.IGNORE_CASE)
    private val thoughtTagRegex = Regex("""<thought>[\s\S]*?</thought>""", RegexOption.IGNORE_CASE)
    private val unclosedThinkRegex = Regex("""<think>[\s\S]*$""", RegexOption.IGNORE_CASE)

    fun strip(rawText: String): String {
        return rawText
            .replace(thinkTagRegex, "")
            .replace(reasoningTagRegex, "")
            .replace(thoughtTagRegex, "")
            .replace(unclosedThinkRegex, "")
            .trim()
    }
}
