package com.copiloto.sena

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/** Hablar (TTS) y escuchar (reconocimiento de voz) a través del casco. */
object VoiceIO {
    /** Evita que el asistente y un pedido de Uber usen el casco al mismo tiempo. */
    val lock = Mutex()

    private var tts: TextToSpeech? = null
    private val ttsReady = CompletableDeferred<Boolean>()

    fun init(ctx: Context) {
        if (tts != null) return
        tts = TextToSpeech(ctx.applicationContext) { status ->
            val ok = status == TextToSpeech.SUCCESS
            if (ok) {
                tts?.language = Locale.forLanguageTag(Settings.language)
                // Uso "comunicación" para que la voz salga por el canal SCO del casco.
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
            }
            ttsReady.complete(ok)
        }
    }

    suspend fun speak(text: String) {
        if (!ttsReady.await()) return
        val engine = tts ?: return
        val id = UUID.randomUUID().toString()
        suspendCancellableCoroutine { cont ->
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(Unit) }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(Unit) }
            })
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
            cont.invokeOnCancellation { engine.stop() }
        }
    }

    /** Pitido corto: "ya te estoy escuchando". */
    suspend fun beep() {
        val tone = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 80)
        tone.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
        delay(200)
        tone.release()
    }

    /** Escucha una frase. Devuelve null si no se entendió nada o se acabó el tiempo. */
    suspend fun listen(ctx: Context, timeoutMs: Long): String? = withContext(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) return@withContext null
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val sr = SpeechRecognizer.createSpeechRecognizer(ctx)
                var destroyed = false
                fun finish(result: String?) {
                    if (cont.isActive) cont.resume(result)
                    if (!destroyed) { destroyed = true; sr.destroy() }
                }
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onResults(results: Bundle?) {
                        finish(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                    }
                    override fun onError(error: Int) = finish(null)
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                cont.invokeOnCancellation {
                    // withTimeoutOrNull cancela aquí, ya en el hilo principal
                    if (!destroyed) { destroyed = true; sr.cancel(); sr.destroy() }
                }
                sr.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Settings.language)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                })
            }
        }
    }
}
