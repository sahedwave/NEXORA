package com.sahedwave.nexora

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class NexoraAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onServiceConnected() { instance = this }
    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun screenText(): String {
        val root = rootInActiveWindow ?: return "No active window. Open Chrome and try again."
        val out = StringBuilder()
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 18 || out.length > 9000) return
            val label = listOf(node.text?.toString(), node.contentDescription?.toString())
                .filterNot { it.isNullOrBlank() }.distinct().joinToString(" | ")
            if (label.isNotBlank()) {
                out.append("  ".repeat(depth.coerceAtMost(8)))
                    .append(if (node.isClickable) "[clickable] " else "")
                    .append(label.take(300)).append('\n')
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        return out.toString().ifBlank { "No readable text found on the active screen." }
    }

    fun clickText(target: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val matches = root.findAccessibilityNodeInfosByText(target)
        val node = matches.firstOrNull { it.isVisibleToUser && (it.isClickable || it.parent?.isClickable == true) }
            ?: matches.firstOrNull { it.isVisibleToUser }
            ?: return false
        val clickable = if (node.isClickable) node else node.parent
        return clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    fun typeText(value: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findFocusedEditable(root) ?: return false
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findFocusedEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isFocused && node.isEditable) return node
        for (i in 0 until node.childCount) {
            val found = findFocusedEditable(node.getChild(i) ?: continue)
            if (found != null) return found
        }
        return null
    }

    fun scroll(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        return root.performAction(if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    }

    fun openUrl(url: String): Boolean {
        val safe = url.trim()
        if (!safe.startsWith("https://") && !safe.startsWith("http://")) return false
        val root = rootInActiveWindow ?: return false
        val editables = ArrayList<AccessibilityNodeInfo>()
        fun collect(n: AccessibilityNodeInfo?) {
            if (n == null) return
            if (n.isEditable && n.isVisibleToUser) editables.add(n)
            for (i in 0 until n.childCount) collect(n.getChild(i))
        }
        collect(root)
        val address = editables.firstOrNull() ?: return false
        address.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, safe)
        }
        val set = address.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return set && address.performAction(AccessibilityNodeInfo.ACTION_IME_ENTER)
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    companion object {
        @Volatile var instance: NexoraAccessibilityService? = null
            private set
    }
}
