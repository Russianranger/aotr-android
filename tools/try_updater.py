#!/usr/bin/env python3
"""Opens a real copy of the mod's own launcher in the app, on a connected Android device, and watches it.

  tools/start_android.sh
  python3 tools/try_updater.py app.apk --updater folder --results folder --steps "wait 60; click 960 540; wait 20"

The first folder holds AotR_Launcher.exe, and maybe the installer's files for the game's settings, in .aotr-appdata.
The game around it is made up: a few tiny files, without the engine. So the launcher finds nearly everything
missing. Don't let it repair the game, because that would download all of it.

The steps are separated by semicolons:
  wait SECONDS    goes on earlier if the launcher closes. Keeps a picture whenever the screen has changed
  click X Y       a place on the screen, which has 1920 x 1080 pixels
  scroll X Y N    turns the mouse wheel there, down if N is negative
  type TEXT       through Android's keyboard

It uninstalls the app first, so don't run it on a device that holds your saved games.
"""
import io
import re
import shutil
import threading
import time
from pathlib import Path

from PIL import Image, ImageChops

import try_launcher as device
from try_launcher import (APP, HOME, NEW_GAME, USER, adb, app_file, check, choose, current_screen, find, open_launcher, options,
                          parser, press, screen_text, shell, tap, wait_for)

parser.add_argument("--updater", required=True, type=Path, help="a folder with the mod's own launcher")
parser.add_argument("--version", default="10.1.0", help="the version of the mod that the registry names")
parser.add_argument("--results", required=True, type=Path, help="a folder for pictures and logs")
parser.add_argument("--steps", default="wait 240", help="what to do once it is open")
parser.add_argument("--most", type=int, default=20, help="stop after so many megabytes from the network, or never with 0")
began = time.monotonic()
pictures = []


def say(text):
    print(f"      {time.monotonic() - began:5.0f} s  {text}", flush=True)


def received():
    """How many bytes Android got from the network so far."""
    lines = shell("cat /proc/net/dev", check=False).splitlines()
    return sum(int(line.split(":")[1].split()[0]) for line in lines if ":" in line and not line.strip().startswith("lo:"))


def picture(name):
    """Keeps a picture of the screen, unless it looks like the last one."""
    try:
        image = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p", binary=True))).convert("RGB").resize((1280, 720), Image.LANCZOS)
    except OSError:
        return
    if pictures and ImageChops.difference(image, pictures[-1]).convert("L").point(lambda p: 255 if p > 24 else 0).histogram()[255] < 400:
        return
    pictures.append(image)
    file = options.results / f"{len(pictures):02} {time.monotonic() - began:04.0f} s {name}.webp"
    image.save(file, "WEBP", quality=60, method=6)
    say(f"picture {file.name}")


def is_open():
    return "XServerDisplayActivity" in current_screen()


def watch(seconds, name):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        picture(name)
        if not is_open():
            say("The session is over")
            return
        time.sleep(4)


def click(x, y):
    # The app takes moves of a mouse as they are, but only a finger's or a controller's clicks
    shell(f"input mouse swipe {x} {y} {x} {y} 60")
    time.sleep(0.5)
    press("A")


def follow(steps):
    for number, step in enumerate(filter(None, map(str.strip, steps.split(";"))), 1):
        word, *rest = step.split(maxsplit=1)
        rest = rest[0] if rest else ""
        say(f"{step} ({(received() - start_bytes) / 1e6:.1f} MB so far)")
        if not is_open():
            say("The launcher isn't open any more")
            return
        if word == "wait":
            watch(float(rest), f"step {number}")
        elif word == "click":
            click(*map(int, rest.split()))
        elif word == "scroll":
            x, y, count = map(int, rest.split())
            shell(f"input mouse swipe {x} {y} {x} {y} 60")
            shell(f"input mouse roll 0 {count}")
        elif word == "type":
            shell(f"input text '{rest}'")
        else:
            raise ValueError(step)


def guard():
    """Closes the app if the launcher downloads more than it should."""
    while not is_done.wait(2):
        if received() - start_bytes > options.most * 1000 * 1000:
            say(f"More than {options.most} MB: closing the app")
            shell(f"am force-stop {APP}")
            return


is_done = threading.Event()
start_bytes = 0


def keep(name, text):
    if text:
        (options.results / name).write_text(text)


