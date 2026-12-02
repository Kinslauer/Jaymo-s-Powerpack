"""Generate placeholder textures for the bronze panoply sets."""
from PIL import Image
import os

ROOT = "C:/Users/toopo/wt/mythos-k1"
KINGDOMS_RES = os.path.join(ROOT, "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(KINGDOMS_RES, "assets", "jaymoskingdoms")
NS = "jaymoskingdoms"

# Bronze color ramp (dark to light)
BRONZE_DARK = (100, 60, 20)
BRONZE_MID = (180, 115, 51)
BRONZE_LIGHT = (220, 170, 80)
BRONZE_GLEAM = (255, 210, 100)

def make_item_icon(size=(16, 16), color=BRONZE_MID, piece="helmet"):
    """Create a simple item icon for a piece of bronze armour."""
    im = Image.new("RGBA", size, (0, 0, 0, 0))
    px = im.load()
    # Simple shapes for each piece
    if piece == "helmet":
        for y in range(4, 12):
            for x in range(3, 13):
                if 3 <= x <= 12 and (y >= 5 or x >= 4 and x <= 11):
                    c = BRONZE_GLEAM if y < 6 else (BRONZE_LIGHT if y < 8 else BRONZE_MID)
                    px[x, y] = c + (255,)
    elif piece == "chestplate":
        for y in range(2, 14):
            for x in range(2, 14):
                if 2 <= x <= 13 and y >= 3:
                    c = BRONZE_LIGHT if y < 5 else BRONZE_MID
                    px[x, y] = c + (255,)
    elif piece == "leggings":
        for y in range(2, 14):
            for x in range(3, 13):
                if x <= 6 or x >= 9:
                    c = BRONZE_MID
                    px[x, y] = c + (255,)
    elif piece == "boots":
        for y in range(6, 14):
            for x in range(2, 14):
                if y >= 10:
                    c = BRONZE_MID
                    px[x, y] = c + (255,)
    return im

def make_worn_layer(layer="humanoid", color=BRONZE_MID):
    """Create a simple worn layer texture (64x32)."""
    w, h = (64, 32) if layer == "humanoid" else (32, 32)
    im = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = im.load()
    if layer == "humanoid":
        # Head (0-16, 0-8)
        for y in range(0, 8):
            for x in range(4, 12):
                px[x, y] = BRONZE_LIGHT + (255,)
        # Body (0-16, 8-24)
        for y in range(8, 24):
            for x in range(2, 14):
                c = BRONZE_MID
                px[x, y] = c + (255,)
        # Arms
        for y in range(8, 24):
            for x in range(0, 2):
                px[x, y] = BRONZE_MID + (255,)
            for x in range(14, 16):
                px[x, y] = BRONZE_MID + (255,)
    return im

def make_armory_texture(size=(64, 64)):
    """Create a simple armory texture (64x64)."""
    im = Image.new("RGBA", size, (0, 0, 0, 0))
    px = im.load()
    # Fill with bronze gradient
    for y in range(64):
        for x in range(64):
            t = (x + y) / 128
            c = tuple(int(BRONZE_MID[i] + (BRONZE_LIGHT[i] - BRONZE_MID[i]) * t) for i in range(3))
            px[x, y] = c + (255,)
    return im

def make_armory_cloth_texture(size=(64, 32)):
    """Create a simple cloth texture (64x32)."""
    im = Image.new("RGBA", size, (0, 0, 0, 0))
    px = im.load()
    # Fill with a darker bronze
    for y in range(32):
        for x in range(64):
            t = (x + y) / 96
            c = tuple(int(BRONZE_DARK[i] + (BRONZE_MID[i] - BRONZE_DARK[i]) * t) for i in range(3))
            px[x, y] = c + (255,)
    return im

def save(im, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im.save(path)
    print(f"  {path}")

PIECES = ["helmet", "chestplate", "leggings", "boots"]
SETS = ["crested_bronze", "heavy_bronze"]

for set_name in SETS:
    # Item icons
    for piece in PIECES:
        im = make_item_icon(color=BRONZE_MID, piece=piece)
        save(im, f"{ASSETS}/textures/item/{set_name}_{piece}.png")
    # Worn layers
    save(make_worn_layer("humanoid"), f"{ASSETS}/textures/entity/equipment/humanoid/{set_name}.png")
    save(make_worn_layer("humanoid_leggings"), f"{ASSETS}/textures/entity/equipment/humanoid_leggings/{set_name}.png")
    # Armory textures
    save(make_armory_texture(), f"{ASSETS}/textures/entity/armory/{set_name}.png")
    save(make_armory_cloth_texture(), f"{ASSETS}/textures/entity/armory/{set_name}_cloth.png")

print("Generated all textures")
