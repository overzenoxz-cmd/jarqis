package com.jarvis.assistant

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Password disimpan sebagai hash PBKDF2 + salt acak, bukan teks asli. */
object SecurityManager {
    private const val KEY_HASH = "pw_hash"
    private const val KEY_SALT = "pw_salt"

    private fun sp(c: Context) = c.getSharedPreferences("jarvis_security", Context.MODE_PRIVATE)

    fun hasPassword(c: Context): Boolean = sp(c).contains(KEY_HASH)

    fun setPassword(c: Context, password: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        sp(c).edit()
            .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_HASH, hash(password, salt))
            .apply()
    }

    fun verifyPassword(c: Context, password: String): Boolean {
        val saltB64 = sp(c).getString(KEY_SALT, null) ?: return false
        val expected = sp(c).getString(KEY_HASH, null) ?: return false
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        return MessageDigest.isEqual(hash(password, salt).toByteArray(), expected.toByteArray())
    }

    private fun hash(password: String, salt: ByteArray): String {
        val spec = PBEKeySpec(password.toCharArray(), salt, 120_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}

/** Jendela waktu singkat setelah verifikasi berhasil, supaya tidak diminta berulang-ulang. */
object Session {
    private var until = 0L

    fun unlock(seconds: Long = 120) {
        until = SystemClock.elapsedRealtime() + seconds * 1000
    }

    fun isUnlocked(): Boolean = SystemClock.elapsedRealtime() < until
}
