"""Validate listings.json against App Store Connect limits. Run: python -I check-listings.py"""
import json
import sys
from pathlib import Path

LIMITS = {"name": 30, "subtitle": 30, "keywords": 100, "promo": 170, "description": 4000, "whatsNew": 4000}
data = json.loads((Path(__file__).parent / "listings.json").read_text(encoding="utf-8"))
bad = 0
for loc, f in data["locales"].items():
    for key, limit in LIMITS.items():
        n = len(f[key])
        if n > limit:
            print(f"{loc} {key}: {n} > {limit}")
            bad += 1
    kws = f["keywords"].split(",")
    if any(k != k.strip() or not k for k in kws):
        print(f"{loc} keywords: blank or padded entry")
        bad += 1
    name_words = {w.lower() for w in f["name"].split()}
    dup = [k for k in kws if k.lower() in name_words]
    if dup:
        print(f"{loc} keywords repeat the name: {dup}")
        bad += 1
    if len(f["tagline"]) != 2:
        print(f"{loc} tagline needs two lines")
        bad += 1
print(f"{len(data['locales'])} locales, {bad} problem(s)")
sys.exit(1 if bad else 0)
