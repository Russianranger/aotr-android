#!/usr/bin/env python3
"""Tries the launcher on a connected Android device, with a made-up copy of the game.

  i686-w64-mingw32-gcc -O2 -mwindows -static -o starter.exe \\
      tools/made_up_game/made_up_game.c -liphlpapi -lws2_32
  python3 tools/try_launcher.py app.apk --starter starter.exe --screens folder

It goes through finding and importing the game, moving around with a controller, the
settings, the first start, what a Windows program sees once it runs, playing with the
controller and the second screen, and going back. It says nothing about the real game or
its frame rate.

It uninstalls the app first, so don't run it on a device that holds your saved games.
"""
import argparse
import json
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
GAME = "/sdcard/Games/AotR"
failures = []
options = argparse.ArgumentParser(description="Tries the launcher on a connected Android device.")
options.add_argument("apk")
options.add_argument("--starter", help="the compiled stand-in for the game's starter")
options.add_argument("--screens", help="a folder for screenshots")
options = options.parse_args()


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


def open_launcher():
    shell(f"am force-stop {APP}")
    shell(f"am start -W --display 0 -n {APP}/com.aotr.launcher.LauncherActivity")


def try_launcher():
    global gamepad
    gamepad = Gamepad()
    if not check("Android sees the made-up gamepad", gamepad.works, shell("ls -l /dev/uinput /dev/input; cat /proc/bus/input/devices", check=False)):
        return

    starter = Path(options.starter).read_bytes() if options.starter else b"MZ made up"
    game_files = {"aotr/mod.big": b"mod", "bfme2/art.big": b"art", "rotwk/game.dat": b"MZ made up", "rotwk/lotrbfme2ep1.exe": starter}

    adb("uninstall", APP, check=False)
    shell(f"rm -rf {GAME} '/sdcard/Age of the Ring' /sdcard/Download/my-game.zip")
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
    rows = ["Play offline", "Show FPS", "Choose the game folder", "Import a ZIP", "Download from a link",
            "Controller layout", "Winlator settings"]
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
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / "my-game.zip"
        with zipfile.ZipFile(path, "w") as z:
            for name, data in game_files.items():
                z.writestr("AotR/" + name, data)
        adb("push", str(path), "/sdcard/Download/my-game.zip")
    tap("Import a ZIP")
    choose("Download/")
    shot("4_browser")
    choose("my-game.zip")
    check("It asks before unpacking", find("Import the game?") is not None)
    shot("5_import")
    tap("Import")
    check("The imported game is ready", find("Ready to play", 30) is not None)
    check("Its files are unpacked", "game.dat" in shell("ls '/sdcard/Age of the Ring/rotwk'", check=False))

    # Find a copy that is already there
    shell(f"mkdir -p /sdcard/Games && mv '/sdcard/Age of the Ring' {GAME}")
    open_launcher()
    check("It notices that the folder is gone", find("can't open the game folder") is not None)
    tap("Find my copy of the game")
    check("It finds a moved copy by itself", find("Ready to play", 60) is not None and "Games/AotR" in (setting("game_folder") or ""), setting("game_folder"))
    shot("6_ready")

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
    check("The game folder is drive G", "G:" in container and "AotR" in container, container)
    settings = app_file(USER + "/AppData/Roaming/Age of the Ring/Options.ini") or ""
    check("The settings file is written", "Resolution = 1280 720" in settings, settings[:200])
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
        repeat_sessions(6)


def seen_by_windows():
    """What the stand-in for the game wrote down, as a list of (name, value)."""
    text = shell(f"cat {GAME}/seen.txt 2>/dev/null", check=False)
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


def docker(command):
    return subprocess.run(["sudo", "docker", "exec", "android", "sh", "-c", command], stdout=subprocess.PIPE, stderr=subprocess.STDOUT).stdout.decode(errors="replace")


seen_dump = []


def look_closer(title):
    print(f"DEBUG {title}; center {center_color()}")
    print(shell("logcat -d -s AOTRDBG | tail -n +2 | tail -8 | cut -c7-150", check=False))
    if len(seen_dump) > 1:
        return
    seen_dump.append(title)
    text = docker("debuggerd -b $(pidof com.aotr.app)")
    for block in text.split("\n\n"):
        lines = [l.strip() for l in block.splitlines()]
        frames = [re.sub(r"\(BuildId.*|pc [0-9a-f]+ +", "", l)[:120] for l in lines if l.startswith("#")]
        if any("libwinlator" in l or "winlator" in l for l in frames) and lines:
            print(lines[0][:60] + "\n  " + "\n  ".join(frames[:7]), flush=True)


def center_color():
    """The color in the middle of the screen, to tell whether the Windows program has drawn anything."""
    raw = adb("exec-out", "screencap", binary=True)
    width, height = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
    start = len(raw) - width * height * 4 + (height // 4 * 3 * width + width // 2) * 4
    return tuple(raw[start:start + 3])


def one_session():
    """Starts the stand-in, and says how far it gets."""
    shell(f"rm -f {GAME}/seen.txt {GAME}/close.txt; logcat -c", check=False)
    shell(f"am start -W --display 0 -n {APP}/com.aotr.launcher.LauncherActivity")
    find("Ready to play", 30)
    tap("Play")
    if not wait_for(lambda: "Window" in dict(seen_by_windows()), 60):
        return "never opened"
    time.sleep(3)
    before = len(seen_by_windows())
    press("Y")
    reacted = wait_for(lambda: key(81) in seen_by_windows()[before:], 5)
    drawn = center_color()[2] > 50
    return "ok" if reacted else "drew, then hung" if drawn else "hung before drawing"


def edit(path, old, new):
    text = app_file(path) or ""
    if old not in text:
        print(f"DEBUG {old} is not in {path}: {text[:600]}")
    shell(f"run-as {APP} sed -i 's|{old}|{new}|' '{path}'", check=False)


def repeat_sessions(times):
    settings, container = "shared_prefs/launcher.xml", HOME + "/.container"
    print("DEBUG " + (app_file(container) or "")[:900])
    conditions = [
        ("as it is", None),
        ("no second screen", (settings, "</map>", '<boolean name="second_screen" value="false" /></map>')),
        ("and no FPS counter", (settings, "</map>", '<boolean name="show_fps" value="false" /></map>')),
        ("and careful Box64", (container, "PERFORMANCE", "COMPATIBILITY")),
        ("and no esync", (container, "WINEESYNC=1", "WINEESYNC=0")),
    ]
    for name, change in conditions:
        shell(f"am force-stop {APP}")
        if change:
            edit(*change)
        results = []
        for _ in range(times):
            results.append(one_session())
            shell(f"am force-stop {APP}")
        print(f"DEBUG {name}: {results}", flush=True)


def try_session():
    seen = wait_for_windows()
    if seen is None:
        return
    shot("8_windows")

    def expect(name, value):
        check(f"Windows sees: {name}", seen.get(name) == value, seen.get(name))

    expect("Command", '"G:\\rotwk\\lotrbfme2ep1.exe" -mod G:\\aotr')
    expect("Folder", "G:\\rotwk")
    expect("Mod folder", "found")
    expect("InstallPath", "G:\\aotr")
    expect("UserDataLeafName", "Age of the Ring")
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


def main():
    try:
        try_launcher()
    except Exception as error:  # Report it like any other failure, with the log below
        check("The try-out runs to the end", False, error)
    crash = shell("logcat -d -b crash", check=False).strip()
    check("Nothing crashed", APP not in crash, crash[-3000:])
    shot("12_end")
    shell("settings delete global overlay_display_devices", check=False)
    print(f"\n{len(failures)} problems")
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()
