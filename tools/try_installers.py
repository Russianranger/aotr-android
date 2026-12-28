#!/usr/bin/env python3
"""Checks that the app's own unpacker does the same as Windows installers made with many versions of Inno Setup.

  python tools/try_installers.py --classes <folders and jars> 6.0.5 6.7.4 7.1.1

Runs on Windows. For each version it fetches Inno Setup, builds an installer, runs that, unpacks it
again with the app's code, and compares the files, their times and the registry values. It installs
programs without asking, so it is meant for automated builds: see .github/workflows/installers.yml.
"""
import argparse
import filecmp
import os
import random
import re
import shutil
import subprocess
import sys
import urllib.request
import winreg
from pathlib import Path

HERE = Path(__file__).parent
FROM_GITHUB = "https://github.com/jrsoftware/issrc/releases/download/is-{tag}/innosetup-{version}{kind}.exe"
FROM_WEBSITE = "https://files.jrsoftware.org/is/{major}/innosetup-{version}{kind}.exe"
# The usual settings for a big installer first
WAYS = [("lzma2/max", "yes", "yes", 1), ("lzma/normal", "no", "no", 1)]
MORE_WAYS = [("lzma2/fast", "yes", "yes", 4), ("lzma/fast", "yes", "yes", 1), ("lzma2/fast", "no", "yes", 1),
             ("zip/6", "no", "yes", 1), ("bzip/6", "yes", "no", 1), ("none", "no", "yes", 1)]
failures = 0


def check(name, ok, detail=""):
    global failures
    failures += not ok
    print(("PASS  " if ok else "FAIL  ") + name + ("" if ok else f": {detail}"), flush=True)
    return ok


