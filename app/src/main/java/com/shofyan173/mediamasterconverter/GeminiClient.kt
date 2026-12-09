package com.shofyan173.mediamasterconverter

import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

object GeminiClient {
    fun generate(apiKey: String, model: String, prompt: String): String {
        require(apiKey.isNotBlank()) { "API key Gemini belum diisi." }
        val modelName = model.trim().ifBlank { "gemini-2.5-flash" }
        val connection = (URL("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey.trim())
        }
        try {
            val parts = JSONArray().put(JSONObject().put("text", prompt))
            val contents = JSONArray().put(JSONObject().put("parts", parts))
            val body = JSONObject().put("contents", contents).toString()
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) {
                val message = try { JSONObject(response).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Gemini API gagal (HTTP $code).")
            }
            val candidates = JSONObject(response).optJSONArray("candidates")
            val responseParts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            val answer = buildString {
                if (responseParts != null) for (i in 0 until responseParts.length()) append(responseParts.optJSONObject(i)?.optString("text", "").orEmpty())
            }.trim()
            if (answer.isBlank()) throw IllegalStateException("Gemini tidak mengembalikan teks. Periksa model atau API key.")
            return answer
        } finally { connection.disconnect() }
    }
}