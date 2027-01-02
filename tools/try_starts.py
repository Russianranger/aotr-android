#!/usr/bin/env python3
"""Starts the stand-in for the game again and again, on a connected Android device, and counts how often
that works. For finding out why a start fails: see "Starts that failed" in docs/DEVELOPMENT.md.

  python3 tools/try_starts.py app.apk --starter starter.exe --times 40
  python3 tools/try_starts.py app.apk --starter starter.exe --set preset=NONE --set WINEESYNC=0
  python3 tools/try_starts.py app.apk --starter starter.exe --set log=driver,seh,module

Like try_launcher.py, it erases the app's data and its game folder.
"""
import json
import re
import subprocess
import tempfile
import time
from collections import Counter
from pathlib import Path

import try_launcher as device
from try_launcher import APP, GAME, HOME, adb, app_file, check, current_screen, find, one_start, open_launcher, options, shell, shot, tap, wait_for

LOG = "/sdcard/Documents/AotR Android/logs.txt"
# Lines of the log that only get in the way
NOISE = "KEYBOARD_MapDeadKeysym|DetectLayout|:module:(map_image|load_dll|get_load_order|build_module|LdrGet|FindRes|LoadRes)"

device.parser.add_argument("--times", type=int, default=40, help="how many starts")
device.parser.add_argument("--set", action="append", default=[], metavar="NAME=VALUE",
                           help="a variable for the Windows layer, or preset=ID for another Box64 preset, "
                                "screen=1 for a second screen, log=driver,seh to print these parts of Wine's log")


def copy_to_app(file, path):
    """Puts a file from this computer into the app's private folder."""
    adb("push", str(file), "/data/local/tmp/file")
    shell(f"chmod 644 /data/local/tmp/file; run-as {APP} cp /data/local/tmp/file {path}; rm /data/local/tmp/file")


def write_app_file(path, text):
    file = Path(tempfile.mkdtemp()) / "file"
    file.write_text(text)
    copy_to_app(file, path)


def change_preferences(name, *entries):
    """Puts entries into a file with settings of the app, which must not run at that time."""
    path = f"shared_prefs/{name}.xml"
    names = [re.search('name="[^"]*"', entry)[0] for entry in entries]
    kept = [line for line in (app_file(path) or "").splitlines()
            if re.search("<(boolean|string|int|float|long) ", line) and not any(name in line for name in names)]
    write_app_file(path, "<map>\n" + "\n".join(kept + list(entries)) + "\n</map>")


def turn_on_log(channels):
    change_preferences(f"{APP}_preferences", '<boolean name="enable_wine_debug" value="true" />',
                       '<boolean name="save_logs_to_file" value="true" />', f'<string name="wine_debug_channels">{channels}</string>')


def keep_settings():
    """What use_settings starts from: the container and Box64 as the app has made them."""
    shell(f"run-as {APP} cp files/rootfs/usr/local/bin/box64 files/box64.original")
    return app_file(f"{HOME}/.container")


def use_settings(original, settings):
    """Changes the container and Box64. The settings are a list with spaces between them: variables for the
    Windows layer, preset=ID for another Box64 preset, box64=FILE for another version of Box64, and
    /library.dll:NAME=VALUE for a setting of Box64 that is only for this library. The library has to be on drive C:
    nothing can run from Android's shared storage, so Wine reads programs there, and Box64 doesn't recognize them."""
    container = json.loads(original)
    libraries = {}
    shell(f"run-as {APP} sh -c 'cp files/box64.original files/rootfs/usr/local/bin/box64; rm -rf {HOME}/.cache/box64 {HOME}/.box64rc'")
    for setting in settings.split():
        name, value = setting.split("=", 1)
        if name == "preset":
            container["box64Preset"] = value
        elif name == "box64":
            adb("push", value, "/data/local/tmp/box64")
            shell(f"chmod 755 /data/local/tmp/box64; run-as {APP} cp /data/local/tmp/box64 files/rootfs/usr/local/bin/box64")
        elif name.startswith("/"):
            library, variable = name.split(":")
            libraries.setdefault(library, [f"[{library}]"]).append(f"{variable}={value}")
        else:
            kept = [item for item in container["envVars"].split(" ") if not item.startswith(name + "=")]
            container["envVars"] = " ".join(kept + [setting])
    if libraries:
        write_app_file(f"{HOME}/.box64rc", "\n\n".join("\n".join(lines) for lines in libraries.values()) + "\n")
    write_app_file(f"{HOME}/.container", json.dumps(container))


