#!/usr/bin/env python3
"""Builds the icons of the POI markers, the asset app/src/main/assets/map/poi_icons.json.

    python3 tools/build_poi_icons.py --comaps DIR [--out FILE] [--sheet FILE]

Run by hand, to take over newer icons; the result is committed. The Gradle build does not run
it. DIR is a copy of the CoMaps source code (https://codeberg.org/comaps/comaps), whose map
icons and whose choice of an icon for a tag the app takes over. Both are described in
IMPLEMENTATION.md ("POI icons").

What is read there, all under data/:

  replaced_tags.txt                        tags CoMaps treats as another tag
  mapcss-mapping.csv                       its types, and the tags that make an object one
  styles/default/include/Icons.mapcss      the icon of each type
  styles/default/light/symbols/*.svg       the icons

What is written: for every tag of a kind the app lists as a POI, the name of its icon, and
every icon as plain geometry, so that the app needs no SVG reader:

  - only filled or stroked outlines made of M, L, C, Q and Z with absolute coordinates;
    circles, rectangles, arcs, relative coordinates, transforms and inherited attributes of
    the SVG are worked out here;
  - in a frame where the disc of the marker is the circle of radius 1 around (0, 0), x to the
    right and y down. Most icons are a coloured disc with a white drawing: that disc becomes
    the marker's, and its colour is given apart. The others are a drawing alone, which is
    fitted into the disc.

--sheet writes an SVG picture of all icons as the app draws them, each beside the original, to
look them over after a change. Only the Python standard library is used.
"""

import argparse
import json
import math
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSET = os.path.join(ROOT, "app", "src", "main", "assets", "map", "poi_icons.json")

# The keys whose objects the app can list as POIs: PoiKind.isPoi in the app. Only a rule that
# asks for one of them is of use, because the app looks an icon up by the POI's main tag.
POI_KEYS = (
    "amenity", "shop", "craft", "tourism", "club", "office", "healthcare", "leisure",
    "emergency", "attraction", "military", "xmas:feature",
)

# The zoom the icons are taken at: the closest one, where CoMaps shows every icon it has.
ZOOM = 20

# How much of the marker's disc a drawing without a disc of its own may fill: the circle
# around it has this share of the disc's radius. The drawings on CoMaps' own discs fill about
# as much.
BARE_FILL = 0.8

# Icons that stand for "draw nothing".
NO_ICON = {"none", "zero-icon.svg"}


def fail(message):
    sys.exit("build_poi_icons: " + message)


# ---- Tags -> icon --------------------------------------------------------------------------

def conditions(text):
    """'[amenity=parking][fee?][!name]' -> [('eq', 'amenity', 'parking'), ('set', 'fee'), ('unset', 'name')]"""
    result = []
    for cond in re.findall(r"\[([^\]]*)\]", text):
        cond = cond.strip()
        if "=" in cond:
            key, value = cond.split("=", 1)
            result.append(("eq", key.strip(), value.strip()))
        elif cond.startswith("!"):
            result.append(("unset", cond[1:].rstrip("?").strip()))
        else:
            result.append(("set", cond.rstrip("?").strip()))
    return result


def read_types(path):
    """
    The types of CoMaps: [(name, alternatives)], each alternative a list of conditions on the
    tags of an object. The first alternative is the one the style is written against.
    """
    types = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            row = line.split(";")
            name = row[0]
            if name.startswith(("deprecated", "moved")):
                continue
            if len(row) <= 4:
                # Short form "amenity|restaurant;id;": the name is the tag. A third cell
                # names the type that has replaced this one.
                if len(row) > 2 and row[2].strip():
                    continue
                parts = name.split("|")
                if len(parts) == 1:
                    alternatives = [[("set", parts[0])]]
                elif len(parts) == 2:
                    alternatives = [[("eq", parts[0], parts[1])]]
                else:
                    continue
            else:
                if row[2].strip() == "x":
                    continue
                alternatives = [conditions(a) for a in re.findall(r"((?:\[[^\]]*\])+)", row[1])]
                alternatives = [a for a in alternatives if a]
                if not alternatives:
                    continue
            types.append((name, alternatives))
    return types


