#!/usr/bin/env python3
"""Build the independent, reproducible barcode indexes shipped as Android assets."""

import argparse
import csv
import gzip
import json
from collections import defaultdict
from pathlib import Path
from urllib.parse import urlparse

PARTITIONS = "0123456789"
ANDEAN_MARKETS = {"en:colombia", "en:peru"}
ADDITIONAL_MARKETS = {"en:chile", "en:mexico"}
LATIN_AMERICAN_PREFIXES = {"740", "741", "742", "743", "744", "745", "746", "750", "759",
                          "770", "771", "773", "775", "777", "778", "779", "780", "784",
                          "785", "786", "789", "790"}
csv.field_size_limit(2_000_000)


def gtin(raw):
    value = raw.strip()
    if len(value) not in (8, 12, 13, 14) or not value.isascii() or not value.isdigit() or not int(value):
        return None
    weighted = sum(int(digit) * (3 if index % 2 == 0 else 1)
                   for index, digit in enumerate(reversed(value[:-1])))
    return value.zfill(14) if (-weighted) % 10 == int(value[-1]) else None


def clean(value, limit=140):
    return " ".join((value or "").split())[:limit]


def numeric(value):
    return int(value) if value and value.isdigit() else 0


def regional(path):
    candidates = {}
    with gzip.open(path, "rt", encoding="utf-8-sig", errors="replace", newline="") as stream:
        for product in csv.DictReader(stream, delimiter="\t"):
            markets = set((product.get("countries_tags") or "").split(","))
            code = product.get("code", "")
            local = "en:ecuador" in markets or (len(code) == 13 and code.startswith("786"))
            near = bool(markets & ANDEAN_MARKETS)
            if not local and not near and not markets & ADDITIONAL_MARKETS:
                continue
            key = gtin(code)
            name = clean(product.get("product_name"))
            if not key or not name or not any(c.isalpha() for c in name):
                continue
            rank = (2 if local else 1 if near else 0, numeric(product.get("unique_scans_n")),
                    numeric(product.get("last_modified_t")))
            if key in candidates and candidates[key][0] >= rank:
                continue
            photo = product.get("image_small_url") or ""
            try:
                url = urlparse(photo)
                if url.scheme != "https" or url.netloc != "images.openfoodfacts.org":
                    photo = ""
            except ValueError:
                photo = ""
            candidates[key] = (rank, (key, name, clean(product.get("brands"), 90),
                                      clean(product.get("quantity"), 56), clean(photo, 300)), local)
    return candidates


def usda(directory):
    packages = {}
    with (directory / "branded_food.csv").open(encoding="utf-8-sig", newline="") as stream:
        for entry in csv.DictReader(stream):
            key = gtin(entry["gtin_upc"])
            if not key or entry["discontinued_date"]:
                continue
            market = entry["market_country"].strip().lower()
            latin = market in {"ecuador", "colombia", "peru", "mexico", "chile", "brazil"} or (
                key[0] == "0" and key[1:4] in LATIN_AMERICAN_PREFIXES
            )
            rank = (latin, entry["modified_date"], entry["available_date"], int(entry["fdc_id"]))
            if key in packages and packages[key][0] >= rank:
                continue
            brand = clean(entry["brand_name"] or entry["brand_owner"], 90)
            packages[key] = (rank, brand, clean(entry["package_weight"], 56))
    by_id = {str(package[0][3]): key for key, package in packages.items()}
    candidates = {}
    with (directory / "food.csv").open(encoding="utf-8-sig", newline="") as stream:
        for food in csv.DictReader(stream):
            key = by_id.get(food["fdc_id"])
            if key is None:
                continue
            name = clean(food["description"])
            if name and any(c.isalpha() for c in name):
                rank, brand, size = packages[key]
                candidates[key] = (rank, (key, name, brand, size, ""), rank[0])
    return candidates


def partition(records):
    grouped = defaultdict(list)
    for row in records:
        grouped[row[0][-1]].append("\t".join(row))
    return {
        digit: gzip.compress(("\n".join(sorted(grouped[digit])) + "\n").encode(), mtime=0)
        for digit in PARTITIONS
    }


def build(candidates, folder, max_codes, max_bytes):
    ranked = sorted(candidates.values(), key=lambda candidate: (candidate[0], candidate[1][0]), reverse=True)
    selected = min(len(ranked), max_codes)
    if not selected:
        raise ValueError(f"No valid barcodes were read for {folder.name}.")
    while True:
        records = partition(candidate[1] for candidate in ranked[:selected])
        size = sum(map(len, records.values()))
        if size <= max_bytes:
            break
        selected = int(selected * max_bytes / size * 0.98)
        if not selected:
            raise ValueError(f"The byte limit is too small for {folder.name}.")
    folder.mkdir(parents=True, exist_ok=True)
    # AAPT expands assets ending in .gz. The .gzip suffix preserves their bytes.
    for digit, data in records.items():
        (folder / f"{digit}.tsv.gzip").write_bytes(data)
    details = {
        "entries": selected,
        "priority_entries": sum(candidate[2] for candidate in ranked[:selected]),
        "compressed_bytes": size,
    }
    print(folder.name, json.dumps(details))
    return details


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--off", type=Path, help="Open Food Facts products .csv.gz (tab-separated)")
    parser.add_argument("--usda", type=Path, help="directory with USDA branded_food.csv and food.csv")
    parser.add_argument("--out", type=Path, default=Path("app/src/main/assets/barcodes"))
    args = parser.parse_args()
    if not args.off and not args.usda:
        parser.error("provide --off, --usda, or both")
    summary_path = args.out / "counts.json"
    summary = json.loads(summary_path.read_text()) if summary_path.exists() else {}
    if args.off:
        summary["regional"] = build(regional(args.off), args.out / "regional", 38_000, 2_100_000)
    if args.usda:
        summary["usda"] = build(usda(args.usda), args.out / "usda", 190_000, 6_400_000)
    summary_path.write_text(json.dumps(summary, indent=2, sort_keys=True) + "\n")


if __name__ == "__main__":
    main()
