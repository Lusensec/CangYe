# -*- coding: utf-8 -*-
"""从矢量图标参数渲染 512x512 PNG 预览图（无第三方依赖）。

用于 README 与 Release 说明展示，与 res/drawable/ic_launcher_fg.xml 的参数保持一致。
"""
import math
import struct
import zlib
from pathlib import Path

SIZE = 512
SS = 3  # 超采样倍数
BG = (0x12, 0x1A, 0x28)
BLUE = (0x4C, 0x8D, 0xFF)
WHITE = (0xE9, 0xEC, 0xF1)

UNIT = 108.0
SCALE = SIZE / UNIT
CORNER = 28.0
RINGS = [
    (46.0, 46.0, 17.0, 7.0, BLUE),
    (62.0, 62.0, 17.0, 7.0, WHITE),
]


def rounded_rect_contains(x, y):
    half = UNIT / 2.0
    r = CORNER
    dx = abs(x - half) - (half - r)
    dy = abs(y - half) - (half - r)
    dx = max(dx, 0.0)
    dy = max(dy, 0.0)
    return math.hypot(dx, dy) <= r


def ring_contains(x, y, cx, cy, radius, stroke):
    d = math.hypot(x - cx, y - cy)
    return abs(d - radius) <= stroke / 2.0


def sample(px, py):
    ux = px / SCALE
    uy = py / SCALE
    if not rounded_rect_contains(ux, uy):
        return None
    for cx, cy, radius, stroke, color in RINGS:
        if ring_contains(ux, uy, cx, cy, radius, stroke):
            return color
    return BG


def build_pixels():
    rows = []
    step = 1.0 / SS
    total = SS * SS
    for y in range(SIZE):
        row = bytearray()
        row.append(0)  # filter type: none
        for x in range(SIZE):
            acc = [0, 0, 0]
            alpha = 0
            for sy in range(SS):
                for sx in range(SS):
                    c = sample(x + (sx + 0.5) * step, y + (sy + 0.5) * step)
                    if c is None:
                        continue
                    acc[0] += c[0]
                    acc[1] += c[1]
                    acc[2] += c[2]
                    alpha += 1
            if alpha == 0:
                row += b"\x00\x00\x00\x00"
            else:
                row += bytes((acc[0] // alpha, acc[1] // alpha, acc[2] // alpha, 255 * alpha // total))
        rows.append(bytes(row))
    return rows


def write_png(path, rows):
    def chunk(tag, data):
        return (struct.pack(">I", len(data)) + tag + data
                + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))

    raw = b"".join(rows)
    out = b"\x89PNG\r\n\x1a\n"
    out += chunk(b"IHDR", struct.pack(">IIBBBBB", SIZE, SIZE, 8, 6, 0, 0, 0))
    out += chunk(b"IDAT", zlib.compress(raw, 9))
    out += chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(out)


if __name__ == "__main__":
    target = Path(__file__).resolve().parent.parent / "docs" / "icon-preview.png"
    write_png(target, build_pixels())
    print("生成 %s (%d bytes)" % (target, target.stat().st_size))
