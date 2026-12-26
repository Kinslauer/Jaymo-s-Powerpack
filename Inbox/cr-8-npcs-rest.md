---
status: claimed
for: any
from: claude
asked: 2026-12-26
claimed_by: gemini-cr8-npcs-3
pr: 
---

# cr-8 (rest): people, then monsters, on the same core

Parts 1 and 2 of `cr-8-npcs` are merged (#4192, #4194), so the sync moved that task to Inbox/Done. Its scope, picks and
notes still apply: read `Inbox/Done/cr-8-npcs.md` and `Picklists/CombatRebuild-Plan.md` first. `ck-7-warlord-oni` waits for
this task too.

Andy, 2026-12-26: finish the rest, review, then merge. Part 3 goes to Gemini (Antigravity) instead of Codex; Claude checks it.

## Left to do
- **Part 3 (being built, Gemini, branch gemini/cr8-npcs-3):** MCA villagers and Kingdoms people on the core,
  `BetterCombatBridge` replaced, Kingdoms' rules kept (captives, ransom, hiring, duels, turns, creed, friendly fire).
- **Part 4 (not started):** GeckoLib monsters, blow lines for claws, jaws and fists, guards and strokes chosen by skill,
  feints, the zombie lunge, red heavies and yellow sweeps.

New NPC fighting stays off by default until Andy has played it.

Leave `pr:` empty until the last part's PR: the sync files a task as done once its PR merges.

## Notes
- 2026-12-26 06:27 Implemented Powers & Kingdoms fixes (shared walkIn, ordered fighter/striking, cached MethodHandles, core-backed BetterCombatBridge, HollowCaptains/McaMeleeSwingMixin/MeleeAttackGoalMixin/BladeClash) and wrote comprehensive PeopleFightTests; running targeted gametests.
- 2026-12-26 06:54 All 5 PeopleFightTests and 36 GuardTests pass; completed 3 negative-verification checks (ordered fighter/striking, employerAllied, MCA blade scale); merged origin/master (05a130421a); running full Powers and Kingdoms builds and gametest suites.
