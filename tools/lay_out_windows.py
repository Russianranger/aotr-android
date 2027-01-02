#!/usr/bin/env python3
"""Puts the app's Windows layer on an Arm Linux machine without Android, at the place that it has on a device.
Programs start much faster there, and Linux's own tools can look at them: see "What makes the game faster" in
docs/DEVELOPMENT.md.

  sudo python3 tools/lay_out_windows.py app.apk game-folder    # the folder becomes drive G
  tools/run_windows.sh 'G:\\speed.exe'

It replaces what an earlier call has put there.
"""
import json
import shutil
import sys
import tarfile
import zipfile
from pathlib import Path

import zstandard

ROOTFS = Path("/data/data/com.aotr.app/files/rootfs")


def main():
    app, game = zipfile.ZipFile(sys.argv[1]), Path(sys.argv[2]).resolve()

    def unpack(name, folder):
        folder.mkdir(parents=True, exist_ok=True)
        with app.open(f"assets/{name}") as packed:
            with tarfile.open(fileobj=zstandard.ZstdDecompressor().stream_reader(packed), mode="r|") as tar:
                tar.extractall(folder, filter="tar")

    shutil.rmtree(ROOTFS, ignore_errors=True)
    unpack("rootfs.tzst", ROOTFS)
    user = ROOTFS / "home/xuser-1"
    unpack("container_pattern.tzst", user)
    windows = user / ".wine/drive_c/windows"
    shared = json.loads(app.read("assets/common_dlls.json"))
    for source, target in (("x86_64-windows", "system32"), ("i386-windows", "syswow64")):
        for name in shared[target]:
            shutil.copy(ROOTFS / "opt/wine/lib/wine" / source / name, windows / target / name)
    (ROOTFS / "home/xuser").symlink_to("xuser-1")
    unpack("rootfs_patches.tzst", ROOTFS)
    names = app.namelist()
    unpack(next(name for name in names if name.startswith("assets/box64/box64-")).removeprefix("assets/"), ROOTFS)
    unpack("dxwrapper/dxvk-2.4.1.tzst", windows)
    unpack("wincomponents/direct3d.tzst", windows)
    drives = user / ".wine/dosdevices"
    (drives / "g:").unlink(missing_ok=True)
    (drives / "g:").symlink_to(game)
    # Programs look for the screen here
    screens = ROOTFS / "tmp/.X11-unix"
    screens.parent.mkdir(exist_ok=True)
    screens.symlink_to("/tmp/.X11-unix")
    print("Ready:", ROOTFS)


if __name__ == "__main__":
    main()
