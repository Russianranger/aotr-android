#!/bin/bash
# Builds Box64 on an Arm Linux machine, the way its makers do it for Winlator: see "ANDROID_GLIBC" in its
# release workflow. The result belongs into our app's folder.
#
#   tools/build_box64.sh box64 v0.4.4 x87-integers sse-scalars    # with patches from tools/box64
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
target=$1 version=$2
shift 2
ours=/data/data/com.aotr.app/files/rootfs

sudo apt-get update -q > /dev/null
sudo apt-get install -y -q cmake patchelf > /dev/null
git clone -q --depth 1 --branch "$version" https://github.com/ptitSeb/box64 box64-source
for name in "$@"; do
    echo "With $name:"
    patch -d box64-source -p1 < "$here/box64/$name.patch"
done
cmake -S box64-source -B box64-build -DARM64=1 -DWINLATOR_GLIBC=1 -DARM_DYNAREC=1 -DBAD_SIGNAL=1 \
    -DCMAKE_BUILD_TYPE=Release > /dev/null
make -C box64-build -j"$(nproc)" box64 2>&1 | grep -E "warning: unused|error|Built target box64$" | tail -5
cp box64-build/box64 "$target"
patchelf --set-interpreter "$ours/lib/ld-linux-aarch64.so.1" --set-rpath "$ours/lib" "$target"
chmod 755 "$target"
ls -l "$target"
