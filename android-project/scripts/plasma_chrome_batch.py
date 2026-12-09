#!/usr/bin/env python3
"""
Unified Plasma Chrome · IRIUNAYA batch generator, optical mater & 3D chrome-plasma pipeline.

Enforces the exact youtube.png visual benchmark across all 24 Plasma Chrome icons:
1. Glossy dark radial-brushed gunmetal chrome body with crisp electric-blue neon rims (#0088FF -> #66CCFF).
2. Intense enveloping fractal blue plasma flames (distance-warped from youtube.png),
   fine crackling lightning tendrils, pinpoint luminous cyan sparks, and volumetric cyan aura.
3. ~74% central symbol proportion with safe margin on all four sides (zero edge clipping).
4. Clean optical black-to-alpha transparency extraction (zero black chunks, zero interior cutouts).
5. Clean luminous vertical electric-blue floor reflection streaks at the base (zero dark boxes, zero border clipping).
"""

from __future__ import annotations

import glob
import hashlib
import math
import os
import random
import struct
import subprocess
import zlib
from collections import deque
from typing import Dict, List, Optional, Tuple


ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
PACKS_DIR = os.path.join(ROOT, "android-project", "app", "src", "main", "assets", "icon_packs")
ICONS_DIR = os.path.join(PACKS_DIR, "plasma_chrome", "icons")
OBSIDIAN_DIR = os.path.join(PACKS_DIR, "obsidian_core", "icons")
TITANIUM_DIR = os.path.join(PACKS_DIR, "titanium_liquid", "icons")
TRON_DIR = os.path.join(PACKS_DIR, "tron_neon", "icons")
GENERATED_DIR = os.path.join(ROOT, "src", "assets", "images")

PLASMA_CHROME_MASTER_PROMPT = """
Match the exact visual style, dark brushed gunmetal chrome material, electric-blue neon bevels, intense engulfing fractal blue plasma flames, crackling cyan sparks, top-left cyan-white star lens flare, and luminous vertical electric-blue floor reflection of the reference youtube.png icon.
Subject: {APP_SUBJECT_DESCRIPTION}.
Rules:
1. Material: Sculpted 3D glossy dark brushed metallic chrome with vibrant electric-blue neon contour rims (#0088FF -> #66CCFF) and zero interior gaps or cutout holes.
2. Energy & Atmosphere: Wrapped evenly on all sides by intense fractal blue energy flames, crackling plasma lightning arcs, bright cyan sparks, and volumetric cyan aura.
3. Proportion & Margin: The central metallic symbol occupies ~75% of the square frame with clean margin on all four sides so surrounding flames and aura are never clipped at edges, sitting above a luminous vertical electric-blue floor reflection.
4. Background: Isolated cleanly on a pure uniform solid pitch-black #000000 background for optical black-to-alpha matting (preserving 100% of semi-transparent blue plasma, aura, and rays).
""".strip()


def read_rgba_via_convert(path: str, size: Optional[int] = None) -> Tuple[int, int, bytearray]:
    cmd = ["convert", path]
    if size is not None:
        cmd += ["-filter", "Lanczos", "-resize", f"{size}x{size}!"]
    cmd += ["-alpha", "on", "-depth", "8", "RGBA:-"]
    res = subprocess.run(cmd, check=True, stdout=subprocess.PIPE)
    raw = bytearray(res.stdout)
    if size is not None:
        w = h = size
    else:
        ident = subprocess.run(
            ["identify", "-format", "%w %h", path], check=True, stdout=subprocess.PIPE, text=True
        )
        w_s, h_s = ident.stdout.strip().split()
        w, h = int(w_s), int(h_s)
    assert len(raw) == w * h * 4
    return w, h, raw


def lanczos_resize_rgba(buf: bytes, src_size: int, dst_size: int) -> bytes:
    if src_size == dst_size:
        return buf
    res = subprocess.run(
        [
            "convert",
            "-size", f"{src_size}x{src_size}",
            "-depth", "8",
            "RGBA:-",
            "-filter", "Lanczos",
            "-resize", f"{dst_size}x{dst_size}!",
            "-depth", "8",
            "RGBA:-",
        ],
        input=buf,
        check=True,
        stdout=subprocess.PIPE,
    )
    return res.stdout


def gaussian_blur_rgba(buf: bytes, size: int, sigma: float) -> bytes:
    res = subprocess.run(
        [
            "convert",
            "-size", f"{size}x{size}",
            "-depth", "8",
            "RGBA:-",
            "-blur", f"0x{sigma:.2f}",
            "-depth", "8",
            "RGBA:-",
        ],
        input=buf,
        check=True,
        stdout=subprocess.PIPE,
    )
    return res.stdout


def write_png_rgba(path: str, w: int, h: int, rgba: bytes) -> None:
    def chunk(tag: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    raw_rows = bytearray()
    stride = w * 4
    for y in range(h):
        raw_rows.append(0)
        raw_rows.extend(rgba[y * stride : (y + 1) * stride])
    idat = zlib.compress(bytes(raw_rows), 9)
    png_bytes = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png_bytes)


def smoothstep(edge0: float, edge1: float, x: float) -> float:
    if abs(edge1 - edge0) < 1e-6:
        return 1.0 if x >= edge1 else 0.0
    t = max(0.0, min(1.0, (x - edge0) / (edge1 - edge0)))
    return t * t * (3.0 - 2.0 * t)


def morph_erode(mask: bytearray, w: int, rad: int, y_limit: int) -> bytearray:
    n = len(mask)
    out_m = bytearray(n)
    for y in range(rad, y_limit - rad):
        row = y * w
        for x in range(rad, w - rad):
            ok = True
            for dy in range(-rad, rad + 1):
                r2 = (y + dy) * w
                for dx in range(-rad, rad + 1):
                    if not mask[r2 + x + dx]:
                        ok = False
                        break
                if not ok:
                    break
            if ok:
                out_m[row + x] = 1
    return out_m


def morph_dilate(mask: bytearray, w: int, rad: int, y_limit: int) -> bytearray:
    n = len(mask)
    out_m = bytearray(n)
    for y in range(rad, y_limit - rad):
        row = y * w
        for x in range(rad, w - rad):
            if mask[row + x]:
                for dy in range(-rad, rad + 1):
                    r2 = (y + dy) * w
                    for dx in range(-rad, rad + 1):
                        out_m[r2 + x + dx] = 1
    return out_m


def extract_optical_glow_pixel(r: int, g: int, b: int, cutoff: float = 11.0, peak: float = 155.0) -> Tuple[int, int, int, int]:
    mc = max(r, g, b)
    mn = min(r, g, b)
    blue_dom = max(0, b - r)
    sat = (mc - mn) / max(1.0, float(mc))
    if sat < 0.24 and blue_dom < 18 and mc < 205:
        energy = max(r, g, b) * 0.45
        eff_cutoff = 30.0
    else:
        eff_cutoff = cutoff if blue_dom >= 18 else max(cutoff + 8.0, 22.0)
        energy = max(r * 0.88, g * 1.02, b * 1.20)
    if energy <= eff_cutoff:
        return 0, 0, 0, 0
    t = max(0.0, min(1.0, (energy - eff_cutoff) / (peak - eff_cutoff)))
    alpha_f = math.pow(t, 0.72)
    if sat < 0.28 and mc < 185:
        alpha_f *= (0.15 + 0.85 * (sat / 0.28))
    alpha = max(1, min(255, int(round(alpha_f * 255.0))))
    inv = 1.0 / max(0.22, alpha_f)
    ur = min(255, int(round(r * inv)))
    ug = min(255, int(round(g * inv)))
    ub = min(255, int(round(b * inv)))
    if blue_dom >= 12 and ur < 135:
        ur = min(ur, int(ug * 0.45))
        ub = min(255, int(ub * 1.08 + 10))
    elif sat < 0.30 and mc < 215:
        ur = int(ur * 0.48)
        ug = min(255, int(ug * 0.92 + 12))
        ub = min(255, int(ub * 1.10 + 18))
    return ur, ug, ub, alpha


def detect_floor_line_y(w: int, h: int, rgba: bytearray) -> int:
    best_y = int(h * 0.80)
    best_score = -1.0
    for y in range(int(h * 0.72), int(h * 0.90)):
        row_energy = 0.0
        for x in range(int(w * 0.16), int(w * 0.84)):
            i = (y * w + x) * 4
            r, g, b, a = rgba[i], rgba[i + 1], rgba[i + 2], rgba[i + 3]
            if a > 30 and b > r + 25 and b > 90:
                row_energy += ((b - r) * 0.5 + g * 0.6 + b * 0.4) * (a / 255.0)
        if row_energy > best_score:
            best_score = row_energy
            best_y = y
    return best_y


