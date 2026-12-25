#!/usr/bin/env python3
"""Builds the two name-suggestion assets the app bundles.

    python3 tools/build_nsi.py --nsi ARCHIVE_OR_FOLDER --out FOLDER [--borders FILE]

The Gradle build runs this for every build whose name-suggestion-index download has changed
(app/build.gradle.kts, task generateNsi); it can also be run by hand.

Reads the *source* files of name-suggestion-index (data/, features/, config/), so no
`npm install` or NSI build is needed. --nsi is either the zip GitHub serves for a branch
(https://github.com/osmlab/name-suggestion-index/archive/refs/heads/main.zip, read without
unpacking it) or the folder of a checkout. Writes into the --out folder:

  nsi.jsonl      one JSON object per line: a header, then one line per brand/operator entry
  regions.jsonl  one JSON object per line: a header, then one line per region, i.e. the
                 country borders and NSI's own custom areas that the entries above refer to

Both are plain text on purpose: they can be grepped and diffed, and the APK compresses them
anyway. (Do not gzip them: the Android build silently unpacks *.gz assets and renames them.)

The formats are described in IMPLEMENTATION.md ("Name suggestions"). Only the Python standard
library is used. Country borders come from the country-coder project (the same data NSI itself
resolves its location codes with): --borders FILE, or downloaded once into tools/cache/.
"""

import argparse
import datetime
import json
import os
import re
import sys
import urllib.request
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CACHE = os.path.join(ROOT, "tools", "cache")
BORDERS_URL = "https://raw.githubusercontent.com/rapideditor/country-coder/main/src/data/borders.json"

# Trees and category keys that can describe a POI. The app narrows this further at load time
# with its own POI rules, so being generous here only costs asset size.
TREES = ("brands", "operators")
KEYS = {
    "amenity", "shop", "craft", "tourism", "club", "office",
    "healthcare", "leisure", "emergency", "attraction",
}

NAME_LIKE_KEYS = ("name", "alt_name", "official_name", "short_name", "full_name")

# The data comes from a branch that changes every day and nobody looks at the result of a build.
# Far fewer lines than usual (about 29 500 entries and 850 regions in December 2026) means that
# the layout of name-suggestion-index has changed: better no build than an app without brands.
MIN_ENTRIES = 15_000
MIN_REGIONS = 400


