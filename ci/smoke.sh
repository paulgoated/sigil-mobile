#!/usr/bin/env bash
# Starts the app on the emulator, opens Settings > About, plays a song, and fails if it crashed or can't draw glass.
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
# Play a song from the phone: glass bars over a list, and Now Playing.
python3 - <<'PY'
import math, struct, wave
w = wave.open("tone.wav", "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(8000)
w.writeframes(b"".join(struct.pack("<h", int(3000 * math.sin(i / 3))) for i in range(8000 * 90))); w.close()
PY
for i in $(seq 12); do adb push tone.wav "/sdcard/Music/Tone $i.wav" > /dev/null; done
adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null
adb shell pm grant $PKG android.permission.READ_MEDIA_AUDIO
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/$NS.MainActivity; sleep 5
tap Library
adb shell input swipe 900 480 100 480 300; sleep 1
tap "On this phone"
tap "Tone 1"; sleep 2; shot 5-list
adb shell input swipe 500 1500 500 1100 300; sleep 2; shot 6-list-scrolled
tap Home; tap Library; shot 7-list-again
tap "Open Now Playing" || tap "Tone 1"; shot 8-playing
tap Queue; shot 9-queue
adb logcat -d > shots/logcat.txt
# TEMPORARY: pictures in the log
pip install -q pillow; python3 - <<'PY'
import base64, glob, io
from PIL import Image
for f in sorted(glob.glob("shots/[5-9]*.png")):
    i = Image.open(f).convert("RGB"); i.thumbnail((720, 1200)); o = io.BytesIO(); i.save(o, "JPEG", quality=80)
    print("SHOT", f, base64.b64encode(o.getvalue()).decode())
PY
# only our own crashes count, not those of other apps on the emulator
if grep -A25 "Process: $PKG," shots/logcat.txt; then echo "::error::The app crashed."; exit 1; fi
if grep "Glass shader failed" shots/logcat.txt; then echo "::error::Android refused the glass shader."; exit 1; fi
adb shell pidof $PKG > /dev/null || { echo "::error::The app is not running."; exit 1; }
echo "The app is running."
