import struct, zlib, os, random

def make_png(path, width, height, rgb_func):
    raw = b''
    for y in range(height):
        raw += b'\x00'
        for x in range(width):
            r, g, b = rgb_func(x, y)
            raw += struct.pack('BBB', r, g, b)
    def chunk(ctype, data):
        c = ctype + data
        return struct.pack('>I', len(data)) + c + struct.pack('>I', zlib.crc32(c) & 0xffffffff)
    header = struct.pack('>IIBBBBB', width, height, 8, 2, 0, 0, 0)
    png = b'\x89PNG\r\n\x1a\n'
    png += chunk(b'IHDR', header)
    png += chunk(b'IDAT', zlib.compress(raw))
    png += chunk(b'IEND', b'')
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'wb') as f:
        f.write(png)
    print(f'  {path} ({os.path.getsize(path)}b)')

base = 'kitchen/src/main/resources/assets/jaymoskitchen/textures'
b = base + '/block'
i = base + '/item'

random.seed(42)

# Marble
def marble_px(x, y):
    if (x + y * 3) % 17 == 0 or (x * 2 + y) % 23 == 0:
        return (170, 165, 160)
    return (210 + random.randint(-5, 5), 205 + random.randint(-5, 5), 200 + random.randint(-5, 5))
make_png(b + '/marble.png', 16, 16, marble_px)

# Marble bricks
def marble_bricks_px(x, y):
    if y % 4 == 0:
        return (150, 145, 140)
    row = y // 4
    offset = 4 if row % 2 else 0
    if (x + offset) % 8 == 0:
        return (150, 145, 140)
    return (215 + random.randint(-3, 3), 210 + random.randint(-3, 3), 205 + random.randint(-3, 3))
make_png(b + '/marble_bricks.png', 16, 16, marble_bricks_px)

# Marble pillar
def marble_pillar_px(x, y):
    if x % 4 < 2:
        return (220, 215, 210)
    return (195, 190, 185)
make_png(b + '/marble_pillar.png', 16, 16, marble_pillar_px)

# Smooth marble
def smooth_marble_px(x, y):
    return (225, 222, 218)
make_png(b + '/smooth_marble.png', 16, 16, smooth_marble_px)

# Gold veined marble
def gold_veined_px(x, y):
    if (x + y * 2) % 13 == 0 or (x * 3 + y) % 19 == 0:
        return (218, 180, 60)
    return (220 + random.randint(-3, 3), 218 + random.randint(-3, 3), 215 + random.randint(-3, 3))
make_png(b + '/gold_veined_marble.png', 16, 16, gold_veined_px)

# Olive log side
def olive_log_side_px(x, y):
    if x % 3 == 0:
        return (70, 65, 45)
    return (90 + random.randint(-5, 5), 85 + random.randint(-5, 5), 60 + random.randint(-5, 5))
make_png(b + '/olive_log.png', 16, 16, olive_log_side_px)

# Olive log top
def olive_log_top_px(x, y):
    dx, dy = x - 7.5, y - 7.5
    d = max(abs(dx), abs(dy))
    if d < 2: return (160, 150, 100)
    if d < 4: return (140, 130, 85)
    if d < 6: return (120, 110, 70)
    if d < 7: return (100, 90, 55)
    return (80, 75, 50)
make_png(b + '/olive_log_top.png', 16, 16, olive_log_top_px)

# Olive planks
def olive_planks_px(x, y):
    if y % 4 == 3:
        return (120, 100, 55)
    if x % 7 == 0:
        return (130, 115, 65)
    return (160 + random.randint(-5, 5), 140 + random.randint(-5, 5), 80 + random.randint(-5, 5))
make_png(b + '/olive_planks.png', 16, 16, olive_planks_px)

# Olive leaves
def olive_leaves_px(x, y):
    if (x + y) % 5 == 0:
        return (60, 80, 35)
    return (80 + random.randint(-8, 8), 100 + random.randint(-8, 8), 50 + random.randint(-5, 5))
make_png(b + '/olive_leaves.png', 16, 16, olive_leaves_px)

# Olive sapling
def olive_sapling_px(x, y):
    if y < 8: return (0, 0, 0)
    if x == 7 or x == 8:
        return (80, 70, 40)
    if 3 <= x <= 12 and 10 <= y <= 15:
        if (x + y) % 3 == 0:
            return (50, 70, 30)
        return (80, 110, 50)
    return (0, 0, 0)
make_png(b + '/olive_sapling.png', 16, 16, olive_sapling_px)

# Olive item
def olive_item_px(x, y):
    dx, dy = x - 7, y - 8
    if dx*dx + dy*dy*1.5 < 25:
        return (100, 130, 60)
    return (0, 0, 0)
make_png(i + '/olive.png', 16, 16, olive_item_px)

# Amphora item
def amphora_item_px(x, y):
    if y < 2 or y > 14: return (0, 0, 0)
    if y < 4:
        if 5 <= x <= 10: return (180, 120, 80)
        return (0, 0, 0)
    if y < 7:
        if 3 <= x <= 12: return (190, 130, 85)
        return (0, 0, 0)
    if y < 12:
        if y == 7: return (100, 50, 30)
        if 2 <= x <= 13: return (185, 125, 80)
        return (0, 0, 0)
    if 4 <= x <= 11: return (175, 115, 75)
    return (0, 0, 0)
make_png(i + '/amphora.png', 16, 16, amphora_item_px)

# Olive oil item
def oil_item_px(x, y):
    if y < 3: return (0, 0, 0)
    if y < 5:
        if 6 <= x <= 9: return (200, 200, 200)
        return (0, 0, 0)
    if y < 7:
        if 5 <= x <= 10: return (180, 180, 180)
        return (0, 0, 0)
    if y < 14:
        if 3 <= x <= 12:
            if y < 9: return (180, 180, 180)
            return (180, 160, 40)
        return (0, 0, 0)
    if 5 <= x <= 10: return (180, 160, 40)
    return (0, 0, 0)
make_png(i + '/olive_oil.png', 16, 16, oil_item_px)

# Wine item
def wine_item_px(x, y):
    if y < 3: return (0, 0, 0)
    if y < 5:
        if 6 <= x <= 9: return (100, 30, 30)
        return (0, 0, 0)
    if y < 7:
        if 5 <= x <= 10: return (150, 150, 150)
        return (0, 0, 0)
    if y < 14:
        if 3 <= x <= 12:
            if y < 9: return (150, 150, 150)
            return (100, 20, 30)
        return (0, 0, 0)
    if 5 <= x <= 10: return (100, 20, 30)
    return (0, 0, 0)
make_png(i + '/wine.png', 16, 16, wine_item_px)

print('All textures generated!')
