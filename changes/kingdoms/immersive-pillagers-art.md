# Immersive Pillagers art: the Reaper's host wears his undead illagers, iron-bound caches, the evokers' five papers

- Andy's Immersive Pillagers picks (2026-12-23), part 1. Conczin's Immersive Pillagers (GPL-3.0, his permission to port)
  is carried into Kingdoms, credited in `licenses/immersive-pillagers/NOTICE`.
- "Undead illager looks and voices" (p1): the Reaper's host (reaped pillagers, vindicators and evokers) now look like his
  undead illagers: his model and skins, a quicker, jerkier stride, the vindicator drawing its axe only to fight and the
  evoker holding what it has only while it casts. They speak with his idle, hurt and death sounds instead of a lowered
  living illager's. (`client/reaped/ReapedModel`, `ReapedClient`, `reaped/ReapedVoices`; tools/gen_reaped.py no longer
  writes the skins.)
- "Item art" (p2): the blank/wanted poster, raider's horn, rusty key, evoker's notes and crude totem wear his item art.
- "Reinforced Chest" (p3): the chest in an illager camp's lab is a Reinforced Chest, an iron-bound chest that shrugs off
  blasts and never joins a neighbour. Its lock is the same as before: a rusty key turns it (with its own unlock sound),
  or a lockpick picks it at the same level. Broken once open, it drops itself. (`ReinforcedChest`,
  `client/ReinforcedChestRenderer`)
- "His five documents" (p7): evoker's notes open as a book of his five papers (Military Doctrine, On Death, Experiment
  Seven, Undeath, Totem Prototype), one a page. Every sheaf holds all five, so they still stack for the totem working,
  and reading still teaches a little of the illager tongue once a day.
- Built; not played.