def read_style(path):
    """The rules of the style that set an icon, in their order: [(zmin, zmax, conditions, icon)]."""
    with open(path, encoding="utf-8") as f:
        text = re.sub(r"/\*.*?\*/", "", f.read(), flags=re.S)
    rules = []
    for selectors, body in re.findall(r"([^{}]+)\{([^{}]*)\}", text):
        icon = re.search(r"icon-image\s*:\s*([^;}\s]+)", body)
        if not icon:
            continue
        for selector in selectors.split(","):
            selector = selector.strip()
            if not selector:
                continue
            m = re.match(r"^(\w+|\*)\|z(\d*)(-?)(\d*)((?:\[[^\]]*\])*)(::\w+)?$", selector)
            if not m:
                fail("a selector of Icons.mapcss is written in a way this script does not know: " + selector)
            if m.group(6):
                continue  # a second label of the same object
            zmin = int(m.group(2) or 0)
            zmax = int(m.group(4)) if m.group(4) else (99 if m.group(3) else zmin)
            rules.append((zmin, zmax, conditions(m.group(5)), icon.group(1)))
    return rules


def canonical_tags(alternative):
    """The tags a type stands for when the style is matched against it, as CoMaps' compiler has them."""
    tags = {}
    for cond in alternative:
        if cond[0] == "eq":
            tags[cond[1]] = cond[2]
        else:
            tags[cond[1]] = "yes" if cond[0] == "set" else "no"
    return tags


def holds(cond, tags):
    value = tags.get(cond[1])
    if cond[0] == "eq":
        return value == cond[2]
    if cond[0] == "set":
        return value is not None and value != "no"
    return value is None or value == "no"


def icon_of(tags, style):
    """The icon the style gives an object with these tags at the closest zoom: the last rule that applies decides."""
    icon = None
    for zmin, zmax, conds, image in style:
        if zmin <= ZOOM <= zmax and all(holds(c, tags) for c in conds):
            icon = None if image in NO_ICON else image
    return icon


def read_replacements(path):
    """[(old key, old value, new key, new value)]: an object with the old tag is treated as one with the new."""
    result = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.split("#")[0].strip()
            if " : " not in line:
                continue
            old, new = line.split(" : ", 1)
            new = new.split("|")[0].strip()
            if "," in new or "=" not in old or "=" not in new:
                continue  # several tags for one: none of them is about a POI
            ok, ov = old.strip().split("=", 1)
            nk, nv = new.split("=", 1)
            result.append((ok, ov, nk, nv))
    return result


def build_rules(data):
    """
    [(anchor, others, icon)]: an object whose tags meet the condition `anchor`, which is on one
    of POI_KEYS, and all of `others` has this icon.
    """
    types = read_types(os.path.join(data, "mapcss-mapping.csv"))
    style = read_style(os.path.join(data, "styles", "default", "include", "Icons.mapcss"))
    rules = []
    seen = set()

    def add(conds, icon):
        anchor = next((c for c in conds if c[0] in ("eq", "set") and c[1] in POI_KEYS), None)
        if anchor is None:
            return
        others = [c for c in conds if c is not anchor]
        key = (anchor, frozenset(others))
        if key in seen:
            return
        seen.add(key)
        rules.append((anchor, others, icon))

    for name, alternatives in types:
        icon = icon_of(canonical_tags(alternatives[0]), style)
        if icon is None:
            continue
        for alternative in alternatives:
            add(alternative, icon)

    # A tag CoMaps replaces by another gets what the other one gets.
    for ok, ov, nk, nv in read_replacements(os.path.join(data, "replaced_tags.txt")):
        if ok not in POI_KEYS:
            continue
        for anchor, others, icon in list(rules):
            conds = [anchor] + others
            if ("eq", nk, nv) not in conds:
                continue
            add([("eq", ok, ov) if c == ("eq", nk, nv) else c for c in conds], icon)
    return rules


def written(cond):
    """A condition the way the asset has it: 'key=value', 'key' (set and not "no"), '!key' (missing or "no")."""
    if cond[0] == "eq":
        return cond[1] + "=" + cond[2]
    return cond[1] if cond[0] == "set" else "!" + cond[1]


