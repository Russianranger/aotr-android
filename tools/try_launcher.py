#!/usr/bin/env python3
"""Tries the launcher on a connected Android device, with a made-up copy of the game.

  i686-w64-mingw32-gcc -O2 -mwindows -static -o starter.exe \\
      tools/made_up_game/made_up_game.c -liphlpapi -lws2_32
  python3 tools/try_launcher.py app.apk --starter starter.exe --installer folder --screens folder

It goes through finding and importing the game, installing it with a stand-in for the mod's
installer, moving around with a controller, the settings, the first start, what a Windows
program sees once it runs, playing with the controller and the second screen, going back,
and opening the mod's own launcher. It says nothing about the real game or its frame rate.

It uninstalls the app first, so don't run it on a device that holds your saved games.
"""
import argparse
import base64
import functools
import hashlib
import http.server
import io
import json
import re
import subprocess
import sys
import tarfile
import tempfile
import threading
import time
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

APP = "com.aotr.app"
HOME = "files/rootfs/home/xuser-1"
USER = HOME + "/.wine/drive_c/users/xuser"
HELPER = HOME + "/.wine/drive_c/aotr-helper"
GAME = "/sdcard/Games/AotR"
NEW_GAME = "/sdcard/Age of the Ring"
INSTALL_LOG = "/sdcard/Documents/AotR Android/install-log.txt"
failures = []
parser = argparse.ArgumentParser(description="Tries the launcher on a connected Android device.")
parser.add_argument("apk")
parser.add_argument("--starter", help="the compiled stand-in for the game")
parser.add_argument("--draw", help="the compiled program that draws like the game")
parser.add_argument("--numbers", help="the compiled program that calculates with many numbers")
parser.add_argument("--battle", help="a folder with the made-up battle, from build_battle.sh")
parser.add_argument("--installer", help="a folder with the stand-in for the mod's installer")
parser.add_argument("--slow", help="a folder with a second one, which takes a while")
parser.add_argument("--new", help="a folder with a third one, which puts game.dat somewhere else like the real one since version 10.1")
parser.add_argument("--published", help="the newest test build from the Releases page, to update from")
parser.add_argument("--screens", help="a folder for screenshots")
options = argparse.Namespace()


def adb(*args, check=True, binary=False):
    result = subprocess.run(["adb", *args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    if check and result.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)}: {result.stdout.decode(errors='replace')}")
    return result.stdout if binary else result.stdout.decode(errors="replace")


def shell(command, check=True):
    return adb("shell", command, check=check)


def app_file(path):
    """A file in the app's private folder, or None. Works because development builds allow run-as."""
    out = shell(f"run-as {APP} sh -c 'cat \"{path}\" 2>/dev/null || echo __MISSING__'", check=False)
    return None if "__MISSING__" in out else out.replace("\r\n", "\n")


def write_to_game(name, text):
    """Puts a text file into the game's folder, with the line ends of Windows."""
    file = Path(tempfile.mkdtemp()) / "file"
    file.write_text(text, newline="\r\n")
    adb("push", str(file), f"{GAME}/{name}")


def setting(name):
    text = app_file("shared_prefs/launcher.xml") or ""
    found = re.search(rf'name="{name}"(?: value="([^"]*)" ?/>|>([^<]*)<)', text)
    return next((g for g in found.groups() if g is not None), None) if found else None


def check(name, ok, detail=""):
    print(("PASS  " if ok else "FAIL  ") + name + ("" if ok else f": {detail}"), flush=True)
    if not ok:
        failures.append(f"{name}: {detail}")
    return ok


def shot(name):
    if options.screens:
        folder = Path(options.screens)
        folder.mkdir(parents=True, exist_ok=True)
        (folder / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True))


def nodes():
    """What is on the screen now, as a list of attribute dictionaries."""
    for _ in range(5):
        out = shell("uiautomator dump /sdcard/try_ui.xml", check=False)
        if "dumped to" in out:
            text = shell("cat /sdcard/try_ui.xml")
            found = []

            def collect(node, active):
                # A list has the focus as a whole, and marks its current row as selected
                a_list = node.get("class", "").endswith("ListView")
                active = active or node.get("selected") == "true" or node.get("focused") == "true" and not a_list
                found.append({**node.attrib, "active": active})
                for child in node:
                    collect(child, active)
            for node in ET.fromstring(text[text.index("<?xml"):]):
                collect(node, False)
            return found
        time.sleep(1)
    return []


def first_line(node):
    return node.get("text", "").split("\n")[0]


def find(text, seconds=20, exact=False):
    """Waits for something on the screen that contains the text, or starts with exactly that line."""
    end = time.time() + seconds
    while True:
        for node in nodes():
            if text.lower() == first_line(node).lower() or not exact and text.lower() in node.get("text", "").lower():
                return node
        if time.time() > end:
            return None
        time.sleep(0.5)


def tap(text, seconds=20):
    node = find(text, seconds, exact=True)
    if node is None:
        shot("not_found")
        raise RuntimeError(f'"{text}" is not on the screen: {[n["text"] for n in nodes() if n.get("text")]}')
    left, top, right, bottom = map(int, re.findall(r"\d+", node["bounds"]))
    shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
    time.sleep(1)


class Gamepad:
    """A made-up gamepad that looks real to Android, through its own test tool."""
    BUTTONS = {"A": 304, "B": 305, "X": 307, "Y": 308, "L1": 310, "R1": 311, "SELECT": 314, "START": 315, "L3": 317, "R3": 318}
    DPAD = {"UP": (17, -1), "DOWN": (17, 1), "LEFT": (16, -1), "RIGHT": (16, 1)}
    # Left stick, left trigger, right stick, right trigger, D-pad: as on an Xbox 360 controller
    AXES = {0: 32767, 1: 32767, 2: 255, 3: 32767, 4: 32767, 5: 255, 16: 1, 17: 1}
    NAME = "Made-up gamepad"

    def __init__(self):
        self.tool = subprocess.Popen(["adb", "shell", "uinput", "-"], stdin=subprocess.PIPE,
                                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, text=True)
        self.send({"command": "register", "name": self.NAME, "vid": 0x045e, "pid": 0x028e, "bus": "usb",
                   "configuration": [{"type": 100, "data": [1, 3]}, {"type": 101, "data": list(self.BUTTONS.values())},
                                     {"type": 103, "data": list(self.AXES)}],
                   "abs_info": [{"code": code, "info": {"value": 0, "minimum": 0 if most == 255 else -most, "maximum": most,
                                                        "fuzz": 0, "flat": 0, "resolution": 0}} for code, most in self.AXES.items()]})
        time.sleep(4)
        self.works = self.NAME in shell("dumpsys input", check=False)

    def send(self, command):
        self.tool.stdin.write(json.dumps({"id": 1, **command}) + "\n")
        self.tool.stdin.flush()

    def change(self, kind, code, value):
        self.send({"command": "inject", "events": [kind, code, value, 0, 0, 0]})

    def set(self, name, down):
        """Presses or releases a button, a D-pad direction or a trigger."""
        if name in self.DPAD:
            code, value = self.DPAD[name]
            self.change(3, code, value if down else 0)
        elif name in ("L2", "R2"):
            self.change(3, 2 if name == "L2" else 5, 255 if down else 0)
        else:
            self.change(1, self.BUTTONS[name], 1 if down else 0)

    def press(self, name, seconds=0.12):
        self.set(name, True)
        time.sleep(seconds)
        self.set(name, False)
        time.sleep(0.3)

    def tilt(self, axis, value, seconds=1.0):
        """Tilts a stick from -1 to 1. Axis 0 and 1 are the left stick, 3 and 4 the right one."""
        self.change(3, axis, int(value * 32767))
        time.sleep(seconds)
        self.change(3, axis, 0)
        time.sleep(0.3)


