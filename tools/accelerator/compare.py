#!/usr/bin/env python3
"""Compares the code and the data of two Windows libraries: compare.py <first> <second>"""
import struct
import sys
from pathlib import Path


def sections(file):
    data = Path(file).read_bytes()
    header = struct.unpack_from("<I", data, 0x3C)[0]
    count, options = struct.unpack_from("<H", data, header + 6)[0], struct.unpack_from("<H", data, header + 20)[0]
    found = {}
    for i in range(count):
        at = header + 24 + options + 40 * i
        size, start = struct.unpack_from("<II", data, at + 16)
        found[data[at:at + 8].rstrip(b"\0").decode()] = data[start:start + size]
    return found


first, second = sections(sys.argv[1]), sections(sys.argv[2])
for name in first:
    a, b = first[name], second.get(name, b"")
    different = sum(x != y for x, y in zip(a, b)) + abs(len(a) - len(b))
    print(f"{name}: {len(a)} and {len(b)} bytes, {different} of them different")