# ---- SVG -> outlines -----------------------------------------------------------------------

NUMBER = re.compile(r"[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?")
IDENTITY = (1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
COLOR_NAMES = {"white": "#ffffff", "black": "#000000", "red": "#ff0000", "gray": "#808080", "grey": "#808080"}
KAPPA = 4 * (math.sqrt(2) - 1) / 3


def multiply(m, n):
    """The transform that applies n first and then m. A transform is (a, b, c, d, e, f) as in SVG's matrix()."""
    return (
        m[0] * n[0] + m[2] * n[1], m[1] * n[0] + m[3] * n[1],
        m[0] * n[2] + m[2] * n[3], m[1] * n[2] + m[3] * n[3],
        m[0] * n[4] + m[2] * n[5] + m[4], m[1] * n[4] + m[3] * n[5] + m[5],
    )


def apply(m, x, y):
    return (m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5])


def parse_transform(text):
    result = IDENTITY
    for name, args in re.findall(r"(\w+)\s*\(([^)]*)\)", text or ""):
        v = [float(n) for n in NUMBER.findall(args)]
        if name == "matrix" and len(v) == 6:
            m = tuple(v)
        elif name == "translate" and v:
            m = (1, 0, 0, 1, v[0], v[1] if len(v) > 1 else 0)
        elif name == "scale" and v:
            m = (v[0], 0, 0, v[1] if len(v) > 1 else v[0], 0, 0)
        elif name == "rotate" and v:
            a = math.radians(v[0])
            m = (math.cos(a), math.sin(a), -math.sin(a), math.cos(a), 0, 0)
            if len(v) == 3:
                m = multiply(multiply((1, 0, 0, 1, v[1], v[2]), m), (1, 0, 0, 1, -v[1], -v[2]))
        elif name == "skewX" and v:
            m = (1, 0, math.tan(math.radians(v[0])), 1, 0, 0)
        elif name == "skewY" and v:
            m = (1, math.tan(math.radians(v[0])), 0, 1, 0, 0)
        else:
            raise ValueError("transform " + name)
        result = multiply(result, m)
    return result


def arc_segments(x1, y1, rx, ry, rotation, large, sweep, x2, y2):
    """An elliptical arc of SVG path data as cubic curves (SVG 1.1, appendix F.6)."""
    if x1 == x2 and y1 == y2:
        return []
    if rx == 0 or ry == 0:
        return [("L", x2, y2)]
    rx, ry = abs(rx), abs(ry)
    phi = math.radians(rotation % 360)
    cp, sp = math.cos(phi), math.sin(phi)
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    x1p, y1p = cp * dx + sp * dy, -sp * dx + cp * dy
    lam = x1p * x1p / (rx * rx) + y1p * y1p / (ry * ry)
    if lam > 1:
        rx, ry = rx * math.sqrt(lam), ry * math.sqrt(lam)
    num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p
    den = rx * rx * y1p * y1p + ry * ry * x1p * x1p
    co = math.sqrt(max(0.0, num / den)) * (1 if large != sweep else -1)
    cxp, cyp = co * rx * y1p / ry, -co * ry * x1p / rx
    cx, cy = cp * cxp - sp * cyp + (x1 + x2) / 2, sp * cxp + cp * cyp + (y1 + y2) / 2

    def angle(ux, uy, vx, vy):
        return math.atan2(ux * vy - uy * vx, ux * vx + uy * vy)

    ux, uy = (x1p - cxp) / rx, (y1p - cyp) / ry
    start = angle(1, 0, ux, uy)
    sweep_angle = angle(ux, uy, (-x1p - cxp) / rx, (-y1p - cyp) / ry)
    if not sweep and sweep_angle > 0:
        sweep_angle -= 2 * math.pi
    elif sweep and sweep_angle < 0:
        sweep_angle += 2 * math.pi
    count = max(1, math.ceil(abs(sweep_angle) / (math.pi / 2) - 1e-9))
    step = sweep_angle / count
    t = 4 / 3 * math.tan(step / 4)

    def point(u, v):
        return (cp * rx * u - sp * ry * v + cx, sp * rx * u + cp * ry * v + cy)

    segments = []
    a = start
    for i in range(count):
        b = a + step
        ca, sa, cb, sb = math.cos(a), math.sin(a), math.cos(b), math.sin(b)
        end = (x2, y2) if i == count - 1 else point(cb, sb)
        segments.append(("C",) + point(ca - t * sa, sa + t * ca) + point(cb + t * sb, sb - t * cb) + end)
        a = b
    return segments


