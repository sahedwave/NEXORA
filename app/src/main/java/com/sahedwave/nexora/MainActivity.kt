package com.sahedwave.nexora

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var bridgeValue: TextView
    private lateinit var activityValue: TextView
    private lateinit var commandValue: TextView
    private lateinit var feedbackValue: TextView
    private lateinit var sendValue: TextView
    private lateinit var logValue: TextView
    private lateinit var accessibilityValue: TextView
    private val uiHandler = Handler(Looper.getMainLooper())
    private var activityVisible = false
    private var lastRenderedLog = ""

    private val statusRefresh = object : Runnable {
        override fun run() {
            if (!activityVisible) return
            refreshDashboard()
            uiHandler.postDelayed(this, 700)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        body.addView(TextView(this).apply {
            text = "NEXORA"
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
        })
        body.addView(TextView(this).apply {
            text = "LIVE ACTIVITY DASHBOARD"
            textSize = 11f
            letterSpacing = 0.12f
            setPadding(0, 0, 0, dp(16))
        })

        val overview = panel(body, "SYSTEM STATUS")
        accessibilityValue = valueText(overview, "Accessibility: checking…")
        bridgeValue = valueText(overview, "Bridge: checking…")
        activityValue = valueText(overview, "Current activity: waiting")

        val commandPanel = panel(body, "LATEST COMMAND")
        commandValue = valueText(commandPanel, "No command received yet.")
        feedbackValue = valueText(commandPanel, "Feedback: none")
        sendValue = valueText(commandPanel, "ChatGPT send: no attempt yet")

        val controls = panel(body, "CONTROLS")
        addButton(controls, "Enable NEXORA Accessibility") {
            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addButton(controls, "Start GPT ↔ Chrome bridge") {
            val service = NexoraAccessibilityService.instance
            if (service == null) {
                activityValue.text = "Current activity: enable NEXORA Accessibility first."
            } else {
                service.startBridge()
                refreshDashboard()
            }
        }
        addButton(controls, "Stop bridge") {
            NexoraAccessibilityService.instance?.stopBridge()
            refreshDashboard()
        }
        addButton(controls, "Open Chrome") {
            val intent = packageManager.getLaunchIntentForPackage(NexoraAccessibilityService.CHROME_PACKAGE)
            if (intent != null) startActivity(intent)
            else activityValue.text = "Current activity: Google Chrome is not installed."
        }
        addButton(controls, "Copy diagnostics") {
            val snapshot = NexoraAccessibilityService.instance?.diagnosticSnapshot()
                ?: "Accessibility service is not connected.\n${NexoraAccessibilityService.lastBridgeStatus}"
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("NEXORA diagnostics", snapshot))
            activityValue.text = "Current activity: diagnostics copied to clipboard."
        }

        val logPanel = panel(body, "LIVE EXECUTION LOG")
        logValue = TextView(this).apply {
            text = "Waiting for NEXORA events…"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = roundedPanel()
        }
        logPanel.addView(logValue, LinearLayout.LayoutParams(-1, -2))

        body.addView(TextView(this).apply {
            text = "The dashboard refreshes automatically while this screen is open. Keep the phone unlocked while NEXORA controls Chrome. No API key, cloud relay, or paid hosting is used."
            textSize = 12f
            setPadding(0, dp(16), 0, dp(24))
        })
        refreshDashboard()
    }

    private fun panel(parent: LinearLayout, heading: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
            background = roundedPanel()
        }
        parent.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })
        card.addView(TextView(this).apply {
            text = heading
            textSize = 11f
            letterSpacing = 0.08f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        })
        return card
    }

    private fun valueText(parent: LinearLayout, initial: String): TextView {
        return TextView(this).apply {
            text = initial
            textSize = 14f
            setPadding(0, dp(4), 0, dp(6))
            parent.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun addButton(parent: LinearLayout, title: String, action: () -> Unit) {
        parent.addView(Button(this).apply {
            text = title
            setOnClickListener { action() }
        }, ViewGroup.LayoutParams(-1, -2))
    }

    private fun refreshDashboard() {
        val service = NexoraAccessibilityService.instance
        accessibilityValue.text = if (service != null) {
            "Accessibility service: CONNECTED"
        } else {
            "Accessibility service: NOT CONNECTED — enable it in Android Settings"
        }

        val running = service?.isBridgeRunning == true
        bridgeValue.text = "GPT ↔ Chrome bridge: " + if (running) "RUNNING" else "STOPPED"
        val bridgeStatus = NexoraAccessibilityService.lastBridgeStatus
        val commandState = service?.lastCommandState ?: "SERVICE_UNAVAILABLE"
        val feedbackState = service?.lastFeedbackState ?: "Service unavailable"
        val sendState = service?.lastSendDiagnostic ?: "No service connection"

        commandValue.text = "ID: ${service?.lastCommandId ?: "—"}   •   State: $commandState"
        feedbackValue.text = "Feedback: $feedbackState"
        sendValue.text = "ChatGPT send: $sendState"

        activityValue.text = "Current activity: " + when {
            service == null -> "Accessibility service is disconnected."
            !running -> "Idle. Start the bridge to begin."
            commandState == "ACTION_STARTED" -> "Executing a browser command in Chrome."
            feedbackState.startsWith("FEEDBACK_COMPOSED") -> "Returning browser feedback to ChatGPT."
            feedbackState == "FEEDBACK_DELIVERED" -> "Browser feedback delivered. Waiting for the next command."
            feedbackState.startsWith("FEEDBACK_NOT_SENT") ||
                feedbackState.startsWith("FEEDBACK_TIMEOUT") -> "Feedback delivery needs attention."
            bridgeStatus.contains("Opening ChatGPT") -> "Opening ChatGPT and preparing the bridge."
            bridgeStatus.startsWith("Ready") -> "Bridge ready. Waiting for a browser task."
            else -> bridgeStatus
        }

        val snapshot = service?.diagnosticSnapshot().orEmpty()
        val log = snapshot.substringAfter("Execution log:\n", "").ifBlank {
            "No execution events recorded yet."
        }
        if (log != lastRenderedLog) {
            logValue.text = log
            lastRenderedLog = log
        }
    }

    private fun roundedPanel(): GradientDrawable = GradientDrawable().apply {
        setColor(0xFFF2F4F7.toInt())
        cornerRadius = dp(14).toFloat()
        setStroke(dp(1), 0xFFDDE2E8.toInt())
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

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
}
