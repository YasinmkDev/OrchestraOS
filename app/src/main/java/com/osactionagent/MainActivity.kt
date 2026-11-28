package com.osactionagent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.osactionagent.core.OSActionAgentService
import kotlinx.coroutines.launch

/**
 * Unit 6 — Jetpack Compose configuration surface (context file 05).
 *
 * Shows truthful live status only: whether the accessibility service is
 * running, the current foreground package, whether on-device speech is
 * available, and the last routing result. It never claims the cloud model
 * is reachable or Tier 1 is active — those are only known per-request.
 */
class MainActivity : ComponentActivity() {

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* status re-read on resume */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ConfigScreen(
                        onOpenAccessibilitySettings = {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfigScreen(onOpenAccessibilitySettings: () -> Unit) {
    val service = OSActionAgentService.instance
    val scope = rememberCoroutineScope()
    var command by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Idle") }
    var listening by remember { mutableStateOf(false) }

    val currentPackage by (service?.currentPackage?.collectAsState()
        ?: remember { mutableStateOf<String?>(null) })

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Top
    ) {
        Text("OrchestraOS", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))

        Text(
            if (service != null) "Accessibility service: RUNNING"
            else "Accessibility service: NOT RUNNING — enable OrchestraOS in Settings"
        )
        Text("Foreground app: ${currentPackage ?: "unknown"}")
        Text(
            "On-device speech: " +
                if (service != null && service.voicePipeline.voiceInput.onDeviceAvailable) "available"
                else if (service != null) "not available on this device (default recognizer may use network)"
                else "unknown (service not running)"
        )
        Text("Cloud routing: Tier 2 — gemini-3.5-flash (Firebase AI Logic, App Check fail-closed)")

        Spacer(Modifier.height(16.dp))
        Button(onClick = onOpenAccessibilitySettings) {
            Text("Open Accessibility Settings")
        }

        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = command,
            onValueChange = { command = it },
            label = { Text("Type a command, e.g. tap the login button") }
        )
        Spacer(Modifier.height(8.dp))
        Button(
            enabled = service != null && command.isNotBlank(),
            onClick = {
                val svc = service ?: return@Button
                scope.launch {
                    status = "Routing…"
                    val ok = svc.voicePipeline.handleIntent(command)
                    status = if (ok) "Executed" else "Not executed (see logs: router or executor rejected it)"
                }
            }
        ) { Text("Run command") }

        Spacer(Modifier.height(8.dp))
        Button(
            enabled = service != null,
            onClick = {
                val svc = service ?: return@Button
                if (listening) {
                    svc.voicePipeline.stopListening()
                    listening = false
                } else {
                    listening = svc.voicePipeline.startListening()
                }
            }
        ) { Text(if (listening) "Stop listening" else "Speak a command") }

        Spacer(Modifier.height(16.dp))
        Text("Status: $status")
    }
}
