package com.jarvis.assistant

/** Mengambil parameter (persen, durasi, jam, nomor) dari ucapan. Teks sudah huruf kecil. */
object Params {

    /** "50 persen", "70%", atau angka 0-100 pertama. */
    fun percent(text: String): Int? {
        val m = Regex("(\\d{1,3})\\s*(?:%|persen)").find(text) ?: Regex("\\b(\\d{1,3})\\b").find(text)
        val v = m?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return v.coerceIn(0, 100)
    }

    /** "5 menit", "1 jam 30 menit", "30 detik", "setengah jam" -> detik. */
    fun durationSeconds(text: String): Int? {
        var total = 0.0
        var found = false
        for (m in Regex("(\\d+(?:[.,]\\d+)?)\\s*(detik|menit|jam)").findAll(text)) {
            val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: continue
            total += when (m.groupValues[2]) {
                "detik" -> v
                "menit" -> v * 60
                else -> v * 3600
            }
            found = true
        }
        if (text.contains("setengah jam")) {
            total += 1800
            found = true
        }
        return if (found && total >= 1) total.toInt() else null
    }

    /** "pukul 7 pagi", "jam 6.30", "07:15", "jam 8 malam" -> (jam 0-23, menit). */
    fun timeOfDay(text: String): Pair<Int, Int>? {
        val m = Regex("(?:pukul|jam)\\s*(\\d{1,2})(?:[.:](\\d{2}))?\\s*(pagi|siang|sore|malam)?").find(text)
            ?: Regex("\\b(\\d{1,2})[.:](\\d{2})\\s*(pagi|siang|sore|malam)?").find(text)
            ?: return null
        var h = m.groupValues[1].toIntOrNull() ?: return null
        val min = m.groupValues[2].ifEmpty { "0" }.toIntOrNull() ?: return null
        when (m.groupValues[3]) {
            "pagi" -> if (h == 12) h = 0
            "siang" -> if (h in 1..6) h += 12
            "sore" -> if (h < 12) h += 12
            "malam" -> if (h in 6..11) h += 12 else if (h == 12) h = 0
        }
        if (h > 23 || min > 59) return null
        return Pair(h, min)
    }

    /** Nomor telepon: minimal 5 digit, boleh ada spasi atau tanda hubung. */
    fun phone(text: String): String? {
        val m = Regex("\\+?\\d[\\d\\s-]{3,}\\d").find(text) ?: return null
        val digits = m.value.filter { it.isDigit() || it == '+' }
        return if (digits.count { it.isDigit() } >= 5) digits else null
    }

    fun durationText(sec: Int): String {
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        val parts = ArrayList<String>()
        if (h > 0) parts.add("$h jam")
        if (m > 0) parts.add("$m menit")
        if (s > 0) parts.add("$s detik")
        return parts.joinToString(" ")
    }
}
