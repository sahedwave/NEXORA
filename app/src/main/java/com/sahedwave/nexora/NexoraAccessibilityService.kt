// APPLY (4 of 4): put this exact code in app/src/main/java/com/sahedwave/nexora/NexoraAccessibilityService.kt on branch feat/chatgpt-command-listener (replace the whole file, or create it).
// Do not change or shorten it. Wait for all 4 parts, then commit them together.
package com.sahedwave.nexora

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Build
import android.os.Looper
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class NexoraAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var lastExternalPackage: String? = null
    @Volatile private var lastExternalText: String = ""
    @Volatile var lastSendDiagnostic: String = "Not sent yet."
        private set

    private val chatGPTCommandListener by lazy { ChatGPTCommandListener(this) }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (pkg == CHATGPT_PACKAGE) {
            chatGPTCommandListener.onAccessibilityEvent(event)
            return
        }
        if (pkg != CHROME_PACKAGE && pkg != SAMSUNG_BROWSER_PACKAGE) return
        handler.removeCallbacks(captureExternalScreen)
        handler.postDelayed(captureExternalScreen, 300)
    }

    private val captureExternalScreen = Runnable {
        val root = rootInActiveWindow ?: return@Runnable
        val pkg = root.packageName?.toString() ?: return@Runnable
        if (pkg != CHROME_PACKAGE && pkg != SAMSUNG_BROWSER_PACKAGE) return@Runnable
        lastExternalPackage = pkg
        lastExternalText = collectText(root)
    }

    override fun onInterrupt() {}

    override fun onServiceConnected() {
        instance = this
        chatGPTCommandListener.restoreIfArmed()
    }

    // ---- Floating STOP button ----
    private var stopButton: Button? = null

    fun showStopButton() {
        handler.post {
            if (stopButton != null) return@post
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START; x = 0; y = 300 }
            val button = Button(this).apply { text = "STOP" }
            var downX = 0f
            var downY = 0f
            var startX = 0
            var startY = 0
            var dragged = false
            button.setOnTouchListener { view, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; dragged = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (e.rawX - downX).toInt()
                        val dy = (e.rawY - downY).toInt()
                        if (Math.abs(dx) > 20 || Math.abs(dy) > 20) dragged = true
                        if (dragged) { params.x = startX + dx; params.y = startY + dy; wm.updateViewLayout(view, params) }
                    }
                    MotionEvent.ACTION_UP -> if (!dragged) view.performClick()
                }
                true
            }
            button.setOnClickListener { stopChatGPTListener() }
            try { wm.addView(button, params); stopButton = button }
            catch (_: Exception) { NexLog.add(this, "Stop button could not be shown") }
        }
    }

    fun hideStopButton() {
        handler.post {
            stopButton?.let { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) }
            stopButton = null
        }
    }

    fun startChatGPTListener(): String = chatGPTCommandListener.arm()

    fun stopChatGPTListener() = chatGPTCommandListener.stop()

    fun pressEnter(): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val root = rootInActiveWindow ?: return false
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!field.isEditable || field.isPassword) return false
        return field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    override fun onDestroy() {
        chatGPTCommandListener.shutdown()
        stopButton?.let { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) }
        stopButton = null
        if (instance === this) instance = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    fun lastExternalScreenText(): Pair<String, String>? {
        val pkg = lastExternalPackage ?: return null
        val text = lastExternalText
        if (text.isBlank()) return null
        return pkg to text
    }

    fun screenText(): String {
        val root = rootInActiveWindow ?: return "No active window."
        return collectText(root)
    }

    fun activeWindowPackage(): String = rootInActiveWindow?.packageName?.toString() ?: "null"

    private fun collectText(root: AccessibilityNodeInfo): String {
        val out = StringBuilder()
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 18 || out.length > 12000) return
            val label = listOf(node.text?.toString(), node.contentDescription?.toString())
                .filterNot { it.isNullOrBlank() }.distinct().joinToString(" | ")
            if (label.isNotBlank()) {
                out.append("  ".repeat(depth.coerceAtMost(8)))
                    .append(if (node.isClickable) "[clickable] " else "")
                    .append(label.take(400)).append('\n')
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        return out.toString().ifBlank { "No readable text found on the active screen." }
    }

    fun hasEditableField(): Boolean = rootInActiveWindow?.let { findEditable(it) != null } ?: false

    private fun chatRoot(): AccessibilityNodeInfo? =
        rootInActiveWindow?.takeIf { it.packageName?.toString() == CHATGPT_PACKAGE }

    /** Composer text, or "" when only the placeholder is showing. */
    private fun composerText(field: AccessibilityNodeInfo): String {
        val text = field.text?.toString().orEmpty()
        val placeholders = listOf("Reply to ChatGPT", "Ask ChatGPT", "Ask anything", "Message", "Message ChatGPT")
        return if (field.isShowingHintText || text == field.hintText?.toString() || text in placeholders) "" else text
    }

    private fun setText(field: AccessibilityNodeInfo, value: String): Boolean {
        field.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /** Wait until ChatGPT is in front and its screen has stopped changing (reply finished). */
    private fun waitForChatIdle(alive: () -> Boolean): Boolean {
        var last = ""
        var same = 0
        repeat(120) {
            if (!alive()) return false
            val root = chatRoot()
            val now = root?.let { r -> nodes(r).joinToString("|") { it.text?.toString().orEmpty() } }.orEmpty()
            same = if (root != null && now == last) same + 1 else 0
            last = now
            if (same >= 4) return true
            Thread.sleep(500)
        }
        return false
    }

    /** Paste into ChatGPT without pressing Send. Never overwrites a draft. */
    fun pasteChatGPTMessage(message: String): Boolean {
        val field = chatRoot()?.let { findEditable(it) }
            ?: run { lastSendDiagnostic = "FAIL: ChatGPT composer not available"; return false }
        val old = composerText(field)
        if (old.isNotBlank()) {
            lastSendDiagnostic = "FAIL: composer has a draft (${old.length} chars); not overwritten"
            return false
        }
        val ok = setText(field, message)
        lastSendDiagnostic = if (ok) "pasted (not sent)" else "FAIL: ACTION_SET_TEXT returned false"
        return ok
    }

    /**
     * Call from a background thread. Presses Send at most once. If no Send button is exposed,
     * waits 60 s for the user to tap it. Returns true only when the composer has cleared.
     */
    fun sendChatGPTMessage(message: String, alive: () -> Boolean): Boolean {
        var inserted = false
        for (attempt in 1..3) {
            if (!waitForChatIdle(alive)) { lastSendDiagnostic = "FAIL: ChatGPT not ready"; continue }
            val field = chatRoot()?.let { findEditable(it) } ?: continue
            val old = composerText(field)
            if (old.isNotBlank() && old != message) {
                lastSendDiagnostic = "FAIL: composer has a draft; not overwritten"
                return false
            }
            if (old != message && !setText(field, message)) continue
            inserted = true
            break
        }
        if (!inserted || !alive()) return false
        Thread.sleep(700)
        if (!alive()) return false
        val root = chatRoot() ?: run { lastSendDiagnostic = "FAIL: ChatGPT left the screen"; return false }
        val field = findEditable(root) ?: run { lastSendDiagnostic = "FAIL: composer disappeared"; return false }
        if (composerText(field) != message) { lastSendDiagnostic = "FAIL: composer text differs; not sent"; return false }

        val send = findSendButton(root)
        val pressed = send != null && send.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        lastSendDiagnostic = if (pressed) "Send pressed; checking" else "Tap Send yourself within 60 seconds"
        if (!pressed) NexLog.add(this, "Send button not found: waiting for manual tap")
        repeat(if (pressed) 16 else 120) {
            Thread.sleep(500)
            if (!alive()) return false
            val now = chatRoot()?.let { findEditable(it) }
            if (now != null && !composerText(now).startsWith(message.take(40))) {
                lastSendDiagnostic = "sent"
                return true
            }
        }
        lastSendDiagnostic = "FAIL: could not confirm sending; not pressed again"
        return false
    }

    private fun findEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && node.isEditable && node.isEnabled) return node
        for (i in 0 until node.childCount) {
            val found = findEditable(node.getChild(i) ?: continue)
            if (found != null) return found
        }
        return null
    }

    private fun findSendButton(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val label = listOf(node.text?.toString(), node.contentDescription?.toString())
            .filterNot { it.isNullOrBlank() }.joinToString(" ").lowercase()
        val viewId = node.viewIdResourceName.orEmpty().lowercase()
        if (node.isVisibleToUser && node.isEnabled && node.isClickable &&
            (label == "send" || label.contains("send message") || label.contains("send prompt") ||
                viewId.contains("send") || viewId.contains("submit"))) return node
        for (i in 0 until node.childCount) {
            val found = findSendButton(node.getChild(i) ?: continue)
            if (found != null) return found
        }
        return null
    }

    fun chromeRoot(): AccessibilityNodeInfo? =
        rootInActiveWindow?.takeIf { it.packageName?.toString() == CHROME_PACKAGE }

    private fun nodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 60 || out.size >= 3000) return
            out.add(n)
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(root, 0)
        return out
    }

    private fun ownLabel(n: AccessibilityNodeInfo): String {
        if (n.isPassword) return ""
        val values = if (n.isEditable) listOf(n.hintText?.toString(), n.contentDescription?.toString())
            else listOf(n.text?.toString(), n.contentDescription?.toString())
        return values.filterNot { it.isNullOrBlank() }.distinct().joinToString(" | ").trim()
    }

    private fun fullLabel(n: AccessibilityNodeInfo): String =
        nodes(n).map { ownLabel(it) }.filter { it.isNotBlank() }.distinct().joinToString(" ")
            .replace('\n', ' ').trim()

    private fun isBlocked(label: String): Boolean {
        val blocked = setOf("purchase", "order", "checkout", "buy", "subscribe", "transfer", "pay", "payment",
            "post", "send", "submit", "delete", "remove", "share", "confirm", "publish", "donate", "book",
            "কিনুন", "অর্ডার", "পাঠান", "পেমেন্ট", "মুছুন", "নিশ্চিত")
        return label.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).any { it in blocked }
    }

    private class Element(val node: AccessibilityNodeInfo, val label: String, val key: String)

    private fun elements(root: AccessibilityNodeInfo): List<Element> =
        nodes(root).filter { it.isVisibleToUser && it.isEnabled && (it.isClickable || it.isEditable) }
            .take(60).map {
                val label = fullLabel(it).take(100)
                val bounds = Rect()
                it.getBoundsInScreen(bounds)
                Element(it, label, "${it.className}|$label|${bounds.flattenToString()}")
            }

    @Volatile private var snapshotId = ""
    @Volatile private var snapshotKeys: List<String> = emptyList()

    class Page(val url: String, val title: String, val text: String)

    /** Reads the current Chrome page. Returns null when Chrome is not in front. */
    fun readPage(): Page? {
        val root = chromeRoot() ?: return null
        val all = nodes(root)
        val rawUrl = all.firstOrNull { it.viewIdResourceName == "$CHROME_PACKAGE:id/url_bar" }
            ?.text?.toString().orEmpty()
        val url = rawUrl.substringBefore('?').substringBefore('#').ifBlank { "unknown" }
        val web = all.firstOrNull { it.className?.toString() == "android.webkit.WebView" }
        val title = web?.let { ownLabel(it) }.orEmpty().ifBlank { "unknown" }
        val text = all.filter { it.isVisibleToUser }.map { ownLabel(it) }.filter { it.isNotBlank() }
            .distinct().joinToString("\n").take(5000)
        return Page(url, title.take(200), text)
    }

    /** Numbered list of controls, remembered for click_element. */
    fun snapshotElements(): String {
        val root = chromeRoot() ?: return "No Chrome controls."
        val list = elements(root)
        snapshotId = java.util.UUID.randomUUID().toString().take(6)
        snapshotKeys = list.map { it.key }
        return "snapshot=$snapshotId\n" + list.mapIndexed { i, e ->
            val kind = if (e.node.isEditable) "field" else "button"
            "[${i + 1}] $kind \"${e.label}\""
        }.joinToString("\n")
    }

    private fun press(e: Element) {
        require(e.label.isNotBlank()) { "Refused: unlabeled control." }
        require(!isBlocked(fullLabel(e.node))) { "Blocked consequential control. Please do it manually." }
        if (e.node.isEditable) e.node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        require(e.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "Click failed." }
    }

    fun clickElement(value: String) {
        val id = value.substringBefore(':').trim()
        val number = value.substringAfter(':', "").trim().toIntOrNull()
        require(id == snapshotId && number != null && number in 1..snapshotKeys.size) {
            "Stale or invalid snapshot. Run inspect again."
        }
        val root = chromeRoot() ?: error("Chrome is not in front.")
        val now = elements(root).getOrNull(number!! - 1)
        require(now != null && now.key == snapshotKeys[number - 1]) { "Page changed. Run inspect again." }
        snapshotId = ""
        press(now!!)
    }

    fun clickText(target: String): Boolean {
        val root = chromeRoot() ?: return false
        val match = elements(root).firstOrNull { it.label.equals(target.trim(), ignoreCase = true) } ?: return false
        return try { press(match); true } catch (_: IllegalArgumentException) { false }
    }

    fun typeText(value: String): Boolean {
        val root = chromeRoot() ?: return false
        val node = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: nodes(root).firstOrNull {
                it.isVisibleToUser && it.isEditable && it.isEnabled &&
                    it.viewIdResourceName != "$CHROME_PACKAGE:id/url_bar"
            } ?: return false
        if (node.isPassword) return false
        return setText(node, value)
    }

    fun scroll(forward: Boolean): Boolean {
        val root = chromeRoot() ?: return false
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return nodes(root).filter { it.isScrollable && it.isVisibleToUser }.sortedByDescending {
            val b = Rect()
            it.getBoundsInScreen(b)
            b.width().toLong() * b.height()
        }.any { it.performAction(action) }
    }

    fun openUrl(url: String): Boolean {
        val safe = url.trim()
        if (!safe.startsWith("https://") && !safe.startsWith("http://")) return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(safe))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .setPackage(CHROME_PACKAGE)
            startActivity(intent)
            true
        } catch (_: Exception) { false }
    }

    fun openPackage(targetPackage: String): Boolean {
        return try {
            val intent = packageManager.getLaunchIntentForPackage(targetPackage) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(intent)
            true
        } catch (_: Exception) { false }
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    companion object {
        const val CHATGPT_PACKAGE = "com.openai.chatgpt"
        const val CHROME_PACKAGE = "com.android.chrome"
        const val SAMSUNG_BROWSER_PACKAGE = "com.sec.android.app.sbrowser"
        @Volatile var instance: NexoraAccessibilityService? = null
            private set
    }
}
