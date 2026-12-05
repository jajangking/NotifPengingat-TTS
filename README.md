# Baca Notif & Pengingat

Aplikasi Android (Kotlin + Jetpack Compose) yang:

1. **Membaca notifikasi masuk** (misalnya WhatsApp) melalui `NotificationListenerService`, lalu menyimpannya ke database lokal (Room). Ada tab **Notifikasi** dengan filter "WhatsApp saja".
2. **Membacakan notifikasi dengan TTS** — setiap notifikasi masuk langsung dituturkan (nama aplikasi + judul + isi) lewat speaker/headset Bluetooth. Cocok dipakai saat berkendara tanpa membuka HP.
3. **Membuat pengingat dengan input jam sederhana** (`19.00`, `21.00`) melalui `AlarmManager`. Saat jam tiba, muncul notifikasi **dan suara TTS**: *"Sekarang jam 19.00. Judul pengingat…"*. Kalau jam sudah lewat, otomatis dipasang besok. Ada juga tombol cepat `+5 menit` / `+1 jam`.
4. **CLI lokal lewat adb shell** untuk melihat data, menambah pengingat, dan menguji TTS (hanya aktif di build debug).

## Cara menjalankan

1. Buka folder ini dengan **Android Studio** (Min SDK 26, target/compile SDK 36).
2. Biarkan Gradle Sync selesai (wrapper akan mengunduh Gradle 8.13 otomatis).
3. Jalankan ke emulator/HP via tombol **Run**.

Atau lewat terminal (butuh Android SDK & `ANDROID_HOME`):

```bash
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Izin yang harus diaktifkan pengguna

| Izin | Fungsi | Cara |
| --- | --- | --- |
| **Notification access** | Membaca isi notifikasi masuk | Tab Notifikasi → tombol "Buka pengaturan akses notifikasi" → aktifkan aplikasi ini |
| **Post notifications** (Android 13+) | Menampilkan notifikasi pengingat | Diminta otomatis saat aplikasi dibuka |
| **Alarm & reminder** (Android 12+) | Alarm tepat waktu | Tab Pengingat → tombol "Buka pengaturan alarm" bila muncul |

Tanpa "Notification access", sistem Android tidak mengizinkan aplikasi apa pun membaca notifikasi — ini bukan bug, melainkan pembatasan keamanan Android.

## TTS (baca notifikasi dengan suara)

- Aktif **default**, dengan **filter WhatsApp saja** (paket `com.whatsapp` dan `com.whatsapp.w4b`). Notifikasi aplikasi lain tetap tersimpan di tab Notifikasi, tapi **tidak dibacakan**. Filter bisa dimatikan/diubah lewat chip di tab Notifikasi atau CLI.
- Kalau ingin suara hanya keluar saat headset/Bluetooth tersambung: `tts headset on` (default `off`, jadi selalu bersuara).
- Mesin TTS harus tersedia di HP (di perangkat uji terdeteksi *Pengenalan dan Sintesis Ucapan dari Google*).
- **Tab Suara**: pilih suara TTS, aktif/nonaktifkan TTS, filter hanya suara **Bahasa Indonesia (`id`)** (default aktif), tombol *Pakai suara ID* dan *Tes suara*.
- Opsi **Kapan TTS bersuara**: `Selalu` / `Headset` (kabel atau Bluetooth) / **`Bluetooth saja`**. Notifikasi tetap tersimpan; suara hanya keluar saat perangkat yang dipilih tersambung. Berlaku juga untuk pengingat.
- Kalau HP tidak punya suara `id`, matikan filter “Hanya Bahasa Indonesia” untuk melihat suara lain.
- Volume mengikuti **volume media**, jadi naikkan volume media saat berkendara.

## CLI lewat adb shell (debug build)

Perintah dikirim sebagai broadcast. Gunakan flag `-f 0x01000000` dan bungkus perintah dengan tanda kutip di dalam `adb shell`:

```bash
adb -s 192.168.1.28:37487 shell 'am broadcast -a com.example.notifpengingat.CLI \
  -f 0x01000000 --user 0 --es cmd "status"'
