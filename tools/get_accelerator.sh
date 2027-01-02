#!/bin/bash
# Gets the BFME2 Accelerator from its maker's repository into a folder, to test it: get_accelerator.sh <folder>
# It is not a part of our app. See "The BFME2 Accelerator" in docs/RESEARCH.md.
set -euo pipefail
folder=$1
commit=c993d9ac54ad5b5607e5fad1df11bf80a62e4578
archive=release/BFME2-Accelerator-2.0.zip
checksum=0d19aad6f182dac9ea23470e348b79f4cdcf977ff34ceb6564cb9eab40db6d82

source=$(mktemp -d)
git init -q "$source"
git -C "$source" fetch -q --depth 1 https://github.com/OhadBaehr/bfme2-accelerator "$commit"
git -C "$source" show "$commit:$archive" > "$source/addon.zip"
echo "$checksum  $source/addon.zip" | sha256sum --check --quiet
unzip -q "$source/addon.zip" -d "$source/addon"
mkdir -p "$folder"
cp "$source/addon/BFME2 Accelerator/"bfme2_accel.{dll,ini} "$folder/"
rm -rf "$source"
ls -l "$folder"
