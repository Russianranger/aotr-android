#!/usr/bin/env python3
"""Runs the made-up battle on a connected Android device, without and with an add-on for the game, and compares
how the pictures look and how long they take. See "The BFME2 Accelerator" in docs/RESEARCH.md.

  python3 tools/measure_battle.py app.apk --battle folder --addon folder \\
      --try "" --try "addon" --try "addon /bfme2_accel.dll:BOX64_DYNAREC_STRONGMEM=1"

Each --try is a list of settings: see use_settings in try_starts.py. Besides, "addon" loads the add-on,
addon.NAME=VALUE changes a line in its file with settings, and groups=, rounds= and seconds= are for battle.c.
The first one is what the others are compared with. With --processor, the processor does the work of a graphics
chip, for machines that have none: it takes Ubuntu's package mesa-vulkan-drivers from this computer, which has to
be an Arm one. Like try_launcher.py, this erases the app's data and its game folder.
"""
import json
import os
import re
import statistics
import subprocess
import tempfile
import time
from pathlib import Path

import try_launcher as device
from try_launcher import APP, GAME, adb, check, current_screen, find, open_launcher, options, shell, shot, tap, wait_for
from try_starts import keep_settings, use_settings, write_app_file

LIBRARIES = "files/rootfs/usr/lib"
RESULT = f"{GAME}/battle.txt"
ADDON_LOG = f"{GAME}/addon/bfme2_accel.log"
# Lines of the result that have to be the same each time
LOOKS = ("Pictures look like", "The textures look like", "At the end")
# Those of the add-on's log that say that something went wrong
TROUBLE = r"WARNING|fault|crash|exception|revert|mismatch|differ|report this|failed|SKIPPED"

device.parser.add_argument("--battle", required=True, help="a folder made by build_battle.sh, with d3d9.dll from DXVK")
device.parser.add_argument("--addon", help="a folder with bfme2_accel.dll and bfme2_accel.ini")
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
        name = Path(file).name
        adb("push", os.path.realpath(file), f"/data/local/tmp/{name}")
        shell(f"chmod 644 /data/local/tmp/{name}; run-as {APP} cp /data/local/tmp/{name} {LIBRARIES}/{name}; rm /data/local/tmp/{name}")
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


def write_to_game(path, text):
    file = Path(tempfile.mkdtemp()) / "file"
    file.write_text(text, newline="\r\n")
    adb("push", str(file), f"{GAME}/{path}")


def prepare(original, settings, always):
    """Returns what to call this try, and how many seconds a start may take."""
    words = (always + settings).split()
    battle = {"groups": "1000", "rounds": "24000", "seconds": "12"}
    own = [word for word in words if word == "addon" or word.startswith("addon.") or word.split("=")[0] in battle]
    use_settings(original, " ".join(word for word in words if word not in own))
    battle.update(word.split("=") for word in own if word.split("=")[0] in battle)
    with_addon = "addon" in own
    write_to_game("battle.cfg", " ".join(battle.values()) + (" addon\nG:\\addon\\bfme2_accel.dll\n" if with_addon else "\n"))
    if with_addon:
        text = (Path(options.addon) / "bfme2_accel.ini").read_text()
        # It opens every file of the game once, to have them ready: the made-up game has none
        for change in ["addon.FileWarm=0"] + [word for word in own if word.startswith("addon.")]:
            name, value = change[len("addon."):].split("=", 1)
            text, count = re.subn(rf"(?m)^{name} *=.*$", f"{name} = {value}", text)
            if count != 1:
                raise RuntimeError(f"The add-on has no setting {name}")
        write_to_game("addon/bfme2_accel.ini", text)
    return settings or "our settings", 90 + 2 * float(battle["seconds"])


def start(patience):
    shell(f"rm -rf {RESULT} {GAME}/battle.new {ADDON_LOG} {GAME}/addon/texcache")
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
    shell(f"rm -rf {GAME}; mkdir -p {GAME}/aotr {GAME}/bfme2 {GAME}/rotwk {GAME}/addon")
    shell(f"echo mod > {GAME}/aotr/mod.big; echo art > {GAME}/bfme2/art.big")
    for file in Path(options.battle).iterdir():
        adb("push", str(file), f"{GAME}/rotwk/{file.name}")
    if options.addon:
        adb("push", str(Path(options.addon) / "bfme2_accel.dll"), f"{GAME}/addon/bfme2_accel.dll")
    write_to_game("battle.cfg", "1 0 1\n")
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
    always = (draw_with_processor() if options.processor else "") + options.always + " "
    original = keep_settings()

    results, looks, unfinished = {}, {}, []
    for settings in options.tries or [""]:
        title, patience = prepare(original, settings, always)
        results[title] = []
        for number in range(1, options.starts + 1):
            text = start(patience)
            log = shell(f"cat {ADDON_LOG} 2>/dev/null", check=False).replace("\r", "") if "addon" in settings.split() else ""
            print(f"\n== {title}, start {number}", flush=True)
            if number == 1:
                print(text + "\n".join(line[:260] for line in log.splitlines()), flush=True)
                if "BOX64_TRACE_FILE=" in settings:
                    # With BOX64_DYNAREC_LOG=1, it names the libraries for which Box64 can have settings of their own
                    print(shell(f"run-as {APP} sh -c 'for f in $(grep -l game.dat files/box64-*.txt); do echo $f; grep -h -E \"Mapping of|Mapping \" $f | cut -c1-260 | tail -80; done; rm files/box64-*.txt'",
                                check=False), flush=True)
            else:
                print("\n".join(line[:400] for line in log.splitlines() if re.search(TROUBLE, line)), flush=True)
            if "End: reached" in text:
                results[title].append(numbers(text))
            else:
                unfinished.append(f"{title}, start {number}")
                print(f"{text}\n" + "\n".join(line[:400] for line in log.splitlines()[-25:]), flush=True)
            for line in text.splitlines():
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
    for name in LOOKS:
        versions = {line: starts for line, starts in looks.items() if line.startswith(name)}
        check(f"{name} the same in every start", len(versions) == 1, versions)


if __name__ == "__main__":
    device.run(measure)