gamepad = None


def press(*buttons):
    for button in buttons:
        gamepad.press(button)


def focused():
    return next((first_line(n) for n in nodes() if n["active"] and n.get("text")), None)


def reach(text, *directions, most=5):
    """Presses these directions in turn, the last one again and again, until the focus is on the text."""
    for number in range(most + 1):
        if (focused() or "").lower() == text.lower():
            return True
        press(directions[min(number, len(directions) - 1)])
    return False


def choose(text, most=40):
    """Moves down a list with the D-pad to the row that starts with the text, and presses A."""
    for _ in range(most):
        if any(n["active"] and first_line(n).lower().startswith(text.lower()) for n in nodes()):
            press("A")
            time.sleep(1)
            return
        press("DOWN")
    shot("not_found")
    raise RuntimeError(f'"{text}" can\'t be reached with the D-pad: {[first_line(n) for n in nodes() if n.get("text")]}')


def wait_for(what, seconds):
    end = time.time() + seconds
    while time.time() < end:
        value = what()
        if value:
            return value
        time.sleep(1)
    return None


def current_screen():
    found = re.search(r"mResumedActivity.*?/(\S+)|topResumedActivity=.*?/(\S+)", shell("dumpsys activity activities", check=False))
    return next((g for g in found.groups() if g), "").rstrip("}") if found else ""


def show_launcher():
    """Opens the app like its icon does."""
    shell(f"am start -W --display 0 -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {APP}/com.aotr.launcher.LauncherActivity")


def open_launcher():
    shell(f"am force-stop {APP}")
    show_launcher()


def unzip(file):
    folder = Path(tempfile.mkdtemp())
    with zipfile.ZipFile(file) as z:
        z.extractall(folder)
    return folder


def try_download(folder):
    """Downloads the ZIP from this computer and unpacks it, which brings back a missing file."""
    lost = f"{NEW_GAME}/bfme2/art.big"
    shell(f"rm -f '{lost}' /sdcard/Download/aotr-download*.zip")
    handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=str(folder))
    handler.log_message = lambda *args: None
    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    adb("reverse", "tcp:8123", f"tcp:{server.server_port}")

    tap("Download from a link")
    if find("Use a link that starts the download", 10) is None:
        check("It asks for a link", False, [first_line(n) for n in nodes() if n.get("text")])
        return
    field = next(n for n in nodes() if n.get("class", "").endswith("EditText"))
    left, top, right, bottom = map(int, re.findall(r"\d+", field["bounds"]))
    shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
    time.sleep(1)
    shell("input text http://localhost:8123/my-game.zip")
    if "mInputShown=true" in shell("dumpsys input_method", check=False):
        shell("input keyevent KEYCODE_BACK")
        time.sleep(1)
    tap("Download")
    if not check("A link downloads", find("Select to unpack it", 90) is not None, [n["text"] for n in nodes() if "link" in n.get("text", "")]):
        shot("5_download")
        return
    tap("Download from a link")
    tap("Import")
    check("It offers to delete the downloaded ZIP", find("Delete the downloaded ZIP?", 30) is not None)
    tap("Delete")
    check("The download is unpacked", "art.big" in shell(f"ls '{lost}'", check=False))
    check("The downloaded ZIP is gone", wait_for(lambda: "aotr-download" not in shell("ls /sdcard/Download", check=False), 15) is not None)
    server.shutdown()


def ignores_case():
    """Whether the shared storage takes AOTR and aotr for the same name, like on a real device."""
    return "aotr" in shell("touch /sdcard/aotr-case; ls /sdcard/AOTR-CASE 2>/dev/null; rm /sdcard/aotr-case", check=False).lower()


def screen_text():
    return "\n".join(n["text"] for n in nodes() if n.get("text"))


class HollowFile:
    """A new file that skips long runs of zeros, so that they take up no space."""

    def __init__(self, path):
        self.file = open(path, "wb")

    def write(self, data):
        if len(data) < 4096 or data.count(0) < len(data):
            return self.file.write(data)
        self.file.seek(len(data), 1)
        return len(data)

    def __getattr__(self, name):
        return getattr(self.file, name)


def push_large_zip(files, target):
    """A ZIP with these files behind more than 4 GB of zeros. The official download is that large, which takes a newer kind of ZIP."""
    path = Path(tempfile.mkdtemp()) / "large.zip"
    raw = HollowFile(path)
    with zipfile.ZipFile(raw, "w") as z:
        with z.open("Something else/zeros.bin", "w", force_zip64=True) as out:
            for _ in range(4400):
                out.write(bytes(1 << 20))
        start = z.start_dir
        for file in files:
            z.write(file, f"Age of the Ring/{file.name}")
    raw.close()
    # The device gets the zeros as a hole, too
    with open(path, "rb") as source:
        for name, position, length in (("head", 0, 4096), ("tail", start, -1)):
            source.seek(position)
            path.with_name(name).write_bytes(source.read(length))
            adb("push", str(path.with_name(name)), f"/sdcard/{name}.part")
    shell(f"mv /sdcard/head.part {target} && truncate -s {start} {target} && cat /sdcard/tail.part >> {target} && rm /sdcard/tail.part")


def damage(file, back=False):
    """Changes one byte in the middle of a file of zeros on the device, or changes it back."""
    shell(f"printf '\\x{'00' if back else '55'}' | dd of='{file}' bs=1 seek=2000000 conv=notrunc 2>/dev/null")


