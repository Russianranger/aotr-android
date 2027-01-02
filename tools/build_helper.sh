#!/bin/bash
# Builds our own Windows program, and packs it for the app together with the BFME2 Accelerator, which it can load into
# the game: see "Our Windows program" in docs/DEVELOPMENT.md.
#
#   tools/build_helper.sh <folder from build_accelerator.sh> app/ours/assets/helper.tzst
set -euo pipefail
windows=$(cd "$(dirname "$0")/../app/src/main/windows" && pwd)
accelerator=$1 target=$2

folder=$(mktemp -d)
i686-w64-mingw32-gcc -O2 -Wall -mwindows -static -s -o "$folder/helper.exe" "$windows"/*.c
cp "$accelerator"/bfme2_accel.dll "$accelerator"/bfme2_accel_license.txt "$windows/bfme2_accel.ini" "$folder/"
ls -l "$folder"
mkdir -p "$(dirname "$target")"
tar -C "$folder" -cf - $(ls "$folder") | zstd -q -19 -f -o "$target"
rm -rf "$folder"
ls -l "$target"
