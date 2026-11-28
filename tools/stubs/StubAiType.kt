package com.google.firebase.ai.type

class GenerationConfig(val responseMimeType: String?)

class GenerationConfigBuilder {
    var responseMimeType: String? = null
    fun build(): GenerationConfig = GenerationConfig(responseMimeType)
}

fun generationConfig(block: GenerationConfigBuilder.() -> Unit): GenerationConfig =
    GenerationConfigBuilder().apply(block).build()

class GenerateContentResponse(val text: String?)

class GenerativeModel(val modelName: String) {
    var handler: (String) -> String? = { null }
    var callCount: Int = 0
        private set
    var lastPrompt: String? = null
        private set

    suspend fun generateContent(prompt: String): GenerateContentResponse {
        callCount++
        lastPrompt = prompt
        return GenerateContentResponse(handler(prompt))
    }
}
