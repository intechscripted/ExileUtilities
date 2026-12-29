"""Refresh src/main/resources/exiles-items.json from the public MineBounds wiki.

Reads a handful of pages (the item index, the crafting and mine bomb tables, and the merchants), then
matches each item to an icon in the server's own resource pack. No images are copied: the mod draws the
icons that the server already sends to the game.

    python tools/update_items.py --pack <a file from the game's "downloads" folder>
"""
import argparse
from html import unescape
import json
from pathlib import Path
import re
import time
import urllib.request
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "src/main/resources/exiles-items.json"
SITE = "https://minebounds.com"
MERCHANTS = {"c_136": "C-136", "hela": "Hela", "oldur": "Ol'dur", "jasper": "Jasper", "ruth": "Ruth", "bjorn": "Bjorn",
             "boomer": "Boomer"}
# Bjorn turns a finished plating into its Masterwork version for gems only.
MASTERWORK = {10: 1000, 30: 2200, 50: 4400, 70: 12800, 90: 40000, 110: 130000}
# Icons whose name in the resource pack has nothing to do with the item's id.
MODELS = {
    "arrow": "minecraft:arrow", "tutorial_arrow": "minecraft:arrow", "chicken": "minecraft:cooked_chicken",
    "raw_chicken": "minecraft:chicken", "sweet_berries": "minecraft:sweet_berries",
    "runed_crafting_table": "minecraft:crafting_table", "blueprint_treasure": "nexo:blueprint_treasure_room",
    "pet_incubator_accelerator": "nexo:incubator_accelerator", "pet_egg_construct": "nexo:pets_egg_golem",
    "pet_egg_rex": "nexo:pets_egg_dino", "pet_egg_fire_dragon": "nexo:pets_egg_dragon",
    "pet_egg_hex_wizard": "nexo:pets_egg_wizard", "pet_egg_lava_golem": "nexo:pets_egg_lavagolem",
    "pet_egg_silk_moth": "nexo:pets_egg_silkmoth", "pet_egg_winter_wolf": "nexo:pets_egg_winterwolf",
    "gem_bag": "nexo:gem_bag_small", "booster_mutations": "nexo:mutation_booster",
    "tutorial_drop_cage": "minebounds:item/hunting/drop_cage", "tutorial_sword": "minecraft:wooden_sword",
    "gilded_sword": "minecraft:golden_sword", "assorted_fruits": "nexo:fruit_apple", "ravager_horn": "minecraft:goat_horn",
}
# Pages that list what items do, with the columns to keep and their short labels.
STATS = {
    "weapons": {"Strength": "Strength", "Pierce Rating": "Pierce Rating", "Special Attack (Energy)": "Special"},
    "armor": {"Melee": "Melee Armor", "Ranged": "Ranged Armor", "Magic": "Magic Armor", "Each One Gives": "Gives", "Also Needs": "Also needs"},
    "food": {"Heals": "Heals", "Heals in 10 Seconds": "Heals in 10 s", "Also": "Also"},
    "potions": {"First Half": "First half", "Second Half": "Second half", "Lasts": "Lasts"},
    "ammunition": {"Ranged Level": "Ranged Level", "Pierce Rating": "Pierce Rating", "Fits": "Fits"},
    "boosters": {"What It Doubles": "Doubles"},
    "enchant-items": {"What It Does": "Does", "Works In": "Works in", "What You Get": "Gives", "Weight": "Weight", "For": "For"},
}
VANILLA = {"diamond_sword", "iron_sword", "netherite_sword", "stone_sword", "wooden_sword"}


def fetch(path):
    time.sleep(0.4)
    request = urllib.request.Request(SITE + path, headers={"User-Agent": "Mozilla/5.0 (compatible; wiki-data-update)"})
    with urllib.request.urlopen(request, timeout=40) as response:
        return response.read().decode("utf-8")


def payload(html):
    """The page's data. Every value is an index into one flat list."""
    flat = json.loads(re.search(r'<script type="application/json"[^>]*>(.*?)</script>', html, re.S).group(1))

    def value(i):
        v = flat[i]
        if isinstance(v, dict):
            return {k: value(j) for k, j in v.items()}
        if isinstance(v, list):
            if v and isinstance(v[0], str):
                return value(v[1]) if len(v) > 1 and isinstance(v[1], int) else None
            return [value(j) if j >= 0 else None for j in v]
        return v
    return [value(i) for i, v in enumerate(flat) if isinstance(v, dict) and set(v) >= {"columns", "rows"}]


