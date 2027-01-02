#!/usr/bin/env python3
"""Compares the instructions in two Windows libraries, apart from the addresses in them, and shows which ones only one
of them has: compare.py <first> <second>. Needs dumpbin from Visual Studio."""
import re
import subprocess
import sys
from collections import Counter


def instructions(file):
    text = subprocess.run(["dumpbin", "-nologo", "-disasm:nobytes", file], stdout=subprocess.PIPE, text=True, errors="replace", check=True).stdout
    found = re.findall(r"^  [0-9A-F]{8}: (.+)$", text, re.M)
    return Counter(re.sub(r"\b0?[0-9A-F]{6,8}h?\b", "...", " ".join(line.split())) for line in found)


first, second = (instructions(file) for file in sys.argv[1:3])
print(f"{sum(first.values())} and {sum(second.values())} instructions")
for name, more in (("first", first - second), ("second", second - first)):
    print(f"Only in the {name}: {sum(more.values())}, such as {', '.join(f'{line} ({count})' for line, count in more.most_common(12)) or 'none'}")
