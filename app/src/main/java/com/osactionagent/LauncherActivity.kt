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
import android.widget.LinearLayout
import android.widget.TextView
import com.osactionagent.core.OSActionAgentService
import com.osactionagent.voice.VoiceInputListener

/**
 * Plain-Views launcher/status screen (no Compose) so the manual test
 * build has a launcher icon and a way to start the agent: an
 * AccessibilityService is switched on from system Settings, not from
 * inside the app — this screen exists to take the user there and to
 * report truthful live status. The Gradle build uses the Compose
 * MainActivity instead; both can coexist (manifest decides).
 */
class LauncherActivity : Activity() {

    private lateinit var statusView: TextView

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
            setPadding(0, 48, 0, 48)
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
            textSize = 14f
            setPadding(0, 48, 0, 0)
            text = "How it works: once enabled in Accessibility settings, the " +
                "agent runs in the background — it perceives the screen, masks " +
                "private data, and (with Firebase connected) routes voice " +
                "commands to actions. There is nothing else to \"start\"."
        })
        setContentView(root)

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
        }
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
    }

    companion object {
        private const val REQ_MIC = 1001
    }
}
