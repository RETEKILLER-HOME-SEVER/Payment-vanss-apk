package com.vanss.pay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Membaca setiap notifikasi masuk dan memasukkannya ke antrian pengiriman. */
class PvListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        Store.init(this)
        Store.listenerConnected = true
        Sender.start(this)
        KeepAliveService.start(this)
    }

    override fun onListenerDisconnected() {
        Store.listenerConnected = false
        try { requestRebind(ComponentName(this, PvListener::class.java)) } catch (_: Exception) {}
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            if (sbn == null) return
            Store.init(this)
            Sender.start(this)
            val pkg = sbn.packageName ?: return
            if (pkg == packageName) return
            Store.markSeen(pkg)
            if (!Store.isMonitored(pkg)) return

            val n = sbn.notification ?: return
            if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
            val ex = n.extras
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
            val big = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            val txt = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
            val text = if (!big.isNullOrBlank()) big else txt
            if (title.isBlank() && text.isBlank()) return

            val e = Entry(
                id = sbn.key + "|" + sbn.postTime,
                pkg = pkg, title = title, text = text,
                postedAt = sbn.postTime, status = "queued",
            )
            if (Store.enqueue(e)) Sender.kick()
        } catch (_: Exception) {}
    }
}

/** Notifikasi tetap supaya HP tidak mematikan proses. */
class KeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("pv_keep", "Layanan PAY VANSS", NotificationManager.IMPORTANCE_LOW))
        }
        val open = android.app.PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notif = NotificationCompat.Builder(this, "pv_keep")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("PAY VANSS aktif")
            .setContentText("Memantau notifikasi DANA Bisnis")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(7701, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(7701, notif)
            }
        } catch (_: Exception) {}
        Sender.start(this)
        return START_STICKY
    }

    companion object {
        fun start(ctx: Context) {
            try { ContextCompat.startForegroundService(ctx, Intent(ctx, KeepAliveService::class.java)) } catch (_: Exception) {}
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Store.init(context)
        Sender.start(context)
        KeepAliveService.start(context)
    }
}

/** Pemeriksa berkala: sambungkan ulang listener & beri peringatan bila izin dicabut. */
class WatchdogWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        Store.init(c)
        val enabled = NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)
        if (enabled) {
            try { NotificationListenerService.requestRebind(ComponentName(c, PvListener::class.java)) } catch (_: Exception) {}
            Sender.start(c)
            KeepAliveService.start(c)
        } else {
            warn(c)
        }
        return Result.success()
    }

    private fun warn(c: Context) {
        try {
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel("pv_warn", "Peringatan PAY VANSS", NotificationManager.IMPORTANCE_HIGH))
            }
            val open = android.app.PendingIntent.getActivity(
                c, 1, Intent(c, MainActivity::class.java),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(c, "pv_warn")
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle("⚠️ Akses notifikasi terputus")
                .setContentText("Ketuk untuk memperbaiki — pembayaran tidak terbaca")
                .setContentIntent(open).setAutoCancel(true).build()
            nm.notify(7702, n)
        } catch (_: Exception) {}
    }
}

class PvApp : android.app.Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        try {
            val req = PeriodicWorkRequestBuilder<WatchdogWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(this).enqueueUniquePeriodicWork("pv_watchdog", ExistingPeriodicWorkPolicy.KEEP, req)
        } catch (_: Exception) {}
    }
}
