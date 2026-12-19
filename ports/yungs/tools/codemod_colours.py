"""26.3 keeps the sixteen colours of a block or item in one ColorCollection (Blocks.WOOL.red()), not RED_WOOL."""
import re, sys
from pathlib import Path
COLS = ["WHITE","ORANGE","MAGENTA","LIGHT_BLUE","YELLOW","LIME","PINK","GRAY","LIGHT_GRAY","CYAN","PURPLE","BLUE","BROWN","GREEN","RED","BLACK"]
BLOCKS = {"BED":"BED","WOOL":"WOOL","STAINED_GLASS":"STAINED_GLASS","TERRACOTTA":"DYED_TERRACOTTA","STAINED_GLASS_PANE":"STAINED_GLASS_PANE",
          "CARPET":"CARPET","BANNER":"BANNER","WALL_BANNER":"WALL_BANNER","SHULKER_BOX":"DYED_SHULKER_BOX","GLAZED_TERRACOTTA":"GLAZED_TERRACOTTA",
          "CONCRETE":"CONCRETE","CONCRETE_POWDER":"CONCRETE_POWDER","CANDLE":"DYED_CANDLE","CANDLE_CAKE":"DYED_CANDLE_CAKE"}
ITEMS = dict(BLOCKS, DYE="DYE", BUNDLE="DYED_BUNDLE", HARNESS="HARNESS")
for k in ("WALL_BANNER","CANDLE_CAKE"): ITEMS.pop(k)
def camel(c): a=c.lower().split("_"); return a[0]+"".join(x.title() for x in a[1:])
col = "|".join(sorted(COLS, key=len, reverse=True))
def sub(owner, table):
    kinds = "|".join(sorted(table, key=len, reverse=True))
    pat = re.compile(rf"\b{owner}\.({col})_({kinds})\b")
    return pat, (lambda m: f"{owner}.{table[m.group(2)]}.{camel(m.group(1))}()")
subs = [sub("Blocks", BLOCKS), sub("Items", ITEMS)]
for p in Path(sys.argv[1]).rglob("*.java"):
    t = o = p.read_text()
    for pat, fn in subs: t = pat.sub(fn, t)
    if t != o: p.write_text(t); print(p.name)
