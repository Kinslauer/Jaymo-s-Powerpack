# Villager daily life, evening routines, tavern band, diaries & thought bubbles

Original Kingdoms implementation of all eight TownTopia daily-life inspirations (no code, models, animations, textures, sounds, or text copied):

- **Evening routines & visiting neighbours (`EveningRoutines`)**: after work, idle townsfolk pick an evening plan — a quiet night at home, heading to the tavern, warming up at a town campfire, or visiting a neighbour's house — complementing `Overheard`.
- **Tavern pair dancing & village band (`Bards`, `TavernDancePose`)**: standing taverns now assemble up to four musicians (lute lead plus drum, flute, and shaker accompaniment in `GoblinBands` style) while idle townsfolk pair up and dance together when music plays.
- **Town campfire gatherings (`TownFiresides`)**: townsfolk gather around lit campfires in settlements (alongside `CampfireWard`), reusing `Firesides` sitting poses and `GroundSeats` to warm their hands, chat, and cheer up.
- **Children's school day, homework & play (`ChildLife`)**: village children attend daytime lessons at the Village Schoolhouse (or do quiet homework at home if no school stands yet), play outdoors together in the afternoon, do quiet homework before bed, and grow up with a favourite trade and XP head start shaped by what they studied.
- **Villager thought bubbles (`ThoughtBubbles`, `ThoughtBubblesClient`)**: lightweight billboard icon bubbles over villagers' heads for hungry, missing tool/supplies, chatting, sleepy, frightened, and happy states — kept completely separate from `SpeechBubbles`.
- **Villager personal diary (`VillagerDiary`, `TalkErrands`, `TownDoings`, `Homes`)**: compact day-by-day log of work, meals, chats, dancing, school, and town news, readable inside existing villager talk (`TalkErrands`) and `TownDoings` ("Town Voices") with no extra guide books, and lootable as a written diary book from a villager's home chest/barrel or corpse.
- **Food variety & meal fatigue (`FoodVariety`, `Meals`, `TownHunger`, `TownWork`)**: tracks each villager's recent meals; eating the same dish repeatedly lowers mood and slows work, while varied cookhouse fare (including Kitchen dishes when loaded) lifts mood and speeds up `TownWork` batches; `Meals` now rotates dishes from storage.
- **Travelers camping overnight & tavern guest beds (`Visitors`)**: late-arriving and overnight travelers sleep in spare tavern guest beds (paying lodging bits) or pitch an outskirts campfire until morning; breaking or extinguishing their campfire sends them away upset and keeps visitors away the next day.

Built with `kingdoms/gradlew.bat build --no-daemon` and verified with `python tools/pr_checks.py`. Not tested in-game.
