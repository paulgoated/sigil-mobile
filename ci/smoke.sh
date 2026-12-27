#!/usr/bin/env bash
# Starts the app on the emulator, opens Settings > About, plays a song, and fails if it crashed or can't draw glass.
set -u
NS=io.github.rafaelvons.riff
mkdir -p shots
shot() { adb exec-out screencap -p > "shots/$1.png"; }
# Taps the first element whose text or description is exactly $1, or the last with $2, such as the bars at the bottom.
tap() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null; adb pull -q /sdcard/ui.xml shots/ui.xml
  # A slow emulator's own launcher may ask for patience.
  if [ "$1" != Wait ] && grep -q "isn't responding" shots/ui.xml; then tap Wait; tap "$@"; return; fi
  read -r x y < <(python3 - "$1" "${2:-}" <<'PY'
import re, sys
found = [n for n in re.findall(r'<node [^>]*>', open('shots/ui.xml', encoding='utf-8').read())
         if f'text="{sys.argv[1]}"' in n or f'content-desc="{sys.argv[1]}"' in n]
if found:
    a, b, c, d = map(int, re.findall(r'\d+', re.search(r'bounds="([^"]+)"', found[-1 if sys.argv[2] else 0])[1]))
    print((a + c) // 2, (b + d) // 2)
PY
)
  if [ -z "${x:-}" ]; then echo "::warning::Not on screen: $1"; return 1; fi
  adb shell input tap "$x" "$y"; sleep 3
}
# Puts twelve songs on the phone that the app may read.
songs() {
python3 - <<'PY'
import math, struct, wave
w = wave.open("tone.wav", "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(8000)
w.writeframes(b"".join(struct.pack("<h", int(3000 * math.sin(i / 3))) for i in range(8000 * 90))); w.close()
PY
# The list has the newest first, and "Tone 1" has to be in sight. Android counts in whole seconds, so it goes a bit later.
for i in $(seq 12 -1 2); do adb push tone.wav "/sdcard/Music/Tone $i.wav" > /dev/null; done
sleep 2; adb push tone.wav "/sdcard/Music/Tone 1.wav" > /dev/null
adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null
adb shell pm grant $PKG android.permission.READ_MEDIA_AUDIO
}
# A release has to install over the last one, with the same key, and find its data.
if [ "${PUBLISH:-}" = true ]; then
  PKG=$NS
  curl -fsSL -o old.apk "https://github.com/$GITHUB_REPOSITORY/releases/latest/download/Sigil.apk" && adb install old.apk || exit 1
  songs
  adb shell am start -W -n $PKG/$NS.MainActivity; sleep 8
  tap Library; adb shell input swipe 900 480 100 480 300; sleep 1
  tap "On this phone"; tap "Tone 1"; sleep 5; shot 0-old
  adb shell am force-stop $PKG
  adb install -r Sigil.apk || { echo "::error::It doesn't install over the last release."; exit 1; }
  adb logcat -c
  adb shell am start -W -n $PKG/$NS.MainActivity; sleep 8
  tap Library; tap History; shot 0-updated
  if ! tap "Tone 1" || grep -q "No history yet" shots/ui.xml; then echo "::error::The history of the last release is gone."; exit 1; fi
  adb shell am force-stop $PKG
  echo "Updated from the last release, and its history is there."
fi
adb install -r Sigil.apk || exit 1
# test builds end in .test
PKG=$(adb shell pm list packages "$NS" | head -1 | tr -d "\r" | cut -d: -f2)
echo "Installed: $PKG"
[ "${PUBLISH:-}" = true ] || adb logcat -c
adb shell am start -W -n $PKG/$NS.MainActivity
sleep 8; shot 1-home
tap Sigil last; shot 2-sigil
adb shell input swipe 500 1500 500 500 300; sleep 1 # it is below the version notes
tap "All settings"; shot 2-settings
for _ in 1 2 3 4 5; do adb shell input swipe 500 1800 500 400 200; done
sleep 2; shot 3-about
tap "Check again" || tap "Check for updates"; sleep 5; shot 4-update
# Play a song from the phone: glass bars over a list, and Now Playing.
songs
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/$NS.MainActivity; sleep 5
tap Library; tap "On this phone"
tap "Tone 1" || { shot 5-list; echo "::error::The songs on the phone don't show up."; exit 1; }
sleep 2; shot 5-list
# "state=3" or "state=PLAYING(3)", whichever way this Android writes it.
adb shell dumpsys media_session | grep -A15 "$PKG" | grep -qE "state=(PLAYING\()?3" || { echo "::error::The song doesn't play."; exit 1; }
adb shell input swipe 500 1500 500 1100 300; sleep 2; shot 6-list-scrolled
# That folded the bar, and a tap on what is left of it opens it again.
tap Library last
tap Home; tap Library; shot 7-list-again
tap "Tone 1" last; shot 8-playing
tap Queue || { echo "::error::Now Playing doesn't open."; exit 1; }
shot 9-queue
tap Lyrics; shot 9-lyrics
adb logcat -d > shots/logcat.txt
# only our own crashes count, not those of other apps on the emulator
if grep -A25 "Process: $PKG," shots/logcat.txt; then echo "::error::The app crashed."; exit 1; fi
if grep "Glass shader failed" shots/logcat.txt; then echo "::error::Android refused the glass shader."; exit 1; fi
adb shell pidof $PKG > /dev/null || { echo "::error::The app is not running."; exit 1; }
echo "The app is running."
# How fast it is here, to compare one build with another. An emulator draws slower than a phone.
adb shell am force-stop $PKG
for _ in 1 2 3 4 5 6 7; do
  sleep 2; adb shell am start -W -n $PKG/$NS.MainActivity | awk '/TotalTime/ {print $2}'; sleep 3; adb shell am force-stop $PKG
done | sort -n | awk '{a[NR]=$1} END {print "SPEED cold start, ms: middle " a[int((NR+1)/2)] ", slowest " a[NR]}'
adb shell am start -W -n $PKG/$NS.MainActivity > /dev/null; sleep 5
tap Library; tap "On this phone"; tap "Tone 1"; sleep 2
frames() { adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|Janky frames:|50th percentile|95th percentile" | grep -v gpu | tr -s ' \r\n' ' ' | sed "s/^/SPEED $1: /"; echo; }
adb shell dumpsys gfxinfo $PKG reset > /dev/null
for _ in 1 2 3 4 5 6; do adb shell input swipe 500 1500 500 900 250; adb shell input swipe 500 900 500 1500 250; done
frames "scrolling with glass"
tap "Tone 1" last; adb shell dumpsys gfxinfo $PKG reset > /dev/null; sleep 10
frames "10 s of the player"
adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS" | tr -s ' ' | sed 's/^/SPEED memory, KB:/'
