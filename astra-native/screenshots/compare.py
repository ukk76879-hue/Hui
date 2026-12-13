"""Pixel-compare two screenshot sets (same folder/file names).

Usage: python compare.py screenshots/baseline screenshots/<other>   (requires Pillow)
Prints, per image, the share of pixels whose RGB differs by more than a small tolerance.
"""
import sys
from pathlib import Path

from PIL import Image, ImageChops

TOLERANCE = 8  # per-channel difference ignored (anti-aliasing noise)


def diff_share(a: Path, b: Path) -> float:
    ia, ib = Image.open(a).convert("RGB"), Image.open(b).convert("RGB")
    if ia.size != ib.size:
        return 1.0
    d = ImageChops.difference(ia, ib).convert("L").point(lambda v: 255 if v > TOLERANCE else 0)
    return d.histogram()[255] / (ia.width * ia.height)


def main(base: str, other: str) -> None:
    rows = []
    for f in sorted(Path(base).glob("*/*.png")):
        if f.parent.name.startswith("_"):
            continue
        g = Path(other) / f.parent.name / f.name
        rows.append((f"{f.parent.name}/{f.name}", diff_share(f, g) if g.exists() else None))
    identical = sum(1 for _, s in rows if s == 0)
    print(f"compared {len(rows)} · identical {identical} · missing {sum(1 for _, s in rows if s is None)}")
    for name, s in rows:
        if s is None:
            print(f"MISSING  {name}")
        elif s > 0:
            print(f"{s * 100:7.3f}%  {name}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