adb -s 192.168.1.28:37487 logcat -d | grep NotifCLI
```

Perintah yang tersedia:

| Perintah | Fungsi |
| --- | --- |
| `help` | Daftar perintah |
| `heartbeat on\|off\|status\|now` | Alarm denyut 30 detik (default aktif) / matikan / cek / picu manual |
| `status` | Status izin, jumlah notifikasi & pengingat |
| `notif list [n]` / `notif clear` | Lihat / hapus notifikasi tersimpan |
| `reminder list` | Lihat pengingat |
| `reminder add --title X --note Y --time 19.00 [--repeat daily]` | Pengingat jam 19.00 / `--in 10` / `--at MILLIS`; ulang harian dengan `--repeat daily` |
| `reminder fire ID` / `reminder delete ID` | Uji bunyi / hapus pengingat |
| `tts on` / `tts off` | Aktif/nonaktifkan TTS |
| `tts headset always\|on\|bluetooth` | Selalu / headset (kabel/BT) / **khusus Bluetooth** |
| `tts filter on\|off` | Aktif/nonaktifkan filter package |
| `tts filter whatsapp` | Kembali ke WhatsApp saja |
| `tts filter add --package com.whatsapp` | Tambah package yang boleh dibacakan |
| `tts filter list` | Lihat daftar package |
| `tts music pause\|duck` | Musik dijeda / **ducking (default)** saat TTS |
| `tts lang id\|all` | Filter suara Indonesia / semua bahasa |
| `tts voice list` | Daftar suara (sesuai filter bahasa) |
| `tts voice set --name NAMA` | Pilih suara |
| `tts voice id` | Otomatis pakai suara Indonesia terbaik |
| `tts status` | Cek mesin TTS, suara, & filter |
| `tts test --text "Halo"` | Uji membacakan teks |

## Audit background (Infinix/Transsion, Android 16)

Ada dua lapisan yang mem-blokir aplikasi saat ditutup:

1. **AppOps audio** (`TAKE_AUDIO_FOCUS`, `CONTROL_AUDIO`, `CONTROL_AUDIO_PARTIAL` = `foreground`) → Google TTS di-mute saat background:
   ```
   AS.AudioService: AudioHardening background playback would be muted for com.google.android.tts
   ```
   `fix-background.sh` mengubah AppOps ini menjadi `allow`.
2. **XOS Hiber freeze** (bukan sekadar AOSP cached-apps freezer). XOS membekukan UID di level cgroup:
   ```
   /sys/fs/cgroup/apps/uid_10176/cgroup.freeze = 1
   Usf_Hiber/stateManager: freeze uid: 10176 com.example.notifpengingat
   ```
   Selama beku, `onNotificationPosted()`, timer, dan log aplikasi tidak jalan. Yang aneh:
   `dumpsys activity` tetap melaporkan `isFrozen=false` dan status proses `S`, jadi ini bukan
   freezer AOSP biasa. `settings put global cached_apps_freezer disabled` **tidak cukup**;
   XOS Hiber (`ro.tran.hiber.support=1`) tetap membekukan.

Mengunci kartu di Recents dan menambahkan aplikasi ke **Protected apps** Phone Master
**tidak mencegah Hiber freeze**. Lock Recents hanya mencegah kartu ter-swipe; Protected apps
tidak masuk whitelist Hiber. Tanpa root, Hiber tidak bisa dimatikan
(`persist.sys.tran.hiber.*` tidak bisa diubah, service `hiber` tidak bisa dikendalikan).

### Workaround: alarm denyut (heartbeat)

Karena alarm XOS **membangunkan** aplikasi yang beku (`reason:alarmClock`), aplikasi memasang:

- **heartbeat tiap 30 detik** — membangunkan proses, memanggil `activeNotifications`,
  menyimpan notifikasi baru, lalu membacakannya lewat TTS;
- **watchdog tiap 5 menit** — memulihkan rantai heartbeat kalau satu alarm gagal terkirim.

Heartbeat **aktif secara default**. Delay baca maksimal sekitar 30 detik saat aplikasi beku.
Kalau ingin menghemat baterai, matikan lewat CLI `heartbeat off` (konsekuensinya notifikasi
baru tidak dibacakan sampai aplikasi dibuka). Cek status dengan `heartbeat status`.

## Troubleshooting: TTS tidak bersuara saat aplikasi ditutup (Infinix/Transsion, Android 16)

Diuji di **Infinix X6855 / Android 16 / XOS 16.3.0.155SP15**. XOS menambahkan pembatasan audio:

```
AS.AudioService: AudioHardening background playback would be muted for com.google.android.tts
TAKE_AUDIO_FOCUS / CONTROL_AUDIO: foreground
```

Solusinya (cukup sekali, tidak perlu root):

```bash
cd ~/NotifPengingat
./fix-background.sh 10.162.164.253:39147   # ganti dengan alamat adb Anda
```

Lalu di HP:
- **Phone Master → Toolbox → Auto-start management** → aktifkan aplikasi ini.
- **Phone Master → menu → Settings → Protected apps** → tambahkan aplikasi ini.
- **Settings → Battery → Power Saving Management** → matikan untuk aplikasi ini.
- Jangan pakai tombol **Force stop** (Android membekukan aplikasi sampai dibuka manual).
- (Opsional) kunci kartu aplikasi di **Recents** dengan ikon gembok supaya tidak ter-swipe.

Setelah itu notifikasi WhatsApp dibacakan walau aplikasi ditutup/minimize. Karena Hiber tetap
membekukan proses, suara bisa tertunda sampai alarm heartbeat berikutnya (maksimal ~30 detik).
Kalau notifikasi sama sekali tidak dibacakan saat aplikasi beku, cek `heartbeat status` lewat CLI
dan pastikan heartbeat `true`.

Referensi: [Transsion/Infinix background kill](https://www.olle.tech/messagealarm/blog/infinix-tecno-notifications-only-when-opened), [NotificationListenerService docs](https://developer.android.com/reference/android/service/notification/NotificationListenerService), [Foreground service behaviour](https://github.com/invertase/notifee/issues/958).

## Catatan

- Isi notifikasi yang terbaca tergantung apa yang dikirim aplikasi pengirim di `Notification.extras`. Beberapa aplikasi menyembunyikan teks tertentu atau mengirim notifikasi tanpa judul.
- Data notifikasi dan pengingat hanya disimpan lokal di perangkat (`notif-pengingat.db`), tidak dikirim ke mana pun.
- Pembaca notifikasi berjalan sebagai **foreground service** dan ada layanan penjaga (`KeepAliveService`) yang pasang ulang saat kartu aplikasi di-swipe.
- **Penting:** jangan pakai tombol **Force stop** di Settings — Android membekukan aplikasi sampai dibuka manual lagi, tidak bisa diakali aplikasi mana pun. Swipe biasa masih bisa membunuh task, tetapi alarm heartbeat + layanan penjaga akan menjadwalkan ulang; untuk hasil paling stabil, kunci kartu di Recents.
- Heartbeat bangun tiap 30 detik saat aplikasi beku. Ini trade-off baterai vs. kecepatan baca; bisa dimatikan dengan `heartbeat off`.
- Di tab **Suara** ada tombol **“Izinkan background”** untuk mematikan *Battery optimization*. Di HP Infinix/Transsion juga aktifkan **Auto-start** (Keamanan → Auto-start).
- Setelah HP restart, `BootReceiver` otomatis menyalakan layanan penjaga, memasang ulang alarm, dan mengikat ulang listener notifikasi.
- Pengingat bisa diulang tiap hari: aktifkan chip **“Ulangi tiap hari”** di dialog pengingat, atau `--repeat daily` lewat CLI. Setelah bunyi, jadwalnya otomatis bergeser ke hari berikutnya.
- Suara TTS diberi jeda ~0,9 detik (notifikasi) / ~1,2 detik (pengingat) agar tidak bertabrakan dengan bunyi notifikasi.
- Saat musik diputar, **default: ducking** — musik tetap jalan, volumenya diturunkan saat TTS bicara lalu naik lagi setelah selesai. Ada *watchdog* untuk memastikan audio focus dilepas walau mesin TTS error.
- Kalau ingin musik benar-benar dijeda, aktifkan “Jeda musik (bukan ducking)” di tab **Suara** atau pakai CLI `tts music pause`.
- Kalau notifikasi tidak dibacakan, cek logcat: ada pesan `TTS dilewati: pkg=... filter=...` yang menjelaskan alasannya (misal karena filter WhatsApp).
- Pengingat dipasang ulang otomatis setelah HP dinyalakan ulang (`BOOT_COMPLETED`) dan setiap aplikasi dibuka.
- Versi: AGP 8.13.0, Gradle 8.13, Kotlin 2.2.21, KSP 2.2.21-2.0.5, Compose BOM 2025.06.00, Room 2.7.1.
