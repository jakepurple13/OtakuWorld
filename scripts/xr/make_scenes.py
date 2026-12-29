#!/usr/bin/env python3
"""Writes the scene each app shows around itself on an Android XR headset with "Virtual" surroundings.

    python3 scripts/xr/make_scenes.py

Needs only the standard library, and gives the same files every time. The scenes are flat shapes with a color in each
corner and an unlit material, so they need no textures and no lights. Units are metres. The floor is y = 0, the person
stands at the origin and the app is towards -z. Nothing moves, and nothing solid is nearer than 3 m (checked below).
"""

import json
import math
import random
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
NEAREST = 3.0
EYE = (0.0, 1.6, 0.0)
SKY_RADIUS = 120.0


# Colors


def rgb(color):
    """'#rrggbb' as three sRGB values from 0 to 1."""
    return tuple(int(color[i : i + 2], 16) / 255 for i in (1, 3, 5))


def mix(a, b, amount):
    return tuple(x + (y - x) * amount for x, y in zip(a, b))


def dim(color, amount):
    return tuple(x * amount for x in color)


def gradient(stops, at):
    """stops: (position, color) in rising order."""
    for (p0, c0), (p1, c1) in zip(stops, stops[1:]):
        if at <= p1:
            return mix(c0, c1, max(0.0, (at - p0) / (p1 - p0)))
    return stops[-1][1]


def linear(value):
    """glTF corner colors are linear, not sRGB."""
    return value / 12.92 if value <= 0.04045 else ((value + 0.055) / 1.055) ** 2.4


# Shapes