def apply_settings():
    """Changes the container like a player would in Winlator's settings."""
    path = f"{HOME}/.container"
    container = json.loads(app_file(path))
    for setting in options.set:
        name, value = setting.split("=", 1)
        if name == "preset":
            container["box64Preset"] = value
        elif name == "screen":
            shell("settings put global overlay_display_devices 1240x1080/420")
        elif name == "log":
            turn_on_log(value)
        else:
            kept = [item for item in container["envVars"].split(" ") if not item.startswith(name + "=")]
            container["envVars"] = " ".join(kept + [setting])
    write_app_file(path, json.dumps(container))
    print(f"      preset {container.get('box64Preset')}, {container['envVars']}", flush=True)


def look_closer(title):
    """Describes the windows and programs of a start. Needs the container that start_android.sh starts."""
    print(f"      {title}: " + ", ".join(f"{name} {value}" for name, value in device.seen_by_windows()[-6:]))
    # Winlator's helper in the Windows session starts programs on request
    program = "G:\\look.exe"
    packet = f"\\x02\\x{len(program):02x}\\x00\\x00\\x00" + program.replace("\\", "\\\\") + "\\x00\\x00\\x00\\x00"
    shell(f"rm -f {GAME}/look.txt; printf '{packet}' | nc -u -q 1 -w 2 127.0.0.1 7946", check=False)
    wait_for(lambda: "Done" in shell(f"cat {GAME}/look.txt", check=False), 25)
    print(shell(f"cat {GAME}/look.txt", check=False), flush=True)

    # What each program waits for, and where the game's programs have their libraries, to make sense of a crash in the log
    command = """for p in $(ps -A -o PID,ARGS | grep -E "wine|[.]exe|game.dat" | grep -v grep | awk '{print $1}'); do
        line=$(tr '\\0' ' ' < /proc/$p/cmdline); echo "$p $line" | cut -c1-90
        for t in /proc/$p/task/*; do echo "  $(cat $t/comm) $(awk '{print $3}' $t/stat) $(cat $t/wchan) $(cut -c1-50 $t/syscall)"; done
        case "$line" in *rotwk*-mod*) grep -E "x86_64-unix/(ntdll|win32u|winex11).so" /proc/$p/maps | cut -c1-40,74-200;; esac
    done | grep -v -E "wine_(rpc|sech|nsi|thread)|winedevice|services.exe" """
    answer = subprocess.run(["sudo", "docker", "exec", "android", "sh", "-c", command], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    print(answer.stdout.decode(errors="replace"), flush=True)
    if any(setting.startswith("log=") for setting in options.set):
        print("\n".join(starter_log()), flush=True)


def starter_log():
    """What Wine logged about the first program, from the moment it loads the driver for the screen."""
    text = shell(f"cat '{LOG}'", check=False)
    thread = re.search(r'^(\w+):err:environ:init_peb starting L"G:', text, re.M)
    lines = [line[len(thread[1]) + 1:] for line in text.splitlines() if line.startswith(thread[1] + ":")] if thread else []
    lines = [line for line in lines if not re.search(NOISE, line)]
    first = next((i for i, line in enumerate(lines) if "load_desktop_driver" in line), 0)
    return [line[:200] for line in lines[first:first + 60]]


def try_starts():
    device.gamepad = device.Gamepad()
    adb("uninstall", APP, check=False)
    shell(f"rm -rf {GAME}; mkdir -p {GAME}/aotr {GAME}/bfme2 {GAME}/rotwk")
    shell(f"echo mod > {GAME}/aotr/mod.big; echo art > {GAME}/bfme2/art.big")
    for name in ("rotwk/game.dat", "rotwk/lotrbfme2ep1.exe", "look.exe"):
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
    time.sleep(10)
    shell(f"am force-stop {APP}")
    apply_settings()

    results, started = [], time.time()
    for number in range(options.times):
        results.append(one_start())
        if results[-1] not in ("ok", "slow"):
            shot(f"start_{number + 1}")
            if Counter(results)[results[-1]] <= 2:
                look_closer(f"start {number + 1} {results[-1]}")
    count, title = Counter(results), " ".join(options.set) or "our settings"
    print(f"      (took {(time.time() - started) / options.times:.0f} seconds per start)")
    check(f"{count['ok'] + count['slow']} of {options.times} starts worked with {title}", set(count) <= {"ok", "slow"}, dict(count))
    print(f"COUNT {title}: {json.dumps(count)}")


if __name__ == "__main__":
    device.run(try_starts)
