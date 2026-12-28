#!/usr/bin/env python3
"""Tries to install the game from an SD card, on a connected Android device that has one.

  tools/start_emulator.sh
  python3 tools/try_card.py app.apk --installer folder --screens folder

It stops where Windows would start, because the emulator can't run Windows programs. The rest of an
installation is in try_launcher.py. Like that one, it erases the app's data and its game folders.
"""
import re

import try_launcher as device
from try_launcher import NEW_GAME, APP, adb, app_file, check, choose, find, open_launcher, options, press, screen_text, shell, shot, tap, wait_for


class Buttons:
    """Presses the buttons for moving around one by one. That is enough here, and simpler than the made-up gamepad."""
    KEYS = {"UP": "DPAD_UP", "DOWN": "DPAD_DOWN", "LEFT": "DPAD_LEFT", "RIGHT": "DPAD_RIGHT", "A": "DPAD_CENTER"}

    def press(self, name):
        shell(f"input keyevent KEYCODE_{self.KEYS[name]}")


def try_card():
    device.gamepad = Buttons()
    volume = re.search(r"^public\S* mounted (\S+)", shell("sm list-volumes"), re.M)
    if not check("The device has an SD card", volume, shell("sm list-volumes")):
        return
    card = f"/storage/{volume[1]}"
    source = f"{card}/LoTRBFME"
    adb("uninstall", APP, check=False)
    shell(f"rm -rf '{NEW_GAME}' '{source}'; mkdir -p '{source}'")
    shell("settings put secure immersive_mode_confirmations confirmed")
    adb("push", f"{options.installer}/.", source)
    before = shell(f"ls -A '{card}'")
    adb("install", options.apk)

    open_launcher()
    tap("Find my copy of the game")
    tap("Allow")
    # It only asks this after it has read the start of every part
    check("It finds a complete installer on the card", find("Install the game?", 60) is not None, screen_text())
    check("The card is offered as a place for the game too", "SD card" in screen_text(), screen_text())
    check("The device itself is the first choice", "/storage/emulated/0/Age of the Ring." in screen_text(), screen_text())
    shot("card_1_install")
    choose("SD card")
    check("The D-pad can choose the card", f"{card}/Age of the Ring." in screen_text(), screen_text())
    press("UP", "A")
    check("The D-pad can choose the device again", "/storage/emulated/0/Age of the Ring." in screen_text(), screen_text())
    check("Checking the card leaves nothing behind", shell(f"ls -A '{card}'") == before, shell(f"ls -A '{card}'"))
    tap("Cancel")

    # The same by hand, through the file browser
    tap("Choose the game folder")
    choose("SD card")
    choose("LoTRBFME/")
    shot("card_2_browser")
    tap("Use this folder")
    check("It can be picked by hand as well", find("Install the game?", 30) is not None, screen_text())

    # The Windows layer gets installed, and Windows is told where the installer is
    tap("Install")
    config = wait_for(lambda: next((t for t in [app_file(device.HOME + "/.container") or ""] if '"drives"' in t), None), 600) or ""
    drives = config.replace("\\/", "/")
    shell(f"am force-stop {APP}")
    check("Windows gets the card's folder as drive I", f"I:{source}" in drives and "G:/storage/emulated/0" in drives, drives[:600])


if __name__ == "__main__":
    device.run(try_card)
