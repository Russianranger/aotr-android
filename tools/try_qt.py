#!/usr/bin/env python3
"""Temporary: does a program made with the same toolkit as the mod's own launcher run in the app's Windows layer?"""
import time

import try_launcher as device
from try_launcher import APP, GAME, adb, check, current_screen, find, open_launcher, options, shell, shot, tap, wait_for

device.parser.add_argument("--folder", help="Windows Python with PyQt6, and qt_test.py")


def start_program(program, arguments):
    data = b"\x02" + len(program).to_bytes(4, "little") + program.encode() + len(arguments).to_bytes(4, "little") + arguments.encode()
    packet = "".join(f"\\x{byte:02x}" for byte in data)
    shell(f"printf '{packet}' | nc -u -q 1 -w 2 127.0.0.1 7946", check=False)


def try_qt():
    adb("uninstall", APP, check=False)
    shell(f"rm -rf {GAME}; mkdir -p {GAME}/aotr {GAME}/bfme2 {GAME}/rotwk")
    shell(f"echo mod > {GAME}/aotr/mod.big; echo art > {GAME}/bfme2/art.big")
    for name in ("rotwk/game.dat", "rotwk/lotrbfme2ep1.exe"):
        adb("push", options.starter, f"{GAME}/{name}")
    adb("push", f"{options.folder}/.", f"{GAME}")
    shell("settings put secure immersive_mode_confirmations confirmed")
    adb("install", options.apk)
    open_launcher()
    tap("Find my copy of the game")
    tap("Allow")
    find("Ready to play", 60)
    tap("Play")
    if not check("The game session opens", wait_for(lambda: "Drawn" in dict(device.seen_by_windows()), 900) is not None, current_screen()):
        return
    started = time.time()
    start_program("G:\\py\\python.exe", "G:\\qt_test.py 100")
    done = wait_for(lambda: "Picture saved" in shell(f"cat {GAME}/qt.txt 2>/dev/null", check=False), 180)
    print(f"      (took {time.time() - started:.0f} seconds)")
    time.sleep(5)
    shot("qt")
    check("The Qt window works", done, "")
    print(shell(f"cat {GAME}/qt.txt; ps -A | grep -i python", check=False))


if __name__ == "__main__":
    device.run(try_qt)
