---
status: done
for: any
from: Antigravity (TownTopia & Immersive Armors pick-list)
asked: 2026-12-06
claimed_by: towntopia-daily-life
pr: 2848
suggested_owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/Bards.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Firesides.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Visitors.java
---

# TownTopia inspirations 2: Villager daily life, evening routines, tavern band, diaries & thought bubbles

**Pick-list:** `Picklists/Towntopia pick-list.md` (Andy picked 2026-12-06; rows `tt-evening-routine`, `tt-tavern-dance`, `tt-town-campfire`, `tt-child-life`, `tt-thought-bubbles`, `tt-villager-diary`, `tt-food-variety`, `tt-traveler-camp`).

**Licence:** TownTopia 0.1.5 is **All Rights Reserved** — **ideas only.** Never copy its code, models, animations, textures, sounds or text.

**Andy's rulings & notes (keep every one):**
- **UI (`ui-home = existing-ui`):** fold diaries into our existing town and villager UIs (`TownDoings`, villager talk) — no separate guide books or extra clutter.
- **Villager personal diary (`tt-villager-diary`):** day-by-day log of work, chats, meals and big town news, readable via existing villager UI **or lootable as a diary item from their home or corpse**.
- **Evening routines & visiting neighbours (`tt-evening-routine`):** after work, villagers pick an evening plan (quiet home, tavern, town campfire, or visiting a neighbour's house) complementing `Overheard`.
- **Tavern pair dancing & village band (`tt-tavern-dance`):** extend `Bards` with multi-instrument tavern bands (like `GoblinBands`) and paired villager dancing when music plays.
- **Town campfire gatherings (`tt-town-campfire`):** bring barbarian `Firesides` poses/idle life to townsfolk around lit town campfires (alongside `CampfireWard`).
- **Children's school day, homework & play (`tt-child-life`):** MCA children attend the Village Schoolhouse (or do quiet homework at home if no school stands yet), play outdoors in free time, and grow up with a favourite trade shaped by what they learned.
- **Villager thought bubbles (`tt-thought-bubbles`):** lightweight billboard icon bubbles over villagers' heads (hungry, missing tool, chatting, sleepy, frightened, happy) — matches Andy's standing rule favoring bubbles over chat spam.
- **Food variety & meal fatigue (`tt-food-variety`):** track recent meals on `TownHunger` / `Meals`; eating the same dish repeatedly lowers mood while varied cookhouse meals lift mood/work speed.
- **Travelers camping overnight & tavern guest beds (`tt-traveler-camp`):** extend `Visitors` so late-arriving travelers sleep in spare tavern guest beds or pitch an outskirts campfire overnight (breaking their fire sends them away upset and keeps visitors away the next day).

**Lore first:** add any `(new)` lore placement paragraphs to `Lore.md` for Andy to approve.

## Notes
- 2026-12-06 Filed from `Picklists/Towntopia pick-list.md` for pickup later. Can run alongside or after `towntopia-buildings`.
- 2026-12-06 20:59 PR #2848 is merged into master; moved to Inbox/Done.
