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

# Android 16 / XOS membekukan UID aplikasi yang dianggap idle (cached apps freezer).
# Ini membuat NotificationListenerService tidak menerima onNotificationPosted
# sampai aplikasi dibuka. Matikan (atau di Developer options: "Suspend cached apps" = off).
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

echo " Selesai. Sekarang buka HP dan aktifkan juga:"
echo "   Phone Master > Toolbox > Auto-start management > aktifkan aplikasi ini"
echo "   Phone Master > menu > Settings > Protected apps > tambahkan aplikasi ini"
echo "   Settings > Battery > Power Saving Management > matikan untuk aplikasi ini"
echo "   Jangan gunakan tombol Force stop dari Settings."
