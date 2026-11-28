package com.osactionagent.router

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.tasks.await

/**
 * C5b — Tier 2 cloud router on the Firebase AI Logic SDK (aligned
 * 2026-11-27, context file 02). Built from the user's secure template with
 * three documented adaptations (see context/06_PROGRESS_TRACKER.md):
 *  1. Package is this project's `com.osactionagent.router`, not the
 *     template's `com.hackathon.automation.security`.
 *  2. The template's prompt interpolation was mangled (escaped `\${...}`
 *     and `\(${...}\)` sequences would have printed literally); the prompt
 *     below uses real Kotlin interpolation.
 *  3. The template returned the raw model String. File 02 forbids
 *     free-form text reaching the executor, so this returns a validated
 *     [ModelAction] — the raw text never leaves this class.
 *
 * Security contract (from the template, kept exactly):
 * every network call is preceded by a Firebase App Check token fetch
 * (Play Integrity in release, Debug provider in debug). A missing, blank,
 * or failed token aborts the request — fail closed, no exceptions.
 *
 * Input contract: [maskedUiTree] MUST be DataPurifier output. This class
 * never receives, and must never be given, an unmasked UI tree.
 */
class VertexAIRouter internal constructor(
    modelFactory: () -> GenerativeModel,
    private val appCheckTokenProvider: suspend () -> String?
) {

    /**
     * Created lazily on first use, never at construction: the router is
     * instantiated inside AccessibilityService.onServiceConnected, and a
     * Firebase failure there must not crash the accessibility service
     * (Android marks a crashing service "malfunctioning" and disables it).
     */
    private val cloudModel: GenerativeModel by lazy(modelFactory)

    constructor() : this({ defaultCloudModel() }, defaultAppCheckTokenProvider())

    /**
     * Verifies App Check, sends intent + masked layout to the cloud model,
     * and returns the validated action. Throws [SecurityException] if App
     * Check fails (fail closed), and [RouterException] if the model call
     * fails or its output is not a valid action for the current layout —
     * in both cases nothing is executed by the caller.
     */
    suspend fun processAutomatedIntent(maskedUiTree: String, userCommand: String): ModelAction {
        require(maskedUiTree.isNotBlank()) { "maskedUiTree must not be blank" }
        require(userCommand.isNotBlank()) { "userCommand must not be blank" }

        verifyAppCheckOrFailClosed()

        val fullPrompt = buildPrompt(maskedUiTree, userCommand)
        val response = try {
            cloudModel.generateContent(fullPrompt)
        } catch (e: Exception) {
            Log.e(TAG, "[REASONING] Cloud model call failed; no action will be executed.", e)
            throw RouterException("Cloud model call failed: ${e.message}", e)
        }

        val rawText = response.text
        if (rawText.isNullOrBlank()) {
            Log.e(TAG, "[REASONING] Cloud model returned an empty response; executing nothing.")
            throw RouterException("Cloud model returned an empty response")
        }

        val parsed = ModelActionParser.parse(rawText).getOrElse { error ->
            Log.e(TAG, "[REASONING] Model output rejected by schema validation: ${error.message}")
            throw RouterException("Model output failed schema validation: ${error.message}", error)
        }

        // The target must exist in the layout the model was actually shown.
        val target = parsed.targetNodeId
        if (target != null && !maskedUiTree.contains(target)) {
            Log.e(TAG, "[REASONING] Model returned target_node_id not present in the current layout; executing nothing.")
            throw RouterException("target_node_id '$target' is not present in the current UI layout")
        }

        // thought is diagnostic only — log its length, never its text (file 03).
        Log.d(TAG, "[REASONING] IN_CLOUD action=${parsed.action} target=${parsed.targetNodeId} " +
            "direction=${parsed.direction} thoughtLength=${parsed.thought.length}")
        return parsed
    }

    private suspend fun verifyAppCheckOrFailClosed() {
        Log.d(TAG, "[SECURITY] Verifying device integrity via App Check tokens...")
        try {
            val token = appCheckTokenProvider()
            if (token.isNullOrBlank()) {
                throw SecurityException("App Check challenge returned empty or invalid token.")
            }
            Log.d(TAG, "[SECURITY] Device verified. Transmitting masked tree payload.")
        } catch (e: SecurityException) {
            Log.e(TAG, "[FAIL CLOSED] Aborting network request. Device failed verification.", e)
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "[FAIL CLOSED] Aborting network request. Device failed verification.", e)
            throw SecurityException("Execution aborted: Local device failed authentication protocol.", e)
        }
    }

    internal fun buildPrompt(maskedUiTree: String, userCommand: String): String {
        val systemPrompt = """
            You are an Android OS automation core. You receive a simplified, PII-masked Markdown layout mapping.
            You must output EXACTLY one valid JSON object with these 5 fields and no other text:
            {"thought": "string", "action": "CLICK|INPUT|SCROLL", "target_node_id": "string|null", "direction": "FORWARD|BACKWARD|null", "text_data": "string|null"}
            Rules: CLICK requires target_node_id, and direction and text_data must be null.
            INPUT requires target_node_id and text_data, and direction must be null.
            SCROLL requires direction; target_node_id is optional (null scrolls the full screen); text_data must be null.
            target_node_id must be a resource ID that appears in the layout below.
            No conversational filler or markdown codeblocks outside the JSON object.
        """.trimIndent()
        return "$systemPrompt\n\nActive Screen Layout Structure:\n$maskedUiTree\n\nUser Request: $userCommand"
    }

    class RouterException(message: String, cause: Throwable? = null) : Exception(message, cause)

    companion object {
        private const val TAG = "VertexAIRouter"

        /**
         * Production cloud model on the Gemini Developer API backend —
         * user chose the free backend over paid Agent Platform/Blaze on
         * 2026-11-28, superseding the 2026-11-27 agentPlatform decision
         * (file 02). gemini-3.8-flash is the current Flash model on the
         * Developer API with no shutdown date announced; 3.5-flash is
         * silently rerouted there, so it is not used.
         */
        const val CLOUD_MODEL_NAME = "gemini-3.8-flash"

        private fun defaultCloudModel(): GenerativeModel =
            Firebase.ai(backend = GenerativeBackend.googleAI())
                .generativeModel(
                    modelName = CLOUD_MODEL_NAME,
                    generationConfig = generationConfig {
                        responseMimeType = "application/json"
                    }
                )

        private fun defaultAppCheckTokenProvider(): suspend () -> String? = {
            FirebaseAppCheck.getInstance().getAppCheckToken(false).await().token
        }
    }
}
