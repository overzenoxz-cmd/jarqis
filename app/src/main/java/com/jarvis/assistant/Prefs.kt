package com.jarvis.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Aplikasi yang ditambahkan manual lewat UI. [label] boleh berisi beberapa nama panggilan dipisah koma. [locked] = butuh verifikasi sebelum dibuka lewat Jarvis. */
data class AppEntry(val label: String, val pkg: String, val locked: Boolean)

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)

    /** Kunci layar utama aplikasi Jarvis dengan password / biometrik. */
    fun lockUiEnabled(c: Context): Boolean = sp(c).getBoolean("lock_ui", false)
    fun setLockUiEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("lock_ui", v).apply()

    fun biometricEnabled(c: Context): Boolean = sp(c).getBoolean("biometric", true)
    fun setBiometricEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("biometric", v).apply()

    /** Nama setelah "Mr" pada sapaan intro, boleh kosong. */
    fun greetName(c: Context): String = sp(c).getString("greet_name", "") ?: ""
    fun setGreetName(c: Context, v: String) = sp(c).edit().putString("greet_name", v.trim()).apply()

    /** Aplikasi untuk "kirim ke <nama>" jika tidak disebut: wa, wab, messenger, discord, sms. */
    fun msgApp(c: Context): String = sp(c).getString("msg_app", "wa") ?: "wa"
    fun setMsgApp(c: Context, v: String) = sp(c).edit().putString("msg_app", v).apply()

    // ---- Daftar aplikasi ----
    fun apps(c: Context): MutableList<AppEntry> {
        val raw = sp(c).getString("apps", "[]") ?: "[]"
        val arr = JSONArray(raw)
        val list = mutableListOf<AppEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(AppEntry(o.getString("label"), o.getString("pkg"), o.optBoolean("locked", false)))
        }
        return list
    }

    fun saveApps(c: Context, list: List<AppEntry>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("label", it.label).put("pkg", it.pkg).put("locked", it.locked))
        }
        sp(c).edit().putString("apps", arr.toString()).apply()
    }
}
