package com.sahedwave.nexora

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class RelayClient(private val endpoint: String, private val token: String) {
    fun poll(): JSONObject {
        val u = endpoint + "?action=poll&token=" + URLEncoder.encode(token, "UTF-8") + "&_=" + System.currentTimeMillis()
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 20000
        return try { JSONObject(readResponse(c)) } finally { c.disconnect() }
    }

    fun post(data: JSONObject): JSONObject {
        data.put("token", token)
        val c = URL(endpoint).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.instanceFollowRedirects = false
        c.connectTimeout = 15000; c.readTimeout = 20000
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        c.outputStream.use { it.write(data.toString().toByteArray(Charsets.UTF_8)) }
        val status = c.responseCode
        if (status in 300..399) {
            val location = c.getHeaderField("Location") ?: error("Apps Script redirect omitted Location.")
            val redirected = URL(URL(endpoint), location).openConnection() as HttpURLConnection
            redirected.requestMethod = "GET"
            redirected.connectTimeout = 15000; redirected.readTimeout = 20000
            return try { JSONObject(readResponse(redirected)) } finally { c.disconnect(); redirected.disconnect() }
        }
        return try { JSONObject(readResponse(c)) } finally { c.disconnect() }
    }

    private fun readResponse(c: HttpURLConnection): String {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        if (code !in 200..299) error("Relay HTTP $code: $body")
        return body
    }
}
