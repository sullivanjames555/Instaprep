#!/usr/bin/env python3
"""Builds app/src/main/assets/restaurants.json from tools/restaurants/*.txt.

Each .txt file is one restaurant, copied from the numbers it publishes. Lines look like

    == Section name | main/side/sweet/drink/extra | default portion
    Item name | numbers in the order of "# columns:" | portion (only if it isn't the default)

"<1" and "less than 1 g" count as 0.5, "<5" as 2.5, and "?" means the restaurant doesn't list it.
The script stops if a row has the wrong number of values, a name repeats, or the calories are far
from what the protein, carbs and fat add up to, which is what a copying mistake looks like.
"""
import json, pathlib, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / "tools" / "restaurants"
OUT = ROOT / "app/src/main/assets/restaurants.json"
ORDER = ["tim-hortons", "taco-bell", "mcdonalds", "burger-king", "applebees", "olive-garden"]
KEEP = ["cal", "protein", "carbs", "fat", "fiber", "sugar", "sodium"]
KINDS = {"main", "side", "sweet", "drink", "extra"}


def number(text):
    if text == "?":
        return None
    if text == "<1":
        return 0.5
    if text == "<5":
        return 2.5
    v = float(text.replace(",", ""))
    return int(v) if v == int(v) else v


def read(path):
    head, items, errors = {}, [], []
    section = None
    for n, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        line = line.strip()
        where = f"{path.name}:{n}"
        if not line:
            continue
        if line.startswith("#"):
            key, _, value = line[1:].partition(":")
            head[key.strip()] = value.strip()
        elif line.startswith("=="):
            section = [p.strip() for p in line[2:].split("|")]
            if len(section) != 3 or section[1] not in KINDS:
                errors.append(f"{where}: bad section line")
        else:
            parts = [p.strip() for p in line.split("|")]
            cols, values = head["columns"].split(), parts[1].split()
            if len(cols) != len(values):
                errors.append(f"{where}: {len(values)} values, expected {len(cols)}: {parts[0]}")
                continue
            row = dict(zip(cols, map(number, values)))
            n_ = {k: row.get(k) for k in KEEP}
            made = 4 * (n_["protein"] or 0) + 4 * (n_["carbs"] or 0) + 9 * (n_["fat"] or 0)
            if abs(made - n_["cal"]) > max(35, 0.12 * n_["cal"]):
                errors.append(f"{where}: {parts[0]} lists {n_['cal']} cal but adds up to {made:.0f}")
            items.append([section[0], section[1], parts[0], parts[2] if len(parts) > 2 else section[2],
                          *[n_[k] for k in KEEP]])
    names = [i[2].lower() for i in items]
    errors += [f"{path.name}: \"{x}\" is listed twice" for x in sorted({x for x in names if names.count(x) > 1})]
    return {
        "id": path.stem, "name": head["name"], "aliases": head["aliases"].split(), "region": head["region"],
        "asOf": head["asOf"], "source": head["source"], "url": head["url"], "items": items,
    }, errors


def main():
    files = {p.stem: p for p in SRC.glob("*.txt")}
    ids = [i for i in ORDER if i in files] + sorted(set(files) - set(ORDER))
    out, problems = [], []
    for i in ids:
        r, errors = read(files[i])
        out.append(r)
        problems += errors
        print(f"{r['name']}: {len(r['items'])} items, as of {r['asOf']}")
    if problems:
        sys.exit("\n".join(problems))
    OUT.write_text(json.dumps({"restaurants": out}, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"{OUT.relative_to(ROOT)}: {OUT.stat().st_size:,} bytes, {sum(len(r['items']) for r in out)} items")


if __name__ == "__main__":
    main()
