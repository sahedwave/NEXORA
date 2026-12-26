package com.sahedwave.nexora

import android.app.Activity
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private val uiHandler = Handler(Looper.getMainLooper())
    private var activityVisible = false
    private val statusRefresh = object : Runnable {
        override fun run() {
            if (!activityVisible) return
            refreshStatus()
            uiHandler.postDelayed(this, 700)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 20)
        }
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        body.addView(TextView(this).apply {
            text = "NEXORA · Local GPT → Chrome"
            textSize = 22f
            setPadding(0, 0, 0, 12)
        })
        body.addView(TextView(this).apply {
            text = "GPT runs in the official ChatGPT Android app. NEXORA reads its NEXORA_RESULT commands, executes them in Chrome, then sends the resulting page state back into the same conversation. No API key, cloud relay, or paid hosting is used."
            textSize = 15f
            setPadding(0, 0, 0, 16)
        })

        addButton(body, "1 · Enable NEXORA Accessibility") {
            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addButton(body, "2 · Start GPT ↔ Chrome bridge") {
            val service = NexoraAccessibilityService.instance
            if (service == null) {
                show("Accessibility is not enabled yet. Enable NEXORA, return here, then tap Start.")
            } else {
                service.startBridge()
                show(NexoraAccessibilityService.lastBridgeStatus)
            }
        }
        addButton(body, "Stop bridge") {
            NexoraAccessibilityService.instance?.stopBridge()
            show(NexoraAccessibilityService.lastBridgeStatus)
        }
        addButton(body, "Open Chrome") {
            val intent = packageManager.getLaunchIntentForPackage(NexoraAccessibilityService.CHROME_PACKAGE)
            if (intent != null) startActivity(intent) else show("Google Chrome is not installed.")
        }
        addButton(body, "Refresh status") { refreshStatus() }
        addButton(body, "Copy diagnostics") {
            val snapshot = NexoraAccessibilityService.instance?.diagnosticSnapshot()
                ?: "Accessibility service is not connected.\\n${NexoraAccessibilityService.lastBridgeStatus}"
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("NEXORA diagnostics", snapshot))
            show("Diagnostics copied. Paste them into this chat.")
        }

        status = TextView(this).apply {
            text = "Status: waiting. Enable Accessibility first."
            textSize = 14f
            setTextIsSelectable(true)
            setPadding(0, 20, 0, 20)
        }
        body.addView(status)
        body.addView(TextView(this).apply {
            text = "How to use:\n• Enable NEXORA Accessibility.\n• Tap Start GPT ↔ Chrome bridge.\n• NEXORA opens the ChatGPT Android app and installs the command protocol in the current conversation.\n• Give GPT a browser task in that conversation.\n• Keep the phone unlocked while it works.\n\nFor safety, final actions such as posting, sending, paying, purchasing, deleting or sharing are not automated. Do not use this with passwords, OTPs or banking credentials."
            textSize = 14f
            setPadding(0, 12, 0, 24)
        })
    }

    private fun addButton(parent: LinearLayout, title: String, action: () -> Unit) {
        parent.addView(Button(this).apply {
            text = title
            setOnClickListener { action() }
        }, ViewGroup.LayoutParams(-1, -2))
    }

    private fun refreshStatus() {
        val service = NexoraAccessibilityService.instance
        status.text = "Status: " + (service?.diagnosticSnapshot()
            ?: NexoraAccessibilityService.lastBridgeStatus)
    }

    override fun onResume() {
        super.onResume()
        activityVisible = true
        uiHandler.removeCallbacks(statusRefresh)
        uiHandler.post(statusRefresh)
    }

    override fun onPause() {
        activityVisible = false
        uiHandler.removeCallbacks(statusRefresh)
        super.onPause()
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun show(message: String) {
        status.text = "Status: $message"
    }
}
