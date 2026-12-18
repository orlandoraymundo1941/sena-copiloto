package com.copiloto.sena

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.delay

/**
 * Abre el canal de voz Bluetooth (perfil HFP/SCO) hacia el Sena SF2 para que
 * el micrófono del casco se use para escuchar y la voz sintetizada salga por sus bocinas.
 * Si no hay casco conectado, todo funciona igual con el micrófono y la bocina del teléfono.
 */
object BluetoothAudio {

    suspend fun <T> withHeadset(ctx: Context, block: suspend () -> T): T {
        val am = ctx.getSystemService(AudioManager::class.java)
        val opened = open(am)
        try {
            if (opened) delay(500) // el SF2 tarda un momento en abrir el enlace SCO
            return block()
        } finally {
            if (opened) close(am)
        }
    }

    fun headsetConnected(ctx: Context): Boolean {
        val am = ctx.getSystemService(AudioManager::class.java)
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
    }

    private fun open(am: AudioManager): Boolean {
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sco = am.availableCommunicationDevices
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            if (sco == null) { am.mode = AudioManager.MODE_NORMAL; false }
            else am.setCommunicationDevice(sco)
        } else {
            @Suppress("DEPRECATION")
            if (!am.isBluetoothScoAvailableOffCall) { am.mode = AudioManager.MODE_NORMAL; return false }
            @Suppress("DEPRECATION") am.startBluetoothSco()
            @Suppress("DEPRECATION") am.isBluetoothScoOn = true
            true
        }
    }

    private fun close(am: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.clearCommunicationDevice()
        } else {
            @Suppress("DEPRECATION") am.isBluetoothScoOn = false
            @Suppress("DEPRECATION") am.stopBluetoothSco()
        }
        am.mode = AudioManager.MODE_NORMAL
    }
}
