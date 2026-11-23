package com.ibox.fire.ops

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
import com.ibox.fire.ops.data.OpsCloudApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

class OpsBotWatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            clearWatchPrefs(this)
            job?.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val notif = buildOngoing("正在监控 QQ 机器人…")
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        if (job?.isActive != true) job = scope.launch { loop() }
        return START_STICKY
    }

    private suspend fun loop() {
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        while (coroutineContext.isActive) {
            val secret = prefs.getString(KEY_SECRET, "").orEmpty()
            if (secret.isBlank()) {
                clearWatchPrefs(this)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            try {
                val st = OpsCloudApi(opsSecret = secret).botStatus().getOrNull()
                if (st != null) {
                    val prev = prefs.getBoolean(KEY_LAST_ONLINE, true)
                    val nowOnline = st.online
                    if (prev && !nowOnline) {
                        notifyOffline(st.summary)
                    }
                    prefs.edit().putBoolean(KEY_LAST_ONLINE, nowOnline).apply()
                    val nm = getSystemService(NotificationManager::class.java)
                    nm.notify(NOTIF_ID, buildOngoing(st.summary))
                }
            } catch (_: Exception) {
            }
            delay(45_000)
        }
    }

    private fun notifyOffline(summary: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CH_ALERT, "机器人掉线", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "bot")
        }
        val pi = PendingIntent.getActivity(
            this, 1, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle("QQ 机器人已离线")
            .setContentText(summary)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        nm.notify(ALERT_ID, n)
    }

    private fun buildOngoing(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CH_ONGOING, "机器人监控", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "bot")
        }
        val pi = PendingIntent.getActivity(
            this, 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle("iBox接单台·机器人监控")
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.ibox.fire.ops.STOP_BOT_WATCH"
        const val EXTRA_OPEN_TAB = "open_tab"
        const val PREFS = "ops_bot_watch"
        const val KEY_SECRET = "ops_secret"
        const val KEY_LAST_ONLINE = "last_online"
        private const val CH_ONGOING = "ops_bot_watch"
        private const val CH_ALERT = "ops_bot_alert"
        private const val NOTIF_ID = 4202
        private const val ALERT_ID = 4203

        fun clearWatchPrefs(ctx: Context) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_SECRET)
                .remove(KEY_LAST_ONLINE)
                .apply()
        }

        fun start(ctx: Context, secret: String) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_SECRET, secret).apply()
            val i = Intent(ctx, OpsBotWatchService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            clearWatchPrefs(ctx)
            val appCtx = ctx.applicationContext
            // Prefer stopService; also deliver ACTION_STOP in case the service is mid-start.
            appCtx.stopService(Intent(appCtx, OpsBotWatchService::class.java))
            val stopIntent = Intent(appCtx, OpsBotWatchService::class.java).setAction(ACTION_STOP)
            try {
                appCtx.startService(stopIntent)
            } catch (_: Exception) {
                // Service may already be gone after stopService.
            }
        }
    }
}
