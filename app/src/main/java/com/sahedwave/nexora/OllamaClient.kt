package com.sahedwave.nexora

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object OllamaClient {
    fun generate(baseUrl: String, model: String, system: String, prompt: String): String {
        val endpoint = baseUrl.trimEnd('/') + "/api/chat"
        val body = JSONObject().apply {
            put("model", model)
            put("stream", false)
            put("messages", JSONArray().put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", prompt)))
            put("options", JSONObject().put("temperature", 0.1))
        }
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12000
            readTimeout = 120000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (conn.responseCode !in 200..299) error("Ollama HTTP ${conn.responseCode}: ${response.take(500)}")
            return JSONObject(response).getJSONObject("message").getString("content")
        } finally {
            conn.disconnect()
        }
    }
}
