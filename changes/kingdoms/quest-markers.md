# quests are marked on the map, but only what you've found
- **Your quests are on Ember's Atlas now**, each with a gold marker at what its step wants next: the ruin, camp, town or hunting spot it sends you to, the person you're after, and whoever gave it to you once it's done. Work with no one spot to it (so many wolves, a load of wheat) has none.
- **Never what you haven't found.** A place is marked once you've been within 64 blocks of it in this life, even if that was before you took the quest. A person is marked once you've seen them yourself, where you last saw them, and the marker moves only when you see them again. A new life has found nothing yet.
- **In the world** only the quest in the goal box is marked, with its name and how far it is. Its light beam shows for 3 seconds when you take the quest or pick it in the journal, then goes.
- **The guided first hour** marks every step, found or not. Any other tale can be made to do the same with `"guided": true` in its file.
- **The journal's own map** (without Ember's Atlas) follows the same rule. The goal box and the journal still tell you roughly which way a place lies.
- Classes: `QuestMarks` (server: what you've found and who you've seen, and each quest's mark), `QuestMarksClient` and `EmbersQuests` (client: the markers), `EmbersQuestBeamMixin` (the beam).
- Built, not played: the found rule has game tests, but the markers and the beam weren't seen in a client.
