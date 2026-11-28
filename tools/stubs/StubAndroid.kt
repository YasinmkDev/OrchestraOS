package android.util

object Log {
    fun d(tag: String, msg: String): Int = 0
    fun e(tag: String, msg: String): Int = 0
    fun e(tag: String, msg: String, tr: Throwable?): Int = 0
}