def try_installer():
    """Installs the game like a player who only has the mod's installer, with everything that can go wrong first."""
    source, files = "/sdcard/LoTRBFME", sorted(Path(options.installer).glob("*Installer*"))
    shell(f"rm -rf '{NEW_GAME}' {source}; mkdir -p {source}")
    for file in files:
        adb("push", str(file), f"{source}/{file.name}")
    part = next(file for file in files if file.name.endswith("-2a.bin"))

    # A part that was only copied halfway
    shell(f"truncate -s 1000000 {source}/{part.name}")
    open_launcher()
    tap("Find my copy of the game")
    check("It names a part of the installer that is cut short",
          find("The installer isn't complete", 60) is not None and part.name in screen_text(), screen_text())
    shot("6_installer_incomplete")
    tap("OK")
    adb("push", str(part), f"{source}/{part.name}")

    # Damage that only shows up on the way
    damage(f"{source}/{part.name}")
    tap("Find my copy of the game")
    check("It finds the installer and offers to install the game", find("Install the game?", 60) is not None
          and "/storage/emulated/0/Age of the Ring." in screen_text() and "takes up 14" in screen_text(), screen_text())
    shot("6_install")
    tap("Install")
    check("It notices a damaged part", find("The game isn't installed yet", 60) is not None
          and "damaged: bfme2/art.big" in screen_text(), screen_text())
    shot("6_damaged")
    damage(f"{source}/{part.name}", back=True)

    # The way through Windows, which gets interrupted. The files from before that don't count
    shell(f"rm -rf '{NEW_GAME}/aotr'")
    tap("Use Windows")
    check("It offers to install in Windows instead", find("It has to run in Windows", 60) is not None, screen_text())
    started = time.time()
    tap("Install")
    check("The installer runs in Windows", wait_for(lambda: "mod.big" in shell(f"ls '{NEW_GAME}/aotr'", check=False), 900) is not None,
          shell("logcat -d | tail -40", check=False))
    print(f"      (took {time.time() - started:.0f} seconds)")
    time.sleep(2)
    shot("6_installing")
    open_launcher()
    check("It says that an interrupted installation isn't done", find("The game isn't installed yet", 30) is not None, screen_text())
    shot("6_interrupted")

    # The same, but with what test builds up to 52 leave behind. They only knew the way through Windows
    tap("Cancel")
    program = next(file for file in files if file.suffix == ".exe")
    texts = {"installer": f"{source}/{program.name}", "install_target": NEW_GAME}
    lines = "".join(f'<string name="{name}">{text}</string>' for name, text in texts.items())
    shell(f"am force-stop {APP}; rm -f '{NEW_GAME}/.aotr-unfinished' '{NEW_GAME}/unins000.dat'; "
          f"run-as {APP} sed -i 's|</map>|{lines}</map>|' shared_prefs/launcher.xml")
    open_launcher()
    check("It also says so after an update from an older test build", find("The game isn't installed yet", 30) is not None, screen_text())

    # Going on without Windows, and with the controller
    tap("Install again")
    check("It starts again from the unfinished installation", find("The unfinished installation there", 60) is not None
          and "The launcher unpacks the game" in screen_text(), screen_text())
    check("The D-pad reaches the install button", reach("Install", "DOWN", "RIGHT"), focused())
    press("A")
    if not check_installed("The game gets installed", "DONE"):
        return False
    print("      " + shell(f"cat '{INSTALL_LOG}'").replace("\n", "\n      "))

    # All the way through Windows
    shell(f"rm -rf '{NEW_GAME}'")
    damage(f"{source}/{part.name}")
    tap("Choose the game folder")
    choose("LoTRBFME/")
    tap("Use this folder")
    find("Install the game?", 60)
    tap("Install")
    find("The game isn't installed yet", 60)
    damage(f"{source}/{part.name}", back=True)
    tap("Use Windows")
    find("It has to run in Windows", 60)
    tap("Install")
    if not check_installed("The game gets installed in Windows", "Installation process succeeded"):
        return False

    # A newer installer in a ZIP, like the official download
    push_large_zip(sorted(Path(options.new).glob("*Installer*")), "/sdcard/Download/official.zip")
    size = shell("stat -c %s /sdcard/Download/official.zip").strip()
    check("The ZIP is larger than the old format allows", int(size) > 1 << 32, size)
    tap("Import a ZIP")
    choose("Download/")
    choose("official.zip")
    check("It recognizes the installer in a ZIP", find("Unpack the installer?") is not None, screen_text())
    tap("Import")
    check("It unpacks the installer and offers to install the game", find("Install the game?", 60) is not None
          and "Age of the Ring 2." in screen_text(), screen_text())
    tap("Install")
    check("The newer version gets installed", find("The game is installed", 120) is not None, screen_text())
    shot("6_new_version")
    tap("Delete")
    engine = shell(f"cat '{NEW_GAME} 2/rotwk/game.dat'", check=False)
    check("It is ready, with the engine from the mod's launcher", find("Ready to play", 30) is not None and engine == "MZ made up engine"
          and setting("game_folder") == "/storage/emulated/0/Age of the Ring 2", f"{setting('game_folder')}, {engine}, {screen_text()}")
    check("The unpacked installer is gone", wait_for(lambda: "AotR installer" not in shell("ls /sdcard"), 30) is not None, shell("ls /sdcard"))
    # A copy from test build 68 still waits for it
    shell(f"rm '{NEW_GAME} 2/rotwk/game.dat'")
    open_launcher()
    check("It also completes a copy that is there already", find("Ready to play", 30) is not None
          and "game.dat" in shell(f"ls '{NEW_GAME} 2/rotwk'"), screen_text())
    shell(f"rm -rf {source} '{NEW_GAME} 2' /sdcard/Download/official.zip")
    return True


def check_installed(name, log_text):
    done = find("The game is installed", 300) is not None
    log = shell(f"cat '{INSTALL_LOG}'", check=False)
    shot("6_installed")
    if not check(name, done and log_text in log, screen_text() + log[-1500:]):
        return False
    tap("OK")
    check("The installed game is ready", find("Ready to play", 20) is not None
          and setting("game_folder") == "/storage/emulated/0/Age of the Ring", setting("game_folder"))
    check("The installer's registry values are kept with the game",
          "StandalonePath" in shell(f"cat '{NEW_GAME}/aotr.reg' | tr -d '\\000'", check=False), shell(f"ls -la '{NEW_GAME}'", check=False))
    return True


def notifications():
    return shell("dumpsys notification --noredact", check=False)