class Scene:
    def __init__(self):
        self.points, self.colors, self.triangles = [], [], []

    def polygon(self, points, colors, floor=False):
        """A flat convex shape. colors: one for all corners, or a list with one for each. Only a floor may be near."""
        if not isinstance(colors, list):
            colors = [colors] * len(points)
        first = len(self.points)
        self.points += points
        self.colors += colors
        for i in range(1, len(points) - 1):
            if not floor:
                check_distance(points[0], points[i], points[i + 1])
            self.triangles.append((first, first + i, first + i + 1))

    def box(self, center, size, color, turn=0.0):
        """Stands on center. Sides are shaded by hand, because nothing lights the scene. turn is in degrees."""
        (cx, y0, cz), (w, h, d) = center, size
        cos, sin = math.cos(math.radians(turn)), math.sin(math.radians(turn))

        def at(x, y, z):
            return cx + x * cos + z * sin, y0 + y, cz - x * sin + z * cos

        w, d = w / 2, d / 2
        ring = [(-w, d), (w, d), (w, -d), (-w, -d)]
        for (x0, z0), (x1, z1), shade in zip(ring, ring[1:] + ring[:1], (0.9, 0.75, 0.6, 0.75)):
            self.polygon([at(x0, 0, z0), at(x1, 0, z1), at(x1, h, z1), at(x0, h, z0)], dim(color, shade))
        self.polygon([at(x, h, z) for x, z in ring], color)

    def cone(self, center, radius, height, color, sides=7):
        x, y, z = center
        ring = [polar(radius, 360 * i / sides) for i in range(sides)]
        for i, (a, b) in enumerate(zip(ring, ring[1:] + ring[:1])):
            shade = dim(color, 0.8 + 0.2 * (i % 2))
            self.polygon([(x + a[0], y, z + a[1]), (x + b[0], y, z + b[1]), (x, y + height, z)], shade)

    def disc(self, radii, y, color_at, floor=False, sides=48, center=(0.0, 0.0)):
        """Flat rings around center. color_at(distance, angle) gives each corner its color."""
        cx, cz = center
        for inner, outer in zip(radii, radii[1:]):
            for i in range(sides):
                corners = [
                    (r, 360 * s / sides) for r, s in ((inner, i), (inner, i + 1), (outer, i + 1), (outer, i))
                ]
                points = [(cx + polar(r, a)[0], y, cz + polar(r, a)[1]) for r, a in corners]
                self.polygon(points, [color_at(r, a) for r, a in corners], floor)

    def dome(self, stops, sides=48, rows=36):
        """A whole ball around the person. stops: (height in degrees, color), from -90 (straight down) to 90."""

        def at(row, side):
            up, around = -90 + 180 * row / rows, 360 * side / sides
            x, z = polar(SKY_RADIUS * math.cos(math.radians(up)), around)
            return (x, SKY_RADIUS * math.sin(math.radians(up)), z), gradient(stops, up)

        for row in range(rows):
            for side in range(sides):
                corners = [at(row, side), at(row, side + 1), at(row + 1, side + 1), at(row + 1, side)]
                self.polygon([p for p, _ in corners], [c for _, c in corners])

    def in_the_sky(self, angle, up, size, color, distance, sides=24):
        """A round shape facing the person, such as the moon. angle, up and size (its radius) are in degrees."""
        radius = distance * math.tan(math.radians(size))
        a, u = math.radians(angle), math.radians(up)
        forward = (math.sin(a) * math.cos(u), math.sin(u), -math.cos(a) * math.cos(u))
        right = (math.cos(a), 0.0, math.sin(a))
        above = (-math.sin(a) * math.sin(u), math.cos(u), math.cos(a) * math.sin(u))
        points = []
        for i in range(sides):
            t = 2 * math.pi * i / sides
            x, y = radius * math.cos(t), radius * math.sin(t)
            points.append(tuple(e + distance * f + x * r + y * b for e, f, r, b in zip(EYE, forward, right, above)))
        self.polygon(points, color)

    def glb(self):
        used = [c for t in self.triangles for c in t]
        points = [tuple(round(v, 4) for v in p) for p in self.points]
        positions = b"".join(struct.pack("<3f", *p) for p in points)
        colors = b"".join(
            struct.pack("<4H", *(round(linear(min(max(v, 0.0), 1.0)) * 65535) for v in c), 65535) for c in self.colors
        )
        indices = b"".join(struct.pack("<I", i) for i in used)
        views, offset = [], 0
        for data, target in ((positions, 34962), (colors, 34962), (indices, 34963)):
            views.append({"buffer": 0, "byteOffset": offset, "byteLength": len(data), "target": target})
            offset += len(data)
        document = {
            "asset": {"version": "2.0", "generator": "OtakuWorld scripts/xr/make_scenes.py"},
            "extensionsUsed": ["KHR_materials_unlit"],
            "scene": 0,
            "scenes": [{"nodes": [0]}],
            "nodes": [{"mesh": 0}],
            "meshes": [
                {"primitives": [{"attributes": {"POSITION": 0, "COLOR_0": 1}, "indices": 2, "material": 0}]}
            ],
            "materials": [
                {
                    "pbrMetallicRoughness": {"metallicFactor": 0},
                    "doubleSided": True,
                    "extensions": {"KHR_materials_unlit": {}},
                }
            ],
            "buffers": [{"byteLength": offset}],
            "bufferViews": views,
            "accessors": [
                {
                    "bufferView": 0,
                    "componentType": 5126,
                    "count": len(points),
                    "type": "VEC3",
                    "min": [min(p[i] for p in points) for i in range(3)],
                    "max": [max(p[i] for p in points) for i in range(3)],
                },
                {
                    "bufferView": 1,
                    "componentType": 5123,
                    "normalized": True,
                    "count": len(points),
                    "type": "VEC4",
                },
                {"bufferView": 2, "componentType": 5125, "count": len(used), "type": "SCALAR"},
            ],
        }
        text = json.dumps(document, separators=(",", ":")).encode()
        text += b" " * (-len(text) % 4)
        binary = positions + colors + indices
        chunks = struct.pack("<I4s", len(text), b"JSON") + text + struct.pack("<I4s", len(binary), b"BIN\0") + binary
        return struct.pack("<4sII", b"glTF", 2, 12 + len(chunks)) + chunks


def polar(radius, degrees):
    """x and z. 0 is straight ahead, 90 to the right."""
    return radius * math.sin(math.radians(degrees)), -radius * math.cos(math.radians(degrees))


def check_distance(a, b, c, steps=12):
    """Fails if a triangle comes nearer to the person's eyes or feet than allowed."""
    for i in range(steps + 1):
        for j in range(steps + 1 - i):
            u, v = i / steps, j / steps
            x, y, z = (p + (q - p) * u + (r - p) * v for p, q, r in zip(a, b, c))
            # The person stands from y = 0 to their eyes.
            if math.hypot(x, y - min(max(y, 0.0), EYE[1]), z) < NEAREST:
                raise ValueError(f"Too near: {x:.1f}, {y:.1f}, {z:.1f}")


# Scenes


