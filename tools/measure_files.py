#!/usr/bin/env python3
"""Measures how fast Windows programs create and find files in Android's shared storage, on a connected
device. See "Why Windows is slow with big folders" in docs/DEVELOPMENT.md.

  i686-w64-mingw32-gcc -O2 -mwindows -static -o many_files.exe tools/made_up_game/many_files.c
  python3 tools/measure_files.py app.apk --starter many_files.exe

Like try_launcher.py, it erases the app's data and its game folder.
"""
import time

import try_launcher as device
from try_launcher import APP, GAME, adb, check, current_screen, find, open_launcher, options, shell, tap, wait_for


def measure():
    print("      " + "\n      ".join(shell("mount | grep -E 'emulated|media' | cut -c1-150; lsattr -d /data/media/0; getprop | grep -i fuse", check=False).splitlines()))
    adb("uninstall", APP, check=False)
    shell(f"rm -rf {GAME}; mkdir -p {GAME}/aotr {GAME}/bfme2 {GAME}/rotwk {GAME}/plain {GAME}/marked")
    shell(f"echo mod > {GAME}/aotr/mod.big; echo art > {GAME}/bfme2/art.big")
    for name in ("rotwk/game.dat", "rotwk/lotrbfme2ep1.exe"):
        adb("push", options.starter, f"{GAME}/{name}")
    shell("settings put secure immersive_mode_confirmations confirmed")
    adb("install", options.apk)
    open_launcher()
    tap("Find my copy of the game")
    tap("Allow")
    find("Ready to play", 60)
    tap("Play")
    if not check("The game session opens", wait_for(lambda: "XServerDisplayActivity" in current_screen(), 900) is not None, current_screen()):
        return
    # The app marks every folder. This one is for comparison
    check("The app marked the folders", ".ciopfs" in shell(f"ls -A {GAME}/marked; rm {GAME}/plain/.ciopfs", check=False), shell(f"ls -A {GAME}/plain"))
    started = time.time()
    done = wait_for(lambda: "Done" in shell(f"tail -1 {GAME}/measured.txt", check=False), 3000)
    print("      " + "\n      ".join(shell(f"cat {GAME}/measured.txt", check=False).splitlines()))
    check("The measurement is done", done, f"after {time.time() - started:.0f} seconds")


if __name__ == "__main__":
    device.run(measure)
