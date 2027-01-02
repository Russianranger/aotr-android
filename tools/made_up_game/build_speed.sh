#!/bin/bash
# Builds speed.exe, textures.exe and effects.exe into a folder. They calculate like the game does, with the old x87 unit.
set -euo pipefail
here=$(dirname "$0") folder=$1
python3 "$here/many_functions.py" > "$folder/many_functions.c"
gcc() { i686-w64-mingw32-gcc -march=i586 -mfpmath=387 -fno-tree-vectorize "$@"; }
gcc -O1 -c -o "$folder/many_functions.o" "$folder/many_functions.c" &
gcc -O2 -c -o "$folder/speed.o" "$here/speed.c"
wait $!
gcc -mwindows -static -o "$folder/speed.exe" "$folder/speed.o" "$folder/many_functions.o"
i686-w64-mingw32-gcc -O2 -static -o "$folder/textures.exe" "$here/textures.c"
i686-w64-mingw32-gcc -O2 -static -o "$folder/effects.exe" "$here/effects.c"
ls -l "$folder"/speed.exe "$folder"/textures.exe "$folder"/effects.exe
