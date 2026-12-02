# Storm mages, storm wares, wild storm elementals and Titan armour
- **Storm mages** (`storm/StormMages`): in the kingdoms that believe in magic, about three in ten court wizards and folk
  wizards have taken the storm school, and eight in ten of those of Stormborn blood. A wizard is a storm mage for life.
  In a fight they cast the storm spells in place of the arcane bolt: Lightning Nova at a foe up close (stuns), a Storm
  Elemental called down beside them for half a minute, Lightning Strike on a foe under open sky, Thunderstorm over a
  crowd (a bolt every second for six seconds), Chain Lightning when foes stand together, and otherwise Lightning Bolt
  (court wizards) or Spark (folk wizards). The spells' own numbers and waits, on a court wizard's spell power (a tenth
  more for the Stormborn). Their lightning can shock, and never hurts the Stormborn.
- **Storm wares** (`storm/StormWares`): sneak and use a court wizard and, next to the staff recipe and the Writ of
  Rebirth (or the offer to unmake your skills), they sell a lightning wand (18 emeralds' worth), a lightning staff (40)
  and eight lightning runes (2), in the coin of the land. The wand and staff need Spell Engine, the runes need Runes.
- **Wild storm elementals** (`storm/WildStormElemental`): now and then a storm front's thunderstorm leaves a wild storm
  elemental drifting with the wind under it, 16-32 blocks from a player standing out in the storm (never two within 96
  blocks). It hunts players and whatever hits it, throws lightning bolts, and comes apart when the storm passes. The
  mages' called elementals are the same creature, bound to their mage for half a minute. Needs Spell Engine.
- **Titan armour** (`titans/TitanArmour`, ported from Celestial Ascent): sixteen pieces, a helmet, chestplate, leggings
  and boots for each of storm, frost, tide and magma. Forged, never crafted: sneak and use a smithing anvil (iron or
  stone) with a netherite piece in hand, a titan's core in the other hand and 4 Titan Shards in your pack; the core gives
  the piece its element and the piece keeps its enchantments, name, wear, grade and gems. A Titan piece of another
  element is forged over with a core and 2 shards, keeping its stage. Netherite's numbers and a little more (helmet 4,
  chestplate 9, leggings 7, boots 4, toughness 4), repaired with Titan Shards, and it wears out like other armour.
- **Each element's gifts**, from one piece (I) and from two or more (II): **Frost** – no freezing, then frost walking
  over water; **Tide** – water breathing, then fast swimming; **Storm** – a tenth faster, then lightning strikes whoever
  hits you (once a second at most); **Magma** – no fire, then walking on lava (a crust that melts back behind you).
- **Resonance and stages**: each foe you kill gives every Titan piece you wear a third of its health as resonance; a boss
  gives half its health to everyone at the fight. At 600 a piece wakes to its second stage, at 1,800 its third, each with
  more armour and toughness (the third a little knockback resistance too) and new parts on the model: horns,
  pauldrons, knee plates and spurs, then the crown, the core, gauntlets and crystals. The tooltip shows the element, its
  gifts, the stage and a resonance bar.
- Five new story hints (358-362).
- Not brought over: the armour's idle animation (its crystals and horns moving), as Armor Model API draws armour models
  without animations; the source's Titan Forge station (stages open by resonance alone, and the forging is at our
  smithing anvil, so without Jaymo's Powers there is no anvil to forge it at); the armour on the body needs Armor Model
  API (without it the pieces still work but don't show); the elements' gifts are for players, not for people wearing it.
  The mages' storm spells are our own doing of the player spells (Spell Engine can't cast for the people).
- Celestial Ascent by lonitys, GNU GPL v3 as Kingdoms treats it: `licenses/celestialascent/NOTICE`. The armour icons are
  the source's four icons, tinted for each element (`kingdoms/tools/titan_armour_port.py`).
- Built; not played. The storm mages' fights, the wares, the wild elementals and the Titan armour (its look at each
  stage, its gifts and the forging) haven't been seen in game.
