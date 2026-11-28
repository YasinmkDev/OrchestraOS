package com.osactionagent.core

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.osactionagent.FirebaseConfig

/**
 * Manual Firebase initialization for the raw-tools build (no Gradle
 * google-services plugin, so no generated resources / FirebaseInitProvider).
 * Values come from [FirebaseConfig], which the build script generates from
 * app/google-services.json (the file itself stays out of git).
 *
 * Also installs the App Check DEBUG provider factory: this build is
 * debug-signed for device testing. Release builds must install the Play
 * Integrity factory instead (Gradle build, firebase-appcheck-playintegrity).
 */
object FirebaseBootstrap {

    private const val TAG = "FirebaseBootstrap"

    @Volatile
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appContext = context.applicationContext
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                val options = FirebaseOptions.Builder()
                    .setApplicationId(FirebaseConfig.APP_ID)
                    .setApiKey(FirebaseConfig.API_KEY)
                    .setProjectId(FirebaseConfig.PROJECT_ID)
                    .setGcmSenderId(FirebaseConfig.SENDER_ID)
                    .setStorageBucket(FirebaseConfig.STORAGE_BUCKET)
                    .build()
                FirebaseApp.initializeApp(appContext, options)
                Log.d(TAG, "[SECURITY] FirebaseApp initialized for project ${FirebaseConfig.PROJECT_ID}")
            }
            try {
                FirebaseAppCheck.getInstance()
                    .installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
                Log.d(TAG, "[SECURITY] App Check debug provider installed (debug build)")
            } catch (e: Exception) {
                Log.e(TAG, "[SECURITY] App Check provider install failed; router will fail closed", e)
            }
            initialized = true
        }
    }
}