def parse_path(d):
    """SVG path data as segments with absolute coordinates: M, L, C, Q and Z only."""
    out = []
    i, n = 0, len(d)
    cmd = None
    x = y = sx = sy = 0.0
    control = None  # the last control point, for S and T
    previous = ""

    def skip():
        nonlocal i
        while i < n and d[i] in " \t\r\n,":
            i += 1

    def number():
        nonlocal i
        skip()
        m = NUMBER.match(d, i)
        if not m:
            raise ValueError("path data: a number expected at " + d[i:i + 20])
        i = m.end()
        return float(m.group())

    def flag():
        nonlocal i
        skip()
        if i < n and d[i] in "01":
            i += 1
            return d[i - 1] == "1"
        raise ValueError("path data: an arc flag expected at " + d[i:i + 20])

    while True:
        skip()
        if i >= n:
            break
        if d[i].isalpha():
            cmd = d[i]
            i += 1
            if cmd in "Zz":
                out.append(("Z",))
                x, y = sx, sy
                previous = "Z"
                continue
        elif cmd is None or cmd in "Zz":
            raise ValueError("path data: a command expected at " + d[i:i + 20])
        rel = cmd.islower()
        ox, oy = (x, y) if rel else (0.0, 0.0)
        c = cmd.upper()
        if c == "M":
            x, y = ox + number(), oy + number()
            sx, sy = x, y
            out.append(("M", x, y))
            cmd = "l" if rel else "L"  # further pairs are lines
        elif c == "L":
            x, y = ox + number(), oy + number()
            out.append(("L", x, y))
        elif c == "H":
            x = ox + number()
            out.append(("L", x, y))
        elif c == "V":
            y = oy + number()
            out.append(("L", x, y))
        elif c == "C":
            x1, y1, x2, y2 = ox + number(), oy + number(), ox + number(), oy + number()
            x, y = ox + number(), oy + number()
            out.append(("C", x1, y1, x2, y2, x, y))
            control = (x2, y2)
        elif c == "S":
            x1, y1 = (2 * x - control[0], 2 * y - control[1]) if previous in "CS" and control else (x, y)
            x2, y2 = ox + number(), oy + number()
            x, y = ox + number(), oy + number()
            out.append(("C", x1, y1, x2, y2, x, y))
            control = (x2, y2)
        elif c == "Q":
            x1, y1 = ox + number(), oy + number()
            x, y = ox + number(), oy + number()
            out.append(("Q", x1, y1, x, y))
            control = (x1, y1)
        elif c == "T":
            x1, y1 = (2 * x - control[0], 2 * y - control[1]) if previous in "QT" and control else (x, y)
            x, y = ox + number(), oy + number()
            out.append(("Q", x1, y1, x, y))
            control = (x1, y1)
        elif c == "A":
            rx, ry, rotation = number(), number(), number()
            large, sweep = flag(), flag()
            ex, ey = ox + number(), oy + number()
            out.extend(arc_segments(x, y, rx, ry, rotation, large, sweep, ex, ey))
            x, y = ex, ey
        else:
            raise ValueError("path data: command " + cmd)
        previous = c
    return out


def ellipse_segments(cx, cy, rx, ry):
    kx, ky = KAPPA * rx, KAPPA * ry
    return [
        ("M", cx + rx, cy),
        ("C", cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry),
        ("C", cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy),
        ("C", cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry),
        ("C", cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy),
        ("Z",),
    ]


