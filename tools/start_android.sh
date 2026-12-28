#!/bin/bash
# Starts Android 13 in a container on an Arm Linux machine, with a screen like the Ayn Thor's main
# one, and waits until it is ready. For automated builds on GitHub's Arm machines.
# The container is redroid, an open-source Android build: https://github.com/remote-android/redroid-doc
set -euo pipefail

sudo apt-get update -q > /dev/null
sudo apt-get install -y -q adb > /dev/null
# Android's "binder" driver. Ubuntu kernels before 7.0 keep it in a separate package.
sudo apt-get install -y -q "linux-modules-extra-$(uname -r)" > /dev/null 2>&1 || true
if ! sudo modprobe binder_linux devices=binder,hwbinder,vndbinder; then
    echo "This kernel ($(uname -r)) has no binder driver"
    grep -E "ANDROID_BINDER|CONFIG_KVM=" "/boot/config-$(uname -r)" || true
    ls -l /dev/kvm /dev/binder* 2>&1 || true
    apt-cache search "linux-modules.*$(uname -r)" || true
    exit 1
fi
sudo modprobe uinput || echo "No uinput: a made-up gamepad won't be possible"

# The shared storage of real devices ignores upper and lower case. An ordinary folder here doesn't, so
# Android's media folder goes on a small disk that does. The file only takes up as much as is written to it.
# The "2" is a setting that mkfs has no name for yet: don't go through the whole folder if a name isn't
# there. Linux does that since 2025, to find files from before a change in how it ignores case. Android
# devices with an older kernel, such as the Thor, shouldn't.
storage=()
if truncate -s 24G /tmp/storage.img && mkfs.ext4 -q -O casefold,^metadata_csum -E encoding=utf8 /tmp/storage.img \
        && printf '\2' | dd of=/tmp/storage.img bs=1 seek=$((1024 + 0x27E)) conv=notrunc status=none \
        && sudo mkdir -p /mnt/storage && sudo mount -o loop /tmp/storage.img /mnt/storage \
        && sudo mkdir -p /mnt/storage/media && sudo chattr +F /mnt/storage/media; then
    storage=(-v /mnt/storage/media:/data/media)
else
    echo "Shared storage tells upper and lower case apart here, unlike on real devices"
fi

sudo docker run -d --name android --privileged -p 5555:5555 "${storage[@]}" redroid/redroid:13.0.0_64only-latest \
    androidboot.redroid_width=1920 androidboot.redroid_height=1080 androidboot.redroid_dpi=420 \
    androidboot.redroid_gpu_mode=guest androidboot.use_memfd=1 > /dev/null 2>&1

# adb also finds the container by itself, under a second name, so later commands have to say which one
export ANDROID_SERIAL=localhost:5555
[ -z "${GITHUB_ENV:-}" ] || echo "ANDROID_SERIAL=$ANDROID_SERIAL" >> "$GITHUB_ENV"
for _ in $(seq 1 60); do
    adb connect localhost:5555 > /dev/null 2>&1 || true
    [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && READY=1 && break
    sleep 3
done
if [ -z "${READY:-}" ]; then
    echo "Android didn't start: $(sudo docker ps -a --format '{{.Status}}')"
    adb devices
    sudo docker exec android getprop | grep -E "init.svc.(zygote|surfaceflinger|servicemanager|netd|vold|bpfloader|adbd)|boot_completed" || true
    sudo docker exec android logcat -d -b crash 2>&1 | grep -v -i bluetooth | grep -E "Fatal|Abort|Cmdline|Exception|Error|#0[0-4]" | tail -40 || true
    exit 1
fi

# For the made-up gamepad in try_launcher.py. An ordinary device does both of these by itself:
# it lets the test tools make input devices, and it notices new ones.
sudo docker exec android chmod 666 /dev/uinput || true
sudo docker exec -d android sh -c '
    umask 0
    while sleep 1; do
        for device in /sys/class/input/event*; do
            node=/dev/input/$(basename $device)
            [ "$(cat $device/device/name)" = "Made-up gamepad" ] && [ ! -e $node ] || continue
            mknod -m 666 $node c $(cat $device/dev | tr : " ")
        done
    done'

for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
    adb shell settings put global $setting 0
done
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
echo "Ready: Android $(adb shell getprop ro.build.version.release) for $(adb shell getprop ro.product.cpu.abilist), Linux $(uname -r)"