def matte_generated_black_bg_icon(
    src_path: str,
    out_path: str,
    out_size: int = 256,
    repair_contacts_text: bool = False,
    release_discord_arch: bool = False,
    suppress_tl_flare_solid: bool = False,
) -> None:
    """
    Convert a pure-black-background Plasma Chrome render into a clean 256x256 RGBA PNG
    with ~75% central symbol scale, zero black halos, zero interior cutouts, and edge=0 margin.
    """
    work_size = 512
    w, h, rgba = read_rgba_via_convert(src_path, work_size)

    if repair_contacts_text:
        cx_ring, cy_ring = 256.0, 224.0
        for y in range(int(h * 0.62), int(h * 0.74)):
            for x in range(int(w * 0.35), int(w * 0.65)):
                dx = x - cx_ring
                dy = y - cy_ring
                rad = math.hypot(dx, dy)
                ang = math.degrees(math.atan2(dy, dx))
                if 105.0 <= rad <= 150.0 and 62.0 <= ang <= 118.0:
                    s1x = int(round(cx_ring + rad * math.cos(math.radians(56.0))))
                    s1y = int(round(cy_ring + rad * math.sin(math.radians(56.0))))
                    s2x = int(round(cx_ring + rad * math.cos(math.radians(124.0))))
                    s2y = int(round(cy_ring + rad * math.sin(math.radians(124.0))))
                    i1 = (s1y * w + s1x) * 4
                    i2 = (s2y * w + s2x) * 4
                    i = (y * w + x) * 4
                    t = (ang - 62.0) / 56.0
                    base_r = rgba[i1] * (1.0 - t) + rgba[i2] * t
                    base_g = rgba[i1 + 1] * (1.0 - t) + rgba[i2 + 1] * t
                    base_b = rgba[i1 + 2] * (1.0 - t) + rgba[i2 + 2] * t
                    grain = math.sin(rad * 1.4) * 2.0 + math.sin(ang * 1.2) * 1.8
                    rgba[i] = max(0, min(255, int(round(base_r + grain))))
                    rgba[i + 1] = max(0, min(255, int(round(base_g + grain))))
                    rgba[i + 2] = max(0, min(255, int(round(base_b + grain))))

    floor_y = detect_floor_line_y(w, h, rgba)
    n = w * h

    barrier = bytearray(n)
    mc_arr = bytearray(n)
    sat_arr = [0.0] * n
    dark_navy_plasma = bytearray(n)
    for y in range(floor_y - 3):
        row = y * w
        for x in range(w):
            idx = row + x
            p = idx * 4
            r, g, b = rgba[p], rgba[p + 1], rgba[p + 2]
            mc = r if r >= g and r >= b else (g if g >= b else b)
            mn = r if r <= g and r <= b else (g if g <= b else b)
            mc_arr[idx] = mc
            sat = (mc - mn) / max(1.0, float(mc))
            sat_arr[idx] = sat
            is_navy_smoke = (mc < 48 and (b - r) > 18)
            if is_navy_smoke:
                dark_navy_plasma[idx] = 1
            elif mc >= 58 or (mc >= 15 and sat <= 0.60):
                barrier[idx] = 1

    exterior = bytearray(n)
    q = deque()
    for x in range(w):
        if not barrier[x]:
            exterior[x] = 1; q.append(x)
        bi = (floor_y - 3) * w + x
        if not barrier[bi]:
            exterior[bi] = 1; q.append(bi)
    for y in range(floor_y - 2):
        li = y * w; ri = li + (w - 1)
        if not barrier[li]:
            exterior[li] = 1; q.append(li)
        if not barrier[ri]:
            exterior[ri] = 1; q.append(ri)
    while q:
        cur = q.popleft()
        cx, cy = cur % w, cur // w
        for nxt in (cur - 1 if cx > 0 else -1,
                    cur + 1 if cx + 1 < w else -1,
                    cur - w if cy > 0 else -1,
                    cur + w if cy + 1 < floor_y - 3 else -1):
            if nxt >= 0 and not exterior[nxt] and not barrier[nxt]:
                exterior[nxt] = 1
                q.append(nxt)

    seen_p = bytearray(n)
    for y in range(floor_y - 3):
        row = y * w
        for x in range(w):
            idx = row + x
            if not exterior[idx] and not barrier[idx] and not seen_p[idx]:
                pq = deque([idx]); seen_p[idx] = 1; members = [idx]
                sum_mc = 0; navy_or_black = 0
                while pq:
                    cur = pq.popleft()
                    mcv = mc_arr[cur]; sum_mc += mcv
                    if mcv < 12 or dark_navy_plasma[cur]:
                        navy_or_black += 1
                    cx, cy = cur % w, cur // w
                    for nxt in (cur - 1 if cx > 0 else -1,
                                cur + 1 if cx + 1 < w else -1,
                                cur - w if cy > 0 else -1,
                                cur + w if cy + 1 < floor_y - 3 else -1):
                        if nxt >= 0 and not exterior[nxt] and not barrier[nxt] and not seen_p[nxt]:
                            seen_p[nxt] = 1; pq.append(nxt); members.append(nxt)
                if (sum_mc / max(1, len(members))) < 12.0 or (navy_or_black / max(1, len(members))) > 0.72:
                    for m in members:
                        exterior[m] = 1

    inside_cand = bytearray(n)
    for idx in range(floor_y * w):
        if not exterior[idx] and not dark_navy_plasma[idx]:
            if suppress_tl_flare_solid:
                y_i = idx // w
                x_i = idx % w
                # Smoothly exclude Play Store's outer top-left star flare rays outside the rounded triangle corner
                d_corner = math.hypot(x_i - 180.0, y_i - 128.0)
                if 28.0 < d_corner < 110.0 and x_i < 228 and y_i < 156 and sat_arr[idx] < 0.72:
                    continue
            inside_cand[idx] = 1
    closed_cand = morph_erode(morph_dilate(inside_cand, w, 1, floor_y), w, 1, floor_y)
    erode_rad = 8 if suppress_tl_flare_solid else 5
    opened_core = morph_dilate(morph_erode(closed_cand, w, erode_rad, floor_y), w, erode_rad, floor_y)

    comp_id = [0] * n
    solid_core = bytearray(n)
    cid = 0
    for y in range(floor_y - 3):
        row = y * w
        for x in range(w):
            idx = row + x
            if opened_core[idx] and comp_id[idx] == 0:
                cid += 1
                q2 = deque([idx]); comp_id[idx] = cid; members = [idx]
                while q2:
                    cur = q2.popleft()
                    cx, cy = cur % w, cur // w
                    for nxt in (cur - 1 if cx > 0 else -1,
                                cur + 1 if cx + 1 < w else -1,
                                cur - w if cy > 0 else -1,
                                cur + w if cy + 1 < floor_y - 3 else -1):
                        if nxt >= 0 and opened_core[nxt] and comp_id[nxt] == 0:
                            comp_id[nxt] = cid; q2.append(nxt); members.append(nxt)
                if len(members) >= 900:
                    for m in members:
                        solid_core[m] = 1

    solid_ext = bytearray(n)
    qf = deque()
    for x in range(w):
        if not solid_core[x]:
            solid_ext[x] = 1; qf.append(x)
        bi = (floor_y - 3) * w + x
        if not solid_core[bi]:
            solid_ext[bi] = 1; qf.append(bi)
    for y in range(floor_y - 2):
        li = y * w; ri = li + w - 1
        if not solid_core[li]:
            solid_ext[li] = 1; qf.append(li)
        if not solid_core[ri]:
            solid_ext[ri] = 1; qf.append(ri)
    while qf:
        cur = qf.popleft()
        cx, cy = cur % w, cur // w
        for nxt in (cur - 1 if cx > 0 else -1,
                    cur + 1 if cx + 1 < w else -1,
                    cur - w if cy > 0 else -1,
                    cur + w if cy + 1 < floor_y - 3 else -1):
            if nxt >= 0 and not solid_ext[nxt] and not solid_core[nxt]:
                solid_ext[nxt] = 1; qf.append(nxt)

    solid_final = bytearray(n)
    for idx in range(floor_y * w):
        if not solid_ext[idx]:
            solid_final[idx] = 1

    peel_q = deque()
    for y in range(1, floor_y - 4):
        row = y * w
        for x in range(1, w - 1):
            idx = row + x
            if solid_final[idx]:
                touches_ext = (
                    (not solid_final[idx - 1])
                    or (not solid_final[idx + 1])
                    or (not solid_final[idx - w])
                    or (not solid_final[idx + w])
                )
                if touches_ext:
                    mc = mc_arr[idx]; sat = sat_arr[idx]
                    p = idx * 4
                    is_tl_flare_fog = (
                        suppress_tl_flare_solid
                        and x < 232
                        and y < 142
                        and math.hypot(x - 180, y - 134) > 28
                        and (sat <= 0.45 or rgba[p] < 205)
                    )
                    keep_wall = ((mc >= 88) or (mc >= 20 and sat <= 0.45)) and not is_tl_flare_fog
                    if not keep_wall:
                        solid_final[idx] = 0
                        peel_q.append(idx)
    while peel_q:
        cur = peel_q.popleft()
        cx, cy = cur % w, cur // w
        for nxt in (cur - 1 if cx > 1 else -1,
                    cur + 1 if cx + 2 < w else -1,
                    cur - w if cy > 1 else -1,
                    cur + w if cy + 4 < floor_y else -1):
            if nxt >= 0 and solid_final[nxt]:
                mc = mc_arr[nxt]; sat = sat_arr[nxt]
                nx, ny = nxt % w, nxt // w
                p = nxt * 4
                is_tl_flare_fog = (
                    suppress_tl_flare_solid
                    and nx < 232
                    and ny < 142
                    and math.hypot(nx - 180, ny - 134) > 28
                    and (sat <= 0.45 or rgba[p] < 205)
                )
                keep_wall = ((mc >= 88) or (mc >= 20 and sat <= 0.45)) and not is_tl_flare_fog
                if not keep_wall:
                    solid_final[nxt] = 0
                    peel_q.append(nxt)

    if release_discord_arch:
        seen_v = bytearray(n)
        for y in range(1, floor_y - 4):
            if 155 <= y <= 322:
                continue
            row = y * w
            for x in range(175, 337):
                idx = row + x
                if solid_final[idx] and mc_arr[idx] <= 6 and not seen_v[idx]:
                    vq = deque([idx]); seen_v[idx] = 1; vmem = [idx]
                    while vq:
                        cur = vq.popleft()
                        cx, cy = cur % w, cur // w
                        for nxt in (cur - 1 if cx > 0 else -1,
                                    cur + 1 if cx + 1 < w else -1,
                                    cur - w if cy > 0 else -1,
                                    cur + w if cy + 1 < floor_y - 3 else -1):
                            if nxt >= 0:
                                nx, ny = nxt % w, nxt // w
                                if (ny < 155 or ny > 322) and 168 <= nx <= 344 and solid_final[nxt] and mc_arr[nxt] <= 12 and not seen_v[nxt]:
                                    seen_v[nxt] = 1; vq.append(nxt); vmem.append(nxt)
                    if len(vmem) >= 220:
                        for m in vmem:
                            solid_final[m] = 0

    out = bytearray(n * 4)
    for y in range(h):
        row = y * w
        for x in range(w):
            idx = row + x
            p = idx * 4
            r, g, b = rgba[p], rgba[p + 1], rgba[p + 2]
            if y >= floor_y - 3:
                ur, ug, ub, ua = extract_optical_glow_pixel(r, g, b, cutoff=10.0, peak=150.0)
                if y > int(h * 0.87):
                    ua = int(round(ua * smoothstep(h - 16, int(h * 0.87), y)))
                if min(x, w - 1 - x) < 14:
                    ua = int(round(ua * smoothstep(6, 14, min(x, w - 1 - x))))
                out[p], out[p + 1], out[p + 2], out[p + 3] = ur, ug, ub, ua
            elif solid_final[idx]:
                out[p], out[p + 1], out[p + 2], out[p + 3] = r, g, b, 255
            else:
                ur, ug, ub, ua = extract_optical_glow_pixel(r, g, b, cutoff=15.0, peak=155.0)
                if suppress_tl_flare_solid:
                    d_corner = math.hypot(x - 178.0, y - 126.0)
                    d_fan = math.hypot(x - 146.0, y - 104.0)
                    is_slate_fan = (r < 42 and (b - g) < 42) or (
                        (max(r, g, b) - min(r, g, b)) / max(1.0, float(max(r, g, b))) < 0.45
                    )
                    if d_corner > 24.0 and d_fan < 92.0 and is_slate_fan:
                        # Smooth radial & box-free fade so the glow melts naturally into black without hard seams
                        fan_w = smoothstep(92.0, 42.0, d_fan) * smoothstep(24.0, 44.0, d_corner)
                        fade_fan = 1.0 - fan_w * 0.85
                        ua = int(round(ua * fade_fan))
                        ur = int(round(ur * (1.0 - fan_w)))
                        ug = min(255, int(round(ug * (1.0 - 0.12 * fan_w))))
                        ub = min(255, int(round(ub + (255 - ub) * 0.35 * fan_w)))
                edge_dist = min(x, w - 1 - x, y)
                if edge_dist < 14:
                    ua = int(round(ua * smoothstep(6, 14, edge_dist)))
                out[p], out[p + 1], out[p + 2], out[p + 3] = ur, ug, ub, ua

    resized = lanczos_resize_rgba(bytes(out), w, out_size)
    write_png_rgba(out_path, out_size, out_size, resized)


