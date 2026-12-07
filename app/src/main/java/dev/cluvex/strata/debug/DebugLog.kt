package dev.cluvex.strata.debug

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import java.io.File
import java.util.Date
import kotlin.concurrent.thread

/** Debug builds only: captures this app's logcat, crashes and main-thread freezes. */
object DebugLog {
    private const val TAG = "StrataDebug"
    private const val LIMIT = 2_000_000L

    fun enabled(c: Context) = c.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    fun dir(c: Context) = File(c.filesDir, "debuglog").apply { mkdirs() }

    fun d(message: String) { Log.d(TAG, message) }
    fun e(message: String, error: Throwable? = null) { Log.e(TAG, message, error) }

    fun install(app: Application) {
        if (!enabled(app)) return
        val dir = dir(app)
        val header = "${Date()} Android ${Build.VERSION.SDK_INT}, ${Build.MANUFACTURER} ${Build.MODEL}"
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, error ->
            runCatching { File(dir, "crash.log").writeText("$header\nThread: ${t.name}\n${error.stackTraceToString()}") }
            previous?.uncaughtException(t, error)
        }
        capture(dir, header)
        watchMainThread()
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private fun note(a: Activity, event: String) = d("${a.javaClass.simpleName} $event")
            override fun onActivityCreated(a: Activity, s: Bundle?) = note(a, "created")
            override fun onActivityStarted(a: Activity) = note(a, "started")
            override fun onActivityResumed(a: Activity) = note(a, "resumed")
            override fun onActivityPaused(a: Activity) = note(a, "paused")
            override fun onActivityStopped(a: Activity) = note(a, "stopped")
            override fun onActivitySaveInstanceState(a: Activity, s: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = note(a, "destroyed")
        })
    }

    private fun capture(dir: File, header: String) = thread(isDaemon = true, name = "log-capture") {
        runCatching {
            val file = File(dir, "app.log")
            file.appendText("\n=== Session $header ===\n")
            var size = file.length()
            val logcat = ProcessBuilder("logcat", "-v", "threadtime", "--pid=${Process.myPid()}").redirectErrorStream(true).start()
            logcat.inputStream.bufferedReader().forEachLine { line ->
                if (size > LIMIT) {
                    file.copyTo(File(dir, "previous.log"), overwrite = true)
                    file.writeText("")
                    size = 0
                }
                file.appendText(line + "\n")
                size += line.length + 1
            }
        }.onFailure { Log.e(TAG, "Log capture stopped", it) }
    }

    // While the main thread is stuck, record what it is running (up to 5 samples per stall)
    private fun watchMainThread() = thread(isDaemon = true, name = "main-watchdog") {
        val looper = Looper.getMainLooper()
        val main = Handler(looper)
        while (true) {
            val answered = java.util.concurrent.CountDownLatch(1)
            main.post { answered.countDown() }
            var samples = 0
            while (!answered.await(120, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                if (samples < 5) {
                    samples++
                    e("STALL sample $samples:\n" + looper.thread.stackTrace.take(45).joinToString("\n"))
                }
            }
            Thread.sleep(50)
        }
    }
}
