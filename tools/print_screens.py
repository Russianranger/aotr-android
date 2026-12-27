"""Temporary: prints screenshots as text on the run page. Each step may add ten notes of 4,000 characters."""
import base64, io, sys
from PIL import Image
part = int(sys.argv[1])
for name in sys.argv[2:]:
    try:
        image = Image.open(f"screens/{name}.png").convert("RGB")
    except OSError as error:
        print(error)
        continue
    image.thumbnail((960, 540), Image.LANCZOS)
    for quality in (60, 45, 30, 20, 10):
        out = io.BytesIO()
        image.save(out, "WEBP", quality=quality, method=6)
        text = base64.b64encode(out.getvalue()).decode()
        if len(text) <= 10 * 3900:
            break
    pieces = [text[i:i + 3900] for i in range(0, len(text), 3900)]
    for i, piece in enumerate(pieces):
        if i // 5 == part:
            print(f"::notice title=screen {name} {i} of {len(pieces)}::{piece}")
