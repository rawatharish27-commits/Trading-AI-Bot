package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class TradingBackgroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var notificationLoopJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            TradingEngineHost.get(applicationContext).setBackgroundServiceRunning(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val host = TradingEngineHost.get(applicationContext)
        host.setBackgroundServiceRunning(true)

        val initialNotification = buildNotification(
            title = "AgentTrade 96-Agent NSE Engine Active",
            body = "Syncing NSE live ticks & Angel One SmartStream..."
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        notificationLoopJob?.cancel()
        notificationLoopJob = serviceScope.launch {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            while (isActive) {
                val snap = host.pipelineSnapshot.value
                val authText = if (host.brokerProfile.value.isAuthenticated) {
                    "Angel One LIVE · Equity ₹${String.format(Locale.US, "%,.0f", host.brokerFunds.value.netEquity)}"
                } else {
                    "NSE Live Paper Sandbox"
                }
                val title = "${snap.activeSymbol} · Acc ${snap.stats.accuracyLevel}% · ${snap.stats.paperOrders} orders"
                val body = "$authText · MTM ₹${String.format(Locale.US, "%.2f", snap.stats.totalPaperPnlInr)}"
                nm.notify(NOTIFICATION_ID, buildNotification(title, body))
                delay(5000L)
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        notificationLoopJob?.cancel()
        serviceScope.cancel()
        TradingEngineHost.get(applicationContext).setBackgroundServiceRunning(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AgentTrade NSE Live Sync",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Angel One SmartStream, rate limiters, and 96 NSE agents active in background"
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, body: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, TradingBackgroundService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStop = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingOpen)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Sync", pendingStop)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "agenttrade_sync"
        private const val NOTIFICATION_ID = 101
        private const val ACTION_START = "com.example.action.START_TRADING_SYNC"
        private const val ACTION_STOP = "com.example.action.STOP_TRADING_SYNC"

        fun start(context: Context) {
            val intent = Intent(context, TradingBackgroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, TradingBackgroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
