#!/usr/bin/env python3
"""Tries the launcher on a connected device or emulator, with a made-up game folder.

Usage: python3 tools/try_launcher.py app.apk [folder for screenshots]

It checks everything up to the moment Windows starts: finding and importing the
game, controller navigation, the settings, and what the launcher prepares for the
game. It can't check the game itself, because the made-up copy has no real program.

It uninstalls the app first, so don't run it on a device that holds your saved games.
"""
import re
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

APP = "com.aotr.app"
HOME = "files/rootfs/home/xuser-1"
USER = HOME + "/.wine/drive_c/users/xuser"
GAME_FILES = {
    "aotr/mod.big": b"mod", "bfme2/art.big": b"art",
    "rotwk/game.dat": b"MZ made up", "rotwk/lotrbfme2ep1.exe": b"MZ made up",
}
failures = []
shots = Path(sys.argv[2]) if len(sys.argv) > 2 else None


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
    if shots:
        shots.mkdir(parents=True, exist_ok=True)
        (shots / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True))


def nodes():
    """What is on the screen now, as a list of attribute dictionaries."""
    for _ in range(5):
        out = shell("uiautomator dump /sdcard/try_ui.xml", check=False)
        if "dumped to" in out:
            text = shell("cat /sdcard/try_ui.xml")
            return [dict(node.attrib) for node in ET.fromstring(text[text.index("<?xml"):]).iter("node")]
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


def press(*buttons):
    for button in buttons:
        shell(f"input gamepad keyevent KEYCODE_{button}")
        time.sleep(0.4)


def focused():
    return next((first_line(n) for n in nodes() if n.get("focused") == "true"), None)


def wait_for(what, seconds):
    end = time.time() + seconds
    while time.time() < end:
        value = what()
        if value:
            return value
        time.sleep(2)
    return None


def current_screen():
    found = re.search(r"mResumedActivity.*?/(\S+)|topResumedActivity=.*?/(\S+)", shell("dumpsys activity activities", check=False))
    return next((g for g in found.groups() if g), "").rstrip("}") if found else ""


def try_launcher(apk):
    adb("uninstall", APP, check=False)
    shell("rm -rf /sdcard/Games/AotR '/sdcard/Age of the Ring' /sdcard/Download/my-game.zip")
    # A simulated second screen, about the size of the lower one on an Ayn Thor
    shell("settings put global overlay_display_devices 1240x1080/420")
    adb("install", apk)
    shell("logcat -c", check=False)
    shell(f"am start -W -n {APP}/com.aotr.launcher.LauncherActivity")

    check("The launcher opens", find("Find my copy of the game") is not None, current_screen())
    shot("1_start")

    # Controller only
    press("DPAD_RIGHT")
    for _ in range(10):
        press("DPAD_UP")
    seen = [focused()]
    for _ in range(10):
        press("DPAD_DOWN")
        seen.append(focused())
    rows = ["Play offline", "Show FPS", "Touchpad on the second screen", "Choose the game folder", "Import a ZIP",
            "Download from a link", "Controller layout", "Winlator settings"]
    check("The D-pad reaches every row", seen[:len(rows)] == rows, seen)
    shot("2_last_row")
    for _ in range(10):
        press("DPAD_UP")
    press("BUTTON_A")
    check("A flips the offline switch", setting("offline") == "true", f"focus on {focused()}, offline={setting('offline')}")
    press("DPAD_LEFT")
    check("The D-pad reaches the main button", focused() == "Find my copy of the game", focused())
    shot("3_controller")

    # No game yet
    tap("Find my copy of the game")
    tap("Allow")
    check("It says when there is no game", find("No copy found", 60) is not None)
    shot("3_no_copy")
    tap("OK")

    # Import a ZIP through the built-in file browser
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / "my-game.zip"
        with zipfile.ZipFile(path, "w") as z:
            for name, data in GAME_FILES.items():
                z.writestr("AotR/" + name, data)
        adb("push", str(path), "/sdcard/Download/my-game.zip")
    tap("Import a ZIP")
    tap("Download/")
    shot("4_browser")
    row = find("my-game.zip")
    tap(first_line(row) if row else "my-game.zip")
    check("It asks before unpacking", find("Import the game?") is not None)
    shot("5_import")
    tap("Import")
    check("The imported game is ready", find("Ready to play", 30) is not None)
    check("Its files are unpacked", "game.dat" in shell("ls '/sdcard/Age of the Ring/rotwk'", check=False))

    # Find a copy that is already there
    shell("mkdir -p /sdcard/Games && mv '/sdcard/Age of the Ring' /sdcard/Games/AotR")
    shell(f"am force-stop {APP}")
    shell(f"am start -W -n {APP}/com.aotr.launcher.LauncherActivity")
    check("It notices that the folder is gone", find("can't open the game folder") is not None)
    tap("Find my copy of the game")
    check("It finds a moved copy by itself", find("Ready to play", 60) is not None and "Games/AotR" in (setting("game_folder") or ""), setting("game_folder"))
    shot("6_ready")

    # Start: installs the Windows layer, creates the container and prepares the game
    shell("logcat -c", check=False)
    tap("Play")
    started = time.time()
    check("The Windows layer installs", wait_for(lambda: app_file("files/rootfs/.winlator/.rfs_version"), 900) is not None)
    shortcut = wait_for(lambda: app_file(USER + "/Desktop/Age of the Ring.desktop"), 600)
    print(f"      (took {time.time() - started:.0f} seconds)")
    if not check("The game is set up", shortcut is not None, app_file(HOME + "/.container")):
        shot("7_setup_failed")
        return

    check("The start command is in place", "lotrbfme2ep1.exe" in shortcut and "execArgs=-mod G:\\aotr" in shortcut, shortcut)
    check("The controller layout is chosen", "controlsProfile=" in shortcut, shortcut)
    container = app_file(HOME + "/.container") or ""
    check("The game folder is drive G", "G:" in container and "AotR" in container, container)
    options = app_file(USER + "/AppData/Roaming/Age of the Ring/Options.ini") or ""
    check("The settings file is written", "Resolution = 1280 720" in options, options[:200])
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
    adapters = app_file("files/rootfs/tmp/ifaddrs")
    if adapters is not None:
        check("Offline: no network adapter", "eth0,0," in adapters, adapters)


def main():
    try:
        try_launcher(sys.argv[1])
    except Exception as error:  # Report it like any other failure, with the log below
        check("The try-out runs to the end", False, error)
    crash = shell("logcat -d -b crash", check=False).strip()
    check("Nothing crashed", APP not in crash, crash[-3000:])
    shot("9_end")
    shell("settings delete global overlay_display_devices", check=False)
    print(f"\n{len(failures)} problems")
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()
