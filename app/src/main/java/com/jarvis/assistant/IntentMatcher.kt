package com.jarvis.assistant

import android.content.Context
import kotlin.math.ln

data class IntentMatch(val action: String, val score: Double, val example: String)

/**
 * Mencocokkan ucapan dengan daftar contoh perintah di assets/commands.tsv (dari kamus fitur HP)
 * dan assets/commands_extra.tsv. Skor = Dice berbobot IDF antara kata-kata ucapan dan contoh.
 * Format file: aksi<TAB>contoh ucapan. Baris yang diawali '#' diabaikan; {parameter} diabaikan.
 */
object IntentMatcher {

    private class Example(val action: String, val utterance: String, val tokens: Set<String>)

    private val syn: Map<String, String> = HashMap<String, String>().also { m ->
        fun a(canon: String, vararg words: String) {
            for (w in words) m[w] = canon
        }
        a("aktifkan", "aktifkan", "hidupkan", "nyalakan", "nyalain", "hidupin", "menyalakan", "mengaktifkan", "nyala", "hidupkn")
        a("matikan", "matikan", "nonaktifkan", "mematikan", "matiin", "padamkan", "nonaktif")
        a("buka", "buka", "membuka", "bukakan", "jalankan", "menjalankan", "luncurkan", "bukain")
        a("naikkan", "naikkan", "besarkan", "tingkatkan")
        a("turunkan", "turunkan", "kecilkan", "kurangi", "kurangin")
        a("senyapkan", "senyapkan", "bisukan", "bisu", "senyap")
        a("kembali", "kembali", "balik")
        a("foto", "foto", "potret", "jepret")
        a("hapus", "hapus", "menghapus", "hilangkan")
        a("kirim", "kirim", "kirimkan", "mengirim")
        a("telepon", "telepon", "telpon", "hubungi", "panggil", "call")
        a("persen", "persen", "percent")
        a("pengaturan", "pengaturan", "setelan", "setting", "settings", "seting")
        a("maksimum", "maksimum", "maksimal", "max", "penuh")
        a("minimum", "minimum", "minimal", "min")
        a("atur", "atur", "pasang", "setel", "set", "jadikan")
        a("periksa", "periksa", "cek", "cekin", "lihat")
        a("tersisa", "tersisa", "sisa")
        a("ambil tangkapan layar", "screenshot", "skrinsut")
        a("layar utama", "beranda", "home")
        a("tampilkan", "tampilkan", "munculkan")
    }

    private val stop = setOf(
        "pukul", "ke", "yang", "ini", "itu", "saya", "aku", "tolong", "dong", "ya", "deh", "kamu", "mau",
        "bisa", "bisakah", "sedang", "dengan", "untuk", "dari", "di", "pada", "sekarang", "sedikit",
        "mohon", "coba", "lah", "jarvis", "tingkat", "nya", "kah", "juga", "dulu"
    )

    private val unitRx = Regex("\\b(\\d+(?:[.,:]\\d+)?)\\s*(detik|menit|jam|pagi|siang|sore|malam)\\b")
    private val pukulRx = Regex("\\b(pukul|jam)\\s*\\d+(?:[.:]\\d+)?\\b")
    private val wifiRx = Regex("wi[\\s-]?fi")
    private val placeholderRx = Regex("\\{[^}]*\\}")
    private val nonAlnumRx = Regex("[^a-z0-9 ]")

    private var examples: List<Example>? = null
    private var docFreq: Map<String, Int> = emptyMap()
    private var total = 0

    fun tokens(s: String): List<String> {
        var t = s.lowercase()
        t = pukulRx.replace(t, " ")
        t = unitRx.replace(t, " ")
        t = t.replace("setengah jam", " ")
        t = wifiRx.replace(t, "wifi")
        t = t.replace("%", " persen ")
        t = placeholderRx.replace(t, " ")
        t = nonAlnumRx.replace(t, " ")
        val out = ArrayList<String>()
        for (w in t.split(' ')) {
            if (w.isEmpty()) continue
            for (u in (syn[w] ?: w).split(' ')) {
                if (u.isEmpty() || u in stop || u.all { it.isDigit() }) continue
                out.add(u)
            }
        }
        return out
    }

    @Synchronized
    private fun ensureLoaded(ctx: Context) {
        if (examples != null) return
        val list = ArrayList<Example>()
        for (file in listOf("commands.tsv", "commands_extra.tsv")) {
            try {
                ctx.assets.open(file).bufferedReader(Charsets.UTF_8).useLines { lines ->
                    for (line in lines) {
                        if (line.isBlank() || line.startsWith("#")) continue
                        val p = line.split('\t')
                        if (p.size < 2) continue
                        val toks = tokens(p[1]).toSet()
                        if (toks.isNotEmpty()) list.add(Example(p[0].trim(), p[1].trim(), toks))
                    }
                }
            } catch (_: Exception) {
                // File tidak ada: lewati.
            }
        }
        val d = HashMap<String, Int>()
        for (e in list) for (w in e.tokens) d[w] = (d[w] ?: 0) + 1
        docFreq = d
        total = list.size
        examples = list
    }

    private fun idf(w: String): Double = ln((total + 1.0) / ((docFreq[w] ?: 0) + 1)) + 1.0

    fun match(ctx: Context, text: String, threshold: Double = 0.55): IntentMatch? {
        ensureLoaded(ctx)
        val ex = examples ?: return null
        val q = tokens(text).toSet()
        if (q.isEmpty()) return null
        var qw = 0.0
        for (w in q) qw += idf(w)

        var best: Example? = null
        var bestScore = 0.0
        for (e in ex) {
            var inter = 0.0
            var ew = 0.0
            for (w in e.tokens) {
                val v = idf(w)
                ew += v
                if (w in q) inter += v
            }
            val s = 2 * inter / (qw + ew)
            if (s > bestScore) {
                bestScore = s
                best = e
            }
        }
        val b = best ?: return null
        return if (bestScore >= threshold) IntentMatch(b.action, bestScore, b.utterance) else null
    }
}
