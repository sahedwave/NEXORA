// APPLY (2 of 4): put this exact code in app/src/main/java/com/sahedwave/nexora/MainActivity.kt on branch feat/chatgpt-command-listener (replace the whole file, or create it).
// Do not change or shorten it. Wait for all 4 parts, then commit them together.
package com.sahedwave.nexora

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private lateinit var command: EditText
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = 1; setPadding(22, 18, 22, 18) }
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = 1 }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        fun label(value: String) {
            body.addView(TextView(this).apply {
                text = value
                textSize = 14f
                setPadding(0, 10, 0, 4)
            })
        }
        fun button(value: String, action: () -> Unit) {
            body.addView(Button(this).apply {
                text = value
                setOnClickListener { action() }
            })
        }

        label("NEXORA · Local Browser Controller")
        label("Direct ChatGPT command listener")
        button("Enable Accessibility") {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        button("Start ChatGPT listener") {
            show(NexoraAccessibilityService.instance?.startChatGPTListener()
                ?: "Enable NEXORA Accessibility first.")
        }
        button("Stop ChatGPT listener") {
            NexoraAccessibilityService.instance?.stopChatGPTListener()
            getSharedPreferences("nexora", MODE_PRIVATE)
                .edit().putBoolean("chat_listener_armed", false).apply()
            show("ChatGPT listener stopped.")
        }
        button("Reset ChatGPT session") {
            getSharedPreferences("nexora", MODE_PRIVATE).edit().remove("chat_session").apply()
            show("ChatGPT session reset. Start the listener again before using a different conversation.")
        }
        button("Inspect browser") {
            val browser = NexoraAccessibilityService.instance?.lastExternalScreenText()
            show(browser?.let { it.first + "\n\n" + it.second }
                ?: "No browser screen captured. Open Chrome first.")
        }

        button("View action log") { show(NexLog.read(this)) }
        button("Clear action log") { NexLog.clear(this); show("Log cleared.") }

        label("Manual browser commands")
        command = EditText(this).apply {
            hint = "open https://example.com | click Login | type hello | scroll down | back | inspect"
            setSingleLine(false)
            minLines = 2
        }
        body.addView(command, ViewGroup.LayoutParams(-1, -2))
        button("Execute command") { runAsync { runLine(command.text.toString()) } }

        status = TextView(this).apply {
            text = "Ready. Enable NEXORA Accessibility, then start the ChatGPT listener."
            textSize = 13f
            setTextIsSelectable(true)
            setPadding(0, 18, 0, 24)
        }
        body.addView(status)
        label("Keep the phone unlocked during listening. Consequential actions are blocked.")
    }

    override fun onResume() {
        super.onResume()
        val saved = getSharedPreferences("nexora", MODE_PRIVATE)
            .getString("last_chat_status", null)
        if (saved != null && ::status.isInitialized) status.text = saved
    }

    private fun runLine(line: String) {
        val parts = line.trim().split(Regex("\\s+"), 2)
        val verb = parts.firstOrNull()?.lowercase().orEmpty()
        val value = parts.getOrNull(1).orEmpty()
        val service = NexoraAccessibilityService.instance
            ?: error("Enable NEXORA Accessibility first.")
        val result = when (verb) {
            "open" -> {
                require(value.startsWith("https://") || value.startsWith("http://")) {
                    "Provide a valid HTTP or HTTPS URL."
                }
                require(service.openUrl(value)) { "Could not open URL in Chrome." }
                "Opened $value"
            }
            "click" -> {
                val blocked = listOf("publish", "post", "send", "submit", "delete", "pay",
                    "purchase", "confirm", "place order", "transfer", "share")
                require(blocked.none { value.trim().equals(it, true) ||
                    value.trim().startsWith("$it ", true) }) {
                    "Blocked consequential action; perform it manually."
                }
                require(service.openPackage(NexoraAccessibilityService.CHROME_PACKAGE)) {
                    "Could not open Chrome."
                }
                Thread.sleep(450)
                require(service.clickText(value)) { "Visible label not found or clickable: $value" }
                "Clicked: $value"
            }
            "type" -> {
                require(value.isNotBlank()) { "Provide text to type." }
                require(service.openPackage(NexoraAccessibilityService.CHROME_PACKAGE)) {
                    "Could not open Chrome."
                }
                Thread.sleep(450)
                require(service.typeText(value)) { "No editable browser field was available." }
                "Typed text into the focused browser field."
            }
            "scroll" -> {
                require(value.equals("up", true) || value.equals("down", true)) {
                    "Use scroll up or scroll down."
                }
                require(service.openPackage(NexoraAccessibilityService.CHROME_PACKAGE)) {
                    "Could not open Chrome."
                }
                Thread.sleep(300)
                require(service.scroll(value.equals("down", true))) { "Chrome could not scroll." }
                "Scrolled $value."
            }
            "back" -> {
                require(service.goBack()) { "Android back action failed." }
                "Navigated back."
            }
            "inspect" -> {
                val browser = service.lastExternalScreenText()
                    ?: error("No browser screen captured. Open Chrome first.")
                browser.first + "\n\n" + browser.second
            }
            else -> error("Commands: open URL, click LABEL, type TEXT, scroll up/down, back, inspect")
        }
        show(result)
    }

    private fun runAsync(block: () -> Unit) {
        worker.execute {
            try { block() }
            catch (e: Exception) { show("Error: ${e.message ?: e.javaClass.simpleName}") }
        }
    }

    private fun show(value: String) {
        runOnUiThread { if (::status.isInitialized) status.text = value }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
