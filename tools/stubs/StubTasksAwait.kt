package kotlinx.coroutines.tasks

import com.google.android.gms.tasks.Task

suspend fun <T> Task<T>.await(): T {
    error?.let { throw it }
    @Suppress("UNCHECKED_CAST")
    return value as T
}
