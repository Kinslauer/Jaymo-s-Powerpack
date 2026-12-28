---
status: done
task: 
branch: claude/steady-tests
with: 
pr: 4341
mods: Powers, Kingdoms, Kitchen
versions: 
started: 2026-12-27
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/ShipLife.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TownSmelteries.java
  - kitchen/src/main/java/com/jaymoskitchen/snow/util/SnowBlow.java
  - src/main/java/com/jaymospowers/combat/AttackTells.java
---
# Random test failures, and the missing attack glint

**Task:** Andy: "yes, fix the random tests and the missing glint", in a pull request of its own.

## What made them fail
- Big snowball: a third of desert husks rise with a coffin's lid since 2026-12-25 and it stopped the ball from behind (tests' dead are plain now, `PlainDeadMixin`); and a ball to the head put the husk down (real bug, fixed in `SnowBlow`).
- Steel: the first casting table after a start got no cast (real bug, `TownSmelteries.Reach`).
- Snow for children, vampire court: night. The local test world was kept between runs; it is made new now, and both have a set hour.
- Freezing: a mindless husk stood in the powder snow until it hurt. Looked at sooner.
- Monsters by skill: the first fighter had put the ghoul down. Styles and hooks: a dwarf's or broad villager's blade passes elsewhere.
- Sixty people: the last row could stand over the edge of a sleeping chunk. Waterskin: an umbrella taken for the drink.
- Ship's hands: jammed for all 600 ticks; they give up sooner now (`ShipLife`). Not reproduced here in 300 runs, before or after.
- Midwinter fight, slide: never reproduced; given their own batch and hour, so other tests' mobs can't reach them.
- Grab and carry (Powers): one husk in 400 came riding a chicken (`GrownDeadMixin`).

## Done
Pull request 4341. Powers 496 and Kingdoms 309 tests pass, twice each. Not played.
Left alone: Kingdoms still looks for `combat.Guard`, `Coaching`, `Learning`, `MasterStrike`, `RiposteChains`, `BladeBind`, `Shields` and others that the combat rebuild (#4118) took out on purpose; Andy hasn't said whether any should come back.
- GitHub's first run failed the midwinter fight ("17.0 of 20.0, by null"): nobody was hurt. A villager now and then loads with a frail bloodline (-4 health) that then goes, and heals back slowly. Reproduced in bulk; SnowTownTests' people now start at full health.

## Notes
- 2026-12-28 00:27 PR #4341 is merged into master; moved to Agents/Done.
