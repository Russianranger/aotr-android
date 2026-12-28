#!/usr/bin/env python3
"""Starts the stand-in for the game again and again, on a connected Android device, and counts how often
that works. For finding settings that make starts hang: see "Starts that hang" in docs/DEVELOPMENT.md.

  python3 tools/try_starts.py app.apk --starter starter.exe --times 40
  python3 tools/try_starts.py app.apk --starter starter.exe --set preset=NONE --set WINEESYNC=1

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
NOISE = "KEYBOARD_MapDeadKeysym|DetectLayout|:module:(map_image|load_dll|get_load_order|build_module|LdrGet|FindRes|LoadRes)"

device.parser.add_argument("--times", type=int, default=40, help="how many starts")
device.parser.add_argument("--set", action="append", default=[], metavar="NAME=VALUE",
                           help="a variable for the Windows layer, or preset=ID for another Box64 preset, "
                                "screen=1 for a second screen, direct=1 to leave out game.dat, "
                                "log=driver,x11drv to print these parts of Wine's log when a start fails")


def set_preferences(**values):
    """Changes Winlator's own settings."""
    path = f"shared_prefs/{APP}_preferences.xml"
    lines = [line for line in (app_file(path) or "<map>\n</map>").splitlines() if not any(f'name="{name}"' in line for name in values)]
    added = [f'<boolean name="{name}" value="{str(value).lower()}" />' if isinstance(value, bool) else f'<string name="{name}">{value}</string>'
             for name, value in values.items()]
    write_app_file(path, "\n".join(lines).replace("<map />", "<map>\n</map>").replace("</map>", "\n".join(added) + "\n</map>"))


def write_app_file(path, text):
    file = Path(tempfile.mkdtemp()) / "file"
    file.write_text(text)
    adb("push", str(file), "/data/local/tmp/file")
    shell(f"chmod 644 /data/local/tmp/file; run-as {APP} cp /data/local/tmp/file {path}")


def apply_settings():
    """Changes the container like a player would in Winlator's settings."""
    path = f"{HOME}/.container"
    container = json.loads(app_file(path))
    for setting in options.set:
        name, value = setting.split("=", 1)
        if name == "preset":
            container["box64Preset"] = value
            continue
        if name == "screen":
            shell("settings put global overlay_display_devices 1240x1080/420")
            continue
        if name == "direct":
            shell(f"echo yes > {GAME}/direct.txt")
            continue
        if name == "log":
            set_preferences(enable_wine_debug=True, save_logs_to_file=True, wine_debug_channels=value)
            continue
        kept = [item for item in container["envVars"].split(" ") if not item.startswith(name + "=")]
        container["envVars"] = " ".join(kept + [setting])
    write_app_file(path, json.dumps(container))
    print(f"      preset {container.get('box64Preset')}, {container['envVars']}", flush=True)


def own_log():
    """What Wine logged about the first program itself, from the moment it loads the screen driver."""
    text = shell(f"cat '{LOG}'", check=False)
    thread = re.search(r'^(\w+):err:environ:init_peb starting L"G:', text, re.M)
    lines = [line[len(thread[1]) + 1:] for line in text.splitlines() if line.startswith(thread[1] + ":")] if thread else []
    lines = [line for line in lines if not re.search(NOISE, line)]
    first = next((i for i, line in enumerate(lines) if "load_desktop_driver" in line), 0)
    return [line[:200] for line in lines[first:first + 60]]


def look_closer(title):
    """What the Windows programs of a start are doing. Only works in the container that start_android.sh uses."""
    print(f"      {title}: " + ", ".join(f"{name} {value}" for name, value in device.seen_by_windows()[-6:]))
    # Winlator's helper in the Windows session starts programs on request
    program = "G:\\look.exe"
    shell(f"rm -f {GAME}/look.txt; printf '\\x02\\x{len(program):02x}\\x00\\x00\\x00{program.replace(chr(92), chr(92) * 2)}\\x00\\x00\\x00\\x00' | nc -u -q 1 -w 2 127.0.0.1 7946", check=False)
    wait_for(lambda: "Done" in shell(f"cat {GAME}/look.txt", check=False), 25)
    print(shell(f"cat {GAME}/look.txt", check=False), flush=True)
    print("\n".join(own_log()), flush=True)
    command = """for p in $(ps -A -o PID,ARGS | grep -E "wine|[.]exe|game.dat" | grep -v grep | awk '{print $1}'); do
        echo "$p $(tr '\\0' ' ' < /proc/$p/cmdline | tail -c 60)"
        for t in /proc/$p/task/*; do echo "  $(cat $t/comm) $(awk '{print $3}' $t/stat) $(cat $t/wchan) $(cut -c1-50 $t/syscall)"; done
        case "$(tr '\\0' ' ' < /proc/$p/cmdline)" in *rotwk*-mod*) grep -E "win32u.so|winex11.so|x86_64-unix/ntdll.so|libX11|libxcb.so" /proc/$p/maps | cut -c1-40,74-200;; esac
    done | grep -v -E "wine_(rpc|sech|nsi|thread)|winedevice|services.exe" """
    answer = subprocess.run(["sudo", "docker", "exec", "android", "sh", "-c", command], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    print(answer.stdout.decode(errors="replace"), flush=True)


def try_starts():
    device.gamepad = device.Gamepad()
    adb("uninstall", APP, check=False)
    shell(f"rm -rf {GAME}; mkdir -p {GAME}/aotr {GAME}/bfme2 {GAME}/rotwk")
    shell(f"echo mod > {GAME}/aotr/mod.big; echo art > {GAME}/bfme2/art.big")
    for name in ("rotwk/game.dat", "rotwk/lotrbfme2ep1.exe"):
        adb("push", options.starter, f"{GAME}/{name}")
    adb("push", options.starter, f"{GAME}/look.exe")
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

    one_start()
    look_closer("for comparison, the first start")
    results, started = [], time.time()
    for number in range(options.times):
        results.append(one_start())
        if results[-1] not in ("ok", "slow"):
            shot(f"start_{number + 1}")
            if Counter(results)[results[-1]] <= 2:
                look_closer(f"start {number + 1} {results[-1]}")
    count = Counter(results)
    print(f"      (took {(time.time() - started) / options.times:.0f} seconds per start)")
    check(f"{count['ok'] + count['slow']} of {options.times} starts worked with {' '.join(options.set) or 'our settings'}",
          set(count) <= {"ok", "slow"}, dict(count))
    print(f"COUNT {' '.join(options.set) or 'ours'}: {json.dumps(count)}")


if __name__ == "__main__":
    device.run(try_starts)
