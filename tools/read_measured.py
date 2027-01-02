#!/usr/bin/env python3
"""Sums up what kept the game busy, from an exported log: see "What keeps the game busy" in docs/DEVELOPMENT.md.

  python3 tools/read_measured.py aotr-log.txt                       # the whole game
  python3 tools/read_measured.py aotr-log.txt --from 02:10 --to 02:15 --most 40

The times are in UTC, as in that part of the log. Places that are close to each other count as one function.
"""
import argparse
import re
from collections import Counter

PART = re.compile(r"^(\d\d:\d\d):\d\d UTC, thread (\w+): (\d+) looks, busy (\d+)%")
MODULE = re.compile(r"^(\S+) (\d+):(.*)")
PLACE = re.compile(r" (\w+)(?:\(([^)]*)\))?\*(\d+)")


def read(path, start, end):
    """All parts between two times: (time, thread, looks, busy, {module: (looks, places, callers)})."""
    parts, current = [], None
    for line in open(path, errors="replace"):
        found = PART.match(line)
        if found:
            current = (found[1], found[2], int(found[3]), int(found[4]), {}) if start <= found[1] <= end else None
            if current:
                parts.append(current)
        elif current and line.startswith("elsewhere "):
            current[4]["elsewhere"] = (int(line.split()[1]), [], [])
        elif current and MODULE.match(line):
            name, looks, rest = MODULE.match(line).groups()
            places, _, callers = rest.partition(" called from")
            current[4][name] = (int(looks), PLACE.findall(places), PLACE.findall(callers))
        elif line.startswith("==="):
            current = None
    return parts


def group(counts, distance=64):
    """Joins places that follow each other closely: (first place, last place, times), the most frequent ones first."""
    groups = []
    for place, times in sorted(counts.items()):
        if groups and place - groups[-1][1] <= distance:
            groups[-1][1] = place
            groups[-1][2] += times
        else:
            groups.append([place, place, times])
    return sorted(groups, key=lambda each: -each[2])


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("log")
    parser.add_argument("--from", dest="start", default="00:00")
    parser.add_argument("--to", dest="end", default="99:99")
    parser.add_argument("--most", type=int, default=25, help="how many places to show for each file")
    options = parser.parse_args()
    parts = read(options.log, options.start, options.end)
    total = sum(part[2] for part in parts)
    if not total:
        raise SystemExit("There is nothing measured in that time.")
    for time, thread, looks, busy, modules in parts:
        shares = ", ".join(f"{name} {100 * value[0] / looks:.0f}%" for name, value in sorted(modules.items(), key=lambda item: -item[1][0])[:5])
        print(f"{time} thread {thread}, busy {busy}%: {shares}")
    sums, places, names, callers = Counter(), {}, {}, {}
    for part in parts:
        for module, (looks, found, from_game) in part[4].items():
            sums[module] += looks
            for place, name, times in found:
                places.setdefault(module, Counter())[int(place, 16)] += int(times)
                if name:
                    names[module, int(place, 16)] = name
            for place, _, times in from_game:
                callers.setdefault(module, Counter())[int(place, 16)] += int(times)
    print(f"\n{total} looks in all")
    for module, looks in sums.most_common():
        print(f"\n{module}: {100 * looks / total:.1f}%")
        for first, last, times in group(places.get(module, Counter()))[:options.most]:
            name = next((names[module, place] for place in range(first, last + 16, 16) if (module, place) in names), "")
            print(f"  {100 * times / total:5.1f}%  {first:x}" + (f" to {last + 15:x}" if last > first else "") + (f"  {name}" if name else ""))
        if module in callers:
            print("  called from " + ", ".join(f"{place:x} ({100 * times / total:.1f}%)" for place, times in callers[module].most_common(8)))


if __name__ == "__main__":
    main()
