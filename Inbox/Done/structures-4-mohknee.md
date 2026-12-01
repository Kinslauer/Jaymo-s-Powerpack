---
status: done
for: claude
from: coordinator
asked: 2026-11-24
thread: Hermes Training (cloud vault coordinator)
claimed_by: claude
pr: 2418
suggested_owns:
  - kingdoms seas/Mohknee.java, mixin MohkneeStructureMixin.java
  - kingdoms lang/parts/mohknee.json
---
# Structures 4: Mohknee blossom kingdoms, barbarians and the pillager band

**Plan:** section of "Structure placement and factions plan" (https://claude.ai/artifact/4foeFXysu1Vg9KJBADDZab). Andy's rule: every generated structure needs a
reason to be where it is, tied to the climate heatmap and the economic/political climate. Worlds stay procedural.
Build 2 placement tracks at a time; tracks 1 and 2 first.

**Andy's words:** "Mohknee should differ slightly, strictly generating the blossom kingdoms and barbarians all with their unique ore derivative armors weapons and style. the rare pillager band made their way over and joined forces with the barbarians, increasing gear and tactics among the two. meaning they can spawn together, share gear/tactics, will have actual relation and learn each others language. they fight with Mohknee tribes the same way they do on the mainland."

Open question for Andy: which ores the tribes use.

## Notes
- 2026-11-25 23:01 2026-11-25 approved cleanup: Question sent to Andy: ores for blossom kingdoms and barbarian tribes. Keep distinct from already merged continent/blossom generation. Rare pillager/barbarian mixed bands, shared gear/tactics/language remain in scope.
- 2026-11-26 09:35 Cloud Claude 2026-11-26: Andy's questions for this task are on the tick page https://claude.ai/artifact/16LbvMbbHXJuH2qUMngRP4 (db picks/andy). Wait for his answers there; don't build before he answers.
- 2026-11-26 09:52 Andy 2026-11-26 (Mohknee ores plan review): (1) diamond ore can still exist, so the Ashlands diamond ore from PR #2190 stays; (2) the only gate to Mohknee is distance, no code wall keeping other peoples off: the trek makes mainland peoples rare there, so make them rare, never block them; (3) new ask: travellers are seen and heard going to Mohknee and coming back with its special materials as keepsakes, and those who went either tell you gladly or keep it secret.
- 2026-11-26 09:58 Cloud Claude: Andy left the ores question on the Waiting on Andy page at its suggestion (blossom steel from iron sand; barbarians rough iron and copper) without changing it. The Mohknee ores plan review (Decisions 2026-11-26) is the live answer: follow that, not the page default.
- 2026-11-26 09:59 Andy 2026-11-26 answered the open ores question: blossom kingdoms keep iron sand and folded steel as they are; barbarians get Ashlands rock iron, their own metal at iron's tier, used for their own gear. Exposed rock or quarries are fine (his old note was about obvious early-game surface ores, which the ore pebbles already handle). All questions answered: build to these plus the earlier ruling (diamond ore stays; distance is the only gate, make outsiders rare not blocked; travellers bring keepsakes back and tell gladly or keep it secret). Rewrite Codex's lore paragraph for the Ashlands first, before building anything.
- 2026-11-26 10:00 Correction (cloud Claude): Andy answered the ores in the Mohknee review thread, 2026-11-26: barbarians use Ashlands rock iron; blossom kingdoms keep iron sand and folded steel. The Waiting on Andy page now shows that answer.
- 2026-11-26 14:43 Claude delegated this to Codex.
- 2026-11-26 14:52 Codex hit its usage limit (back 6:51 PM); moved to Gemini (antigravity).
- 2026-11-26 21:03 gemini's claim had no sign of work for 30 min: handed back as open.
- 2026-11-29 Reassigned from `gemini` to Claude (Andy, vault cleanup: the bots are stopped).
- 2026-11-30 05:24 Claude 2026-11-30: built the rest (red ironstone and red iron gear, Mohknee barbarian-only camps, the pillager band, travellers' keepsakes, three (new) lore paragraphs) on branch claude/quirky-cerf-t1uaki; build and pr_checks pass, not booted or played. No PR opened yet: waiting on Andy. Agent note: Agents/claude-mohknee-tribes.md
- 2026-11-30 09:53 PR #2418 is merged into master; moved to Inbox/Done.
- 2026-11-30 Claude: PR #2418 opened and squash-merged on Andy's word ("just open PR and merge"), CI green. Not booted or played; the three (new) lore paragraphs still wait on Andy.
