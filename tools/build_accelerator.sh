#!/bin/bash
# Builds the BFME2 Accelerator from its maker's source, with our change for Arm processors: see "The BFME2
# Accelerator" in docs/DEVELOPMENT.md. It runs on Windows in Git Bash, with the compiler that its maker uses: Visual
# Studio 2022 for 32-bit programs. vcvars32.bat has to have run before.
#
#   tools/build_accelerator.sh <folder for the result>
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
commit=c993d9ac54ad5b5607e5fad1df11bf80a62e4578
mkdir -p "$1"
target=$(cd "$1" && pwd)

source=$(mktemp -d)
git init -q "$source"
git -C "$source" config core.autocrlf false
git -C "$source" fetch -q --depth 1 https://github.com/OhadBaehr/bfme2-accelerator "$commit"
git -C "$source" checkout -q FETCH_HEAD
cd "$source/src"

# Like its maker's build_prod.bat. Git Bash would take options with a slash for paths
build() {
    cl -nologo -O2 -MT -W3 -I../vendor/rpmalloc -c ../vendor/rpmalloc/rpmalloc.c
    rc -nologo -fo version.res version.rc
    cl -nologo -O2 -MT -W3 -DAOTR_PROD -LD -I../vendor/rpmalloc "-Fe:$1" aotr_accel.cpp rpmalloc.obj version.res -link kernel32.lib user32.lib advapi32.lib
}

# First without our change, to see whether the same comes out as at its maker's
build theirs.dll
python -m zipfile -e ../release/BFME2-Accelerator-2.0.zip release
python "$here/accelerator/compare.py" "release/BFME2 Accelerator/bfme2_accel.dll" theirs.dll

tr -d '\r' < "$here/accelerator/arm.patch" | git -C "$source" apply
build bfme2_accel.dll
python "$here/accelerator/compare.py" theirs.dll bfme2_accel.dll
cp bfme2_accel.dll "$target/"
cp ../LICENSE "$target/bfme2_accel_license.txt"
ls -l "$target"
