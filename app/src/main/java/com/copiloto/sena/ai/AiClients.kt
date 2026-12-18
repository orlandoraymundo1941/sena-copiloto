package com.copiloto.sena.ai

import com.copiloto.sena.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private val http = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build()

private val JSON = "application/json".toMediaType()
private const val MAX_TOKENS = 400

private suspend fun post(url: String, headers: Map<String, String>, body: JSONObject): JSONObject =
    withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).post(body.toString().toRequestBody(JSON))
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw ApiException(resp.code, text.take(300))
            JSONObject(text)
        }
    }

class ApiException(val code: Int, detail: String) : Exception("HTTP $code: $detail")

private fun requireKey(key: String, name: String): String =
    key.ifBlank { throw IllegalStateException("Falta la clave de API de $name en los ajustes") }

/** Claude — API de Mensajes de Anthropic. */
object ClaudeClient {
    suspend fun ask(system: String, turns: List<Turn>, question: String): String {
        val messages = JSONArray()
        (turns + Turn(true, question)).forEach {
            messages.put(JSONObject().put("role", if (it.fromUser) "user" else "assistant").put("content", it.text))
        }
        val body = JSONObject()
            .put("model", Settings.claudeModel)
            .put("max_tokens", MAX_TOKENS)
            .put("system", system)
            .put("messages", messages)
        val res = post(
            "https://api.anthropic.com/v1/messages",
            mapOf(
                "x-api-key" to requireKey(Settings.claudeKey, "Claude"),
                "anthropic-version" to "2023-06-01",
            ),
            body,
        )
        val content = res.getJSONArray("content")
        return (0 until content.length()).map { content.getJSONObject(it) }
            .filter { it.optString("type") == "text" }
            .joinToString(" ") { it.getString("text") }
    }
}

/** ChatGPT — API de OpenAI (Chat Completions). */
object OpenAiClient {
    suspend fun ask(system: String, turns: List<Turn>, question: String): String {
        val messages = JSONArray().put(JSONObject().put("role", "system").put("content", system))
        (turns + Turn(true, question)).forEach {
            messages.put(JSONObject().put("role", if (it.fromUser) "user" else "assistant").put("content", it.text))
        }
        val body = JSONObject()
            .put("model", Settings.openaiModel)
            .put("max_completion_tokens", MAX_TOKENS)
            .put("messages", messages)
        val res = post(
            "https://api.openai.com/v1/chat/completions",
            mapOf("Authorization" to "Bearer ${requireKey(Settings.openaiKey, "ChatGPT")}"),
            body,
        )
        return res.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
    }
}

/** Gemini — API de Google AI Studio (generateContent). */
object GeminiClient {
    suspend fun ask(system: String, turns: List<Turn>, question: String): String {
        val contents = JSONArray()
        (turns + Turn(true, question)).forEach {
            contents.put(
                JSONObject().put("role", if (it.fromUser) "user" else "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", it.text)))
            )
        }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("maxOutputTokens", MAX_TOKENS))
        val res = post(
            "https://generativelanguage.googleapis.com/v1beta/models/${Settings.geminiModel}:generateContent",
            mapOf("x-goog-api-key" to requireKey(Settings.geminiKey, "Gemini")),
            body,
        )
        val parts = res.getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        return (0 until parts.length()).joinToString(" ") { parts.getJSONObject(it).optString("text") }
    }
}
