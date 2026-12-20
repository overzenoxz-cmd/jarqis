# Jarvis Assistant (Android, Kotlin)

Asisten suara untuk Android. Sistem hanya aktif setelah kata kunci **"Jarvis"** terdengar.

## Fitur

- Wake word "Jarvis" offline (Vosk, tanpa akun atau API key) lewat foreground service. Model suara kecil (sekitar 40 MB) diunduh otomatis oleh workflow Actions saat build; untuk build lokal di Android Studio, unduh `vosk-model-small-en-us-0.15` dari alphacephei.com/vosk/models dan taruh isinya di `app/src/main/assets/model-en`.
- UI melayang (overlay) muncul saat dipanggil.
- Perintah suara: `Jarvis buka <nama app>` dan `Jarvis tutup <nama app>` untuk app yang ditambahkan manual (nama bisa diganti), plus fitur HP dari kamus (volume, senter, alarm, telepon, mengetik dengan suara, dll).
- Suara AI: Text-to-Speech Android (bahasa Indonesia, nada berat).
- Keamanan lapis kedua: password (hash PBKDF2) + sidik jari / wajah lewat BiometricPrompt sistem.
  - Layar utama Jarvis bisa dikunci.
  - Tiap app di daftar bisa ditandai "kunci": membukanya lewat Jarvis butuh verifikasi dulu.

## Perintah offline (tanpa API key)

Tidak ada API key dan tidak ada izin internet di app ini. Semua perintah dicocokkan di HP:

- `assets/commands.tsv`: 200 contoh perintah dari *Jarvis_Kamus_Fitur_HP_200_Baris* (format `aksi<TAB>ucapan`). `commands_extra.tsv`: tambahan sendiri. Boleh diedit; setelah mengubah file, build ulang.
- `assets/kamus.tsv`: 238 pasangan kosakata inti (Indonesia-Inggris) dari *Kamus_Jarvis_AI_10000plus*. Dipakai untuk "terjemahkan selamat ke bahasa Inggris". Sisa isi kamus itu berupa kalimat templat tanpa jawaban, jadi tidak dipakai untuk ngobrol bebas.
- Obrolan ringan (sapaan, jam, tanggal, hitung "berapa 5 tambah 3", "kamu bisa apa") ditulis langsung di `SmallTalk.kt`.
- Pencocok memakai skor kemiripan kata, jadi ucapan tidak harus persis sama dengan contoh.

Contoh: "buka kamera", "atur volume 50 persen", "nyalakan senter", "atur alarm jam 6 pagi", "timer 5 menit", "ketik halo apa kabar", "mulai dikte", "telepon Rani", "kirim pesan ke Rani saya sudah sampai", "catat beli susu".

Panggilan dan pesan hanya membuka dialer atau layar tulis pesan; kamu menekan tombol panggil/kirim sendiri.

## Kirim ke WhatsApp, WA Business, Messenger, Discord, SMS

Contoh ucapan (kata "pesan" tidak wajib):

- `kirim ke Rani saya sudah sampai` memakai aplikasi bawaan (Pengaturan > Aplikasi kirim bawaan).
- `kirim wa ke Rani ...`, `kirim ke Rani lewat wa ...`, `kirim whatsapp bisnis ke Rani ...`
- `kirim messenger ke Rani ...`, `kirim discord ke Doni ...`, `kirim sms ke Rani ...`

WhatsApp dan WA Business membuka chat dengan nomor dari kontak dan isi sudah terisi. Messenger dan Discord tidak punya cara resmi membuka chat tertentu dari app lain, jadi Jarvis membuka aplikasinya dengan teks siap kirim dan kamu memilih penerimanya. Di semuanya kamu menekan tombol kirim sendiri; Jarvis tidak mengirim otomatis.

Mengetik ke kolom teks juga tanpa kata "pesan": `ketik halo apa kabar`.

## Gulir layar (TikTok, dll.)

Jarvis menggeser layar lewat layanan aksesibilitas. Ucapkan `scroll bawah`, `scroll atas`, `scroll kiri`, `scroll kanan` (juga `gulir`, `geser`), boleh dengan jumlah: `scroll bawah 3 kali`. `video berikutnya` = bawah, `video sebelumnya` = atas.
Arah mengikuti isi layar: "bawah" = lihat isi yang lebih bawah, yaitu video TikTok berikutnya.
Setelah perintah gulir pertama, Jarvis masuk **mode gulir**: cukup ucapkan `bawah`, `atas`, `kiri`, `kanan`, `lagi`; katakan `berhenti` untuk keluar. Mode berakhir sendiri saat kamu diam beberapa detik.
Catatan: suara dari video TikTok bisa mengganggu pengenalan ucapan; kecilkan volume atau pakai headset.

## Intro "Wake up Jarvis"

Ucapkan **"Wake up Jarvis"**: layar landscape memutar video intro (`res/raw/jarvis_intro.mp4`, berulang). Sentuh layar: gambar dan suara video memudar perlahan (2 detik), layar menutup, lalu Jarvis berkata "Good day for you, Mr." dan mulai mendengarkan perintah. Tombol kembali membatalkan. Nama setelah "Mr" bisa diisi di Pengaturan > Sapaan intro. Mengucapkan "Jarvis" saja tetap membuka asisten tanpa video. Untuk mengganti video, timpa file `jarvis_intro.mp4` tersebut.

