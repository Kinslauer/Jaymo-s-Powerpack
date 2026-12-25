---
status: in-review
task: cleave-port
branch: gemini/combat-rebuild-cleave-air
with:
pr: 4125
mods: Powers
versions:
started: 2026-12-25
owns:
  - src/main/java/com/jaymospowers/fight/AirFight.java
  - src/main/java/com/jaymospowers/fight/Move.java
  - src/main/java/com/jaymospowers/fight/Swing.java
  - src/main/java/com/jaymospowers/fight/BladeSweep.java
  - src/main/java/com/jaymospowers/fight/FightModules.java
  - src/client/java/com/jaymospowers/client/fight/SwingAnim.java
  - src/client/java/com/jaymospowers/client/fight/SwingClient.java
  - src/client/java/com/jaymospowers/client/fight/AirFightClient.java
  - src/gametest/java/com/jaymospowers/fight/AirFightTests.java
  - ports/cleave/PORT.md
---
# Combat rebuild: Cleave air moves (Rising, Aerial, Plunge)

**Task:** Build Cleave's aerial combat moves (Rising launch, Aerial slash/juggle, Plunge slam) on top of PR #4119 (`fight/` core) while Claude works on Steps 1–3 (weapons, guard/block/parry). Open to everyone, but air follow-ups require any kind of flight or double jump.

## Plan
- Stack on PR #4119 (`claude/combat-rebuild-1-1798202801`), leaving Steps 2 (other weapons) and 3 (guard/block/parry) untouched for Claude.
- Add `air_combat` module switch in `FightModules`.
- Port Cleave's Rising (Shift+attack on ground), Aerial (mid-air slash + combo with Cleave's reduced gravity/knockback), and Plunge (Shift+attack in air: hang, dive, drag foes, height-scaled damage, shockwave, no fall damage on hit, recovery) onto the `fight/` core using `greatsword.json`'s existing clips (`rising_attack`, `aerial_attack`, `aerial_attack_combo`, `plunge`, `plunge_recovery`).
- Gate air follow-up (rising with the launch + mid-air aerial/plunge follow-ups) on having any kind of flight or double jump (checking Powers' flight / double-jump / air-jump systems).
- Add client feel (clips, trails, camera impulses, shockwave/impact effects) and game tests.

## Notes
- 2026-12-25: Andy's ruling recorded in Decisions.md: open to everyone (no Wind Burst gating), but you cannot follow up in the air until you have any kind of flight or double jump.

## Done
Ready for review as PR #4125 (stacked on #4119; retarget to `master` once #4119 merges). Players get Cleave's Rising launch (Shift+attack on ground, open to everyone), Aerial slash & juggle (mid-air click, requires any flight or double jump), and Plunge slam (Shift+attack in mid-air, requires any flight or double jump), behind `air_combat` in `fight.properties`. Powers `gradlew build`, `compileGametestJava`, `pr_checks.py` and `check_lang_keys.py` pass; 3 new `AirFightTests` added; not played in-game yet.
