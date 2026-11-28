package com.google.firebase.ai

import com.google.firebase.Firebase
import com.google.firebase.ai.type.GenerationConfig
import com.google.firebase.ai.type.GenerativeModel

class GenerativeBackend private constructor(val name: String) {
    companion object {
        fun agentPlatform(): GenerativeBackend = GenerativeBackend("agentPlatform")
        fun googleAI(): GenerativeBackend = GenerativeBackend("googleAI")
    }
}

class FirebaseAI(val backend: GenerativeBackend) {
    fun generativeModel(modelName: String, generationConfig: GenerationConfig? = null): GenerativeModel =
        GenerativeModel(modelName)
}

fun Firebase.ai(backend: GenerativeBackend): FirebaseAI = FirebaseAI(backend)
