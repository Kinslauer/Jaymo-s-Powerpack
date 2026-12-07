---
status: done
task: mythos-c1
branch: claude/mythos-c1
with: 
pr: 2871
mods: kingdoms
versions: 
started: 2026-12-06
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/RangedArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/trees/RangerTree.java
  - kingdoms/src/main/java/com/jaymoskingdoms/trees/MarksmanTree.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TreePerks.java
  - kingdoms/src/main/java/com/jaymoskingdoms/SpellParts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/WeaponModGuns.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/fifth/CrossbowChargeMixin.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/mythos-ranged.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/spell/ranged_deadeye.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/spell/ranged_breach_roll.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/spell/ranged_scatterblast.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/spell/ranged_frost_shot.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/spell/ranged_searing_shot.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/textures/spell/ranged_deadeye.png
  - kingdoms/src/main/resources/assets/jaymoskingdoms/textures/spell/ranged_breach_roll.png
  - kingdoms/src/main/resources/assets/jaymoskingdoms/textures/spell/ranged_scatterblast.png
  - kingdoms/src/main/resources/assets/jaymoskingdoms/textures/spell/ranged_frost_shot.png
  - kingdoms/src/main/resources/assets/jaymoskingdoms/textures/spell/ranged_searing_shot.png
  - licenses/mercenaries-and-artificers/CREDIT.md
  - changes/kingdoms/claude-mythos-c1.md
---
# mythos-c1: Ranged nodes

**Task:** Implement Bronze and Sellswords track c1 (rows E1, E3, E4, E7): Archer/Marksman class-tree ranged nodes in Kingdoms — draw-speed stacks (Cadence), doubled next hit refunded on a kill (Deadeye), dash-in roll with instant reload from real ammo and 8 s armour pierce (Breach Roll), blunderbuss cone blast (Scatterblast), and Frost Shot / Searing Shot.

## Plan
- Add `RangedArts.java` with all 6 nodes (1 passive + 5 Spell Engine active skills) and server-side mechanics.
- Wire into `RangerTree`, `MarksmanTree`, `TreePerks`, `SpellParts`, `WeaponModGuns`, and `CrossbowChargeMixin`.
- Add Spell Engine spell JSONs, 16x16 spell icons, `lang/parts/mythos-ranged.json`, credit update, Lore.md `(new)` paragraph, and change note.
- Build Kingdoms and run `python tools/pr_checks.py`.

## Notes
- Checked `Live/Agents/`: `flintlocks-on-tacz-1` owns `EarlyGuns.java` and `TaczGuns.java`, so we do not edit `EarlyGuns.java` (we only call its public/package-private `loaded` / `SHOT` and `CHARGED_PROJECTILES`).

## Done
PR #2871 opened against `master`. Added six Archer/Marksman ranged class-tree nodes in `RangedArts.java` (Cadence draw-speed stacks, Deadeye doubled next hit with kill cooldown refund, Breach Roll dash-in with real-ammo instant reload and 8 s armour pierce, Scatterblast blunderbuss cone blast, Frost Shot, and Searing Shot), wired into `RangerTree`, `MarksmanTree`, `TreePerks`, `SpellParts`, `WeaponModGuns`, and `CrossbowChargeMixin`, with Spell Engine JSONs, 16x16 icons, `lang/parts/mythos-ranged.json`, credit update, `(new)` lore in `Lore.md`, and change note. Built Kingdoms (`gradlew.bat build --no-daemon`) and passed `python tools/pr_checks.py`. Not tested in-game.
- 2026-12-06 20:44 PR #2871 is merged into master; moved to Agents/Done.