def plain_tables(html):
    """The page's simple tables as rows of text, with links written as [name](address)."""
    def text(cell):
        cell = re.sub(r'<a [^>]*?href="([^"]*)"[^>]*>(.*?)</a>',
                      lambda m: "[" + re.sub("<.*?>", "", m[2], flags=re.S).strip() + "](" + m[1] + ")", cell, flags=re.S)
        return unescape(re.sub("<.*?>", "", cell, flags=re.S)).strip()
    out = []
    for table in re.findall(r"<table.*?</table>", html, re.S):
        rows = [[text(c) for c in re.findall(r"<t[hd]\b[^>]*>(.*?)</t[hd]>", row, re.S)]
                for row in re.findall(r"<tr\b.*?</tr>", table, re.S)]
        if rows:
            out.append({"columns": rows[0], "rows": rows[1:]})
    return out


def links(text):
    """'2 [Primitive Metal](/wiki/items/primitive_metal), ...' to [id, amount] pairs."""
    return [[item, int((amount or "1").replace(",", ""))] for amount, item in
            re.findall(r"(?:([\d,]+) )?\[[^\]]*\]\(/wiki/items/([\w-]+)\)", text)]


def model(item, names):
    """The item model that shows this item, or None when the pack has none."""
    if item in MODELS:
        return MODELS[item]
    if item in VANILLA:
        return "minecraft:" + item
    short = re.sub(r"^(reinforcement|bomb|trading_pack)_", "", item)
    guesses = [f"nexo:{item}", f"nexo:{short}", f"minebounds:reinforcements/{short}", f"nexo:{item.replace('_', '-')}"]
    guesses += [f"minebounds:{folder}/{item}" for folder in ("food", "weapon", "item/misc", "item/hunting", "item/weapon", "item/treasure")]
    if m := re.fullmatch(r"booster_(\w+)", item):
        guesses.append(f"nexo:{m[1]}_booster")
    if m := re.fullmatch(r"pet_egg_(\w+)", item):
        guesses.append(f"nexo:pets_egg_{m[1]}")
    if m := re.fullmatch(r"(small|medium|large|giant)_shard_bag", item):
        guesses.append(f"nexo:shard_bag_{m[1]}")
    if m := re.fullmatch(r"treasure_(\w+)", item):
        guesses.append(f"nexo:{m[1]}_treasure_map")
    if m := re.fullmatch(r"setone-(.+?)-(common|uncommon|rare|ultra-rare)", item):
        guesses.append(f"nexo:setone_{'ur' if m[2] == 'ultra-rare' else m[2]}_{m[1].replace('-', '_')}")
    return next((g for g in guesses if g in names), None)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--pack", required=True, type=Path, help="The server resource pack that the game downloaded")
    args = parser.parse_args()
    with ZipFile(args.pack) as pack:
        names = {f"{m[1]}:{m[2]}" for n in pack.namelist() if (m := re.fullmatch(r"assets/([^/]+)/items/(.+)\.json", n))}

    crafting = fetch("/wiki/crafting")
    index = version = None
    for script in dict.fromkeys(re.findall(r"/_nuxt/[\w-]+\.js", crafting)):
        text = fetch(script)
        if m := re.search(r'JSON\.parse\(`(\{"[\w-]+":\{"n":.*?\})`\)', text, re.S):
            index = json.loads(m[1].replace("\\`", "`").replace("\\\\", "\\"))
            version = re.search(r'"(20\d\d-\d\d-\d\d)"', text)[1]
            break
    if not index:
        raise SystemExit("The wiki changed: its item index was not found.")

    items, missing = {}, []
    for item, entry in index.items():
        kind = entry["s"].split(" · ", 1)[-1]
        out = {"n": entry["n"], "k": kind, "r": entry.get("r", 0)}
        look = model(item, names)
        if look is None:
            missing.append(item)
        if look != f"nexo:{item}":
            out["m"] = look or ""
        items[item] = out

    recipes = {}

    def add(item, makes, at, parts, gems=0):
        unknown = [p for p, _ in parts if p not in items] + ([] if item in items else [item])
        if unknown or not parts:
            raise SystemExit(f"Recipe for {item} has no usable materials: {unknown}")
        if item in recipes:
            raise SystemExit(f"Two recipes for {item}")
        recipes[item] = {"at": at, "from": parts} | ({"makes": makes} if makes > 1 else {}) | ({"gems": gems} if gems else {})

    tables = []
    for table in payload(crafting):
        if table["columns"][0] == "You Get" and "Materials" in table["columns"]:
            for result, _, level, materials in table["rows"]:
                (item, makes), = links(result)
                add(item, makes, "table", links(materials))
                if isinstance(level, int):
                    items[item]["l"] = level
    for table in plain_tables(crafting):
        if table["columns"][:2] == ["Place", "Coordinates"]:
            for place, at in table["rows"]:
                tables.append([re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", place), *[int(n) for n in at.split(",")]])
    for table in plain_tables(fetch("/wiki/mine-bombs")):
        if table["columns"][0] == "Bomb" and str(table["columns"][1]).startswith("Materials"):
            # Only the first mention of an item is a link here, so go by the names.
            ids = {entry["n"]: item for item, entry in items.items()}
            for bomb, materials, *_ in table["rows"]:
                name, parts = (re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", cell) for cell in (bomb, materials))
                add(ids[name + " Bomb"], 1, "Boomer",
                    [[ids[part], int(n)] for n, part in (p.strip().split(" ", 1) for p in parts.split(","))], 500)
    for item in list(items):
        if item.startswith("reinforcement_masterwork_"):
            base = item.replace("masterwork_", "")
            add(item, 1, "Bjorn", [[base, 1]], MASTERWORK[items[base]["l"]])
            items[item]["l"] = items[base]["l"] + 10

    for page, wanted in STATS.items():
        html = fetch("/wiki/" + page)
        # The page's data holds every row. The plain tables cover the tables that are not in it.
        for table in payload(html) + plain_tables(html):
            at = [i for i, column in enumerate(table["columns"]) if column in wanted]
            for row in table["rows"]:
                found = re.fullmatch(r"\[[^\]]*\]\(/wiki/items/([\w-]+)\)", str(row[0]))
                entry = items.get(found[1]) if found else None
                if not at or not entry or "s" in entry:
                    continue
                cells = [(table["columns"][i], re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", str(row[i] or "")).strip()) for i in at]
                stats = [[wanted[column], text] for column, text in cells if text not in ("", "–") and wanted[column]]
                if stats:
                    entry["s"] = stats
                for column, text in zip(table["columns"], row):
                    if column in ("Level", "Combat Level") and str(text).isdigit() and int(text):
                        entry.setdefault("l", int(text))
                    if column == "How to Get It" and text and "](" not in str(text):
                        entry["g"] = text

    shops = {}
    for route, name in MERCHANTS.items():
        for item, price, currency, amount, *_ in json.loads(fetch("/api/wiki/npcs/" + route)).get("sells", []):
            if item in items:
                shops.setdefault(item, []).append([name, price, currency, amount])

    if len(recipes) < 200 or len(tables) < 8:
        raise SystemExit(f"Only found {len(recipes)} recipes and {len(tables)} tables. The wiki's layout changed.")
    lines = ",\n".join
    row = lambda k, v: json.dumps(k, ensure_ascii=False) + ":" + json.dumps(v, ensure_ascii=False, separators=(",", ":"))
    OUT.write_text('{"version":' + json.dumps(version) + ',\n"tables":' + json.dumps(tables, ensure_ascii=False)
                   + ',\n"items":{\n' + lines(row(k, v) for k, v in items.items())
                   + '\n},\n"recipes":{\n' + lines(row(k, v) for k, v in recipes.items())
                   + '\n},\n"shops":{\n' + lines(row(k, v) for k, v in shops.items()) + "\n}}\n", encoding="utf-8", newline="\n")
    print(f"Wiki {version}: {len(items)} items, {len(recipes)} recipes, {len(shops)} sold by merchants, {len(tables)} tables")
    print("No icon in the pack:", " ".join(missing) or "none")
    old = json.loads((ROOT / "src/main/resources/exiles-wiki-items.json").read_text(encoding="utf-8"))
    print("New since the lookup index:", sorted(items.keys() - old.keys()), "gone:", sorted(old.keys() - items.keys()))


if __name__ == "__main__":
    main()