# ---------------------------------------------------------------------------
# Radial Brushed Gunmetal Chrome & Polar Fractal Plasma Texture Helpers (512px)
# ---------------------------------------------------------------------------

def conic_gunmetal_pixel(x: float, y: float, cx: float, cy: float) -> Tuple[int, int, int]:
    dx = x - cx
    dy = y - cy
    ang = math.atan2(dy, dx)
    rad = math.hypot(dx, dy)
    sheen = 0.5 + 0.5 * math.cos(2.0 * ang + 0.72)
    sheen2 = 0.5 + 0.5 * math.sin(3.0 * ang - 0.40)
    grain = math.sin(rad * 0.72 + math.sin(ang * 4.0) * 1.4) * 0.5 + math.cos(ang * 32.0) * 0.25
    tone = 0.13 + 0.24 * (sheen * 0.72 + sheen2 * 0.28) + 0.04 * grain
    tone = max(0.05, min(0.46, tone))
    r = max(8, min(112, int(round(tone * 172.0 + 4.0))))
    g = max(12, min(145, int(round(tone * 212.0 + 10.0))))
    b = max(18, min(188, int(round(tone * 255.0 + 18.0))))
    return r, g, b


def extract_youtube_polar_plasma() -> Tuple[int, int, List[Tuple[int, int, int, int]]]:
    """
    Unwrap youtube.png's genuine fractal blue plasma flames & crackling tendrils into a polar grid
    [angle_bins=720, radial_bins=80] mapped from outer rim (r=132px@512) to outer edge (r=216px@512).
    """
    w, h, raw = read_rgba_via_convert(os.path.join(ICONS_DIR, "youtube.png"), 512)
    cx, cy = 256.0, 240.0
    a_bins = 720
    r_bins = 80
    polar: List[Tuple[int, int, int, int]] = [(0, 0, 0, 0)] * (a_bins * r_bins)
    r_inner = 132.0
    r_outer = 216.0
    for ai in range(a_bins):
        theta = (ai / float(a_bins)) * (math.pi * 2.0)
        ct = math.cos(theta)
        st = math.sin(theta)
        for ri in range(r_bins):
            t = ri / float(r_bins - 1)
            rad = r_inner + t * (r_outer - r_inner)
            sx = int(round(cx + ct * rad))
            sy = int(round(cy + st * rad))
            if 0 <= sx < w and 0 <= sy < int(h * 0.77):
                i = (sy * w + sx) * 4
                pr, pg, pb, pa = raw[i], raw[i + 1], raw[i + 2], raw[i + 3]
                if pa > 6 and pb > pr + 12:
                    ur = min(pr, int(pg * 0.45))
                    ug = min(255, int(pg * 1.15))
                    ub = min(255, int(pb * 1.12 + 10))
                    # Boost flame energy slightly so even thinner spots feel rich & electric
                    ua = min(255, int(round(pa * 1.25 * smoothstep(1.0, 0.78, t))))
                    polar[ai * r_bins + ri] = (ur, ug, ub, ua)
    return a_bins, r_bins, polar


