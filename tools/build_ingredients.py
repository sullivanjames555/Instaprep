#!/usr/bin/env python3
"""Builds the calorie table the app checks recipes with, from tools/ingredients.txt.

Every USDA id is looked up in the app's own copy of the USDA list, so the numbers are never typed by hand.

    python3 tools/build_ingredients.py           write the file into the app
    python3 tools/build_ingredients.py --check   only check that the app's copy is up to date
"""
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SOURCE = os.path.join(HERE, "ingredients.txt")
ASSETS = os.path.join(HERE, "..", "app", "src", "main", "assets")
OUT = os.path.join(ASSETS, "ingredients.txt")
WEIGHTS = {
    "cup", "tbsp", "tsp", "each", "sm", "lg", "slice", "clove", "stalk", "head", "bunch", "stick", "link", "scoop",
    "packet", "pkg", "can", "bag", "box", "ball", "ear", "leaf", "inch", "sheet", "pouch", "rack",
}
SHARES = {"keep", "bone", "yield"}


def fail(line, why):
    sys.exit(f"tools/ingredients.txt line {line}: {why}")


def build():
    with open(os.path.join(ASSETS, "usda_foods.json"), encoding="utf-8") as f:
        usda = {food[0]: food for food in json.load(f)["foods"]}
    free, foods, seen = [], [], {}
    with open(SOURCE, encoding="utf-8") as f:
        lines = f.read().splitlines()
    for n, raw in enumerate(lines, 1):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        is_free = line.startswith("~")
        parts = [p.strip() for p in line.lstrip("~").split("|")]
        names = [x.strip() for x in parts[0].split(",") if x.strip()]
        for name in names:
            if not re.fullmatch(r"[a-z0-9][a-z0-9 ]*", name):
                fail(n, f"'{name}' should be plain lower-case words")
            if name in seen:
                fail(n, f"'{name}' is already on line {seen[name]}")
            seen[name] = n
        if is_free:
            free += names
            continue
        if len(parts) != 3:
            fail(n, "expected names | numbers | weights")
        ref = parts[1]
        if "/" in ref:
            values = [float(v) for v in ref.split("/")]
            if len(values) != 4:
                fail(n, "expected calories/protein/carbs/fat")
        else:
            food = usda.get(int(ref)) if ref.isdigit() else None
            if food is None:
                fail(n, f"no USDA food {ref}")
            values = [v or 0 for v in food[3:7]]
        weights = {}
        for item in parts[2].split():
            key, _, value = item.partition("=")
            if key not in WEIGHTS | SHARES:
                fail(n, f"unknown weight '{key}'")
            weights[key] = float(value)
            if key in SHARES and not 0 < weights[key] < 1:
                fail(n, f"{key} should be between 0 and 1")
        foods.append("|".join([
            ",".join(names),
            "/".join(f"{v:g}" for v in (round(v, 1) for v in values)),
            " ".join(f"{k}={v:g}" for k, v in weights.items()),
        ]))
    text = "\n".join([
        "# Built by tools/build_ingredients.py from tools/ingredients.txt and USDA FoodData Central. Do not edit.",
        "~" + ",".join(free),
        *foods,
    ]) + "\n"
    return text, len(foods), len(seen)


def main():
    text, foods, names = build()
    if "--check" in sys.argv:
        with open(OUT, encoding="utf-8") as f:
            if f.read() != text:
                sys.exit("ingredients.txt is out of date: run python3 tools/build_ingredients.py")
        print(f"ingredients.txt is up to date: {foods} ingredients, {names} names")
        return
    with open(OUT, "w", encoding="utf-8") as f:
        f.write(text)
    print(f"Wrote {foods} ingredients, {names} names, {os.path.getsize(OUT) // 1024} KB")


if __name__ == "__main__":
    main()
