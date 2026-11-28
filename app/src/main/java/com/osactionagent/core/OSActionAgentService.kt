package com.osactionagent.core

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.osactionagent.executor.ActionRouter
import com.osactionagent.parser.UICompiler
import com.osactionagent.security.DataPurifier
import com.osactionagent.voice.VoiceAutomationPipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * C1 — Core Accessibility Engine (context file 02).
 *
 * Persistent AccessibilityService configured IN CODE in
 * [onServiceConnected]. On window state/content changes it compiles the
 * active window tree to Markdown (C2), purifies it (C4), and publishes
 * the MASKED layout as state for the voice pipeline (C5). The unmasked
 * layout never leaves this perception step.
 */
class OSActionAgentService : AccessibilityService() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.Default)
    private var perceptionJob: Job? = null

    private val uiCompiler = UICompiler()

    lateinit var actionRouter: ActionRouter
        private set

    lateinit var voicePipeline: VoiceAutomationPipeline
        private set

    private val _latestMaskedLayout = MutableStateFlow("")
    /** Latest PII-masked Markdown of the active window. Safe for routers. */
    val latestMaskedLayout: StateFlow<String> = _latestMaskedLayout.asStateFlow()

    private val _currentPackage = MutableStateFlow<String?>(null)
    val currentPackage: StateFlow<String?> = _currentPackage.asStateFlow()

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 100
        }
        actionRouter = ActionRouter(this)
        try {
            FirebaseBootstrap.ensureInitialized(applicationContext)
        } catch (e: Exception) {
            // Firebase must never take the accessibility service down with
            // it: perception keeps working and routing fails closed with a
            // visible outcome message instead of a "malfunctioning" service.
            Log.e(TAG, "[SECURITY] Firebase init failed; service continues, routing will fail closed", e)
        }
        voicePipeline = VoiceAutomationPipeline(
            context = applicationContext,
            service = this,
            scope = serviceScope
        )
        instance = this
        Log.d(TAG, "[PERCEPTION] Service connected; flags=REPORT_VIEW_IDS|RETRIEVE_INTERACTIVE_WINDOWS")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return
        _currentPackage.value = event.packageName?.toString()

        // Coalesce bursts of content changes into one perception pass.
        if (perceptionJob?.isActive == true) return
        perceptionJob = serviceScope.launch { perceive() }
    }

    private fun perceive() {
        val root = rootInActiveWindow ?: return
        val startNs = System.nanoTime()
        val rawMarkdown: String
        try {
            rawMarkdown = uiCompiler.compile(root)
        } finally {
            root.recycle()
        }
        val compileMs = (System.nanoTime() - startNs) / 1_000_000.0

        val result = DataPurifier.purify(rawMarkdown)
        _latestMaskedLayout.value = result.maskedText

        if (compileMs > DataPurifier.FRAME_BUDGET_MS) {
            Log.e(TAG, "[PERCEPTION] Tree compile took ${"%.2f".format(compileMs)}ms — over the 16ms frame budget")
        }
        if (result.overBudget) {
            Log.e(TAG, "[PERCEPTION] PII masking took ${"%.2f".format(result.durationMs)}ms — over the 16ms frame budget")
        }
        Log.d(TAG, "[PERCEPTION] package=${_currentPackage.value} nodes-masked=${result.totalMasked} " +
            "compileMs=${"%.2f".format(compileMs)}")
    }

    /** Entry point used by the pipeline and the config UI to refresh state. */
    fun refreshPerception() {
        serviceScope.launch { perceive() }
    }

    override fun onInterrupt() {
        Log.d(TAG, "[PERCEPTION] Service interrupted")
    }

    override fun onDestroy() {
        if (::voicePipeline.isInitialized) voicePipeline.destroy()
        serviceScope.cancel()
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "OSActionAgentService"

        @Volatile
        var instance: OSActionAgentService? = null
            private set
    }
}
