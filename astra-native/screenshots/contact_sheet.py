"""Build one labelled contact sheet per screenshot configuration.

Usage: python contact_sheet.py screenshots/baseline   (requires Pillow)
Writes <set>/_sheets/<configuration>.png.
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw

THUMB_W, COLS, PAD, LABEL_H = 240, 6, 12, 22


def sheet(folder: Path, out: Path) -> None:
    files = sorted(folder.glob("*.png"))
    if not files:
        return
    thumbs = []
    for f in files:
        im = Image.open(f).convert("RGB")
        thumbs.append((f.stem, im.resize((THUMB_W, round(im.height * THUMB_W / im.width)))))
    cell_h = max(t.height for _, t in thumbs) + LABEL_H
    rows = (len(thumbs) + COLS - 1) // COLS
    canvas = Image.new("RGB", (COLS * (THUMB_W + PAD) + PAD, rows * (cell_h + PAD) + PAD + 30), "white")
    draw = ImageDraw.Draw(canvas)
    draw.text((PAD, 8), folder.name, fill="black")
    for i, (name, t) in enumerate(thumbs):
        x = PAD + (i % COLS) * (THUMB_W + PAD)
        y = 30 + PAD + (i // COLS) * (cell_h + PAD)
        canvas.paste(t, (x, y))
        draw.rectangle([x - 1, y - 1, x + t.width, y + t.height], outline=(200, 200, 200))
        draw.text((x, y + t.height + 4), name, fill="black")
    out.parent.mkdir(parents=True, exist_ok=True)
    canvas.save(out, optimize=True)


def main(root: str) -> None:
    base = Path(root)
    for folder in sorted(p for p in base.iterdir() if p.is_dir() and not p.name.startswith("_")):
        sheet(folder, base / "_sheets" / f"{folder.name}.png")


if __name__ == "__main__":
    main(sys.argv[1])