def rect_segments(x, y, w, h, rx, ry):
    if rx <= 0 or ry <= 0:
        return [("M", x, y), ("L", x + w, y), ("L", x + w, y + h), ("L", x, y + h), ("Z",)]
    rx, ry = min(rx, w / 2), min(ry, h / 2)
    kx, ky = rx * (1 - KAPPA), ry * (1 - KAPPA)
    return [
        ("M", x + rx, y),
        ("L", x + w - rx, y), ("C", x + w - kx, y, x + w, y + ky, x + w, y + ry),
        ("L", x + w, y + h - ry), ("C", x + w, y + h - ky, x + w - kx, y + h, x + w - rx, y + h),
        ("L", x + rx, y + h), ("C", x + kx, y + h, x, y + h - ky, x, y + h - ry),
        ("L", x, y + ry), ("C", x, y + ky, x + kx, y, x + rx, y),
        ("Z",),
    ]


def length(value, default=0.0):
    if value is None:
        return default
    m = NUMBER.match(value.strip())
    return float(m.group()) if m else default


def color(value):
    """'#rgb', '#rrggbb' or a name as '#rrggbb'; None for 'none'."""
    v = value.strip().lower()
    if v in ("none", "transparent"):
        return None
    v = COLOR_NAMES.get(v, v)
    if re.fullmatch(r"#[0-9a-f]{3}", v):
        v = "#" + "".join(ch * 2 for ch in v[1:])
    if not re.fullmatch(r"#[0-9a-f]{6}", v):
        raise ValueError("colour " + value)
    return v


# What an element hands down to the elements in it.
INHERITED = ("fill", "fill-opacity", "fill-rule", "stroke", "stroke-opacity", "stroke-width",
             "stroke-linecap", "stroke-linejoin")
DEFAULTS = {"fill": "#000000", "fill-opacity": "1", "fill-rule": "nonzero", "stroke": "none",
            "stroke-opacity": "1", "stroke-width": "1", "stroke-linecap": "butt",
            "stroke-linejoin": "miter"}
SKIPPED = {"defs", "clipPath", "title", "desc", "metadata", "linearGradient", "radialGradient", "style", "mask"}


def read_svg(path):
    """
    The picture as a list of shapes in the SVG's own coordinates, in drawing order. A shape:
    {"segments", "fill", "stroke", "alpha", "width", "cap", "join", "evenodd"}.
    """
    root = ET.parse(path).getroot()
    shapes = []

    def walk(element, inherited, matrix, opacity):
        tag = element.tag.split("}")[-1]
        if tag in SKIPPED:
            return
        attrs = dict(element.attrib)
        for declaration in attrs.pop("style", "").split(";"):
            if ":" in declaration:
                name, value = declaration.split(":", 1)
                attrs[name.strip()] = value.strip()
        state = dict(inherited)
        for name in INHERITED:
            if name in attrs and attrs[name] != "inherit":
                state[name] = attrs[name]
        matrix = multiply(matrix, parse_transform(attrs.get("transform")))
        opacity = opacity * length(attrs.get("opacity"), 1.0)

        if tag in ("svg", "g"):
            for child in element:
                walk(child, state, matrix, opacity)
            return
        if tag == "path":
            segments = parse_path(attrs.get("d", ""))
        elif tag == "circle":
            r = length(attrs.get("r"))
            segments = ellipse_segments(length(attrs.get("cx")), length(attrs.get("cy")), r, r)
        elif tag == "ellipse":
            segments = ellipse_segments(length(attrs.get("cx")), length(attrs.get("cy")),
                                        length(attrs.get("rx")), length(attrs.get("ry")))
        elif tag == "rect":
            rx, ry = attrs.get("rx"), attrs.get("ry")
            rx, ry = length(rx if rx is not None else ry), length(ry if ry is not None else rx)
            segments = rect_segments(length(attrs.get("x")), length(attrs.get("y")),
                                     length(attrs.get("width")), length(attrs.get("height")), rx, ry)
        elif tag in ("polygon", "polyline"):
            v = [float(n) for n in NUMBER.findall(attrs.get("points", ""))]
            points = list(zip(v[0::2], v[1::2]))
            segments = [("M",) + points[0]] + [("L",) + p for p in points[1:]] if points else []
            if tag == "polygon" and segments:
                segments.append(("Z",))
        else:
            raise ValueError("element <" + tag + ">")
        if not segments:
            return

        if "url(" in state["fill"] or "url(" in state["stroke"]:
            raise ValueError("a gradient or pattern")
        fill, stroke = color(state["fill"]), color(state["stroke"])
        width = length(state["stroke-width"], 1.0)
        if width <= 0:
            stroke = None
        fill_alpha = opacity * length(state["fill-opacity"], 1.0)
        stroke_alpha = opacity * length(state["stroke-opacity"], 1.0)
        if fill_alpha <= 0:
            fill = None
        if stroke_alpha <= 0:
            stroke = None
        if fill is None and stroke is None:
            return
        segments = [(s[0],) + tuple(c for i in range(1, len(s), 2) for c in apply(matrix, s[i], s[i + 1]))
                    for s in segments]
        # A line keeps its width under a transform that scales alike in both directions; the
        # others (none among the icons) get the mean.
        scale = math.sqrt(abs(matrix[0] * matrix[3] - matrix[1] * matrix[2]))
        common = {"segments": segments, "width": width * scale, "cap": state["stroke-linecap"],
                  "join": state["stroke-linejoin"], "evenodd": state["fill-rule"] == "evenodd"}
        if fill is not None and stroke is not None and fill_alpha != stroke_alpha:
            shapes.append(dict(common, fill=fill, stroke=None, alpha=fill_alpha))
            shapes.append(dict(common, fill=None, stroke=stroke, alpha=stroke_alpha))
        else:
            shapes.append(dict(common, fill=fill, stroke=stroke, alpha=fill_alpha if fill is not None else stroke_alpha))

    walk(root, DEFAULTS, IDENTITY, 1.0)
    return shapes


