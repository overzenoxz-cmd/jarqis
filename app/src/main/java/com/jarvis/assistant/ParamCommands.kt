package com.jarvis.assistant

import android.content.Context

/**
 * Perintah yang membawa isi bebas: ketik, kirim pesan, telepon, ganti kata, catatan, eja.
 * Mengembalikan null jika ucapan bukan salah satunya.
 * Isi diambil dari ucapan asli (bukan yang sudah dinormalisasi) agar tanda baca dan huruf besar terjaga.
 */
object ParamCommands {

    private val opt = RegexOption.IGNORE_CASE
    private val lead = Regex("^\\s*(?:jarvis[ ,]+)?(?:(?:tolong|coba|mohon)\\s+)*", opt)

    private const val APP =
        "(whatsapp\\s+business|whatsapp\\s+bisnis|wa\\s+business|wa\\s+bisnis|whatsapp|wa|facebook\\s+messenger|fb\\s+messenger|messenger|discord|sms)"
    private const val VIA = "(?:lewat|via|pakai|dengan|di)"

    // "kirim [pesan] [lewat] [aplikasi] ke <nama> <isi>"; kata "pesan" tidak wajib untuk "kirim".
    private val rxMsg = Regex(
        "^(?:(?:kirim|kirimkan|chat)(?:\\s+pesan)?|(?:buat|tulis|tuliskan)\\s+pesan)(?:\\s+$VIA)?(?:\\s+$APP)?\\s+(?:ke|untuk|kepada)\\s+(.+)$", opt
    )
    // Aplikasi disebut setelah nama: "ke Rani lewat wa halo".
    private val rxAfter1 = Regex("^(\\S+)\\s+$VIA\\s+$APP\\b\\s*(.*)$", opt)
    private val rxAfter2 = Regex("^(\\S+\\s+\\S+)\\s+$VIA\\s+$APP\\b\\s*(.*)$", opt)
    private val rxType = Regex("^(?:ketik|ketikkan|tulis|tuliskan)(?:\\s+pesan)?\\s+(.+)$", opt)
    private val rxAppend = Regex("^tambahkan\\s+(?:teks|tulisan|kata)\\s+(.+)$", opt)
    private val rxSpell = Regex("^eja(?:kan)?(?:\\s+kata)?\\s+(.+)$", opt)
    private val rxReplace = Regex("^ganti\\s+(.+?)\\s+(?:menjadi|jadi|dengan)\\s+(.+)$", opt)
    private val rxCall = Regex("^(?:telepon|telpon|hubungi|panggil|telefon)(?:\\s+nomor)?\\s+(.+)$", opt)
    private val rxChat = Regex("^buka\\s+(?:percakapan|chat|obrolan)\\s+(?:dengan|sama)\\s+(.+)$", opt)
    private val rxNote = Regex("^(?:buat\\s+catatan|catat|tulis\\s+catatan|buatkan\\s+catatan)\\s+(.+)$", opt)
    private val exactly = Regex("^persis seperti yang saya ucapkan[:,]?\\s*", opt)

    fun handle(ctx: Context, raw: String, @Suppress("UNUSED_PARAMETER") norm: String): Outcome? {
        val s = lead.replace(raw.trim(), "").trim()
        if (s.isEmpty()) return null

        rxChat.find(s)?.let {
            return DeviceActions.run(ctx, "open_chat", raw, mapOf("nama" to clean(it.groupValues[1])))
        }
        rxMsg.find(s)?.let { m ->
            var app = appKey(m.groupValues[1])
            val rest = m.groupValues[2].trim()
            val params = mutableMapOf<String, String>()
            val after = rxAfter1.find(rest)
            if (after != null) {
                app = appKey(after.groupValues[2]) ?: app
                params["nama"] = clean(after.groupValues[1])
                params["isi"] = after.groupValues[3].trim()
            } else {
                val w = rest.split(Regex("\\s+"), limit = 2)
                params["nama"] = clean(w[0])
                params["isi"] = w.getOrNull(1).orEmpty().trim()
                // Nama dua kata ("Pak Budi") dicoba dulu oleh DeviceActions.
                val w2 = rest.split(Regex("\\s+"), limit = 3)
                if (w2.size >= 2) {
                    params["nama2"] = clean(w2[0] + " " + w2[1])
                    params["isi2"] = w2.getOrNull(2).orEmpty().trim()
                }
                rxAfter2.find(rest)?.let { a2 ->
                    app = appKey(a2.groupValues[2]) ?: app
                    params["nama"] = clean(a2.groupValues[1].substringBefore(' '))
                    params["isi"] = a2.groupValues[3].trim()
                    params["nama2"] = clean(a2.groupValues[1])
                    params["isi2"] = a2.groupValues[3].trim()
                }
            }
            app?.let { params["app"] = it }
            return DeviceActions.run(ctx, "send_message", raw, params)
        }
        rxNote.find(s)?.let {
            return DeviceActions.run(ctx, "create_note", raw, mapOf("isi" to it.groupValues[1].trim()))
        }
        rxType.find(s)?.let {
            val body = exactly.replace(it.groupValues[1].trim(), "")
            return DeviceActions.run(ctx, "type_text", raw, mapOf("teks" to body))
        }
        rxAppend.find(s)?.let {
            return DeviceActions.run(ctx, "append_text", raw, mapOf("teks" to it.groupValues[1].trim()))
        }
        rxReplace.find(s)?.let {
            return DeviceActions.run(
                ctx, "replace_text", raw,
                mapOf("lama" to it.groupValues[1].trim(), "baru" to it.groupValues[2].trim())
            )
        }
        rxSpell.find(s)?.let {
            val word = it.groupValues[1].trim().filter { c -> c.isLetterOrDigit() }
            if (word.isEmpty()) return null
            return Outcome(word.uppercase().toCharArray().joinToString(", "), true)
        }
        rxCall.find(s)?.let {
            val target = it.groupValues[1].trim()
            val digits = target.filter { c -> c.isDigit() }
            return if (digits.length >= 5) {
                DeviceActions.run(ctx, "call_number", raw, mapOf("nomor" to digits))
            } else {
                DeviceActions.run(ctx, "call_contact", raw, mapOf("nama" to clean(target)))
            }
        }
        return null
    }

    private fun appKey(raw: String?): String? {
        val t = raw?.lowercase()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        return when {
            t.isEmpty() -> null
            t.contains("business") || t.contains("bisnis") -> "wab"
            t == "wa" || t == "whatsapp" -> "wa"
            t.contains("messenger") -> "messenger"
            t == "discord" -> "discord"
            t == "sms" -> "sms"
            else -> null
        }
    }

    private fun clean(s: String): String = s.trim().trim('.', ',', '!', '?')
}
