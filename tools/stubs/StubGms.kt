package com.google.android.gms.tasks

class Task<T> private constructor(val value: T?, val error: Exception?) {
    companion object {
        fun <T> completed(v: T): Task<T> = Task(v, null)
        fun <T> failed(e: Exception): Task<T> = Task(null, e)
    }
}