def outline_points(shape):
    """Points along the outline of a shape, close enough together to measure it by."""
    points = []
    x = y = 0.0
    for s in shape["segments"]:
        if s[0] in ("M", "L"):
            x, y = s[1], s[2]
            points.append((x, y))
        elif s[0] == "C":
            for k in range(1, 13):
                t = k / 12
                u = 1 - t
                points.append((u * u * u * x + 3 * u * u * t * s[1] + 3 * u * t * t * s[3] + t * t * t * s[5],
                               u * u * u * y + 3 * u * u * t * s[2] + 3 * u * t * t * s[4] + t * t * t * s[6]))
            x, y = s[5], s[6]
        elif s[0] == "Q":
            for k in range(1, 13):
                t = k / 12
                u = 1 - t
                points.append((u * u * x + 2 * u * t * s[1] + t * t * s[3], u * u * y + 2 * u * t * s[2] + t * t * s[4]))
            x, y = s[3], s[4]
    return points


def as_circle(shape):
    """(cx, cy, r) when the shape is a filled circle without a line around it, else None."""
    if shape["fill"] is None or shape["stroke"] is not None:
        return None
    if sum(1 for s in shape["segments"] if s[0] == "M") != 1:
        return None
    points = outline_points(shape)
    if len(points) < 8:
        return None
    xs, ys = [p[0] for p in points], [p[1] for p in points]
    cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
    r = (max(xs) - min(xs) + max(ys) - min(ys)) / 4
    if r <= 0 or any(abs(math.hypot(px - cx, py - cy) - r) > 0.02 * r for px, py in points):
        return None
    return (cx, cy, r)


def fmt(value):
    text = ("%.3f" % value).rstrip("0").rstrip(".")
    return "0" if text in ("-0", "") else text


