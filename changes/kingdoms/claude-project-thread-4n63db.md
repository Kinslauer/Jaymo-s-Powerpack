# You say your choice in your own words
- **Every choice in our talk boxes has a spoken line of its own** (Andy, 2026-12-09: "the player should always actually say something different than what is written", picked "Yes, all of them"): the button keeps its short words, and when you pick it your character says a fuller line on camera. "Ask for work" becomes "Is there any work going?", "Pay %s" at a toll becomes "Fine. Here's 5 silver.", "Due north" at the helm becomes "Bring her round to the north."
- About 480 choices have lines in this first part: villager questions and answers, shops, healers, banks, landlords, the court's matters and the war chest, captives and captors, hunts and contracts, guilds, the helm, illager parley, errands and private words, and more.
- Choices whose words aren't fixed now say a whole line too: a name you'd give when someone doubts you're really you ("My dog? Biscuit, of course."), news you pass on ("Have you heard? ..."), which page of your bestiary it was, and what you'd study.
- Quests can now give a reply a short "label" for the button and keep its "say" as the line you speak. No quest uses it yet; the quest replies and the villagers' "word" talks come in the next parts.
- Spoken lines live under the choice's lang key plus `.i_say` (`.said` was already taken: many talks use it for the answer). `tools/check_said_lines.py` lists choices with no line yet.
- Classes: `SaidLines` (new), `TalkScreen.pick`, `Tales` (reply label), `Doubts`, `News`, `HuntTalk`, `Research`.
- Built; not played.
