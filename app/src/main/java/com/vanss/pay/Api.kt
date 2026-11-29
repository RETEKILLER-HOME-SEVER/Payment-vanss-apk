package com.vanss.pay

import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object Api {
    /** hex(HMAC_SHA256(secret, "<timestamp>.<body>")) huruf kecil. */
    fun sign(secret: String, ts: Long, body: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal("$ts.$body".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    class Result(val code: Int, val body: String, val error: String? = null)

    /** POST JSON bertanda tangan. Mengembalikan kode HTTP, atau code = -1 bila gagal jaringan. */
    fun post(path: String, body: String): Result {
        return try {
            val ts = System.currentTimeMillis()
            val conn = URL(Store.serverUrl + path).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("X-PayVanss-Timestamp", ts.toString())
            conn.setRequestProperty("X-PayVanss-Signature", sign(Store.secret, ts, body))
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            conn.disconnect()
            Result(code, text)
        } catch (e: Exception) {
            Result(-1, "", e.message ?: e.javaClass.simpleName)
        }
    }
}