def keep_logs():
    listing = f"cd {USER}/AppData/Roaming/'Age of the Ring' && find . -type f | head -200"
    files = [line for line in shell(f"run-as {APP} sh -c \"{listing}\"", check=False).split("\n") if line.startswith("./")]
    keep("settings folder.txt", "\n".join(files))
    for file in files:
        if re.search(r"\.(log|ini|json|txt|cfg)$", file):
            keep("settings " + file[2:].replace("/", " - "), app_file(f"{USER}/AppData/Roaming/Age of the Ring/{file[2:]}"))
    for name in ("update.log", "result.txt"):
        keep(name, app_file(f"{HOME}/.wine/drive_c/aotr/{name}"))
    keep("session.txt", shell(f"run-as {APP} sh -c 'cat $(ls files/sessions/*.txt | tail -1)'", check=False))
    keep("registry.txt", re.sub(r'(ergc\][^[]*?@=")\w+', r"\1...", "".join(
        part for part in re.split(r"(?m)^(?=\[)", app_file(HOME + "/.wine/system.reg") or "") if "AotR" in part.split("\n")[0])))
    keep("game folder.txt", shell(f"ls -laR '{NEW_GAME}'", check=False))
    keep("android.txt", shell("logcat -d | tail -400", check=False))


def try_updater():
    global start_bytes
    options.results.mkdir(parents=True, exist_ok=True)
    device.gamepad = device.Gamepad()
    adb("uninstall", APP, check=False)
    shell(f"rm -rf '{NEW_GAME}' /sdcard/Games /sdcard/LoTRBFME; mkdir -p '{NEW_GAME}/aotr' '{NEW_GAME}/bfme2' '{NEW_GAME}/rotwk'")
    shell("settings put secure immersive_mode_confirmations confirmed")
    shell(f"cd '{NEW_GAME}' && echo mod > aotr/mod.big && echo art > bfme2/art.big && echo MZ > rotwk/lotrbfme2ep1.exe")
    registry = options.results / "aotr.reg"
    registry.write_text("Windows Registry Editor Version 5.00\r\n\r\n[HKEY_LOCAL_MACHINE\\Software\\Wow6432Node\\AotR]\r\n"
                        f"\"Version\"=\"{options.version}\"\r\n", newline="")
    adb("push", str(registry), f"{NEW_GAME}/aotr.reg")
    for file in options.updater.iterdir():
        adb("push", str(file), f"{NEW_GAME}/")
    adb("install", options.apk)
    shell("logcat -c", check=False)

    open_launcher()
    tap("Find my copy of the game")
    tap("Allow")
    # With the installer's own copy of the engine, the app needs no launcher for it
    has_engine = any(options.updater.glob(".aotr-appdata/Launcher Files/engine/*/gamedats/game.dat"))
    if not check("The game is ready with the installer's engine" if has_engine else "The app says that only the engine is missing",
                 find("Ready to play" if has_engine else "Almost ready", 60) is not None, screen_text()):
        return
    size = shell(f"cd '{NEW_GAME}' && stat -c %s rotwk/game.dat; sha256sum rotwk/game.dat .aotr-appdata/*/engine/*/gamedats/* | cut -c1-90", check=False)
    say("The engine: " + size.replace("\n", " | "))
    if has_engine:
        press("RIGHT")
        choose("Update the game")
        find("Look for an update?", 20)
    else:
        tap("Get the engine")
        find("Get the game's engine?", 20)
    start_bytes = received()
    if options.most:
        threading.Thread(target=guard, daemon=True).start()
    tap("Open")
    check("The Windows layer installs", wait_for(lambda: app_file("files/rootfs/.winlator/.rfs_version"), 900) is not None)
    check("The session opens", wait_for(is_open, 300) is not None, current_screen())
    say("The session is open")
    try:
        follow(options.steps)
    finally:
        picture("end")
        is_done.set()
        say(f"{(received() - start_bytes) / 1e6:.1f} MB from the network")
        keep_logs()
    # What the app says about it afterwards
    if not is_open():
        time.sleep(3)
        picture("afterwards")
        keep("afterwards.txt", screen_text())
        say("Afterwards: " + " | ".join(line for line in screen_text().split("\n") if line)[:600])
    size = shell(f"stat -c %s '{NEW_GAME}/rotwk/game.dat'", check=False).strip()
    say(f"game.dat: {size if size.isdigit() else 'not there'}")
    if options.apk and shutil.which("adb"):
        shell(f"am force-stop {APP}")


if __name__ == "__main__":
    device.run(try_updater)
