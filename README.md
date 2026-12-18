# Sena Copiloto

App Android para usar con el intercomunicador **Sena SF2** en moto:

- **Asistente de voz con varias IA**: presionas el botón del casco, dices
  *"Claude, …"*, *"ChatGPT, …"* o *"Gemini, …"* y la respuesta se oye en el casco.
  *"Alexa, …"* abre la app de Alexa.
- **Pedidos de Uber (repartidor)**: cuando llega una oferta, te la lee en el casco
  ("Pedido nuevo. Pagan $65.40. 4.2 kilómetros. 18 minutos. Tacos El Güero. ¿Aceptas?").
  Si dices **"acepta"**, toca el botón Aceptar por ti; si dices "no", la deja pasar.
- **Pixel Watch**: está planeado para después (ver al final).

---

## 1. Análisis del Sena SF2 ("ingeniería inversa")

El SF2 **no necesita que lo modifiquemos**. Es un auricular Bluetooth estándar y todo
lo inteligente se hace en el teléfono. Lo que importa saber de él:

| Qué | Cómo lo usa la app |
|---|---|
| Perfil **HFP/HSP** (manos libres) | Micrófono del casco + voz hacia el casco (canal SCO). La app lo abre con `BluetoothAudio.withHeadset`. |
| Botón de teléfono → comando HFP **`AT+BVRA=1`** (activar asistente de voz) | Android lo convierte en la acción `VOICE_COMMAND`, y esa acción abre `VoiceCommandActivity`. |
| Perfil **A2DP / AVRCP** (música y botones de reproducción) | Por ahora no se usa. Sirve para una mejora futura: atrapar play/pausa. |
| Firmware | Es cerrado y se actualiza con la app de Sena. **No lo reflashees**: puedes dejar el casco inservible y no hace falta. |

### Ver qué envía tu casco al presionar cada botón

Esta es la parte útil de la ingeniería inversa: averiguar qué combinación de botones de tu
SF2 manda el `AT+BVRA` (en la mayoría de los Sena es un toque al botón de teléfono, pero
compruébalo en tu modelo):

1. En el teléfono: **Ajustes → Opciones de desarrollador → Habilitar registro de Bluetooth HCI snoop**.
2. Apaga y vuelve a encender el Bluetooth y conecta el casco.
3. Presiona cada botón o combinación del casco, uno a la vez, y anota el orden.
4. Genera un informe de errores (`adb bugreport`) y saca el archivo `btsnoop_hci.log`.
5. Ábrelo en **Wireshark**, filtra con `btrfcomm`
   y busca los comandos `AT+BVRA`, `AT+VGS` (volumen) y `AT+CHUP`/`ATA` (colgar/contestar).
   Así sabrás qué botón dispara cada cosa.

---

## 2. Cómo funciona

```
 [Botón del SF2] --AT+BVRA--> Android --VOICE_COMMAND--> VoiceCommandActivity
                                                          |  pitido, escucha (micrófono del casco)
                                                          v
                                AiRouter: "Claude…" / "ChatGPT…" / "Gemini…" / "Alexa…"
                                                          |
                                     API de Anthropic / OpenAI / Google
                                                          v
                                        TextToSpeech  -->  bocinas del casco

 [App Uber Driver muestra oferta] --> UberOfferService (accesibilidad)
        lee la pantalla --> OfferParser --> la dice en el casco --> escucha "acepta"/"no"
        "acepta" --> toca (o desliza) el botón Aceptar
```

Archivos principales (`app/src/main/java/com/copiloto/sena/`):

- `VoiceCommandActivity.kt`: la conversación al presionar el botón del casco.
- `ai/AiRouter.kt`: elige la IA según la primera palabra y guarda un poco de contexto.
- `ai/AiClients.kt`: llamadas a Claude, ChatGPT y Gemini.
- `BluetoothAudio.kt` y `VoiceIO.kt`: audio por el casco, voz y reconocimiento.
- `uber/UberOfferService.kt` y `uber/OfferParser.kt`: pedidos de Uber.
- `CascoService.kt`: servicio en primer plano que permite usar el micrófono con la app de Uber delante.

---

## 3. Instalación

1. Abre la carpeta `sena-copiloto` en **Android Studio**, conecta el teléfono por USB y pulsa ▶ Run.
2. En la app: **Dar permisos** (micrófono, Bluetooth, notificaciones).
3. Pega tus claves de API y pulsa **Guardar**:
   - Claude: <https://console.anthropic.com>
   - ChatGPT: <https://platform.openai.com/api-keys>
   - Gemini: <https://aistudio.google.com/apikey>

   Los nombres de modelo se pueden cambiar. Los de fábrica son modelos rápidos;
   revisa en la página de cada proveedor que sigan vigentes.
