#!/usr/bin/env python3
"""Gets the last files of an installer on the web, from the given one on, without downloading all of it.

  tools/installers/compile.sh
  python tools/fetch_last_file.py --classes "classes:libs/*" https://example.com/installer.zip AotR_Launcher.exe folder

The mod's own launcher is the last large file in the mod's installer, so this takes about 80 MB instead of
20 GB. It reads the list of files in the ZIP and the installer's program, and then goes backwards from the end
of the packed data, until there is a place in front of the file where unpacking can start. The app's own code
unpacks it from there, and compares its checksum: see installers/UnpackLastFile.java.

This asks somebody's server for files, so it never runs by itself. Ask the owner of this project first. Don't
publish what it gets: it belongs to the mod team. With --kept, it writes down what it has read, also if it
stops early, and doesn't ask for that again the next time.
"""
import argparse
import lzma
import re
import struct
import subprocess
import sys
import tempfile
import time
import zipfile
from pathlib import Path

from check_installer import PIECE, RemoteFile, read_start

sys.path.append(str(Path(__file__).resolve().parent / "installers"))
from show_code import show  # noqa: E402

STEP = 2 << 20
# Stop looking if there is no place to start in this much data. The blocks of the known installers are smaller
LONGEST_BLOCK = 40 << 20


class KeptFile(RemoteFile):
    """A file on a web server of which some pieces are here already, from an earlier time."""

    def __init__(self, url, copy, most, kept):
        self.kept = kept
        if not kept or not kept.is_file():
            super().__init__(url, copy, most)
            return
        self.url, self.most = url, most
        self.loaded = self.requests = self.position = 0
        self.pieces = set()
        self.copy = open(copy, "wb+")
        with open(kept, "rb") as pieces:
            self.size, = struct.unpack("<Q", pieces.read(8))
            self.copy.truncate(self.size)
            while number := pieces.read(8):
                self.pieces.add(struct.unpack("<Q", number)[0])
                self.copy.seek(struct.unpack("<Q", number)[0] * PIECE)
                self.copy.write(pieces.read(PIECE).ljust(PIECE, b"\0"))
        self.copy.truncate(self.size)
        print(f"      {len(self.pieces) * PIECE / 1e6:.1f} MB are here already")

    def keep(self):
        if not self.kept or not self.requests:
            return
        with open(self.kept, "wb") as pieces:
            pieces.write(struct.pack("<Q", self.size))
            for number in sorted(self.pieces):
                self.copy.seek(number * PIECE)
                pieces.write(struct.pack("<Q", number) + self.copy.read(PIECE).ljust(PIECE, b"\0"))


def follow(data, position):
    """The LZMA2 chunks from this position to the end of the data, as (position, first byte, unpacked size). None if there are none."""
    chunks, end = [], len(data)
    while position < end:
        control = data[position]
        if control == 0:
            return chunks if position == end - 1 else None
        if control >= 0x80 and position + 5 <= end:
            chunks.append((position, control, ((control & 31) << 16 | data[position + 1] << 8 | data[position + 2]) + 1))
            position += (data[position + 3] << 8 | data[position + 4]) + 1 + (6 if control >= 0xc0 else 5)
        elif control < 3 and position + 3 <= end:
            size = (data[position + 1] << 8 | data[position + 2]) + 1
            chunks.append((position, control, size))
            position += size + 3
        else:
            return None
    return None


def find_blocks(data, unpacked_end):
    """Where unpacking can start, as (position in the data, position in the unpacked data), from the first to the last."""
    for position in range(min(len(data), 1 << 17)):
        chunks = follow(data, position)
        # The first ones may be there by chance. After that, all of them are real
        if chunks and len(chunks) > 20:
            break
    else:
        return []
    blocks, place = [], unpacked_end
    for start, control, size in reversed(chunks[10:]):
        place -= size
        if control == 1 or control >= 0xe0:
            blocks.insert(0, (start, place))
    return blocks


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("url")
    parser.add_argument("name", help="the path of the first one in the game's folder")
    parser.add_argument("folder", help="where to put it")
    parser.add_argument("--classes", required=True, help="class path for UnpackLastFile")
    parser.add_argument("--most", type=int, default=80, help="stop before more than so many megabytes")
    parser.add_argument("--kept", type=Path, help="a file with what was read before, and for what is read now")
    parser.add_argument("--list", type=Path, help="a file for the list of all files in the installer. Its own program goes next to it")
    options = parser.parse_args()
    with tempfile.TemporaryDirectory() as temp:
        remote = KeptFile(options.url, Path(temp) / "download.zip", options.most * 1000 * 1000, options.kept)
        try:
            unpack(remote, options, Path(temp))
        finally:
            remote.keep()


