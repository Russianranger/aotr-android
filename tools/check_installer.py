#!/usr/bin/env python3
"""Checks with a small part of an installer on the web whether the app can unpack the whole.

  tools/installers/compile.sh
  python tools/check_installer.py --classes "classes:libs/*" https://example.com/installer.zip

It reads the list of files in the ZIP, the installer's program, and the first bytes of its parts: about
10 MB. They go into files as large as the real ones, with nothing else in them, and the app's own code
has a look at those: see installers/CheckInstaller.java. Everything is deleted at the end.

This asks somebody's server for files, so it never runs by itself. Ask the owner of this project first.
"""
import argparse
import io
import re
import struct
import subprocess
import sys
import tempfile
import time
import urllib.request
import zipfile
import zlib
from pathlib import Path

PIECE = 1 << 16
AGENT = "aotr-android installer check (https://github.com/Russianranger/aotr-android)"


class RemoteFile(io.RawIOBase):
    """A file on a web server that is read in pieces. What was read is also in a file of the same size, with holes."""

    def __init__(self, url, copy, most):
        self.url, self.most = url, most
        self.loaded = self.requests = self.position = 0
        self.pieces, self.size = set(), None
        answer = self.request(0, 0)
        # Where the link leads to, so that not every request goes through it again
        self.url = answer.url
        self.type = answer.headers.get("Content-Type")
        self.copy = open(copy, "wb+")
        self.copy.truncate(self.size)

    def request(self, first, last):
        self.requests += 1
        if self.loaded + last - first + 1 > self.most:
            sys.exit(f"FAIL  This would take more than {self.most / 1e6:.0f} MB")
        request = urllib.request.Request(self.url, headers={"Range": f"bytes={first}-{last}", "User-Agent": AGENT})
        answer = urllib.request.urlopen(request, timeout=60)
        if answer.status != 206:
            answer.close()
            sys.exit(f"FAIL  The server doesn't give parts of a file: {answer.status} {answer.headers.get('Content-Type')}")
        size = int(answer.headers["Content-Range"].rsplit("/", 1)[1])
        if self.size not in (None, size):
            sys.exit(f"FAIL  The file has changed: {size} bytes instead of {self.size}")
        self.size = size
        return answer

    def load(self, start, end):
        """Makes sure that this part is there, with as few requests as possible."""
        end = min(end, self.size)
        problems = 0
        while missing := [n for n in range(start // PIECE, -(-end // PIECE)) if n not in self.pieces]:
            count = next((i for i in range(1, len(missing)) if missing[i] != missing[0] + i), len(missing))
            first, last = missing[0] * PIECE, min(self.size, (missing[0] + count) * PIECE) - 1
            try:
                with self.request(first, last) as answer:
                    for number in missing[:count]:
                        length = min(PIECE, self.size - number * PIECE)
                        data = answer.read(length)
                        self.loaded += len(data)
                        if len(data) != length:
                            raise OSError(f"The server sent {len(data)} bytes instead of {length}")
                        self.copy.seek(number * PIECE)
                        self.copy.write(data)
                        self.pieces.add(number)
            except OSError as error:
                problems += 1
                if problems > 3:
                    raise
                print(f"      {error}, trying again", flush=True)
                time.sleep(10 * problems)

    def seekable(self):
        return True

    def readable(self):
        return True

    def tell(self):
        return self.position

    def seek(self, offset, whence=io.SEEK_SET):
        self.position = offset + {io.SEEK_SET: 0, io.SEEK_CUR: self.position, io.SEEK_END: self.size}[whence]
        return self.position

    def readinto(self, buffer):
        length = max(0, min(len(buffer), self.size - self.position))
        self.load(self.position, self.position + length)
        self.copy.seek(self.position)
        buffer[:length] = self.copy.read(length)
        self.position += length
        return length


def read_start(remote, entry, count):
    """The first bytes of a file in the ZIP, unpacked from about as many packed ones."""
    remote.load(entry.header_offset, entry.header_offset + min(entry.compress_size, count) + 1024)
    remote.seek(entry.header_offset)
    name, extra = struct.unpack("<HH", remote.read(30)[26:])
    remote.seek(entry.header_offset + 30 + name + extra)
    data = remote.read(min(entry.compress_size, count))
    return data if entry.compress_type == zipfile.ZIP_STORED else zlib.decompressobj(-zlib.MAX_WBITS).decompress(data)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("url")
    parser.add_argument("--classes", required=True, help="class path for CheckInstaller")
    parser.add_argument("--most", type=int, default=12, help="stop before more than so many megabytes")
    parser.add_argument("--data", type=int, default=2, help="how many megabytes of the packed files to try")
    options = parser.parse_args()
    began = time.monotonic()

    with tempfile.TemporaryDirectory() as temp:
        folder = Path(temp) / "installer"
        folder.mkdir()
        remote = RemoteFile(options.url, Path(temp) / "download.zip", options.most << 20)
        print(f"      {re.sub(r'[?].*', '', remote.url)}: {remote.size} bytes, {remote.type}")
        with zipfile.ZipFile(remote) as z:
            entries = [entry for entry in z.infolist() if not entry.is_dir()]
            for entry in entries:
                print(f"      {entry.filename}: {entry.file_size} bytes, {entry.compress_size} packed in way {entry.compress_type}, "
                      + "{}-{:02}-{:02}".format(*entry.date_time[:3]))
            programs = [entry for entry in entries if entry.filename.lower().endswith(".exe")]
            if len(programs) != 1:
                sys.exit(f"FAIL  Expected one program, found {len(programs)}")
            program = programs[0]
            remote.load(program.header_offset, program.header_offset + program.compress_size + 1024)
            # This also compares the checksum
            (folder / Path(program.filename).name).write_bytes(z.read(program))
            base = re.escape(Path(program.filename).stem)
            parts = [entry for entry in entries if re.fullmatch(base + r"-\d+[a-z]?\.bin", Path(entry.filename).name, re.IGNORECASE)]
            for i, entry in enumerate(sorted(parts, key=lambda e: e.filename)):
                data = read_start(remote, entry, options.data << 20 if i == 0 else 4096)
                with open(folder / Path(entry.filename).name, "wb") as out:
                    out.write(data)
                    out.truncate(entry.file_size)
        remote.copy.flush()
        print(f"      Read {remote.loaded / 1e6:.1f} MB with {remote.requests} requests in {time.monotonic() - began:.0f} s", flush=True)
        return subprocess.run(["java", "-cp", options.classes, "CheckInstaller", Path(temp) / "download.zip", folder, Path(temp) / "game"]).returncode


if __name__ == "__main__":
    sys.exit(main())
