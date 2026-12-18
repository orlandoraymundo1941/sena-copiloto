package com.copiloto.sena

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.copiloto.sena.ai.Provider

/** Pantalla de ajustes: claves de API, IA por defecto, modo repartidor y permisos. */
class MainActivity : ComponentActivity() {

    private val askPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }

    private lateinit var status: TextView
    private lateinit var serviceSwitch: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }
        setContentView(ScrollView(this).apply { addView(col) })

        fun title(t: String) = col.addView(TextView(this).apply { text = t; textSize = 18f; setPadding(0, 32, 0, 8) })
        fun field(hint: String, value: String, secret: Boolean = false) = EditText(this).apply {
            this.hint = hint; setText(value)
            if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            col.addView(this)
        }
        fun button(t: String, onClick: () -> Unit) = col.addView(Button(this).apply { text = t; setOnClickListener { onClick() } })

        status = TextView(this).also(col::addView)

        title("Claves de API")
        val claudeKey = field("Clave de Claude (console.anthropic.com)", Settings.claudeKey, true)
        val openaiKey = field("Clave de ChatGPT (platform.openai.com)", Settings.openaiKey, true)
        val geminiKey = field("Clave de Gemini (aistudio.google.com)", Settings.geminiKey, true)

        title("Modelos")
        val claudeModel = field("Modelo Claude", Settings.claudeModel)
        val openaiModel = field("Modelo ChatGPT", Settings.openaiModel)
        val geminiModel = field("Modelo Gemini", Settings.geminiModel)
        val language = field("Idioma de voz (es-MX, es-ES, es-US…)", Settings.language)

        title("IA cuando no dices un nombre")
        val group = RadioGroup(this).also(col::addView)
        Provider.entries.filter { it != Provider.ALEXA }.forEach { p ->
            group.addView(RadioButton(this).apply {
                id = View.generateViewId(); text = p.label; tag = p
                isChecked = p == Settings.defaultProvider
            })
        }

        button("Guardar") {
            Settings.claudeKey = claudeKey.text.toString()
            Settings.openaiKey = openaiKey.text.toString()
            Settings.geminiKey = geminiKey.text.toString()
            Settings.claudeModel = claudeModel.text.toString()
            Settings.openaiModel = openaiModel.text.toString()
            Settings.geminiModel = geminiModel.text.toString()
            Settings.language = language.text.toString()
            (group.findViewById<RadioButton>(group.checkedRadioButtonId)?.tag as? Provider)
                ?.let { Settings.defaultProvider = it }
            Toast.makeText(this, "Guardado", Toast.LENGTH_SHORT).show()
        }

        title("Modo repartidor (Uber)")
        col.addView(Switch(this).apply {
            text = "Anunciar pedidos de Uber en el casco"
            isChecked = Settings.uberEnabled
            setOnCheckedChangeListener { _, on -> Settings.uberEnabled = on; refresh() }
        })
        serviceSwitch = Switch(this).apply {
            text = "Servicio del casco encendido (necesario para escuchar tu respuesta)"
            setOnCheckedChangeListener { _, on ->
                val micOk = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (on && !micOk) {
                    Toast.makeText(this@MainActivity, "Primero da el permiso de micrófono", Toast.LENGTH_LONG).show()
                    isChecked = false
                    return@setOnCheckedChangeListener
                }
                if (on && !CascoService.running) CascoService.start(this@MainActivity)
                if (!on && CascoService.running) CascoService.stop(this@MainActivity)
            }
            col.addView(this)
        }
        button("Abrir ajustes de accesibilidad (activar \"Sena Copiloto: pedidos Uber\")") {
            startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        title("Probar")
        button("Dar permisos de micrófono, Bluetooth y notificaciones") {
            askPermissions.launch(arrayOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.POST_NOTIFICATIONS,
            ))
        }
        button("Probar el asistente ahora (como si presionaras el botón del casco)") {
            startActivity(Intent(this, VoiceCommandActivity::class.java))
        }
        button("Elegir esta app como asistente de voz del teléfono") {
            startActivity(Intent(AndroidSettings.ACTION_VOICE_INPUT_SETTINGS))
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        serviceSwitch.isChecked = CascoService.running
        val casco = if (BluetoothAudio.headsetConnected(this)) "conectado" else "no detectado"
        status.text = "Casco Bluetooth: $casco\nModo repartidor: ${if (Settings.uberEnabled) "activo" else "apagado"}"
    }
}