def build_inward_distance(mask: bytearray, w: int, h: int, max_d: float = 28.0) -> List[float]:
    n = w * h
    dist = [max_d if mask[i] else 0.0 for i in range(n)]
    for y in range(1, h - 1):
        row = y * w
        for x in range(1, w - 1):
            i = row + x
            if dist[i] > 0.0:
                d = dist[i]
                d = min(d, dist[i - 1] + 1.0, dist[i - w] + 1.0, dist[i - w - 1] + 1.414, dist[i - w + 1] + 1.414)
                dist[i] = d
    for y in range(h - 2, 0, -1):
        row = y * w
        for x in range(w - 2, 0, -1):
            i = row + x
            if dist[i] > 0.0:
                d = dist[i]
                d = min(d, dist[i + 1] + 1.0, dist[i + w] + 1.0, dist[i + w + 1] + 1.414, dist[i + w - 1] + 1.414)
                dist[i] = d
    return dist


def build_outward_distance_and_nearest(mask: bytearray, w: int, h: int, max_d: float = 92.0) -> Tuple[List[float], List[int], List[int]]:
    n = w * h
    dist = [0.0 if mask[i] else max_d for i in range(n)]
    nx = [i % w if mask[i] else -1 for i in range(n)]
    ny = [i // w if mask[i] else -1 for i in range(n)]

    for y in range(1, h - 1):
        row = y * w
        for x in range(1, w - 1):
            i = row + x
            if dist[i] > 0.0:
                best = dist[i]
                bx, by = nx[i], ny[i]
                for ni, step in ((i - 1, 1.0), (i - w, 1.0), (i - w - 1, 1.414), (i - w + 1, 1.414)):
                    cand = dist[ni] + step
                    if cand < best:
                        best = cand
                        bx, by = nx[ni], ny[ni]
                dist[i] = best
                nx[i], ny[i] = bx, by

    for y in range(h - 2, 0, -1):
        row = y * w
        for x in range(w - 2, 0, -1):
            i = row + x
            if dist[i] > 0.0:
                best = dist[i]
                bx, by = nx[i], ny[i]
                for ni, step in ((i + 1, 1.0), (i + w, 1.0), (i + w + 1, 1.414), (i + w - 1, 1.414)):
                    cand = dist[ni] + step
                    if cand < best:
                        best = cand
                        bx, by = nx[ni], ny[ni]
                dist[i] = best
                nx[i], ny[i] = bx, by

    return dist, nx, ny


def morph_dilate_circle(mask: bytearray, w: int, rad: float, y_limit: int) -> bytearray:
    n = len(mask)
    out_m = bytearray(n)
    irad = int(math.ceil(rad))
    r2_lim = rad * rad
    offsets = [
        (dx, dy)
        for dy in range(-irad, irad + 1)
        for dx in range(-irad, irad + 1)
        if dx * dx + dy * dy <= r2_lim
    ]
    for y in range(irad, y_limit - irad):
        row = y * w
        for x in range(irad, w - irad):
            if mask[row + x]:
                for dx, dy in offsets:
                    out_m[(y + dy) * w + x + dx] = 1
    return out_m


def smooth_binary_mask(mask: bytearray, s: int, sigma: float = 1.6) -> bytearray:
    rgba = bytearray(s * s * 4)
    for idx, v in enumerate(mask):
        if v:
            p = idx * 4
            rgba[p] = rgba[p + 1] = rgba[p + 2] = rgba[p + 3] = 255
    blurred = gaussian_blur_rgba(bytes(rgba), s, sigma)
    out_m = bytearray(s * s)
    for idx in range(s * s):
        if blurred[idx * 4 + 3] >= 122:
            out_m[idx] = 1
    return out_m


def sculpt_from_obsidian_components(src_path: str, dilate_rad: float = 4.5, erode_rad: int = 0) -> bytearray:
    """Extract clean glowing symbol mask from obsidian_core (filtering out corner lava cracks)."""
    s = 512
    _, _, raw = read_rgba_via_convert(src_path, s)
    mask = bytearray(s * s)
    for idx in range(s * s):
        p = idx * 4
        r, g, b, a = raw[p], raw[p + 1], raw[p + 2], raw[p + 3]
        if a > 80 and r > 135 and r > b * 1.9:
            mask[idx] = 1

    # Keep only large connected symbol components (ignores small corner magma cracks!)
    vis = bytearray(s * s)
    clean_mask = bytearray(s * s)
    for y in range(s):
        for x in range(s):
            idx = y * s + x
            if mask[idx] and not vis[idx]:
                q = deque([idx]); vis[idx] = 1; mem = [idx]
                while q:
                    c = q.popleft()
                    cx, cy = c % s, c // s
                    for nxt in (c - 1 if cx > 0 else -1, c + 1 if cx + 1 < s else -1, c - s if cy > 0 else -1, c + s if cy + 1 < s else -1):
                        if nxt >= 0 and mask[nxt] and not vis[nxt]:
                            vis[nxt] = 1; q.append(nxt); mem.append(nxt)
                if len(mem) >= 3200:
                    for m in mem:
                        clean_mask[m] = 1

    if dilate_rad > 0.0:
        clean_mask = morph_dilate_circle(clean_mask, s, dilate_rad, s)
    if erode_rad > 0:
        clean_mask = morph_erode(clean_mask, s, erode_rad, s)
    clean_mask = smooth_binary_mask(clean_mask, s, sigma=1.8)

    dist = build_inward_distance(clean_mask, s, s, max_d=24.0)
    # Find centroid of mask
    xs = [i % s for i in range(s * s) if clean_mask[i]]
    ys = [i // s for i in range(s * s) if clean_mask[i]]
    cx = (min(xs) + max(xs)) * 0.5 if xs else 256.0
    cy = (min(ys) + max(ys)) * 0.5 if ys else 256.0

    out = bytearray(s * s * 4)
    for y in range(1, s - 1):
        row = y * s
        for x in range(1, s - 1):
            idx = row + x
            d = dist[idx]
            if d <= 0.0:
                continue
            dhdx = (min(12.0, dist[idx + 1]) - min(12.0, dist[idx - 1])) * 0.50
            dhdy = (min(12.0, dist[idx + s]) - min(12.0, dist[idx - s])) * 0.50
            inv = 1.0 / math.sqrt(dhdx * dhdx + dhdy * dhdy + 1.0)
            nx, ny, nz = -dhdx * inv, -dhdy * inv, inv
            diff = max(0.0, nx * -0.58 + ny * -0.62 + nz * 0.52)
            spec = math.pow(max(0.0, nx * -0.35 + ny * -0.40 + nz * 0.85), 16.0)
            cr, cg, cb = conic_gunmetal_pixel(x, y, cx, cy)
            if d <= 2.6:
                rim_t = 0.40 + 0.60 * diff
                r = int(round(12 + 95 * rim_t))
                g = int(round(125 + 115 * rim_t))
                b = 255
            elif d <= 4.5:
                blend = (d - 2.6) / 1.9
                rim_t = 0.40 + 0.60 * diff
                rr, rg, rb = 12 + 95 * rim_t, 125 + 115 * rim_t, 255.0
                gain = 0.72 + 0.55 * diff + 0.70 * spec
                mr = min(255.0, cr * gain + spec * 115)
                mg = min(255.0, cg * gain + spec * 150)
                mb = min(255.0, cb * gain + spec * 185)
                r = int(round(rr * (1.0 - blend) + mr * blend))
                g = int(round(rg * (1.0 - blend) + mg * blend))
                b = int(round(rb * (1.0 - blend) + mb * blend))
            else:
                gain = 0.70 + 0.58 * diff + 0.72 * spec
                r = min(255, int(round(cr * gain + spec * 115)))
                g = min(255, int(round(cg * gain + spec * 150)))
                b = min(255, int(round(cb * gain + spec * 185)))
            p = idx * 4
            out[p], out[p + 1], out[p + 2], out[p + 3] = r, g, b, 255
    return out


def remap_titanium_to_plasma_chrome(src_path: str, extract_circle_radius: Optional[float] = None) -> bytearray:
    """
    Transform a pristine 3D Titanium Liquid icon at 512px into Plasma Chrome:
    shift violet/magenta highlights to electric cobalt/cyan, sharpen dark radial brushed steel contrast,
    and add a vibrant electric-blue neon contour rim.
    """
    s = 512
    _, _, raw = read_rgba_via_convert(src_path, s)
    mask = bytearray(s * s)
    cx, cy = 255.0, 255.0
    for y in range(s):
        row = y * s
        for x in range(s):
            idx = row + x
            p = idx * 4
            a = raw[p + 3]
            if extract_circle_radius is not None:
                if math.hypot(x - cx, y - cy) <= extract_circle_radius and a >= 120:
                    mask[idx] = 1
            else:
                if a >= 110:
                    mask[idx] = 1
    dist = build_inward_distance(mask, s, s, max_d=14.0)

    out = bytearray(s * s * 4)
    for y in range(s):
        row = y * s
        for x in range(s):
            idx = row + x
            if not mask[idx]:
                continue
            p = idx * 4
            r, g, b, a = raw[p], raw[p + 1], raw[p + 2], raw[p + 3]
            if extract_circle_radius is not None:
                edge_a = smoothstep(extract_circle_radius, extract_circle_radius - 2.5, math.hypot(x - cx, y - cy))
                a = min(a, int(round(edge_a * 255.0)))
            d = dist[idx]

            # Convert violet/magenta speculars (r > g) -> electric cobalt & cyan
            if r > g + 6:
                excess = r - g
                r = max(0, int(round(g * 0.72)))
                g = min(255, int(round(g + excess * 0.45)))
                b = min(255, int(round(b + excess * 0.35)))
            # Slightly deepen flat near-black obsidian interiors with subtle brushed chrome micro-sheen
            mc = max(r, g, b)
            if mc < 48:
                cr, cg, cb = conic_gunmetal_pixel(x, y, cx, cy)
                mix = 0.28 * (1.0 - mc / 48.0)
                r = int(round(r * (1.0 - mix) + cr * mix))
                g = int(round(g * (1.0 - mix) + cg * mix))
                b = int(round(b * (1.0 - mix) + cb * mix))
            else:
                # Cool steel white-point & electric cobalt boost
                r = max(0, min(255, int(round(r * 0.88))))
                g = max(0, min(255, int(round(g * 0.98 + 4))))
                b = max(0, min(255, int(round(b * 1.06 + 10))))

            # Electric-blue neon rim along outer silhouette edge
            if 1.0 <= d <= 3.6:
                rim_w = 0.72 * math.exp(-((d - 2.2) ** 2) / 1.4)
                r = int(round(r * (1.0 - rim_w) + 18 * rim_w))
                g = int(round(g * (1.0 - rim_w) + 168 * rim_w))
                b = min(255, int(round(b * (1.0 - rim_w) + 255 * rim_w)))

            out[p], out[p + 1], out[p + 2], out[p + 3] = r, g, b, 255 if a > 200 else a
    return out


def remap_tron_or_obsidian_to_plasma_chrome(src_path: str, source_style: str) -> bytearray:
    """
    Transform a clean unboxed icon from tron_neon or obsidian_core into dark radial-brushed gunmetal chrome
    with blazing electric-blue/cyan neon highlights and crisp neon outer rim.
    """
    s = 512
    _, _, raw = read_rgba_via_convert(src_path, s)
    mask = bytearray(s * s)
    for idx in range(s * s):
        if raw[idx * 4 + 3] >= 100:
            mask[idx] = 1
    dist = build_inward_distance(mask, s, s, max_d=14.0)
    xs = [i % s for i in range(s * s) if mask[i]]
    ys = [i // s for i in range(s * s) if mask[i]]
    cx = (min(xs) + max(xs)) * 0.5 if xs else 256.0
    cy = (min(ys) + max(ys)) * 0.5 if ys else 256.0

    out = bytearray(s * s * 4)
    for y in range(s):
        row = y * s
        for x in range(s):
            idx = row + x
            if not mask[idx]:
                continue
            p = idx * 4
            r, g, b, a = raw[p], raw[p + 1], raw[p + 2], raw[p + 3]
            d = dist[idx]
            cr, cg, cb = conic_gunmetal_pixel(x, y, cx, cy)
            lum = 0.299 * r + 0.587 * g + 0.114 * b

            if r > b + 28 and r > 75:
                # Glowing orange/gold elements (clock hands, ticks, map lava, compass needle, accent stripes) -> blazing cyan-blue!
                t = max(0.0, min(1.0, (lum - 50.0) / 170.0))
                nr = int(round(12 + 195 * (t ** 2.2)))
                ng = int(round(115 + 135 * t))
                nb = 255
            elif source_style == "obsidian":
                # Dark warm obsidian ring/pin -> brushed dark gunmetal chrome
                if lum < 70:
                    mix = 0.55
                    nr = int(round(r * (1.0 - mix) + cr * mix))
                    ng = int(round(g * (1.0 - mix) + cg * mix))
                    nb = int(round(b * (1.0 - mix) + cb * mix + 8))
                else:
                    # Bright metallic bevel speculars
                    nr = max(12, min(230, int(round(lum * 0.78))))
                    ng = max(20, min(245, int(round(lum * 0.94))))
                    nb = max(32, min(255, int(round(lum * 1.10 + 18))))
            else:
                # Smooth blend between brushed dark gunmetal chrome interior and glowing electric-blue neon rim/accents
                sat_cyan = (max(g, b) - r) / max(1.0, float(max(g, b)))
                glow_w = smoothstep(105.0, 200.0, lum) * smoothstep(0.18, 0.72, sat_cyan)
                # Neon glow color
                t = max(0.0, min(1.0, (lum - 85.0) / 165.0))
                gr_c = 12.0 + 185.0 * (t ** 2.0)
                gg_c = 135.0 + 118.0 * t
                gb_c = 255.0
                # Dark radial-brushed gunmetal base
                shade = 0.56 + 0.76 * (lum / 128.0)
                mr = min(225.0, cr * shade)
                mg = min(240.0, cg * shade)
                mb = min(255.0, cb * shade + 8.0)
                nr = int(round(mr * (1.0 - glow_w) + gr_c * glow_w))
                ng = int(round(mg * (1.0 - glow_w) + gg_c * glow_w))
                nb = min(255, int(round(mb * (1.0 - glow_w) + gb_c * glow_w)))

            # Electric-blue neon outer edge rim (covers dark tron border ring cleanly)
            if d <= 4.2:
                rim_w = 0.85 if d <= 2.6 else max(0.0, 1.0 - (d - 2.6) / 1.6) * 0.85
                nr = int(round(nr * (1.0 - rim_w) + 22 * rim_w))
                ng = int(round(ng * (1.0 - rim_w) + 172 * rim_w))
                nb = min(255, int(round(nb * (1.0 - rim_w) + 255 * rim_w)))

            out[p], out[p + 1], out[p + 2], out[p + 3] = nr, ng, nb, 255 if a > 185 else a
    return out


def wrap_plasma_chrome_aura_and_reflection(
    sym_512: bytearray,
    out_path: str,
    seed_key: str,
    yt_polar: Tuple[int, int, List[Tuple[int, int, int, int]]],
    out_size: int = 256,
) -> None:
    """
    Normalize symbol at 512px to ~73% frame proportion centered at (256, 224),
    wrap with youtube.png's genuine distance-warped fractal blue plasma flames, crackling wisps,
    pinpoint cyan sparks, continuous premultiplied additive top-left star glint, and discrete
    vertical electric-blue floor reflection streaks, then Lanczos downsample to 256px.
    """
    w = h = 512
    n = w * h

    # Measure source symbol opaque bounds
    minx, miny, maxx, maxy = w, h, -1, -1
    for y in range(h):
        row = y * w
        for x in range(w):
            if sym_512[(row + x) * 4 + 3] >= 120:
                if x < minx: minx = x
                if x > maxx: maxx = x
                if y < miny: miny = y
                if y > maxy: maxy = y

    norm_sym = bytearray(n * 4)
    bw = max(1, maxx - minx + 1)
    bh = max(1, maxy - miny + 1)
    target_span = w * 0.695
    scale = target_span / float(max(bw, bh))
    cx_src = (minx + maxx) * 0.5
    cy_src = (miny + maxy) * 0.5
    cx_dst = w * 0.50
    cy_dst = h * 0.440

    for y in range(h):
        sy_f = cy_src + (y - cy_dst) / scale
        if not (0.0 <= sy_f < h - 1):
            continue
        for x in range(w):
            sx_f = cx_src + (x - cx_dst) / scale
            if not (0.0 <= sx_f < w - 1):
                continue
            x0i = int(math.floor(sx_f))
            y0i = int(math.floor(sy_f))
            fx = sx_f - x0i
            fy = sy_f - y0i
            i00 = (y0i * w + x0i) * 4
            i10 = i00 + 4
            i01 = ((y0i + 1) * w + x0i) * 4
            i11 = i01 + 4
            w00 = (1.0 - fx) * (1.0 - fy)
            w10 = fx * (1.0 - fy)
            w01 = (1.0 - fx) * fy
            w11 = fx * fy
            a00, a10, a01, a11 = sym_512[i00 + 3], sym_512[i10 + 3], sym_512[i01 + 3], sym_512[i11 + 3]
            aa = a00 * w00 + a10 * w10 + a01 * w01 + a11 * w11
            if aa > 2.0:
                pr = (sym_512[i00] * a00 * w00 + sym_512[i10] * a10 * w10 + sym_512[i01] * a01 * w01 + sym_512[i11] * a11 * w11) / aa
                pg = (sym_512[i00 + 1] * a00 * w00 + sym_512[i10 + 1] * a10 * w10 + sym_512[i01 + 1] * a01 * w01 + sym_512[i11 + 1] * a11 * w11) / aa
                pb = (sym_512[i00 + 2] * a00 * w00 + sym_512[i10 + 2] * a10 * w10 + sym_512[i01 + 2] * a01 * w01 + sym_512[i11 + 2] * a11 * w11) / aa
                di = (y * w + x) * 4
                norm_sym[di] = max(0, min(255, int(round(pr))))
                norm_sym[di + 1] = max(0, min(255, int(round(pg))))
                norm_sym[di + 2] = max(0, min(255, int(round(pb))))
                norm_sym[di + 3] = max(0, min(255, int(round(aa))))

    # Measure normalized mask, perimeter & top-left rim point for star flare
    n_mask = bytearray(n)
    n_minx, n_miny, n_maxx, n_maxy = w, h, -1, -1
    for y in range(1, h - 1):
        row = y * w
        for x in range(1, w - 1):
            if norm_sym[(row + x) * 4 + 3] >= 175:
                n_mask[row + x] = 1
                if x < n_minx: n_minx = x
                if x > n_maxx: n_maxx = x
                if y < n_miny: n_miny = y
                if y > n_maxy: n_maxy = y

    perim_pts: List[Tuple[int, int]] = []
    flare_ax, flare_ay = int(w * 0.25), int(h * 0.18)
    best_tl = 10**9
    for y in range(1, h - 1):
        row = y * w
        for x in range(1, w - 1):
            idx = row + x
            if n_mask[idx]:
                if not n_mask[idx - 1] or not n_mask[idx + 1] or not n_mask[idx - w] or not n_mask[idx + w]:
                    perim_pts.append((x, y))
                    if x <= w * 0.48 and y <= h * 0.44:
                        sc = x + y
                        if sc < best_tl:
                            best_tl = sc
                            flare_ax, flare_ay = x, y

    cx_h = (n_minx + n_maxx) * 0.5
    cy_h = (n_miny + n_maxy) * 0.5

    # Silhouette volumetric blurred halo (cobalt outer + vivid cyan inner)
    halo_src = bytearray(n * 4)
    for idx in range(n):
        a = norm_sym[idx * 4 + 3]
        if a > 20:
            p = idx * 4
            halo_src[p], halo_src[p + 1], halo_src[p + 2], halo_src[p + 3] = 0, 140, 255, a
    blur_outer = gaussian_blur_rgba(bytes(halo_src), w, 18.0)
    blur_inner = gaussian_blur_rgba(bytes(halo_src), w, 6.0)

    # Exact outward Chamfer distance -> wraps youtube.png flames tightly around ANY silhouette with smooth angle + bilinear sampling!
    ext_dist, _, _ = build_outward_distance_and_nearest(n_mask, w, h, max_d=96.0)
    a_bins, r_bins, polar = yt_polar
    seed_int = int(hashlib.sha256(seed_key.encode("utf-8")).hexdigest()[:8], 16)
    rng = random.Random(seed_int)
    rot_offset = rng.uniform(0.0, math.pi * 2.0)
    rot_offset2 = rng.uniform(0.0, math.pi * 2.0)
    bot_cut_y = min(int(h * 0.785), n_maxy + 6)

    def sample_polar_bilinear(a_norm: float, r_norm: float) -> Tuple[float, float, float, float]:
        af = (a_norm % 1.0) * a_bins
        rf = max(0.0, min(r_bins - 1.001, r_norm * (r_bins - 1)))
        a0 = int(af) % a_bins
        a1 = (a0 + 1) % a_bins
        r0 = int(rf)
        r1 = min(r_bins - 1, r0 + 1)
        fa_t = af - math.floor(af)
        fr_t = rf - r0
        p00 = polar[a0 * r_bins + r0]
        p10 = polar[a1 * r_bins + r0]
        p01 = polar[a0 * r_bins + r1]
        p11 = polar[a1 * r_bins + r1]
        w00 = (1.0 - fa_t) * (1.0 - fr_t)
        w10 = fa_t * (1.0 - fr_t)
        w01 = (1.0 - fa_t) * fr_t
        w11 = fa_t * fr_t
        aa = p00[3] * w00 + p10[3] * w10 + p01[3] * w01 + p11[3] * w11
        if aa <= 0.5:
            return 0.0, 0.0, 0.0, 0.0
        pr = (p00[0] * p00[3] * w00 + p10[0] * p10[3] * w10 + p01[0] * p01[3] * w01 + p11[0] * p11[3] * w11) / aa
        pg = (p00[1] * p00[3] * w00 + p10[1] * p10[3] * w10 + p01[1] * p01[3] * w01 + p11[1] * p11[3] * w11) / aa
        pb = (p00[2] * p00[3] * w00 + p10[2] * p10[3] * w10 + p01[2] * p01[3] * w01 + p11[2] * p11[3] * w11) / aa
        return pr, pg, pb, aa

    aura_layer = bytearray(n * 4)
    two_pi = math.pi * 2.0
    for y in range(bot_cut_y):
        edge_y = smoothstep(6.0, 24.0, y) * smoothstep(bot_cut_y, bot_cut_y - 22.0, y)
        if edge_y <= 0.005:
            continue
        row = y * w
        for x in range(w):
            edge_x = smoothstep(6.0, 24.0, min(x, w - 1 - x))
            ew = edge_x * edge_y
            if ew <= 0.005:
                continue
            idx = row + x
            p = idx * 4
            bo_a = blur_outer[p + 3] / 255.0
            bi_a = blur_inner[p + 3] / 255.0
            glow_a = min(1.0, bo_a * 0.86 + bi_a * 0.90)
            gr = int(round(10 * bi_a))
            gg = int(round((88 * bo_a + 188 * bi_a) / max(0.01, bo_a + bi_a))) if (bo_a + bi_a) > 0.01 else 0
            gb = 255

            ed = ext_dist[idx]
            fr = fg = fb = 0.0
            fa = 0.0
            if 0.0 < ed < 82.0:
                ang = math.atan2(y - cy_h, x - cx_h)
                curl = 0.055 * math.sin(ang * 7.0 + ed * 0.09 + rot_offset)
                reach = 58.0 + 15.0 * math.sin(ang * 3.0 + rot_offset) + 9.0 * math.cos(ang * 6.0 + rot_offset2)
                r_norm = ed / max(32.0, reach)
                if r_norm < 1.0:
                    p1 = sample_polar_bilinear((ang + rot_offset) / two_pi + curl, r_norm)
                    p2 = sample_polar_bilinear((ang + rot_offset2) / two_pi - curl * 0.8 + r_norm * 0.04, min(1.0, r_norm * 1.12))
                    fa1 = p1[3] / 255.0
                    fa2 = (p2[3] / 255.0) * 0.52
                    fa = min(1.0, (fa1 + fa2 * (1.0 - fa1 * 0.5)) * 1.12)
                    if fa > 0.01:
                        w2 = fa2 / max(0.01, fa1 + fa2)
                        fr = p1[0] * (1.0 - w2) + p2[0] * w2
                        fg = p1[1] * (1.0 - w2) + p2[1] * w2
                        fb = p1[2] * (1.0 - w2) + p2[2] * w2

            tot_a = min(1.0, (glow_a + fa * (1.0 - glow_a * 0.22)) * ew)
            if tot_a > 0.01:
                wf = fa / max(0.01, glow_a + fa)
                cr_a = gr * (1.0 - wf) + min(fr, fg * 0.38) * wf
                cg_a = gg * (1.0 - wf) + min(220.0, fg * 0.92) * wf
                cb_a = max(gb, fb)
                aura_layer[p] = min(115, int(round(cr_a)))
                aura_layer[p + 1] = min(225, int(round(cg_a)))
                aura_layer[p + 2] = min(255, int(round(cb_a)))
                aura_layer[p + 3] = min(255, int(round(tot_a * 255.0)))

    # Smooth plasma wisps organically (eliminates any angular sampling sharpness before layering crisp tendrils)
    aura_layer = bytearray(gaussian_blur_rgba(bytes(aura_layer), w, 1.35))

    # Wispy crackling fractal lightning tendrils + pinpoint glowing cyan sparks at 512px
    if perim_pts:
        desired_arcs = 18
        sec_pts: List[Optional[Tuple[int, int]]] = [None] * desired_arcs
        for pt in perim_pts:
            ang = math.atan2(pt[1] - cy_h, pt[0] - cx_h)
            if ang < 0.0:
                ang += two_pi
            sec = min(desired_arcs - 1, int((ang / two_pi) * desired_arcs))
            if sec_pts[sec] is None or rng.random() < 0.22:
                sec_pts[sec] = pt
        for pt in sec_pts:
            if pt is None:
                continue
            sx, sy = float(pt[0]), float(pt[1])
            out_ang = math.atan2(sy - cy_h, sx - cx_h)
            arc_len = w * (0.068 + rng.random() * 0.052)
            cx_a, cy_a = sx, sy
            cur_ang = out_ang
            n_segs = 5
            for step in range(n_segs):
                cur_ang += (rng.random() - 0.5) * 1.12
                step_d = arc_len / float(n_segs)
                nx_a = max(18.0, min(w - 18.0, cx_a + math.cos(cur_ang) * step_d))
                ny_a = max(18.0, min(bot_cut_y - 10.0, cy_a + math.sin(cur_ang) * step_d))
                t0 = 1.0 - (step / float(n_segs))
                t1 = 1.0 - ((step + 1) / float(n_segs))
                _draw_wispy_lightning(aura_layer, w, h, cx_a, cy_a, nx_a, ny_a, t0, t1, scale_mul=1.8)
                if step in (1, 2) and rng.random() < 0.55:
                    b_ang = cur_ang + rng.choice([-0.75, 0.75])
                    bx = max(18.0, min(w - 18.0, nx_a + math.cos(b_ang) * (step_d * 1.1)))
                    by = max(18.0, min(bot_cut_y - 10.0, ny_a + math.sin(b_ang) * (step_d * 1.1)))
                    _draw_wispy_lightning(aura_layer, w, h, nx_a, ny_a, bx, by, t1 * 0.85, 0.0, scale_mul=1.6)
                cx_a, cy_a = nx_a, ny_a

        for _ in range(28):
            pt = rng.choice(perim_pts)
            ang = math.atan2(pt[1] - cy_h, pt[0] - cx_h) + (rng.random() - 0.5) * 0.55
            d_out = rng.uniform(10.0, 46.0)
            px = pt[0] + math.cos(ang) * d_out
            py = pt[1] + math.sin(ang) * d_out
            if px < 22 or px > w - 22 or py < 22 or py > bot_cut_y - 10:
                continue
            rad_s = rng.uniform(1.6, 3.0)
            _draw_wispy_filament_point(aura_layer, w, h, px, py, rad_s * 2.1, 0, 170, 255, 140.0)
            _draw_wispy_filament_point(aura_layer, w, h, px, py, rad_s * 0.72, 215, 252, 255, 235.0)

    # Authentic youtube.png discrete vertical electric-blue floor reflection streaks (NO solid slab!)
    refl_layer = bytearray(n * 4)
    ry0 = min(int(h * 0.790), n_maxy + 8)
    refl_bot = int(h * 0.942)  # Fades completely before 484px -> edge=0 at 256px!
    refl_h = max(46.0, float(refl_bot - ry0))
    span_w = max(w * 0.42, float(n_maxx - n_minx))
    rcx = (n_minx + n_maxx) * 0.5

    # Horizontal footprint weight from bottom 28% of symbol so reflections track gaps (e.g. 'nu' / note heads)
    col_footprint = [0.0] * w
    foot_y0 = max(n_miny, n_maxy - int((n_maxy - n_miny) * 0.28))
    for x in range(16, w - 16):
        hits = 0
        for sy in range(foot_y0, n_maxy + 1):
            if norm_sym[(sy * w + x) * 4 + 3] >= 100:
                hits += 1
        raw_w = min(1.0, hits / max(4.0, (n_maxy - foot_y0 + 1) * 0.35))
        col_footprint[x] = 0.25 + 0.75 * raw_w

    peaks = [
        (-0.42, 0.036, 0.62),
        (-0.26, 0.048, 0.88),
        (-0.10, 0.034, 0.74),
        (0.03, 0.052, 0.98),
        (0.19, 0.036, 0.78),
        (0.33, 0.044, 0.84),
        (0.45, 0.030, 0.56),
    ]
    for y in range(ry0 - 3, refl_bot):
        dy = max(0.0, (y - ry0) / refl_h)
        v_fade = smoothstep(1.0, 0.0, dy)
        edge_x_pad = 16
        for x in range(edge_x_pad, w - edge_x_pad):
            dx_norm = abs(x - rcx) / (span_w * 0.58)
            if dx_norm >= 1.15:
                continue
            foot = col_footprint[x]
            line_i = math.exp(-((y - ry0) ** 2) / 5.5) * max(0.0, 1.0 - (dx_norm / 1.05) ** 2)
            streak_i = 0.0
            for pk, pw_frac, ph in peaks:
                px = rcx + span_w * pk
                pw = span_w * pw_frac
                if dy <= ph:
                    s_val = math.exp(-((x - px) ** 2) / (2.0 * pw * pw)) * math.pow(1.0 - dy / ph, 1.35)
                    streak_i = max(streak_i, s_val)
            streak_i *= (0.45 + 0.55 * foot)
            tot = min(1.0, line_i * 0.98 + streak_i * 0.94)
            if tot > 0.015:
                di = (y * w + x) * 4
                # Deep cobalt vertical streaks (#0033BB -> #0099FF) with bright cyan-white top shimmer line
                hot = min(1.0, line_i * 0.95 + streak_i * (1.0 - dy) * 0.65)
                rr = int(round(190 * (line_i ** 2)))
                rg = int(round(60 + 185 * hot))
                rb = min(255, int(round(165 + 90 * min(1.0, tot + hot))))
                ra = min(255, int(round((streak_i * v_fade * 218.0 + line_i * 255.0) * smoothstep(edge_x_pad, edge_x_pad + 12, min(x, w - 1 - x)))))
                if ra > 0:
                    refl_layer[di], refl_layer[di + 1], refl_layer[di + 2], refl_layer[di + 3] = rr, rg, rb, ra

    # Composite layers cleanly: aura -> refl -> norm_sym -> smooth premultiplied-safe optical star flare
    final_px = bytearray(n * 4)

    def blend_over(dst: bytearray, src: bytearray) -> None:
        for idx in range(n):
            p = idx * 4
            sa = src[p + 3]
            if sa == 0:
                continue
            if sa == 255:
                dst[p], dst[p + 1], dst[p + 2], dst[p + 3] = src[p], src[p + 1], src[p + 2], 255
                continue
            da = dst[p + 3]
            if da == 0:
                dst[p], dst[p + 1], dst[p + 2], dst[p + 3] = src[p], src[p + 1], src[p + 2], sa
                continue
            fs = sa / 255.0
            fd = da / 255.0
            oa = fs + fd * (1.0 - fs)
            if oa > 0.001:
                dst[p] = min(255, int(round((src[p] * fs + dst[p] * fd * (1.0 - fs)) / oa)))
                dst[p + 1] = min(255, int(round((src[p + 1] * fs + dst[p + 1] * fd * (1.0 - fs)) / oa)))
                dst[p + 2] = min(255, int(round((src[p + 2] * fs + dst[p + 2] * fd * (1.0 - fs)) / oa)))
                dst[p + 3] = min(255, int(round(oa * 255.0)))

    blend_over(final_px, aura_layer)
    blend_over(final_px, refl_layer)
    blend_over(final_px, norm_sym)

    # Crisp 4-point cyan-white optical star flare anchored cleanly onto top-left rim
    fx = float(max(72, min(int(w * 0.42), flare_ax)))
    fy = float(max(60, min(int(h * 0.36), flare_ay)))
    bloom_r = 56.0
    for y in range(max(12, int(fy - bloom_r)), min(bot_cut_y, int(fy + bloom_r) + 1)):
        for x in range(max(12, int(fx - bloom_r)), min(w - 12, int(fx + bloom_r) + 1)):
            d = math.hypot(x - fx, y - fy)
            if d <= bloom_r:
                t = 1.0 - d / bloom_r
                dx_a = abs(x - fx)
                dy_a = abs(y - fy)
                spike_h = math.exp(-(dy_a ** 2) / 10.0) * max(0.0, 1.0 - dx_a / 52.0)
                spike_v = math.exp(-(dx_a ** 2) / 10.0) * max(0.0, 1.0 - dy_a / 52.0)
                diag1 = abs((x - fx) - (y - fy)) * 0.707
                diag2 = abs((x - fx) + (y - fy)) * 0.707
                spike_d = max(
                    math.exp(-(diag1 ** 2) / 6.5) * max(0.0, 1.0 - diag2 / 30.0),
                    math.exp(-(diag2 ** 2) / 6.5) * max(0.0, 1.0 - diag1 / 30.0),
                )
                intensity = min(1.0, (t ** 2.4) * 0.88 + (spike_h + spike_v) * 0.82 + spike_d * 0.45)
                if intensity > 0.015:
                    p = (y * w + x) * 4
                    sr = min(255.0, 45.0 + 210.0 * (intensity ** 1.7))
                    sg = min(255.0, 185.0 + 70.0 * intensity)
                    sb = 255.0
                    ga = min(1.0, intensity * 0.94)
                    da = final_px[p + 3] / 255.0
                    oa = min(1.0, da + ga * (1.0 - da))
                    if oa > 0.002:
                        # Clean premultiplied additive lighting with continuous alpha transition
                        final_px[p] = min(255, int(round((final_px[p] * da + sr * ga) / oa)))
                        final_px[p + 1] = min(255, int(round((final_px[p + 1] * da + sg * ga) / oa)))
                        final_px[p + 2] = min(255, int(round((final_px[p + 2] * da + sb * ga) / oa)))
                        final_px[p + 3] = min(255, int(round(oa * 255.0)))

    resized = lanczos_resize_rgba(bytes(final_px), w, out_size)
    write_png_rgba(out_path, out_size, out_size, resized)


def _draw_wispy_filament_point(
    buf: bytearray, w: int, h: int, cx: float, cy: float, rad: float, cr: int, cg: int, cb: int, alpha_max: float
) -> None:
    x0 = max(0, int(math.floor(cx - rad - 1)))
    x1 = min(w - 1, int(math.ceil(cx + rad + 1)))
    y0 = max(0, int(math.floor(cy - rad - 1)))
    y1 = min(h - 1, int(math.ceil(cy + rad + 1)))
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            d = math.hypot(x - cx, y - cy)
            if d <= rad:
                g = math.exp(-(d * d) / max(0.25, rad * rad * 0.36))
                add_a = g * alpha_max
                if add_a <= 1.5:
                    continue
                i = (y * w + x) * 4
                oa = buf[i + 3] / 255.0
                fa = add_a / 255.0
                na = min(1.0, oa + fa * (1.0 - oa * 0.35))
                if na > 0.001:
                    w_n = fa / na
                    w_o = 1.0 - w_n * 0.55
                    buf[i] = min(255, int(round(buf[i] * w_o + cr * w_n)))
                    buf[i + 1] = min(255, int(round(buf[i + 1] * w_o + cg * w_n)))
                    buf[i + 2] = min(255, int(round(buf[i + 2] * w_o + cb * w_n)))
                    buf[i + 3] = min(255, int(round(na * 255.0)))


def _draw_wispy_lightning(
    buf: bytearray, w: int, h: int, x0: float, y0: float, x1: float, y1: float, taper0: float, taper1: float, scale_mul: float = 1.0
) -> None:
    dist = max(1.0, math.hypot(x1 - x0, y1 - y0))
    steps = max(3, int(math.ceil(dist * 1.4)))
    for s in range(steps + 1):
        t = s / float(steps)
        px = x0 + (x1 - x0) * t
        py = y0 + (y1 - y0) * t
        fade = taper0 * (1.0 - t) + taper1 * t
        if fade <= 0.02:
            continue
        _draw_wispy_filament_point(buf, w, h, px, py, 2.2 * scale_mul * (0.55 + 0.45 * fade), 0, 125, 255, 115.0 * fade)
        _draw_wispy_filament_point(buf, w, h, px, py, 0.72 * scale_mul * (0.5 + 0.5 * fade), 185, 245, 255, 225.0 * fade)


def run_all() -> None:
    # 1. Re-matte the 6 freshly AI-regenerated icons cleanly (edge=0 & clean top-left playstore glow)
    generated_mapping = {
        "files.png": ("plasma_chrome_files_*.jpg", False, False, False),
        "gmail.png": ("plasma_chrome_gmail_*.jpg", False, False, False),
        "github.png": ("plasma_chrome_github_*.jpg", False, False, False),
        "discord.png": ("plasma_chrome_discord_*.jpg", False, True, False),
        "playstore.png": ("plasma_chrome_playstore_*.jpg", False, False, True),
        "contacts.png": ("plasma_chrome_contacts_*.jpg", True, False, False),
    }
    for out_name, (pattern, repair_txt, rel_disc, sup_tl) in generated_mapping.items():
        matches = sorted(glob.glob(os.path.join(GENERATED_DIR, pattern)))
        assert matches, f"No generated file matching {pattern}"
        src = matches[-1]
        dst = os.path.join(ICONS_DIR, out_name)
        matte_generated_black_bg_icon(
            src,
            dst,
            out_size=256,
            repair_contacts_text=repair_txt,
            release_discord_arch=rel_disc,
            suppress_tl_flare_solid=sup_tl,
        )
        print(f"[AI-MATTED] {out_name}")

    # 2. Extract youtube.png's genuine fractal plasma flame polar texture (gold benchmark)
    yt_polar = extract_youtube_polar_plasma()

    # 3. Rebuild ALL other 17 icons cleanly from pristine, hole-free sources on disk (ZERO damaged legacy pixels!)
    rebuild_plan: Dict[str, Tuple[str, str]] = {
        "nubank.png": ("sculpt_nubank", os.path.join(OBSIDIAN_DIR, "nubank.png")),
        "music.png": ("sculpt_music", os.path.join(OBSIDIAN_DIR, "music.png")),
        "spotify.png": ("titanium_circle", os.path.join(TITANIUM_DIR, "spotify.png")),
        "clock.png": ("obsidian", os.path.join(OBSIDIAN_DIR, "clock.png")),
        "maps.png": ("obsidian", os.path.join(OBSIDIAN_DIR, "maps.png")),
        "whatsapp.png": ("tron", os.path.join(TRON_DIR, "whatsapp.png")),
        "settings.png": ("tron", os.path.join(TRON_DIR, "settings.png")),
        "browser.png": ("tron", os.path.join(TRON_DIR, "browser.png")),
        "messages.png": ("tron", os.path.join(TRON_DIR, "messages.png")),
        "notes.png": ("tron", os.path.join(TRON_DIR, "notes.png")),
        "instagram.png": ("titanium", os.path.join(TITANIUM_DIR, "instagram.png")),
        "camera.png": ("titanium", os.path.join(TITANIUM_DIR, "camera.png")),
        "calculator.png": ("titanium", os.path.join(TITANIUM_DIR, "calculator.png")),
        "calendar.png": ("titanium", os.path.join(TITANIUM_DIR, "calendar.png")),
        "gallery.png": ("titanium", os.path.join(TITANIUM_DIR, "gallery.png")),
        "phone.png": ("titanium", os.path.join(TITANIUM_DIR, "phone.png")),
        "androidide.png": ("titanium", os.path.join(TITANIUM_DIR, "androidide.png")),
    }
    for fname, (mode, src_path) in rebuild_plan.items():
        if mode == "sculpt_nubank":
            sym_512 = sculpt_from_obsidian_components(src_path, dilate_rad=4.8, erode_rad=0)
        elif mode == "sculpt_music":
            sym_512 = sculpt_from_obsidian_components(src_path, dilate_rad=2.5, erode_rad=1)
        elif mode == "titanium_circle":
            sym_512 = remap_titanium_to_plasma_chrome(src_path, extract_circle_radius=143.0)
        elif mode == "titanium":
            sym_512 = remap_titanium_to_plasma_chrome(src_path, extract_circle_radius=None)
        elif mode == "obsidian":
            sym_512 = remap_tron_or_obsidian_to_plasma_chrome(src_path, source_style="obsidian")
        else:
            sym_512 = remap_tron_or_obsidian_to_plasma_chrome(src_path, source_style="tron")

        dst = os.path.join(ICONS_DIR, fname)
        wrap_plasma_chrome_aura_and_reflection(
            sym_512,
            dst,
            seed_key=fname,
            yt_polar=yt_polar,
            out_size=256,
        )
        print(f"[REBUILT+UNIFIED] {fname}")


if __name__ == "__main__":
    run_all()
