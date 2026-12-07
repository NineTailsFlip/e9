package dev.e9.ui

import android.app.Activity
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Mail work off the main thread: a few threads (one slow server shouldn't hold up another
 *  mailbox), the result back on the main thread — dropped if the screen has gone meanwhile. */
object Work {
    private val executor = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    fun <T> run(activity: Activity, background: () -> T, onResult: (Result<T>) -> Unit) {
        executor.execute {
            val result = runCatching(background)
            main.post { if (!activity.isFinishing && !activity.isDestroyed) onResult(result) }
        }
    }

    /** What went wrong, in a few words for the hint bar. */
    fun describe(e: Throwable): String {
        val name = e.javaClass.simpleName
        val message = (e.message ?: name).lineSequence().first().take(80)
        return when {
            name.contains("Authentication") -> "the server refused: " + message.removePrefix("[AUTHENTICATIONFAILED] ").take(60)
            name.contains("UnknownHost") || message.contains("UnknownHost") -> "no connection, or no such server"
            name.contains("SocketTimeout") || message.contains("timed out") -> "the server didn't answer"
            else -> message
        }
    }
}
