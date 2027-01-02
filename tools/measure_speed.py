#!/usr/bin/env python3
"""Compares how fast Windows programs run with different settings, on a connected Android device. See "What
makes the game faster" in docs/DEVELOPMENT.md.

  python3 tools/measure_speed.py app.apk --starter speed.exe --textures textures.exe --effects effects.exe \
      --try "" --try "BOX64_DYNACACHE=1" --try "box64=folder/box64 preset=CONSERVATIVE"

Each --try is a list of settings, as for try_starts.py: variables for the Windows layer, preset=ID for another
Box64 preset, and box64=FILE for another version of Box64. The first one is what the others are compared with.
Like try_launcher.py, this erases the app's data and its game folder.
"""
import json
import statistics
import time

import try_launcher as device
from try_launcher import APP, GAME, HOME, adb, app_file, check, current_screen, find, open_launcher, options, shell, shot, tap, wait_for
from try_starts import write_app_file

ROOTFS = f"/data/data/{APP}/files/rootfs"
RESULT = f"{GAME}/measured.txt"
# Only its first round is slow, and that is the one that counts
FIRST_ROUND = ("new_code",)

device.parser.add_argument("--textures", required=True, help="the program from textures.c")
device.parser.add_argument("--effects", required=True, help="the program from effects.c")
device.parser.add_argument("--try", action="append", default=[], metavar="SETTINGS", dest="tries")
device.parser.add_argument("--starts", type=int, default=2, help="how often to start with each")


def apply(original, settings):
    """Changes the container and Box64, starting from the way the app made them."""
    container = json.loads(original)
    shell(f"run-as {APP} sh -c 'cp files/box64.original files/rootfs/usr/local/bin/box64; rm -rf files/rootfs/home/xuser/.cache/box64'")
    for setting in settings.split():
        name, value = setting.split("=", 1)
        if name == "preset":
            container["box64Preset"] = value
        elif name == "box64":
            adb("push", value, "/data/local/tmp/box64")
            shell(f"chmod 755 /data/local/tmp/box64; run-as {APP} cp /data/local/tmp/box64 files/rootfs/usr/local/bin/box64")
        else:
            kept = [item for item in container["envVars"].split(" ") if not item.startswith(name + "=")]
            container["envVars"] = " ".join(kept + [setting])
    write_app_file(f"{HOME}/.container", json.dumps(container))


def one_measurement():
    shell(f"rm -f {RESULT} {RESULT}.new")
    open_launcher()
    find("Ready to play", 40)
    tap("Play")
    started = time.time()
    clock = shell("date -u +%H:%M:%S.%N")
    if not wait_for(lambda: "No such file" not in shell(f"ls {RESULT} 2>&1", check=False), 600):
        shot("no_result")
        print(shell(f"cat {RESULT}.new", check=False))
        return {}
    times = {}
    lines = shell(f"cat {RESULT}").splitlines()
    for line in lines:
        name, _, rest = line.partition(" ")
        if name == "started":
            def seconds(text):
                hours, minutes, rest = text.split(":")
                return int(hours) * 3600 + int(minutes) * 60 + float(rest)
            times["until_start"] = [1000 * ((seconds(rest) - seconds(clock.strip())) % 86400)]
        elif name != "Done" and rest and ":" not in name:
            times[name] = [float(number) for number in rest.split("(")[0].split()]
    wait_for(lambda: "XServerDisplayActivity" not in current_screen(), 30)
    size = shell(f"run-as {APP} du -sk files/rootfs/home/xuser/.cache/box64 2>/dev/null", check=False).split()
    print(f"      took {time.time() - started:.0f} s" + (f", {int(size[0]) / 1024:.1f} MB of translated code kept" if size and size[0].isdigit() else ""), flush=True)
    return times


def value(name, rounds):
    return rounds[0] if name in FIRST_ROUND else statistics.median(rounds[1:] or rounds)


def measure():
    adb("uninstall", APP, check=False)
    shell(f"rm -rf {GAME}; mkdir -p {GAME}/aotr {GAME}/bfme2 {GAME}/rotwk")
    shell(f"echo mod > {GAME}/aotr/mod.big; echo art > {GAME}/bfme2/art.big")
    for name in ("rotwk/game.dat", "rotwk/lotrbfme2ep1.exe"):
        adb("push", options.starter, f"{GAME}/{name}")
    adb("push", options.textures, f"{GAME}/textures.exe")
    adb("push", options.effects, f"{GAME}/effects.exe")
    shell("settings put secure immersive_mode_confirmations confirmed")
    adb("install", options.apk)
    open_launcher()
    tap("Find my copy of the game")
    tap("Allow")
    find("Ready to play", 60)
    tap("Play")
    if not check("The game session opens", wait_for(lambda: "XServerDisplayActivity" in current_screen(), 900) is not None, current_screen()):
        return
    wait_for(lambda: "No such file" not in shell(f"ls {RESULT} 2>&1", check=False), 600)
    shell(f"am force-stop {APP}")
    shell(f"run-as {APP} cp files/rootfs/usr/local/bin/box64 files/box64.original")
    original = app_file(f"{HOME}/.container")

    results, tries = {}, options.tries or [""]
    for settings in tries:
        apply(original, settings)
        for number in range(1, options.starts + 1):
            title = (settings or "our settings") + (f", start {number}" if options.starts > 1 else "")
            print(f"      {title}", flush=True)
            results[title] = one_measurement()
            for name, rounds in results[title].items():
                print(f"        {name:26}" + " ".join(f"{number:.1f}" for number in rounds), flush=True)
    titles = list(results)
    names = [name for name in results[titles[0]]]
    print("\n" + " " * 26 + "milliseconds, and compared with the first column")
    for number, title in enumerate(titles):
        print(f"  {number + 1}: {title}")
    print(" " * 26 + "".join(f"{number + 1:>16}" for number in range(len(titles))))
    for name in names:
        first = value(name, results[titles[0]][name])
        cells = []
        for title in titles:
            rounds = results[title].get(name)
            cells.append(f"{value(name, rounds):9.1f} {100 * value(name, rounds) / first - 100:+5.0f}%" if rounds and first else "               -")
        print(f"  {name:24}" + "".join(f"{cell:>16}" for cell in cells))
    check("Every start was measured", all(results.values()), [title for title in titles if not results[title]])


if __name__ == "__main__":
    device.run(measure)
