---
status: done
task: towntopia-daily-life
branch: claude/towntopia-daily-life
with:
pr: 2848
mods: kingdoms
versions:
started: 2026-12-06
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/Bards.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Visitors.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Meals.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TownHunger.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TownWork.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TownDoings.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TalkErrands.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Homes.java
  - kingdoms/src/main/java/com/jaymoskingdoms/DailyLife.java
  - kingdoms/src/main/java/com/jaymoskingdoms/EveningRoutines.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TownFiresides.java
  - kingdoms/src/main/java/com/jaymoskingdoms/ChildLife.java
  - kingdoms/src/main/java/com/jaymoskingdoms/ThoughtBubbles.java
  - kingdoms/src/main/java/com/jaymoskingdoms/VillagerDiary.java
  - kingdoms/src/main/java/com/jaymoskingdoms/FoodVariety.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/ThoughtBubblesClient.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/TavernDancePose.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/ModelPoses.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/MobSwingLivingEntityRendererMixin.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/JaymosKingdomsClient.java
  - kingdoms/src/main/java/com/jaymoskingdoms/JaymosKingdoms.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/towntopia-daily-life.json
  - changes/kingdoms/claude-towntopia-daily-life.md
---
# TownTopia inspirations 2: Villager daily life, evening routines, tavern band, diaries & thought bubbles

**Task:** Implement all 8 picked TownTopia daily-life rows (`tt-evening-routine`, `tt-tavern-dance`, `tt-town-campfire`, `tt-child-life`, `tt-thought-bubbles`, `tt-villager-diary`, `tt-food-variety`, `tt-traveler-camp`) as 100% original Kingdoms code, folding diaries into existing UIs (`TownDoings`, `TalkErrands`) and keeping thought bubbles separate from `SpeechBubbles.java`.

## Plan
- Add `(new)` lore placement paragraph in `Lore.md` under `## Daily life`.
- Add `ThoughtBubbles` + `ThoughtBubblesClient` (billboard icon bubbles over villagers' heads, completely separate from `SpeechBubbles.java`).
- Add `FoodVariety` hooked into `Meals`, `TownHunger`, and `TownWork` (recent meal tracking, meal fatigue, varied cookhouse meal mood & work-speed lift, rotating dishes in `Meals.takeServing`).
- Add `EveningRoutines` (quiet home, tavern, town campfire, visiting a neighbour's house) and `TownFiresides` (reusing `Firesides.POSE` and `GroundSeats` for townsfolk around lit town campfires).
- Extend `Bards` with multi-instrument tavern bands (lute, flute, drum, shaker/fiddle accompaniment) and paired villager dancing (`TavernDancePose`).
- Add `ChildLife` (daytime lessons at the Village Schoolhouse or quiet homework at home if no school stands yet, afternoon outdoor play, and graduating into a favourite trade shaped by what they learned).
- Add `VillagerDiary` (compact day-by-day log of work, chats, meals, and big town news, readable via `TalkErrands` & `TownDoings` and lootable as a written diary book from their home chest/barrel or corpse).
- Extend `Visitors` so late-arriving / overnight travelers sleep in spare tavern guest beds or pitch an outskirts campfire overnight (breaking their fire sends them away upset and keeps visitors away the next day).
- Add lang part `towntopia-daily-life.json`, change note `changes/kingdoms/claude-towntopia-daily-life.md`, build Kingdoms, run `python tools/pr_checks.py`, and open PR against `master`.

## Notes
- TownTopia 0.1.5 is All Rights Reserved — 100% original Kingdoms code only.
- Did NOT edit `SpeechBubbles.java`.

## Done
PR #2848 opened against `master`. Implemented all 8 TownTopia daily-life inspirations (`EveningRoutines`, `Bards` + `TavernDancePose`, `TownFiresides`, `ChildLife`, `ThoughtBubbles` + `ThoughtBubblesClient`, `VillagerDiary` folded into `TalkErrands`/`TownDoings` and lootable from home chests/corpses, `FoodVariety` hooked into `Meals`/`TownHunger`/`TownWork`, and `Visitors` overnight tavern beds + outskirts campfires), added `(new)` lore placement in `Lore.md`, built with `kingdoms/gradlew.bat build --no-daemon`, and passed `python tools/pr_checks.py`. Not tested in-game.
- 2026-12-06 20:44 PR #2848 is merged into master; moved to Agents/Done.
