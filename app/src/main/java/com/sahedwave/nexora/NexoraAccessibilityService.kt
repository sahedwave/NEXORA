package com.sahedwave.nexora

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Build
import android.os.Looper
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

    fun startChatGPTListener(): String = chatGPTCommandListener.arm()

    fun stopChatGPTListener() = chatGPTCommandListener.stop()

    fun pressEnter(): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val root = rootInActiveWindow ?: return false
        val field = findEditable(root) ?: return false
        if (!field.isFocused || field.isPassword) return false
        return field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    override fun onDestroy() {
        chatGPTCommandListener.shutdown()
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

    /** Paste into ChatGPT without depending on the Send button being discoverable. */
    fun pasteChatGPTMessage(message: String): Boolean {
        lastSendDiagnostic = "Starting paste; prompt chars=${message.length}"
        val root = rootInActiveWindow ?: run { lastSendDiagnostic = "FAIL: no active root before typing"; return false }
        lastSendDiagnostic = "Active package before typing=${root.packageName}"
        if (root.packageName?.toString() != CHATGPT_PACKAGE) {
            lastSendDiagnostic = "FAIL: ChatGPT is not the active app"
            return false
        }
        val field = findEditable(root) ?: run { lastSendDiagnostic += "; FAIL: no editable field"; return false }
        field.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message)
        }
        val pasted = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        lastSendDiagnostic += if (pasted) "; text set=true; paste complete (not sent)" else "; FAIL: ACTION_SET_TEXT returned false"
        return pasted
    }

    fun sendChatGPTMessage(message: String): Boolean {
        lastSendDiagnostic = "Starting send; prompt chars=${message.length}"
        val root = rootInActiveWindow ?: run { lastSendDiagnostic = "FAIL: no active root before typing"; return false }
        lastSendDiagnostic = "Active package before typing=${root.packageName}"
        if (root.packageName?.toString() != CHATGPT_PACKAGE) {
            lastSendDiagnostic = "FAIL: ChatGPT is not the active app"
            return false
        }
        val field = findEditable(root) ?: run { lastSendDiagnostic += "; FAIL: no editable field"; return false }
        field.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message)
        }
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            lastSendDiagnostic += "; FAIL: ACTION_SET_TEXT returned false"
            return false
        }
        lastSendDiagnostic += "; text set=true"
        Thread.sleep(700)
        val freshRoot = rootInActiveWindow ?: run { lastSendDiagnostic += "; FAIL: no root before send"; return false }
        lastSendDiagnostic += "; package before send=${freshRoot.packageName}"
        val send = findSendButton(freshRoot) ?: run { lastSendDiagnostic += "; FAIL: send button not found"; return false }
        val clicked = send.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        lastSendDiagnostic += "; send click=$clicked"
        return clicked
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

    fun clickFirstMatching(labels: List<String>): Boolean {
        for (label in labels) if (clickText(label)) return true
        return false
    }

    fun clickText(target: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val matches = root.findAccessibilityNodeInfosByText(target)
        val node = matches.firstOrNull {
            it.isVisibleToUser && (it.isClickable || it.parent?.isClickable == true)
        } ?: matches.firstOrNull { it.isVisibleToUser } ?: return false
        val clickable = if (node.isClickable) node else node.parent
        return clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    fun typeText(value: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findEditable(root) ?: return false
        if (node.isPassword) return false
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scroll(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        return root.performAction(if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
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
