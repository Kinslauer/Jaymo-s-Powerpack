#!/usr/bin/env python3
"""Writes the armour_kind tags (Kitchen's ArmourKinds): what every armour set and harness piece in Powers and Kingdoms
is made of, sorted by hand (Andy's armour-warmth picks, 2026-12-16). Run from the repository root:

    python3 tools/gen_armour_kinds.py

Kitchen's own tags (vanilla armour and the pack's other armour mods) are kept by hand in kitchen/. Every id is written
as an optional entry, so a renamed or removed item never breaks the tag; the script prints any id no lang file names,
to catch a typo. Armour nobody sorted is guessed at in game from its put-on sound and what mends it."""
import glob
import json
import os
import re

KINDS = ["plate", "plates_in_cloth", "lined_plate", "mail", "leather", "padding", "fur", "cloth", "none"]
PIECES = ["helmet", "chestplate", "leggings", "boots"]


def sets(*names, pieces=PIECES):
    return [f"{n}_{p}" for n in names for p in pieces]


def kingdoms():
    k = {kind: [] for kind in KINDS}
    src = open("kingdoms/src/main/java/com/jaymoskingdoms/HeraldryArmour.java", encoding="utf-8").read()
    helms = re.findall(r'helm\("([a-z_]+)", Face', src)
    cuirasses = re.findall(r'"([a-z_]+_cuirass)"', src)
    # the harness and its helms and cuirasses
    k["plate"] += helms + [c for c in cuirasses if not c.startswith("fur_lined")] + [
        "plate_cuirass", "plate_sabatons", "fluted_cuirass", "rounded_breastplate", "kastenbrust", "bronze_armor",
        "plate_spaulders", "spiked_spaulders", "gilt_banded_spaulders", "rondel_spaulders", "pauldrons",
        "plate_arm_harness", "oath_sleeves", "plate_gauntlets", "mitten_gauntlets", "plate_cuisses", "fluted_cuisses",
        "plate_greaves", "schynbald", "gorget", "bevor", "armet_wrapper", "faulds_and_tassets", "long_tassets"]
    k["lined_plate"] += ["fur_lined_cuirass", "fur_lined_spaulders", "fur_lined_arm_harness", "fur_lined_gauntlets",
        "fur_lined_cuisses", "fur_lined_greaves"]
    k["plates_in_cloth"] += ["coat_of_plates", "brigandine_coat", "brigandine_spaulders", "brigandine_cuisses",
        "coat_of_plates_skirt", "splinted_vambraces", "splinted_greaves"]
    k["mail"] += ["mail_haubergeon", "mail_hauberk", "jazerant", "plated_mail", "scale_shirt", "mail_spaulders", "mail_mitons",
        "mail_coif", "lowered_mail_coif", "square_mail_coif", "ventailed_mail_coif", "square_ventailed_mail_coif",
        "standard_of_mail", "mail_skirt", "lamellar_skirt", "scale_skirt", "mail_chausses", "laced_lamellar", "scale_sabatons",
        "mail_shoes"]
    k["leather"] += ["leather_jack", "leather_tassets", "leather_cuisses", "leather_lamellar_skirt", "riding_hose", "hide_armor"]
    k["padding"] += ["arming_doublet", "aketon", "chequered_gambeson", "landsknecht_doublet", "quilted_coat",
        "quilted_cotton_armor", "padded_cuisses", "padded_skirt", "arming_cap"]
    k["fur"] += ["fur_jerkin", "fur_hood", "fur_hat", "wool_tunic"]
    k["cloth"] += ["linen_shirt", "cloth_vest", "giornea", "cloak", "torn_cloak", "hood", "torn_hood", "tabard", "surcoat",
        "torn_surcoat", "monks_robe", "kaftan", "jesters_motley", "sash", "cloth_skirt", "short_skirt", "long_skirt", "apron",
        "pleated_base", "embroidered_skirt", "leg_wraps", "shorts", "breeches", "baggy_breeches", "linen_hose", "joined_hose",
        "landsknecht_hose", "tight_hood", "monks_cowl", "clerics_mantle", "headsmans_hood", "linen_coif", "bag_hat",
        "archers_cap", "field_hat", "hunters_hat", "landsknecht_bonnet", "turban", "veiled_turban", "jesters_hood"]
    # the armour sets worn in the armour slots
    k["plate"] += sets("paladin", "gladiator", "crested_bronze", "heavy_bronze", "steel_plate", "reverent", "heavenly",
        "kintsugi", "primal", "templar", "templar_steel", "settler", "juggernaut", "despot", "officer_iron", "officer_steel",
        "officer_netherite", "red_iron")
    k["plate"] += sets("storm_titan", "frost_titan", "tide_titan", "magma_titan")
    k["plate"] += [f"grave_{p}" for p in ["helm", "cuirass", "greaves", "sabatons"]]
    k["plate"] += [f"grave_{path}_{p}" for path in ["blood", "frost", "plague"] for p in ["helm", "cuirass", "greaves", "sabatons"]]
    k["plate"] += ["bowman_sallet"]
    k["plates_in_cloth"] += sets("hedge_ashen") + ["bowman_brigandine"]
    k["mail"] += sets("ronin", "ranger", "ranger_steel") + ["bowman_chausses"]
    k["leather"] += sets("warlord", "hedge", "hedge_elite", "primalist", "scoundrel", "sanguine", "sanguine_blue",
        "sanguine_purple", "riveted_hide") + ["foxshade_chestplate"]
    k["leather"] += ["bounty_hat", "bounty_longcoat", "bounty_breeches", "bounty_boots", "bowman_boots", "hunters_coat",
        "rabbit_hide_robe", "rabbit_hide_headscarf", "mycoleather_hood", "mycoleather_tunic", "mycoleather_leggings",
        "mycoleather_boots"]
    k["fur"] += [f"{m}_{p}" for m in ["wool", "qiviut"] for p in ["cap", "shirt", "pants", "socks"]]
    k["fur"] += ["northman_fur_cap", "northman_fur_coat", "northman_fur_breeches", "northman_fur_boots",
        "frost_hood", "frost_parka", "frost_leggings", "frost_mukluks"]
    k["cloth"] += ["leaf_cloak", "hanging_mantle", "settler_hat_helmet", "linen_robe", "linen_headscarf", "bamboo_hat", "reed_hat",
        "palm_leaf_hat", "straw_hat", "basket_hat", "straw_cape", "ribboned_straw_hat",
        "brow_wrap", "chest_wraps", "shin_wraps", "foot_wraps", "wanderers_cowl", "wanderers_robe", "wanderers_trousers",
        "wanderers_sandals", "sparring_headband", "sashed_jacket", "sashed_trousers", "sparring_shoes"]
    k["cloth"] += [f"{e}_weave_{p}" for e in ["water", "fire", "earth", "air", "lightning", "ice", "restoration", "death", "blood"]
        for p in ["hood", "robe", "trousers", "shoes"]]
    # the hunters' lodges: Glassmere robes, Redthorn leathers, Ironbarrow plate, Greyfell mail
    lodge = {"glassmere": ("cloth", ["hood", "robe", "breeches", "shoes"]), "redthorn": ("leather", ["cap", "jerkin", "leggings", "boots"]),
        "ironbarrow": ("plate", ["helm", "cuirass", "greaves", "sabatons"]), "greyfell": ("mail", ["coif", "hauberk", "chausses", "boots"])}
    for name, (kind, pieces) in lodge.items():
        k[kind] += [f"{name}_{g}_{p}" for g in ["journeyman", "adept", "master"] for p in pieces]
    # neither metal nor cloth: bone, dragon scales, a living crown
    k["none"] += sets("ember_scale", "rime_scale", "venom_scale", "storm_scale") + ["northman_bone_helm", "northman_bone_jerkin",
        "northman_bone_leggings", "northman_bone_boots", "crown_of_the_bloom"]
    with open("kingdoms/src/main/resources/blossom_armour.json", encoding="utf8") as catalogue:
        for piece, look in json.load(catalogue).items():
            if look["kind"] != "banner":
                k["cloth" if look["kind"] in ("robes", "mino") else "mail"].append(piece)
    with open("kingdoms/src/main/resources/eastern_armour.json", encoding="utf8") as catalogue:
        for piece, look in json.load(catalogue).items():
            k[look["make"]].append(piece)
            if look["kind"] == "coat":
                SHADES_ARMOUR.append(piece)
    with open("kingdoms/src/main/resources/road_armour.json", encoding="utf8") as catalogue:
        k["cloth"] += list(json.load(catalogue))
    return k


