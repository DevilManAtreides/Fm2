package dev.cluvex.strata.debug

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/** Plain views and its own process, so it still opens when the app crashes at startup. */
class LogActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val view = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextIsSelectable(true)
        }
        fun read(): String {
            val dir = DebugLog.dir(this)
            return listOf("crash.log", "previous.log", "app.log").map { File(dir, it) }.filter { it.exists() }
                .joinToString("\n\n") { "##### ${it.name}\n" + it.readText().takeLast(40_000) }
                .ifEmpty { "No logs yet" }
        }
        fun button(label: String, action: () -> Unit) = Button(this).apply { text = label; setOnClickListener { action() } }
        val bar = LinearLayout(this).apply {
            addView(button("Refresh") { view.text = read() })
            addView(button("Share stalls") {
                val log = File(DebugLog.dir(this@LogActivity), "app.log")
                val stalls = if (log.exists()) log.readLines().filter { "StrataDebug" in it && !it.contains(" D StrataDebug") }.joinToString("\n").takeLast(60_000) else ""
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, stalls.ifEmpty { "No stalls recorded" })
                startActivity(Intent.createChooser(send, "Share stalls"))
            })
            addView(button("Share") {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, read())
                startActivity(Intent.createChooser(send, "Share log"))
            })
            addView(button("Clear") {
                DebugLog.dir(this@LogActivity).listFiles()?.forEach { it.delete() }
                view.text = read()
            })
        }
        view.text = read()
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(bar)
            addView(ScrollView(this@LogActivity).apply { addView(view) })
        })
    }
}
