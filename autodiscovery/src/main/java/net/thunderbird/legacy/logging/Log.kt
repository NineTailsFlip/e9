// E9: a stand-in for Thunderbird's legacy logger, which the autodiscovery code below calls as
// Log.d(tag, [throwable,] format, args...). It writes to Android's log at debug level.
package net.thunderbird.legacy.logging

object Log {
    fun d(tag: String, message: String, vararg args: Any?) {
        android.util.Log.d(tag, format(message, args))
    }

    fun d(tag: String, t: Throwable?, message: String, vararg args: Any?) {
        android.util.Log.d(tag, format(message, args), t)
    }

    private fun format(message: String, args: Array<out Any?>): String =
        if (args.isEmpty()) message else runCatching { String.format(message, *args) }.getOrDefault(message)
}