4. Haz que el botón del casco abra esta app:
   - Pulsa **Elegir esta app como asistente de voz** o, la primera vez que presiones el
     botón del casco, elige **Sena Copiloto → Siempre**.
   - Si antes se abría Google/Gemini: Ajustes → Apps → Google → **Abrir de forma
     predeterminada → Borrar valores predeterminados**, y vuelve a presionar el botón.
5. Pruébalo con **Probar el asistente ahora**.

### Modo repartidor (Uber)

1. Activa **Anunciar pedidos de Uber en el casco**.
2. Activa **Servicio del casco encendido**: verás una notificación "Copiloto activo".
3. Pulsa **Abrir ajustes de accesibilidad** y activa **Sena Copiloto: pedidos Uber**.
4. Lleva el teléfono en el soporte **con la pantalla encendida y desbloqueada**
   (Android no permite tocar la pantalla si está bloqueada).

---

## 4. Uso

| Dices (tras el pitido) | Pasa |
|---|---|
| "Claude, ¿qué tan lejos está el centro?" | Responde Claude |
| "ChatGPT, dame una frase motivadora" | Responde ChatGPT |
| "Gemini, ¿va a llover hoy?" | Responde Gemini |
| "¿Qué hora cierra Walmart?" (sin nombre) | Responde la IA por defecto |
| "Alexa, …" | Se abre la app de Alexa |
| Oferta de Uber → "acepta", "sí", "dale", "órale" | Toca Aceptar |
| Oferta de Uber → "no", "paso", "rechaza", "nel" | No hace nada |
| Silencio o algo no reconocido | No toca nada y te avisa |

La conversación con cada IA recuerda los últimos turnos. Después de 5 minutos sin hablar
empieza una nueva.

---

## 5. Uber: riesgos y ajustes

**Lee esto antes de usarlo con tu cuenta real.**

- Uber **no tiene una API** para que un repartidor acepte pedidos. La app lee la pantalla
  con el servicio de accesibilidad de Android y toca el botón, igual que Voice Access de Google.
- Los términos de Uber prohíben apps de terceros que interactúen con la app de
  conductor, y **se han desactivado cuentas** por usar auto-aceptadores. Uber puede ver
  qué servicios de accesibilidad tienes activos. La forma del toque no cambia eso, y
  esta app **no intenta esconderse** de Uber. Úsala sabiendo que tu cuenta corre ese riesgo.
- Para reducir el riesgo y por seguridad, **nunca acepta sin tu "acepta"**: no hay
  modo automático.
- Si no quieres arriesgar la cuenta, deja apagado el servicio de accesibilidad. La alternativa
  oficial es **Voice Access** de Google ("toca Aceptar"), aunque no te lee la oferta.

### Ajustar a tu versión de Uber

Uber cambia su pantalla seguido. Si la app no detecta o no anuncia bien las ofertas:

1. Conecta el teléfono a Android Studio y abre **Logcat** filtrando por `UberOffer`.
2. Cuando llegue una oferta verás `Oferta detectada: [textos de la pantalla]`.
3. Ajusta `ACCEPT_WORDS` en `UberOfferService.kt` (el texto del botón) y las expresiones
   de `OfferParser.kt` (moneda, km/mi, minutos) a lo que veas ahí.

---

## 6. Limitaciones conocidas

- **Alexa**: Amazon no ofrece una API sencilla para mandarle preguntas a Alexa (el
  *Alexa Voice Service* es para fabricantes de dispositivos y requiere registrar un producto).
  Por eso "Alexa, …" abre la app de Alexa.
- **iPhone**: no es compatible. iOS no deja leer ni tocar otras apps.
- **Estado del código**: compila (verificado contra las clases de Android, sin el SDK
  completo) y el lector de ofertas y el enrutado se probaron con frases de ejemplo. **Falta
  probarlo en un teléfono real con el SF2 y la app de Uber**: es probable que haya que
  ajustar los textos de Uber (sección 5) y el tiempo de apertura del audio del casco
  (`delay(500)` en `BluetoothAudio.kt`).

---

## 7. Próximo: Pixel Watch

Plan para una segunda etapa, sin código todavía:

1. Añadir un módulo **Wear OS** (`wear/`) al proyecto.
2. Cuando llegue una oferta, el teléfono la envía al reloj con la **Wearable Data Layer API**
   (`MessageClient`). El reloj vibra y muestra el pago, la distancia y los botones **Aceptar / No**.
3. Lo que elijas en el reloj vuelve al teléfono, que toca Aceptar igual que con la voz.
4. Opcional: un **Tile** con ganancias del día y un acceso para preguntar a la IA desde el reloj.
