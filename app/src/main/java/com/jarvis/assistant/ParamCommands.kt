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

    private val rxSend = Regex("^(?:kirim|kirimkan|buat|tulis|tuliskan)\\s+pesan\\s+(?:ke|untuk|kepada)\\s+(\\S+)\\s*(.*)$", opt)
    private val rxSend2 = Regex("^(?:kirim|kirimkan|buat|tulis|tuliskan)\\s+pesan\\s+(?:ke|untuk|kepada)\\s+(\\S+\\s+\\S+)\\s*(.*)$", opt)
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
        rxSend.find(s)?.let {
            // Nama = satu kata setelah "ke"; sisanya menjadi isi pesan.
            val params = mutableMapOf("nama" to clean(it.groupValues[1]), "isi" to it.groupValues[2].trim())
            rxSend2.find(s)?.let { m2 ->
                params["nama2"] = clean(m2.groupValues[1])
                params["isi2"] = m2.groupValues[2].trim()
            }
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

    private fun clean(s: String): String = s.trim().trim('.', ',', '!', '?')
}
