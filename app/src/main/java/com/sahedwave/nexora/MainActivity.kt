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

    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private var lastSaved: String? = null
    private val refresh = object : Runnable {
        override fun run() {
            val saved = getSharedPreferences("nexora", MODE_PRIVATE).getString("last_chat_status", null)
            if (saved != null && saved != lastSaved) { lastSaved = saved; status.text = saved }
            ui.postDelayed(this, 1000)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(fill: String, line: String? = null) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(android.graphics.Color.parseColor(fill))
            cornerRadius = dp(14).toFloat()
            if (line != null) setStroke(dp(1), android.graphics.Color.parseColor(line))
        }

    private fun text(value: String, size: Float, color: String, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(android.graphics.Color.parseColor(color))
            if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

    private fun button(parent: LinearLayout, value: String, fill: String = "#FFFFFF",
                       color: String = "#1F2937", line: String? = "#D1D5DB", action: () -> Unit) {
        val b = Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 15f
            stateListAnimator = null
            setTextColor(android.graphics.Color.parseColor(color))
            background = rounded(fill, line)
            setOnClickListener { action() }
        }
        parent.addView(b, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(8) })
    }

    private fun card(parent: LinearLayout, title: String): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded("#FFFFFF", "#E5E7EB")
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        c.addView(text(title, 13f, "#6B7280", true))
        parent.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        return c
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.parseColor("#F3F4F6")
        window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val scroll = ScrollView(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(android.graphics.Color.parseColor("#F3F4F6"))
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        scroll.addView(body)
        setContentView(scroll)

        body.addView(text("NEXORA", 28f, "#111827", true))
        body.addView(text("ChatGPT browser controller", 14f, "#6B7280"))

        status = text("Ready. Enable accessibility, then start the listener.", 14f, "#1F2937").apply {
            setTextIsSelectable(true)
            maxLines = 12
            movementMethod = android.text.method.ScrollingMovementMethod()
        }
        card(body, "STATUS").addView(status)

        val main = card(body, "LISTENER")
        button(main, "Start listener", "#4F46E5", "#FFFFFF", null) {
            show(NexoraAccessibilityService.instance?.startChatGPTListener()
                ?: "Enable NEXORA Accessibility first.")
        }
        button(main, "Stop listener", "#FEF2F2", "#B91C1C", "#FCA5A5") {
            NexoraAccessibilityService.instance?.stopChatGPTListener()
            getSharedPreferences("nexora", MODE_PRIVATE)
                .edit().putBoolean("chat_listener_armed", false).apply()
            show("ChatGPT listener stopped.")
        }

        val setup = card(body, "SETUP AND TOOLS")
        button(setup, "Enable accessibility") {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        button(setup, "Reset ChatGPT session") {
            getSharedPreferences("nexora", MODE_PRIVATE).edit().remove("chat_session").apply()
            show("ChatGPT session reset. Start the listener again.")
        }
        button(setup, "Inspect browser") {
            val browser = NexoraAccessibilityService.instance?.lastExternalScreenText()
            show(browser?.let { it.first + "\n\n" + it.second }
                ?: "No browser screen captured. Open Chrome first.")
        }

        val manual = card(body, "MANUAL COMMAND")
        command = EditText(this).apply {
            hint = "open https://example.com"
            textSize = 15f
        }
        manual.addView(command, LinearLayout.LayoutParams(-1, -2))
        button(manual, "Run command") { runAsync { runLine(command.text.toString()) } }

        val log = card(body, "ACTION LOG")
        button(log, "View log") { show(NexLog.read(this)) }
        button(log, "Clear log") { NexLog.clear(this); show("Log cleared.") }

        body.addView(text("Keep the phone unlocked while listening.", 12f, "#6B7280").apply {
            setPadding(0, dp(14), 0, 0)
        })
    }

    override fun onResume() {
        super.onResume()
        lastSaved = null
        ui.post(refresh)
    }

    override fun onPause() {
        ui.removeCallbacks(refresh)
        super.onPause()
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
