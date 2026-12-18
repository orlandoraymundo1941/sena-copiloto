package com.copiloto.sena.uber

/**
 * Saca de los textos de la pantalla de oferta de Uber lo que importa para decidir:
 * cuánto pagan, distancia, tiempo y (si se puede) el restaurante.
 *
 * Uber cambia su app seguido. Si un día deja de anunciar bien, activa el registro
 * (ver README: "Ajustar a tu versión de Uber") y ajusta estas expresiones.
 */
object OfferParser {

    data class Offer(
        val amount: String,
        val distance: String?,
        val minutes: String?,
        val place: String?,
    ) {
        /** Identifica la oferta sin depender del contador regresivo que cambia cada segundo. */
        val key: String get() = listOf(amount, distance, place).joinToString("|")

        fun toSpeech(): String = buildString {
            append("Pedido nuevo. ")
            append("Pagan ${amount.replace("MX$", "$")}. ")
            distance?.let { append("${spoken(it)}. ") }
            minutes?.let { append("${spoken(it)}. ") }
            place?.let { append("$it. ") }
        }

        private fun spoken(s: String) = s
            .replace(Regex("(?i)\\bkm\\b"), "kilómetros")
            .replace(Regex("(?i)\\bmi\\b"), "millas")
            .replace(Regex("(?i)\\bmins?\\b"), "minutos")
    }

    private val amountRe = Regex("""(MX\$|US\$|R\$|S/|\$|€)\s?\d{1,4}(?:[.,]\d{1,2})?|\d{1,4}(?:[.,]\d{1,2})?\s?(?:MXN|pesos)""")
    private val distanceRe = Regex("""\d+(?:[.,]\d+)?\s?(?:km|mi|millas)\b""", RegexOption.IGNORE_CASE)
    private val minutesRe = Regex("""\d+\s?(?:min|mins|minutos)\b""", RegexOption.IGNORE_CASE)

    fun parse(texts: List<String>): Offer? {
        val joined = texts.joinToString("  ")
        val amount = amountRe.find(joined)?.value ?: return null
        val distance = distanceRe.find(joined)?.value
        val minutes = minutesRe.find(joined)?.value
        val place = texts.firstOrNull { t ->
            t.length in 3..40 &&
                !amountRe.containsMatchIn(t) && !distanceRe.containsMatchIn(t) && !minutesRe.containsMatchIn(t) &&
                !UberOfferService.isAcceptLabel(t) &&
                t.any { it.isLetter() } &&
                IGNORED.none { t.lowercase().contains(it) }
        }
        return Offer(amount, distance, minutes, place)
    }

    /** Textos de la pantalla que no son el restaurante. */
    private val IGNORED = listOf(
        "entrega", "delivery", "uber", "eats", "incluye", "includes", "propina", "tip", "estimad", "estimate",
        "rechazar", "decline", "pedido", "order", "viaje", "trip", "exclusivo", "exclusive",
    )
}
