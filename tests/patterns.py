#!/usr/bin/env python3
"""Create deterministic, non-photographic test frames for an isolated emulator.

Every pose has a stable broad pattern and a small changing perturbation.
The wizard uses frames 0..7, then tests on 8..11. Stream tests cycle through
nine groups of eight. Each group matches LumaCheck.prepare()'s pose index.
"""

from pathlib import Path
import random

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "PicoFacialBridge/bridge/src/androidTest/assets"
DATA = ROOT / ".deps"


def texture(pose, frame):
    layout = random.Random(712000 + pose)
    changes = random.Random(1903 + frame * 17 + pose)
    pixels = bytearray()
    for _ in range(20):
        row = bytearray()
        for _ in range(20):
            value = layout.randrange(18, 142) + changes.randrange(-2, 3)
            row.extend(bytes([value]) * 20)
        pixels.extend(row * 20)
    return pixels


def main():
    ASSETS.mkdir(exist_ok=True, parents=True)
    DATA.mkdir(exist_ok=True, parents=True)
    with (DATA / "patterns.bin").open("wb") as target:
        for pose in range(17):
            for frame in range(12):
                target.write(texture(pose, frame))
    sequence = [8, 9, 7, 1, 9, 0, 2, 9, 8]
    samples = b"".join(texture(pose, i) for pose in sequence for i in range(8))
    (DATA / "samples.bin").write_bytes(samples)
    (ASSETS / "samples.bin").write_bytes(samples)


if __name__ == "__main__":
    main()
