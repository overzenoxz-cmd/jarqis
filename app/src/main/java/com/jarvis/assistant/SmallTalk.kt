package com.jarvis.assistant

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Obrolan ringan offline. Semua jawaban ditulis sendiri; kamus 10.000+ baris tidak berisi jawaban,
 * hanya ~238 pasangan kosakata inti yang dipakai untuk terjemahan (assets/kamus.tsv).
 * Teks masukan sudah dinormalisasi (huruf kecil, tanpa tanda baca, tanpa "jarvis").
 */
object SmallTalk {

    private val id = Locale("id", "ID")
    private var idToEn: Map<String, String>? = null
    private var enToId: Map<String, String>? = null

    fun handle(ctx: Context, t: String): Outcome? {
        math(t)?.let { return it }
        translate(ctx, t)?.let { return it }

        if (t in setOf("halo", "hai", "hei", "hello", "hi", "hallo", "p", "tes", "test", "cek"))
            return talk("Halo! Ada yang bisa saya bantu?")
        if (t.startsWith("selamat pagi")) return talk("Selamat pagi! Ada yang bisa saya bantu?")
        if (t.startsWith("selamat siang")) return talk("Selamat siang! Ada yang bisa saya bantu?")
        if (t.startsWith("selamat sore")) return talk("Selamat sore! Ada yang bisa saya bantu?")
        if (t.startsWith("selamat malam")) return talk("Selamat malam! Ada yang bisa saya bantu?")
        if (t.contains("apa kabar") || t == "gimana kabarmu" || t == "bagaimana kabarmu")
            return talk("Baik, terima kasih. Saya siap membantu.")
        if (t.contains("siapa kamu") || t.contains("siapa namamu") || t.contains("kamu siapa"))
            return talk("Saya Jarvis, asisten suara di HP ini. Saya bekerja tanpa internet dan hanya aktif setelah kamu memanggil nama saya.")
        if (t.contains("kamu bisa apa") || t.contains("bisa apa saja") || t == "bantuan" || t == "help" || t.contains("apa yang bisa kamu lakukan"))
            return talk(
                "Saya bisa membuka aplikasi yang kamu tambahkan, mengatur volume dan kecerahan, menyalakan senter, " +
                    "membuat alarm dan timer, menelepon, menulis pesan, mengetik dengan suara, menghitung, dan menerjemahkan kata dasar."
            )
        if (t.contains("jam berapa") || t.contains("pukul berapa")) {
            return talk("Sekarang pukul " + SimpleDateFormat("HH.mm", id).format(Date()) + ".")
        }
        if (t.contains("hari apa") || t.contains("tanggal berapa") || t.contains("tanggal hari ini") || t.contains("hari ini tanggal")) {
            return talk("Hari ini " + SimpleDateFormat("EEEE, d MMMM yyyy", id).format(Date()) + ".")
        }
        if (t.contains("terima kasih") || t == "makasih" || t == "thanks") return Outcome("Sama-sama.", false)
        if (t in setOf("sampai jumpa", "dadah", "bye", "selamat tinggal", "selamat tidur"))
            return Outcome("Sampai jumpa!", false)
        return null
    }

    private fun talk(s: String) = Outcome(s, true)

    // ---------------- Hitung ----------------

    private val numRx = "(-?\\d+(?:[.,]\\d+)?)"
    private val wordOps = listOf(
        "ditambah" to '+', "tambah" to '+', "plus" to '+',
        "dikurangi" to '-', "kurang" to '-', "minus" to '-',
        "dikali" to '*', "kali" to '*',
        "dibagi" to '/', "bagi" to '/'
    )

