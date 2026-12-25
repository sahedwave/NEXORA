package com.sahedwave.nexora

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var baseUrl: EditText
    private lateinit var model: EditText
    private lateinit var task: EditText
    private lateinit var output: TextView
    private var pendingActions = JSONArray()

    private val systemPrompt = """
You are NEXORA, a cautious Android browser assistant. Use the supplied visible screen text and user task.
Return ONLY one JSON object: {"actions":[...],"note":"short explanation"}.
Allowed actions:
{"type":"open_url","url":"https://..."}
{"type":"click_text","text":"exact visible label"}
{"type":"type_text","text":"text to enter in the currently focused field"}
{"type":"scroll","direction":"down"} or {"type":"scroll","direction":"up"}
{"type":"back"}
Rules: create at most 5 actions; never request passwords, OTPs, payment data, or secrets; do not perform purchases, payments, account/security changes, posting, deleting, or sending messages. If task is sensitive or unclear, return an empty actions array and explain. Do not invent screen elements. Use only the current screen text as evidence.
""".trimIndent()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 24, 28, 24)
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        fun label(text: String) {
            content.addView(TextView(this).apply { this.text = text; textSize = 15f; setPadding(0, 12, 0, 4) })
        }
        fun field(hint: String, value: String): EditText {
            return EditText(this).apply {
                this.hint = hint
                setSingleLine(true)
                setText(value)
                content.addView(this, ViewGroup.LayoutParams(-1, -2))
            }
        }
        label("NEXORA · Local AI browser operator")
        label("Ollama server URL")
        baseUrl = field("http://127.0.0.1:11434", "http://127.0.0.1:11434")
        label("Model")
        model = field("qwen3:0.6b", "qwen3:0.6b")
        content.addView(button("Enable Accessibility control") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        content.addView(button("Check connection") { runBackground {
            val reply = OllamaClient.generate(baseUrl.text.toString(), model.text.toString(),
                "Reply with the single word CONNECTED.", "Test")
            show("Ollama response: $reply")
        } })
        content.addView(button("Inspect current screen") {
            val service = NexoraAccessibilityService.instance
            show(if (service == null) "Accessibility service is OFF. Enable it above, then reopen NEXORA." else service.screenText())
        })
        label("What should NEXORA do in Chrome?")
        task = EditText(this).apply {
            hint = "Example: Open example.com and find the About page"
            minLines = 2
            gravity = android.view.Gravity.TOP
            content.addView(this, ViewGroup.LayoutParams(-1, -2))
        }
        content.addView(button("Generate action plan") {
            val service = NexoraAccessibilityService.instance
            if (service == null) { show("Enable NEXORA Accessibility first."); return@button }
            val request = task.text.toString().trim()
            if (request.isEmpty()) { show("Enter a task first."); return@button }
            runBackground {
                val screen = service.screenText()
                val answer = OllamaClient.generate(baseUrl.text.toString(), model.text.toString(),
                    systemPrompt, "USER TASK:\n$request\n\nCURRENT SCREEN:\n$screen")
                val firstBrace = answer.indexOf("{")\n                val lastBrace = answer.lastIndexOf("}")\n                val jsonText = if (firstBrace >= 0 && lastBrace > firstBrace) answer.substring(firstBrace, lastBrace + 1) else ""
                val parsed = JSONObject(jsonText)
                pendingActions = parsed.optJSONArray("actions") ?: JSONArray()
                show("PLAN (review before execution)\n${parsed.optString("note")}\n\n${pendingActions.toString(2)}")
            }
        })
        content.addView(button("Approve and execute plan") { executePlan() })
        output = TextView(this).apply {
            textSize = 14f
            setTextIsSelectable(true)
            setPadding(0, 18, 0, 30)
            text = "Ready. Start Ollama in Termux, enable Accessibility, then connect."
        }
        content.addView(output, ViewGroup.LayoutParams(-1, -2))
        root.addView(TextView(this).apply { text = "NEXORA prototype · Review every action. No payments or sensitive actions." })
    }

    private fun button(title: String, action: () -> Unit) = Button(this).apply {
        text = title
        setOnClickListener { action() }
    }

    private fun runBackground(work: () -> Unit) {
        show("Working…")
        executor.execute {
            try { work() } catch (e: Exception) { show("Error: ${e.message ?: e.javaClass.simpleName}") }
        }
    }

    private fun show(text: String) = runOnUiThread { output.text = text }

    private fun executePlan() {
        val service = NexoraAccessibilityService.instance
        if (service == null) { show("Accessibility service is OFF."); return }
        if (pendingActions.length() == 0) { show("No actions to execute. Generate a plan first."); return }
        // A second explicit tap is required after reviewing the generated JSON plan.
        executor.execute {
            for (i in 0 until pendingActions.length()) {
                val action = pendingActions.getJSONObject(i)
                val ok = when (action.optString("type")) {
                    "open_url" -> service.openUrl(action.optString("url"))
                    "click_text" -> service.clickText(action.optString("text"))
                    "type_text" -> service.typeText(action.optString("text"))
                    "scroll" -> service.scroll(action.optString("direction") != "up")
                    "back" -> service.goBack()
                    else -> false
                }
                if (!ok) {
                    show("Stopped at action ${i + 1}: action failed or element was not found. Inspect the screen and generate a new plan.")
                    return@execute
                }
                Thread.sleep(900)
            }
            show("Plan finished. Inspect the screen to verify the result.")
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
