#!/bin/bash
# Starts an Android 14 emulator with an SD card and a screen like the Ayn Thor's main one, and waits
# until it is ready. For try_card.py: it can't run Windows programs, but it has an SD card, unlike
# the container that start_android.sh starts.
# Needs ANDROID_HOME, and a Linux machine with hardware virtualization.
set -euo pipefail

# Not every image can run Arm apps on a PC. The ones for Android 13 can't.
IMAGE="system-images;android-34;google_apis_playstore;x86_64"
TOOLS="$ANDROID_HOME/cmdline-tools/latest/bin"
yes | "$TOOLS/sdkmanager" --licenses > /dev/null || true
"$TOOLS/sdkmanager" "emulator" "platform-tools" "$IMAGE" > /dev/null

export ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
mkdir -p "$ANDROID_AVD_HOME"
echo no | "$TOOLS/avdmanager" create avd --force --name thor --package "$IMAGE" --sdcard 512M > /dev/null
cat >> "$ANDROID_AVD_HOME/thor.avd/config.ini" <<'INI'
hw.lcd.width=1920
hw.lcd.height=1080
hw.lcd.density=420
hw.initialOrientation=landscape
hw.ramSize=6144
hw.cpu.ncore=4
hw.keyboard=yes
hw.gpu.enabled=yes
hw.sdCard=yes
disk.dataPartition.size=8G
INI

ADB="$ANDROID_HOME/platform-tools/adb"
# Now and then it doesn't come up the first time
for try in 1 2; do
    # The emulator only trusts the key that is there when it starts, which this creates
    "$ADB" kill-server 2>/dev/null || true
    "$ADB" start-server
    nohup "$ANDROID_HOME/emulator/emulator" -avd thor -no-window -no-audio -no-boot-anim -no-snapshot \
        -no-metrics -gpu swiftshader_indirect > emulator.log 2>&1 &
    EMULATOR=$!
    timeout 180 "$ADB" wait-for-device && READY=1 && break
    echo "The emulator didn't come up (try $try):"
    tail -15 emulator.log
    kill -9 "$EMULATOR" 2>/dev/null || true
    pkill -9 -f qemu-system || true
    rm -f "$ANDROID_AVD_HOME"/thor.avd/*.lock
    sleep 5
done
[ -n "${READY:-}" ] || exit 1
for _ in $(seq 1 100); do
    [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
    sleep 3
done
"$ADB" shell settings put global window_animation_scale 0
"$ADB" shell settings put global transition_animation_scale 0
"$ADB" shell settings put global animator_duration_scale 0
"$ADB" shell input keyevent 82
# The card takes a little longer than the rest
for _ in $(seq 1 30); do
    "$ADB" shell sm list-volumes 2>/dev/null | grep -q "^public.* mounted" && break
    sleep 2
done
# Within the first minute, Android puts on its theme, and restarts all open apps for that. A question that the
# app asks at that moment would be gone. So wait until nothing like that has happened for a while
changes() { "$ADB" logcat -d -b events 2>/dev/null | grep -c "configuration_changed" || true; }
last=$(changes) quiet=0
for _ in $(seq 1 48); do
    sleep 5
    now=$(changes)
    if [ "$now" = "$last" ]; then quiet=$((quiet + 5)); else quiet=0 last=$now; fi
    [ "$quiet" -lt 60 ] || break
done
"$ADB" logcat -d -b events 2>/dev/null | grep "configuration_changed" | tail -5 || true
echo "Emulator ready: Android $("$ADB" shell getprop ro.build.version.release), $("$ADB" shell getprop ro.product.cpu.abilist)"
