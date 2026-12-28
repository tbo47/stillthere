#!/usr/bin/env python3
"""Builds the style of the street map, the asset app/src/main/assets/map/bright.json.

    python3 tools/build_map_style.py [--source FILE_OR_URL] [--out FILE]

Run by hand, to take over a newer version of the style; the result is committed. The Gradle
build does not run it.

Takes OpenFreeMap's "Bright" style as it is served (--source, by default its address) and
changes one thing, described in IMPLEMENTATION.md ("Map"):

  The layers that draw shops, restaurants and the like are taken out. The app writes the
  names of its own POIs on the map; the style's would stand beside them a second time, and
  for places the app does not list at all. The transit layer stays: stops and stations are
  not POIs of the app, and their names are landmarks. The app also puts its house numbers
  right below that layer (NUMBERS_BELOW in ui/MapPane.kt), so it has to be there.

The style gets no layer for house numbers. The app writes them itself, from the data it
downloads for the POIs: the tiles carry only one of each number per tile wherever the
addresses do not name their street, which is most of Paris. Should OpenFreeMap's style ever
draw the tiles' numbers, that layer is taken out as well.

Nothing else is touched, and the file is written the way it is served: one line, no spaces.
Only the Python standard library is used.
"""

import argparse
import json
import os
import sys
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
STYLE_URL = "https://tiles.openfreemap.org/styles/bright"
ASSET = os.path.join(ROOT, "app", "src", "main", "assets", "map", "bright.json")

# The layers of the tiles (OpenMapTiles schema) this is about.
POI_SOURCE_LAYER = "poi"
HOUSENUMBER_SOURCE_LAYER = "housenumber"

# Layers on the POI data that stay: bus stops, stations, airports.
KEEP = {"poi_transit"}


def read(source):
    if source.startswith("http://") or source.startswith("https://"):
        request = urllib.request.Request(source, headers={"User-Agent": "StillThere-build"})
        with urllib.request.urlopen(request, timeout=60) as response:
            return response.read().decode("utf-8")
    with open(source, encoding="utf-8") as f:
        return f.read()


def convert(style):
    """Changes the style in place. Returns the ids of the layers taken out."""
    layers = style["layers"]
    missing = KEEP - {l["id"] for l in layers}
    if missing:
        sys.exit(f"The style has no layer {sorted(missing)}: its POI layers have changed, look at them.")
    gone = [l for l in layers if l.get("source-layer") == POI_SOURCE_LAYER and l["id"] not in KEEP]
    if not gone:
        sys.exit(
            "The style has no POI layers to take out. Either it is the app's own asset, which "
            "this script has made before (give it the style as OpenFreeMap serves it), or its "
            "layers have changed: then look at them."
        )
    gone += [l for l in layers if l.get("source-layer") == HOUSENUMBER_SOURCE_LAYER]
    style["layers"] = [l for l in layers if l not in gone]
    return [l["id"] for l in gone]


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--source", default=STYLE_URL, help="the Bright style as OpenFreeMap serves it: a file or an address")
    parser.add_argument("--out", default=ASSET, help="where to write the app's style")
    args = parser.parse_args()

    style = json.loads(read(args.source))
    gone = convert(style)
    with open(args.out, "w", encoding="utf-8") as f:
        f.write(json.dumps(style, separators=(",", ":"), ensure_ascii=False) + "\n")
    print(f"Taken out: {', '.join(gone)}. Kept: {', '.join(sorted(KEEP))}.")
    print(f"Wrote {os.path.relpath(args.out, os.getcwd())} ({len(style['layers'])} layers). Now look at the map.")


if __name__ == "__main__":
    main()
