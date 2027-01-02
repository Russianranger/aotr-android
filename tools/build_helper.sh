#!/bin/bash
# Builds our own Windows program, gets the BFME2 Accelerator that it can load into the game from its maker's
# repository, and packs both for the app: see "Our Windows program" in docs/DEVELOPMENT.md.
#
#   tools/build_helper.sh app/ours/assets/helper.tzst
set -euo pipefail
ours=$(cd "$(dirname "$0")/../app/src/main/windows" && pwd)
commit=c993d9ac54ad5b5607e5fad1df11bf80a62e4578
archive=release/BFME2-Accelerator-2.0.zip
checksum=0d19aad6f182dac9ea23470e348b79f4cdcf977ff34ceb6564cb9eab40db6d82

folder=$(mktemp -d)
mkdir "$folder/source" "$folder/packed"
i686-w64-mingw32-gcc -O2 -Wall -mwindows -static -s -o "$folder/packed/helper.exe" "$ours"/*.c

git init -q "$folder/source"
git -C "$folder/source" fetch -q --depth 1 https://github.com/OhadBaehr/bfme2-accelerator "$commit"
git -C "$folder/source" show "$commit:$archive" > "$folder/addon.zip"
echo "$checksum  $folder/addon.zip" | sha256sum --check --quiet
unzip -q -j "$folder/addon.zip" '*/bfme2_accel.dll' -d "$folder/packed"
git -C "$folder/source" show "$commit:LICENSE" > "$folder/packed/bfme2_accel_license.txt"
cp "$ours/bfme2_accel.ini" "$ours/box64rc" "$folder/packed/"

ls -l "$folder/packed"
mkdir -p "$(dirname "$1")"
tar -C "$folder/packed" -cf - $(ls "$folder/packed") | zstd -q -19 -f -o "$1"
rm -rf "$folder"
ls -l "$1"
