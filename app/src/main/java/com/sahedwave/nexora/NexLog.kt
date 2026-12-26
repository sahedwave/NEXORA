// APPLY (1 of 4): put this exact code in app/src/main/java/com/sahedwave/nexora/NexLog.kt on branch feat/chatgpt-command-listener (replace the whole file, or create it).
// Do not change or shorten it. Wait for all 4 parts, then commit them together.
package com.sahedwave.nexora

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small on-device action log. Callers must never pass typed text, tokens, URLs or page content. */
object NexLog {
    @Synchronized
    fun add(context: Context, line: String) {
        val prefs = context.getSharedPreferences("nexora", 0)
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val old = prefs.getString("action_log", "").orEmpty().lines().filter { it.isNotBlank() }
        prefs.edit().putString("action_log", (old + "$stamp  $line").takeLast(100).joinToString("\n")).apply()
    }

    fun read(context: Context): String =
        context.getSharedPreferences("nexora", 0).getString("action_log", "").orEmpty().ifBlank { "Log is empty." }

    @Synchronized
    fun clear(context: Context) {
        context.getSharedPreferences("nexora", 0).edit().remove("action_log").apply()
    }
}
