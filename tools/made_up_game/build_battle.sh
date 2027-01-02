#!/bin/bash
# Builds the made-up battle into a folder, with the names of the game's own files. See battle.c.
set -euo pipefail
here=$(dirname "$0") folder=$1
mkdir -p "$folder"
i686-w64-mingw32-dlltool -d "$here/msvcr71.def" -l "$folder/libgame.a"
i686-w64-mingw32-gcc -O2 -march=i586 -mfpmath=387 -fno-tree-vectorize -mwindows -static -o "$folder/game.dat" "$here/battle.c" "$folder/libgame.a" -ld3d9 -ld3dx9_27
i686-w64-mingw32-gcc -O2 -mwindows -static -o "$folder/lotrbfme2ep1.exe" "$here/start_battle.c"
i686-w64-mingw32-gcc -O2 -shared -o "$folder/mss32.dll" "$here/mss32.c"
rm "$folder/libgame.a"
ls -l "$folder"
