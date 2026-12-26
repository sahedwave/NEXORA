package com.sahedwave.nexora

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject
import java.util.LinkedHashSet
import java.util.concurrent.Executors

/** Accessibility bridge from fresh ChatGPT assistant output to the Android browser executor. */
class ChatGPTCommandListener(private val service: NexoraAccessibilityService) {
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val seenIds = LinkedHashSet<String>()
    @Volatile private var armed = false
    private var baselineReady = false

    init {
        service.getSharedPreferences("nexora", 0).getString("seen_chat_commands", "").orEmpty()
            .split("|").filter { it.isNotBlank() }.forEach { remember(it) }
    }

    fun arm(): String {
        armed = true
        baselineReady = false
        setStatus("Listener armed. Switch to ChatGPT; its current screen will become the baseline.")
        return "ChatGPT listener armed. Switch to ChatGPT, then send your task. Existing visible commands will not be replayed."
    }

    fun stop() {
        armed = false
        handler.removeCallbacks(scanRunnable)
        setStatus("ChatGPT listener stopped.")
    }

    fun shutdown() {
        stop()
        worker.shutdownNow()
    }

    fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!armed || event.source?.isEditable == true) return
        handler.removeCallbacks(scanRunnable)
        handler.postDelayed(scanRunnable, 700)
    }

    private val scanRunnable = Runnable {
        if (!armed) return@Runnable
        val root = service.rootInActiveWindow ?: return@Runnable
        if (root.packageName?.toString() != NexoraAccessibilityService.CHATGPT_PACKAGE) return@Runnable
        val commands = extractCommands(collectText(root))
        if (!baselineReady) {
            commands.forEach { remember(it.optString("id")) }
            baselineReady = true
            persistSeen()
            setStatus("ChatGPT listener active. Waiting for a new NEXORA_RESULT command.")
            return@Runnable
        }
        val next = commands.firstOrNull { it.optString("id").let { id -> id.isNotBlank() && !seenIds.contains(id) } }
            ?: return@Runnable
        remember(next.optString("id"))
        persistSeen()
        worker.execute { execute(next) }
    }

    private fun execute(command: JSONObject) {
        val id = command.optString("id")
        val session = command.optString("session")
        val action = command.optString("action")
        val value = command.optString("value")
        try {
            require(id.isNotBlank() && session.isNotBlank()) { "Command must include id and session." }
            val prefs = service.getSharedPreferences("nexora", 0)
            val activeSession = prefs.getString("chat_session", null)
            if (activeSession == null) prefs.edit().putString("chat_session", session).apply()
            else require(activeSession == session) {
                "Session mismatch. Reset the ChatGPT session in NEXORA before using a different conversation."
            }

            val result = when (action) {
                "open_url" -> {
                    val uri = Uri.parse(value.trim())
                    require(uri.scheme == "https" && !uri.host.isNullOrBlank() &&
                        (uri.path.isNullOrEmpty() || uri.path == "/") &&
                        uri.query.isNullOrEmpty() && uri.fragment.isNullOrEmpty()) {
                        "open_url accepts an HTTPS origin homepage only."
                    }
                    require(service.openUrl(value)) { "Could not open URL in Chrome." }
                    "Opened https://${uri.host}/ in Chrome."
                }
                "click_text" -> {
                    val label = value.trim()
                    require(label.isNotBlank()) { "Click label is empty." }
                    val blocked = listOf("purchase", "order", "place order", "checkout", "buy", "subscribe", "transfer", "pay", "post", "send", "submit", "delete", "share", "confirm")
                    require(blocked.none { label.equals(it, true) || label.startsWith("$it ", true) }) {
                        "Blocked consequential control. Please perform it manually."
                    }
                    require(service.openPackage(NexoraAccessibilityService.CHROME_PACKAGE)) { "Could not open Chrome." }
                    Thread.sleep(450)
                    require(service.clickText(label)) { "Visible label not found or not clickable: $label" }
                    "Clicked visible label: $label"
                }
                "type_text" -> {
                    require(value.isNotBlank()) { "Text to type is empty." }
                    require(service.openPackage(NexoraAccessibilityService.CHROME_PACKAGE)) { "Could not open Chrome." }
                    Thread.sleep(450)
                    require(service.typeText(value)) { "No editable browser field was available." }
                    "Typed text into the focused browser field."
                }
                "press_enter" -> {
                    require(service.openPackage(NexoraAccessibilityService.CHROME_PACKAGE)) { "Could not open Chrome." }
                    Thread.sleep(350)
                    require(service.pressEnter()) { "No focused editable field accepted Enter." }
                    "Pressed Enter in the focused editable field."
                }
                "scroll" -> {
                    require(value.equals("up", true) || value.equals("down", true)) { "scroll value must be up or down." }
                    require(service.openPackage(NexoraAccessibilityService.CHROME_PACKAGE)) { "Could not open Chrome." }
                    Thread.sleep(350)
                    require(service.scroll(value.equals("down", true))) { "Chrome could not scroll." }
                    "Scrolled ${value.lowercase()}."
                }
                "back" -> {
                    require(service.openPackage(NexoraAccessibilityService.CHROME_PACKAGE)) { "Could not open Chrome." }
                    Thread.sleep(250)
                    require(service.goBack()) { "Android back action failed." }
                    "Navigated back in Chrome."
                }
                "inspect" -> {
                    val browser = service.lastExternalScreenText()
                        ?: error("No Chrome screen captured. Open Chrome and retry inspect.")
                    "Browser: ${browser.first}\n\n${browser.second}"
                }
                else -> error("Unsupported action: $action")
            }
            sendFeedback(id, session, true, result)
        } catch (e: Exception) {
            sendFeedback(id, session, false, e.message ?: "Command failed.")
        }
    }

    private fun sendFeedback(id: String, session: String, ok: Boolean, message: String) {
        val feedback = "NEXORA_FEEDBACK: " + JSONObject().put("id", id).put("session", session)
            .put("ok", ok).put("message", message).toString()
        setStatus(feedback)
        handler.post {
            service.openPackage(NexoraAccessibilityService.CHATGPT_PACKAGE)
            handler.postDelayed({
                worker.execute {
                    if (!service.sendChatGPTMessage(feedback)) {
                        setStatus("$feedback\nAutomatic feedback entry failed: ${service.lastSendDiagnostic}")
                    }
                }
            }, 1000)
        }
    }

    private fun extractCommands(text: String): List<JSONObject> {
        val found = mutableListOf<JSONObject>()
        val allowed = setOf("open_url", "click_text", "type_text", "press_enter", "scroll", "back", "inspect")
        var cursor = 0
        while (true) {
            val marker = text.indexOf("NEXORA_RESULT:", cursor)
            if (marker < 0) break
            val start = text.indexOf('{', marker + "NEXORA_RESULT:".length)
            if (start < 0) break
            var depth = 0
            var quoted = false
            var escaped = false
            var end = -1
            for (i in start until text.length) {
                val ch = text[i]
                if (quoted) {
                    if (escaped) escaped = false
                    else if (ch == '\\\\') escaped = true
                    else if (ch == '"') quoted = false
                } else when (ch) {
                    '"' -> quoted = true
                    '{' -> depth++
                    '}' -> if (--depth == 0) { end = i + 1; break }
                }
            }
            if (end < 0) break
            try {
                val item = JSONObject(text.substring(start, end))
                if (item.optString("id").isNotBlank() && item.optString("session").isNotBlank() &&
                    item.optString("action") in allowed) found.add(item)
                cursor = end
            } catch (_: Exception) { cursor = start + 1 }
        }
        return found
    }

    private fun collectText(root: AccessibilityNodeInfo): String {
        val out = StringBuilder()
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 22 || out.length > 24000) return
            listOf(node.text?.toString(), node.contentDescription?.toString())
                .filterNot { it.isNullOrBlank() }.distinct().forEach { out.append(it).append('\n') }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        return out.toString()
    }

    private fun remember(id: String) {
        if (id.isBlank()) return
        seenIds.add(id)
        while (seenIds.size > 100) seenIds.remove(seenIds.first())
    }

    private fun persistSeen() {
        service.getSharedPreferences("nexora", 0).edit().putString("seen_chat_commands", seenIds.joinToString("|")).apply()
    }

    private fun setStatus(status: String) {
        service.getSharedPreferences("nexora", 0).edit().putString("last_chat_status", status).apply()
    }
}