def read_json(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


class Checkout:
    """name-suggestion-index as a folder on disk."""

    commit = None

    def __init__(self, path):
        self.root = path

    def files(self, folder, suffix):
        """Paths below [folder] that end with [suffix], relative to the root, with '/'."""
        result = []
        for dirpath, _, filenames in os.walk(os.path.join(self.root, folder)):
            for name in filenames:
                if name.endswith(suffix):
                    relative = os.path.relpath(os.path.join(dirpath, name), self.root)
                    result.append(relative.replace(os.sep, "/"))
        return sorted(result)

    def read_json(self, relative):
        return read_json(os.path.join(self.root, *relative.split("/")))


class Archive:
    """name-suggestion-index as the zip GitHub serves for a branch or a commit.

    Everything is inside one top folder ("name-suggestion-index-main/"), and the comment of the
    zip is the id of the commit it was made from.
    """

    def __init__(self, path):
        self.zip = zipfile.ZipFile(path)
        names = self.zip.namelist()
        self.prefix = names[0].split("/")[0] + "/" if names else ""
        self.names = [n[len(self.prefix):] for n in names if n.startswith(self.prefix)]
        comment = self.zip.comment.decode("ascii", "replace").strip()
        self.commit = comment if re.fullmatch(r"[0-9a-f]{40}", comment) else None

    def files(self, folder, suffix):
        return sorted(n for n in self.names if n.startswith(folder + "/") and n.endswith(suffix))

    def read_json(self, relative):
        return json.loads(self.zip.read(self.prefix + relative).decode("utf-8"))


def open_source(path):
    if os.path.isdir(path):
        return Checkout(path)
    if zipfile.is_zipfile(path):
        return Archive(path)
    sys.exit(f"{path} is neither a folder nor a zip archive")


# --------------------------------------------------------------------------------------------
# NSI entries
# --------------------------------------------------------------------------------------------

def read_categories(nsi):
    """{'brands/amenity/bank': {'properties': ..., 'items': [...], 'templates': [...]}}"""
    categories = {}
    for name in nsi.files("data", ".json"):
        content = nsi.read_json(name)
        path = content["properties"]["path"]
        categories[path] = {
            "properties": content["properties"],
            "items": [i for i in content["items"] if "templateSource" not in i],
            "templates": [i for i in content["items"] if "templateSource" in i],
        }
    return categories


def expand_template(template, categories):
    """Clones the items of another category with some tags replaced (lib/file_tree.ts in NSI).

    Example: brands/amenity/atm has one template that turns every bank into an ATM entry, with
    the bank's brand as operator and without a name.
    """
    source = categories.get(template["templateSource"])
    if source is None:
        sys.exit(f"template refers to unknown category {template['templateSource']}")
    include = [re.compile(p, re.I) for p in template.get("templateInclude", [])]
    exclude = [re.compile(p, re.I) for p in template.get("templateExclude", [])]

    result = []
    for src in source["items"]:
        # An entry somebody has just added has no id until NSI's own build gives it one: no
        # pattern can name it yet.
        src_id = src.get("id", "")
        if include and not any(p.search(src_id) for p in include):
            continue
        if exclude and any(p.search(src_id) for p in exclude):
            continue
        item = json.loads(json.dumps(src))
        item.pop("matchTags", None)
        tags = item["tags"]
        for key, pattern in template["templateTags"].items():
            def substitute(match):
                value = src
                for prop in match.group(1).split(".")[1:]:  # the leading "source" is decoration
                    value = value.get(prop) if isinstance(value, dict) else None
                return value if isinstance(value, str) else ""
            value = re.sub(r"\{(\S+)\}", substitute, pattern) if pattern else ""
            if value:
                tags[key] = value
            else:
                tags.pop(key, None)
                if key in NAME_LIKE_KEYS:
                    for k in [k for k in tags if k.startswith(key + ":")]:
                        del tags[k]
        result.append(item)
    return result


def collect_entries(categories):
    entries = []
    for path in sorted(categories):
        tree, key, value = path.split("/", 2)
        if tree not in TREES or key not in KEYS:
            continue
        category = categories[path]
        items = list(category["items"])
        for template in category["templates"]:
            items.extend(expand_template(template, categories))
        category_preserve = category["properties"].get("preserveTags", [])
        for item in items:
            location = item.get("locationSet", {})
            entry = {
                "n": item["displayName"],
                "k": key,
                "v": value,
                "t": item["tags"],
                "i": location.get("include", []),
            }
            if location.get("exclude"):
                entry["x"] = location["exclude"]
            if item.get("matchNames"):
                entry["m"] = item["matchNames"]
            preserve = sorted(set(category_preserve) | set(item.get("preserveTags", [])))
            if preserve:
                entry["p"] = preserve
            if tree == "operators":
                entry["o"] = 1
            entries.append(entry)
    return entries


# --------------------------------------------------------------------------------------------
# Regions
# --------------------------------------------------------------------------------------------

_STOP_WORDS = {"and", "the", "of", "el", "la", "de"}


def canonical(identifier):
    """country-coder's id normalisation: 'Northern Cyprus' and 'northern-cyprus' are the same."""
    if identifier.lower() in _STOP_WORDS:
        return identifier.upper()
    return re.sub(r"\b(and|the|of|el|la|de)\b|[-_ .,'()&\[\]/]", "", identifier, flags=re.I).upper()


def load_borders(path):
    if path is None:
        path = os.path.join(CACHE, "borders.json")
        if not os.path.exists(path):
            os.makedirs(CACHE, exist_ok=True)
            print(f"downloading {BORDERS_URL}")
            request = urllib.request.Request(BORDERS_URL, headers={"User-Agent": "nsi-asset-builder"})
            with urllib.request.urlopen(request, timeout=60) as response, open(path, "wb") as out:
                out.write(response.read())
    return read_json(path)["features"]


def encode_geometry(geometry):
    """Polygons joined by '|', their rings by '/', each ring as 'lon lat lon lat ...'."""
    polygons = geometry["coordinates"] if geometry["type"] == "MultiPolygon" else [geometry["coordinates"]]
    def number(x):
        return f"{x:.5f}".rstrip("0").rstrip(".")
    return "|".join(
        "/".join(" ".join(f"{number(lon)} {number(lat)}" for lon, lat in ring) for ring in polygon)
        for polygon in polygons
    )


def bbox_of(geometry):
    polygons = geometry["coordinates"] if geometry["type"] == "MultiPolygon" else [geometry["coordinates"]]
    lons = [p[0] for polygon in polygons for ring in polygon for p in ring]
    lats = [p[1] for polygon in polygons for ring in polygon for p in ring]
    return [round(min(lons), 5), round(min(lats), 5), round(max(lons), 5), round(max(lats), 5)]


def build_regions(nsi, borders, used_ids):
    """One region per country-coder leaf feature and per NSI custom feature that is referred to.

    A region lists every location code of [used_ids] that is true inside it: for a point in
    mainland France that is 'fr', '150' (Europe), '001' (world), ... The app then only has to
    find the regions that contain a position and union their codes.
    """
    by_id = {}
    for feature in borders:
        p = feature["properties"]
        names = [p.get("iso1A2"), p.get("iso1A3"), p.get("m49"), p.get("iso1N3"), p.get("wikidata"), p.get("nameEn")]
        for name in names + p.get("aliases", []):
            if name:
                by_id.setdefault(canonical(name), feature)

    codes = sorted(i for i in used_ids if not i.endswith(".geojson"))
    resolved = {}
    for code in codes:
        feature = by_id.get(canonical(code))
        if feature is None:
            print(f"warning: location code '{code}' is unknown to country-coder, it will never match")
        else:
            resolved[code] = feature["properties"]["wikidata"]

    regions = []
    for feature in borders:
        if not feature.get("geometry"):
            continue  # a group such as "EU" or "150": it only exists through its members
        p = feature["properties"]
        parents = set(p.get("groups", []))
        if p.get("country"):
            parents.add(p["country"])
        parents.add("001")
        member_of = {p["wikidata"]}
        for parent in parents:
            parent_feature = by_id.get(canonical(parent))
            if parent_feature is not None:
                member_of.add(parent_feature["properties"]["wikidata"])
        ids = [code for code in codes if resolved.get(code) in member_of]
        country = (p.get("country") or p.get("iso1A2") or "").lower()
        regions.append({
            "ids": ids,
            "cc": country,
            "name": p["nameEn"],
            "b": bbox_of(feature["geometry"]),
            "g": encode_geometry(feature["geometry"]),
        })

    custom = {name.rsplit("/", 1)[-1].lower(): name for name in nsi.files("features", ".geojson")}
    for identifier in sorted(i for i in used_ids if i.endswith(".geojson")):
        path = custom.get(identifier)
        if path is None:
            print(f"warning: custom feature '{identifier}' not found, it will never match")
            continue
        geometry = nsi.read_json(path)["geometry"]
        regions.append({
            "ids": [identifier],
            "b": bbox_of(geometry),
            "g": encode_geometry(geometry),
        })
    return regions


# --------------------------------------------------------------------------------------------

def write_lines(path, header, objects):
    """Writes beside [path] first, so that a run that fails leaves the previous file alone."""
    with open(path + ".part", "w", encoding="utf-8", newline="\n") as out:
        for obj in [header] + objects:
            out.write(json.dumps(obj, ensure_ascii=False, separators=(",", ":")))
            out.write("\n")
    print(f"{os.path.basename(path)}: {len(objects)} lines, {os.path.getsize(path + '.part') // 1024} KiB")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--nsi", required=True,
                        help="name-suggestion-index: GitHub's zip of a branch, or the folder of a checkout")
    parser.add_argument("--out", required=True,
                        help="folder to write nsi.jsonl and regions.jsonl into")
    parser.add_argument("--borders", default=None,
                        help="path of country-coder's borders.json (downloaded if not given)")
    args = parser.parse_args()

    nsi = open_source(args.nsi)
    categories = read_categories(nsi)
    entries = collect_entries(categories)
    version = nsi.read_json("package.json")["version"]
    match_groups = nsi.read_json("config/matchGroups.json")["matchGroups"]
    stamp = {"format": 1, "nsiVersion": version}
    if nsi.commit:
        stamp["commit"] = nsi.commit
    stamp["generated"] = datetime.date.today().isoformat()

    used_ids = set()
    for entry in entries:
        for identifier in entry["i"] + entry.get("x", []):
            if isinstance(identifier, str):
                used_ids.add(identifier)

    regions = build_regions(nsi, load_borders(args.borders), used_ids)

    if len(entries) < MIN_ENTRIES or len(regions) < MIN_REGIONS:
        sys.exit(f"error: only {len(entries)} entries and {len(regions)} regions came out of {args.nsi}, "
                 f"at least {MIN_ENTRIES} and {MIN_REGIONS} are expected. Has the layout of "
                 "name-suggestion-index changed? Nothing was written.")

    os.makedirs(args.out, exist_ok=True)
    outputs = [os.path.join(args.out, "nsi.jsonl"), os.path.join(args.out, "regions.jsonl")]
    print(f"name-suggestion-index {version}" + (f", commit {nsi.commit[:10]}" if nsi.commit else ""))
    write_lines(outputs[0], {**stamp, "matchGroups": match_groups}, entries)
    write_lines(outputs[1], stamp, regions)
    for path in outputs:
        os.replace(path + ".part", path)


if __name__ == "__main__":
    main()
