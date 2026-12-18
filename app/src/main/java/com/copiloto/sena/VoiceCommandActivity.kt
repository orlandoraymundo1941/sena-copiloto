package com.copiloto.sena

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.copiloto.sena.ai.AiRouter
import com.copiloto.sena.ai.Provider
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * Se abre (invisible) cuando presionas el botón de teléfono del Sena SF2: el casco manda
 * el comando HFP "AT+BVRA=1" y Android lanza la acción VOICE_COMMAND hacia esta pantalla.
 * También se puede elegir como "asistente digital" del teléfono (acción ASSIST).
 */
class VoiceCommandActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true) // funciona aunque la pantalla esté bloqueada
        lifecycleScope.launch {
            try { converse() } finally { finish() }
        }
    }

    private suspend fun converse() = VoiceIO.lock.withLock {
        BluetoothAudio.withHeadset(this) {
            VoiceIO.beep()
            val heard = VoiceIO.listen(this, 10_000)
            if (heard.isNullOrBlank()) {
                VoiceIO.speak("No te escuché.")
                return@withHeadset
            }
            val routed = AiRouter.route(heard)
            if (routed.provider == Provider.ALEXA) {
                openAlexa()
                return@withHeadset
            }
            if (routed.question.isBlank()) {
                VoiceIO.speak("Dime qué le pregunto a ${routed.provider.label}.")
                return@withHeadset
            }
            val answer = runCatching { AiRouter.ask(routed) }
                .getOrElse { "${routed.provider.label} no respondió. ${it.message ?: ""}" }
            VoiceIO.speak(answer)
        }
    }

    private suspend fun openAlexa() {
        val intent = packageManager.getLaunchIntentForPackage(ALEXA_PKG)
        if (intent == null) {
            VoiceIO.speak("No tienes instalada la app de Alexa.")
        } else {
            VoiceIO.speak("Abriendo Alexa. Dile tu pregunta.")
            startActivity(intent)
        }
    }

    companion object {
        const val ALEXA_PKG = "com.amazon.dee.app"
    }
}
