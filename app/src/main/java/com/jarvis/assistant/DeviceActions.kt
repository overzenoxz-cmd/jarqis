package com.jarvis.assistant

import android.accessibilityservice.AccessibilityService
import android.app.DownloadManager
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Menjalankan aksi dari kamus fitur HP memakai API resmi Android. Aksi yang tidak diizinkan Android untuk
 * aplikasi biasa dijawab dengan jujur, atau membuka layar pengaturan yang relevan.
 * Panggilan dan pesan hanya disiapkan (dialer / layar tulis pesan); pengguna menekan tombol kirim sendiri.
 */
object DeviceActions {

    private const val NEED_ACCESS = "Aktifkan layanan aksesibilitas Jarvis dulu di Pengaturan."
    private const val NO_FIELD = "Tidak ada kolom teks yang aktif. Ketuk kolom teksnya dulu."

    val TEXT_EDIT_ACTIONS = setOf(
        "delete_character", "delete_word", "delete_line", "insert_newline", "insert_space", "insert_comma",
        "insert_period", "insert_question_mark", "insert_exclamation", "select_all", "copy_text", "cut_text",
        "paste_text", "cursor_start", "cursor_end", "clear_input"
    )

    private val unsupported = mapOf(
        "answer_call" to "Android tidak mengizinkan aplikasi biasa menjawab panggilan. Jawab lewat layar.",
        "decline_call" to "Android tidak mengizinkan aplikasi biasa menolak panggilan. Tolak lewat layar.",
        "end_call" to "Android tidak mengizinkan aplikasi biasa mengakhiri panggilan. Tekan tombol akhiri di layar.",
        "call_speaker_on" to "Speaker saat panggilan harus diaktifkan lewat layar panggilan.",
        "call_speaker_off" to "Speaker saat panggilan harus dimatikan lewat layar panggilan.",
        "call_mute_on" to "Bisukan mikrofon lewat layar panggilan.",
        "call_mute_off" to "Aktifkan mikrofon lewat layar panggilan.",
        "read_latest_message" to "Membaca isi pesan butuh akses notifikasi yang belum ada di Jarvis.",
        "read_notifications" to "Membaca notifikasi butuh akses notifikasi yang belum ada di Jarvis.",
        "dismiss_notification" to "Jarvis belum bisa menghapus notifikasi.",
        "clear_notifications" to "Jarvis belum bisa membersihkan notifikasi. Buka panel notifikasi lalu ketuk Hapus semua.",
        "share_contact" to "Jarvis belum bisa membagikan kontak.",
        "copy_phone_number" to "Jarvis belum bisa menyalin nomor telepon.",
        "undo" to "Android tidak menyediakan perintah urungkan untuk aplikasi lain.",
        "redo" to "Android tidak menyediakan perintah ulangi untuk aplikasi lain.",
        "uppercase_next" to "Ubah huruf kapital belum didukung. Ucapkan teksnya dengan huruf yang diinginkan.",
        "lowercase_selection" to "Ubah huruf kecil belum didukung.",
        "save_draft" to "Simpan draf dilakukan oleh aplikasi pesannya sendiri.",
        "captions_on" to "Subtitel diatur dari pengaturan aksesibilitas atau pemutarnya.",
        "captions_off" to "Subtitel diatur dari pengaturan aksesibilitas atau pemutarnya.",
        "set_audio_balance" to "Keseimbangan audio ada di pengaturan aksesibilitas.",
        "route_to_speaker" to "Perpindahan output audio diatur dari panel media.",
        "route_to_headset" to "Perpindahan output audio diatur dari panel media.",
        "schedule_dnd" to "Jadwal Jangan Ganggu belum didukung. Atur lewat pengaturan Jangan Ganggu.",
        "find_app" to "Pencarian aplikasi belum didukung. Tambahkan aplikasinya lewat tombol Tambah aplikasi.",
        "search_device" to "Pencarian di ponsel belum didukung.",
        "open_link" to "Jarvis belum bisa membuka tautan dari ucapan.",
        "wake_screen" to "Android tidak mengizinkan aplikasi biasa menyalakan layar.",
        "open_notes" to "Aplikasi catatan berbeda di tiap HP. Tambahkan aplikasi catatanmu lewat tombol Tambah aplikasi lalu beri nama panggilan.",
        "stop_alarm" to "Matikan alarm yang berbunyi lewat tombol di layar.",
        "snooze_alarm" to "Tunda alarm lewat tombol di layar.",
        "create_reminder" to "Pengingat belum didukung. Coba atur alarm atau timer.",
        "search_notes" to "Pencarian catatan belum didukung.",
        "stop_video" to "Hentikan rekaman lewat tombol di aplikasi kamera.",
        "open_qr_scanner" to "Buka kamera; kebanyakan kamera HP bisa memindai kode QR otomatis.",
        "request_confirmation" to "Saya sudah meminta konfirmasi lewat layar untuk panggilan dan pesan.",
        "cancel_last_command" to "Tidak ada perintah yang bisa dibatalkan.",
        "spell_word" to "Sebutkan katanya, misalnya: eja kata selamat.",
        "read_selected_text" to "Pilih dulu teks yang mau dibacakan."
    )

