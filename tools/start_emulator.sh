#!/bin/bash
# Starts an Android 13 emulator shaped like the Ayn Thor's main screen, and waits until it is ready.
# For automated builds: needs ANDROID_HOME, and a Linux machine with hardware virtualization.
set -euo pipefail

IMAGE="system-images;android-33;google_apis;x86_64"
TOOLS="$ANDROID_HOME/cmdline-tools/latest/bin"
yes | "$TOOLS/sdkmanager" --licenses > /dev/null || true
"$TOOLS/sdkmanager" "emulator" "platform-tools" "$IMAGE" > /dev/null

export ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
mkdir -p "$ANDROID_AVD_HOME"
echo no | "$TOOLS/avdmanager" create avd --force --name thor --package "$IMAGE" > /dev/null
cat >> "$ANDROID_AVD_HOME/thor.avd/config.ini" <<'INI'
hw.lcd.width=1920
hw.lcd.height=1080
hw.lcd.density=420
hw.initialOrientation=landscape
hw.ramSize=6144
hw.cpu.ncore=4
hw.keyboard=yes
hw.gpu.enabled=yes
disk.dataPartition.size=12G
INI

nohup "$ANDROID_HOME/emulator/emulator" -avd thor -no-window -no-audio -no-boot-anim -no-snapshot \
    -no-metrics -gpu swiftshader_indirect > emulator.log 2>&1 &

ADB="$ANDROID_HOME/platform-tools/adb"
timeout 300 "$ADB" wait-for-device
for _ in $(seq 1 100); do
    [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
    sleep 3
done
"$ADB" shell settings put global window_animation_scale 0
"$ADB" shell settings put global transition_animation_scale 0
"$ADB" shell settings put global animator_duration_scale 0
"$ADB" shell input keyevent 82
echo "Emulator ready: Android $("$ADB" shell getprop ro.build.version.release), $("$ADB" shell getprop ro.product.cpu.abilist)"
