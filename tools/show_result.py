#!/usr/bin/env python3
"""Shows what a try-out printed as notes on the run's page: show_result.py try.log "Launcher try-out" """
import sys


def say(level, title, text):
    text = text.replace("%", "%25").replace("\r", "").replace("\n", "%0A")
    print(f"::{level} title={title}::{text}")


def main():
    path, name = sys.argv[1:]
    lines = open(path, errors="replace").read().splitlines()
    passed = [line for line in lines if line.startswith("PASS")]
    rest = "\n".join(line for line in lines if not line.startswith("PASS"))
    say("notice", f"{name}: {len(passed)} checks passed", "\n".join(line[6:] for line in passed))
    # One note holds about 4,000 characters
    for i in range(0, min(len(rest), 16000), 4000):
        say("warning", f"{name}: details {i // 4000 + 1}", rest[i:i + 4000])


if __name__ == "__main__":
    main()