def convert_icon(path):
    """
    The icon in the frame of the marker's disc: {"disc": colour or absent, "shapes": [...]}.
    A shape: "d" (outline), "fill", "stroke" with "width", "cap", "join", "alpha", "evenodd";
    what is not there is not drawn, or has SVG's default.
    """
    shapes = read_svg(path)
    if not shapes:
        raise ValueError("nothing to draw")

    disc = None
    first = as_circle(shapes[0])
    second = as_circle(shapes[1]) if len(shapes) > 1 else None
    if (first and second and shapes[0]["fill"] == "#ffffff" and shapes[0]["alpha"] < 1
            and shapes[1]["alpha"] == 1 and second[2] < first[2] <= 1.2 * second[2]
            and math.hypot(first[0] - second[0], first[1] - second[1]) < 0.05 * first[2]):
        # A pale ring, then the coloured disc: CoMaps' usual icon. The ring is left out, the
        # marker has one of its own.
        disc = shapes[1]["fill"]
        cx, cy, radius = second
        shapes = shapes[2:]
    else:
        points = []
        for shape in shapes:
            margin = shape["width"] / 2 if shape["stroke"] is not None else 0
            for px, py in outline_points(shape):
                points += [(px - margin, py - margin), (px + margin, py + margin)]
        xs, ys = [p[0] for p in points], [p[1] for p in points]
        cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
        radius = max(math.hypot(px - cx, py - cy) for px, py in points) / BARE_FILL
    if radius <= 0:
        raise ValueError("no size")

    result = []
    for shape in shapes:
        d = []
        for s in shape["segments"]:
            d.append(s[0])
            for i in range(1, len(s), 2):
                d.append(fmt((s[i] - cx) / radius))
                d.append(fmt((s[i + 1] - cy) / radius))
        entry = {"d": " ".join(d)}
        if shape["fill"] is not None:
            entry["fill"] = shape["fill"]
            if shape["evenodd"]:
                entry["evenodd"] = True
        if shape["stroke"] is not None:
            entry["stroke"] = shape["stroke"]
            entry["width"] = float(fmt(shape["width"] / radius))
            if shape["cap"] != "butt":
                entry["cap"] = shape["cap"]
            if shape["join"] != "miter":
                entry["join"] = shape["join"]
        if shape["alpha"] < 1:
            entry["alpha"] = float(fmt(shape["alpha"]))
        result.append(entry)
    icon = {"shapes": result}
    if disc is not None:
        icon = {"disc": disc, "shapes": result}
    return icon


# ---- A picture to look the result over -----------------------------------------------------