def try_slow_installer():
    """Watches an installation that takes a while: how far it is, stopping it, and doing something else meanwhile."""
    source = "/sdcard/LoTRBFME"
    shell(f"rm -rf '{NEW_GAME}' {source}; mkdir -p {source}")
    adb("push", f"{options.slow}/.", source)
    # Android ignores taps on its own questions while something else covers a part of the screen
    shell("settings delete global overlay_display_devices")
    open_launcher()
    tap("Choose the game folder")
    choose("LoTRBFME/")
    tap("Use this folder")
    find("Install the game?", 60)
    tap("Install")
    # From version 13 on, Android asks this for the app when it shows its first notification
    check("Android asks about notifications now, and not at some other time", find("send you notifications?", 20) is not None, screen_text())
    tap("Allow")
    check("It shows how far the installation is", wait_for(lambda: re.search(r"[1-9]\d*%: .* of \d", screen_text()), 60), screen_text())
    shot("6_progress")
    tap("Stop")
    check("It asks before stopping", find("Stop the installation?", 10) is not None, screen_text())
    tap("Stop")
    check("Stopping deletes the files", wait_for(lambda: "No such file" in shell(f"ls '{NEW_GAME}'", check=False), 30), shell(f"ls -la '{NEW_GAME}'", check=False))

    tap("Choose the game folder")
    choose("LoTRBFME/")
    tap("Use this folder")
    find("Install the game?", 60)
    started = time.time()
    tap("Install")
    wait_for(lambda: re.search(r"[1-9]\d*%: ", screen_text()), 60)
    shell("input keyevent KEYCODE_HOME")
    check("A notification shows the progress of the installation", re.search(r"Installing the game.*", notifications()), notifications()[-1500:])
    check("The installation goes on in the background", wait_for(lambda: "The game is installed" in notifications(), 180), notifications()[-1500:])
    print(f"      (took {time.time() - started:.0f} seconds)")
    show_launcher()
    check("The result is there when the player comes back", find("The game is installed", 30) is not None, screen_text())
    tap("OK")
    check("The notification goes away", "The game is installed" not in notifications(), notifications()[-1500:])
    count = shell(f"find '{NEW_GAME}' -type f | wc -l").strip()
    check("All files are there", count == "2009", count)
    print("      " + shell(f"cat '{INSTALL_LOG}'").replace("\n", "\n      "))
    shell(f"rm -rf {source}")


def try_update():
    """A new build has to install over the published one, or testers lose their saved games."""
    adb("uninstall", APP, check=False)
    adb("install", options.published)
    save = "files/made-up-save.txt"
    shell(f"run-as {APP} sh -c 'mkdir -p files && echo kept > {save}'")
    answer = adb("install", "-r", options.apk, check=False)
    check("It installs over the published test build", "Success" in answer, answer)
    check("An update keeps the app's files", (app_file(save) or "").strip() == "kept")


def try_launcher():
    global gamepad
    gamepad = Gamepad()
    if not check("Android sees the made-up gamepad", gamepad.works, shell("ls -l /dev/uinput /dev/input; cat /proc/bus/input/devices", check=False)):
        return

    starter = Path(options.starter).read_bytes() if options.starter else b"MZ made up"
    game_files = {"aotr/mod.big": b"mod", "bfme2/art.big": b"art", "rotwk/game.dat": starter, "rotwk/lotrbfme2ep1.exe": starter}

    if options.published:
        try_update()
    adb("uninstall", APP, check=False)
    shell(f"rm -rf {GAME} '{NEW_GAME}' /sdcard/LoTRBFME '/sdcard/AotR installer' /sdcard/Download/my-game.zip")
    shell("settings delete global overlay_display_devices")
    # Android's one-time notice about full-screen apps would cover the launcher
    shell("settings put secure immersive_mode_confirmations confirmed")
    adb("install", options.apk)
    shell("logcat -c", check=False)
    open_launcher()

    check("The launcher opens", find("Find my copy of the game") is not None, current_screen())
    shot("1_start")

    # Controller only
    press("RIGHT")
    for _ in range(10):
        press("UP")
    seen = [focused()]
    for _ in range(10):
        press("DOWN")
        seen.append(focused())
    rows = ["Play offline", "Show FPS", "BFME2 Accelerator", "Choose the game folder", "Import a ZIP", "Download from a link",
            "Controller layout", "Winlator settings", "Measure the next game"]
    check("The D-pad reaches every row", seen[:len(rows)] == rows, seen)
    shot("2_last_row")
    for _ in range(10):
        press("UP")
    press("A")
    check("A flips the offline switch", setting("offline") == "true", f"focus on {focused()}, offline={setting('offline')}")
    press("LEFT")
    check("The D-pad reaches the main button", focused() == "Find my copy of the game", focused())
    shot("3_controller")

    # No game yet
    tap("Find my copy of the game")
    tap("Allow")
    check("It says when there is no game", find("No copy found", 60) is not None)
    shot("3_no_copy")
    tap("OK")

    # A simulated second screen, about the size of the lower one on an Ayn Thor. Not earlier:
    # Android ignores taps on a permission request while something overlaps it.
    shell("settings put global overlay_display_devices 1240x1080/420")
    time.sleep(3)
    open_launcher()
    check("The second screen is offered", find("Touchpad on the second screen", 10) is not None)

    # Import a ZIP through the built-in file browser
    folder = Path(tempfile.mkdtemp())
    with zipfile.ZipFile(folder / "my-game.zip", "w") as z:
        for name, data in game_files.items():
            z.writestr("AotR/" + name, data)
    adb("push", str(folder / "my-game.zip"), "/sdcard/Download/my-game.zip")
    tap("Import a ZIP")
    choose("Download/")
    shot("4_browser")
    choose("my-game.zip")
    check("It asks before unpacking", find("Import the game?") is not None)
    shot("5_import")
    tap("Import")
    check("The imported game is ready", find("Ready to play", 30) is not None)
    check("Its files are unpacked", "game.dat" in shell(f"ls '{NEW_GAME}/rotwk'", check=False))
    check("Without the mod's own launcher, there is no update row", find("Update the game", 1) is None)

    try_download(folder)

    if options.slow:
        try_slow_installer()

    # From here on, everything runs with the copy that the installer made
    installed = bool(options.installer) and try_installer()
    if installed:
        for name in ("rotwk/game.dat", "rotwk/lotrbfme2ep1.exe", "AotR_Launcher.exe"):
            adb("push", options.starter, f"{NEW_GAME}/{name}")
    elif options.installer:
        shell(f"rm -rf '{NEW_GAME}'")
        adb("push", str(unzip(folder / "my-game.zip") / "AotR"), NEW_GAME)

    # Find a copy that is already there
    shell(f"mkdir -p /sdcard/Games && mv '{NEW_GAME}' {GAME}")
    open_launcher()
    check("It notices that the folder is gone", find("can't open the game folder") is not None)
    tap("Find my copy of the game")
    check("It finds a moved copy by itself", find("Ready to play", 60) is not None and "Games/AotR" in (setting("game_folder") or ""), setting("game_folder"))
    shell("settings delete global overlay_display_devices")
    time.sleep(3)
    shot("6_ready")
    shell("settings put global overlay_display_devices 1240x1080/420")
    time.sleep(3)
    open_launcher()
    find("Ready to play", 30)

    # A folder with many files, like the real game has
    shell(f"mkdir -p {GAME}/aotr/data; cd {GAME}/aotr/data && for i in $(seq 3000); do echo $i > Sound$i.wav; done")
    # Test builds up to 68 left these in each folder
    shell(f"cd {GAME} && touch .ciopfs aotr/.ciopfs aotr/data/.ciopfs rotwk/.ciopfs")
    # Start: installs the Windows layer, creates the container and prepares the game
    shell("logcat -c", check=False)
    tap("Play")
    started = time.time()
    check("The Windows layer installs", wait_for(lambda: app_file("files/rootfs/.winlator/.rfs_version"), 900) is not None)
    shortcut = wait_for(lambda: next((t for t in [app_file(USER + "/Desktop/Age of the Ring.desktop") or ""] if "execArgs" in t), None), 600)
    print(f"      (took {time.time() - started:.0f} seconds)")
    if not check("The game is set up", shortcut is not None, app_file(HOME + "/.container")):
        shot("7_setup_failed")
        return

    check("The start command is in place", "lotrbfme2ep1.exe" in shortcut and "execArgs=-mod G:\\aotr" in shortcut, shortcut)
    check("The controller layout is chosen", "controlsProfile=" in shortcut, shortcut)
    container = app_file(HOME + "/.container") or ""
    check("Wine's esync is on", "WINEESYNC=1" in container, container[:700])
    drives = json.loads(container or "{}").get("drives", "")
    check("The game folder is drive G, without the installer's drive", drives.endswith("G:/storage/emulated/0/Games/AotR") and "I:" not in drives, drives)
    hidden = shell(f"cd {GAME} && ls -A . aotr aotr/data rotwk | grep -E 'ciopfs|aotr-case'", check=False).split()
    check("The files from older test builds are gone", not hidden, hidden)
    settings = app_file(USER + "/AppData/Roaming/Age of the Ring/Options.ini") or ""
    check("The settings file is written", "Resolution = 1280 720" in settings and "ModelLOD = Medium" in settings, settings[:900])
    if installed:
        check("It keeps the installer's other settings", "MadeUpSetting = 7" in settings, settings[:900])
        check("The settings of the mod's launcher are there", "made=up" in (app_file(f"{USER}/AppData/Roaming/Age of the Ring/Launcher Files/config/aotr_settings.ini") or ""))
    registry = app_file(HOME + "/.wine/system.reg") or ""
    key = registry[registry.find("[Software\\\\Wow6432Node\\\\AotR]"):][:600] if "Wow6432Node\\\\AotR]" in registry else ""
    check("The registry values are written", '"StandalonePath"="G:\\\\"' in key and '"InstallPath"="G:\\\\aotr"' in key, key)
    check("The rest of the registry is intact", registry.count("\n[") > 1000, registry.count("\n["))

    session = wait_for(lambda: "XServerDisplayActivity" in current_screen(), 60)
    check("The game session opens", session is not None, current_screen())
    time.sleep(6)
    shot("8_session")
    servers = wait_for(lambda: app_file("files/rootfs/etc/resolv.conf"), 30) or ""
    check("Offline: no name servers", servers.strip() == "nameserver 127.0.0.1", servers)
    if options.starter:
        try_session(installed)
        start_repeatedly(5)
        if options.draw:
            try_drawing()
        if options.battle:
            try_accelerator()
        if installed:
            try_updating()
        try_export(installed)


