#!/usr/bin/env python3
"""Runs the made-up battle on a connected Android device, without and with the BFME2 Accelerator, and compares how
the pictures look and how long they take. See "The BFME2 Accelerator" in docs/RESEARCH.md.

  python3 tools/measure_battle.py app.apk --battle folder --try "" --try "addon" --try "addon addon.TextureCache=0"

The folder comes from build_battle.sh, with d3d9.dll from DXVK added to it.

Each --try is a list of settings: see use_settings in try_starts.py. Besides, "addon" and "measure" turn on these
switches in the launcher, addon.NAME=VALUE changes one of the add-on's settings, and groups=, rounds=, seconds= and
hard= are for battle.c. addon.library=G:/other.dll takes the build of the add-on that --other names. The first one is
what the others are compared with. With --processor, the processor does the work of a graphics chip, for machines that
have none: it takes Ubuntu's package mesa-vulkan-drivers from this computer, which has to be an Arm one. Like
try_launcher.py, this erases the app's data and its game folder.
"""
import json
import os
import re
import statistics
import subprocess
import time
from pathlib import Path

import try_launcher as device
from try_launcher import APP, GAME, HELPER, HOME, adb, app_file, check, current_screen, find, open_launcher, options, shell, shot, tap, wait_for, write_to_game
from try_starts import change_preferences, copy_to_app, keep_settings, use_settings, write_app_file

LIBRARIES = "files/rootfs/usr/lib"
RESULT = f"{GAME}/battle.txt"
ADDON_LOG = f"{HELPER}/bfme2_accel.log"
# Lines of the result that have to be the same each time
LOOKS = ("Pictures look like", "The textures look like", "At the end")
# Those of the add-on's log that say that something went wrong
TROUBLE = r"WARNING|fault|crash|exception|revert|mismatch|differ|report this|failed|SKIPPED"

device.parser.add_argument("--other", help="another build of the add-on's library")
device.parser.add_argument("--try", action="append", default=[], metavar="SETTINGS", dest="tries")
device.parser.add_argument("--always", default="", metavar="SETTINGS", help="settings for all of them")
device.parser.add_argument("--starts", type=int, default=3, help="how often to start with each")
device.parser.add_argument("--processor", action="store_true", help="draw with the processor")


def draw_with_processor():
    """Puts Mesa's "lavapipe" into the app's system, together with what it needs and the app doesn't have."""
    driver = "/usr/lib/aarch64-linux-gnu/libvulkan_lvp.so"
    needed = re.findall(r"=> (/\S+)", subprocess.run(["ldd", driver], stdout=subprocess.PIPE, text=True, check=True).stdout)
    there = set(shell(f"run-as {APP} ls {LIBRARIES}").split())
    for file in [driver] + [file for file in needed if Path(file).name not in there]:
        copy_to_app(os.path.realpath(file), f"{LIBRARIES}/{Path(file).name}")
    about = {"file_format_version": "1.0.0", "ICD": {"library_path": f"/data/data/{APP}/{LIBRARIES}/libvulkan_lvp.so", "api_version": "1.3.0"}}
    write_app_file(f"{LIBRARIES}/lavapipe.json", json.dumps(about))
    # Winlator's screen gives Mesa only half of an answer about shared memory, and Mesa would wait for the rest
    return f"VK_DRIVER_FILES=/data/data/{APP}/{LIBRARIES}/lavapipe.json LP_NUM_THREADS=1 MESA_VK_WSI_DEBUG=noshm "


def what_it_does():
    """What each thread of the battle waits for, and where the busiest one is. Needs the container that start_android.sh starts."""
    def run(*command):
        return subprocess.run(["sudo", *command], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True).stdout

    for number in run("pgrep", "-f", "[\\\\]game.dat").split():
        threads = []
        for thread in run("ls", f"/proc/{number}/task").split():
            folder = f"/proc/{number}/task/{thread}"
            state = run("cat", f"{folder}/stat").rpartition(") ")[2].split()
            threads.append(((int(state[11]) + int(state[12])) / 100, thread, run("cat", f"{folder}/comm").strip(), state[0], run("cat", f"{folder}/wchan")))
        if not threads:
            continue
        print("\n".join(f"      {name}: worked {seconds:.1f} s, {state} {waits}" for seconds, _, name, state, waits in threads), flush=True)
        for _ in range(3):
            look = run("gdb", "-p", max(threads)[1], "-batch", "-ex", "x/i $pc", "-ex", "info registers")
            registers = {name: int(value, 16) for name, value in re.findall(r"^(\w+) +(0x[0-9a-f]+)", look, re.M)}
            instruction = re.search(r"^=> .*?:\t(.*)$", look, re.M)
            print(f"      {instruction[1] if instruction else look[-500:]}", flush=True)
            used = re.findall(r"\[(\w+)", instruction[1]) if instruction else []
            for name in ["pc"] + used:
                place = [line for line in run("cat", f"/proc/{number}/maps").splitlines()
                         if int(line.split("-")[0], 16) <= registers.get(name, 0) < int(line.split("-")[1].split()[0], 16)]
                print(f"        {name} {registers.get(name, 0):#x}: {place}", flush=True)
            time.sleep(0.5)


def prepare(original, settings, always):
    """Returns what to call this try, how many seconds a start may take, and whether to turn on measuring for it."""
    words = (always + settings).split()
    battle = {"groups": "1000", "rounds": "24000", "seconds": "12", "hard": "0"}
    own = [word for word in words if word in ("addon", "measure") or word.startswith("addon.") or word.split("=")[0] in battle]
    use_settings(original, " ".join(word for word in words if word not in own))
    battle.update(word.split("=") for word in own if word.split("=")[0] in battle)
    with_addon = "addon" in own
    change_preferences("launcher", f'<boolean name="accelerated" value="{str(with_addon).lower()}" />')
    write_to_game("battle.cfg", "\n".join([" ".join(battle.values()) + (" addon" if with_addon else "")]
                                          + [word[len("addon."):] for word in own if word.startswith("addon.")]) + "\n")
    return settings or "our settings", 90 + 2 * float(battle["seconds"]) + 3 * float(battle["hard"]), "measure" in own


