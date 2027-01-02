#!/bin/bash
# Builds Box64 on an Arm Linux machine, the way its makers do it for Winlator: see "ANDROID_GLIBC" in its
# release workflow. Besides that it fetches the last version that Winlator itself offers, and gives both our
# app's folder.
#
#   tools/build_box64.sh v0.4.6 folder    # makes folder/new and folder/winlator
set -euo pipefail
version=$1 folder=$2
ours=/data/data/com.aotr.app/files/rootfs
mkdir -p "$folder"

sudo apt-get update -q > /dev/null
sudo apt-get install -y -q cmake patchelf zstd > /dev/null
git clone -q --depth 1 --branch "$version" https://github.com/ptitSeb/box64 box64-source
cmake -S box64-source -B box64-build -DARM64=1 -DWINLATOR_GLIBC=1 -DARM_DYNAREC=1 -DBAD_SIGNAL=1 \
    -DCMAKE_BUILD_TYPE=Release > /dev/null
make -C box64-build -j"$(nproc)" box64 2>&1 | tail -2
cp box64-build/box64 "$folder/new"
patchelf --set-interpreter "$ours/lib/ld-linux-aarch64.so.1" --set-rpath "$ours/lib" "$folder/new"

curl -sSfL https://github.com/brunodev85/winlator/raw/main/installable_components/box64/box64-0.4.5.tzst | tar --zstd -xO ./usr/local/bin/box64 > "$folder/winlator" \
    || curl -sSfL https://github.com/brunodev85/winlator/raw/main/installable_components/box64/box64-0.4.5.tzst | tar --zstd -xO usr/local/bin/box64 > "$folder/winlator"
# Both names have the same length
sed -i 's|/data/data/com\.winlator/|/data/data/com.aotr.app/|g' "$folder/winlator"
chmod 755 "$folder"/*
ls -l "$folder"
strings "$folder"/new "$folder"/winlator | grep -E "^Box64 arm64 v.*built" || true