def seen_by_windows(file="seen.txt"):
    """What the stand-in for the game wrote down, as a list of (name, value)."""
    text = shell(f"cat {GAME}/{file} 2>/dev/null", check=False)
    return [tuple(line.split(": ", 1)) for line in text.replace("\r", "").splitlines() if ": " in line]


def wait_for_windows():
    opened = wait_for(lambda: "Window" in dict(seen_by_windows()), 420)
    if not check("A Windows program starts", opened, shell("logcat -d | tail -40", check=False)):
        shot("8_no_windows")
        return None
    time.sleep(3)
    return dict(seen_by_windows())


def reacts(name, action, *expected):
    """Checks that an input makes the Windows program write down these lines, in this order."""
    before = len(seen_by_windows())
    action()

    def arrived():
        new = iter(seen_by_windows()[before:])
        return all(any(line == wanted for line in new) for wanted in expected)
    check(name, wait_for(arrived, 6) is not None, seen_by_windows()[before:][:24])


def pointer():
    places = [value for name, value in seen_by_windows() if name == "Pointer"]
    return tuple(map(int, places[-1].split())) if places else None


def key(code):
    return ("Key down", str(code))


def one_start():
    """Starts the game once more, and says how far it gets."""
    shell(f"rm -f {GAME}/seen.txt {GAME}/starter.txt {GAME}/close.txt")
    open_launcher()
    find("Ready to play", 30)
    tap("Play")
    if not wait_for(lambda: "Window" in dict(seen_by_windows()), 120):
        return "didn't start"
    # Both of the game's programs open a window
    if "failed" in (dict(seen_by_windows())["Window"], dict(seen_by_windows("starter.txt")).get("Window")):
        return "no window"
    time.sleep(3)
    for answer in ("ok", "slow", "slow", "slow"):
        press("Y")
        if wait_for(lambda: key(81) in seen_by_windows(), 6):
            return answer
    return "hung"


def start_repeatedly(times):
    """Starting has to work every time. That went wrong before: see "Starts that failed" in docs/DEVELOPMENT.md."""
    # The first test builds made a container without esync. The next start has to turn it back on
    path = f"{HOME}/.container"
    shell(f"am force-stop {APP}; run-as {APP} sed -i 's/\"aotrLauncher\":\"2\"/\"aotrLauncher\":\"1\"/; s/WINEESYNC=1/WINEESYNC=0/' {path}")
    older = "WINEESYNC=0" in (app_file(path) or "")
    results = [one_start() for _ in range(times)]
    check(f"The game starts {times} times in a row", set(results) <= {"ok", "slow"}, results)
    container = app_file(path) or ""
    check("An older setup gets esync back", older and "WINEESYNC=1" in container and '"aotrLauncher":"2"' in container, container[:700])


def session_file(kind):
    """What the app keeps about the last session: its log, or with "speed" how fast the game ran."""
    return shell(f"run-as {APP} sh -c 'cat $(ls files/sessions/*.{kind} | tail -1)'", check=False)


def our_box64():
    """The check number of the Box64 that we build ourselves, as it is in the app's file."""
    with zipfile.ZipFile(options.apk) as apk:
        name = next(name for name in apk.namelist() if re.fullmatch(r"assets/box64/box64-.*-aotr\.tzst", name))
        unpacked = subprocess.run(["zstd", "-dc"], input=apk.read(name), capture_output=True, check=True).stdout
    with tarfile.open(fileobj=io.BytesIO(unpacked)) as files:
        return hashlib.sha256(files.extractfile("usr/local/bin/box64").read()).hexdigest()


