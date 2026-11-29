package com.vanss.pay

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val tick = mutableIntStateOf(0)

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        tick.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        Sender.start(this)
        if (NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)) KeepAliveService.start(this)
        setContent {
            val dark = isSystemInDarkTheme()
            CompositionLocalProvider(LocalPal provides (if (dark) DarkPal else LightPal)) {
                Box(Modifier.fillMaxSize().background(LocalPal.current.bg)) {
                    Root(tick.intValue) {
                        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        tick.intValue++
    }
}

// ───────────────────────── Izin ─────────────────────────

class Perm(val notifAccess: Boolean, val postNotif: Boolean, val battery: Boolean) {
    val allOk get() = notifAccess && postNotif && battery
}

fun readPerm(c: Context): Perm {
    val access = NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)
    val post = Build.VERSION.SDK_INT < 33 ||
        c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
    val bat = pm.isIgnoringBatteryOptimizations(c.packageName)
    return Perm(access, post, bat)
}

fun startAct(c: Context, i: Intent): Boolean = try {
    c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
} catch (_: Exception) { false }

fun openAppDetails(c: Context) {
    startAct(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))
}

fun openNotifAccess(c: Context) {
    if (!startAct(c, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) openAppDetails(c)
}

fun openBattery(c: Context) {
    val ok = startAct(c, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}")))
    if (!ok) startAct(c, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
}

fun openAutostart(c: Context) {
    val targets = listOf(
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.samsung.android.lool" to "com.samsung.android.sm.ui.battery.BatteryActivity",
    )
    for ((pkg, cls) in targets) {
        if (startAct(c, Intent().setComponent(ComponentName(pkg, cls)))) return
    }
    openAppDetails(c)
}

// ───────────────────────── Root ─────────────────────────

@Composable
fun Root(tick: Int, askNotif: () -> Unit) {
    val ctx = LocalContext.current
    var onboarded by remember { mutableStateOf(Store.onboarded) }
    var showSetup by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(0) }
    val perm = remember(tick) { readPerm(ctx) }

    if (!onboarded) {
        Onboarding {
            Store.onboarded = true
            onboarded = true
            showSetup = true
        }
        return
    }
    if (showSetup) {
        SetupScreen(perm, askNotif) { showSetup = false }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> HomeScreen(perm, onSetup = { showSetup = true }, onSettings = { tab = 2 })
                1 -> LogScreen()
                else -> SettingsScreen(onSetup = { showSetup = true })
            }
        }
        TabBar(tab) { tab = it }
    }
}

@Composable
fun TabBar(sel: Int, onSel: (Int) -> Unit) {
    val p = LocalPal.current
    Column {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(p.sep))
        Row(Modifier.fillMaxWidth().background(p.card).padding(top = 8.dp, bottom = 10.dp)) {
            listOf("🏠" to "Beranda", "📋" to "Log", "⚙️" to "Pengaturan").forEachIndexed { i, (ic, label) ->
                Column(
                    Modifier.weight(1f).clickable { onSel(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Txt(ic, 22)
                    Txt(label, 11, FontWeight.Medium, if (sel == i) IosBlue else p.sub)
                }
            }
        }
    }
}

// ───────────────────────── Onboarding ─────────────────────────

@Composable
fun Onboarding(onDone: () -> Unit) {
    val p = LocalPal.current
    var page by rememberSaveable { mutableStateOf(0) }
    val pages = listOf(
        Triple("💳", "Selamat datang di PAY VANSS", "Aplikasi ini membaca notifikasi pembayaran DANA Bisnis di HP-mu."),
        Triple("🔗", "Terhubung ke bot", "Setiap notifikasi diteruskan dengan aman (HMAC-SHA256) ke server bot WhatsApp-mu."),
        Triple("⚡", "Panel langsung terkirim", "Begitu nominal cocok dengan pesanan, panel otomatis dibuat dan dikirim ke pembeli."),
    )
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Txt(pages[page].first, 72)
        Spacer(Modifier.height(24.dp))
        Txt(pages[page].second, 28, FontWeight.Bold, align = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Txt(pages[page].third, 17, color = p.sub, align = TextAlign.Center)
        Spacer(Modifier.height(36.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in pages.indices) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (i == page) IosBlue else p.sep))
            }
        }
        Spacer(Modifier.height(36.dp))
        PillButton(if (page < pages.lastIndex) "Lanjut" else "Mulai", modifier = Modifier.fillMaxWidth()) {
            if (page < pages.lastIndex) page++ else onDone()
        }
    }
}

// ───────────────────────── Persiapan izin ─────────────────────────

@Composable
fun StatusMark(ok: Boolean) {
    Txt(if (ok) "✅" else "⚠️", 20)
}

