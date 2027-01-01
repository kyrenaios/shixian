"""Bakes the pale flake of stone the narrow seal stands on at night, after the one under the square seal.

Usage: python3 tools/flake.py OUTFILE [SEED]   (needs numpy and Pillow)
The flake is 200x480 units of a page 1008 wide, drawn at 4/3 of that; the seal covers 62x352 of it from (66, 62).
"""
import sys

import numpy as np
from PIL import Image

WIDE, HIGH, S = 200, 480, 4 / 3
W, H = round(WIDE * S), round(HIGH * S)
Y, X = (a.astype(np.float32) / S for a in np.mgrid[0:H, 0:W])


def flake(seed):
    rng = np.random.default_rng(seed)

    def noise(beta, lo, hi):
        """Unit-variance 1/f^beta noise with wavelengths lo..hi px, from a larger field so that the edges do not repeat."""
        h, w = 1024, 1024
        f = np.hypot(np.fft.fftfreq(h)[:, None], np.fft.rfftfreq(w)[None, :])
        f[0, 0] = 1
        amp = f ** (-beta / 2)
        amp[(f > 1 / lo) | (f < 1 / hi)] = 0
        n = np.fft.irfft2(amp * np.fft.rfft2(rng.standard_normal((h, w))), s=(h, w))
        return (n / n.std())[:H, :W]

    def step(a, b, x):
        t = np.clip((x - a) / (b - a), 0, 1)
        return t * t * (3 - 2 * t)

    mid, grit, chips = noise(1.7, 5, 110), noise(.7, 1.8, 11), noise(2.3, 5, 260)
    # Four breaks, none of them square to the others
    edge = np.minimum.reduce([168 - X - (Y - 240) * .055, 440 - Y - (X - 100) * .24,
                              X - 30 + (Y - 240) * .05, Y - 36 + (X - 100) * .30])
    loss = step(-1.5, 3, edge + noise(3.2, 24, 400) * 8 + chips * 5 + grit * .8)
    # Fractured stone still takes some ink on its high spots
    loss *= .93 - .62 * step(.75, 1.7, chips * .8 + mid * .6 + grit * .25)
    # and nothing may be cut off straight by the edge of the picture
    loss *= step(0, 8, np.minimum.reduce([X, WIDE - X, Y, HIGH - Y]))
    white = np.array((160, 152, 135), np.float32) + (mid * 7 + grit * 7)[..., None]
    return np.dstack([white, loss * 255]).clip(0, 255).astype(np.uint8)


if __name__ == '__main__':
    Image.fromarray(flake(int(sys.argv[2]) if len(sys.argv) > 2 else 3)).save(sys.argv[1], quality=82, method=5)
