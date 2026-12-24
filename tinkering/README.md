# Jaymo's Tinkering

A Fabric 26.3 port of **Tinkers' Construct** and its library **Mantle**, made for Jaymo's Powers.

## Credits

- **Tinkers' Construct** was started by **mDiyo** and is made by the **Slime Knights**: mDiyo, fuj1n, Sunstrike,
  progwml6, pillbox, alexbegt and KnightMiner. Ported from version 3.12.1 (github.com/SlimeKnights/TinkersConstruct),
  with mDiyo's blessing.
- **Mantle**, Tinkers' Construct's library, by the Slime Knights (github.com/SlimeKnights/Mantle, branch `1.21`).
- Both are MIT licensed: their notices are `LICENSE_tconstruct` and `LICENSE_mantle`, and both ship in the jar. The port
  and what it adds are MIT too (`LICENSE`).

The Slime Knights ask that Fabric versions go by another name, so this one is Jaymo's Tinkering. It is not made or
supported by them: report problems to Jaymo's Powerpack, never to the Slime Knights.

## Status

Built in six stages, each with game tests (`gradlew runGametest`) and a playtest before it merges:

1. Mantle, the library (this stage)
2. The tables and the tool engine
3. Smeltery, casting and foundry
4. The world: slime islands and the rest of their world content
5. Slime armour, staffs, gadgets, books and JEI
6. The switch-over: Jaymo's Powers' own tinkering moves onto this mod and the old remake is removed

Until stage 6 the pack keeps using Jaymo's Powers' own tinkering, and this mod is not in the modpack.

What changed from the originals, and why, is in `PORT.md`.
