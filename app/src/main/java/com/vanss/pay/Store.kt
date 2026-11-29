package com.vanss.pay

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Satu notifikasi yang dibaca + status pengirimannya. */
data class Entry(
    val id: String,
    val pkg: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    var status: String,        // queued | match | nomatch | ignored | dup | failed
    var response: String = "",
    var nominal: Long = 0,
    var attempts: Int = 0,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("pkg", pkg); put("title", title); put("text", text)
        put("postedAt", postedAt); put("status", status); put("response", response)
        put("nominal", nominal); put("attempts", attempts)
    }

    companion object {
        fun fromJson(o: JSONObject) = Entry(
            id = o.optString("id"), pkg = o.optString("pkg"), title = o.optString("title"),
            text = o.optString("text"), postedAt = o.optLong("postedAt"),
            status = o.optString("status", "queued"), response = o.optString("response"),
            nominal = o.optLong("nominal"), attempts = o.optInt("attempts"),
        )
    }
}

object Store {
    private lateinit var sp: SharedPreferences
    private lateinit var file: File
    private val lock = Any()
    private val list = ArrayList<Entry>()
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> get() = _entries

    /** Paket yang baru mengirim notifikasi (untuk "deteksi otomatis"): paket -> waktu terakhir. */
    private val _seen = MutableStateFlow<Map<String, Long>>(emptyMap())
    val seen: StateFlow<Map<String, Long>> get() = _seen

    @Volatile var listenerConnected = false
    private val _needsFix = MutableStateFlow(false)
    val needsFix: StateFlow<Boolean> get() = _needsFix
    private val _lastError = MutableStateFlow("")
    val lastError: StateFlow<String> get() = _lastError

    fun init(c: Context) {
        synchronized(lock) {
            if (::sp.isInitialized) return
            val app = c.applicationContext
            sp = app.getSharedPreferences("pv", Context.MODE_PRIVATE)
            file = File(app.filesDir, "log.json")
            try {
                if (file.exists()) {
                    val arr = JSONArray(file.readText())
                    for (i in 0 until arr.length()) list.add(Entry.fromJson(arr.getJSONObject(i)))
                }
            } catch (_: Exception) { list.clear() }
            // buang log lebih dari 30 hari
            val limit = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
            list.removeAll { it.postedAt < limit && it.status != "queued" }
            _entries.value = list.toList()
        }
    }

    // ── pengaturan ──
    var serverUrl: String
        get() = sp.getString("url", "") ?: ""
        set(v) { sp.edit().putString("url", v.trim().trimEnd('/')).apply() }
    var secret: String
        get() = sp.getString("secret", "") ?: ""
        set(v) { sp.edit().putString("secret", v.trim()).apply() }
    var watchDana: Boolean
        get() = sp.getBoolean("watchDana", true)
        set(v) { sp.edit().putBoolean("watchDana", v).apply() }
    var vibrate: Boolean
        get() = sp.getBoolean("vibrate", true)
        set(v) { sp.edit().putBoolean("vibrate", v).apply() }
    var extraPkgs: Set<String>
        get() = sp.getStringSet("extraPkgs", emptySet()) ?: emptySet()
        set(v) { sp.edit().putStringSet("extraPkgs", v.toSet()).apply() }
    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) { sp.edit().putBoolean("onboarded", v).apply() }

    val configured: Boolean get() = serverUrl.isNotBlank() && secret.isNotBlank()

    fun isMonitored(pkg: String): Boolean {
        if (extraPkgs.contains(pkg)) return true
        return watchDana && pkg.lowercase().contains("dana")
    }

    fun markSeen(pkg: String) {
        val now = System.currentTimeMillis()
        val m = HashMap(_seen.value)
        m[pkg] = now
        m.entries.removeAll { now - it.value > 10 * 60 * 1000 }
        _seen.value = m
    }

    fun setNeedsFix(v: Boolean, why: String = "") { _needsFix.value = v; _lastError.value = why }
    fun setError(why: String) { _lastError.value = why }

    // ── antrian & log ──
    private fun persistLocked() {
        while (list.size > 500) {
            val idx = list.indexOfFirst { it.status != "queued" }
            if (idx < 0) break
            list.removeAt(idx)
        }
        try {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            file.writeText(arr.toString())
        } catch (_: Exception) {}
        _entries.value = list.toList()
    }

    fun enqueue(e: Entry): Boolean {
        synchronized(lock) {
            if (list.any { it.id == e.id }) return false
            list.add(e)
            persistLocked()
            return true
        }
    }

    fun nextQueued(): Entry? = synchronized(lock) { list.firstOrNull { it.status == "queued" } }

    fun update(id: String, block: (Entry) -> Unit) {
        synchronized(lock) {
            list.firstOrNull { it.id == id }?.let(block)
            persistLocked()
        }
    }

    fun requeue(id: String) = update(id) { it.status = "queued"; it.attempts = 0; it.response = "" }

    fun clearLog() {
        synchronized(lock) {
            list.removeAll { it.status != "queued" }
            persistLocked()
        }
    }

    fun queuedCount(): Int = synchronized(lock) { list.count { it.status == "queued" } }
}