def try_drawing():
    """Has another program draw with Direct3D in place of the game, and then calculate. This machine has no graphics
    chip, so the drawing doesn't get far. But the program sees which settings DXVK gets."""
    shell(f"rm -f {GAME}/drawn.txt {GAME}/numbers.txt; mv {GAME}/rotwk/game.dat {GAME}/game.kept")
    adb("push", options.draw, f"{GAME}/rotwk/game.dat")
    adb("push", options.numbers, f"{GAME}/numbers.exe")
    open_launcher()
    find("Ready to play", 30)
    press("RIGHT")
    choose("Measure the next game")
    check("A turns on measuring", setting("measuring") == "true", f"{focused()}, {setting('measuring')}")
    shot("13_measure")
    tap("Play")
    wait_for(lambda: "End" in dict(seen_by_windows("drawn.txt")), 180)
    shot("13_drawing")
    drawn = dict(seen_by_windows("drawn.txt"))
    print("      " + "\n      ".join(f"{name}: {value}" for name, value in drawn.items()))
    # Without this, the game gets very slow when it reads back what it has drawn
    check("DXVK gets the setting for this game", drawn.get("Settings for DXVK") == "d3d9.cachedDynamicBuffers = True", drawn)
    used = shell(f"run-as {APP} sha256sum files/rootfs/usr/local/bin/box64", check=False).split()
    check("The game runs with our own Box64", used and used[0] == our_box64(), used)
    wanted = (Path(__file__).parent / "made_up_game/numbers.txt").read_text().splitlines()
    numbers = shell(f"cat {GAME}/numbers.txt", check=False).splitlines()
    check("Box64 calculates like a PC", numbers == wanted, [line for line in numbers if line not in wanted][:20] or numbers[:5])
    check("The launcher comes back after drawing", find("Ready to play", 90) is not None, current_screen())
    # It looked where the program is while that worked at a place that it wrote down
    measured = app_file(f"{HELPER}/measured.txt") or ""
    print("      " + "\n      ".join(line[:200] for line in measured.splitlines()))
    place = int(drawn.get("Working at", "0"), 16)
    times = [(int(at, 16) - place, int(count)) for line in measured.splitlines() if line.startswith("game.dat")
             for at, count in re.findall(r" (\w+)\*(\d+)", line.partition(" called from")[0])]
    there = sum(count for distance, count in times if 0 <= distance < 256)
    check("Measuring finds where the program is busy", there > 40 and there > 0.8 * sum(count for _, count in times), f"{there} of {times[:20]}")
    check("The next game isn't measured", setting("measuring") == "false", setting("measuring"))
    log = session_file("txt")
    print("      " + "\n      ".join(line for line in log.splitlines() if re.search(r"DXVK|Driver|Memory Type|FPS|Effective|d3d9\.|err:", line)))
    shell(f"mv {GAME}/game.kept {GAME}/rotwk/game.dat")


def try_accelerator():
    """Has the made-up battle run with the BFME2 Accelerator. This machine has no graphics chip, so the battle is over
    when it wants to draw. But before that, it does what the game does while it loads."""
    check("The BFME2 Accelerator is off at first", setting("accelerated") != "true" and app_file(f"{HELPER}/bfme2_accel.log") is None
          and "BFME2 Accelerator false" in session_file("txt"), setting("accelerated"))
    shell(f"rm -f {GAME}/battle.txt; mkdir {GAME}/kept; mv {GAME}/rotwk/* {GAME}/kept/")
    for file in Path(options.battle).iterdir():
        adb("push", str(file), f"{GAME}/rotwk/{file.name}")
    write_to_game("battle.cfg", "1 0 1 addon\n")
    open_launcher()
    find("Ready to play", 30)
    press("RIGHT")
    choose("BFME2 Accelerator")
    check("A turns on the BFME2 Accelerator", setting("accelerated") == "true", f"{focused()}, {setting('accelerated')}")
    shot("13_accelerator")
    # Both at once, because they share a program
    choose("Measure the next game")
    tap("Play")
    seen = wait_for(lambda: dict(seen_by_windows("battle.txt")), 180) or {}
    check("The launcher comes back after the battle", find("Ready to play", 90) is not None, current_screen())
    print("      " + "\n      ".join(f"{name}: {value}" for name, value in seen_by_windows("battle.txt")))
    check("The add-on is in the game", seen.get("Add-on") == "loaded", seen)
    notes, log = app_file(f"{HELPER}/helper.txt") or "", app_file(f"{HELPER}/bfme2_accel.log") or ""
    print("      " + "\n      ".join(line[:250] for line in (notes + log).splitlines()))
    check("Our program says how it went", "has 3 of 3 libraries" in notes and "The add-on is in the game" in notes and "The game ended with" in notes, notes)
    check("The add-on uses what doesn't depend on the version of the game", "Only the parts that do not depend on a build" in log and "live" in log, log[:1500])
    check("The add-on has our settings", "of at most 1000 MB) in C:\\aotr-helper\\texcache" in log and "FileWarm = 0" in log, log[-1500:])
    textures = shell(f"run-as {APP} sh -c 'readlink {HELPER}/texcache; ls -d cache/textures'", check=False).split()
    check("Its textures go to the app's cache", len(textures) == 2 and textures[0].endswith(f"{APP}/cache/textures"), textures)
    check("Box64 gets the setting for it", "[/bfme2_accel.dll]" in (app_file(f"{HOME}/.box64rc") or ""), app_file(f"{HOME}/.box64rc"))
    check("Measuring works at the same time", " looks, busy " in (app_file(f"{HELPER}/measured.txt") or ""), app_file(f"{HELPER}/measured.txt"))
    press("RIGHT")
    choose("BFME2 Accelerator")
    check("A turns it off again", setting("accelerated") == "false", f"{focused()}, {setting('accelerated')}")
    shell(f"rm {GAME}/rotwk/*; mv {GAME}/kept/* {GAME}/rotwk/; rmdir {GAME}/kept")