def powers():
    k = {kind: [] for kind in KINDS}
    k["plate"] += sets("null_iron", "bog_iron", "burrukai_plate", "zanite", "arkenium", "gravitite", "neptune")
    k["plate"] += ["rig_helm", "rig_core", "rig_arms", "rig_thrusters", "sealed_helm", "void_crown"]
    k["plates_in_cloth"] += ["plate_carrier"]
    k["mail"] += sets("copper_chainmail", "hunters_mail") + ["mailed_cap", "mailed_jack", "mailed_chausses", "mailed_boots"]
    k["leather"] += ["studded_cap", "studded_brigandine", "studded_leggings", "studded_boots"]
    k["leather"] += sets("caveman", "dark_caveman", "trapper", "dark_trapper", "barbarian", "dark_barbarian", "hunters_leathers",
        "alchemists_coat")
    k["fur"] += sets("beast_pelt")
    k["cloth"] += ["ichorcloth_hood", "ichorcloth_robe", "ichorcloth_leggings", "ichorcloth_boots"]
    return k


# Kingdoms: worn under steel stops its bite on that part (padding, fur and wool do so by their kind); cloth over the armour
# halves the sun's bake on it
STOPS_BITE = ["linen_shirt", "cloth_vest", "leather_jack", "joined_hose", "landsknecht_hose", "riding_hose", "breeches",
    "baggy_breeches", "hood", "torn_hood", "tight_hood", "monks_cowl", "headsmans_hood", "jesters_hood", "linen_coif"]
