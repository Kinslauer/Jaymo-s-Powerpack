---
status: done
pr: 4291
task: Hollow mercy tales and Elven heritage
branch: codex/hollow-mercy-elven
mods: Kingdoms
owns:
  - TaleCast.java
  - Heritage.java
  - HeritageVariants.java
---
Original tales and Elven split.

Local commit f7dc4842ef. Kingdoms build and game test compilation passed. 112 tale and scene files checked. Not played.

6dbc186855 adds 23 tales and 94 repeatable notices. See docs/Mebahel-Quest-Audit.md for the mapping. Kingdoms build, game test compilation, 229 tale and scene checks, recruitment route test and packaged JSON comparison passed. In-world testing remains open.

2d6ccdfc9a separates Elven and Sylvan upbringings, villager kinship and terrain preferences, and migrates old elf presets. Build and game test compilation passed. Verified the old look indices, preserved relationship table and packaged strings. No game run.

Added HeritagePhysiology (impact ratings, diets, natural floor-rest habits, Endborn reach, Feline creeper aversion, Avian/Elven/Nightborn wake bonuses), Impact rating pill on HeritageScreen/LifeStoryScreen, and 13 heritage-specific life story upbringings with keepsakes. Kingdoms build, game test compilation and packaged JAR lang verification (75/75 keys) passed. In-game playtesting remains open.

2026-12-27 (Claude Code): PR #4291. Reviewed the heritage habits and fixed the morning bonuses, the Nightborn heal, Verdant water, food tags and the sentinels' bow. Added PackWater (people carry and drink water, carry medicine), SurvivalLoot (both in chests) and DrinkArmMixin. Built; game tests left to CI; not played.

2026-12-27 (Claude Code): merged #4291 on Andy's word, all 9 checks green. Also fixed floor nights by a fire not counting when sleep skips to morning. The game test peopleFightMonstersBySkill failed once and passed on a rerun with the same code; likely the guard's random body size, not proven or fixed. Not played.

## Notes
- 2026-12-27 03:43 PR #4291 is merged into master; moved to Agents/Done.
