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

Used for the powder explosives (Bronze and Sellswords track p4, rows D5-D7), into Jaymo's Kingdoms (`powder/`):
- The 'Pinecone' trap's and the 'Pestle' mortar's GeckoLib models and animations (`geo/trapmodel.geo.json`,
  `geo/mortar.geo.json`, `animations/trapmodel.animations.json`, `animations/mortar.animations.json`) and their textures
  (`textures/mob/traptexture.png`, `mortartexture.png`), now `geckolib/models|animations/entity/powder_trap.*`,
  `pocket_mortar.*` and `textures/entity/powder_trap.png`, `pocket_mortar.png`, unchanged.
- The item sprites of the trap, the 'Brick' mine, the 'Snowball' bomb, the remote detonator and the explosives blueprint
  (`textures/item/trap.png`, `mine.png`, `bomb.png`, `remote_detonator.png`, `blueprint.png`), and its Place Mortar spell
  icon (`textures/spell/place_mortar.png`) as the pocket mortar's sprite, unchanged.
- Its design: a trap unseen past 8 blocks, mines set off by a remote detonator newest first 4 a second, a thrown bomb
  that bursts on contact, a mortar that fires every second for 16 s, and blueprints that add a spell to a blast. The
  numbers, the blueprint spells (on our Sorcerer elements) and all code are our own.

Ideas only, for the class nodes (Bronze and Sellswords track c2, rows E2, E5, E6), into Jaymo's Kingdoms: its smoke that
hides allies and shows foes (our Smoke Screen, on Jaymo's Powers' smoke bomb), its Siege Cascade cone mark (our Siege
Mark, answered by our pocket and field mortars), its Flaming Cascade bolts that turn on the caster with no foe (our Flame
Volley) and its Pocket Rocket's chance of a flame shot after a ranged hit (our Flame Shot). No assets; all code and
numbers are our own.

Art, for the commissioned officer's armour (Bronze and Sellswords track k9, row D1), into Jaymo's Kingdoms (CC0):
- The Artillerist armour's GeckoLib model (`geo/artillerist.geo.json`, now `geo/officer.geo.json`, unchanged), its skins
  (`textures/armor/artillerist.png`, `artilleristnetherite.png`) and the Artificer armour's item sprites
  (`textures/item/artificer_*.png`, `artificer_netherite_*.png`). Changed only by script (kingdoms/tools/gen_officer_armour.py):
  the green stone, plume and trim lifted into a grey mask tinted in a realm's colour, and a steel look with the iron's
  greys shifted cool and darker. Its numbers (3/8/6/3 armour, enchantability 20, +3% ranged damage a piece) are M&A's;
  the tiers, the commission and all code are our own.
