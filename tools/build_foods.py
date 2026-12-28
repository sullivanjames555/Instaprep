"""
Builds app/src/main/assets/usda_foods.json from USDA FoodData Central SR Legacy (public domain, CC0).

Run by .github/workflows/food-data.yml, which downloads the official CSV zip. Output, per food:
[fdc_id, name, category_index, kcal, protein_g, carbs_g, fat_g, fiber_g, sugar_g, [[portion_label, grams], ...]]
Nutrients are per 100 g; portions are the household measures USDA lists (e.g. "1 medium (3" dia)", 182 g).
"""
import csv, io, json, sys, zipfile

src, out = sys.argv[1], sys.argv[2]
z = zipfile.ZipFile(src)
def table(name):
    path = next(n for n in z.namelist() if n.endswith("/" + name) or n == name)
    return csv.DictReader(io.TextIOWrapper(z.open(path), encoding="utf-8"))

nutrients = {r["id"]: (r["name"], r["unit_name"]) for r in table("nutrient.csv")}
def nid(pred):
    return {k for k, (n, u) in nutrients.items() if pred(n, u)}
want = {
    "kcal": nid(lambda n, u: n == "Energy" and u.upper() == "KCAL"),
    "protein": nid(lambda n, u: n == "Protein"),
    "carbs": nid(lambda n, u: n == "Carbohydrate, by difference"),
    "fat": nid(lambda n, u: n == "Total lipid (fat)"),
    "fiber": nid(lambda n, u: n == "Fiber, total dietary"),
    "sugar": nid(lambda n, u: n.startswith("Sugars, total") or n.startswith("Sugars, Total")),
}
lookup = {i: k for k, ids in want.items() for i in ids}
print({k: sorted(v) for k, v in want.items()})

cats = {r["id"]: r["description"] for r in table("food_category.csv")}
foods = {}
for r in table("food.csv"):
    if r["data_type"] != "sr_legacy_food":
        continue
    cat = cats.get(r["food_category_id"], "Other")
    if cat == "Baby Foods":
        continue
    foods[r["fdc_id"]] = {"name": r["description"], "cat": cat, "n": {}, "p": []}

for r in table("food_nutrient.csv"):
    f = foods.get(r["fdc_id"])
    k = lookup.get(r["nutrient_id"])
    if f is None or k is None or not r["amount"]:
        continue
    f["n"][k] = round(float(r["amount"]), 2)

units = {r["id"]: r["name"] for r in table("measure_unit.csv")}
for r in table("food_portion.csv"):
    f = foods.get(r["fdc_id"])
    if f is None or not r["gram_weight"]:
        continue
    amount = r.get("amount") or "1"
    try:
        a = float(amount)
        amount = ("%g" % a)
    except ValueError:
        pass
    unit = units.get(r.get("measure_unit_id", ""), "")
    unit = "" if unit in ("undetermined", "") else unit
    label = " ".join(x for x in [amount, unit, r.get("modifier") or r.get("portion_description") or ""] if x).strip()
    f["p"].append([label, round(float(r["gram_weight"]), 1)])

cat_list = sorted({f["cat"] for f in foods.values()})
rows = []
for fid, f in foods.items():
    n = f["n"]
    if "kcal" not in n:
        continue
    rows.append([int(fid), f["name"], cat_list.index(f["cat"]), n.get("kcal"), n.get("protein"), n.get("carbs"),
                 n.get("fat"), n.get("fiber"), n.get("sugar"), f["p"]])
rows.sort(key=lambda r: r[1])
data = {"source": "USDA FoodData Central, SR Legacy (April 2018). Public domain (CC0).", "categories": cat_list, "foods": rows}
raw = json.dumps(data, separators=(",", ":"), ensure_ascii=False).encode()
# Plain JSON, not .gz: Android's build tools unpack and rename .gz assets, which breaks opening them by name.
with open(out, "wb") as g:
    g.write(raw)
print(f"{len(rows)} foods, {len(raw)//1024} KB raw")
for r in rows:
    if r[1].startswith("Apples, raw, with skin") or r[1].startswith("Bananas, raw"):
        print(r)
