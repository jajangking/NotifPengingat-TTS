#!/usr/bin/env bash
# Perbaikan khusus Infinix/Transsion XOS (diuji: Infinix X6855, Android 16).
# Jalankan sekali setelah install/update. Tidak perlu root.
set -euo pipefail

DEVICE="${1:-}"
if [ -n "$DEVICE" ]; then
  ADB=(adb -s "$DEVICE")
else
  ADB=(adb)
fi

PACKAGES=(com.example.notifpengingat com.google.android.tts)
OPS=(TAKE_AUDIO_FOCUS CONTROL_AUDIO CONTROL_AUDIO_PARTIAL)

# Matikan cached apps freezer AOSP. CATATAN: di XOS ini belum cukup — Hiber Transsion
# tetap membekukan UID di level cgroup. Aplikasi mengatasinya dengan alarm heartbeat
# 30 detik yang membangunkan proses dan mengecek activeNotifications.
"${ADB[@]}" shell settings put global cached_apps_freezer disabled || true

echo " Mengizinkan audio latar belakang untuk:"
for pkg in "${PACKAGES[@]}"; do
  for op in "${OPS[@]}"; do
    "${ADB[@]}" shell appops set "$pkg" "$op" allow || true
  done
  "${ADB[@]}" shell appops set "$pkg" RUN_IN_BACKGROUND allow || true
  "${ADB[@]}" shell appops set "$pkg" RUN_ANY_IN_BACKGROUND allow || true
  "${ADB[@]}" shell dumpsys deviceidle whitelist +"$pkg" || true
  echo "  - $pkg"
done

echo
echo " Catatan: XOS Hiber tetap bisa membekukan UID walau cached_apps_freezer=disabled."
echo " Aplikasi memakai alarm heartbeat 30 detik (default aktif) untuk membangunkan"
echo " proses, membaca notifikasi aktif, lalu membacakannya. Cek dengan CLI:"
echo "   adb shell 'am broadcast -a com.example.notifpengingat.CLI -n com.example.notifpengingat/.CliReceiver -f 0x01000000 --user 0 --es cmd \"heartbeat status\"'"
echo
echo " Selesai. Sekarang buka HP dan aktifkan juga:"
echo "   Phone Master > Toolbox > Auto-start management > aktifkan aplikasi ini"
echo "   Phone Master > menu > Settings > Protected apps > tambahkan aplikasi ini"
echo "   Settings > Battery > Power Saving Management > matikan untuk aplikasi ini"
echo "   (Opsional) kunci kartu aplikasi di Recents supaya tidak ter-swipe."
echo "   Jangan gunakan tombol Force stop dari Settings."
echo "   Kalau ingin hemat baterai dan tidak butuh baca saat beku: heartbeat off."
