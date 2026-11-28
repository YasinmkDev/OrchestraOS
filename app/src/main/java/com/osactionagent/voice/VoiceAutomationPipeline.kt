package com.osactionagent.voice

import android.content.Context
import android.util.Log
import com.osactionagent.core.OSActionAgentService
import com.osactionagent.router.VertexAIRouter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * C5 — Voice Automation Pipeline coordinator (context file 02).
 *
 * Flow: floating mic / UI trigger -> [VoiceInputListener] final transcript
 * (root user intent) -> service's latest MASKED layout -> [VertexAIRouter]
 * (Tier 2 cloud, App Check fail-closed) -> validated ModelAction ->
 * Action Bridge (`toActionSchema()`) -> C3 ActionRouter polling executor.
 *
 * Known gap, stated honestly (tracker, 2026-11-27): Tier 1 hybrid
 * on-device (Gemini Nano) routing is not wired in this build; intents
 * route through Tier 2. The pipeline structure does not change when
 * Tier 1 is added — the router call is the single decision point.
 */
class VoiceAutomationPipeline(
    context: Context,
    private val service: OSActionAgentService,
    private val scope: CoroutineScope,
    private val cloudRouter: VertexAIRouter = VertexAIRouter()
) {
    val voiceInput = VoiceInputListener(context)

    private var collectJob: Job? = null

    val isListening: StateFlow<Boolean> = voiceInput.isListening
    val partialResults: SharedFlow<String> = voiceInput.partialResults
    val voiceErrors: SharedFlow<String> = voiceInput.errors

    init {
        collectJob = scope.launch {
            voiceInput.finalTranscripts.collect { transcript ->
                handleIntent(transcript)
            }
        }
    }

    fun startListening(): Boolean = voiceInput.startListening()

    fun stopListening() = voiceInput.stopListening()

    /**
     * Routes one final transcript end-to-end. Also callable directly with
     * a typed command from the config UI (same path, same validation).
     * Returns true only if an action was executed successfully.
     */
    suspend fun handleIntent(userCommand: String): Boolean {
        val maskedLayout = service.latestMaskedLayout.value
        if (maskedLayout.isBlank()) {
            service.refreshPerception()
            Log.e(TAG, "[REASONING] No layout captured yet; intent cannot be routed")
            return false
        }
        val modelAction = try {
            cloudRouter.processAutomatedIntent(maskedLayout, userCommand)
        } catch (e: SecurityException) {
            Log.e(TAG, "[REASONING] Aborted by App Check fail-closed gate", e)
            return false
        } catch (e: VertexAIRouter.RouterException) {
            Log.e(TAG, "[REASONING] Router rejected the intent: ${e.message}")
            return false
        }
        val schema = try {
            modelAction.toActionSchema()
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "[ACTION] ModelAction failed bridge validation: ${e.message}")
            return false
        }
        Log.d(TAG, "[ACTION] Dispatching ${schema.executionType} target=${schema.targetId}")
        return service.actionRouter.execute(schema)
    }

    fun destroy() {
        collectJob?.cancel()
        voiceInput.destroy()
    }

    companion object {
        private const val TAG = "VoiceAutomationPipeline"
    }
}
