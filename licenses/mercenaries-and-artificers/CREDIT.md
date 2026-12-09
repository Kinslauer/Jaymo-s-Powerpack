# Mercenaries and Artificers (cleannrooster)

"Mercenaries and Artificers (RPG Series Plus)" 1.20.0+1.21.1 by cleannrooster/Forg (Fabric, Minecraft 1.21.1, CurseForge
project 1153070). Its CurseForge page gives MIT; its jar's fabric.mod.json gives `license: CC0-1.0` (the full CC0 text
is in `LICENSE` here). We go by the CC0 dedication the jar carries, which is the more open of the two, and keep this
credit either way. Thank you, cleannrooster.

Jaymo's Powerpack ports from it as part of the Bronze and Sellswords picks (the live vault's
`Picklists/MythosMercs-Plan.md`). Each ported class names it in its javadoc. Its jar was only read (with `javap` and
by unzipping it), never run.

Followed for the box-fed crossbow (Bronze and Sellswords track p2, row D2): the repeating crossbow's design (a long
load, then a fast volley of bolts from a magazine before the next long load), read from its `RepeaterCrossbow` class.
No code or art of it is copied: ours is a Tinkers' Tool Station build of our own parts (`tinkering/ranged/BoxCrossbow`,
`BoxCrossbowItem`), its box holds real bolts taken from the pack, and the box drawn on it
(`textures/item/box_crossbow/`) is our own.

Followed for the Archer and Marksman class-tree ranged nodes (Bronze and Sellswords track c1, rows E1, E3, E4, E7):
draw-speed stacks, doubled next hit refunded on a kill, dash-in roll with instant reload from real ammunition and
armour pierce, blunderbuss cone blast, and frost/searing shots (`kingdoms/.../RangedArts`). All code, spell JSONs
and icons are our own.

Used for the pike (Bronze and Sellswords track p3, row D4): its iron pike sprite (`textures/item/pike_iron.png`, CC0),
kept as `tools/data/mna_pike_iron.png`, is split by `tools/gen_tinker_pike.py` into a head and a shaft layer and
recoloured into every Tinkers material (`textures/item/tinkering/pike/`); the held-long display transforms of its
`pike_base.json` are copied into `models/item/tinkering/pike_tool.json`, and its pike's numbers (6.7 damage in iron,
-3.2 attack speed, Better Combat's spear) set the Tool Station pike's. Bracing and impaling (`tinkering/PikeBrace`) are
our own code.