## Nama panggilan aplikasi

Saat **Tambah aplikasi**, muncul kotak nama. Isi nama yang mudah diucapkan, misalnya `wa, whatsapp` (boleh beberapa nama, pisahkan dengan koma). Ketuk aplikasi di daftar > **Ganti nama panggilan** untuk mengubahnya kapan saja. Ucapan "buka wa" atau "tutup whatsapp" cocok dengan nama mana pun, tanpa peduli spasi dan huruf besar.

## Desain UI

Tampilan mengikuti skill `ui-designer`: tema gelap bergaya HUD dengan token semantik di `res/values/colors.xml` dan `dimens.xml`, skala tipografi kecil (5 gaya), komponen seragam (kartu, tombol utama/sekunder/bahaya, input), serta status yang selalu memakai teks selain warna. Target sentuh minimal 48dp, fokus terlihat, dan label terhubung ke input untuk pembaca layar. Ada keadaan kosong (daftar aplikasi) dan galat yang muncul langsung di kolom yang salah.

## Batasan Android (jujur)

- **Tutup app**: Android tidak mengizinkan app biasa mematikan app lain. Perintah "tutup" memakai Accessibility Service untuk kembali ke layar beranda.
- **Tidak bisa dilakukan Android untuk app biasa**: menyalakan/mematikan Wi-Fi, Bluetooth, mode pesawat, hotspot, dan data seluler (Jarvis membuka panel pengaturannya); menjawab, menolak, atau mengakhiri panggilan; membaca notifikasi atau isi pesan. Jarvis menjawab jujur untuk perintah ini.
- **Aksesibilitas**: izin ini dipakai untuk kembali ke beranda dan untuk mengetik/mengedit teks di kolom yang sedang fokus, hanya saat ada perintah suara. Isi layar tidak disimpan atau dikirim.
- **Pengenal perintah** (setelah kata "Jarvis") memakai pengenal ucapan bawaan Android/Google yang bisa memakai internet; kata kunci "Jarvis" sendiri offline.
- **Bukan pengganti layar kunci sistem**: verifikasi hanya berlaku untuk Jarvis dan app yang dibuka lewat Jarvis.
- Wajah memakai biometrik sistem; tersedia hanya jika perangkat mendukung dan sudah didaftarkan.
- Proyek ini belum pernah dikompilasi di lingkungan pembuatnya, jadi kemungkinan ada galat kecil saat build pertama.

## Cara pakai di Codespace

1. Upload ZIP ke Codespace, lalu: `unzip jarvis-assistant.zip && cd jarvis-assistant`
2. Push ke GitHub:
   ```
   git init && git add . && git commit -m "Jarvis"
   git branch -M main
   git remote add origin https://github.com/<user>/<repo>.git
   git push -u origin main
   ```
3. Buka tab **Actions** di GitHub, tunggu workflow "Build APK" selesai, unduh artifact `jarvis-debug-apk`, pasang di HP.

Alternatif: buka folder ini di Android Studio dan klik Run.

## Setelah terpasang

1. Buka Jarvis > **Pengaturan**: atur password dan aktifkan sakelar yang diinginkan dan izin yang kamu butuhkan (kontak, ubah pengaturan sistem, Jangan Ganggu).
2. Beri izin "tampil di atas aplikasi lain" dan aktifkan layanan aksesibilitas Jarvis.
3. Kembali ke layar utama, **Tambah Aplikasi**, lalu **Aktifkan Jarvis** (pertama kali butuh beberapa detik untuk menyiapkan model suara).
4. Coba ucapkan: "Jarvis" ... "buka WhatsApp".

## Struktur kode

| File | Fungsi |
| --- | --- |
| `JarvisService.kt` | Wake word, dengar perintah, balas suara |
| `CommandProcessor.kt` | Urutan pemrosesan ucapan, buka/tutup app dengan nama panggilan |
| `IntentMatcher.kt` | Pencocok ucapan ke kamus perintah (assets) |
| `ParamCommands.kt` | Perintah dengan isi bebas (ketik, pesan, telepon, catat) |
| `SmallTalk.kt` | Sapaan, jam, hitung, terjemahan kosakata |
| `DeviceActions.kt` | Menjalankan aksi HP lewat API resmi Android |
| `TtsManager.kt` | Suara AI (Text-to-Speech) |
| `OverlayView.kt` | UI melayang saat Jarvis dipanggil |
| `LockActivity.kt` | Verifikasi sidik jari / wajah / password |
| `SecurityManager.kt` | Hash password dan sesi verifikasi |
| `SettingsActivity.kt` | Menu pengaturan |
| `JarvisAccessibilityService.kt` | Kembali ke beranda dan mengetik/mengedit teks atas perintah suara |

## Ide pengembangan berikutnya

- Suara AI lebih natural lewat layanan TTS cloud.
- Percakapan bebas (butuh model bahasa; sengaja dibuang dari versi ini).
- Kunci otomatis app tertentu setiap kali dibuka (butuh Usage Access, tidak hanya lewat Jarvis).
