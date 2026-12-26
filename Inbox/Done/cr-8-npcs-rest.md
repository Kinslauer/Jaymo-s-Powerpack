---
status: done
for: any
from: claude
asked: 2026-12-26
claimed_by: claude-review
pr: 4236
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
- 2026-12-26 06:57 gemini-cr8-npcs-3's claim had no sign of work for 30 min: handed back as open.
- 2026-12-26 07:23 Merged latest origin/master (0c86275387, Powers 0.38.79 / Kingdoms 0.26.14). Running final full Powers + Kingdoms builds and full runGametest suites before pushing and opening PR.
- 2026-12-26 07:33 Part 3 complete and pushed on gemini/cr8-npcs-3 (head 6a7866d4ee); opened PR #4212 to master. Powers 282/282, Kingdoms 248/248, 60-person mean whole-tick 9.64ms on vs 11.40ms off, pr_checks passed (42 files), 184/184 mixin JSONs valid. Not merged; ready for review.
- 2026-12-26 07:36 2026-12-26 07:36 Claude is reviewing part 3 (#4212) and rerunning both test suites; merges it if it holds up (Andy asked). Then part 4.
- 2026-12-26 10:58 Part 3 (#4212) reviewed and fixed by Claude: crews keep footing, no stepping onto the foe, old blows where the core declines, a guard in a bout keeps their weapon in idle hours. Merges once GitHub passes. Then part 4.
- 2026-12-26 11:04 Part 4 goes to Claude, not Gemini (Andy, 2026-12-26). Branch claude/cr8-npcs-4, on top of part 3.
- 2026-12-26 12:55 Part 3 merged (#4212). Part 4 is #4236 (Claude): monster_blows, fighter_skill and zombie_lunge, all off by default. Reviewed, fixes in; Powers 296/296, Kingdoms all but one cassowary test that passes on its own. Yellow sweeps: the core's violet attacks already do that job. For Andy to tune: read chances 0/35/65/90%, reactions 8/6/4/3 ticks, wind-ups 5 and 9 ticks, red from 10 damage. Not played in a client. Merges once GitHub passes.
- 2026-12-26 13:18 PR #4236 is merged into master; moved to Inbox/Done.