def make_files(root):
    """About 1,400 files of all sizes: text, noise, programs, an empty one, and names with other letters."""
    random.seed(1)
    words = ["".join(random.choices("abcdefghijklmnopqrstuvwxyz", k=random.randint(3, 9))).encode() for _ in range(2000)]

    def write(path, data):
        file = root / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_bytes(data)

    def text(size):
        return b" ".join(random.choices(words, k=size // 5))[:size]

    for i in range(1000):
        write(f"ini/unit_{i:05d}.ini", text(random.randint(20, 6000)))
    for i in range(300):
        write(f"aotr/data/audio/sounds/s_{i:05d}.wav", random.randbytes(random.randint(100, 30000)))
    write("aotr/exact.bin", random.randbytes(1 << 20))
    write("bfme2/art.big", text(9_000_000) + random.randbytes(4_000_000))
    write("bfme2/same.big", text(300))
    write("rotwk/same.big", (root / "bfme2/same.big").read_bytes())
    write("empty.txt", b"")
    write("one.txt", b"one")
    write("Schl\u00f6sser \u0416.txt", b"other letters")
    programs = sorted((Path(os.environ["WINDIR"]) / "SysWOW64").glob("d3d*.dll"))[:20] + [Path(sys.executable)]
    for program in programs:
        write(f"programs/{program.name}", program.read_bytes())


def build_large(version, files, output):
    """An installer with as many files and folders as the mod's, and as many in one folder. They are smaller. For measuring."""
    source = (file for folder in ("dotnet", "Git", "Android", "PowerShell", "Microsoft SQL Server", "Java", "nodejs")
              for file in sorted((Path(os.environ["ProgramFiles"]) / folder).rglob("*")) if file.is_file() and file.stat().st_size > 20000)
    random.seed(2)
    data = bytearray()

    def take(size):
        while len(data) < size:
            data.extend(next(source).read_bytes())
        part = bytes(data[:size])
        del data[:size]
        return part

    for name, count, sizes in (("aotr/data/audio/sounds/sound_{0:05d}.wav", 25841, (2000, 20000)), ("aotr/data/part_{1:02d}/folder_{2:04d}/unit_{0:05d}.ini", 25692, (500, 4000)),
                               ("bfme2/art_{:d}.big", 2, (150_000_000, 200_000_000))):
        for i in range(count):
            file = files / name.format(i, i % 3580 // 100, i % 3580)
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_bytes(take(random.randint(*sizes)))
    for name in ("AotR_Launcher.exe", "rotwk/game.dat", "rotwk/lotrbfme2ep1.exe"):
        (files / name).parent.mkdir(exist_ok=True)
        (files / name).write_bytes(b"MZ made up")
    subprocess.run([fetch(version), "/Q", f"/O{output.absolute()}", f"/DFiles={files}", HERE / "installers/large.iss"], check=True)
    print(f"      Built {sum(f.stat().st_size for f in output.iterdir())} bytes from {sum(f.stat().st_size for f in files.rglob('*') if f.is_file())}")


def fetch(version):
    """Installs a version of Inno Setup into a folder of its own, and returns its compiler."""
    folder = Path("inno").absolute() / version
    compiler = folder / "ISCC.exe"
    if compiler.exists():
        return compiler
    folder.parent.mkdir(exist_ok=True)
    setup = folder.parent / f"innosetup-{version}.exe"
    problems = []
    for kind in ("", "-x64", "-x86"):
        for address in (FROM_GITHUB, FROM_WEBSITE):
            url = address.format(tag=version.replace(".", "_"), version=version, major=version[0], kind=kind)
            try:
                urllib.request.urlretrieve(url, setup)
                break
            except OSError as error:
                problems.append(f"{url}: {error}")
        else:
            continue
        break
    else:
        raise RuntimeError("; ".join(problems))
    subprocess.run([setup, "/VERYSILENT", "/SUPPRESSMSGBOXES", "/PORTABLE=1", "/ALLUSERS", f"/DIR={folder}"], check=True, timeout=300)
    return compiler


def list_files(root):
    return {str(file.relative_to(root)).lower(): file for file in root.rglob("*")}


def compare(expected, unpacked):
    """What the installer itself made against what our code made. Returns the differences."""
    # The installer also writes these: its uninstaller, and a file from its [INI] section
    ours, theirs = list_files(unpacked), {name: file for name, file in list_files(expected).items() if not re.match(r"unins000|made\.ini", name)}
    problems = [f"missing {name}" for name in sorted(theirs.keys() - ours.keys())] + [f"extra {name}" for name in sorted(ours.keys() - theirs.keys())]
    for name in sorted(theirs.keys() & ours.keys()):
        ours_too, file = ours[name], theirs[name]
        if file.is_dir() != ours_too.is_dir():
            problems.append(f"only one is a folder: {name}")
        elif file.is_file() and not filecmp.cmp(file, ours_too, shallow=False):
            problems.append(f"different {name}")
        elif file.is_file() and abs(file.stat().st_mtime - ours_too.stat().st_mtime) > 2:
            problems.append(f"another time {name}: {ours_too.stat().st_mtime - file.stat().st_mtime:.0f} seconds later")
    return problems


def read_registry(key):
    """All values under a key, with the names our unpacker prints."""
    values = {}
    try:
        opened = winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, key, 0, winreg.KEY_READ | winreg.KEY_WOW64_32KEY)
    except OSError:
        return values
    with opened:
        keys, count, _ = winreg.QueryInfoKey(opened)
        for i in range(count):
            name, data, kind = winreg.EnumValue(opened, i)
            text = data.hex() if kind == winreg.REG_BINARY else f"{data:08x}" if kind == winreg.REG_DWORD else data
            values[f"{key} | {name or 'null'}".lower()] = text
        for i in range(keys):
            values.update(read_registry(key + "\\" + winreg.EnumKey(opened, i)))
    return values


def try_version(version, ways, files, java):
    compiler = fetch(version)
    for method, solid, spanning, threads in ways:
        title = f"{version} {method}{' solid' if solid == 'yes' else ''}{' in parts' if spanning == 'yes' else ''}{f' {threads} blocks' if threads > 1 else ''}"
        output, installed, unpacked = Path("output").absolute(), Path("installed").absolute(), Path("unpacked").absolute()
        for folder in (output, installed, unpacked):
            shutil.rmtree(folder, ignore_errors=True)
        subprocess.run(["reg", "delete", r"HKLM\SOFTWARE\WOW6432Node\AotR", "/f"], capture_output=True)
        built = subprocess.run([compiler, "/Q", f"/O{output}", f"/DFiles={files}", f"/DMethod={method}", f"/DSolid={solid}", f"/DSpanning={spanning}",
                                f"/DThreads={threads}", HERE / "installers/many_options.iss"], capture_output=True, text=True, errors="replace")
        if built.returncode:
            check(f"{title}: builds", False, (built.stdout + built.stderr)[-1500:])
            continue
        installer = next(output.glob("*.exe"))
        subprocess.run([installer, "/VERYSILENT", "/SUPPRESSMSGBOXES", "/NORESTART", f"/DIR={installed}", f"/LOG={output / 'install.log'}"], check=True, timeout=600)

        ran = subprocess.run([*java, "UnpackInstaller", installer, unpacked], capture_output=True, text=True, errors="replace")
        problems = compare(installed, unpacked) if ran.returncode == 0 else [(ran.stdout + ran.stderr)[-1500:]]
        expected = {name: str(installed) + data[2:] if (data := value)[:3].lower() == "g:\\" else value
                    for name, value in re.findall(r"registry: Software\\Wow6432Node\\(AotR.*? \| .*?) = \w+ (.*)", ran.stdout)}
        expected = {("software\\" + name).lower(): value.rstrip("\\") for name, value in expected.items()}
        real = {name: value for name, value in read_registry(r"SOFTWARE\AotR").items() if not name.endswith("| appdatapath")}
        if expected != real:
            problems.append(f"registry {expected} instead of {real}")
        summary = ran.stdout.splitlines()[0] if ran.stdout else ""
        check(f"{title}: {summary}", not problems, f"{len(problems)} problems: " + "; ".join(problems[:12]))
        uninstaller = installed / "unins000.exe"
        subprocess.run([uninstaller, "/VERYSILENT", "/SUPPRESSMSGBOXES", "/NORESTART"], timeout=600)
        if version == options.versions[-1] and (method, solid) == ("lzma2/max", "yes"):
            print("      " + "\n      ".join(ran.stdout.splitlines()[1:]))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("versions", nargs="+")
    parser.add_argument("--classes", required=True, help="where the compiled classes and libraries are, as for java -cp")
    parser.add_argument("--large", metavar="FOLDER", help="also build a large installer there, for measuring")
    options = parser.parse_args()
    made = Path("made").absolute()
    if not made.exists():
        make_files(made)
    for number in options.versions:
        try:
            try_version(number, WAYS + (MORE_WAYS if number == options.versions[-1] else []), made, ["java", "-cp", options.classes])
        except Exception as error:  # Go on with the other versions
            check(f"{number}: runs to the end", False, repr(error))
    if options.large:
        build_large("6.6.1", Path("large").absolute(), Path(options.large))
    print(f"\n{failures} problems")
    sys.exit(1 if failures else 0)
