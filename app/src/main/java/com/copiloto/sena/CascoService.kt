package com.copiloto.sena

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/**
 * Servicio en primer plano con tipo "micrófono". Android solo deja usar el micrófono
 * desde segundo plano (cuando llega un pedido de Uber con la pantalla en la app de Uber)
 * si la app tiene un servicio así en marcha. Se enciende desde la pantalla principal.
 */
class CascoService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CopilotoApp.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Copiloto activo")
            .setContentText("Escuchando pedidos de Uber y el botón del casco")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        running = true
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 1
        @Volatile var running = false
            private set

        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, CascoService::class.java))
        fun stop(ctx: Context) = ctx.stopService(Intent(ctx, CascoService::class.java))
    }
}
