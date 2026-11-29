package com.vanss.pay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** Satu antrian berurutan: kirim, kalau gagal jaringan coba lagi dengan jeda bertahap. */
object Sender {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val signal = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var started = false
    private val backoff = longArrayOf(5, 10, 30, 60, 300)

    fun start(ctx: Context) {
        Store.init(ctx)
        if (started) return
        started = true
        val app = ctx.applicationContext
        scope.launch { loop(app) }
        kick()
    }

    fun kick() { signal.trySend(Unit) }

    private suspend fun loop(app: Context) {
        while (true) {
            val e = Store.nextQueued()
            if (e == null) {
                withTimeoutOrNull(30_000) { signal.receive() }
                continue
            }
            if (!Store.configured) {
                Store.setError("Alamat server / kunci belum diisi")
                withTimeoutOrNull(10_000) { signal.receive() }
                continue
            }
            val body = JSONObject().apply {
                put("id", e.id); put("package", e.pkg); put("title", e.title)
                put("text", e.text); put("postedAt", e.postedAt)
            }.toString()
            val r = Api.post("/api/payvanss/notify", body)
            when {
                r.code in 200..299 -> {
                    Store.setNeedsFix(false)
                    handleOk(app, e, r.body)
                }
                r.code == 401 -> {
                    // kunci salah / jam tidak sinkron: jangan diulang terus
                    val why = try { JSONObject(r.body).optString("message") } catch (_: Exception) { "" }
                    Store.update(e.id) { it.status = "failed"; it.response = "401 $why" }
                    Store.setNeedsFix(true, if (why.isBlank()) "Kunci rahasia ditolak server" else why)
                }
                r.code == 400 || r.code == 413 -> {
                    Store.update(e.id) { it.status = "failed"; it.response = "HTTP ${r.code}" }
                }
                else -> {
                    // jaringan putus / 5xx -> simpan & coba lagi
                    val n = e.attempts
                    Store.update(e.id) { it.attempts = n + 1; it.response = r.error ?: "HTTP ${r.code}" }
                    Store.setError(r.error ?: "Server membalas HTTP ${r.code}")
                    val wait = backoff[minOf(n, backoff.size - 1)] * 1000
                    withTimeoutOrNull(wait) { signal.receive() }
                    // entri > 24 jam: menyerah
                    if (System.currentTimeMillis() - e.postedAt > 24L * 3600 * 1000) {
                        Store.update(e.id) { it.status = "failed"; it.response = "kedaluwarsa (24 jam)" }
                    }
                }
            }
        }
    }

    private fun handleOk(app: Context, e: Entry, raw: String) {
        var status = "nomatch"; var nominal = 0L; var orderId = ""
        try {
            val j = JSONObject(raw)
            nominal = j.optLong("nominal", 0)
            orderId = j.optString("orderId")
            status = when {
                j.optBoolean("duplicate") -> "dup"
                j.optBoolean("matched") -> "match"
                j.optBoolean("ignored") -> "ignored"
                else -> "nomatch"
            }
        } catch (_: Exception) {}
        Store.update(e.id) {
            it.status = status; it.nominal = nominal
            it.response = if (orderId.isNotBlank()) orderId else raw.take(120)
        }
        Store.setError("")
        if (status == "match") notifyMatch(app, nominal)
    }

    private fun notifyMatch(app: Context, nominal: Long) {
        try {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel("pv_match", "Pembayaran cocok", NotificationManager.IMPORTANCE_HIGH))
            }
            val n = NotificationCompat.Builder(app, "pv_match")
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("✅ Pembayaran cocok")
                .setContentText("Rp ${"%,d".format(nominal).replace(',', '.')} — panel diproses")
                .setAutoCancel(true).build()
            nm.notify((System.currentTimeMillis() % 100000).toInt(), n)
            if (Store.vibrate) {
                val v = app.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE))
                else @Suppress("DEPRECATION") v.vibrate(250)
            }
        } catch (_: Exception) {}
    }
}
