"""M0 Chromatic Velvet: objective analysis of the Fire TV screenshots (numpy, Pillow).

    python scripts/m0-chromatic-analyze.py gradients DIR
    python scripts/m0-chromatic-analyze.py stage DIR

Every screenshot is compared with the mathematically exact (unquantised) picture:
  lowfreq  absolute error after a 17x17 box mean. Banding leaves a large-area error, dithering does not.
  noise    standard deviation of the per-pixel error.
"""
import glob
import math
import os
import re
import sys

import numpy as np
from PIL import Image

W, H = 1920, 1080
PAL = {
    "DISCOVER": ("052131", "3F1C31", "0A151D"),
    "MEDIATHEKEN": ("121D28", "012D31", "0D1217"),
    "SINTEL": ("421911", "532801", "28140F"),
}
MASK = [(0, 1), (0.46, 1), (0.66, 0.72), (0.85, 0.26), (1, 0)]
SCRIM = [(0, 0.88), (0.36, 0.827), (0.44, 0.651), (0.54, 0.334), (0.72, 0)]


def rgb(h):
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], float)


def load(p):
    return np.asarray(Image.open(p).convert("RGB"), float)


def ideal_room(pal, veil, seam=600.0):
    base, accent, velvet = map(rgb, PAL[pal])
    a = math.radians(115)
    dx, dy = math.sin(a), -math.cos(a)
    half = (abs(W * dx) + abs(H * dy)) / 2
    y, x = np.mgrid[0:H, 0:W] + 0.5
    t = ((x - W / 2) * dx + (y - H / 2) * dy + half) / (2 * half)
    k = np.clip((t - 0.3) / 0.7, 0, 1)[..., None]
    room = base + (accent - base) * k
    if veil:
        v = (0.62 * np.clip((y - seam) / (H - seam), 0, 1))[..., None]
        room = room + (velvet - room) * v
    return room


def box(a, n=17):
    c = np.cumsum(np.cumsum(np.pad(a, ((1, 0), (1, 0), (0, 0))), 0), 1)
    return (c[n:, n:] - c[:-n, n:] - c[n:, :-n] + c[:-n, :-n]) / (n * n)


def gradients(d):
    print("| Palette | Velvet | Variante | Farben | lowfreq p99 | lowfreq max | noise sd | Anteil gemischter 4x4-Bloecke |")
    print("|---|---|---|---|---|---|---|---|")
    for p in sorted(glob.glob(os.path.join(d, "grad-*-r0.png"))):
        pal, veil, mode = re.match(r"grad-(\w+)-(\w+)-(\w+)-r0", os.path.basename(p)).groups()
        reps = glob.glob(p.replace("-r0.png", "-r*.png"))
        img = load(p)
        same = all(np.array_equal(img, load(q)) for q in reps)
        err = img - ideal_room(pal, veil == "veil")
        low = np.abs(box(err))
        colours = len(np.unique(img.astype(np.uint32) @ np.array([65536, 256, 1], np.uint32)))
        blocks = img.reshape(H // 4, 4, W // 4, 4, 3)
        mixed = (np.ptp(blocks, axis=(1, 3)) > 0).any(-1).mean()
        print(f"| {pal} | {veil} | {mode} | {colours} | {np.percentile(low, 99):.2f} | {low.max():.2f} | "
              f"{err.std():.2f} | {100 * mixed:.0f} % | n={len(reps)} identisch={same}")


def curve(stops, v):
    return np.interp(v, [s[0] for s in stops], [s[1] for s in stops])


def stage(d, stage_h=860, pal="DISCOVER"):
    base = rgb(PAL[pal][0])
    print("| Bild | Variante | Scroll | Fehler zum Ideal p99 | max | Rest an Unterkante (max) | max. Zeilensprung in den letzten 40 px |")
    print("|---|---|---|---|---|---|---|")
    for offset in (0, 333):
        env = load(os.path.join(d, f"stage-white-env-o{offset}-s1.0.png"))
        n = stage_h - offset
        v = (np.arange(n) + offset + 0.5) / stage_h
        u = (np.arange(W) + 0.5) / W
        m = curve(MASK, v)[:, None, None]
        s = curve(SCRIM, u)[None, :, None]
        ideal = env[:n] * (1 - m) + m * (255 * (1 - s) + base * s)
        for mode in ("scrim", "dstin", "premask"):
            img = load(os.path.join(d, f"stage-white-{mode}-o{offset}-s1.0.png"))
            err = np.abs(img[:n] - ideal)
            rest = np.abs(img[n - 1] - env[n - 1]).max()
            # Step between rows beyond the step the bare room already has, averaged over 32 px columns.
            def steps(a):
                c = a[n - 40:n + 6].reshape(46, W // 32, 32, 3).mean(2)
                return np.diff(c, axis=0)
            jump = np.abs(steps(img) - steps(env))[38:41].max()
            outside = np.abs(img[n:] - env[n:]).max()
            print(f"| weiss | {mode} | {offset} | {np.percentile(err, 99):.1f} | {err.max():.0f} | {rest:.0f} | {jump:.2f} | ausserhalb={outside:.0f}")
    for offset in (0,):  # rows above the mode label; with scroll 333 the label is inside the area
        a = load(os.path.join(d, f"stage-detail-dstin-o{offset}-s1.0.png"))[:300]
        b = load(os.path.join(d, f"stage-detail-premask-o{offset}-s1.0.png"))[:300]
        print(f"\nDetailbild dstin gegen premask, Scroll {offset}: max {np.abs(a - b).max():.0f}, Mittel {np.abs(a - b).mean():.3f}")
    a = load(os.path.join(d, "stage-detail-dstin-o0-s1.04.png"))[:380]
    b = load(os.path.join(d, "stage-detail-premask-o0-s1.04.png"))[:380]
    c = load(os.path.join(d, "stage-detail-scrim-o0-s1.04.png"))[:380]
    print(f"Skaliert 1,04: dstin gegen premask max {np.abs(a - b).max():.0f}, Mittel {np.abs(a - b).mean():.3f}; "
          f"Kantenenergie scrim/dstin/premask = " + "/".join(f"{np.abs(np.diff(x, axis=1)).mean():.3f}" for x in (c, a, b)))


if __name__ == "__main__":
    {"gradients": gradients, "stage": stage}[sys.argv[1]](sys.argv[2])
