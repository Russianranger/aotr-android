#!/usr/bin/env python3
"""Tries to install the game from an SD card, on a connected Android device that has one.

  tools/start_emulator.sh
  python3 tools/try_card.py app.apk --installer folder --screens folder

It never starts Windows, because the app crashes in the emulator there: it only imitates an Arm
processor. That part is in try_launcher.py. Like that one, this erases the app's data and its game folders.
"""
import re
import time

import try_launcher as device
from try_launcher import (NEW_GAME, APP, adb, check, choose, current_screen, find, open_launcher, options, press, read_export,
                          screen_text, shell, shot, tap, wait_for)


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
    shell(f"rm -rf '{NEW_GAME}' '{source}' '{card}/Age of the Ring'; mkdir -p '{source}'")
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

    choose("SD card")
    tap("Install")
    check("Android asks about notifications", find("send you notifications?", 20) is not None, screen_text())
    tap("Allow")
    check("The game gets installed on the card", find("The game is installed", 120) is not None
          and f"{card}/Age of the Ring." in screen_text(), screen_text())
    shot("card_3_installed")
    tap("OK")
    check("The game on the card is ready", find("Ready to play", 20) is not None and f"{card}/Age of the Ring" in screen_text(), screen_text())
    sizes = [shell(f"stat -c %s '{card}/Age of the Ring/{file}'", check=False).strip() for file in ("aotr/mod.big", "bfme2/art.big", "rotwk/game.dat")]
    check("Its files are complete", sizes == ["4", "14000000", "11"], sizes)

    # This Android has apps that can take a file
    tap("Export logs")
    check("Android's share screen opens for the logs", wait_for(lambda: "hooser" in current_screen(), 40), current_screen())
    time.sleep(3)
    shot("card_4_share")
    check("It offers apps for them", "No apps can" not in screen_text(), screen_text())
    shell("input keyevent KEYCODE_BACK")
    check("The launcher is still there afterwards", find("Export logs", 20) is not None, screen_text())
    text, parts = read_export()
    check("The logs tell about the card and the installation", card in parts.get("Device", "") and ": DONE" in parts.get("Last installation", ""), text[:3000])
    check("No part of the logs is missing", "(not available" not in text, re.findall(r"\(not available.*", text))


if __name__ == "__main__":
    device.run(try_card)