def try_updating():
    """Opens the stand-in for the mod's own launcher, which updates the game. Starts with the offline switch on."""
    # Test builds up to 64 leave this behind. It starts the mod's launcher without the script that keeps its errors
    shortcut = f"{USER}/Desktop/Update Age of the Ring.desktop"
    old = ("[Desktop Entry]\nName=Update Age of the Ring\nExec=wine G:" + "\\" * 4 + "AotR_Launcher.exe\nType=Application\n"
           "StartupWMClass=AotR_Launcher.exe\n\n[Extra Data]\nexecArgs=\n")
    shell(f"echo {base64.b64encode(old.encode()).decode()} | run-as {APP} sh -c 'base64 -d > \"{shortcut}\"'")
    # A copy from a newer installer has no game.dat, and the mod's launcher downloads it. The stand-in also closes
    # and starts itself again, like after an update of its own
    shell(f"rm -f {GAME}/updater.txt; touch {GAME}/restart.txt; mv {GAME}/rotwk/game.dat {GAME}/engine.new")
    open_launcher()
    check("It says that only the engine is missing", find("Almost ready", 30) is not None, screen_text())
    if setting("offline") != "true":
        tap("Play offline")
    check("The D-pad reaches the button for the engine", reach("Get the engine", "LEFT", "LEFT", "UP"), focused())
    press("A")
    check("It says that this turns the offline switch off", find("Play offline gets turned off", 10) is not None
          and "Get the game's engine?" in screen_text(), screen_text())
    shot("13_update")
    check("The D-pad reaches the button for the mod's launcher", reach("Open", "DOWN", "RIGHT"), focused())
    press("A")
    seen = wait_for(lambda: next((s for s in [dict(seen_by_windows("updater.txt"))] if "Window" in s), None), 120) or {}
    check("The mod's launcher opens in the game's folder", (seen.get("Window"), seen.get("Folder"), seen.get("StandalonePath")) == ("open", "G:\\", "G:\\"), seen)
    check("The mod's launcher gets a larger screen", seen.get("Screen width") == "1366", seen.get("Screen width"))
    check("The mod's launcher has a network", seen.get("Finding a server") == "works" and setting("offline") == "false", seen)
    check("The start from an older build is replaced", "wscript.exe" in (app_file(shortcut) or ""), app_file(shortcut))
    # A session ends a few seconds after its last program
    time.sleep(8)
    check("The mod's launcher can start itself again", seen.get("Arguments") == "again" and "XServerDisplayActivity" in current_screen(),
          f"{seen}, {current_screen()}")
    shot("14_updater")
    # The pointer starts in the corner, and the window doesn't fill the screen
    gamepad.tilt(0, 1)
    gamepad.tilt(1, 1, 0.6)
    press("A")
    check("With the engine, the game is ready", find("Ready to play", 60) is not None and "LauncherActivity" in current_screen()
          and seen.get("Engine") == "installed", f"{seen}, {current_screen()}, {screen_text()}")
    check("A click closed the mod's launcher", dict(seen_by_windows("updater.txt")).get("End") == "closed normally", seen_by_windows("updater.txt"))
    check("It says nothing about a crash then", find("launcher crashed", 4) is None, screen_text())

    # The launcher of version 9.2.0 stopped like this on an Ayn Thor, because the mod's server sends more than it can handle
    reason = "TypeError: Version.__init__() takes 5 positional arguments but 7 were given"
    shell(f"rm -f {GAME}/restart.txt; echo '{reason}' > {GAME}/crash.txt")
    press("RIGHT")
    choose("Update the game")
    check("It asks before an update, too", find("Look for an update?", 10) is not None, screen_text())
    reach("Open", "DOWN", "RIGHT")
    press("A")
    check("It says when the mod's launcher is too old", find("The mod's launcher is too old", 120) is not None and "Import a ZIP" in screen_text(), screen_text())
    shot("14_update_too_old")
    check("The D-pad reaches the button for the mod's website", reach("Open website", "DOWN", "RIGHT"), focused())
    tap("Close")

    # Any other error
    shell(f"rm {GAME}/crash.txt; touch {GAME}/crash.txt")
    press("RIGHT")
    choose("Update the game")
    reach("Open", "DOWN", "RIGHT")
    press("A")
    check("It says why the mod's launcher crashed", find("The mod's launcher crashed", 120) is not None and "KeyError: 'made_up'" in screen_text(), screen_text())
    shot("14_update_crashed")
    check("The D-pad reaches the button for the logs there", reach("Export logs", "DOWN", "RIGHT"), focused())
    tap("Close")
    shell(f"rm -f {GAME}/crash.txt")


def read_export():
    """The newest log export, and its parts by their titles."""
    folder = "/sdcard/Documents/AotR Android"
    names = [name for name in shell(f"ls '{folder}'", check=False).split() if name.startswith("aotr-log-")]
    text = shell(f"cat '{folder}/{names[-1]}'") if names else ""
    if options.screens:
        Path(options.screens, "export.txt").write_text(text)
    return text, dict(re.findall(r"^=== (.*?) ===\n(.*?)(?=^=== |\Z)", text, re.M | re.S))


def try_export(installed):
    """Lets the stand-in crash, and then exports the logs like a player would, with the controller."""
    shell(f"rm -f {GAME}/seen.txt {GAME}/close.txt; touch {GAME}/crash.txt")
    open_launcher()
    find("Ready to play", 30)
    tap("Play")

    crashed = wait_for(lambda: "Unhandled" in session_file("txt"), 120)
    check("The log of a session says why a program crashed", crashed, session_file("txt")[-3000:])
    time.sleep(2)
    shot("15_crash")
    shell(f"rm -f {GAME}/crash.txt")

    open_launcher()
    find("Ready to play", 30)
    check("The D-pad reaches the button for the logs", reach("Export logs", "DOWN"), focused())
    press("A")
    # The Android in a container has no app to share with. The share screen is tried in try_card.py
    check("The logs are saved", find("The logs are saved", 40) is not None or "hooser" in current_screen(), current_screen() + screen_text())
    shot("16_export")
    shell("input keyevent KEYCODE_BACK")
    text, parts = read_export()
    wanted = ["Device", "Launcher", "Windows settings", "Last session", "Earlier session 1", "Last installation",
              "Last update", "Logs of the game and its launcher", "Android's log for this app"]
    check("The export has every part", set(wanted) <= set(parts) and "(not available" not in text, list(parts) + re.findall(r"\(not available.*", text))
    check("It has the crash", "Unhandled" in parts.get("Last session", ""), parts.get("Last session", "")[-1500:])
    check("It says how fast the processor may run", re.search(r"^Processor: .* MHz, now allowed( -?\d+)+$", parts.get("Device", ""), re.M), parts.get("Device", ""))
    check("It has the game second by second", "--- The game second by second" in text, list(parts))
    check("It has what kept the game busy", " looks, busy " in parts.get("What kept the game busy", ""), parts.get("What kept the game busy"))
    if options.battle:
        addon = parts.get("BFME2 Accelerator", "")
        check("It has the log of the BFME2 Accelerator", "The add-on is in the game" in addon and "BFME2 Accelerator loaded" in addon, addon[:1500])
        check("The last session was without it", "Starting Age of the Ring\n" in parts.get("Last session", "")
              and "BFME2 Accelerator false" in parts.get("Last session", ""), parts.get("Last session", "")[:800])
    if installed:
        check("It has the session before that", "Starting Update Age of the Ring" in parts.get("Earlier session 1", "")
              and "The session ended" in parts.get("Earlier session 1", ""), parts.get("Earlier session 1"))
        check("It has the reason why the mod's launcher crashed", "KeyError: 'made_up'" in parts.get("Last update", "")
              and "code -" in parts.get("Last update", ""), parts.get("Last update"))
        check("It has the version of the mod", re.search(r"^Version of the mod: \d", parts.get("Windows settings", ""), re.M), parts.get("Windows settings", "")[:300])
    serials = re.findall(r'ergc\].*?@="(\w{20})"', app_file(HOME + "/.wine/system.reg") or "", re.S)
    check("It has no serial number", serials and not any(serial in text for serial in serials), f"{len(serials)} serial numbers")


