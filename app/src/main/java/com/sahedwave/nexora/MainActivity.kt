package com.sahedwave.nexora

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val listening = AtomicBoolean(false)
    private lateinit var url: EditText
    private lateinit var secret: EditText
    private lateinit var command: EditText
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = getSharedPreferences("nexora", MODE_PRIVATE)
        val root = LinearLayout(this).apply { orientation = 1; setPadding(22, 18, 22, 18) }
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = 1 }
        scroll.addView(body); root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f)); setContentView(root)
        fun label(s: String) { body.addView(TextView(this).apply { text=s; textSize=14f; setPadding(0,10,0,4) }) }
        fun btn(s: String, f: () -> Unit) { body.addView(Button(this).apply { text=s; setOnClickListener { f() } }) }

        label("NEXORA · Cloud Browser CLI")
        label("Apps Script Web App URL")
        url = EditText(this).apply { hint="https://script.google.com/macros/s/…/exec"; setSingleLine(); setText(p.getString("url","")) }
        body.addView(url, ViewGroup.LayoutParams(-1,-2))
        label("Pairing token")
        secret = EditText(this).apply {
            hint="NEXORA_TOKEN"; setSingleLine()
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(p.getString("secret",""))
        }
        body.addView(secret, ViewGroup.LayoutParams(-1,-2))
        btn("Save connection") { save(); show("Settings saved.") }
        btn("Enable Accessibility") { startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btn("Test cloud connection") { async { val r=client().post(JSONObject().put("action","state").put("device","NEXORA Android").put("packageName","connection-test").put("text","Relay connection successful.")); show("Apps Script response: $r") } }
        label("ChatGPT command bridge")
        btn("Start ChatGPT listener") {
            show(NexoraAccessibilityService.instance?.startChatGPTListener() ?: "Enable NEXORA Accessibility first.")
        }
        btn("Stop ChatGPT listener") {
            NexoraAccessibilityService.instance?.stopChatGPTListener()
            getSharedPreferences("nexora", MODE_PRIVATE).edit().putBoolean("chat_listener_armed", false).apply()
            show("ChatGPT listener stopped.")
        }
        btn("Reset ChatGPT session") {
            getSharedPreferences("nexora", MODE_PRIVATE).edit().remove("chat_session").apply()
            show("ChatGPT session reset. Start the listener again before the next command.")
        }
        btn("Inspect browser") { show(NexoraAccessibilityService.instance?.lastExternalScreenText()?.let { it.first+"\n\n"+it.second } ?: "No browser captured. Open Chrome first.") }
        btn("Start live listener") { startListener() }
        btn("Stop listener") { listening.set(false); show("Stop requested.") }
        label("Manual CLI")
        command = EditText(this).apply { hint="open https://example.com | click Login | type hello | scroll down | back | inspect"; setSingleLine(false); minLines=2 }
        body.addView(command, ViewGroup.LayoutParams(-1,-2))
        btn("Execute CLI command") { async { runLine(command.text.toString()) } }
        status = TextView(this).apply { text="Ready. Deploy Apps Script, enter its /exec URL and pairing token, then test."; textSize=13f; setTextIsSelectable(true); setPadding(0,18,0,24) }
        body.addView(status)
        label("Keep the phone unlocked during live listening. Irreversible actions are blocked.")
    }
    override fun onResume() {
        super.onResume()
        val saved = getSharedPreferences("nexora", MODE_PRIVATE).getString("last_chat_status", null)
        if (saved != null && ::status.isInitialized) status.text = saved
    }
    private fun save() { getSharedPreferences("nexora", MODE_PRIVATE).edit().putString("url",url.text.toString().trim()).putString("secret",secret.text.toString().trim()).apply() }
    private fun client(): RelayClient {
        save()
        val u=url.text.toString().trim(); val t=secret.text.toString().trim()
        require(u.startsWith("https://script.google.com/") && u.endsWith("/exec")) { "Enter the deployed Apps Script /exec URL." }
        require(t.length>=24) { "Set a long NEXORA_TOKEN in Apps Script Script Properties." }
        return RelayClient(u,t)
    }
    private fun startListener() {
        if (NexoraAccessibilityService.instance==null) { show("Enable NEXORA Accessibility first."); return }
        if (!listening.compareAndSet(false,true)) { show("Already listening."); return }
        async {
            var retryDelayMs = 2000L
            try {
                val relay = client()
                show("Connected. Waiting for commands…")
                while (listening.get()) {
                    try {
                        val service = NexoraAccessibilityService.instance
                        if (service == null) {
                            show("Accessibility disconnected. Re-enable it; listener will keep checking.")
                            Thread.sleep(3000)
                            continue
                        }
                        val c = relay.poll().optJSONObject("command")
                        if (c != null) {
                            val id = c.optString("id")
                            try {
                                val msg = execute(c.optString("type"), c.optString("value"), service)
                                relay.post(JSONObject().put("action", "result").put("id", id).put("ok", true).put("message", msg))
                                try { sendState(relay, service) } catch (stateError: Exception) {
                                    show("Command #$id completed; state upload failed: ${stateError.message}")
                                }
                                show("Command #$id completed: $msg")
                            } catch (e: Exception) {
                                relay.post(JSONObject().put("action", "result").put("id", id).put("ok", false).put("message", e.message ?: "failed"))
                                show("Command #$id failed: ${e.message}")
                            }
                        }
                        retryDelayMs = 2000L
                        Thread.sleep(2000)
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    } catch (e: Exception) {
                        show("Relay/listener error: ${e.message ?: e.javaClass.simpleName}. Retrying in ${retryDelayMs / 1000}s.")
                        Thread.sleep(retryDelayMs)
                        retryDelayMs = (retryDelayMs * 2).coerceAtMost(30000L)
                    }
                }
            } finally {
                listening.set(false)
                show("Listener stopped.")
            }
        }
    }
    private fun execute(type:String, value:String, service:NexoraAccessibilityService):String {
        if(type=="inspect") { sendState(client(),service); return "Browser state uploaded." }
        val pkg=service.lastExternalScreenText()?.first ?: NexoraAccessibilityService.CHROME_PACKAGE
        if(!service.openPackage(pkg)) error("Could not open browser.")
        Thread.sleep(650)
        val ok=when(type) {
            "open_url" -> service.openUrl(value)
            "click_text" -> {
                val forbidden=listOf("publish","post","send","submit","delete","pay","purchase","confirm","place order","transfer","share")
                val v=value.trim().lowercase()
                if(forbidden.any { v==it || v.startsWith("$it ") }) error("Blocked irreversible action; perform it manually.")
                service.clickText(value)
            }
            "type_text" -> { if(value.isBlank()) error("Empty text."); service.typeText(value) }
            "scroll" -> service.scroll(value.lowercase()!="up")
            "back" -> service.goBack()
            else -> error("Unsupported command: $type")
        }
        if(!ok) error("Android Accessibility could not execute $type.")
        Thread.sleep(900); return "$type executed."
    }
    private fun sendState(relay:RelayClient, service:NexoraAccessibilityService) {
        val pair=service.lastExternalScreenText() ?: error("No browser screen captured.")
        relay.post(JSONObject().put("action","state").put("device","NEXORA Android").put("packageName",pair.first).put("text",pair.second.take(16000)))
    }
    private fun runLine(line:String) {
        val p=line.trim().split(Regex("\\s+"),2); val v=p.firstOrNull()?.lowercase().orEmpty(); val arg=p.getOrNull(1).orEmpty()
        val type=when(v) { "open"->"open_url"; "click"->"click_text"; "type"->"type_text"; "scroll"->"scroll"; "back"->"back"; "inspect"->"inspect"; else->error("Commands: open URL, click LABEL, type TEXT, scroll up/down, back, inspect") }
        val s=NexoraAccessibilityService.instance ?: error("Enable Accessibility first.")
        show(execute(type,arg,s))
    }
    private fun async(block:()->Unit) { worker.execute { try { block() } catch(e:Exception) { show("Error: ${e.message}") } } }
    private fun show(s:String) { runOnUiThread { status.text=s } }
    override fun onDestroy() { listening.set(false); worker.shutdownNow(); super.onDestroy() }
}
