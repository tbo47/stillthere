#!/usr/bin/env python3
"""Builds the style of the street map, the asset app/src/main/assets/map/bright.json.

    python3 tools/build_map_style.py [--source FILE_OR_URL] [--out FILE]

Run by hand, to take over a newer version of the style; the result is committed. The Gradle
build does not run it.

Takes OpenFreeMap's "Bright" style as it is served (--source, by default its address) and
changes two things, described in IMPLEMENTATION.md ("Map"):

  1. The layers that draw shops, restaurants and the like are taken out. The app writes the
     names of its own POIs on the map; the style's would stand beside them a second time, and
     for places the app does not list at all. The transit layer stays: stops and stations are
     not POIs of the app, and their names are landmarks.
  2. A layer for house numbers is put in their place. The tiles have always carried the
     numbers; the style just did not draw them.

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

HOUSENUMBER_ID = "housenumber"


def housenumber_layer(source):
    """
    Small and brownish grey, so that the numbers are there to be read but stand back behind
    the street names and the app's own lettering. From zoom 17, the zoom the app starts at.
    The style's other labels come later in the list and so are placed first: where one of them
    needs the room, the number is left out.
    """
    return {
        "id": HOUSENUMBER_ID,
        "type": "symbol",
        "source": source,
        "source-layer": HOUSENUMBER_SOURCE_LAYER,
        "minzoom": 17,
        "layout": {
            "text-field": ["to-string", ["get", "housenumber"]],
            "text-font": ["Noto Sans Regular"],
            "text-padding": 3,
            "text-size": ["interpolate", ["linear"], ["zoom"], 17, 11, 19, 13],
        },
        "paint": {
            "text-color": "#85705f",
            "text-halo-blur": 0.5,
            "text-halo-color": "#ffffff",
            "text-halo-width": 1,
        },
    }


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
    if any(l.get("source-layer") == HOUSENUMBER_SOURCE_LAYER for l in layers):
        sys.exit(
            "The style already draws house numbers. Either it is the app's own asset, which "
            "this script has made before (give it the style as OpenFreeMap serves it), or "
            "OpenFreeMap has added the numbers itself: then look at their layer and decide "
            "whether this script's is still wanted."
        )
    missing = KEEP - {l["id"] for l in layers}
    if missing:
        sys.exit(f"The style has no layer {sorted(missing)}: its POI layers have changed, look at them.")
    gone = [l for l in layers if l.get("source-layer") == POI_SOURCE_LAYER and l["id"] not in KEEP]
    if not gone:
        sys.exit("The style has no POI layers to take out: its layers have changed, look at them.")
    at = layers.index(gone[0])
    layers[at:at + 1] = [housenumber_layer(gone[0]["source"])]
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
    print(f"Taken out: {', '.join(gone)}. Put in: {HOUSENUMBER_ID}. Kept: {', '.join(sorted(KEEP))}.")
    print(f"Wrote {os.path.relpath(args.out, os.getcwd())} ({len(style['layers'])} layers). Now look at the map.")


if __name__ == "__main__":
    main()
