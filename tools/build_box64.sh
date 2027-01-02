#!/bin/bash
# Builds Box64 on an Arm Linux machine, the way its makers do it for Winlator: see "ANDROID_GLIBC" in its
# release workflow. The result belongs into our app's folder.
#
#   tools/build_box64.sh box64 v0.4.4 x87-integers memory-race    # with patches from tools/box64
#
# At the end it compares how Box64 calculates with a PC. With the variable $COMMIT, for the build that goes into
# the app, it stops if that differs, or if the version isn't this commit any more.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
target=$1 version=$2
shift 2
ours=/data/data/com.aotr.app/files/rootfs

sudo apt-get update -q > /dev/null
sudo apt-get install -y -q cmake gcc-x86-64-linux-gnu libc6-dev-amd64-cross > /dev/null
# So that the finished file also runs here
[ -e "$ours" ] || { sudo mkdir -p "$ours"; sudo ln -s /lib/aarch64-linux-gnu "$ours/lib"; }
git clone -q --depth 1 --branch "$version" https://github.com/ptitSeb/box64 box64-source
commit=$(git -C box64-source rev-parse HEAD)
if [ -n "${COMMIT:-}" ] && [ "$commit" != "$COMMIT" ]; then
    echo "$version is $commit now, and not $COMMIT"
    exit 1
fi
for name in "$@"; do
    echo "With $name:"
    patch -d box64-source -p1 < "$here/box64/$name.patch"
done
# Setting the folder afterwards with patchelf only works up to version 0.14: after newer ones, Box64 crashes at the start
cmake -S box64-source -B box64-build -DARM64=1 -DWINLATOR_GLIBC=1 -DARM_DYNAREC=1 -DBAD_SIGNAL=1 \
    -DCMAKE_BUILD_TYPE=Release -DCMAKE_EXE_LINKER_FLAGS="-Wl,--dynamic-linker=$ours/lib/ld-linux-aarch64.so.1 -Wl,-rpath,$ours/lib" > /dev/null
make -C box64-build -j"$(nproc)" box64 2>&1 | grep -E "warning: unused|error|Built target box64$" | tail -5

cp box64-build/box64 "$target"
chmod 755 "$target"
ls -l "$target"
readelf -ld "$target" | grep -E "interpreter|PATH"

# Players whose game calculates differently can't play together. Box64 doesn't copy 64-bit numbers exactly through
# the x87 unit in 64-bit programs such as this one. It does in 32-bit ones, which tools/try_launcher.py checks
x86_64-linux-gnu-gcc -O2 -static -o numbers "$here/made_up_game/numbers.c"
# As com.winlator.box64.Box64PresetManager sets it for PERFORMANCE
preset="BOX64_DYNAREC_SAFEFLAGS=1 BOX64_DYNAREC_FASTNAN=1 BOX64_DYNAREC_FASTROUND=1 BOX64_DYNAREC_X87DOUBLE=0
    BOX64_DYNAREC_BIGBLOCK=3 BOX64_DYNAREC_STRONGMEM=0 BOX64_DYNAREC_FORWARD=512 BOX64_DYNAREC_CALLRET=1
    BOX64_DYNAREC_NATIVEFLAGS=1 BOX64_DYNAREC_WEAKBARRIER=2"
problems=
# The last ones leave out what only newer processors can do
for settings in "" "$preset" "BOX64_DYNAREC_NOHOSTEXT=frintts,afp,lrcpc2" "$preset BOX64_DYNAREC_NOHOSTEXT=frintts,afp,lrcpc2"; do
    rm -f numbers.txt
    # shellcheck disable=SC2086
    env BOX64_NOBANNER=1 $settings "$(realpath "$target")" ./numbers numbers.txt || echo "It doesn't run"
    if different=$(diff <(grep -v copy64 "$here/made_up_game/numbers.txt") <(grep -v copy64 numbers.txt)); then
        echo "It calculates like a PC with:" ${settings:-its own settings}
    else
        echo "It calculates differently than a PC with:" ${settings:-its own settings}
        echo "$different"
        problems=yes
    fi
done
[ -z "${COMMIT:-}" ] || [ -z "$problems" ] || exit 1