SHADES_ARMOUR = ["surcoat", "torn_surcoat", "tabard", "giornea", "kaftan", "monks_robe", "cloak", "torn_cloak"]


def lang_keys(root):
    keys = set()
    for path in glob.glob(os.path.join(root, "**", "lang", "**", "*.json"), recursive=True):
        try:
            keys.update(json.load(open(path, encoding="utf-8")).keys())
        except (ValueError, OSError):
            pass
    return keys


def write(base, ns, kinds, extra):
    keys = lang_keys(base.split("/data/")[0])
    out = os.path.join(base, "data", "jaymoskitchen", "tags", "item")
    os.makedirs(os.path.join(out, "armour_kind"), exist_ok=True)
    seen = {}
    for kind, ids in kinds.items():
        for i in ids:
            if i in seen and seen[i] != kind:
                print(f"  {ns}:{i} is in both {seen[i]} and {kind}")
            seen[i] = kind
            if f"item.{ns}.{i}" not in keys:
                print(f"  no lang name for {ns}:{i}")
        values = [{"id": f"{ns}:{i}", "required": False} for i in dict.fromkeys(ids)]
        with open(os.path.join(out, "armour_kind", f"{kind}.json"), "w", encoding="utf-8") as f:
            json.dump({"replace": False, "values": values}, f, indent="\t")
            f.write("\n")
    for name, ids in extra.items():
        values = [{"id": f"{ns}:{i}", "required": False} for i in ids]
        with open(os.path.join(out, f"{name}.json"), "w", encoding="utf-8") as f:
            json.dump({"replace": False, "values": values}, f, indent="\t")
            f.write("\n")
    print(f"{ns}: {len(seen)} pieces sorted")


if __name__ == "__main__":
    write("kingdoms/src/main/resources", "jaymoskingdoms", kingdoms(), {"stops_bite": STOPS_BITE, "shades_armour": SHADES_ARMOUR})
    write("src/main/resources", "jaymospowers", powers(), {})
