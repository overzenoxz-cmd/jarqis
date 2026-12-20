package com.jarvis.assistant

/**
 * Perintah gulir/geser layar ("scroll bawah", "video berikutnya"). Setelah perintah gulir pertama, Jarvis masuk
 * "mode gulir": cukup ucapkan "bawah", "atas", "kiri", "kanan", "lagi", atau "berhenti".
 * Arah mengikuti isi layar: "bawah" = melihat isi yang lebih bawah (jari menggeser ke atas, seperti feed TikTok).
 */
object Scroll {

    @Volatile
    var mode = false

    @Volatile
    private var lastDir = "down"

    class Cmd(val dir: String, val count: Int)

    private const val VERB = "(?:scroll|skrol|scrol|gulir|gulirkan|geser|swipe|gulung)"
    private const val DIR = "(atas|bawah|kiri|kanan)"
    private const val NUM = "(\\d+|satu|dua|tiga|empat|lima|enam|tujuh|delapan|sembilan|sepuluh)"

    private val rxVerb = Regex("^(?:tolong )?$VERB(?: layar)?(?: ke)?(?: $DIR)?(?: $NUM (?:kali|x))?$")
    private val rxNext = Regex("^(?:tolong )?(?:video (?:berikutnya|selanjutnya|baru|lain)|next video|skip video|lewati video|ganti video)$")
    private val rxPrev = Regex("^(?:tolong )?(?:video (?:sebelumnya|tadi)|previous video|prev video)$")
    private val rxBare = Regex("^(?:ke )?$DIR(?: $NUM (?:kali|x))?$")

    private val downWords = setOf("turun", "berikutnya", "selanjutnya", "next", "lanjut", "skip")
    private val upWords = setOf("naik", "sebelumnya", "balik")
    private val repeatWords = setOf("lagi", "terus", "ulangi", "sekali lagi")

    private val words = mapOf(
        "satu" to 1, "dua" to 2, "tiga" to 3, "empat" to 4, "lima" to 5,
        "enam" to 6, "tujuh" to 7, "delapan" to 8, "sembilan" to 9, "sepuluh" to 10
    )

    private fun dir(word: String?): String = when (word) {
        "atas" -> "up"
        "kiri" -> "left"
        "kanan" -> "right"
        else -> "down" // "bawah" atau tanpa arah
    }

    private fun count(s: String?): Int {
        if (s.isNullOrEmpty()) return 1
        return (s.toIntOrNull() ?: words[s] ?: 1).coerceIn(1, 10)
    }

    /** [t] sudah dinormalisasi (huruf kecil, tanpa tanda baca). Null jika bukan perintah gulir. */
    fun parse(t: String): Cmd? {
        rxVerb.find(t)?.let { return Cmd(dir(it.groupValues[1].ifEmpty { null }), count(it.groupValues[2])) }
        if (rxNext.matches(t)) return Cmd("down", 1)
        if (rxPrev.matches(t)) return Cmd("up", 1)
        if (!mode) return null
        rxBare.find(t)?.let { return Cmd(dir(it.groupValues[1]), count(it.groupValues[2])) }
        return when (t) {
            in downWords -> Cmd("down", 1)
            in upWords -> Cmd("up", 1)
            in repeatWords -> Cmd(lastDir, 1)
            else -> null
        }
    }

    fun run(cmd: Cmd): Outcome {
        val svc = JarvisAccessibilityService.instance
            ?: return Outcome("Aktifkan layanan aksesibilitas Jarvis dulu di Pengaturan.", false)
        if (!svc.swipe(cmd.dir, cmd.count)) {
            mode = false
            return Outcome("Gestur gulir gagal. Nonaktifkan lalu aktifkan lagi layanan aksesibilitas Jarvis.", false)
        }
        lastDir = cmd.dir
        val first = !mode
        mode = true
        // Diam saat sudah dalam mode gulir agar cepat; sekali saja memberi tahu cara berhenti.
        return Outcome(if (first) "Siap. Katakan bawah, atas, kiri, kanan, atau berhenti." else "", true)
    }
}