def start(patience, measure):
    shell(f"rm -f {RESULT} {GAME}/battle.new; run-as {APP} rm -rf cache/textures")
    if measure:
        # Before each start, because it turns itself off
        change_preferences("launcher", '<boolean name="measuring" value="true" />')
    open_launcher()
    find("Ready to play", 40)
    tap("Play")
    done = wait_for(lambda: "No such file" not in shell(f"ls {RESULT} 2>&1", check=False), patience)
    text = shell(f"cat {RESULT if done else GAME + '/battle.new'}", check=False).replace("\r", "")
    if not done:
        shot("not_finished")
        what_it_does()
    wait_for(lambda: "XServerDisplayActivity" not in current_screen(), 30 if done else 1)
    shell(f"am force-stop {APP}")
    return text


def numbers(text):
    """The numbers with a decimal point of each line, with the name in front. Of several with the same name, the last one counts."""
    found = {}
    for line in text.splitlines():
        name, _, rest = line.partition(": ")
        if name not in LOOKS + ("Direct3D", "Graphics chip"):
            for i, number in enumerate(re.findall(r"\d+\.\d+", rest)):
                found[name + ("" if i == 0 else f" ({i + 1})")] = float(number)
    return found


def measure():
    adb("uninstall", APP, check=False)
    shell(f"rm -rf {GAME}; mkdir -p {GAME}/aotr {GAME}/bfme2 {GAME}/rotwk")
    shell(f"echo mod > {GAME}/aotr/mod.big; echo art > {GAME}/bfme2/art.big")
    for name in ("game.dat", "lotrbfme2ep1.exe", "mss32.dll"):
        adb("push", str(Path(options.battle) / name), f"{GAME}/rotwk/{name}")
    if options.other:
        adb("push", options.other, f"{GAME}/other.dll")
    write_to_game("battle.cfg", "1 0 1 0\n")
    shell("settings put secure immersive_mode_confirmations confirmed")
    adb("install", options.apk)
    open_launcher()
    tap("Find my copy of the game")
    tap("Allow")
    find("Ready to play", 60)
    tap("Play")
    if not check("The game session opens", wait_for(lambda: "XServerDisplayActivity" in current_screen(), 900) is not None, current_screen()):
        return
    wait_for(lambda: "No such file" not in shell(f"ls {RESULT} 2>&1", check=False), 300)
    print(shell(f"cat {RESULT} {GAME}/battle.new", check=False), flush=True)
    shell(f"am force-stop {APP}")
    # Where it is on a real device, too: Box64 doesn't recognize libraries in the game's folder
    copy_to_app(Path(options.battle) / "d3d9.dll", f"{HOME}/.wine/drive_c/windows/syswow64/d3d9.dll")
    always = (draw_with_processor() if options.processor else "") + options.always + " "
    original = keep_settings()

    results, looks, unfinished, mistakes = {}, {}, [], []
    for settings in options.tries or [""]:
        title, patience, measure_it = prepare(original, settings, always)
        results[title] = []
        for number in range(1, options.starts + 1):
            text = start(patience, measure_it)
            log = (app_file(ADDON_LOG) or "") if "addon" in settings.split() else ""
            print(f"\n== {title}, start {number}", flush=True)
            if number == 1:
                print(text + "\n".join(line[:260] for line in log.splitlines()), flush=True)
                if measure_it:
                    print("\n".join(line[:260] for line in (app_file(f"{HELPER}/measured.txt") or "Nothing is measured").splitlines()), flush=True)
            else:
                print("\n".join(line[:400] for line in log.splitlines() if re.search(TROUBLE, line)), flush=True)
            if "End: reached" in text:
                results[title].append(numbers(text))
            else:
                unfinished.append(f"{title}, start {number}")
                print(f"{text}\n" + "\n".join(line[:400] for line in log.splitlines()[-25:]), flush=True)
            for line in text.splitlines():
                if line.endswith("mistakes"):
                    print(line)
                    if not line.endswith(", 0 mistakes"):
                        mistakes.append(f"{title}, start {number}: {line}")
                if line.startswith(LOOKS):
                    looks.setdefault(line, []).append(f"{title}, start {number}")

    titles = list(results)
    print("\n" + " " * 34 + "in the middle of the starts, and compared with the first column")
    for number, title in enumerate(titles):
        print(f"  {number + 1}: {title}")
    print(" " * 34 + "".join(f"{number + 1:>16}" for number in range(len(titles))))
    for name in next((list(starts[0]) for starts in results.values() if starts), []):
        cells = []
        for title in titles:
            values = [found[name] for found in results[title] if name in found]
            value = statistics.median(values) if values else None
            first = value if not cells else first
            cells.append("-" if value is None else f"{value:.1f}" + (f" {100 * value / first - 100:+.0f}%" if first else ""))
        print(f"  {name:32}" + "".join(f"{cell:>16}" for cell in cells))
    check("Every battle reached its end", not unfinished, unfinished)
    check("No thread made a mistake with what it got from another one", not mistakes, mistakes)
    for name in LOOKS:
        versions = {line: starts for line, starts in looks.items() if line.startswith(name)}
        check(f"{name} the same in every start", len(versions) == 1, versions)


if __name__ == "__main__":
    device.run(measure)