def unpack(remote, options, temp):
    began = time.monotonic()

    def java(*args):
        return subprocess.run(["java", "-cp", options.classes, "UnpackLastFile", program, options.name, *map(str, args)], stdout=subprocess.PIPE, text=True)

    folder = temp / "installer"
    folder.mkdir()
    with zipfile.ZipFile(remote) as z:
        entries = [entry for entry in z.infolist() if not entry.is_dir()]
        entry = next(entry for entry in entries if entry.filename.lower().endswith(".exe"))
        remote.load(entry.header_offset, entry.header_offset + entry.compress_size + 1024)
        program = folder / Path(entry.filename).name
        program.write_bytes(z.read(entry))
        base = re.escape(program.stem)
        parts = {}
        for entry in entries:
            if match := re.fullmatch(base + r"-(\d+)([a-z]?)\.bin", Path(entry.filename).name, re.IGNORECASE):
                parts[int(match[1]), match[2].lower()] = entry
        parts = [parts[number] for number in sorted(parts)]
        # The first part says how it was packed
        with open(folder / Path(parts[0].filename).name, "wb") as out:
            out.write(read_start(remote, parts[0], 4096))
            out.truncate(parts[0].file_size)

        if options.list:
            with open(options.list, "w") as out:
                subprocess.run(["java", "-cp", options.classes, "UnpackLastFile", program], stdout=out)
            try:
                options.list.with_name("installer code.txt").write_text(show(program.read_bytes()))
            except (ValueError, struct.error, lzma.LZMAError) as error:
                print(f"      The installer's own program can't be read: {error}")
        answer = java()
        if answer.returncode != 0:
            sys.exit(answer.stdout or "FAIL  The installer's lists can't be read")
        offset, size, unpacked_end, chunk_start, chunk_size = map(int, answer.stdout.split())
        print(f"      {options.name}: {size} bytes, {unpacked_end - offset - size} bytes after it, {offset} before it")
        last = parts[-1]
        # Each part has a header of 12 bytes, and the chunk one of 4. The packer adds the start and end of an empty stream
        rest = sum(part.file_size - 12 for part in parts) - (chunk_start - 12 + 4 + chunk_size)
        if last.compress_type != zipfile.ZIP_STORED or not 0 <= rest <= 2:
            sys.exit(f"FAIL  The packed data doesn't end with the last part: {rest} bytes are left")
        remote.seek(last.header_offset)
        name, extra = struct.unpack("<HH", remote.read(30)[26:])
        first = last.header_offset + 30 + name + extra + 12
        end = first - 12 + last.file_size - rest

        start = end
        while True:
            if start == first:
                sys.exit("FAIL  There is no place to start in the last part")
            start = max(first, start - STEP)
            remote.load(start, end)
            remote.seek(start)
            data = remote.read(end - start)
            blocks = find_blocks(data, unpacked_end)
            usable = [block for block in blocks if block[1] <= offset]
            if usable:
                break
            if not blocks and end - start > LONGEST_BLOCK:
                sys.exit(f"FAIL  There is no place to start in the last {(end - start) / 1e6:.0f} MB")
    position, place = usable[-1]
    print(f"      Read {remote.loaded / 1e6:.1f} MB with {remote.requests} requests in {time.monotonic() - began:.0f} s. "
          f"{len(blocks)} blocks, starting {(offset - place) / 1e6:.1f} MB before the file", flush=True)
    (temp / "blocks.bin").write_bytes(data[position:])
    answer = java(temp / "blocks.bin", place, options.folder)
    if answer.returncode != 0:
        sys.exit("FAIL  It can't be unpacked: " + answer.stdout)
    print(f"PASS  {options.name} is unpacked, and its checksum matches")


if __name__ == "__main__":
    main()
