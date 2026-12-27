#!/usr/bin/env python3
"""Fetch Winlator's binary parts and prepare them for this app.

Winlator's Windows layer (Wine, Box64, DXVK, graphics drivers) is about 155 MB
of archives. They stay out of this repository: this script takes them from the
same Winlator commit our source was imported from, and writes them to
app/engine/, which Gradle adds to the build.

The archives have Winlator's private folder built in:
    /data/data/com.winlator/...
Our app has its own name, so every copy of that path has to change. The new
name has exactly as many characters as the old one, which lets us replace the
bytes in place without rebuilding anything.

Usage:
    pip install zstandard
    python3 tools/prepare_engine.py              # fetch from GitHub
    python3 tools/prepare_engine.py --source DIR # use a local winlator-app checkout
"""
import argparse
import io
import shutil
import subprocess
import tarfile
from pathlib import Path

import zstandard

UPSTREAM = "https://github.com/brunodev85/winlator-app"
COMMIT = "94a5a4ee02a775705d421fa45f05110baf4bcf0d"  # Winlator 11.3
FOLDERS = ("app/src/main/assets", "app/src/main/jniLibs")

OLD_ID = "com.winlator"
NEW_ID = "com.aotr.app"
OLD_PATH = f"/data/data/{OLD_ID}".encode()
NEW_PATH = f"/data/data/{NEW_ID}".encode()

ROOT = Path(__file__).resolve().parent.parent
OUTPUT = ROOT / "app" / "engine"
CACHE = ROOT / ".engine-cache" / "winlator-app"
LEVEL = 12


def run(*args, cwd=None):
    subprocess.run(args, cwd=cwd, check=True)


def fetch_upstream() -> Path:
    """Check out only the two folders we need, at the pinned commit.

    Git names a commit by the hash of its content, so asking for this commit
    also proves that the files are the expected ones.
    """
    if not (CACHE / ".git").is_dir():
        CACHE.mkdir(parents=True, exist_ok=True)
        run("git", "init", "-q", cwd=CACHE)
        run("git", "remote", "add", "origin", UPSTREAM, cwd=CACHE)
    run("git", "fetch", "-q", "--depth", "1", "--filter=blob:none", "origin", COMMIT, cwd=CACHE)
    run("git", "checkout", "-q", COMMIT, "--", *FOLDERS, cwd=CACHE)
    return CACHE


def scan(path: Path) -> tuple[int, int, int]:
    """Read an archive from start to end. Returns (entries, old paths, new paths)."""
    entries = old = new = 0
    with open(path, "rb") as raw:
        reader = zstandard.ZstdDecompressor().stream_reader(raw)
        with tarfile.open(fileobj=reader, mode="r|") as tar:
            for member in tar:
                entries += 1
                parts = [member.name.encode(), member.linkname.encode()]
                if member.isfile():
                    parts.append(tar.extractfile(member).read())
                old += sum(part.count(OLD_PATH) for part in parts)
                new += sum(part.count(NEW_PATH) for part in parts)
    return entries, old, new


def rewrite(source: Path, target: Path) -> None:
    """Copy an archive entry by entry, renaming paths in link targets and file contents."""
    with open(source, "rb") as raw, open(target, "wb") as out:
        reader = zstandard.ZstdDecompressor().stream_reader(raw)
        writer = zstandard.ZstdCompressor(level=LEVEL, threads=-1).stream_writer(out)
        with tarfile.open(fileobj=reader, mode="r|") as tar, \
                tarfile.open(fileobj=writer, mode="w|", format=tarfile.GNU_FORMAT) as renamed:
            for member in tar:
                member.linkname = member.linkname.replace(OLD_PATH.decode(), NEW_PATH.decode())
                if member.isfile():
                    data = tar.extractfile(member).read().replace(OLD_PATH, NEW_PATH)
                    renamed.addfile(member, io.BytesIO(data))
                else:
                    renamed.addfile(member)
        writer.close()


def prepare_archive(source: Path, target: Path) -> int:
    """Write source to target with our paths, and check the result. Returns the number of renames."""
    entries, old, _ = scan(source)
    if old == 0:
        shutil.copyfile(source, target)
        return 0
    rewrite(source, target)
    if scan(target) != (entries, 0, old):
        raise SystemExit(f"{source.name}: the renamed archive doesn't match the original")
    return old


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--source", type=Path, help="local winlator-app checkout to use instead of GitHub")
    args = parser.parse_args()

    if len(OLD_ID) != len(NEW_ID):
        raise SystemExit(f"{NEW_ID} must have {len(OLD_ID)} characters, the same as {OLD_ID}")

    upstream = args.source or fetch_upstream()
    if OUTPUT.exists():
        shutil.rmtree(OUTPUT)

    renamed = files = 0
    for folder in FOLDERS:
        base = upstream / folder
        if not base.is_dir():
            raise SystemExit(f"{base} is missing")
        for source in sorted(p for p in base.rglob("*") if p.is_file()):
            target = OUTPUT / Path(folder).name / source.relative_to(base)
            target.parent.mkdir(parents=True, exist_ok=True)
            if source.suffix == ".tzst":
                count = prepare_archive(source, target)
                if count:
                    print(f"{source.relative_to(base)}: renamed {count} paths")
                renamed += count
            else:
                if OLD_PATH in source.read_bytes():
                    raise SystemExit(f"{source} holds the old path outside an archive; handle it here")
                shutil.copyfile(source, target)
            files += 1

    if renamed == 0:
        raise SystemExit("No paths were renamed, so the archives are not what this script expects")
    print(f"Prepared {files} files and {renamed} paths in {OUTPUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