def theatre():
    """An empty cinema with the lights down. The person stands between the front and the back seats."""
    scene = Scene()
    wall, ceiling, floor, glow = rgb("#1b2630"), rgb("#161f27"), rgb("#22303b"), rgb("#3b4a55")
    black = rgb("#0d1318")
    seats = [rgb("#5c2f35"), rgb("#4a262d"), rgb("#3a1f26")]
    lamp = rgb("#d9a06a")
    half, front, back, high = 13.0, -17.0, 15.0, 9.0

    # The screen's faint light falls on the floor and fades towards the back.
    def floor_color(x, z):
        near_screen = max(0.0, 1 - math.hypot(x / 1.2, z - front) / 16)
        return mix(dim(floor, 0.62), glow, 0.7 * near_screen**1.5)

    for i in range(26):
        for j in range(32):
            xs = [-half + i, -half + i + 1]
            zs = [front + j, front + j + 1]
            corners = [(xs[0], zs[0]), (xs[1], zs[0]), (xs[1], zs[1]), (xs[0], zs[1])]
            scene.polygon([(x, 0.0, z) for x, z in corners], [floor_color(x, z) for x, z in corners], floor=True)

    low, up = dim(wall, 0.9), dim(black, 0.9)
    scene.polygon([(-half, high, front), (half, high, front), (half, high, back), (-half, high, back)],
                  [ceiling, ceiling, black, black])
    scene.polygon([(-half, 0, front), (half, 0, front), (half, high, front), (-half, high, front)], [low, low, up, up])
    scene.polygon([(-half, 0, back), (half, 0, back), (half, high, back), (-half, high, back)],
                  [dim(low, 0.7), dim(low, 0.7), up, up])
    for x in (-half, half):
        scene.polygon([(x, 0, front), (x, 0, back), (x, high, back), (x, high, front)], [wall, dim(low, 0.7), up, up])
        inside = math.copysign(1, -x)
        for i in range(7):
            z = front + 3 + i * 4.2
            # Padded wall panels, with a small lamp on every second one.
            scene.box((x + inside * 0.15, 0.6, z), (0.3, 5.6, 2.9), mix(wall, black, 0.1 + i * 0.09))
            if i % 2:
                scene.box((x + inside * 0.45, 2.9, z), (0.16, 0.5, 0.3), dim(lamp, 0.75))
                scene.box((x + inside * 0.33, 3.4, z), (0.04, 0.9, 0.6), mix(wall, lamp, 0.22))

    # Stage, screen and curtains.
    scene.box((0, 0, front + 1.0), (18.5, 0.6, 2.0), dim(floor, 0.75))
    scene.polygon([(-7.6, 1.3, front + 0.35), (7.6, 1.3, front + 0.35), (7.6, 7.9, front + 0.35),
                   (-7.6, 7.9, front + 0.35)], black)
    scene.polygon([(-7.3, 1.6, front + 0.5), (7.3, 1.6, front + 0.5), (7.3, 7.6, front + 0.5),
                   (-7.3, 7.6, front + 0.5)], [glow, glow, dim(glow, 0.72), dim(glow, 0.72)])
    for side in (-1, 1):
        for i in range(10):
            x0, x1 = side * (7.8 + i * 0.5), side * (8.3 + i * 0.5)
            z0, z1 = front + 0.6 + 0.35 * (i % 2), front + 0.6 + 0.35 * ((i + 1) % 2)
            tone = seats[2] if i % 2 else mix(seats[1], seats[2], 0.4)
            scene.polygon([(x0, 0.6, z0), (x1, 0.6, z1), (x1, high, z1), (x0, high, z0)],
                          [tone, tone, dim(tone, 0.5), dim(tone, 0.5)])

    # Seats with an aisle in the middle. The back rows go up in steps.
    def row(z, y, tone):
        for i in range(8):
            for side in (-1, 1):
                x = side * (1.5 + i * 1.12)
                scene.box((x, y + 0.12, z), (0.86, 0.38, 0.75), dim(tone, 0.8))
                scene.box((x, y + 0.12, z + 0.42), (0.92, 1.0, 0.2), tone)
                scene.box((x + 0.52, y + 0.12, z + 0.05), (0.1, 0.62, 0.8), dim(tone, 0.55))

    for i in range(5):
        row(-13.3 + i * 1.75, 0.0, mix(seats[0], seats[1], i / 4))
    for i in range(5):
        y = 0.35 * (i + 1)
        z = 4.6 + i * 2.0
        scene.box((0, 0, z + 1.0 if i < 4 else z + 1.4), (2 * half - 0.8, y, 2.0 if i < 4 else 2.8),
                  mix(floor, black, 0.45 + 0.08 * i))
        row(z + 0.9, y, mix(seats[1], dim(seats[2], 0.7), i / 4))
        for x in (-0.75, 0.75):
            scene.box((x, y - 0.2, z - 0.03), (0.3, 0.07, 0.05), dim(lamp, 0.6))
    return scene


