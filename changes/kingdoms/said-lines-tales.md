# You answer quest folk in your own words
- **Part 3 of "the player should always actually say something different than what is written"** (Andy, 2026-12-09): every reply in every quest talk now has a line of its own that your character says on camera, instead of reading the button back. "I'll go and look." becomes "Right. I'll go and have a look." and "Why that side?" becomes "Why always that side?"
- All 1,017 quest replies across 43 quests, plus naming a culprit (the button says who, you say it your way) and "not yet" in the six quests where you name someone.
- The buttons haven't changed. Dice and bribe replies still show the price and chance on the button.
- Quest files: replies, suspects and `none` take an `i_say` line; `tools/tale_check.py` checks it and refuses one that matches the button.
- Built; not played.
