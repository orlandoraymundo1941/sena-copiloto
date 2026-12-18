package com.copiloto.sena

import android.content.Context
import android.content.SharedPreferences
import com.copiloto.sena.ai.Provider

/** Ajustes guardados en el teléfono. Las claves de API se quedan solo en este dispositivo. */
object Settings {
    private lateinit var prefs: SharedPreferences

    fun init(ctx: Context) {
        if (!::prefs.isInitialized) {
            prefs = ctx.applicationContext.getSharedPreferences("copiloto", Context.MODE_PRIVATE)
        }
    }

    private fun str(key: String, def: String) = prefs.getString(key, def) ?: def
    private fun put(key: String, v: String) = prefs.edit().putString(key, v.trim()).apply()

    var claudeKey: String get() = str("claude_key", ""); set(v) = put("claude_key", v)
    var openaiKey: String get() = str("openai_key", ""); set(v) = put("openai_key", v)
    var geminiKey: String get() = str("gemini_key", ""); set(v) = put("gemini_key", v)

    // Modelos por defecto: rápidos y baratos, porque las respuestas son habladas y cortas.
    var claudeModel: String get() = str("claude_model", "claude-haiku-5-5"); set(v) = put("claude_model", v)
    var openaiModel: String get() = str("openai_model", "gpt-5-mini"); set(v) = put("openai_model", v)
    var geminiModel: String get() = str("gemini_model", "gemini-2.5-flash"); set(v) = put("gemini_model", v)

    /** Idioma del reconocimiento de voz, p. ej. es-MX, es-ES, es-US. */
    var language: String get() = str("language", "es-MX"); set(v) = put("language", v)

    var defaultProvider: Provider
        get() = runCatching { Provider.valueOf(str("default_provider", Provider.CLAUDE.name)) }
            .getOrDefault(Provider.CLAUDE)
        set(v) = put("default_provider", v.name)

    var uberEnabled: Boolean
        get() = prefs.getBoolean("uber_enabled", false)
        set(v) = prefs.edit().putBoolean("uber_enabled", v).apply()

    /** Cuánto tiempo escucha tu respuesta ("acepta" / "no") tras anunciar un pedido. */
    var uberListenMs: Long
        get() = prefs.getLong("uber_listen_ms", 6000)
        set(v) = prefs.edit().putLong("uber_listen_ms", v).apply()
}
