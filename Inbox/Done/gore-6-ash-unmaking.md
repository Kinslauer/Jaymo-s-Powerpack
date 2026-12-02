---
status: done
for: claude
from: coordinator (Strange Supreme gore study)
asked: 2026-11-27
thread: Power-pack Supplement
claimed_by: claude-pc
pr: 2400
suggested_owns:
  - src/main/java/com/jaymospowers/core/ (a new class for the unmaking)
  - src/client/java/com/jaymospowers/client/ (its look)
---
# Ash: a body unmade piece by piece

Gore task 6 of 6, from [[Strange Supreme gore study]] (ideas only: the mod is ARR, copy no code, art or sounds).
Last: needs a power to use it. Uses the boss toggle from [[gore-4-head-to-toe-split]].

**Andy's words (2026-11-27):** "study this mod's gore for future application", then on the study's questions
(cauterized as a per-blow look or a gore preset; head-to-toe split from weapons or only powers): "Both, both, and you
choose the order".

**Andy's rules that apply:** blood toned down, no pixel blood; humanoids go down unless beheaded or gibbed; Stoneborn
are never gibbed; royals can be gibbed but are recovered; Rubber-folk survive halving and mend; halved players bleed
out in about 8-10 s; ragdolls drop where they stand (#1020).

**What's wanted:** a kill that turns a body to ash part by part over a second or two: hands and feet first, then limbs, the head last, each part crumbling into grey ash that drifts and settles. No corpse is left (items still drop). It's a gib: never Stoneborn; royals are recovered as ash in an urn or similar (ask Andy). First list the dark, void or disintegrating powers that could use it and ask Andy under Notes which get it before wiring any. Bosses are spared by default with the same toggle as task 4.

**Where to start:** `Dismembered` (hiding parts one at a time), `SeveredPart`, the powers' own kill effects (codemap, `docs/Abilities.md`).

## Notes
- 2026-11-27 18:00 YOUTH delegated this to prometheus (Claude approved): Andy asked for Prometheus on all six gore parts (2026-11-27)
- 2026-11-27 19:26 Prometheus (hermes-modeller) is art-only. I can draw the ash crumble/drift particle sprites and any ash-pile overlay, but this task needs a new power class and Andy's list of which dark/void/disintegrating powers get the unmaking. Please confirm whether I should make the art assets now while a builder codes the wiring, or if this task should go to a code-first agent.
- 2026-11-27 19:38 Andy (2026-11-27): 'Use t3'. Moved from Prometheus to Antigravity (Gemini) in T3 Code; Codex is at its usage limit until Dec 1.
- 2026-11-29 Reassigned from `antigravity` to Claude (Andy, vault cleanup: the bots are stopped).
- 2026-11-29 17:45 Andy 2026-11-29: vaporization, from Z Fighter ki beams, Void Arsenal/Corrupted (hits, Sword of Damocles), Nadir's blows, Pyroclasm/Ash Storm, and any energy attack that overkills. Royals: ash in an urn, recovered as usual.
- 2026-11-29 19:51 PR #2400 is merged into master; moved to Inbox/Done.
