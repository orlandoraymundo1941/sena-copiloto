package com.copiloto.sena.uber

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Notification
import android.graphics.Path
import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.copiloto.sena.BluetoothAudio
import com.copiloto.sena.CascoService
import com.copiloto.sena.Settings
import com.copiloto.sena.VoiceIO
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Lee las ofertas de pedidos en la app Uber Driver (la que usan también los repartidores
 * de Uber Eats), te las dice en el casco y, solo si respondes "acepta", toca el botón
 * Aceptar por ti. Es el mismo mecanismo que usa Voice Access de Google.
 *
 * Nunca acepta nada por su cuenta: sin un "acepta" claro, no toca la pantalla.
 */
class UberOfferService : AccessibilityService() {

    private val scope = MainScope()
    private var handling = false
    private var lastKey: String? = null
    private var lastDoneAt = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!Settings.uberEnabled || handling) return
        if (event.packageName?.toString() != UBER_PKG) return

        // Si la oferta llega como notificación (Uber en segundo plano), abro Uber
        // para que aparezca la pantalla de la oferta y la lea el flujo normal.
        if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            val n = event.parcelableData as? Notification ?: return
            runCatching { n.contentIntent?.send() }
            return
        }

        val root = rootInActiveWindow ?: return
        val texts = mutableListOf<String>().also { collectTexts(root, it) }
        if (findAcceptNode(root) == null) return
        val offer = OfferParser.parse(texts) ?: return

        val now = System.currentTimeMillis()
        if (offer.key == lastKey || now - lastDoneAt < 5_000) return
        lastKey = offer.key
        if (DEBUG) Log.d(TAG, "Oferta detectada: $texts")

        handling = true
        scope.launch {
            try { handleOffer(offer) } finally {
                handling = false
                lastDoneAt = System.currentTimeMillis()
            }
        }
    }

    private suspend fun handleOffer(offer: OfferParser.Offer) {
        if (!CascoService.running) {
            Log.w(TAG, "El servicio del casco está apagado: no se puede usar el micrófono")
            return
        }
        VoiceIO.lock.withLock {
            BluetoothAudio.withHeadset(this) {
                VoiceIO.speak(offer.toSpeech() + " ¿Aceptas?")
                VoiceIO.beep()
                val heard = VoiceIO.listen(this, Settings.uberListenMs)
                when (Decision.of(heard)) {
                    Decision.ACCEPT -> {
                        val ok = pressAccept()
                        VoiceIO.speak(if (ok) "Aceptado." else "La oferta ya no está o no pude aceptarla.")
                    }
                    Decision.REJECT -> VoiceIO.speak("Va, la dejo pasar.")
                    Decision.UNKNOWN -> VoiceIO.speak("No te entendí. Acéptala en la pantalla si la quieres.")
                }
            }
        }
    }

    /** Toca (o desliza, si Uber pide deslizar) el control de aceptar de la oferta visible. */
    private suspend fun pressAccept(): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findAcceptNode(root) ?: return false
        val r = Rect().also { node.getBoundsInScreen(it) }
        if (r.isEmpty) return false

        val label = labelOf(node)
        val path = Path()
        val duration: Long
        if (SLIDE_WORDS.any { label.contains(it) }) {
            path.moveTo(r.left + r.width() * 0.1f, r.exactCenterY())
            path.lineTo(r.right - r.width() * 0.1f, r.exactCenterY())
            duration = 400
        } else {
            path.moveTo(r.exactCenterX(), r.exactCenterY())
            duration = 60
        }
        if (gesture(path, duration)) return true

        // Si el gesto no se pudo hacer, pido el clic directamente al botón.
        var n: AccessibilityNodeInfo? = node
        while (n != null && !n.isClickable) n = n.parent
        return n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private suspend fun gesture(path: Path, duration: Long): Boolean = suspendCancellableCoroutine { cont ->
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        val sent = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { if (cont.isActive) cont.resume(true) }
            override fun onCancelled(d: GestureDescription?) { if (cont.isActive) cont.resume(false) }
        }, null)
        if (!sent && cont.isActive) cont.resume(false)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private enum class Decision {
        ACCEPT, REJECT, UNKNOWN;

        companion object {
            private val yes = setOf("acepta", "aceptar", "acepto", "aceptala", "aceptarla", "si", "sí", "dale", "va", "ok", "okay", "yes", "accept", "tómala", "tomala", "órale", "orale")
            private val no = setOf("no", "rechaza", "rechazar", "rechazala", "paso", "nel", "siguiente", "deja", "déjala", "dejala", "next")

            fun of(heard: String?): Decision {
                val words = heard?.lowercase(Locale.ROOT)?.split(Regex("[^\\p{L}]+"))?.filter { it.isNotBlank() }
                    ?: return UNKNOWN
                if (words.any { it in no }) return REJECT // "no la aceptes" debe ser NO
                if (words.any { it in yes }) return ACCEPT
                return UNKNOWN
            }
        }
    }

    companion object {
        const val UBER_PKG = "com.ubercab.driver"
        private const val TAG = "UberOffer"
        private const val DEBUG = true

        private val ACCEPT_WORDS = listOf("aceptar", "accept", "toca para aceptar", "tap to accept", "desliza para aceptar", "slide to accept")
        private val SLIDE_WORDS = listOf("desliza", "slide", "swipe")

        fun isAcceptLabel(text: String): Boolean {
            val t = text.trim().lowercase(Locale.ROOT)
            return t.length <= 30 && ACCEPT_WORDS.any { t.startsWith(it) || t == it }
        }

        private fun labelOf(n: AccessibilityNodeInfo): String =
            (n.text ?: n.contentDescription ?: "").toString().lowercase(Locale.ROOT)

        private fun collectTexts(n: AccessibilityNodeInfo, out: MutableList<String>) {
            n.text?.toString()?.takeIf { it.isNotBlank() }?.let(out::add)
            n.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(out::add)
            for (i in 0 until n.childCount) n.getChild(i)?.let { collectTexts(it, out) }
        }

        private fun findAcceptNode(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (n.isVisibleToUser && isAcceptLabel(labelOf(n))) return n
            for (i in 0 until n.childCount) {
                n.getChild(i)?.let { c -> findAcceptNode(c)?.let { return it } }
            }
            return null
        }
    }
}
