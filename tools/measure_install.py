#!/usr/bin/env python3
"""Measures how long an installation takes on a connected Android device: first the app's own way, then
the same installer in Windows. Give it a large installer, such as the one tools/try_installers.py builds.

  python3 tools/measure_install.py app.apk --installer folder --minutes 40

Like try_launcher.py, it erases the app's data and its game folders.
"""
import time
from pathlib import Path

import try_launcher as device
from try_launcher import APP, INSTALL_LOG, NEW_GAME, adb, check, choose, damage, find, open_launcher, options, screen_text, shell, tap, wait_for

SOURCE = "/sdcard/LoTRBFME"
device.parser.add_argument("--minutes", type=int, default=40, help="when to give up on Windows")


def count_files():
    return int(shell(f"find '{NEW_GAME}' -type f 2>/dev/null | wc -l", check=False).strip() or 0)


def offer(way):
    tap("Choose the game folder")
    choose("LoTRBFME/")
    tap("Use this folder")
    check(f"It offers to install {way}", find("Install the game?", 60) is not None, screen_text())


def measure():
    device.gamepad = device.Gamepad()
    adb("uninstall", APP, check=False)
    shell(f"rm -rf '{NEW_GAME}' {SOURCE}; mkdir -p {SOURCE}")
    adb("push", f"{options.installer}/.", SOURCE)
    print("      " + shell(f"du -sm {SOURCE}; nproc; grep MemTotal /proc/meminfo; df -h /sdcard").replace("\n", "\n      "))
    shell("settings put secure immersive_mode_confirmations confirmed")
    adb("install", "-g", options.apk)
    shell(f"pm grant {APP} android.permission.POST_NOTIFICATIONS", check=False)
    open_launcher()

    offer("without Windows")
    started = time.time()
    tap("Install")
    check("The app installs it", find("The game is installed", 1800) is not None, screen_text())
    print(f"COUNT the app itself: {time.time() - started:.0f} seconds for {count_files()} files")
    print("      " + shell(f"cat '{INSTALL_LOG}'").replace("\n", "\n      "))
    tap("OK")

    if not options.minutes:
        return
    # The app only offers Windows after its own way failed, so damage a part of the installer for a moment
    part = f"{SOURCE}/" + next(file.name for file in Path(options.installer).iterdir() if file.name.endswith("-1b.bin"))
    shell(f"rm -rf '{NEW_GAME}'; cp {part} /sdcard/kept.bin")
    damage(part)
    offer("again")
    tap("Install")
    find("The game isn't installed yet", 300)
    shell(f"mv /sdcard/kept.bin {part}")
    tap("Use Windows")
    find("It has to run in Windows", 60)
    started = time.time()
    tap("Install")
    for minute in range(1, options.minutes + 1):
        done = wait_for(lambda: "Installation process succeeded" in shell(f"cat '{INSTALL_LOG}'", check=False), 55)
        print(f"      Windows, minute {minute}: {count_files()} files", flush=True)
        if done:
            break
    print(f"COUNT Windows: {time.time() - started:.0f} seconds for {count_files()} files")


if __name__ == "__main__":
    device.run(measure)
