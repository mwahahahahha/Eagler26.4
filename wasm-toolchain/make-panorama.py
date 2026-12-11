#!/usr/bin/env python3
"""Build the six title-screen panorama faces from one wide panorama image.

The image is treated as a cylindrical panorama: its width covers 360 degrees
around the camera and its height covers a fixed vertical field (about 100
degrees). Every cube face pixel gets a view direction, the direction becomes a
(u, v) coordinate, and the source is sampled there. Directions above or below
the image keep the edge row, so the sky and the ground caps stay smooth.

Usage: make-panorama.py <source image> <output dir> [face size] [vertical field]
"""
import os
import sys

import numpy as np
from PIL import Image

FACE_ORDER = [
    (0.0, "north"),   # panorama_0
    (90.0, "east"),   # panorama_1
    (180.0, "south"), # panorama_2
    (270.0, "west"),  # panorama_3
]


def face_directions(size, yaw_deg, pitch):
    """Unit direction per pixel for one cube face.

    yaw_deg: the face centre azimuth. pitch: 0 side face, +90 up, -90 down.
    """
    f = 1.0 / np.tan(np.radians(45.0) / 2.0)  # 90 degree field, half-extent 45
    lin = (np.arange(size) + 0.5) / size * 2.0 - 1.0
    xs, ys = np.meshgrid(lin, lin)
    # Camera space: x right, y up, z forward.
    vx = xs * f
    vy = -ys * f
    vz = np.ones_like(xs)

    yaw = np.radians(yaw_deg)
    pitch_r = np.radians(pitch)

    # Pitch about the camera x axis.
    cy, sy = np.cos(pitch_r), np.sin(pitch_r)
    py = vy * cy - vz * sy
    pz = vy * sy + vz * cy
    vy, vz = py, pz

    # Yaw about the world y axis.
    cw, sw = np.cos(yaw), np.sin(yaw)
    wx = vx * cw + vz * sw
    wz = -vx * sw + vz * cw
    vx = wx
    vz = wz

    n = np.sqrt(vx * vx + vy * vy + vz * vz)
    return vx / n, vy / n, vz / n


def sample(img_arr, u, v):
    h, w = img_arr.shape[:2]
    x = np.clip(u * (w - 1), 0, w - 1)
    y = np.clip(v * (h - 1), 0, h - 1)
    x0 = np.floor(x).astype(np.int32)
    y0 = np.floor(y).astype(np.int32)
    x1 = np.minimum(x0 + 1, w - 1)
    y1 = np.minimum(y0 + 1, h - 1)
    fx = (x - x0)[..., None]
    fy = (y - y0)[..., None]
    a = img_arr[y0, x0].astype(np.float32)
    b = img_arr[y0, x1].astype(np.float32)
    c = img_arr[y1, x0].astype(np.float32)
    d = img_arr[y1, x1].astype(np.float32)
    return (a * (1 - fx) * (1 - fy) + b * fx * (1 - fy) + c * (1 - fx) * fy + d * fx * fy)


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        return 1
    src = sys.argv[1]
    out = sys.argv[2]
    size = int(sys.argv[3]) if len(sys.argv) > 3 else 1024
    vfov = float(sys.argv[4]) if len(sys.argv) > 4 else 100.0
    os.makedirs(out, exist_ok=True)

    img = Image.open(src).convert("RGB")
    arr = np.asarray(img)

    # The source is one wide photo, so its left and right edges do not match.
    # Cross-fade a band at each edge with the other edge to close the 360 wrap.
    width = arr.shape[1]
    band = max(8, width // 8)
    left = arr[:, :band].astype(np.float32)
    right = arr[:, -band:].astype(np.float32)
    t = (np.linspace(0.0, 1.0, band, dtype=np.float32) ** 2)[None, :, None]
    arr = arr.astype(np.float32)
    arr[:, :band] = left * (1.0 - t) + right * t
    arr[:, -band:] = right * (1.0 - t[:, ::-1]) + left * t[:, ::-1]
    arr = np.clip(arr, 0, 255).astype(np.uint8)

    views = list(FACE_ORDER) + [(0.0, "up"), (0.0, "down")]
    for index, (yaw, name) in enumerate(views):
        pitch = 90.0 if name == "up" else (-90.0 if name == "down" else 0.0)
        dx, dy, dz = face_directions(size, yaw, pitch)
        azimuth = np.degrees(np.arctan2(dx, dz)) % 360.0
        elevation = np.degrees(np.arcsin(np.clip(dy, -1.0, 1.0)))
        u = azimuth / 360.0
        v = 0.5 - elevation / vfov
        # Above and below the source height, mirror instead of clamping: the sky
        # and the ground then continue outward and do not smear into a disk.
        for _ in range(3):
            v = np.where(v < 0.0, -v, v)
            v = np.where(v > 1.0, 2.0 - v, v)
        pixels = np.clip(sample(arr, u, v), 0, 255).astype(np.uint8)
        Image.fromarray(pixels).save(os.path.join(out, "panorama_%d.png" % index), optimize=True)
        print("panorama_%d.png" % index, name, size)

    Image.new("RGBA", (1, 1), (0, 0, 0, 0)).save(
        os.path.join(out, "panorama_overlay.png"), optimize=True)
    print("wrote", out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