def try_session(installed):
    seen = wait_for_windows()
    if seen is None:
        return
    shot("8_windows")

    def expect(name, value):
        check(f"Windows sees: {name}", seen.get(name) == value, seen.get(name))

    check("Both parts of the game open a window",
          (dict(seen_by_windows("starter.txt")).get("Window"), seen.get("Window")) == ("open", "open"), seen)
    expect("Command", '"G:\\rotwk\\game.dat" -mod G:\\aotr')
    expect("Folder", "G:\\rotwk")
    expect("Mod folder", "found")
    expect("Name with other capitals", "found")
    delays = [int(seen.get(f"Microseconds to miss a {kind}", -1)) for kind in ("file", "short name", "listed file")]
    print(f"      (microseconds to find out that a file isn't there, among 3,000: {delays})")
    check("Windows quickly finds out that a file isn't there", all(0 <= delay < 8000 for delay in delays) or not ignores_case(), delays)
    expect("InstallPath", "G:\\aotr")
    expect("UserDataLeafName", "Age of the Ring")
    # The stand-in for the installer writes another version than the real one
    expect("Engine Version", str(0x20009 if installed else 0x10003))
    expect("Original InstallPath", "G:\\rotwk\\")
    expect("Second game", "G:\\bfme2")
    expect("Serial number", "20 letters, the same in both places")
    expect("Second serial number", "20 letters, the same in both places")
    expect("Settings file", "Resolution = 1280 720")
    expect("Screen width", "1280")
    expect("Finding a server", "fails")
    check("Offline: no address on the network", seen.get("Network adapters", "").strip() in ("none", "0.0.0.0"), seen.get("Network adapters"))

    # Playing with the controller
    gamepad.tilt(0, -1, 0.5)
    left = pointer()
    gamepad.tilt(0, 1)
    right = pointer()
    check("The left stick moves the pointer", left and right and right[0] > left[0] + 100, f"{left} to {right}")
    reacts("A clicks", lambda: press("A"), ("Mouse", "left button"))
    reacts("X right-clicks", lambda: press("X"), ("Mouse", "right button"))
    reacts("Y selects the army (Q)", lambda: press("Y"), key(81))
    reacts("B is Esc", lambda: press("B"), key(27))
    reacts("The right stick moves the view (arrow keys)", lambda: (gamepad.tilt(4, -1, 0.4), gamepad.tilt(3, 1, 0.4)), key(38), key(39))
    reacts("The D-pad selects groups (1 to 4)", lambda: press("UP", "RIGHT", "DOWN", "LEFT"), key(49), key(50), key(51), key(52))

    def save_group():
        gamepad.set("L1", True)
        time.sleep(0.1)
        press("RIGHT")
        gamepad.set("L1", False)
    reacts("L1 and the D-pad save a group (Ctrl+2)", save_group, key(17), key(50), ("Key up", "17"))
    before = len(seen_by_windows())
    press("L2", "R2")
    time.sleep(1)
    zoom = [int(value) for name, value in seen_by_windows()[before:] if name == "Key down"]
    # The number pad's 2 and 8 count as arrows for ordinary programs while Num Lock is off
    check("The triggers zoom (number pad 2 and 8)", zoom in ([98, 104], [40, 38]), zoom)

    before = len(seen_by_windows())
    gamepad.set("L2", True)
    time.sleep(0.3)
    gamepad.tilt(0, 1, 0.5)
    time.sleep(0.5)
    held = [line for line in seen_by_windows()[before:] if line[0].startswith("Key")]
    gamepad.set("L2", False)
    time.sleep(1)
    after = [line for line in seen_by_windows()[before:] if line[0].startswith("Key")]
    check("A trigger stays down while a stick moves", [n for n, _ in held] == ["Key down"] and [n for n, _ in after] == ["Key down", "Key up"], after)

    def flick():
        for value in (32767, -32767, 0):
            gamepad.change(3, 3, value)
            time.sleep(0.4)
    reacts("A flick of the stick changes direction", flick, key(39), ("Key up", "39"), key(37), ("Key up", "37"))

    # The second screen
    displays = [int(d) for d in re.findall(r"mDisplayId=(\d+)", shell("dumpsys display", check=False))]
    second = max(displays, default=0)
    if check("The simulated second screen is there", second > 0, displays):
        reacts("A button on the second screen works", lambda: shell(f"input -d {second} tap 372 975"), key(81))
        start = pointer()
        shell(f"input -d {second} swipe 300 300 700 500 600")
        time.sleep(1)
        end = pointer()
        check("The touchpad on the second screen moves the pointer", start != end, f"{start} to {end}")
        reacts("A tap on the touchpad clicks", lambda: shell(f"input -d {second} tap 500 400"), ("Mouse", "left button"))
        reacts("The controller still plays afterwards", lambda: press("Y"), key(81))

    speed = re.findall(r"^\d\d:\d\d:\d\d(?: \S+){10}$", session_file("speed"), re.M)
    print("      " + "\n      ".join(speed[:3] + speed[-3:]))
    # Seconds that look the same share a line
    check("The log follows the game each second", len(speed) >= 15, session_file("speed")[:1500])

    # Leaving with the controller only
    press("SELECT")
    check("Select opens the side menu", find("Input Controls", 30) is not None)
    shot("9_menu")
    count = len(seen_by_windows())
    try:
        choose("Exit", 20)
    except RuntimeError as error:
        check("The controller reaches Exit in the side menu", False, error)
        shell(f"am force-stop {APP}")
        open_launcher()
    check("The menu keeps the controller away from the game", len(seen_by_windows()) == count, seen_by_windows()[count:])
    check("Exit goes back to the launcher", find("Ready to play", 60) is not None and "LauncherActivity" in current_screen(), current_screen())
    shot("10_back")

    # Again, online this time, to see that the switch makes the difference
    shell(f"rm -f {GAME}/seen.txt")
    tap("Play offline")
    check("The offline switch is off", setting("offline") == "false", setting("offline"))
    tap("Play")
    seen = wait_for_windows()
    if seen is None:
        return
    check("Online: a server is found", seen.get("Finding a server") == "works", seen)
    check("Online: there is a network adapter", seen.get("Network adapters", "").strip() not in ("", "none", "0.0.0.0"), seen.get("Network adapters"))
    shell(f"touch {GAME}/close.txt")
    check("The game's own end is noticed", wait_for(lambda: "End" in dict(seen_by_windows()), 30) is not None)
    check("The launcher comes back", find("Ready to play", 60) is not None, current_screen())

    # Winlator's own screens still work
    press("RIGHT")
    choose("Winlator settings")
    check("Winlator's settings open", find("Age of the Ring", 20) is not None and "MainActivity" in current_screen(), current_screen())
    shot("11_winlator")


def run(steps):
    """Goes through the checks, and ends the program with 1 if one of them failed."""
    parser.parse_args(namespace=options)
    try:
        steps()
    except Exception as error:  # Report it like any other failure, with the log below
        check("The try-out runs to the end", False, error)
        shot("0_problem")
        print("      What Android did last:\n" + shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'; "
              f"logcat -d -b events | grep -E 'wm_|am_' | grep {APP} | tail -25 | cut -c1-200", check=False))
    crash = shell("logcat -d -b crash", check=False).strip()
    check("Nothing crashed", APP not in crash, crash[-3000:])
    shot("12_end")
    shell("settings delete global overlay_display_devices", check=False)
    print(f"\n{len(failures)} problems")
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    run(try_launcher)