    private fun say(msg: String) = Outcome(msg, false)
    private fun ask(msg: String) = Outcome(msg, true)

    private fun launch(ctx: Context, i: Intent): Boolean = try {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        true
    } catch (_: Exception) {
        false
    }

    private fun page(ctx: Context, i: Intent, msg: String): Outcome =
        if (launch(ctx, i)) say(msg) else say("Tidak ada aplikasi di HP ini yang bisa menangani itu.")

    private fun selector(category: String) = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category)

    private fun audio(ctx: Context) = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun access(action: Int, okMsg: String): Outcome {
        val svc = JarvisAccessibilityService.instance ?: return say(NEED_ACCESS)
        return if (svc.global(action)) say(okMsg) else say("Perintah itu gagal dijalankan.")
    }

    private fun edit(okMsg: String, block: (JarvisAccessibilityService) -> Boolean): Outcome {
        val svc = JarvisAccessibilityService.instance ?: return say(NEED_ACCESS)
        return if (block(svc)) say(okMsg) else say(NO_FIELD)
    }

    fun run(ctx: Context, action: String, raw: String, p: Map<String, String> = emptyMap()): Outcome {
        val text = raw.lowercase(Locale.getDefault())
        return when (action) {

            // ---- Buka aplikasi sistem ----
            "open_settings" -> page(ctx, Intent(Settings.ACTION_SETTINGS), "Membuka pengaturan.")
            "open_camera" -> page(ctx, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Membuka kamera.")
            "capture_photo" -> page(ctx, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Membuka kamera. Tekan tombol rana untuk mengambil foto.")
            "start_video" -> page(ctx, Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA), "Membuka kamera video. Tekan rekam untuk mulai.")
            "open_qr_scanner" -> page(ctx, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), unsupported.getValue(action))
            "open_messages" -> page(ctx, selector(Intent.CATEGORY_APP_MESSAGING), "Membuka pesan.")
            "open_phone" -> page(ctx, Intent(Intent.ACTION_DIAL), "Membuka telepon.")
            "open_contacts", "search_contact" -> page(ctx, Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI), "Membuka kontak.")
            "open_calendar" -> page(ctx, selector(Intent.CATEGORY_APP_CALENDAR), "Membuka kalender.")
            "open_calculator" -> page(ctx, selector(Intent.CATEGORY_APP_CALCULATOR), "Membuka kalkulator.")
            "open_browser" -> page(ctx, selector(Intent.CATEGORY_APP_BROWSER), "Membuka browser.")
            "open_maps" -> page(ctx, selector(Intent.CATEGORY_APP_MAPS), "Membuka peta.")
            "open_gallery" -> page(ctx, selector(Intent.CATEGORY_APP_GALLERY), "Membuka galeri.")
            "open_file_manager" -> page(ctx, Intent(DownloadManager.ACTION_VIEW_DOWNLOADS), "Membuka daftar unduhan dan berkas.")
            "open_clock" -> page(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS), "Membuka jam.")
            "open_email" -> page(ctx, selector(Intent.CATEGORY_APP_EMAIL), "Membuka email.")
            "compose_email", "send_email" -> page(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")), "Membuka email baru. Tekan kirim sendiri setelah selesai.")
            "show_recent_calls" -> page(ctx, Intent(Intent.ACTION_VIEW).setType(CallLog.Calls.CONTENT_TYPE), "Membuka riwayat panggilan.")
            "open_app" -> ask("Aplikasi apa yang mau dibuka? Sebutkan namanya, misalnya: buka WhatsApp.")
            "open_app_info" -> appInfo(ctx, text)

            // ---- Navigasi (aksesibilitas) ----
            "close_current_app" -> access(AccessibilityService.GLOBAL_ACTION_HOME, "Menutup aplikasi, kembali ke beranda.")
            "go_home" -> access(AccessibilityService.GLOBAL_ACTION_HOME, "Kembali ke layar utama.")
            "navigate_back" -> access(AccessibilityService.GLOBAL_ACTION_BACK, "Kembali.")
            "show_recent_apps", "switch_previous_app" -> access(AccessibilityService.GLOBAL_ACTION_RECENTS, "Menampilkan aplikasi terbaru.")
            "open_notifications" -> access(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Membuka panel notifikasi.")
            "open_quick_settings" -> access(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, "Membuka setelan cepat.")
            "open_split_screen" -> access(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN, "Mengatur layar terpisah.")
            "lock_screen" ->
                if (Build.VERSION.SDK_INT >= 28) access(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, "Mengunci layar.")
                else say("Mengunci layar butuh Android 9 ke atas.")
            "take_screenshot" ->
                if (Build.VERSION.SDK_INT >= 28) access(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, "Mengambil tangkapan layar.")
                else say("Tangkapan layar lewat suara butuh Android 9 ke atas.")

            // ---- Volume dan audio ----
            "volume_up" -> {
                audio(ctx).adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                say("Volume dinaikkan.")
            }
            "volume_down" -> {
                audio(ctx).adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                say("Volume diturunkan.")
            }
            "set_volume", "set_media_volume" -> percentVolume(ctx, AudioManager.STREAM_MUSIC, "media", text)
            "set_alarm_volume" -> percentVolume(ctx, AudioManager.STREAM_ALARM, "alarm", text)
            "set_call_volume" -> percentVolume(ctx, AudioManager.STREAM_VOICE_CALL, "panggilan", text)
            "set_notification_volume" -> percentVolume(ctx, AudioManager.STREAM_NOTIFICATION, "notifikasi", text)
            "set_volume_max" -> setStream(ctx, AudioManager.STREAM_MUSIC, 100, "media")
            "set_volume_min" -> setStream(ctx, AudioManager.STREAM_MUSIC, 0, "media")
            "mute" -> {
                audio(ctx).adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                say("Suara media dibisukan.")
            }
            "unmute" -> {
                audio(ctx).adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                say("Suara media diaktifkan.")
            }
            "get_volume_status" -> {
                val am = audio(ctx)
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val pct = if (max > 0) am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max else 0
                say("Volume media $pct persen.")
            }
            "vibrate_mode_on" -> ringer(ctx, AudioManager.RINGER_MODE_VIBRATE, "Mode getar aktif.")
            "silent_mode_on" -> ringer(ctx, AudioManager.RINGER_MODE_SILENT, "Mode senyap aktif.")
            "normal_sound_mode" -> ringer(ctx, AudioManager.RINGER_MODE_NORMAL, "Mode suara normal aktif.")
            "play_test_sound" -> {
                try {
                    RingtoneManager.getRingtone(ctx, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)).play()
                    say("Memutar suara uji.")
                } catch (_: Exception) {
                    say("Gagal memutar suara uji.")
                }
            }
            "play_audio" -> media(ctx, KeyEvent.KEYCODE_MEDIA_PLAY, "Memutar.")
            "resume_audio" -> media(ctx, KeyEvent.KEYCODE_MEDIA_PLAY, "Melanjutkan.")
            "pause_audio" -> media(ctx, KeyEvent.KEYCODE_MEDIA_PAUSE, "Dijeda.")
            "stop_audio" -> media(ctx, KeyEvent.KEYCODE_MEDIA_STOP, "Dihentikan.")
            "next_track" -> media(ctx, KeyEvent.KEYCODE_MEDIA_NEXT, "Lagu berikutnya.")
            "previous_track" -> media(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Lagu sebelumnya.")

            // ---- Koneksi dan pengaturan perangkat ----
            "get_wifi_status" -> {
                val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                say(if (wm.isWifiEnabled) "Wi-Fi aktif." else "Wi-Fi mati.")
            }
            "open_wifi_settings" -> page(ctx, Intent(Settings.ACTION_WIFI_SETTINGS), "Membuka pengaturan Wi-Fi.")
            "enable_wifi", "disable_wifi", "connect_wifi", "disconnect_wifi" ->
                internetPanel(ctx, "Android tidak mengizinkan aplikasi menyalakan atau mematikan Wi-Fi sendiri. Saya buka panelnya, tinggal ketuk.")
            "enable_mobile_data", "disable_mobile_data" ->
                internetPanel(ctx, "Android tidak mengizinkan aplikasi mengubah data seluler. Saya buka panelnya, tinggal ketuk.")
            "get_bluetooth_status" -> {
                val adapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
                say(
                    when (adapter?.isEnabled) {
                        null -> "Perangkat ini tidak punya Bluetooth."
                        true -> "Bluetooth aktif."
                        else -> "Bluetooth mati."
                    }
                )
            }
            "open_bluetooth_settings" -> page(ctx, Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Membuka pengaturan Bluetooth.")
            "enable_bluetooth", "disable_bluetooth", "pair_bluetooth", "disconnect_bluetooth" ->
                page(ctx, Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Android tidak mengizinkan aplikasi mengatur Bluetooth sendiri. Saya buka pengaturannya.")
            "enable_airplane_mode", "disable_airplane_mode" ->
                page(ctx, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS), "Android tidak mengizinkan aplikasi mengubah mode pesawat. Saya buka pengaturannya.")
            "enable_location", "disable_location", "open_location_settings" ->
                page(ctx, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS), "Membuka pengaturan lokasi.")
            "enable_hotspot", "disable_hotspot" ->
                page(ctx, Intent(Settings.ACTION_WIRELESS_SETTINGS), "Android tidak mengizinkan aplikasi mengatur hotspot. Saya buka pengaturan jaringan.")
            "enable_battery_saver" ->
                page(ctx, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), "Membuka pengaturan penghemat baterai.")
            "get_battery_status" -> say(batteryText(ctx))
            "get_storage_status" -> say(storageText())
            "open_storage_settings", "open_cache_management" ->
                page(ctx, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS), "Membuka pengaturan penyimpanan.")
            "check_system_updates" -> page(ctx, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), "Membuka info perangkat. Cari menu pembaruan sistem di sana.")
            "open_security_settings" -> page(ctx, Intent(Settings.ACTION_SECURITY_SETTINGS), "Membuka pengaturan keamanan.")
            "open_privacy_settings" -> page(ctx, Intent(Settings.ACTION_PRIVACY_SETTINGS), "Membuka pengaturan privasi.")
            "open_accessibility_settings", "screen_reader_on", "screen_reader_off", "live_caption_on" ->
                page(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), "Membuka pengaturan aksesibilitas.")
            "increase_text_size", "decrease_text_size", "dark_mode_on", "dark_mode_off" ->
                page(ctx, Intent(Settings.ACTION_DISPLAY_SETTINGS), "Android tidak mengizinkan aplikasi mengubah itu. Saya buka pengaturan tampilan.")
            "brightness_up" -> brightness(ctx) { cur -> (cur + 40).coerceAtMost(255) }
            "brightness_down" -> brightness(ctx) { cur -> (cur - 40).coerceAtLeast(10) }
            "set_brightness" -> {
                val pct = Params.percent(text)
                if (pct == null) ask("Berapa persen? Contohnya: atur kecerahan ke 60 persen.")
                else brightness(ctx) { (pct * 255 / 100).coerceIn(5, 255) }
            }
            "auto_rotate_on" -> rotation(ctx, true)
            "auto_rotate_off" -> rotation(ctx, false)
            "read_device_status" -> say(batteryText(ctx) + " " + storageText())

            // ---- Senter, timer, alarm, catatan ----
            "flashlight_on" -> torch(ctx, true)
            "flashlight_off" -> torch(ctx, false)
            "set_timer" -> {
                val sec = Params.durationSeconds(text)
                if (sec == null) ask("Berapa lama? Contohnya: atur timer 5 menit.")
                else {
                    val i = Intent(AlarmClock.ACTION_SET_TIMER)
                        .putExtra(AlarmClock.EXTRA_LENGTH, sec)
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                        .putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis")
                    page(ctx, i, "Timer " + Params.durationText(sec) + " dimulai.")
                }
            }
            "cancel_timer" -> page(ctx, Intent(AlarmClock.ACTION_DISMISS_TIMER), "Membatalkan timer.")
            "set_alarm" -> {
                val t = Params.timeOfDay(text)
                if (t == null) ask("Pukul berapa? Contohnya: atur alarm pukul 6.30 pagi.")
                else {
                    val i = Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, t.first)
                        .putExtra(AlarmClock.EXTRA_MINUTES, t.second)
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                        .putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis")
                    page(ctx, i, String.format(Locale.US, "Alarm diatur pukul %02d.%02d.", t.first, t.second))
                }
            }
            "create_note" -> {
                val body = p["isi"].orEmpty()
                if (body.isBlank()) ask("Apa isi catatannya? Contohnya: buat catatan beli susu.")
                else {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
                    page(ctx, Intent.createChooser(send, "Simpan catatan"), "Pilih aplikasi catatan untuk menyimpannya.")
                }
            }

            // ---- Komunikasi ----
            "call_number" -> {
                val number = p["nomor"] ?: Params.phone(text)
                if (number == null) ask("Nomor berapa? Sebutkan angkanya.")
                else page(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")), "Membuka telepon dengan nomor $number. Tekan panggil untuk memastikan.")
            }
            "call_contact" -> {
                val name = p["nama"].orEmpty()
                if (name.isBlank()) ask("Siapa yang mau dihubungi? Contohnya: telepon Rani.")
                else contactAction(ctx, name) { number ->
                    page(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")), "Membuka telepon untuk $name. Tekan panggil untuk memastikan.")
                }
            }
            "send_message", "compose_message", "open_chat" -> sendMessage(ctx, p)
            "dnd_on" -> dnd(ctx, true)
            "dnd_off" -> dnd(ctx, false)

            // ---- Mengetik dengan suara (aksesibilitas) ----
            "start_dictation" -> {
                Dictation.active = true
                ask("Mode dikte aktif. Ucapkan teksnya. Katakan selesai untuk berhenti.")
            }
            "stop_dictation" -> {
                Dictation.active = false
                say("Dikte selesai.")
            }
            "type_text" -> {
                val t = p["teks"].orEmpty()
                if (t.isBlank()) ask("Apa yang mau diketik? Contohnya: ketik halo apa kabar.")
                else edit("Selesai diketik.") { it.insert(t, false) }
            }
            "append_text" -> {
                val t = p["teks"].orEmpty()
                if (t.isBlank()) ask("Teks apa yang ditambahkan?")
                else edit("Teks ditambahkan.") { it.insert(t, true) }
            }
            "delete_character" -> edit("Dihapus.") { it.deleteBack("char") }
            "delete_word" -> edit("Kata dihapus.") { it.deleteBack("word") }
            "delete_line" -> edit("Baris dihapus.") { it.deleteBack("line") }
            "clear_input" -> edit("Kolom dikosongkan.") { it.clearField() }
            "insert_newline" -> edit("Baris baru.") { it.insert("\n", false) }
            "insert_space" -> edit("Spasi.") { it.insert(" ", false) }
            "insert_comma" -> edit("Koma.") { it.insert(",", false) }
            "insert_period" -> edit("Titik.") { it.insert(".", false) }
            "insert_question_mark" -> edit("Tanda tanya.") { it.insert("?", false) }
            "insert_exclamation" -> edit("Tanda seru.") { it.insert("!", false) }
            "select_all" -> edit("Semua teks dipilih.") { it.selectAll() }
            "copy_text" -> edit("Disalin.") { it.clipboard(AccessibilityNodeInfo.ACTION_COPY) }
            "cut_text" -> edit("Dipotong.") { it.clipboard(AccessibilityNodeInfo.ACTION_CUT) }
            "paste_text" -> edit("Ditempel.") { it.clipboard(AccessibilityNodeInfo.ACTION_PASTE) }
            "cursor_start" -> edit("Kursor di awal.") { it.cursorTo(true) }
            "cursor_end" -> edit("Kursor di akhir.") { it.cursorTo(false) }
            "replace_text" -> {
                val old = p["lama"].orEmpty()
                val new = p["baru"].orEmpty()
                if (old.isBlank()) ask("Kata apa yang diganti? Contohnya: ganti halo menjadi hai.")
                else edit("Sudah diganti.") { it.replace(old, new) }
            }

            else -> say(unsupported[action] ?: "Perintah itu dikenali, tetapi belum bisa saya jalankan di Android.")
        }
    }

    // ---------------- Pembantu ----------------

    private fun appInfo(ctx: Context, text: String): Outcome {
        val apps = Prefs.apps(ctx)
        val app = apps.firstOrNull { a -> a.label.split(',').any { it.trim().isNotEmpty() && text.contains(it.trim().lowercase()) } }
            ?: return say("Sebutkan nama aplikasinya yang ada di daftar saya.")
        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.pkg}"))
        return page(ctx, i, "Membuka info aplikasi.")
    }

    private fun percentVolume(ctx: Context, stream: Int, name: String, text: String): Outcome {
        val pct = Params.percent(text) ?: return ask("Berapa persen? Contohnya: atur volume ke 50 persen.")
        return setStream(ctx, stream, pct, name)
    }

    private fun setStream(ctx: Context, stream: Int, pct: Int, name: String): Outcome {
        val am = audio(ctx)
        val max = am.getStreamMaxVolume(stream)
        return try {
            am.setStreamVolume(stream, (pct * max / 100.0).roundToInt(), AudioManager.FLAG_SHOW_UI)
            say("Volume $name $pct persen.")
        } catch (_: SecurityException) {
            say("Android menolak mengubah volume $name saat mode Jangan Ganggu aktif.")
        }
    }

    private fun ringer(ctx: Context, mode: Int, okMsg: String): Outcome = try {
        audio(ctx).ringerMode = mode
        say(okMsg)
    } catch (_: SecurityException) {
        launch(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        say("Izinkan Jarvis mengatur Jangan Ganggu di layar yang saya buka, lalu ulangi perintahnya.")
    }

    private fun media(ctx: Context, code: Int, msg: String): Outcome {
        val am = audio(ctx)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return say(msg)
    }

    private fun internetPanel(ctx: Context, msg: String): Outcome {
        val i = if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        else Intent(Settings.ACTION_WIRELESS_SETTINGS)
        return page(ctx, i, msg)
    }

    private fun needWriteSettings(ctx: Context): Outcome? {
        if (Settings.System.canWrite(ctx)) return null
        launch(ctx, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}")))
        return say("Izinkan Jarvis mengubah pengaturan sistem di layar yang saya buka, lalu ulangi perintahnya.")
    }

    private fun brightness(ctx: Context, calc: (Int) -> Int): Outcome {
        needWriteSettings(ctx)?.let { return it }
        val cr = ctx.contentResolver
        val cur = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
        val v = calc(cur)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, v)
        return say("Kecerahan ${v * 100 / 255} persen.")
    }

    private fun rotation(ctx: Context, on: Boolean): Outcome {
        needWriteSettings(ctx)?.let { return it }
        Settings.System.putInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0)
        return say(if (on) "Rotasi otomatis aktif." else "Rotasi dikunci.")
    }

    private fun dnd(ctx: Context, on: Boolean): Outcome {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            launch(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return say("Izinkan Jarvis mengatur Jangan Ganggu di layar yang saya buka, lalu ulangi perintahnya.")
        }
        nm.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return say(if (on) "Jangan Ganggu aktif." else "Jangan Ganggu dimatikan.")
    }

    private fun torch(ctx: Context, on: Boolean): Outcome {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        return try {
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return say("Perangkat ini tidak punya senter.")
            cm.setTorchMode(id, on)
            say(if (on) "Senter menyala." else "Senter mati.")
        } catch (_: Exception) {
            say("Senter gagal diubah. Mungkin kamera sedang dipakai aplikasi lain.")
        }
    }

    private fun batteryText(ctx: Context): String {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        if (level < 0 || scale <= 0) return "Saya tidak bisa membaca status baterai."
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return "Baterai ${level * 100 / scale} persen" + if (charging) ", sedang diisi daya." else "."
    }

    private fun storageText(): String {
        val st = StatFs(Environment.getDataDirectory().path)
        val free = st.availableBytes / 1.0e9
        val total = st.totalBytes / 1.0e9
        return String.format(Locale("id", "ID"), "Ruang penyimpanan kosong %.1f GB dari %.1f GB.", free, total)
    }

    /** Mencari nomor kontak (butuh izin kontak), lalu menjalankan [then] dengan nomornya. */
    private const val PKG_WA = "com.whatsapp"
    private const val PKG_WAB = "com.whatsapp.w4b"
    private const val PKG_MESSENGER = "com.facebook.orca"
    private const val PKG_DISCORD = "com.discord"

    private fun installed(ctx: Context, pkg: String) = ctx.packageManager.getLaunchIntentForPackage(pkg) != null

    /** Nomor ke format internasional untuk tautan WhatsApp. */
    private fun international(ctx: Context, number: String): String {
        val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
        val iso = (tm?.simCountryIso?.takeIf { it.isNotBlank() } ?: "id").uppercase(Locale.ROOT)
        val e164 = try {
            android.telephony.PhoneNumberUtils.formatNumberToE164(number, iso)
        } catch (_: Exception) {
            null
        }
        return (e164 ?: number).filter { it.isDigit() }
    }

    /**
     * Menyiapkan pesan di WhatsApp, WhatsApp Business, Messenger, Discord, atau SMS. Aplikasi hanya membuka
     * layar tulis dengan isi terisi; pengguna menekan tombol kirim sendiri.
     */
    private fun sendMessage(ctx: Context, p: Map<String, String>): Outcome {
        var name = p["nama"].orEmpty()
        var body = p["isi"].orEmpty()
        if (name.isBlank()) return ask("Kirim ke siapa? Contohnya: kirim ke Rani saya sudah sampai.")

        // Pilih aplikasi: yang disebut, lalu bawaan di Pengaturan, lalu yang terpasang.
        var app = p["app"] ?: Prefs.msgApp(ctx)
        if (app == "wa" && !installed(ctx, PKG_WA) && installed(ctx, PKG_WAB)) app = "wab"
        val pkg = when (app) {
            "wa" -> PKG_WA
            "wab" -> PKG_WAB
            "messenger" -> PKG_MESSENGER
            "discord" -> PKG_DISCORD
            else -> null
        }
        val label = when (app) {
            "wa" -> "WhatsApp"
            "wab" -> "WhatsApp Business"
            "messenger" -> "Messenger"
            "discord" -> "Discord"
            else -> "SMS"
        }
        if (pkg != null && !installed(ctx, pkg)) return say("$label belum terpasang di HP ini.")

        // Nomor hanya perlu untuk WhatsApp dan SMS; Messenger dan Discord memilih penerima di dalam aplikasinya.
        var number: String? = null
        if (app == "wa" || app == "wab" || app == "sms") {
            if (ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                return say("Izinkan akses kontak di Pengaturan Jarvis dulu, lalu ulangi perintahnya.")
            }
            // Nama dua kata ("Pak Budi") dicoba dulu; jika tidak ada, pakai satu kata.
            number = p["nama2"]?.let { findNumber(ctx, it) }
            if (number != null) {
                name = p["nama2"].orEmpty()
                body = p["isi2"].orEmpty()
            } else {
                number = findNumber(ctx, name)
            }
        }

        val intent: Intent = when (app) {
            "sms" -> Intent(Intent.ACTION_SENDTO, Uri.parse(if (number != null) "smsto:$number" else "smsto:"))
                .putExtra("sms_body", body)
            "wa", "wab" ->
                if (number != null) {
                    val url = "https://wa.me/" + international(ctx, number) + "?text=" + Uri.encode(body)
                    Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)
                } else {
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body).setPackage(pkg)
                }
            else ->
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body).setPackage(pkg)
        }
        val msg = when {
            body.isBlank() && number != null -> "Membuka $label untuk $name."
            number != null -> "Sudah ditulis untuk $name di $label. Tekan kirim untuk mengirim."
            app == "messenger" || app == "discord" -> "Pilih penerimanya di $label, lalu tekan kirim."
            else -> "Kontak $name tidak ditemukan. Pilih penerimanya sendiri di $label."
        }
        return page(ctx, intent, msg)
    }

    private fun findNumber(ctx: Context, name: String): String? {
        val uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(name))
        var number: String? = null
        try {
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use {
                if (it.moveToFirst()) number = it.getString(0)
            }
        } catch (_: Exception) {
        }
        return number
    }

    private fun contactAction(ctx: Context, name: String, then: (String) -> Outcome): Outcome {
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return say("Izinkan akses kontak di Pengaturan Jarvis dulu, lalu ulangi perintahnya.")
        }
        val uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(name))
        var number: String? = null
        try {
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use {
                if (it.moveToFirst()) number = it.getString(0)
            }
        } catch (_: Exception) {
        }
        val n = number ?: return say("Kontak $name tidak ditemukan.")
        return then(n)
    }
}
