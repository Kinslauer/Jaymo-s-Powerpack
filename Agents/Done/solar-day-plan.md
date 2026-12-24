---
status: done
task: Draft real day and night on every world from the solar system (plan only)
branch: ccr-1eab6704-0gj0bb
with: 
pr: 2901
mods: powers
versions: 
started: 2026-12-06
owns:
  - docs/Solar-Day-Plan.md
---
# Solar day plan

**Task:** Andy: "Can there be realistic day and night depending on where the sun is now that we have a solar system?"
then "yes draft it ... so the rotation can be scaled off that realistically" (with a clip of flying out to deep space).

## Plan
- Plan doc `docs/Solar-Day-Plan.md` (five passes, 6 questions for Andy). No code yet.

## Notes
- Lore paragraph "Days on the far worlds" (new) appended to the end of Lore.md.
- Found three solar-system layouts that disagree: the star map (sun-centred, `ZFighterStarMapScreen.ORBITS`), deep space
  (home-centred, no sun body, `SpaceFlight.planet`), and the night-sky lights (`PodScope.direction`, another plane).
- Clash for Andy: Cinder "nearest the sun" in lore, but its sky light is up near midnight (opposite the sun).
- First step is data only: a stretched day timeline per far world (pattern: `timeline/future_night.json`).
- Andy answered all six on 2026-12-06 (Decisions.md). Added section 6: tides from the Pale Moon's distance (Darktide,
  fishing, crab pots, drowned, Tideborn, supermoon). Lore "The Pale Moon's pull" (new) appended. 3 new questions.
- 26.3 sources weren't available in the cloud session: check the vanilla day timeline and `world_clock` before building.

## Done
All questions answered (Decisions.md, 2026-12-06). Parked as a plan on Andy's word; copy in `Live/Solar day plan.md`.
Nothing built or tested.

## Built (2026-12-07)
Andy: "Start work on this". PR #2898: far worlds' own days (own clocks for Verdant, ring, Rustfall, Glacia; the Pale Moon on home's clock) and the tide model with Darktide reading it. Build passes; not played; no server boot (runServer fails in the cloud on the pack's mod setup). Next: the Pale Moon orbit in deep space, then the sun and lit planets.

## Second PR (2026-12-07)
PR #2900, branch `claude/solar-moon-orbit` (on #2898): the Pale Moon orbits home in deep space on its month, its fixed sky light dropped (the telescope watches the moon), and deep space's still sun lighting every world, with city lights on home's night side. Build passes; not played.
- 2026-12-08 00:12 PR #2898 is merged into master; moved to Agents/Done.

## Tides for everyone (2026-12-08)
Andy: "start". T4 (fishing, crab pots, flotsam, drowned, the tidal stream, Tideborn, the supermoon) and T5 (Darktide tide mark, the fisherman's tide table) on branch ccr-1eab6704-0gj0bb. Builds pass; not played.
- 2026-12-08 01:05 PR #2898 is merged into master; moved to Agents/Done.

## Merged (2026-12-08)
Andy: "merge". #2901 merged. Next in the build order: step 3 (one solar model, Cinder as the evening star), step 4 (the sky from each world), T6 behind a setting.

## Finish (2026-12-24)
Andy: "finish this", then "Leftovers, then orbits". Steps 1-8 were already merged (#3011, #3033, #3037). PR 1: the deep-space turn kept in step with far worlds' own clocks (`Solar.ownClock`) and the plan doc caught up. PR 2: step 9, the worlds on their orbits.
- 2026-12-24 Step 9 built on branch claude/solar-orbits: sun at the middle, x10 Kepler, fuel by distance, still things still against the sun.
- 2026-12-24 Andy: "merge". #4057 and #4061 merged: the whole solar day plan is built.