@Composable
fun SetupScreen(perm: Perm, askNotif: () -> Unit, onClose: () -> Unit) {
    val c = LocalContext.current
    val p = LocalPal.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        LargeTitle("Persiapan")
        Txt(
            "Android mewajibkan kamu menyalakan izin berikut sendiri. Ketuk \"Atur\", nyalakan, lalu kembali ke sini — status akan berubah otomatis.",
            15, color = p.sub, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        Group("Wajib") {
            Cell(
                "Akses Notifikasi", "Agar PAY VANSS bisa membaca notifikasi DANA Bisnis",
                trailing = {
                    StatusMark(perm.notifAccess)
                    if (!perm.notifAccess) { Spacer(Modifier.width(8.dp)); SmallButton("Atur") { openNotifAccess(c) } }
                },
            )
            Sep()
            Cell(
                "Izin Pemberitahuan", "Untuk notifikasi layanan & peringatan",
                trailing = {
                    StatusMark(perm.postNotif)
                    if (!perm.postNotif) { Spacer(Modifier.width(8.dp)); SmallButton("Atur") { askNotif() } }
                },
            )
            Sep()
            Cell(
                "Baterai: tanpa batasan", "Supaya HP tidak mematikan layanan saat layar mati",
                trailing = {
                    StatusMark(perm.battery)
                    if (!perm.battery) { Spacer(Modifier.width(8.dp)); SmallButton("Atur") { openBattery(c) } }
                },
            )
        }
        Group(
            "Jika tombol Akses Notifikasi abu-abu",
            "Android 13+ memblokir akses notifikasi untuk APK yang dipasang manual. Buka Info Aplikasi → titik tiga (⋮) di kanan atas → \"Izinkan pengaturan terbatas\", lalu ulangi Akses Notifikasi.",
        ) {
            Cell("Buka Info Aplikasi", onClick = { openAppDetails(c) }, trailing = { Chevron() })
        }
        Group(
            "Sangat disarankan",
            "Xiaomi/Oppo/Realme/Vivo/Samsung: nyalakan \"Mulai otomatis\" dan kunci aplikasi di Recent Apps (geser kartu aplikasi ke bawah / ikon gembok) supaya tidak ditutup sistem.",
        ) {
            Cell("Mulai otomatis (sesuai merek HP)", onClick = { openAutostart(c) }, trailing = { Chevron() })
        }
        Box(Modifier.padding(20.dp)) {
            PillButton(if (perm.allOk) "Selesai" else "Nanti saja", modifier = Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

// ───────────────────────── Beranda ─────────────────────────

fun fmtTime(ms: Long): String = SimpleDateFormat("HH:mm", Locale("id", "ID")).format(Date(ms))

val rpRegex = Regex("""Rp\.?\s*([\d][\d.,]*)""", RegexOption.IGNORE_CASE)
fun amountOf(e: Entry): String? = rpRegex.find(e.title + " " + e.text)?.let { "Rp " + it.groupValues[1].trimEnd('.', ',') }

@Composable
fun StatusChip(status: String) {
    when (status) {
        "match" -> Chip("Cocok", IosGreen)
        "nomatch" -> Chip("Tak cocok", IosOrange)
        "queued" -> Chip("Menunggu", Color(0xFF8E8E93))
        "failed" -> Chip("Gagal", IosRed)
        "dup" -> Chip("Duplikat", Color(0xFF8E8E93))
        else -> Chip("Diabaikan", Color(0xFF8E8E93))
    }
}

@Composable
fun EntryCell(e: Entry, onClick: (() -> Unit)? = null) {
    Cell(
        title = amountOf(e) ?: e.title.ifBlank { e.pkg },
        sub = "${fmtTime(e.postedAt)} · ${e.pkg}",
        onClick = onClick,
        trailing = { StatusChip(e.status) },
    )
}

@Composable
fun HomeScreen(perm: Perm, onSetup: () -> Unit, onSettings: () -> Unit) {
    val p = LocalPal.current
    val entries by Store.entries.collectAsState()
    val needsFix by Store.needsFix.collectAsState()
    val lastErr by Store.lastError.collectAsState()
    val connected by produceState(false) { while (true) { value = Store.listenerConnected; delay(2000) } }
    val scope = rememberCoroutineScope()
    var testMsg by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    val st: Quad<Color, String, String, (() -> Unit)?> = when {
        !perm.notifAccess -> Quad(IosRed, "Akses notifikasi belum aktif", "Ketuk untuk memperbaiki", onSetup)
        needsFix -> Quad(IosRed, "Perlu perhatian", lastErr.ifBlank { "Kunci rahasia ditolak server" }, onSettings)
        !Store.configured -> Quad(IosOrange, "Server belum diatur", "Isi alamat server & kunci di Pengaturan", onSettings)
        !connected -> Quad(IosOrange, "Menyambung ke layanan…", "Jika lama, buka Persiapan lalu matikan-nyalakan Akses Notifikasi", onSetup)
        else -> Quad(IosGreen, "Aktif & terhubung", if (lastErr.isBlank()) "Memantau notifikasi DANA Bisnis" else "Server: $lastErr", null)
    }
    val color = st.a; val headline = st.b; val detail = st.c; val action = st.d

    val startOfDay = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val today = entries.filter { it.postedAt >= startOfDay }
    val sent = today.count { it.status in listOf("match", "nomatch", "ignored", "dup") }
    val matched = today.count { it.status == "match" }
    val waiting = entries.count { it.status == "queued" }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        LargeTitle("PAY VANSS")
        Box(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth()
                .clip(RoundedCornerShape(16.dp)).background(p.card)
                .then(if (action != null) Modifier.clickable { action() } else Modifier)
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(12.dp))
                Column {
                    Txt(headline, 20, FontWeight.SemiBold)
                    Txt(detail, 14, color = p.sub, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Dibaca" to today.size, "Terkirim" to sent, "Cocok" to matched, "Menunggu" to waiting).forEach { (l, n) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(p.card).padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Txt(n.toString(), 24, FontWeight.Bold)
                    Txt(l, 12, color = p.sub)
                }
            }
        }
        Box(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            PillButton(if (testing) "Menguji…" else "Kirim tes ke server", modifier = Modifier.fillMaxWidth()) {
                if (testing) return@PillButton
                testing = true
                scope.launch {
                    val r = withContext(Dispatchers.IO) { Api.post("/api/payvanss/ping", "{}") }
                    testMsg = when {
                        !Store.configured -> "Alamat server / kunci belum diisi (tab Pengaturan)."
                        r.code == 200 -> {
                            val en = try { JSONObject(r.body).optBoolean("enabled") } catch (_: Exception) { false }
                            if (en) "✅ Terhubung ke server, PAY VANSS aktif."
                            else "Server terhubung, tapi PAY VANSS belum diaktifkan di bot.\nKetik *payvanss on* di WhatsApp."
                        }
                        r.code == 401 -> "❌ Kunci ditolak (atau jam HP tidak sinkron).\n" + (try { JSONObject(r.body).optString("message") } catch (_: Exception) { "" })
                        r.code == -1 -> "❌ Tidak bisa terhubung: ${r.error}\nPeriksa alamat server & internet."
                        else -> "❌ Server membalas HTTP ${r.code}"
                    }
                    testing = false
                }
            }
        }
        if (entries.isNotEmpty()) {
            Group("Terbaru") {
                entries.takeLast(10).reversed().forEachIndexed { i, e ->
                    if (i > 0) Sep()
                    EntryCell(e)
                }
            }
        } else {
            Txt(
                "Belum ada notifikasi. Setelah ada pembayaran masuk di DANA Bisnis, notifikasinya muncul di sini.",
                14, color = p.sub, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(28.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
    }

    testMsg?.let { m ->
        AlertDialog(
            onDismissRequest = { testMsg = null },
            confirmButton = { TextButton(onClick = { testMsg = null }) { Txt("OK", 17, FontWeight.SemiBold, IosBlue) } },
            title = { Txt("Tes koneksi", 17, FontWeight.SemiBold) },
            text = { Txt(m, 15) },
        )
    }
}

data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

// ───────────────────────── Log ─────────────────────────

@Composable
fun LogScreen() {
    val p = LocalPal.current
    val entries by Store.entries.collectAsState()
    var q by remember { mutableStateOf("") }
    var openId by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val list = entries.reversed().filter {
        q.isBlank() || (it.title + " " + it.text + " " + it.pkg + " " + it.status).contains(q, ignoreCase = true)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        LargeTitle("Log")
        Group { IosField(q, "Cari…") { q = it } }
        if (list.isEmpty()) {
            Txt("Tidak ada data.", 15, color = p.sub, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(28.dp))
        } else {
            Group {
                list.take(200).forEachIndexed { i, e ->
                    if (i > 0) Sep()
                    EntryCell(e) { openId = if (openId == e.id) null else e.id }
                    if (openId == e.id) {
                        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                            Txt(e.title, 15, FontWeight.SemiBold)
                            Txt(e.text, 14, color = p.sub, modifier = Modifier.padding(top = 2.dp))
                            Txt("Respons: ${e.response.ifBlank { "-" }} · percobaan ${e.attempts}", 12, color = p.sub, modifier = Modifier.padding(top = 6.dp))
                            if (e.status != "queued") {
                                Box(Modifier.padding(top = 8.dp)) {
                                    SmallButton("Kirim ulang") { Store.requeue(e.id); Sender.kick() }
                                }
                            }
                        }
                    }
                }
            }
            Box(Modifier.padding(16.dp)) { SmallButton("Bersihkan log", IosRed) { confirmClear = true } }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            confirmButton = { TextButton(onClick = { Store.clearLog(); confirmClear = false }) { Txt("Hapus", 17, FontWeight.SemiBold, IosRed) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Txt("Batal", 17, color = IosBlue) } },
            title = { Txt("Bersihkan log?", 17, FontWeight.SemiBold) },
            text = { Txt("Semua riwayat (yang sudah terkirim) akan dihapus dari HP ini.", 15) },
        )
    }
}

// ───────────────────────── Pengaturan ─────────────────────────

@Composable
fun SettingsScreen(onSetup: () -> Unit) {
    val p = LocalPal.current
    val c = LocalContext.current
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(Store.serverUrl) }
    var secret by remember { mutableStateOf(Store.secret) }
    var watchDana by remember { mutableStateOf(Store.watchDana) }
    var vib by remember { mutableStateOf(Store.vibrate) }
    var extra by remember { mutableStateOf(Store.extraPkgs) }
    var manual by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    val seen by Store.seen.collectAsState()
    val pkgs = (seen.keys + extra).toSortedSet().filter { it != c.packageName }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        LargeTitle("Pengaturan")

        Group("Server", "Isi dengan alamat bot, contoh http://123.45.67.89:3000 — dan kunci dari perintah \"payvanss key\" di WhatsApp.") {
            IosField(url, "Alamat server (http://…)") { url = it; Store.serverUrl = it }
            Sep()
            IosField(secret, "Kunci rahasia", password = true) { secret = it; Store.secret = it }
            Sep()
            Cell("Tempel kunci dari clipboard", onClick = {
                clip.getText()?.text?.trim()?.let { if (it.isNotBlank()) { secret = it; Store.secret = it } }
            }, trailing = { Chevron() })
            Sep()
            Cell("Tes koneksi", titleColor = IosBlue, onClick = {
                scope.launch {
                    val r = withContext(Dispatchers.IO) { Api.post("/api/payvanss/ping", "{}") }
                    msg = when {
                        !Store.configured -> "Isi alamat server & kunci dulu."
                        r.code == 200 -> "✅ Terhubung. " + (if (try { JSONObject(r.body).optBoolean("enabled") } catch (_: Exception) { false }) "PAY VANSS aktif." else "Tapi PAY VANSS belum aktif di bot (ketik payvanss on).")
                        r.code == 401 -> "❌ Kunci ditolak / jam HP tidak sinkron."
                        r.code == -1 -> "❌ Gagal terhubung: ${r.error}"
                        else -> "❌ HTTP ${r.code}"
                    }
                }
            })
        }

        Group("Aplikasi yang dipantau", "Bawaan: semua aplikasi yang namanya mengandung \"dana\". Aplikasi lain muncul di bawah setelah mengirim notifikasi (10 menit terakhir) — nyalakan jika perlu.") {
            Cell("Aplikasi DANA / DANA Bisnis", trailing = { IosSwitch(watchDana) { watchDana = it; Store.watchDana = it } })
            pkgs.forEach { pkg ->
                Sep()
                Cell(pkg, if (pkg.lowercase().contains("dana")) "terdeteksi DANA" else null, trailing = {
                    IosSwitch(extra.contains(pkg)) { on ->
                        extra = if (on) extra + pkg else extra - pkg
                        Store.extraPkgs = extra
                    }
                })
            }
            Sep()
            IosField(manual, "Tambah nama paket manual…") { manual = it }
            Box(Modifier.padding(start = 16.dp, bottom = 12.dp)) {
                SmallButton("Tambah") {
                    val m = manual.trim()
                    if (m.isNotEmpty()) { extra = extra + m; Store.extraPkgs = extra; manual = "" }
                }
            }
        }

        Group("Perilaku") {
            Cell("Getar saat pembayaran cocok", trailing = { IosSwitch(vib) { vib = it; Store.vibrate = it } })
        }

        Group {
            Cell("Persiapan izin", "Akses notifikasi, baterai, mulai otomatis", onClick = onSetup, trailing = { Chevron() })
            Sep()
            Cell("Tentang", "PAY VANSS 1.0 · zang.js", trailing = {})
        }
        Spacer(Modifier.height(32.dp))
    }

    msg?.let { m ->
        AlertDialog(
            onDismissRequest = { msg = null },
            confirmButton = { TextButton(onClick = { msg = null }) { Txt("OK", 17, FontWeight.SemiBold, IosBlue) } },
            title = { Txt("Tes koneksi", 17, FontWeight.SemiBold) },
            text = { Txt(m, 15) },
        )
    }
}
