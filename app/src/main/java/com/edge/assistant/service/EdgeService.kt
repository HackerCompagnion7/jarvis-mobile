package com.edge.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.edge.assistant.MainActivity
import com.edge.assistant.overlay.OverlayManager
import com.edge.assistant.speech.SpeechEngine
import com.edge.assistant.speech.WakeWordEngine

class EdgeService : Service() {
    
    private var overlayManager: OverlayManager? = null

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "EdgeService running initialisation routines.")
        
        // Setup notification channel and start foreground immediately
        startForegroundServiceNotification()

        // Initialise Speech loop components
        SpeechEngine.init(this)
        
        // Spawn active UI overlay bubble
        overlayManager = OverlayManager(this).apply {
            showBubble()
        }

        // Engage continuous wake word listeners
        WakeWordEngine.start(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "EdgeService started or re-invoked.")
        return START_STICKY
    }

    private fun startForegroundServiceNotification() {
        val channelId = "edge_assistant_channel"
        val channelName = "Edge Assistant Background Services"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                channelName,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Runs the floating orb and hotword listeners for automated AI control."
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }

        // Intent to return back to MainActivity dashboard
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Edge Assistant")
            .setContentText("Listening continuous for 'Edge' hotword triggers.")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    override fun onDestroy() {
        Log.i(TAG, "EdgeService tearing down overlay bindings.")
        
        // Release wake words and overlays safely
        WakeWordEngine.stop()
        overlayManager?.removeAll()
        overlayManager = null
        SpeechEngine.destroy()
        
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    companion object {
        private const val TAG = "EdgeService"
        private const val NOTIFICATION_ID = 4004
    }
}
