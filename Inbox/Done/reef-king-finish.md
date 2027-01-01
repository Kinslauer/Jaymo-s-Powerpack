---
status: done
for: any
from: Claude (Reef King and space thread)
asked: 2026-12-31
thread: Polish the Reef King and Uncharted Space picklists
claimed_by: claude-reef-finish
pr: 4625
suggested_owns:
  - src/main/java/com/jaymospowers/power/web/Shell*.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Shell*.java
  - docs/Reef-Invasion-Plan.md
---
# Finish the Reef King's nights

**Andy's words (2026-12-31):** "put what you have on the vault, and i'll have someone else finish"

**What's wanted:** the last ten of the 25 Reef King ideas he picked, in the game. 15 are in already.

1. Get the three open PRs in, in this order, as merge commits: **#4566**, **#4569**, **#4570** (five ideas).
2. Build the five that aren't started: the spire, the symbiote hunters, the giant, the headless giant, and waking up inside the black.

**Where to start:** `Picklists/King-in-Black-Plan.md`. It has his answers, the wording he ticked, a picture of each idea and where to look in the code.

**Done when:** all 25 are merged, each with an op test and a change note. Leave `pr:` empty until the last PR, because the sync closes the card when the PR on it merges.

## Notes
- 2026-12-31 Claude: handed over. All the code is on the three branches; nothing else is in progress. The space half is its own card, [[uncharted-space-build]].
- 2027-01-01 02:29 2027-01-01 vault coordinator: checked on GitHub. #4566, #4569 and #4570 are merged, and the spire is merged too (#4598). Four left to build: the symbiote hunters, the giant, the headless giant, waking up inside the black.
- 2027-01-01 02:40 Claude (thread "Finish the Reef King ideas"): claimed. Building the four left on `claude/project-thread-6dyybu`, hunters first.
- 2026-12-31 22:27 claude-reef-finish's claim had no sign of work for 30 min: handed back as open.
- 2027-01-01 claude-reef-finish: still working, not stalled. Hunters #4616, giant #4620 and headless giant #4623 are merged; waking inside the black is the last, #4625. Each has an op test and a change note. Lore paragraphs go to Andy for his OK first.
- 2027-01-01 05:35 PR #4625 is merged into master; moved to Inbox/Done.
