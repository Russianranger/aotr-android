#!/usr/bin/env python3
"""Lists what the mod's own launcher is made of, and takes out its texts, to find out why it fails in Wine.

  python3 tools/look_into_launcher.py AotR_Launcher.exe folder

It is a Python program, packed into one file with PyInstaller: https://pyinstaller.org. This only reads that file, and
doesn't start it. Don't publish the result: it belongs to the mod team.
"""
import marshal
import re
import struct
import sys
import zlib
from pathlib import Path

COOKIE = struct.Struct("!8sIIII64s")
ENTRY = struct.Struct("!IIIIBc")
TEXTS = r"\.(py|json|ini|cfg|toml|txt|md|qss|xml|ya?ml|html|spec|bat|ps1)$"
LARGEST = 400_000


def main():
    file, folder = Path(sys.argv[1]).read_bytes(), Path(sys.argv[2])
    folder.mkdir(parents=True, exist_ok=True)
    place = file.rfind(b"MEI\x0c\x0b\x0a\x0b\x0e")
    if place == -1:
        sys.exit("This isn't made with PyInstaller")
    _, length, contents, contents_length, version, library = COOKIE.unpack_from(file, place)
    start = place + COOKIE.size - length
    lines = [f"Python {version // 100}.{version % 100}, {library.rstrip(bytes(1)).decode()}, {length} of {len(file)} bytes"]
    position, end = start + contents, start + contents + contents_length
    while position < end:
        size, where, packed, unpacked, is_packed, kind = ENTRY.unpack_from(file, position)
        name = file[position + ENTRY.size:position + size].rstrip(b"\0").decode(errors="replace").replace("\\", "/")
        position += size
        lines.append(f"{kind.decode()} {unpacked:>10} {name}")
        data = file[start + where:start + where + packed]
        if is_packed and (kind in b"zZsmM" or unpacked <= LARGEST and re.search(TEXTS, name, re.I)):
            data = zlib.decompress(data)
        if kind in b"zZ":
            # The compiled modules. Their own list says where each one is
            where, = struct.unpack("!I", data[8:12])
            modules = marshal.loads(data[where:])
            modules = modules.items() if isinstance(modules, dict) else modules
            for module, (_, at, count) in sorted(modules):
                lines.append(f"  module {count:>8} {module}")
                (folder / "modules").mkdir(exist_ok=True)
                if not re.match(OTHERS, module):
                    (folder / "modules" / f"{module}.bin").write_bytes(zlib.decompress(data[at:at + count]))
        elif kind == b"s":
            (folder / f"script {Path(name).name}.bin").write_bytes(data)
        elif unpacked <= LARGEST and re.search(TEXTS, name, re.I) and not re.match(OTHERS.replace(r"(\.|$)", r"[./]"), name.replace("/", ".")):
            target = folder / "texts" / re.sub(r"[^\w./ -]", "_", name).lstrip("/.")
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
    (folder / "contents.txt").write_text("\n".join(lines) + "\n")
    print(lines[0])


# Parts of Python itself, and well-known libraries
OTHERS = (r"(" + "|".join(sorted(set(sys.stdlib_module_names) | {
    "PyQt6", "PIL", "numpy", "requests", "urllib3", "certifi", "charset_normalizer", "idna", "cryptography", "cffi", "pycparser", "setuptools",
    "pkg_resources", "packaging", "psutil", "win32com", "win32", "pythoncom", "pywintypes", "attr", "attrs", "yaml", "lxml", "jinja2", "markupsafe",
    "pygame", "tqdm", "bs4", "soupsieve", "Crypto", "nacl", "pydantic", "pydantic_core", "typing_extensions", "aiohttp", "multidict", "yarl",
    "httpx", "httpcore", "h11", "anyio", "sniffio", "pyi_splash", "PyInstaller", "_pyinstaller_hooks_contrib", "wheel", "importlib_metadata", "zipp",
    "importlib_resources", "jaraco", "more_itertools", "platformdirs", "backports", "distutils", "_distutils_hack", "dateutil", "pytz", "six"})) + r")(\.|$)")


if __name__ == "__main__":
    main()
