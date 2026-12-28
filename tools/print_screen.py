#!/usr/bin/env python3
"""Prints one screenshot of the try-out, or a text file from the same folder, as notes on the run's page.

Meant for a session that can't download the screenshots themselves:

  gh workflow run build.yml --ref main -f screens="6_install 6_installing export.txt"

The first argument says which of the names after it to print, not counting those without a file. A
step can add ten notes of 4,000 characters. Put the pieces together in order. For a screenshot,
decode them as Base64 to get a WebP picture.
"""
import base64
import io
import sys
from pathlib import Path

from PIL import Image

PIECE, PIECES = 3900, 10


def main():
    number, names = int(sys.argv[1]), [name for name in sys.argv[2:] if any(Path(f"screens/{name}{end}").is_file() for end in ("", ".png"))]
    if number > len(names):
        return
    name = names[number - 1]
    if Path(f"screens/{name}").is_file():
        text = Path(f"screens/{name}").read_text(errors="replace")
        for i in range(0, min(len(text), PIECE * PIECES), PIECE):
            piece = text[i:i + PIECE].replace("%", "%25").replace("\r", "").replace("\n", "%0A")
            print(f"::notice title=text {name} {i // PIECE + 1}::{piece}")
        return
    image = Image.open(f"screens/{name}.png").convert("RGB")
    image.thumbnail((960, 540), Image.LANCZOS)
    for quality in (70, 50, 35, 20, 10):
        out = io.BytesIO()
        image.save(out, "WEBP", quality=quality, method=6)
        text = base64.b64encode(out.getvalue()).decode()
        if len(text) <= PIECE * PIECES:
            break
    pieces = [text[i:i + PIECE] for i in range(0, len(text), PIECE)]
    for i, piece in enumerate(pieces[:PIECES]):
        print(f"::notice title=screen {name} {i} of {len(pieces)}::{piece}")


if __name__ == "__main__":
    main()
