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
        return try { JSONObject(c.inputStream.bufferedReader().use { it.readText() }) } finally { c.disconnect() }
    }
    fun post(data: JSONObject): JSONObject {
        data.put("token", token)
        val body = data.toString().toByteArray(Charsets.UTF_8)
        var url = URL(endpoint)
        repeat(4) { n ->
            val c = url.openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.instanceFollowRedirects = false
            c.connectTimeout = 15000; c.readTimeout = 20000
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.outputStream.use { it.write(body) }
            val status = c.responseCode
            if (status in 300..399) {
                val location = c.getHeaderField("Location") ?: error("Redirect without Location")
                url = URL(url, location); c.disconnect()
                if (n == 3) error("Too many redirects")
            } else {
                val stream = if (status in 200..299) c.inputStream else c.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
                c.disconnect()
                return JSONObject(text)
            }
        }
        error("Relay request failed")
    }
}