def sheet(icons, symbols):
    """All icons as the app draws them (to check, checked, closed), each after CoMaps' original."""
    cell_w, cell_h, columns = 250, 44, 5
    names = sorted(icons)
    rows = (len(names) + columns - 1) // columns
    out = ['<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" font-family="Helvetica" font-size="10">'
           % (columns * cell_w, rows * cell_h),
           '<rect width="100%" height="100%" fill="#f8f4f0"/>']

    def marker(icon, x, y, ring, closed):
        r = 8.5
        parts = ['<circle cx="%g" cy="%g" r="12" fill="#37474f"/>' % (x, y),
                 '<circle cx="%g" cy="%g" r="11" fill="%s"/>' % (x, y, ring)]
        grey = "#9e9e9e"
        disc = icon.get("disc", "#ffffff")
        if closed and disc != "#ffffff":
            disc = grey
        parts.append('<circle cx="%g" cy="%g" r="%g" fill="%s"/>' % (x, y, r, disc))
        parts.append('<g transform="translate(%g %g) scale(%g)">' % (x, y, r))
        for s in icon["shapes"]:
            def shade(c):
                return grey if closed and c != "#ffffff" else c
            attrs = ['d="%s"' % s["d"], 'fill="%s"' % (shade(s["fill"]) if "fill" in s else "none")]
            if s.get("evenodd"):
                attrs.append('fill-rule="evenodd"')
            if "stroke" in s:
                attrs.append('stroke="%s" stroke-width="%g" stroke-linecap="%s" stroke-linejoin="%s"'
                             % (shade(s["stroke"]), s["width"], s.get("cap", "butt"), s.get("join", "miter")))
            if "alpha" in s:
                attrs.append('opacity="%g"' % s["alpha"])
            parts.append("<path %s/>" % " ".join(attrs))
        parts.append("</g>")
        return "".join(parts)

    for index, name in enumerate(names):
        x, y = (index % columns) * cell_w, (index // columns) * cell_h
        with open(os.path.join(symbols, name + ".svg"), encoding="utf-8") as f:
            original = re.sub(r"<\?xml[^>]*\?>|<!DOCTYPE[^>]*>", "", f.read())
        original = re.sub(r"<svg\b", '<svg x="%d" y="%d" ' % (x + 6, y + 10), original, count=1)
        original = re.sub(r'(<svg\b[^>]*?)\swidth="[^"]*"', r'\1 width="24"', original, count=1)
        original = re.sub(r'(<svg\b[^>]*?)\sheight="[^"]*"', r'\1 height="24"', original, count=1)
        out.append(original)
        out.append(marker(icons[name], x + 52, y + 22, "#ffffff", False))
        out.append(marker(icons[name], x + 80, y + 22, "#b2ff59", False))
        out.append(marker(icons[name], x + 108, y + 22, "#bdbdbd", True))
        out.append('<text x="%d" y="%d">%s</text>' % (x + 126, y + 25, name))
    out.append("</svg>")
    return "\n".join(out)


# ---- Main ----------------------------------------------------------------------------------

def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--comaps", required=True, help="a copy of the CoMaps source code")
    parser.add_argument("--out", default=ASSET, help="where to write the asset")
    parser.add_argument("--sheet", help="also write a picture of all icons to this SVG file")
    args = parser.parse_args()

    data = os.path.join(args.comaps, "data")
    symbols = os.path.join(data, "styles", "default", "light", "symbols")
    if not os.path.isdir(symbols):
        fail("no CoMaps source code in " + args.comaps + " (data/styles/default/light/symbols is missing).")

    rules = build_rules(data)
    icons = {}
    problems = []
    for anchor, others, image in rules:
        name = image[:-4] if image.endswith(".svg") else image
        if name in icons:
            continue
        try:
            icons[name] = convert_icon(os.path.join(symbols, image))
        except (OSError, ValueError, ET.ParseError) as e:
            problems.append("%s: %s" % (image, e))
    if problems:
        fail("these icons cannot be converted, the script has to learn how:\n  " + "\n  ".join(problems))
    if len(rules) < 300 or len(icons) < 150:
        fail("only %d rules and %d icons were found: the files of CoMaps are no longer what this script expects."
             % (len(rules), len(icons)))

    try:
        revision = subprocess.run(["git", "-C", args.comaps, "log", "-1", "--format=%H %cs"],
                                  capture_output=True, text=True, check=True).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        revision = "unknown revision"

    def dumps(value):
        return json.dumps(value, ensure_ascii=False, separators=(",", ":"))

    # One icon and one rule a line: a later version shows as a readable change.
    lines = ["{"]
    lines.append('"source":%s,' % dumps("CoMaps, https://codeberg.org/comaps/comaps, " + revision))
    lines.append('"licence":%s,' % dumps(
        "Apache-2.0. Copyright 2020 My.com B.V. (Mail.Ru Group), 2025 Organic Maps Contributors, "
        "2026 CoMaps Contributors. Changed: the icons were converted to outlines by tools/build_poi_icons.py."))
    lines.append('"icons":{')
    names = sorted(icons)
    for i, name in enumerate(names):
        lines.append("%s:%s%s" % (dumps(name), dumps(icons[name]), "," if i < len(names) - 1 else ""))
    lines.append("},")
    lines.append('"rules":[')
    for i, (anchor, others, image) in enumerate(rules):
        rule = {"tag": written(anchor)}
        if others:
            rule["also"] = [written(c) for c in others]
        rule["icon"] = image[:-4] if image.endswith(".svg") else image
        lines.append(dumps(rule) + ("," if i < len(rules) - 1 else ""))
    lines.append("]")
    lines.append("}")
    with open(args.out, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")

    with_disc = sum(1 for icon in icons.values() if "disc" in icon)
    print("%d rules, %d icons (%d with a disc of their own), %d KiB -> %s"
          % (len(rules), len(icons), with_disc, os.path.getsize(args.out) // 1024, args.out))
    if args.sheet:
        with open(args.sheet, "w", encoding="utf-8") as f:
            f.write(sheet(icons, symbols))
        print("picture of all icons -> " + args.sheet)


if __name__ == "__main__":
    main()