def rooftop():
    """A flat roof above a city just after sunset."""
    scene = Scene()
    rng = random.Random(7)
    high_sky, low_sky, sun = rgb("#c9635a"), rgb("#e98a63"), rgb("#ffe0a8")
    far, near, roof, rail = rgb("#9a4a55"), rgb("#5f2f41"), rgb("#3a2230"), rgb("#27151f")
    haze = mix(far, low_sky, 0.35)
    scene.dome([
        (-90, dim(near, 0.5)), (-25, dim(near, 0.8)), (-5, dim(haze, 0.8)), (0, dim(low_sky, 0.8)),
        (8, dim(low_sky, 0.7)), (24, dim(high_sky, 0.56)), (50, mix(dim(high_sky, 0.36), near, 0.5)),
        (90, dim(near, 0.55)),
    ])
    scene.in_the_sky(34, 6.5, 5.6, mix(dim(low_sky, 0.78), sun, 0.25), 116)
    scene.in_the_sky(34, 6.5, 4.0, dim(sun, 0.9), 113)

    # Three rings of buildings that start far below, so there is no gap behind the edge of the roof.
    window = dim(rgb("#ffcf8a"), 0.75)
    for distance, count, tallest, tone, lit in (
        (96, 64, 15, mix(far, low_sky, 0.18), 0), (70, 46, 9, mix(far, near, 0.45), 0), (46, 30, 3.5, near, 0.12),
    ):
        width = 2 * math.pi * distance / count
        for i in range(count):
            angle = 360 * (i + 0.3 * rng.random()) / count
            height = tallest * (0.15 + 0.85 * rng.random())
            x, z = polar(distance + 5 * rng.random(), angle)
            w = width * (0.8 + 0.3 * rng.random())
            color = dim(tone, 0.92 + 0.14 * rng.random())
            scene.box((x, -40, z), (w, 40 + height, w * 0.8), color, turn=-angle)
            # A few lit windows on the front of the nearest buildings.
            sin, cos = math.sin(math.radians(angle)), math.cos(math.radians(angle))
            fx, fz = x - sin * (w * 0.4 + 0.12), z + cos * (w * 0.4 + 0.12)
            for floor in range(5):
                for column in range(4):
                    if rng.random() < lit:
                        side = (column - 1.5) * w / 4.6
                        cx, cz = fx + cos * side, fz + sin * side
                        y = height - 1.9 - floor * 2.1
                        dx, dz = cos * 0.42, sin * 0.42
                        scene.polygon([(cx - dx, y, cz - dz), (cx + dx, y, cz + dz), (cx + dx, y + 1.0, cz + dz),
                                       (cx - dx, y + 1.0, cz - dz)], window)

    # The roof, 20 m wide, with a low wall and a railing around it.
    edge = 10.0
    for i in range(10):
        for j in range(10):
            x, z = -edge + 2 * i, -edge + 2 * j
            corners = [(x, z), (x + 2, z), (x + 2, z + 2), (x, z + 2)]
            tone = [dim(mix(roof, near, 0.3 * max(0.0, -cz / edge)), 0.96 + 0.04 * ((i + j) % 2)) for _, cz in corners]
            scene.polygon([(px, 0.0, pz) for px, pz in corners], tone, floor=True)
    for angle in (0, 90, 180, 270):
        dx, dz = polar(1, angle)
        middle = (dx * (edge + 0.15), dz * (edge + 0.15))
        scene.box((middle[0], -40, middle[1]), (2 * edge + 0.6, 40.35, 0.3), mix(rail, roof, 0.4), turn=-angle)
        for y in (0.72, 1.12):
            scene.box((middle[0], y, middle[1]), (2 * edge + 0.36, 0.08, 0.08), rail, turn=-angle)
        for i in range(21):
            along = -edge + i
            scene.box((middle[0] - dz * along, 0.35, middle[1] + dx * along), (0.07, 0.77, 0.07), rail, turn=-angle)

    # Things on the roof, off to the sides and behind.
    scene.box((7.6, 0, 6.6), (3.6, 2.9, 4.2), mix(roof, near, 0.5))
    scene.box((7.6, 2.9, 6.6), (4.0, 0.2, 4.6), rail)
    scene.box((5.72, 0, 6.6), (0.1, 2.1, 1.0), dim(rail, 0.9))
    scene.box((5.66, 2.3, 6.6), (0.12, 0.2, 0.5), window)
    for x, z in ((-7.6, -5.2), (-7.6, -3.2)):
        scene.box((x, 0, z), (1.3, 1.0, 1.3), mix(roof, near, 0.35))
        scene.box((x, 1.0, z), (0.9, 0.08, 0.9), rail)
    for x in (-8.2, -6.4):
        for z in (4.6, 6.4):
            scene.box((x, 0, z), (0.16, 2.2, 0.16), rail)
    scene.box((-7.3, 2.2, 5.5), (2.4, 0.14, 2.4), rail)
    tank = [polar(1.15, 30 * i) for i in range(12)]
    for i, (a, b) in enumerate(zip(tank, tank[1:] + tank[:1])):
        scene.polygon([(-7.3 + a[0], 2.34, 5.5 + a[1]), (-7.3 + b[0], 2.34, 5.5 + b[1]),
                       (-7.3 + b[0], 4.4, 5.5 + b[1]), (-7.3 + a[0], 4.4, 5.5 + a[1])],
                      mix(roof, near, 0.35 + 0.25 * (i % 2)))
    scene.cone((-7.3, 4.4, 5.5), 1.3, 0.7, mix(rail, roof, 0.5), sides=12)
    return scene


