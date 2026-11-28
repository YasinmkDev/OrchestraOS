package com.osactionagent

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.osactionagent.core.OSActionAgentService
import com.osactionagent.voice.VoiceInputListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Plain-Views launcher/status screen (no Compose) so the manual test
 * build has a launcher icon and a way to use the agent.
 *
 * How the agent is used: an AccessibilityService is switched on from
 * system Settings, not from inside the app. Once it runs, the user
 * gives a command here — typed, or spoken via the mic button — and the
 * pipeline routes it against whatever app is on screen: open the target
 * app first, then command e.g. "tap the search box" or "type hello".
 * Live feedback (listening state, what was heard, the outcome) is shown
 * on this screen. The Gradle build uses the Compose MainActivity
 * instead; both can coexist (manifest decides).
 */
class LauncherActivity : Activity() {

    private lateinit var statusView: TextView
    private lateinit var feedbackView: TextView
    private lateinit var commandInput: EditText

    private var uiScope: CoroutineScope? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
            setPadding(64, 96, 64, 64)
        }
        root.addView(TextView(this).apply {
            text = "OrchestraOS"
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
        })
        statusView = TextView(this).apply {
            textSize = 17f
            setPadding(0, 48, 0, 24)
        }
        root.addView(statusView)
        root.addView(Button(this).apply {
            text = "1. Open Accessibility Settings"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        })
        root.addView(Button(this).apply {
            text = "2. App settings (allow restricted settings if asked)"
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        })
        root.addView(Button(this).apply {
            text = "3. Grant microphone permission"
            setOnClickListener {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            }
        })

        root.addView(TextView(this).apply {
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 56, 0, 16)
            text = "Give a command"
        })
        commandInput = EditText(this).apply {
            hint = "e.g. tap the search box"
            textSize = 17f
        }
        root.addView(commandInput)
        root.addView(Button(this).apply {
            text = "Run command"
            setOnClickListener { runTypedCommand() }
        })
        root.addView(Button(this).apply {
            text = "🎤 Speak command"
            setOnClickListener { speakCommand() }
        })
        feedbackView = TextView(this).apply {
            textSize = 15f
            setPadding(0, 32, 0, 0)
            text = "Feedback will appear here."
        }
        root.addView(feedbackView)

        root.addView(TextView(this).apply {
            textSize = 14f
            setPadding(0, 48, 0, 0)
            text = "How it works: enable the service above, open the app you " +
                "want to control, come back here and type or speak what to do. " +
                "The agent reads that app's screen (private data masked), asks " +
                "the model for one action, and performs it."
        })
        setContentView(ScrollView(this).apply { addView(root) })

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
        }
    }

    private fun runTypedCommand() {
        val svc = OSActionAgentService.instance
        if (svc == null) {
            feedbackView.text = "The accessibility service is not running yet — use button 1 first."
            return
        }
        val command = commandInput.text.toString().trim()
        if (command.isEmpty()) {
            feedbackView.text = "Type a command first."
            return
        }
        feedbackView.text = "Working on: $command"
        uiScope?.launch {
            svc.voicePipeline.handleIntent(command)
        } ?: run {
            // Collectors not started (onResume not called yet) — run directly.
            CoroutineScope(Dispatchers.Main).launch { svc.voicePipeline.handleIntent(command) }
        }
    }

    private fun speakCommand() {
        val svc = OSActionAgentService.instance
        if (svc == null) {
            feedbackView.text = "The accessibility service is not running yet — use button 1 first."
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            feedbackView.text = "Grant the microphone permission, then tap Speak again."
            return
        }
        val started = svc.voicePipeline.startListening()
        feedbackView.text = if (started) "Listening… speak now." else "Could not start listening."
    }

    override fun onResume() {
        super.onResume()
        val serviceRunning = OSActionAgentService.instance != null
        val micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val onDeviceSpeech = VoiceInputListener.isOnDeviceRecognitionAvailable(this)
        statusView.text = buildString {
            append("Accessibility service: ")
            append(if (serviceRunning) "RUNNING\n" else "NOT ENABLED\n")
            append("Microphone permission: ")
            append(if (micGranted) "granted\n" else "not granted\n")
            append("On-device speech: ")
            append(if (onDeviceSpeech) "available" else "not available on this device")
        }
        startFeedbackCollectors()
    }

    override fun onPause() {
        uiScope?.cancel()
        uiScope = null
        super.onPause()
    }

    private fun startFeedbackCollectors() {
        val svc = OSActionAgentService.instance ?: return
        if (uiScope != null) return
        val scope = CoroutineScope(Dispatchers.Main + Job())
        uiScope = scope
        val pipeline = svc.voicePipeline
        scope.launch {
            pipeline.isListening.collect { listening ->
                if (listening) feedbackView.text = "Listening… speak now."
            }
        }
        scope.launch {
            pipeline.partialResults.collect { partial ->
                feedbackView.text = "Hearing: $partial"
            }
        }
        scope.launch {
            pipeline.voiceInput.finalTranscripts.collect { heard ->
                feedbackView.text = "Heard: \"$heard\" — working…"
            }
        }
        scope.launch {
            pipeline.voiceErrors.collect { error ->
                feedbackView.text = "Voice error: $error"
            }
        }
        scope.launch {
            pipeline.lastOutcome.collect { outcome ->
                feedbackView.text = outcome
            }
        }
    }

    companion object {
        private const val REQ_MIC = 1001
    }
}