    private fun math(t: String): Outcome? {
        val hasTrigger = t.startsWith("berapa ") || t.startsWith("hitung ") || t.contains("berapa hasil")
        var s = t.replace("berapa hasil", " ").replace("berapa", " ").replace("hitung", " ")
            .replace("sama dengan", " ").replace("itu", " ").trim()
        // Di teks normalisasi tanda baca sudah hilang; operator simbol hanya tersisa jika pengenal suara menulis kata.
        var op: Char? = null
        for ((w, c) in wordOps) {
            val rx = Regex("^$numRx\\s*$w\\s*$numRx$")
            val m = rx.find(s)
            if (m != null && (hasTrigger || w in setOf("ditambah", "dikurangi", "dikali", "dibagi"))) {
                op = c
                s = "${m.groupValues[1]} ${m.groupValues[2]}"
                break
            }
        }
        if (op == null) return null
        val parts = s.split(' ')
        val a = parts[0].replace(',', '.').toDoubleOrNull() ?: return null
        val b = parts[1].replace(',', '.').toDoubleOrNull() ?: return null
        val r = when (op) {
            '+' -> a + b
            '-' -> a - b
            '*' -> a * b
            else -> {
                if (b == 0.0) return talk("Pembagian dengan nol tidak bisa dihitung.")
                a / b
            }
        }
        return talk("Hasilnya " + fmt(r) + ".")
    }

    private fun fmt(v: Double): String {
        if (v == Math.rint(v) && kotlin.math.abs(v) < 1e12) return v.toLong().toString()
        return String.format(id, "%.4f", v).trimEnd('0').trimEnd(',')
    }

    // ---------------- Terjemah (kamus kosakata inti) ----------------

    @Synchronized
    private fun load(ctx: Context) {
        if (idToEn != null) return
        val a = HashMap<String, String>()
        val b = HashMap<String, String>()
        try {
            ctx.assets.open("kamus.tsv").bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    if (line.isBlank() || line.startsWith("#")) continue
                    val p = line.split('\t')
                    if (p.size < 2) continue
                    val ind = p[0].trim().lowercase(Locale.ROOT)
                    val eng = p[1].trim()
                    if (ind.isEmpty() || eng.isEmpty()) continue
                    a.putIfAbsent(ind, eng)
                    b.putIfAbsent(eng.lowercase(Locale.ROOT), p[0].trim())
                }
            }
        } catch (_: Exception) {
        }
        idToEn = a
        enToId = b
    }

    private val trIdEn = listOf(
        Regex("^(?:terjemahkan|artikan)\\s+(.+?)\\s+(?:ke|dalam)\\s+bahasa\\s+inggris$"),
        Regex("^apa\\s+bahasa\\s+inggris(?:nya)?\\s+(?:dari\\s+)?(.+)$"),
        Regex("^(.+?)\\s+dalam\\s+bahasa\\s+inggris(?:\\s+apa)?$"),
        Regex("^(.+?)\\s+bahasa\\s+inggris(?:nya)?\\s+apa$")
    )
    private val trEnId = listOf(
        Regex("^(?:terjemahkan|artikan)\\s+(.+?)\\s+(?:ke|dalam)\\s+bahasa\\s+indonesia$"),
        Regex("^apa\\s+bahasa\\s+indonesia(?:nya)?\\s+(?:dari\\s+)?(.+)$"),
        Regex("^(.+?)\\s+dalam\\s+bahasa\\s+indonesia(?:\\s+apa)?$"),
        Regex("^apa\\s+arti\\s+(.+)$"),
        Regex("^(?:arti|artinya)\\s+(.+)$")
    )

    private fun translate(ctx: Context, t: String): Outcome? {
        var word: String? = null
        var toEn = true
        for (r in trIdEn) r.find(t)?.let { word = it.groupValues[1].trim(); toEn = true }
        if (word == null) for (r in trEnId) r.find(t)?.let { word = it.groupValues[1].trim(); toEn = false }
        val w = word?.takeIf { it.isNotEmpty() } ?: return null
        load(ctx)
        val src = if (toEn) idToEn!! else enToId!!
        val found = src[w]
        if (found != null) {
            return if (toEn) Outcome("\"$w\" dalam bahasa Inggris:", true, extra = found)
            else Outcome("\"$w\" dalam bahasa Indonesia: $found", true)
        }
        // "apa arti X" untuk kata Indonesia: coba arah sebaliknya.
        if (!toEn) idToEn!![w]?.let { return Outcome("\"$w\" dalam bahasa Inggris:", true, extra = it) }
        return Outcome("Kata \"$w\" belum ada di kamus saya. Kamus saya baru berisi sekitar 240 kata dasar.", true)
    }
}