def lake():
    """The shore of a lake among mountains, with the moon up."""
    scene = Scene()
    rng = random.Random(11)
    high_sky, low_sky, moon = rgb("#243b46"), rgb("#2e4a52"), rgb("#f6ecc4")
    mountain, water, shore = rgb("#3f646a"), rgb("#345860"), rgb("#1c3036")
    trees = [rgb("#182a2f"), rgb("#213940")]
    # Above the bar on top of the app, because a bright moon behind it makes it hard to read.
    moon_angle = -14
    scene.dome([
        (-90, dim(shore, 0.6)), (-4, dim(water, 0.7)), (0, low_sky), (14, mix(low_sky, high_sky, 0.6)),
        (40, dim(high_sky, 0.8)), (90, dim(high_sky, 0.55)),
    ])
    for _ in range(90):
        # Few and not tiny: small bright points shimmer when the head moves.
        scene.in_the_sky(360 * rng.random(), 16 + 60 * rng.random() ** 1.4, 0.1 + 0.07 * rng.random(),
                         mix(high_sky, moon, 0.3 + 0.3 * rng.random()), 116, sides=6)
    scene.in_the_sky(moon_angle, 34, 4.6, mix(high_sky, moon, 0.13), 115)
    scene.in_the_sky(moon_angle, 34, 2.7, dim(moon, 0.92), 113)

    # Two rings of mountains with facets, lighter on the side of the moon.
    for distance, count, low, tall, tone in ((108, 26, 9, 27, mix(mountain, low_sky, 0.35)),
                                             (92, 40, 1, 15, mix(mountain, shore, 0.35))):
        ridge = [(360 * (i + 0.35 * rng.random()) / count, low + (tall - low) * rng.random() * (0.45 + 0.55 * (i % 2)))
                 for i in range(count)]
        for i in range(count):
            (a0, h0), (a1, h1) = ridge[i], ridge[(i + 1) % count]
            if a1 < a0:
                a1 += 360
            (x0, z0), (x1, z1) = polar(distance, a0), polar(distance, a1)
            color = dim(tone, 1.0 if h1 > h0 else 0.86)
            foot = mix(color, water, 0.45)
            scene.polygon([(x0, -1, z0), (x1, -1, z1), (x1, h1, z1), (x0, h0, z0)], [foot, foot, color, color])

    # The lake goes all the way around behind the land, so there is water wherever the trees leave a gap.
    def water_color(r, angle):
        toward_moon = max(0.0, math.cos(math.radians(angle - moon_angle))) ** 6
        base = mix(dim(water, 0.62), mix(water, low_sky, 0.4), min(1.0, r / 90))
        return mix(base, moon, 0.1 * toward_moon)

    scene.disc([0, 14, 25, 45, 70, 110], -0.5, water_color, floor=True)
    # The moon's path on the water. Each strip is well above the one below it, or they would flicker into each other.
    for i in range(15):
        r = 17 + i * 4.6
        long = 0.5 + 0.035 * r
        across = (1.0 + 0.05 * r) * (0.55 + 0.75 * rng.random())
        shift = (rng.random() - 0.5) * 0.05 * r
        a = math.radians(moon_angle)
        ahead, side = (math.sin(a), -math.cos(a)), (math.cos(a), math.sin(a))
        cx, cz = ahead[0] * r + side[0] * shift, ahead[1] * r + side[1] * shift
        lift = -0.5 + 0.05 + r * 0.002
        scene.polygon([(cx - side[0] * across, lift, cz - side[1] * across),
                       (cx - ahead[0] * long / 2, lift, cz - ahead[1] * long / 2),
                       (cx + side[0] * across, lift, cz + side[1] * across),
                       (cx + ahead[0] * long / 2, lift, cz + ahead[1] * long / 2)],
                      mix(water, rgb("#d9d5a9"), 0.5 - 0.012 * i))

    # The shore: a bank with an uneven edge, open towards the lake.
    sides = 60
    edge = []
    for i in range(sides):
        ahead = max(0.0, math.cos(math.radians(360 * i / sides - moon_angle * 0.5)))
        edge.append(34 - 24.5 * ahead**0.6 + 1.6 * rng.random())
    for i in range(sides):
        a0, a1 = 360 * i / sides, 360 * (i + 1) / sides
        r0, r1 = edge[i], edge[(i + 1) % sides]
        for inner, outer, c0, c1 in ((0.0, 0.55, 1.12, 1.0), (0.55, 1.0, 1.0, 0.8)):
            p = [polar(r0 * inner, a0), polar(r1 * inner, a1), polar(r1 * outer, a1), polar(r0 * outer, a0)]
            scene.polygon([(x, 0.0, z) for x, z in p],
                          [dim(shore, c0), dim(shore, c0), dim(shore, c1), dim(shore, c1)], floor=True)
        (x0, z0), (x1, z1) = polar(r0, a0), polar(r1, a1)
        (x2, z2), (x3, z3) = polar(r1 + 1.2, a1), polar(r0 + 1.2, a0)
        bank = dim(shore, 0.7)
        scene.polygon([(x0, 0, z0), (x1, 0, z1), (x2, -0.6, z2), (x3, -0.6, z3)], [dim(shore, 0.8)] * 2 + [bank] * 2)

    # Firs behind and to the sides, thicker further back.
    for i in range(150):
        angle = 38 + 284 * rng.random()
        behind = 1 - abs(angle - 180) / 142
        r = 8.5 + 3 * (1 - behind) + 20 * rng.random()
        if r > edge[int(angle / 360 * sides)] - 1:
            continue
        x, z = polar(r, angle)
        height = (3.4 + 4.2 * rng.random()) * (0.75 + 0.35 * r / 28)
        color = dim(trees[i % 2], 0.75 + 0.35 * rng.random())
        scene.box((x, 0, z), (0.24, height * 0.2, 0.24), dim(trees[0], 0.7), turn=angle)
        for part, (start, width) in enumerate(((0.12, 1.0), (0.38, 0.78), (0.62, 0.52))):
            scene.cone((x, height * start, z), height * 0.21 * width, height * (0.38 if part < 2 else 0.4),
                       dim(color, 0.88 + 0.12 * part))
    # Stones at the water.
    for angle, r, size in ((24, 7.4, 0.9), (30, 8.0, 0.55), (-52, 8.0, 0.8), (-58, 7.2, 0.45), (75, 6.4, 0.6)):
        x, z = polar(r, angle)
        scene.cone((x, -0.05, z), size, size * 0.75, mix(shore, mountain, 0.3), sides=6)
    return scene


def main():
    for app, build in (("animeworld", theatre), ("mangaworld", rooftop), ("novelworld", lake)):
        target = ROOT / app / "src/main/assets/xr/surroundings.glb"
        target.parent.mkdir(parents=True, exist_ok=True)
        scene = build()
        target.write_bytes(scene.glb())
        print(f"{target.relative_to(ROOT)}: {target.stat().st_size / 1024:.0f} KB, {len(scene.triangles)} triangles")


if __name__ == "__main__":
    main()
