package com.google.firebase.appcheck

import com.google.android.gms.tasks.Task

class AppCheckTokenResult(val token: String?)

class FirebaseAppCheck private constructor() {
    var tokenToReturn: String? = "valid-token"
    var failure: Exception? = null

    fun getAppCheckToken(forceRefresh: Boolean): Task<AppCheckTokenResult> {
        failure?.let { return Task.failed(it) }
        return Task.completed(AppCheckTokenResult(tokenToReturn))
    }

    companion object {
        private val instance = FirebaseAppCheck()
        fun getInstance(): FirebaseAppCheck = instance
    }
}
