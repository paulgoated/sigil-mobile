#!/usr/bin/env bash
# Starts the app on the emulator, searches, opens Settings > About, and fails if it crashed.
set -u
NS=io.github.rafaelvons.riff
mkdir -p shots
shot() { adb exec-out screencap -p > "shots/$1.png"; }
# Taps the element whose text or description is exactly $1.
tap() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null; adb pull -q /sdcard/ui.xml shots/ui.xml
  read -r x y < <(python3 - "$1" <<'PY'
import re, sys
for n in re.findall(r'<node [^>]*>', open('shots/ui.xml', encoding='utf-8').read()):
    if f'text="{sys.argv[1]}"' in n or f'content-desc="{sys.argv[1]}"' in n:
        a, b, c, d = map(int, re.findall(r'\d+', re.search(r'bounds="([^"]+)"', n)[1]))
        print((a + c) // 2, (b + d) // 2); break
PY
)
  if [ -z "${x:-}" ]; then echo "::warning::Not on screen: $1"; return 1; fi
  adb shell input tap "$x" "$y"; sleep 3
}
adb install -r Sigil.apk || exit 1
# test builds end in .test
PKG=$(adb shell pm list packages "$NS" | head -1 | tr -d "\r" | cut -d: -f2)
echo "Installed: $PKG"
adb logcat -c
adb shell am start -W -n $PKG/$NS.MainActivity
sleep 8; shot 1-home
tap Settings; shot 2-settings
for _ in 1 2 3 4 5; do adb shell input swipe 500 1800 500 400 200; done
sleep 2; shot 3-about
tap "Check for updates"; sleep 5; shot 4-update
adb logcat -d > shots/logcat.txt
# only our own crashes count, not those of other apps on the emulator
if grep -A25 "Process: $PKG," shots/logcat.txt; then echo "::error::The app crashed."; exit 1; fi
adb shell pidof $PKG > /dev/null || { echo "::error::The app is not running."; exit 1; }
echo "The app is running."
