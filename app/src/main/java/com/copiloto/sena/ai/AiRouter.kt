package com.copiloto.sena.ai

import com.copiloto.sena.Settings
import java.text.Normalizer
import java.util.Locale

enum class Provider(val label: String) { CLAUDE("Claude"), CHATGPT("ChatGPT"), GEMINI("Gemini"), ALEXA("Alexa") }

data class Turn(val fromUser: Boolean, val text: String)

/**
 * Decide a qué IA va la pregunta según la primera palabra:
 *   "Claude, ¿cómo llego a...?"  →  Claude
 *   "ChatGPT, ..."               →  ChatGPT
 *   "Gemini, ..."                →  Gemini
 *   "Alexa, ..."                 →  abre la app de Alexa
 *   cualquier otra cosa          →  la IA por defecto de los ajustes
 */
object AiRouter {
    data class Routed(val provider: Provider, val question: String)

    // El reconocedor de voz en español suele escribir "Claude" como "cloud", "clod"...
    private val prefixes = listOf(
        "claude" to Provider.CLAUDE, "cloud" to Provider.CLAUDE, "clod" to Provider.CLAUDE,
        "clau" to Provider.CLAUDE, "klod" to Provider.CLAUDE,
        "chat gpt" to Provider.CHATGPT, "chatgpt" to Provider.CHATGPT, "chat g p t" to Provider.CHATGPT,
        "chat yipiti" to Provider.CHATGPT, "gpt" to Provider.CHATGPT,
        "gemini" to Provider.GEMINI, "geminis" to Provider.GEMINI, "yemini" to Provider.GEMINI,
        "alexa" to Provider.ALEXA, "alex" to Provider.ALEXA,
    )

    private const val SYSTEM_PROMPT =
        "Eres el copiloto de voz de un repartidor que va en moto con casco. " +
        "Tus respuestas se leen en voz alta: responde en español, en 1 a 3 frases cortas, " +
        "sin listas, sin markdown, sin emojis ni enlaces."

    private val history = mutableMapOf<Provider, MutableList<Turn>>()
    private var lastAt = 0L

    fun route(utterance: String): Routed {
        val cleaned = utterance.trim().removePrefix("oye ").removePrefix("Oye ")
        val plain = Normalizer.normalize(cleaned.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
        for ((p, prov) in prefixes) {
            if (plain.startsWith(p) && (plain.length == p.length || !plain[p.length].isLetter())) {
                return Routed(prov, cleaned.substring(p.length).trimStart(' ', ',', '.', ':'))
            }
        }
        return Routed(Settings.defaultProvider, cleaned)
    }

    /** Pregunta a la IA elegida, conservando unos pocos turnos de conversación. */
    suspend fun ask(r: Routed): String {
        val now = System.currentTimeMillis()
        if (now - lastAt > 5 * 60_000) history.clear() // conversación nueva tras 5 min
        lastAt = now

        val turns = history.getOrPut(r.provider) { mutableListOf() }
        val answer = when (r.provider) {
            Provider.CLAUDE -> ClaudeClient.ask(SYSTEM_PROMPT, turns, r.question)
            Provider.CHATGPT -> OpenAiClient.ask(SYSTEM_PROMPT, turns, r.question)
            Provider.GEMINI -> GeminiClient.ask(SYSTEM_PROMPT, turns, r.question)
            Provider.ALEXA -> error("Alexa se abre como app, no por API")
        }.trim()
        turns += Turn(true, r.question)
        turns += Turn(false, answer)
        while (turns.size > 8) turns.removeAt(0)
        return answer
    }
}
