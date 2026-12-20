package com.jarvis.assistant

import android.content.Context
import android.content.Intent
import java.util.Locale

/** Hasil satu giliran: [reply] diucapkan, [extra] (opsional) diucapkan dalam bahasa Inggris, [keep] = lanjut mendengar. */
data class Outcome(val reply: String, val keep: Boolean = false, val extra: String? = null)

/** Mode dikte: selama aktif, semua ucapan diketik ke kolom teks yang sedang fokus. */
object Dictation {
    @Volatile
    var active = false
}

/**
 * Otak offline Jarvis. Urutan: dikte -> akhiri obrolan -> buka/tutup aplikasi (nama panggilan) ->
 * perintah berparameter -> obrolan ringan -> pencocok kamus fitur HP -> pesan "belum mengerti".
 */
object CommandProcessor {

    private val openVerbs = listOf("buka", "membuka", "bukakan", "jalankan", "menjalankan", "luncurkan", "open", "start")
    private val closeVerbs = listOf("tutup", "menutup", "close")
    private val fillers = setOf("aplikasi", "app", "apk", "tolong", "dong", "ya", "coba", "mohon", "aja", "saja")

    private val endPhrases = setOf(
        "sudah", "udah", "cukup", "sudah cukup", "udah cukup", "selesai", "stop", "terima kasih",
        "terima kasih banyak", "makasih", "thanks", "thank you", "tidak ada", "tidak jadi", "batal"
    )
    private val dictationStop = setOf(
        "selesai", "sudah selesai", "selesai mengetik", "berhenti mengetik", "stop mengetik",
        "selesai dikte", "berhenti dikte", "akhiri dikte", "stop dikte", "stop", "berhenti"
    )

    private val scrollStop = setOf("berhenti", "cukup", "selesai", "stop", "sudah", "tutup mode gulir")

    @Volatile
    private var lastRaw: String? = null

    fun normalize(raw: String): String {
        var t = raw.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (t.startsWith("jarvis ")) t = t.removePrefix("jarvis ").trim() else if (t == "jarvis") t = ""
        if (t.endsWith(" jarvis")) t = t.removeSuffix(" jarvis").trim()
        return t
    }

    /** Huruf dan angka saja, huruf kecil: "Whats App" dan "whatsapp" menjadi sama. */
    private fun squash(s: String): String = s.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    fun handle(ctx: Context, raw: String): Outcome {
        val text = normalize(raw)
        if (text.isEmpty() && !Dictation.active) return Outcome("Saya mendengarkan.", true)

        if (Dictation.active) return dictation(ctx, raw, text)

        if (text in endPhrases || (Scroll.mode && text in scrollStop)) {
            Scroll.mode = false
            return Outcome("Sama-sama.", false)
        }
        Scroll.parse(text)?.let { return Scroll.run(it) }

        // Aplikasi buatan pengguna (nama panggilan) didahulukan, agar "buka wa" bekerja walau ada kata mirip di kamus.
        userApp(ctx, text)?.let { return it }

        ParamCommands.handle(ctx, raw, text)?.let { lastRaw = raw; return it }
        SmallTalk.handle(ctx, text)?.let { return it }

        val m = IntentMatcher.match(ctx, text)
        if (m != null) {
            if (m.action == "repeat_last_command") {
                val prev = lastRaw ?: return Outcome("Belum ada perintah sebelumnya.", false)
                return handle(ctx, prev)
            }
            lastRaw = raw
            return DeviceActions.run(ctx, m.action, raw)
        }

        val first = text.substringBefore(' ')
        if (first in openVerbs) {
            val name = stripFillers(text.removePrefix(first).trim())
            return Outcome(
                "Aplikasi $name belum ada di daftar saya. Tambahkan lewat tombol Tambah aplikasi.", false
            )
        }
        return Outcome(
            "Maaf, saya belum mengerti. Coba katakan: buka kamera, atur volume 50 persen, atau nyalakan senter.", true
        )
    }

    // ---------------- Dikte ----------------

    private fun dictation(ctx: Context, raw: String, text: String): Outcome {
        if (text in dictationStop) {
            Dictation.active = false
            return Outcome("Dikte selesai.", false)
        }
        val m = IntentMatcher.match(ctx, text, 0.8)
        if (m != null && (m.action in DeviceActions.TEXT_EDIT_ACTIONS || m.action == "stop_dictation")) {
            val o = DeviceActions.run(ctx, m.action, raw)
            return Outcome(o.reply, Dictation.active, o.extra)
        }
        val svc = JarvisAccessibilityService.instance
            ?: run {
                Dictation.active = false
                return Outcome("Aktifkan layanan aksesibilitas Jarvis dulu di Pengaturan.", false)
            }
        val ok = svc.insert(raw.trim() + " ", false)
        return if (ok) Outcome("", true)
        else Outcome("Tidak ada kolom teks yang aktif. Ketuk kolom teksnya dulu.", true)
    }

    // ---------------- Aplikasi pengguna ----------------

    private fun stripFillers(s: String): String =
        s.split(' ').filter { it.isNotEmpty() && it !in fillers }.joinToString(" ")

    private fun aliases(a: AppEntry): List<String> =
        a.label.split(',').map { squash(it) }.filter { it.isNotEmpty() }

    private fun displayName(a: AppEntry): String = a.label.split(',').first().trim().ifEmpty { a.label }

    private fun findApp(ctx: Context, spoken: String): AppEntry? {
        val n = squash(stripFillers(spoken))
        if (n.isEmpty()) return null
        val apps = Prefs.apps(ctx)
        apps.firstOrNull { a -> aliases(a).any { it == n } }?.let { return it }
        if (n.length >= 3) {
            apps.firstOrNull { a -> aliases(a).any { it.length >= 3 && (it.contains(n) || n.contains(it)) } }
                ?.let { return it }
        }
        return null
    }

    /** Null jika bukan perintah buka/tutup untuk aplikasi di daftar. */
    private fun userApp(ctx: Context, text: String): Outcome? {
        val first = text.substringBefore(' ')
        val rest = text.substringAfter(' ', "").trim()
        if (rest.isEmpty()) return null
        return when (first) {
            in openVerbs -> findApp(ctx, rest)?.let { open(ctx, it) }
            in closeVerbs -> findApp(ctx, rest)?.let { close(it) }
            else -> null
        }
    }

    private fun open(ctx: Context, app: AppEntry): Outcome {
        val name = displayName(app)
        val needVerify = app.locked && SecurityManager.hasPassword(ctx)
        val intent: Intent? = if (needVerify) {
            Intent(ctx, LockActivity::class.java).putExtra(LockActivity.EXTRA_TARGET, app.pkg)
        } else {
            ctx.packageManager.getLaunchIntentForPackage(app.pkg)
        }
        if (intent == null) return Outcome("Aplikasi $name tidak bisa dibuka.", false)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent)
            Outcome(if (needVerify) "Verifikasi dulu untuk membuka $name." else "Membuka $name.", false)
        } catch (_: Exception) {
            Outcome("Aplikasi $name tidak bisa dibuka.", false)
        }
    }

    private fun close(app: AppEntry): Outcome {
        val svc = JarvisAccessibilityService.instance
            ?: return Outcome("Aktifkan layanan aksesibilitas Jarvis dulu di Pengaturan.", false)
        svc.goHome()
        return Outcome("Menutup ${displayName(app)}, kembali ke beranda.", false)
    }
}
